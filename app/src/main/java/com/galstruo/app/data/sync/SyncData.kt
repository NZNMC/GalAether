package com.galstruo.app.data.sync

import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadRecord
import com.galstruo.app.data.library.Attachment
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteGame
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryEntry
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.local.SearchHistoryStore
import com.galstruo.app.data.series.SeriesGroup
import com.galstruo.app.data.series.SeriesStore
import com.google.gson.Gson

/**
 * 备份 / 云同步的统一数据结构。
 *
 * ## 三个必须守住的契约
 *
 * 1. **`updatedAt` 默认 0,不是"现在"**。
 *    旧实现写 `= System.currentTimeMillis()`,于是任何**缺这个字段的旧备份**
 *    解析出来都变成"此刻更新",必然大于本机 `lastSyncAt` —— 云同步每次都会
 *    判定"云端更新"然后覆盖本机。默认 0 表示"未知",由 [SyncManager] 决定如何对待。
 *
 * 2. **`version` 会被校验**。导入来自更新版本的备份时明确拒绝,
 *    而不是拿旧代码去解析不懂的结构然后清空用户数据。
 *
 * 3. **settings 只带偏好,不带凭据与本机通道配置**(见 [UiSettings.forBackup])。
 */
data class BackupData(
    val version: Int = CURRENT_VERSION,
    /** 0 = 未知(缺字段的旧备份)。云同步把它当作"不比本机新" */
    val updatedAt: Long = 0L,
    val favorites: List<FavoriteGame> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val downloadRecords: List<DownloadRecord> = emptyList(),
    val settings: UiSettings = UiSettings(),
    // ---- v2 ----
    val library: List<LibraryEntry> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val vetoTags: List<String> = emptyList(),
) {
    companion object {
        /** 当前格式版本。新增字段时 +1,并在 [SyncData.apply] 里做兼容处理 */
        const val CURRENT_VERSION = 2
    }
}

/**
 * 可安全进入备份/云端的设置子集 —— **白名单**,不是黑名单。
 *
 * 旧实现只清掉了 `githubToken` 与 `webdavPassword` 两个字段,
 * 但 `UiSettings` 里还躺着这些东西,它们全都被写进了备份文件:
 * - `webdavUser`(通常是注册邮箱)、`webdavUrl`(暴露用的哪家网盘/租户)
 * - `proxyHost`(可能是自建代理的出口 IP)
 * - `downloadUri`(本机 SAF 目录,可反推文件结构)
 * - `githubUser` / `githubAvatar` / `gistId`
 * - `onboardingDone`(跨设备同步会把新手引导翻回未完成)
 *
 * 白名单的好处:以后新增字段**默认不分享**,想分享必须显式加进来。
 */
fun UiSettings.forBackup(): UiSettings = UiSettings(
    // 外观
    themeMode = themeMode,
    dynamicColor = dynamicColor,
    seedHue = seedHue,
    fontSize = fontSize,
    listStyle = listStyle,
    animationsEnabled = animationsEnabled,
    // 内容
    showNsfw = showNsfw,
    spoilerGate = spoilerGate,
    showRadarInList = showRadarInList,
    showLibraryMeta = showLibraryMeta,
    vetoEnabled = vetoEnabled,
    hideLowHealth = hideLowHealth,
    showRunnerHint = showRunnerHint,
    showJapaneseNames = showJapaneseNames,
    // 首页区块
    showHomeResume = showHomeResume,
    pinnedGenres = pinnedGenres,
    showHomeDaily = showHomeDaily,
    showHomeHot = showHomeHot,
    showHomeForYou = showHomeForYou,
    showHomeLatest = showHomeLatest,
    showHomeRecent = showHomeRecent,
    skippedVersion = skippedVersion,
    // 以下一律不进入备份:
    // githubToken / githubUser / githubAvatar / githubClientId / gistId / githubSyncEnabled
    // webdavUrl / webdavUser / webdavPassword / webdavEnabled
    // proxyEnabled / proxyHost / proxyPort / downloadUri / onboardingDone / lastSyncAt
    //
    // ★ legalAcceptedAt / legalAcceptedVersion 也必须留在这里（本机事实）
    //
    // 理由：协议同意是**某台设备上某人点过**这件事，不是一项偏好设置。
    // 如果它能随云同步或备份文件迁移，用户在 A 设备同意过，B 设备就会
    // 静默跳过协议确认页 —— 那等于这套同意机制不存在。
    // 上面这个构造调用是**显式白名单**：没列出的字段自动取 UiSettings 默认值
    // （legalAcceptedAt = 0L），所以这里少写一行就是正确的行为。
    // 不要"补全"成 legalAcceptedAt = legalAcceptedAt —— 那会让它进备份。
    //
    // ★ nsfwAgeConfirmedAt / nsfwAgeConfirmVersion 同理，也**故意不写**。
    //
    // 它们和 legalAcceptedAt 是同一类东西：不是偏好，是**本机事实**。
    // 上面 `showNsfw = showNsfw` 是**对的**（"我想不想看限制级内容"是偏好，
    // 跨设备同步是预期行为），但"这台设备的使用者确认过成年"不能迁移。
    //
    // 若把它放进备份会发生什么：
    // ```
    //   A 手机：成年确认过 → 打开限制级 → 云同步
    //   新手机：登录同一账号恢复备份
    //   → nsfwAgeConfirmedAt 从云端带过来 != 0
    //   → 年龄确认对话框被跳过 → 这台设备从未看过任何年龄告知
    // ```
    // 那这套门禁对新设备就等于不存在。
    //
    // 偏好能过来、事实过不来的最终落点是
    // com.galstruo.app.core.NsfwPolicy.canShowNsfw：
    // 它要求 requested && isAgeConfirmed(...)，两条缺一不可。
)

