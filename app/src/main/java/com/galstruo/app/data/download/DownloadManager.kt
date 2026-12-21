package com.galstruo.app.data.download

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import androidx.core.content.ContextCompat
import com.galstruo.app.GalAetherApp
import com.galstruo.app.core.AppLog
import com.galstruo.app.data.archive.SmartArchive
import com.galstruo.app.data.network.NetConfig
import com.galstruo.app.data.shinnku.ShinnkuFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** 下载状态 */
enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, ERROR }

/** 单个下载任务 */
data class DownloadTask(
    val id: String,
    val fileName: String,
    val typeLabel: String,
    val url: String,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val state: DownloadState = DownloadState.QUEUED,
    val error: String? = null,

    /**
     * 发起这次下载的游戏 gid / 游戏名。
     *
     * 详情页发起下载时把自己的身份带上，完成写记录时透传进
     * [DownloadRecord] —— 这样下载页才能：
     * - 点击跳回那个游戏
     * - 让游戏库知道「这个游戏下载过」（显示「开始」按钮）
     *
     * 从别处发起的下载（比如直接贴直链）这两个是 null。
     */
    val gid: Long? = null,
    val gameName: String? = null,

    /**
     * 游戏封面 URL。
     *
     * ## 为什么必须透传
     * 下载完成后会往游戏库插一条记录（`SmartArchive.registerToLibrary`）。
     * 如果这里不带封面，那条记录的 `coverUrl` 就是 null ——
     * 用户在游戏库里看到的是**一片灰色占位块**，认不出是哪个游戏。
     *
     * 封面在下载那一刻是已知的（详情页的 `seed().coverUrl`），
     * 只是之前没往下传。
     */
    val coverUrl: String? = null,

    /**
     * 下载这个直链必须带的请求头。
     *
     * ## 为什么必须存在
     * 网盘直链不是裸 URL 就能下。蓝奏云不带 `Referer` 会返回一段 HTML，
     * 百度不用 `netdisk` 前缀的 UA 直接 403。
     *
     * 所以解析完不能只把 URL 交给下载器 —— 必须把"用什么身份去请求"一起交。
     * 存成 `Map` 而不是几个具名字段，是因为不同网盘需要的头不一样
     * （有的要 Cookie，有的要 x-share-token）。
     *
     * 请求头只保留在加密的待下载队列里，不进入历史或云备份。链接过期仍需重新解析。
     */
    val headers: Map<String, String> = emptyMap(),
    val bytesPerSecond: Long = 0,
    val retryNumber: Int = 0,
    val archiving: Boolean = false,
) {
    val inProgress: Boolean get() = archiving || state == DownloadState.QUEUED ||
        state == DownloadState.DOWNLOADING || state == DownloadState.PAUSED
    val progress: Float
        get() = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f
}

/** 下载记录(持久化,重启 App 后仍可在"下载管理"中看到) */
data class DownloadRecord(
    val url: String,
    val fileName: String,
    val typeLabel: String,
    val fileSize: Long = 0,
    val time: Long = 0,
    val state: String = "DONE",   // DONE / ERROR
    val archived: Boolean = false, // 已归档(复制到下载目录/已解压),源文件可能已删除
    val error: String? = null,

    // ============================================================
    // 来源游戏（用户报的 bug：「下载好的 gal 在游戏库不显示 / 点不进详情页」）
    // ============================================================
    //
    // ## 为什么之前做不到
    // 这个 record 只记了 `fileName`（比如 `xxx.7z`）和 `url`。
    // 但从「文件名」**反推不出是哪个游戏** —— 文件名是资源包的名字，
    // 不是游戏名，而且用户下载的时候明明是在某个游戏的详情页里点的。
    //
    // 信息在下载那一刻是**已知的**（详情页知道自己的 gid），
    // 只是没存下来。于是下载页无法：
    // - 点击跳回那个游戏
    // - 把这条下载跟游戏库里的条目关联起来（→ 游戏库看不到「开始」按钮）
    //
    // ## 现在存下来
    // 默认 null 表示「来源未知」（旧版本的记录、或从别处发起的下载）。
    // 读取时用 `?: ` 兜底，不需要数据迁移。
    /** 发起下载的游戏 gid（月幕 GA 编号）。null = 未知来源 */
    val gid: Long? = null,

    /** 发起下载时的游戏名（用于在下载卡片上显示「来自 xxx」） */
    val gameName: String? = null,

    /** 游戏封面 URL（透传给游戏库条目，否则库里是灰块） */
    val coverUrl: String? = null,

    // ============================================================
    // 文件最终所在位置（1.7.2：用户报「选了下载目录，文件还是下到原来的地方」）
    // ============================================================
    //
    // 以前文件永远在应用私有目录 downloads/ 里，压缩包更是直接跳过「复制到
    // 用户选的目录」这一步。现在下载完成后会把文件搬到用户选的目录，
    // 这里记下搬过去之后的**真实路径**，解压 / 打开 / 判断文件是否还在都看它。
    //
    // ## 为什么必须可空
    // Gson 反序列化不走 Kotlin 构造函数，旧 JSON 没有这个字段时读出来是 null，
    // 不是默认值。null 正好表示「旧记录 / 文件仍在应用私有目录」，语义安全。
    /** 文件搬到用户目录后的绝对路径。null = 仍在应用私有目录（或旧版本记录） */
    val savedPath: String? = null,

    /**
     * 通过系统文件夹接口（SAF）写入时得到的 content:// 地址。
     * 应用按路径读不到用户文件夹时，解压 / 打开就靠它。null = 没有（同样必须可空，理由同上）
     */
    val savedUri: String? = null,
    val preparedPath: String? = null,
) {
    val id: String get() = url.hashCode().toString()

    /** 能不能点进详情页 */
    val hasGame: Boolean get() = gid != null && gid > 0

    /**
     * 有没有游戏库条目可以关联（解压后自动挂到游戏库）。
     * 比 [hasGame] 宽：负数 gid 的「未识别」条目也算 —— 它在游戏库里，只是没有详情页。
     */
    val linksLibrary: Boolean get() = gid != null && gid != 0L
}

