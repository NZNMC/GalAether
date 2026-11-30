package com.galstruo.app.data.sync

import com.galstruo.app.GalAetherApp
import com.galstruo.app.core.AppLog
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.local.SearchHistoryStore
import com.galstruo.app.data.series.SeriesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 云同步总控。
 *
 * ## 三个已修的严重缺陷(原设计会把用户数据锁死在覆盖循环里)
 *
 * 1. **自我触发死循环**:监听列表里包含 `uiSettings`,而 `syncNow()` 拉取时
 *    会 `applyAll()` 写设置 → 又触发监听 → 8 秒后再同步一次,永远停不下来。
 *    现在用 [applyingRemote] 标志在"由本模块引起的写"期间丢弃触发。
 *
 * 2. **无串行化**:`object` 只有一个 `scope`,`syncNow()` 可以被自动触发与手动点击
 *    同时进入,两路都在读改写同一批文件。现在用 [syncMutex] 互斥,
 *    第二个调用立刻返回"已有同步在进行"而不是排队堆叠。
 *
 * 3. **缺 `updatedAt` 的旧备份必然触发覆盖**:`BackupData.updatedAt` 现在的默认值是 0,
 *    这里要求 `> 0` 才进入拉取分支。
 *
 * ## 通道语义
 * GitHub Gist 与 WebDAV 各自独立,两边都持有最新数据。
 * 新设备登录/配置任一通道即可完整恢复。
 */
@OptIn(FlowPreview::class)
object SyncManager {

    /** 界面展示用的同步状态 */
    data class SyncStatus(
        val syncing: Boolean = false,
        val lastSyncAt: Long = 0,
        val lastMessage: String = "",
    )

    val status = MutableStateFlow(SyncStatus())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var settings: SettingsStore? = null

    /** 同步互斥:保证任何时刻只有一次同步在读改写本地数据 */
    private val syncMutex = Mutex()

    /** 正在由同步流程写本地数据 —— 此时的变更不应再触发一次同步 */
    @Volatile
    private var applyingRemote = false

    private data class CloudSnapshot(val source: String, val data: BackupData)

    /** 应用启动时调用一次(重复调用忽略) */
    fun init(store: SettingsStore) {
        if (settings != null) return
        settings = store
        scope.launch {
            // OAuth App 更换后(如换 Client ID)旧令牌作废,自动退出登录让用户重新授权。
            // 旧版本登录时没记 Client ID(值为空),同样按旧令牌处理
            val cfg = store.uiSettings.first()
            if (cfg.githubClientId != GitHubSync.CLIENT_ID) {
                store.clearGithubAuth()
            }
            // 数据变化自动同步:跳过启动初值,只有真正变化才触发。
            // 监听范围包含新增的库/附件/系列/否决标签 —— 这些是用户最在乎的数据
            combine(
                FavoriteStore.favorites,
                HistoryStore.history,
                LibraryStore.entries,
                AttachmentStore.all,
                VetoStore.tags,
            ) { _, _, _, _, _ -> Unit }
                .drop(1)
                .debounce(8000)
                .collect {
                    if (applyingRemote) return@collect   // 自己写的不算
                    runCatching { syncNow() }
                }
        }
        // 启动对账:必须等本地数据真正加载完再比对。
        //
        // 原来只 delay(2000) 就同步 —— 这是个会丢数据的赌注:
        // 冷启动时本地七份 JSON 还在 IO 线程里读,若 2 秒后还没读完,
        // SyncData.build() 采集到的就是**空列表**,pushAll 会把空数据推到云端,
        // 覆盖掉用户之前那份完整备份。库大的机器越慢、风险越高。
        // 现在直接 await bootJob,加载完才同步,与耗时无关。
        scope.launch {
            runCatching { GalAetherApp.bootJob.join() }
                .onFailure { AppLog.w("等待本地数据加载失败,跳过启动对账", it) }
            runCatching { syncNow() }
        }
    }