/** 打包与回写的公共逻辑(手动备份和云同步都用它) */
object SyncData {

    private val gson = Gson()

    fun toJson(data: BackupData): String = gson.toJson(data)

    /** 解析失败返回 null(不是备份文件 / 格式损坏) */
    fun fromJson(json: String): BackupData? =
        runCatching { gson.fromJson(json, BackupData::class.java) }.getOrNull()

    /** 版本兼容检查:返回 null 表示可用,否则是给用户看的拒绝理由 */
    fun checkVersion(data: BackupData): String? =
        if (data.version > BackupData.CURRENT_VERSION) {
            "备份来自更新版本的 GalAether(v${data.version}),请先升级 App 再导入"
        } else {
            null
        }

    /**
     * 收集本机全部数据。凭据与本机通道配置通过 [forBackup] 白名单排除。
     * `updatedAt` 显式写当前时间 —— 这是**主动打包**时唯一该写时间的地方。
     */
    fun build(local: UiSettings): BackupData = BackupData(
        updatedAt = System.currentTimeMillis(),
        favorites = FavoriteStore.favorites.value,
        history = HistoryStore.history.value,
        searchHistory = SearchHistoryStore.keywords.value,
        downloadRecords = DownloadManager.records.value.map { it.copy(preparedPath = null) },
        settings = local.forBackup(),
        library = LibraryStore.entries.value,
        attachments = AttachmentStore.all.value,
        series = SeriesStore.manual.value.values.toList(),
        vetoTags = VetoStore.tags.value.toList(),
    )