/**
 * 下载管理器:OkHttp + HTTP Range 断点续传。
 * 任务状态与下载记录通过 StateFlow 暴露,前台服务与界面共同观察。
 */
object DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    private val gson = Gson()

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records

    /** 正在执行的网络请求,用于取消 */
    private val activeCalls = ConcurrentHashMap<String, okhttp3.Call>()

    private fun recordsFile(): File = File(GalAetherApp.appContext.filesDir, "download_records.json")

    /** 由 Application 的 IO 启动任务调用，恢复队列前要先拿到完整的历史记录。 */
    @Synchronized
    fun loadRecords() {
        val f = recordsFile()
        if (!f.exists()) return
        try {
            val list = gson.fromJson<List<DownloadRecord>>(
                f.readText(), object : TypeToken<List<DownloadRecord>>() {}.type,
            ) ?: emptyList()
            _records.value = (_records.value + list).distinctBy { it.url }
        } catch (e: Exception) {
            AppLog.w("读取下载记录失败，历史记录可能丢失", e)
        }
    }

    /** 有的系统不会自动重建前台服务，下一次打开应用时补一次恢复。 */
    fun restartIfPending() {
        scope.launch {
            if (PendingDownloads.ids().none { it !in tasks.value }) return@launch
            val context = GalAetherApp.appContext
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            }.onFailure { AppLog.w("等待下次打开应用恢复下载", it) }
        }
    }

    internal suspend fun restorePending() = withContext(Dispatchers.IO) {
        val pending = PendingDownloads.ids().filterNot { it in tasks.value }
        if (pending.isEmpty()) return@withContext
        GalAetherApp.bootJob.join()
        for (id in pending) {
            val task = PendingDownloads.load(id) ?: continue
            currentCoroutineContext().ensureActive()
            synchronized(this@DownloadManager) {
                if (id !in _tasks.value) {
                    val restored = task.copy(downloadedBytes = fileOf(task).length(), bytesPerSecond = 0, retryNumber = 0)
                    if (restored.state == DownloadState.PAUSED || restored.state == DownloadState.ERROR) {
                        set(id, restored)
                    } else enqueue(restored.copy(state = DownloadState.QUEUED, error = null), restored = true)
                }
            }
        }
    }

    /**
     * 保存下载记录。
     *
     * ## 为什么必须原子写
     * 旧实现是 `recordsFile().writeText(...)` —— 直接覆盖目标文件。
     * 写到一半进程被杀（用户强制停止、系统低内存、下载页正在滚动时
     * 又恰好完成一个任务）→ 文件变成半截 JSON → 下次启动
     * `loadRecords` 解析失败 → **整份下载历史静默消失**。
     *
     * 而且 `catch (_: Exception) {}` 把这个失败也吞掉了，日志里什么都没有。
     *
     * 现在写临时文件再 rename（同目录 rename 在 POSIX 上是原子的），
     * 要么旧内容要么新内容，不存在"半截"。
     */
    @Synchronized
    private fun saveRecords() {
        val target = recordsFile()
        val tmp = File(target.parentFile, target.name + ".tmp")
        try {
            tmp.writeText(gson.toJson(_records.value))
            if (!tmp.renameTo(target)) {
                // renameTo 在部分文件系统上会失败（目标已存在且不可替换）
                target.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (e: Exception) {
            AppLog.w("保存下载记录失败", e)
            runCatching { tmp.delete() }
        }
    }

    @Synchronized
    private fun upsertRecord(record: DownloadRecord) {
        val list = _records.value.filterNot { it.url == record.url }.toMutableList()
        list.add(0, record)
        _records.value = list
        saveRecords()
    }

    /** 归档完成(复制/解压成功后调用,源文件可能已删除) */
    fun markArchived(url: String) {
        val rec = _records.value.find { it.url == url } ?: return
        upsertRecord(rec.copy(archived = true))
    }

    /** 删除记录(并清理残留源文件) */
    @Synchronized
    fun removeRecord(url: String) {
        val rec = _records.value.find { it.url == url } ?: return
        if (_tasks.value[rec.id]?.inProgress == true) return
        discardPrivate(rec)
        _records.value = _records.value.filterNot { it.url == url }
        saveRecords()
    }

    private fun discardPrivate(rec: DownloadRecord) {
        val task = _tasks.value[rec.id]
        if (task == null || task.url == rec.url) {
            _tasks.value = _tasks.value - rec.id
            PendingDownloads.remove(rec.id)
        }
        if (ownsPrivateFile(rec)) deletePartial(privateFile(rec))
    }

    internal fun ownsPrivateFile(rec: DownloadRecord): Boolean {
        val file = privateFile(rec)
        if (rec.archived || !file.isFile) return false
        if (_tasks.value.values.any { it.url != rec.url && fileOf(it) == file }) return false
        val source = File(file.parentFile, file.name + ".src")
        return runCatching { source.isFile && source.readText().trim() == rec.url }.getOrDefault(false)
    }

    private fun deletePartial(file: File) {
        file.delete()
        File(file.parentFile, file.name + ".src").delete()
        File(file.parentFile, file.name + ".etag").delete()
    }

    @Synchronized
    fun clearDoneRecords() {
        val done = _records.value.filter { it.state == "DONE" && _tasks.value[it.id]?.inProgress != true }
        done.forEach(::discardPrivate)
        _records.value = _records.value - done.toSet()
        saveRecords()
    }

    fun replaceRecords(list: List<DownloadRecord>) {
        _records.value = list
        saveRecords()
    }

    /**
     * 记录对应的文件：优先用户目录里的那份（[DownloadRecord.savedPath]），
     * 不存在时退回应用私有目录。
     */
    fun recordFile(record: DownloadRecord): File {
        record.savedPath?.let { path ->
            val f = File(path)
            if (f.isFile) return f
        }
        return privateFile(record)
    }

    /** 记录在应用私有下载目录里的那份文件（不管有没有搬走） */
    fun privateFile(record: DownloadRecord): File =
        fileOf(DownloadTask(record.id, record.fileName, record.typeLabel, record.url))

    /**
     * 文件已成功搬到用户目录：记下真实路径 / content 地址并标记已归档。
     * 只在**校验过长度**之后调用。
     */
    fun markSaved(url: String, path: String?, uri: String?) {
        val rec = _records.value.find { it.url == url } ?: return
        upsertRecord(rec.copy(savedPath = path, savedUri = uri, archived = true))
    }

    @Synchronized
    internal fun markPrepared(record: DownloadRecord, path: String) {
        val current = _records.value.find { it.url == record.url && it.time == record.time && it.gid == record.gid } ?: return
        upsertRecord(current.copy(preparedPath = path))
    }

    /**
     * 下载完成后重新认定了「这个文件到底是哪部游戏」（见 DownloadGameResolver）：
     * 改写任务和记录里的 gid / 游戏名 / 封面。之后解压、关联游戏库都按新的来。
     *
     * gid 为负数 = 「未识别」条目（月幕上查不到），在游戏库里但没有详情页。
     */
    fun setRecordGame(url: String, gid: Long, gameName: String?, coverUrl: String?) {
        _tasks.value.forEach { (taskId, t) ->
            if (t.url == url && (t.gid != gid || t.gameName != gameName || t.coverUrl != coverUrl)) {
                set(taskId, t.copy(gid = gid, gameName = gameName, coverUrl = coverUrl))
            }
        }
        val rec = _records.value.find { it.url == url } ?: return
        if (rec.gid == gid && rec.gameName == gameName && rec.coverUrl == coverUrl) return
        upsertRecord(rec.copy(gid = gid, gameName = gameName, coverUrl = coverUrl))
    }

    /**
     * 游戏库里把一个条目「改成正确的游戏」之后（LibraryStore.rekey），
     * 把所有挂在旧 gid 上的下载任务 / 记录改到新游戏名下 ——
     * 否则下载页的「来自」还指着旧游戏，点进去是错的详情页。
     *
     * 返回改动的记录条数。
     */
    fun rekeyGame(oldGid: Long, newGid: Long, gameName: String?, coverUrl: String?): Int {
        if (oldGid == 0L || newGid == 0L || oldGid == newGid) return 0
        _tasks.value.forEach { (taskId, t) ->
            if (t.gid == oldGid) {
                set(taskId, t.copy(gid = newGid, gameName = gameName ?: t.gameName, coverUrl = coverUrl ?: t.coverUrl))
            }
        }
        val (list, changed) = rekeyRecordList(_records.value, oldGid, newGid, gameName, coverUrl)
        if (changed > 0) {
            _records.value = list
            saveRecords()
        }
        return changed
    }
    /** 开始下载一个资源文件(同 URL 已在任务列表中则忽略) */
    fun start(
        file: ShinnkuFile,
        gid: Long? = null,
        gameName: String? = null,
        gameCover: String? = null,
    ) {
        val url = file.downloadUrl()
        val id = url.hashCode().toString()
        enqueue(
            DownloadTask(
                id = id,
                fileName = file.fileName,
                typeLabel = file.type.label,
                url = url,
                gid = gid,
                gameName = gameName,
                coverUrl = gameCover,
            )
        )
        // 启动前台服务,显示下载通知
    }

    /**
     * 从一个**任意直链**开始下载。
     *
     * ## 什么时候用
     * 网盘解析（[com.galstruo.app.data.netdisk.NetdiskResolver]）拿到的是
     * 网盘 CDN 的直链，它不是 [ShinnkuFile] 那种"路径派生 URL"的东西，
     * 所以没法走上面那个重载。
     *
     * ## 为什么不做成独立的管理器
     * 下载进度、断点续传、前台服务通知、失败重试、归档整理 —— 这些都和源无关。
     * 复制一份只为了接受不同参数，会让两条下载链路的状态互相看不见
     * （用户在下载页会看到两个割裂的列表）。
     *
     * @param fileName 真实文件名。解析器通常能给到，拿不到就用游戏名 + 通用后缀
     * @param typeLabel 显示在下载页的类型标签，如"网盘"
     */
    /**
     * 从一个**任意直链**开始下载。
     *
     * @param headers 下载时必须带的请求头。网盘直链必须传，
     *   否则会 403 或下载到一段 HTML（详见 [DownloadTask.headers]）
     */
    fun startDirect(
        url: String,
        fileName: String,
        typeLabel: String = "网盘",
        headers: Map<String, String> = emptyMap(),
        /** 发起下载的游戏 gid（详情页传进来，用于下载页跳回详情 + 游戏库关联） */
        gid: Long? = null,
        gameName: String? = null,
        /** 游戏封面，透传到 DownloadRecord 与游戏库条目 */
        gameCover: String? = null,
    ) {
        require(url.isNotBlank()) { "下载链接为空，请重新打开资源页或换一个资源" }
        require(fileName.isNotBlank()) { "下载文件名为空，请重新打开资源页" }
        val id = url.hashCode().toString()
        enqueue(
            DownloadTask(
                id = id,
                fileName = fileName,
                typeLabel = typeLabel,
                url = url,
                headers = headers,
                gid = gid,
                gameName = gameName,
                coverUrl = gameCover,
            )
        )
    }

    /** 重新下载(失败后重试) */
    @Synchronized
    fun pause(id: String) {
        val task = _tasks.value[id] ?: return
        if (task.state != DownloadState.QUEUED && task.state != DownloadState.DOWNLOADING) return
        workers[id]?.cancel()
        activeCalls.remove(id)?.cancel()
        val paused = task.copy(state = DownloadState.PAUSED, bytesPerSecond = 0, retryNumber = 0)
        set(id, paused)
        scope.launch { PendingDownloads.save(paused) { _tasks.value[id] === paused } }
    }

    @Synchronized
    fun retry(id: String) {
        val task = _tasks.value[id] ?: return
        if (task.state != DownloadState.PAUSED && task.state != DownloadState.ERROR) return
        val last = workers[id]
        if (last != null) {
            scope.launch {
                last.join()
                if (_tasks.value[id] === task) retry(id)
            }
        } else enqueue(task.copy(state = DownloadState.QUEUED, error = null, bytesPerSecond = 0, retryNumber = 0))
    }

    /**
     * 从下载记录重试(记录里没有内存任务时用)。
     *
     * ## 为什么不能只靠 record 重建任务
     * [DownloadRecord] 里**没有 headers** —— 这是有意的（见 [DownloadTask.headers]：
     * 直链和请求头都是当次解析的产物，不持久化）。
     *
     * 但旧实现是直接 `DownloadTask(record.id, record.fileName, ..., record.url)`，
     * 于是网络恢复后点"重试"**一定 403**：蓝奏要 Referer、百度要 netdisk UA、
     * 夸克要 Cookie，一个都没有。
     *
     * 现在的策略：
     * - 内存里还有同 URL 的任务 → 复用它的 headers（最常见：本次运行内失败后重试）
     * - 没有（App 重启过）→ 只能裸重试，但**明确告诉用户**重新解析更可靠
     */
    fun retryRecord(record: DownloadRecord) {
        val inMemory = _tasks.value[record.id]
        val task = DownloadTask(
            id = record.id,
            fileName = record.fileName,
            typeLabel = record.typeLabel,
            url = record.url,
            // 关键：把内存里那次解析拿到的请求头带回来
            headers = inMemory?.headers ?: emptyMap(),
            gid = record.gid ?: inMemory?.gid,
            gameName = record.gameName ?: inMemory?.gameName,
            // 失败重试也要保留封面，否则重试完成后重新建库会变成灰色占位图。
            coverUrl = record.coverUrl ?: inMemory?.coverUrl,
        )
        enqueue(task)
    }

    /**
     * 取消下载。
     *
     * **保留记录并标记为已取消**,不删除记录 —— 旧实现把文件和记录一起删掉,
     * 于是「下载管理」页里条目彻底消失,用户误点一次取消后连"我曾经下过这个"
     * 都看不到,只能重新去搜资源(合集动辄几个 GB)。
     * 现在取消后该条目会留在列表里,可以重试或手动删除。
     */
    @Synchronized
    fun cancel(id: String) {
        val task = _tasks.value[id]
        if (task?.state == DownloadState.DONE) return
        workers[id]?.cancel()
        PendingDownloads.remove(id)

        activeCalls.remove(id)?.cancel()
        task?.let {
            runCatching { deletePartial(fileOf(it)) }
            // 记录改为 CANCELLED(不删),让用户能重试
            val idx = _records.value.indexOfFirst { r -> r.url == it.url }
            if (idx >= 0) {
                val old = _records.value[idx]
                val list = _records.value.toMutableList()
                list[idx] = old.copy(state = "CANCELLED", archived = false)
                _records.value = list
                saveRecords()
            }
        }
        _tasks.value = _tasks.value - id
    }

    private val workers = mutableMapOf<String, Job>()
    private val slots = Semaphore(3)
    private class PermanentFailure(message: String) : IOException(message)

    @Synchronized
    private fun enqueue(request: DownloadTask, restored: Boolean = false) {
        val id = request.id
        if (id in workers) return
        val name = safeFileName(request.fileName)
        val occupied = (_tasks.value.values.filter { it.url != request.url }.map { it.fileName } +
            _records.value.filter { it.url != request.url }.map { it.fileName })
            .map { safeFileName(it).lowercase() }.toSet()
        var candidate = name
        var serial = 1
        while (!restored && (candidate.lowercase() in occupied ||
                candidate.lowercase().removeSuffix(".etag").removeSuffix(".src") in occupied ||
                candidate.lowercase() + ".src" in occupied || candidate.lowercase() + ".etag" in occupied)) {
            candidate = safeFileName("(${++serial}) $name")
        }
        val task = if (candidate != name) request.copy(fileName = candidate) else request
        set(id, task)
        val context = GalAetherApp.appContext
        try {
            if (!restored) ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        } catch (e: RuntimeException) {
            recordFailure(task, "请在应用前台重新开始下载")
            return
        }
        val worker = scope.launch(start = CoroutineStart.LAZY) {
            if (!restored) PendingDownloads.save(task) { isActive }
            var failures = 0
            while (isActive) {
                val generation = networkGeneration.value
                try {
                    slots.withPermit { run(id, failures) }
                    break
                } catch (retry: Reconnect) {
                    failures = retry.failures
                    // 等待时不占并发槽。Wi-Fi 与移动数据切换后立即重连。
                    if (retry.serverDelay > 0L) kotlinx.coroutines.delay(retry.serverDelay)
                    val remaining = retry.waitMs - retry.serverDelay
                    if (remaining > 0L) withTimeoutOrNull(remaining) {
                        networkGeneration.first { it != generation }
                    }
                }
            }
        }
        workers[id] = worker
        worker.invokeOnCompletion { synchronized(this@DownloadManager) { workers.remove(id, worker) } }
        worker.start()
    }

    private fun recordFailure(task: DownloadTask, message: String) {
        val failed = task.copy(state = DownloadState.ERROR, error = message, bytesPerSecond = 0)
        set(task.id, failed)
        scope.launch { PendingDownloads.save(failed) { _tasks.value[task.id] === failed } }
        upsertRecord(DownloadRecord(task.url, task.fileName, task.typeLabel, fileOf(task).length(),
            System.currentTimeMillis(), state = "ERROR", error = message, gid = task.gid,
            gameName = task.gameName, coverUrl = task.coverUrl))
    }

    private val networkGeneration = MutableStateFlow(0L)
    internal fun networkAvailable() { networkGeneration.value++ }
    internal fun networkLost() {
        // Interrupt reads on the dead transport, leaving jobs and partial files intact.
        activeCalls.values.forEach { it.cancel() }
    }

    private class Reconnect(val failures: Int, val waitMs: Long, val serverDelay: Long) : IOException()
    private fun offline(): Boolean = runCatching {
        GalAetherApp.appContext.getSystemService(ConnectivityManager::class.java).activeNetwork == null
    }.getOrDefault(false)

    private suspend fun run(id: String, attempt: Int) {
        val task = _tasks.value[id] ?: return
        val dest = fileOf(task)
        val before = dest.length()
        var retryAfterMs = 0L
        setActive(id, task.copy(state = DownloadState.DOWNLOADING, error = null, retryNumber = 0))

        try {
            // ============================================================
            // 断点续传：只有当磁盘上那个文件**确实是这个 URL 下的**才续
            // ============================================================
            //
            // 目录按文件名存，任务按 URL hash 编号 —— 两个不同的 URL
            // 完全可能落到同一个文件名上（同一部作品从不同网盘下）。
            // sidecar 文件记着"上次是哪个 URL 写进来的"，对不上就重头来，
            // 否则会把两段不同来源的字节拼成一个看起来正常、其实坏掉的文件。
            val sidecar = File(dest.parentFile, dest.name + ".src")
            val sameSource = runCatching {
                sidecar.exists() && sidecar.readText().trim() == task.url
            }.getOrDefault(false)

            if (!sameSource && dest.exists()) {
                // 来源不同（或旧版本没有 sidecar）：不能续，直接清掉重下
                if (!dest.delete() && dest.exists()) throw PermanentFailure("无法清理不完整的文件")
            }
            sidecar.writeText(task.url)

            val size = dest.length()
            val resumeTag = if (size > 0) readResumeTag(dest)?.takeIf {
                it.isNotBlank() && !it.startsWith("W/")
            } else null
            // Without a version validator we cannot safely splice two responses.
            // Keep the previous partial until a fresh body has actually arrived.
            val existing = if (resumeTag != null) size else 0L

            val request = Request.Builder()
                .url(task.url)
                // 默认 UA 是浏览器标识；如果解析器给了专用 UA（百度必须用 netdisk 前缀），
                // 下面的 headers 会覆盖它
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
                // ============================================================
                // 网盘直链必须带的请求头
                // ============================================================
                //
                // 不带的后果（接口文档 §10 第 1 条）：
                // 403，或者"下载成功"但文件其实是一段 HTML 错误页 ——
                // 后者更麻烦，因为用户会以为下完了，打开才发现是 4KB 的网页。
                //
                // 所以这些头必须**每一个分片请求都带**，不是只有第一个。
                // 这里在 Request.Builder 上统一加，Range 请求会自动继承。
                .apply {
                    task.headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                // ============================================================
                // 续传的正确性
                // ============================================================
                //
                // ## 为什么不能只看 `dest.exists()`
                // 目录是**按文件名**存的，而任务是**按 URL hash** 编号的。
                // 于是同一部作品从不同网盘下（或同一个盘重新解析出不同直链）时：
                // 文件名一样 → `dest` 是同一个文件 → 但里面是**上一次**的内容。
                // 旧代码直接 `existing = dest.length()` 然后发 `Range`，
                // 服务端从一半处接着给字节 —— 结果是一个拼接的坏文件，
                // 而且 `Correctness` 上看不出来（长度甚至可能刚好对上）。
                //
                // 现在用 sidecar 记录"这个文件是哪个 URL 下的"。对不上就重头下。
                .apply {
                    removeHeader("Range")
                    removeHeader("If-Range")
                    header("Accept-Encoding", "identity")
                    if (existing > 0) {
                        header("Range", "bytes=$existing-")
                        // 让服务端在文件已变更时回 200 全量而不是 206 半截
                        resumeTag?.let { header("If-Range", it) }
                    }
                }
                .build()
            val call = currentClient().newCall(request)
            activeCalls[id] = call
            currentCoroutineContext().ensureActive()
            call.execute().use { resp ->
                when {
                    resp.code == 416 -> {  // 已完整
                        // 416 = 请求的 Range 起点 >= 文件总长。
                        // 但"已有的本地文件比服务端文件还大"也会走到这里 ——
                        // 那是上次拼接坏了的残file，直接当"已完成"会交付一个坏包。
                        // 这里用 Content-Range 的总长校验一下。
                        val remoteTotal = resp.header("Content-Range")
                            ?.substringAfterLast('/')?.toLongOrNull()
                        val tag = resp.header("ETag") ?: resp.header("Last-Modified")
                        if (confirmedComplete(existing, remoteTotal, resumeTag, tag)) {
                            finish(id, task, existing)
                        } else {
                            // 本地文件不可信：清掉重来
                            if (!dest.delete() && dest.exists()) throw PermanentFailure("无法清理不完整的文件")
                            throw IOException(
                                "本地残留文件与服务器的文件不一致（已清理），请重新点下载"
                            )
                        }
                        return
                    }

                    resp.code != 200 && resp.code != 206 ->
                        if (resp.code in listOf(408, 429, 500, 502, 503, 504)) {
                            retryAfterMs = (resp.header("Retry-After")?.toLongOrNull() ?: 0L)
                                .coerceIn(0L, 3600L) * 1000L
                            throw IOException("服务暂时不可用")
                        }
                        else throw PermanentFailure("HTTP ${resp.code}")

                    else -> {
                        val body = resp.body ?: throw IOException("响应为空")
                        if (resp.header("Content-Type")?.startsWith("text/html", true) == true)
                            throw PermanentFailure("链接返回了网页，请重新获取直链")
                        val total = if (resp.code == 206) {
                            val range = resp.header("Content-Range").orEmpty()
                            val expected = resumeTotal(range, existing, body.contentLength())
                            val tag = resp.header("ETag") ?: resp.header("Last-Modified")
                            if (expected == null || !canAppendRange(existing, resumeTag, tag)) {
                                if (!dest.delete() && dest.exists()) throw PermanentFailure("无法清理过期文件")
                                throw IOException("续传位置已变化，请重新连接")
                            }
                            expected
                        } else body.contentLength()

                        var downloaded = if (resp.code == 206) existing else 0L

                        // 记下这次响应的 ETag/Last-Modified，下次续传带 If-Range，
                        // 服务端换了文件就会回 200 全量而不是 206 半截

                        RandomAccessFile(dest, "rw").use { raf ->
                            if (resp.code == 206 && existing > 0) raf.seek(existing) else raf.setLength(0)
                            saveResumeTag(dest, resp)
                            var lastTime = android.os.SystemClock.elapsedRealtime()
                            var lastReport = downloaded
                            val running = task.copy(state = DownloadState.DOWNLOADING, retryNumber = 0,
                                downloadedBytes = downloaded, totalBytes = total)
                            setActive(id, running)

                            body.byteStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    raf.write(buf, 0, n)
                                    downloaded += n
                                    val now = android.os.SystemClock.elapsedRealtime()
                                    val elapsed = now - lastTime
                                    if (elapsed >= 500) {
                                        currentCoroutineContext().ensureActive()
                                        setActive(id, running.copy(downloadedBytes = downloaded,
                                            bytesPerSecond = (downloaded - lastReport) * 1000 / elapsed))
                                        lastTime = now
                                        lastReport = downloaded
                                    }

                                }
                            }
                        }

                        // ============================================================
                        // 下完了但字节数对不上 → 明确失败，别写 DONE
                        // ============================================================
                        //
                        // 直链过期/被限流时服务端常常"正常返回 200"但内容是
                        // 一段 HTML 或空体。旧代码直接 `finish()` 当成成功，
                        // 用户会在下载页看到"已完成"，打开才发现是坏文件。
                        if (downloaded == 0L || total >= 0 && downloaded != total) {
                            throw IOException(
                                "下载不完整（$downloaded/$total 字节）。直链可能已过期，重新解析后再试"
                            )
                        }
                        finish(id, task, downloaded)
                    }
                }
            }
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (e is IOException && e !is PermanentFailure &&
                e !is javax.net.ssl.SSLHandshakeException && e !is javax.net.ssl.SSLPeerUnverifiedException &&
                e !is java.io.FileNotFoundException &&
                e.message?.contains("ENOSPC") != true && e.message?.contains("EACCES") != true) {
                val bytes = dest.length()
                val disconnected = offline()
                val retry = nextDownloadRetry(attempt, bytes > before, disconnected)
                if (retry != null) {
                    setActive(id, (_tasks.value[id] ?: return).copy(state = DownloadState.QUEUED,
                        downloadedBytes = bytes, bytesPerSecond = 0, retryNumber = retry.coerceAtLeast(1)))
                    val wait = maxOf(retryAfterMs, if (disconnected) 60000L else
                        (2000L shl (retry - 1).coerceIn(0, 5)).coerceAtMost(60000L))
                    throw Reconnect(retry, wait, retryAfterMs)
                }
            }

            synchronized(this) {
                if (workers[id]?.isActive == true) {
                    _tasks.value[id]?.let { recordFailure(it, e.message ?: "下载失败") }
                }
            }
        } finally {
            activeCalls.remove(id)
        }
    }

    // ============================================================
    // 续传标记（ETag / Last-Modified）
    // ============================================================

    /**
     * 把响应的 ETag 或 Last-Modified 存进 `<文件名>.etag`。
     * 下次带 `If-Range` 用 —— 服务端换过文件时会回 200 全量而不是 206 半截。
     */
    private fun saveResumeTag(dest: File, resp: okhttp3.Response) {
        val tag = resp.header("ETag")?.takeIf { it.isNotBlank() }
            ?: resp.header("Last-Modified")?.takeIf { it.isNotBlank() }
        val file = File(dest.parentFile, dest.name + ".etag")
        if (tag != null) file.writeText(tag) else file.delete()

    }

    private fun readResumeTag(dest: File): String? = runCatching {
        File(dest.parentFile, dest.name + ".etag")
            .takeIf { it.exists() }
            ?.readText()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** 下载完成:更新状态、写入记录、触发智能归档 */
    private fun finish(id: String, task: DownloadTask, downloaded: Long) {
        val done = synchronized(this) {
            if (workers[id]?.isActive != true) return
            val current = _tasks.value[id] ?: task
            current.copy(state = DownloadState.DONE, downloadedBytes = downloaded, totalBytes = downloaded,
                bytesPerSecond = 0, retryNumber = 0, archiving = true).also { set(id, it) }
        }
        try {
            upsertRecord(
                DownloadRecord(
                    url = done.url, fileName = done.fileName, typeLabel = done.typeLabel,
                    fileSize = downloaded, time = System.currentTimeMillis(), state = "DONE",
                    gid = done.gid, gameName = done.gameName, coverUrl = done.coverUrl,
                )
            )
            PendingDownloads.remove(id)
            SmartArchive.handleCompleted(id, done)
        } catch (e: Exception) {
            AppLog.w("文件已下载，自动归档未完成", e)
        } finally {
            synchronized(this) { _tasks.value[id]?.let { set(id, it.copy(archiving = false)) } }
        }
        if (task.gid != null) runCatching { SmartArchive.prepareDownloaded(GalAetherApp.appContext, task.url) }
            .onFailure { AppLog.w("下载完成，自动解压未启动", it) }
    }

    /**
     * 任务对应的保存文件(应用专属外部目录,无需存储权限)
     *
     * ## 文件名必须清洗的三件事
     * 1. **非法字符** —— `\ / : * ? " < > |` 在 FAT/exFAT 上非法，
     *    直接当文件名会 `FileNotFoundException: Invalid argument`
     * 2. **长度** —— 单个文件名超过 **255 字节**（不是字符！）就创建失败。
     *    中文按 UTF-8 是 3 字节/字，所以 85 个汉字就爆了。
     *    galgame 的资源名经常是「[社团] 作品名 汉化版 1.0 + 特典 + 攻略 (CV.xxx)」，
     *    随随便便超。之前只做了第 1 步，超长名必然失败。
     * 3. **空名 / 点目录** —— `.` 和 `..` 会被解析成目录。
     */
    fun fileOf(task: DownloadTask): File {
        val dir = File(GalAetherApp.appContext.getExternalFilesDir(null), "downloads")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, safeFileName(task.fileName))
    }

    /**
     * 把任意文件名变成**这个文件系统一定能创建**的名字。
     *
     * 超长时保留扩展名 —— 归档逻辑（[SmartArchive]）和 APK 安装都靠
     * 扩展名判断类型，截断把 `.7z` 截掉就全乱了。
     */
    internal fun safeFileName(raw: String): String {
        // 1. 非法字符 → _
        var name = raw.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim()

        // 2. 空名 / 纯点 → 兜底
        if (name.isEmpty() || name.all { it == '.' }) return "download"

        // 3. 长度：按 UTF-8 字节算，给 200 字节留余量（够 255 上限）
        val MAX_BYTES = 200
        if (name.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) return name

        // 拆出扩展名（最长 10 字符，避免把 "xxx.verylongext" 当成扩展名）
        val dot = name.lastIndexOf('.')
        val ext = if (dot > 0 && name.length - dot <= 11) name.substring(dot) else ""
        val stem = if (ext.isEmpty()) name else name.substring(0, dot)

        // 按字节裁 stem，别把一个 UTF-8 字符劈成半个
        val budget = MAX_BYTES - ext.toByteArray(Charsets.UTF_8).size
        val sb = StringBuilder()
        var used = 0
        for (ch in stem) {
            val n = ch.toString().toByteArray(Charsets.UTF_8).size
            if (used + n > budget) break
            sb.append(ch)
            used += n
        }
        val truncated = sb.toString().ifBlank { "download" }
        return truncated + ext
    }

    @Synchronized
    private fun setActive(id: String, task: DownloadTask) {
        if (workers[id]?.isActive == true) set(id, task)
    }

    @Synchronized

    private fun set(id: String, task: DownloadTask) {
        _tasks.value = _tasks.value + (id to task)
    }
}