    /** 手动「立即同步」(自动对账:该拉就拉,该推就推),返回给界面的提示文字 */
    suspend fun syncNow(): String {
        val s = settings ?: return "同步模块未初始化"
        if (!syncMutex.tryLock()) return "已有同步正在进行,请稍候"
        try {
            val cfg = s.uiSettings.first()
            if (!hasTarget(cfg)) {
                return "尚未配置云同步(先在设置里登录 GitHub 或填写 WebDAV)"
            }
            status.value = status.value.copy(syncing = true)
            return try {
                val cloud = fetchCloud(cfg)
                val cloudIsNewer = cloud != null &&
                    cloud.data.updatedAt > 0L &&
                    cloud.data.updatedAt > cfg.lastSyncAt
                val msg = if (cloudIsNewer) {
                    applyingRemote = true
                    try {
                        val merged = SyncData.apply(cloud.data, cfg, s)
                        s.setLastSyncAt(cloud.data.updatedAt)
                        pushAll(s, merged)
                    } finally {
                        applyingRemote = false
                    }
                    "已从云端同步最新数据(来源:${cloud!!.source})"
                } else {
                    pushAll(s, cfg)
                }
                val now = System.currentTimeMillis()
                status.value = SyncStatus(syncing = false, lastSyncAt = now, lastMessage = msg)
                msg
            } catch (e: Exception) {
                AppLog.e("同步失败", e)
                val msg = "同步失败:${e.message ?: "网络异常"}"
                status.value = SyncStatus(
                    syncing = false,
                    lastSyncAt = status.value.lastSyncAt,
                    lastMessage = msg,
                )
                msg
            }
        } finally {
            syncMutex.unlock()
        }
    }

    /**
     * 手动「从云端恢复」:用云端数据合并回本机。
     *
     * 注意这**不是**无条件覆盖 —— [SyncData.apply] 是按 gid 合并 + 新者优先,
     * 本机独有的条目会保留。但设置项会被备份里的偏好覆盖,所以界面上
     * 调用这个函数前必须弹确认框。
     */
    suspend fun pullNow(): String {
        val s = settings ?: return "同步模块未初始化"
        if (!syncMutex.tryLock()) return "已有同步正在进行,请稍候"
        try {
            val cfg = s.uiSettings.first()
            if (!hasTarget(cfg)) return "尚未配置云同步"
            val cloud = fetchCloud(cfg)
                ?: return "云端还没有备份数据(先点「立即同步」把本机数据传上去)"
            val versionError = SyncData.checkVersion(cloud.data)
            if (versionError != null) return versionError
            applyingRemote = true
            try {
                SyncData.apply(cloud.data, cfg, s)
                if (cloud.data.updatedAt > 0L) s.setLastSyncAt(cloud.data.updatedAt)
            } finally {
                applyingRemote = false
            }
            val msg = "已从云端恢复(来源:${cloud.source}):收藏 ${cloud.data.favorites.size} 部 · " +
                "历史 ${cloud.data.history.size} 条 · 游戏库 ${cloud.data.library.size} 部"
            status.value = SyncStatus(
                syncing = false,
                lastSyncAt = System.currentTimeMillis(),
                lastMessage = msg,
            )
            return msg
        } catch (e: Exception) {
            AppLog.e("从云端恢复失败", e)
            return "恢复失败:${e.message ?: "网络异常"}"
        } finally {
            syncMutex.unlock()
        }
    }

    /** 用户点「登录」后立即触发一次同步(创建 Gist / 拉取云端数据) */
    suspend fun refreshAfterLogin() = syncNow()

    private fun hasTarget(cfg: UiSettings): Boolean =
        (cfg.githubToken.isNotBlank() && cfg.githubSyncEnabled) ||
            (cfg.webdavEnabled && cfg.webdavUrl.isNotBlank() && cfg.webdavUser.isNotBlank())

    /** 从两个通道各取一次,返回更新时间最新的一份(都取不到返回 null) */
    private suspend fun fetchCloud(cfg: UiSettings): CloudSnapshot? {
        val candidates = mutableListOf<CloudSnapshot>()
        if (cfg.githubToken.isNotBlank()) {
            runCatching {
                GitHubSync.fetch(cfg.githubToken, cfg.gistId)?.let { json ->
                    SyncData.fromJson(json)?.let { candidates += CloudSnapshot("GitHub", it) }
                }
            }.onFailure { AppLog.w("拉取 GitHub 备份失败", it) }
        }
        if (cfg.webdavEnabled && cfg.webdavUrl.isNotBlank() && cfg.webdavUser.isNotBlank()) {
            runCatching {
                WebDavSync.fetch(cfg.webdavUrl, cfg.webdavUser, cfg.webdavPassword)?.let { json ->
                    SyncData.fromJson(json)?.let { candidates += CloudSnapshot("WebDAV", it) }
                }
            }.onFailure { AppLog.w("拉取 WebDAV 备份失败", it) }
        }
        // 只按有效时间戳取最新;缺 updatedAt(旧备份)视为最旧
        return candidates.maxByOrNull { it.data.updatedAt }
    }