    /**
     * 把备份数据合并回本机,返回合并后的设置。
     *
     * ## 为什么是合并而不是替换
     * 旧实现整体替换,于是「云端旧数据覆盖本机新数据」是必然会发生的。
     * 现在按 gid / id 做**并集 + 新者优先**:
     * - 同一个 gid,`updatedAt` 更新的赢;
     * - 本机独有的条目保留;
     * - 时长取两者较大值(时长只会变多,不该因同步缩水)。
     *
     * @param restorePreferences 是否同时套用备份里的设置。
     *   手动导入备份时为 true;云同步时也允许,因为 [forBackup] 已经排除了
     *   凭据与通道配置,覆盖偏好是跨设备同步的预期行为。
     */
    suspend fun apply(
        data: BackupData,
        local: UiSettings,
        settings: SettingsStore,
        restorePreferences: Boolean = true,
    ): UiSettings {
        FavoriteStore.replaceAll(mergeFavorites(data.favorites, FavoriteStore.favorites.value))
        HistoryStore.replaceAll(mergeHistory(data.history, HistoryStore.history.value))
        SearchHistoryStore.replaceAll(
            (data.searchHistory + SearchHistoryStore.keywords.value).distinct()
        )
        DownloadManager.replaceRecords(
            (DownloadManager.records.value.filter { it.preparedPath != null } +
                data.downloadRecords.map { it.copy(preparedPath = null) } +
                DownloadManager.records.value).distinctBy { it.url }
        )
        LibraryStore.replaceAll(mergeLibrary(data.library, LibraryStore.entries.value))
        AttachmentStore.replaceAll(
            (data.attachments + AttachmentStore.all.value).distinctBy { it.id }
        )
        SeriesStore.replaceAll(
            (data.series + SeriesStore.manual.value.values).distinctBy { it.key }
        )
        // ============================================================
        // 一票否决标签:无条件合并(空列表也走一遍)
        // ============================================================
        //
        // 旧实现是 `if (data.vetoTags.isNotEmpty()) { ... }` —— 分支是多余的:
        // 传空列表时下面的并集就是本机值本身,结果完全相同。
        // 去掉分支只是让"这里没有特例"这件事写在代码里。
        //
        // ## 已知设计边界(不是 bug,写在这里避免以后被当成 bug 改)
        // 合并语义是**并集** remote ∪ local,不是覆盖。
        // 所以「在 A 设备取消某个否决标签」不会传播到 B 设备 ——
        // B 的本地标签仍在并集里。这是刻意的安全方向:
        // 否决标签的作用是"绝对不出现",漏删只是多隐藏一部,
        // 误删则会直接把用户明确屏蔽的内容重新推回列表。两害相权取前者。
        // 想真正清空,用设置页的「清空云端与本机」([SyncManager.clearAll])。
        VetoStore.replaceAll((data.vetoTags + VetoStore.tags.value).distinct())

        if (!restorePreferences) return local

        // 备份里的设置是白名单子集,凭据/通道/引导标记在这里**补回本机值**。
        // 这样即便备份文件被人手工塞了 onboardingDone=false,也不会把引导翻回来。
        //
        // ## 为什么这里必须覆盖「全部不进备份的字段」
        //
        // `forBackup()` 是白名单:只有 21 个字段进备份,另外 21 个不进。
        // 那 21 个字段在导入时拿到的是 `UiSettings()` 的**默认值**,
        // 因为 `data.settings` 是反序列化出来的完整对象 —— 备份里没有的键,
        // Gson 填默认值。如果这里不回填,用户导入一次备份就会:
        //   - 丢失自建网盘服务器地址(得重新查、重新填)
        //   - 丢失 NextMoe 密钥(得重新去申请页复制)
        //   - 平板模式 / 双栏 / 液态玻璃 三个开关被关掉(外观突然变回手机布局)
        // 而**没有任何提示**。这是本次审计发现的真实遗漏:
        // 原先只回填 16 个字段,漏了正是这 3 个形态开关 + 2 个凭据类配置。
        //
        // 现在把不进备份的 21 个字段**全部**回填。判定原则很简单:
        // 「没进备份 → 本机值说了算」,一个不留。
        val merged = data.settings.copy(
            // ---- 云同步通道(含凭据)----
            githubToken = local.githubToken,
            githubUser = local.githubUser,
            githubAvatar = local.githubAvatar,
            githubClientId = local.githubClientId,
            gistId = local.gistId,
            githubSyncEnabled = local.githubSyncEnabled,
            webdavEnabled = local.webdavEnabled,
            webdavUrl = local.webdavUrl,
            webdavUser = local.webdavUser,
            webdavPassword = local.webdavPassword,
            // ---- 本机网络 / 路径 ----
            proxyEnabled = local.proxyEnabled,
            proxyHost = local.proxyHost,
            proxyPort = local.proxyPort,
            downloadUri = local.downloadUri,
            scanDirs = local.scanDirs,
            // ---- 外部服务配置(本次补上:原来是遗漏)----
            netdiskHost = local.netdiskHost,
            nextMoeKey = local.nextMoeKey,
            // ---- 本机外观形态(本次补上:原来是遗漏)----
            componentSizes = local.componentSizes,
            tabletMode = local.tabletMode,
            tabletTwoPane = local.tabletTwoPane,
            glassEnabled = local.glassEnabled,
            // ---- 本机状态 ----
            onboardingDone = local.onboardingDone,
            lastSyncAt = local.lastSyncAt,
            // ---- 法律协议接受状态(本机事实,绝不能跟着备份走)----
            //
            // 必须显式回填本机值。原因见 UiSettings.legalAcceptedAt 的注释:
            // 备份里没有这两个键 → Gson 填 0 → 如果这里不回填,`merged` 就是
            // legalAcceptedAt = 0,再经 applyAll 写回 …… 虽然 applyAll 目前
            // 不写这两个键(第二重防护),但**不能依赖另一层的实现细节**:
            // 一旦将来有人给 applyAll 加上这两个键,这里漏了就会把用户的
            // 同意记录抹掉 → 已同意的老用户被强制重新弹协议页。
            // 那是产品事故,不是法律风险,但同样不该发生。
            legalAcceptedAt = local.legalAcceptedAt,
            legalAcceptedVersion = local.legalAcceptedVersion,
            // ---- NSFW 年龄确认状态(本机事实,绝不能跟着备份走)----
            //
            // 与上面 legalAcceptedAt 完全同理,并且这里**必须显式回填**:
            // 备份里没有这两个键 → Gson 填 0 → 若不回填,`merged` 就是
            // nsfwAgeConfirmedAt = 0。虽然 applyAll() 目前不写这两个键
            // (第二重防护),但**不能依赖另一层的实现细节** ——
            // 一旦将来有人给 applyAll 加上这两个键,这里漏了就会把用户的
            // 年龄确认记录抹掉 → 用户被要求重新确认一次。
            // 那是产品事故(不是法律风险,但同样不该发生)。
            //
            // 反向也成立:若这里少了回填,而 applyAll 已经写了这两个键,
            // 那就是**新设备直接继承旧设备的年龄确认** —— 门禁失效。
            // 所以这两行不是可选优化,是机制的一部分。
            nsfwAgeConfirmedAt = local.nsfwAgeConfirmedAt,
            nsfwAgeConfirmVersion = local.nsfwAgeConfirmVersion,
            // ---- 存储权限引导状态(本机事实,绝不能跟着备份走)----
            //
            // 这个字段记录"这台设备上已经问过这个权限了"，存在意义就是
            // **只引导一次**（判据是"问过没有"而不是"现在有没有授权"，
            // 详见 UiSettings.allFilesPrompted 的注释）。
            //
            // 必须显式回填：
            // - 备份里没有这个键 → Gson 填 false
            // - 若不回填，导入一次自己的备份就会把 already-prompted 翻回 false
            //   → 用户会**再被弹一次**那个全屏引导页
            // - 反过来，如果 allow 它跟着备份走，新设备会永远看不到引导
            //   → KRKR/ONS 解压静默降级成私有目录，引擎扫不到游戏
            //
            // 两个方向都是坏事，所以这一行和上面两组同性质，不是可选优化。
            allFilesPrompted = local.allFilesPrompted,
        )
        settings.applyAll(merged)
        return merged
    }