/**
 * 把记录里挂在 [oldGid] 上的全部改到 [newGid]（顺序不变）。
 * 拆成顶层函数是为了单元测试不用初始化 DownloadManager（它要 Context）。
 * 新名字 / 封面为 null 时保留原来的。
 */
internal fun rekeyRecordList(
    records: List<DownloadRecord>,
    oldGid: Long,
    newGid: Long,
    gameName: String?,
    coverUrl: String?,
): Pair<List<DownloadRecord>, Int> {
    var changed = 0
    val out = records.map { r ->
        if (r.gid == oldGid) {
            changed++
            r.copy(gid = newGid, gameName = gameName ?: r.gameName, coverUrl = coverUrl ?: r.coverUrl)
        } else r
    }
    return out to changed
}

internal fun resumeTotal(range: String, offset: Long, length: Long): Long? {
    val match = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
        .matchEntire(range.trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    val total = match.groupValues[3].toLongOrNull() ?: return null
    return total.takeIf { start == offset && end >= start && end < total &&
        (length < 0 || length == end - start + 1) }
}


/** 只累计连续无进展的联网失败，断网不扣次数，收到新数据即重置。 */
internal fun nextDownloadRetry(previous: Int, advanced: Boolean, offline: Boolean): Int? = when {
    advanced -> 1
    offline -> previous
    previous >= 10 -> null
    else -> previous + 1
}

internal fun canAppendRange(offset: Long, saved: String?, current: String?): Boolean =
    offset == 0L || (!saved.isNullOrBlank() && !saved.startsWith("W/") && saved == current)

internal fun confirmedComplete(local: Long, remote: Long?, saved: String?, current: String?): Boolean =
    local > 0 && local == remote && canAppendRange(local, saved, current)