    /**
     * 把本机数据推到所有开启的通道。
     * 一个通道失败不影响另一个 —— 两个都失败才算真失败(抛出第一个异常)。
     *
     * ## 空数据保护
     * 本地一条记录都没有时**拒绝覆盖云端**。场景:用户换了新手机,
     * 登录 GitHub 后自动同步触发 —— 此时本机是空的,如果直接推,
     * 云端那份完整备份就被空数据覆盖,用户原设备上的进度再也拿不回来。
     * 正确行为是让调用方走"拉取"分支(云端有数据就恢复)。
     */
    private suspend fun pushAll(s: SettingsStore, cfg: UiSettings): String {
        // 推之前确保本地数据已经落盘(JsonStore 的普通写是异步的,
        // 同步推的是 SyncData.build() 采的内存态,但 flush 能暴露写盘错误)
        LibraryStore.flush()
        FavoriteStore.flush()
        HistoryStore.flush()
        SearchHistoryStore.flush()
        // AttachmentStore / VetoStore / SeriesStore 也走 JsonStore 的异步写,必须一起 flush。
        // 漏了它们不影响 SyncData.build()(它读内存态),但会让
        // "导出瞬间磁盘比内存旧"这件事悄悄成立 —— 一旦进程紧接着被杀,
        // 备份里有的数据在磁盘上反而没有,恢复时就对不上了。
        AttachmentStore.flush()
        VetoStore.flush()
        SeriesStore.flush()
        val data = SyncData.build(cfg)
        val localIsEmpty = data.favorites.isEmpty() &&
            data.library.isEmpty() &&
            data.history.isEmpty() &&
            data.attachments.isEmpty()
        if (localIsEmpty) {
            return "本机没有可同步的数据,已跳过上传(避免覆盖云端备份)"
        }
        val json = SyncData.toJson(data)
        var pushed = 0
        val errors = mutableListOf<String>()

        if (cfg.githubToken.isNotBlank() && cfg.githubSyncEnabled) {
            runCatching {
                val id = GitHubSync.push(cfg.githubToken, cfg.gistId, json)
                if (id != cfg.gistId) s.setGistId(id)
                pushed++
            }.onFailure {
                AppLog.w("推送 GitHub 失败", it)
                errors += "GitHub:${it.message}"
            }
        }
        if (cfg.webdavEnabled && cfg.webdavUrl.isNotBlank() && cfg.webdavUser.isNotBlank()) {
            runCatching {
                WebDavSync.push(cfg.webdavUrl, cfg.webdavUser, cfg.webdavPassword, json)
                pushed++
            }.onFailure {
                AppLog.w("推送 WebDAV 失败", it)
                errors += "WebDAV:${it.message}"
            }
        }
        return when {
            pushed > 0 -> "已同步到云端($pushed 个通道)"
            errors.isNotEmpty() -> "同步失败:${errors.joinToString("; ")}"
            else -> "未配置可用的云同步通道"
        }
    }

    /**
     * 清除本机全部可同步数据(设置页的「清空云端与本机」用)。
     * 用 NonCancellable 保证页面退出也能跑完。
     */
    suspend fun clearAll() = withContext(NonCancellable) {
        FavoriteStore.replaceAll(emptyList())
        HistoryStore.replaceAll(emptyList())
        SearchHistoryStore.replaceAll(emptyList())
        DownloadManager.replaceRecords(emptyList())
        LibraryStore.replaceAll(emptyList())
        AttachmentStore.replaceAll(emptyList())
        SeriesStore.replaceAll(emptyList())
        VetoStore.replaceAll(emptyList())
    }
}