    /** 收藏:同 gid 取 addedAt 更晚的那条;收藏时间保留较早的语义 */
    private fun mergeFavorites(
        remote: List<FavoriteGame>,
        local: List<FavoriteGame>,
    ): List<FavoriteGame> {
        val byGid = mutableMapOf<Long, FavoriteGame>()
        local.forEach { byGid[it.gid] = it }
        remote.forEach { r ->
            val l = byGid[r.gid]
            byGid[r.gid] = if (l == null) r else if (r.addedAt >= l.addedAt) {
                r.copy(addedAt = minOf(r.addedAt, l.addedAt))
            } else {
                l
            }
        }
        return byGid.values.sortedByDescending { it.addedAt }
    }

    /** 历史:同 gid 取 viewedAt 更晚的那条 */
    private fun mergeHistory(
        remote: List<HistoryEntry>,
        local: List<HistoryEntry>,
    ): List<HistoryEntry> {
        val byGid = mutableMapOf<Long, HistoryEntry>()
        local.forEach { byGid[it.gid] = it }
        remote.forEach { r ->
            val l = byGid[r.gid]
            if (l == null || r.viewedAt > l.viewedAt) byGid[r.gid] = r
        }
        return byGid.values.sortedByDescending { it.viewedAt }.take(50)
    }

    /** 库:同 gid 取 updatedAt 更新的那条;时长取较大值 */
    private fun mergeLibrary(
        remote: List<LibraryEntry>,
        local: List<LibraryEntry>,
    ): List<LibraryEntry> {
        val byGid = mutableMapOf<Long, LibraryEntry>()
        local.forEach { byGid[it.gid] = it }
        remote.forEach { r ->
            val l = byGid[r.gid]
            byGid[r.gid] = when {
                l == null -> r
                r.updatedAt > l.updatedAt -> r.copy(
                    checkpoints = r.checkpoints ?: l.checkpoints,
                    playtimeMinutes = maxOf(r.playtimeMinutes, l.playtimeMinutes),
                    finishedAt = if (r.finishedAt != 0L) r.finishedAt else l.finishedAt,
                )
                else -> l.copy(
                    checkpoints = l.checkpoints ?: r.checkpoints,
                    playtimeMinutes = maxOf(r.playtimeMinutes, l.playtimeMinutes),
                    finishedAt = if (l.finishedAt != 0L) l.finishedAt else r.finishedAt,
                )
            }
        }
        return byGid.values.sortedByDescending { it.updatedAt }
    }
}
