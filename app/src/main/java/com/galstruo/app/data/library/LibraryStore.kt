package com.galstruo.app.data.library

import com.galstruo.app.core.AppLog
import com.galstruo.app.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 游玩状态。取值**写死**为 0..4 —— 会存进本地 JSON,以后只能加不能改号。
 *
 * 为什么不是"仅收藏/已通关"两态:Bangumi 的点格子与 VNDB 的五态都证明
 * 「搁置」和「弃坑」是真实存在的两种不同结局,混成一个"未通关"会让人无从回顾。
 */
object PlayStatus {
    const val NONE = 0      // 未开始
    const val PLAYING = 1   // 在玩
    const val PAUSED = 2    // 搁置
    const val DONE = 3      // 已通关
    const val DROPPED = 4   // 弃坑

    fun label(status: Int): String = when (status) {
        PLAYING -> "在玩"
        PAUSED -> "搁置"
        DONE -> "已通关"
        DROPPED -> "弃坑"
        else -> "未开始"
    }

    /** 用于筛选 chip 的顺序(未开始不单独占一个 chip,它在「全部」里) */
    val filterable = listOf(PLAYING, PAUSED, DONE, DROPPED)
}

/**
 * 游戏的运行方式（1.7.5，用户答 Q5=①）。存进本地 JSON，取值只能加不能改。
 *
 * - null = 自动：先认内置安卓引擎（KRKR / ONS / Siglus …），认不出再交给电脑模式
 * - [ANDROID] = 只用内置安卓引擎，认不出也不走电脑模式
 * - [PC] = 直接用电脑模式（内置 Winlator）运行文件夹里的 .exe
 */
object RunMode {
    const val ANDROID = "ANDROID"
    const val PC = "PC"

    /** 不认识的值一律当「自动」（null），防止旧版 / 手改的 JSON 带进奇怪的值 */
    fun normalize(mode: String?): String? = when (mode) {
        ANDROID, PC -> mode
        else -> null
    }

    fun label(mode: String?): String = when (normalize(mode)) {
        ANDROID -> "安卓引擎"
        PC -> "电脑模式"
        else -> "自动"
    }

    /** 操作表里给用户看的说明（大白话） */
    fun hint(mode: String?): String = when (normalize(mode)) {
        ANDROID -> "只用应用自带的安卓引擎运行"
        PC -> "当成电脑游戏，用自带的电脑模式运行 .exe"
        else -> "应用自己判断（推荐）"
    }

    /** 选项顺序：自动 / 安卓引擎 / 电脑模式 */
    val choices: List<String?> = listOf(null, ANDROID, PC)
}

/**
 * 电脑模式下游戏用的系统语言。默认日文（大部分 galgame 是日文的，
 * 用别的语言会乱码 / 显示方块）。汉化版可以改成简体或繁体，英文版 / 韩文版也能选。
 * 值会原样传给内置 Winlator（galaether_locale）。
 */
object PcLocale {
    const val JA = "ja_JP"
    const val ZH_CN = "zh_CN"
    const val ZH_TW = "zh_TW"
    const val EN = "en_US"
    const val KO = "ko_KR"
    const val DEFAULT = JA

    /** 不认识的值（含 null）一律当日文 */
    fun normalize(v: String?): String = when (v) {
        JA, ZH_CN, ZH_TW, EN, KO -> v
        else -> DEFAULT
    }

    fun label(v: String?): String = when (normalize(v)) {
        ZH_CN -> "简体中文"
        ZH_TW -> "繁体中文"
        EN -> "英文"
        KO -> "韩文"
        else -> "日文"
    }

    fun hint(v: String?): String = when (normalize(v)) {
        ZH_CN -> "简体汉化版用这个"
        ZH_TW -> "繁体汉化版用这个"
        EN -> "英文版用这个"
        KO -> "韩文版用这个"
        else -> "日文原版用这个（默认）"
    }

    val choices: List<String> = listOf(JA, ZH_CN, ZH_TW, EN, KO)
}

/**
 * 库里的一条游戏记录 —— **本应用真正的核心数据**。
 *
 * 一部游戏的全部个人数据都收在这一个对象里:状态、评分、时长、路线、备注、标签。
 * 不拆表是刻意的:个人自用的库最多几百条,一文件全量读写足够,
 * 而且备份/同步/导出只需要处理一种结构(见 BackupManager / SyncData)。
 */
data class LibraryEntry(
    val gid: Long = 0,
    val name: String = "",
    val coverUrl: String? = null,
    val releaseDate: String? = null,
    val orgName: String? = null,

    // ---- 进度 ----
    /** 见 [PlayStatus] */
    val status: Int = PlayStatus.NONE,
    /** 最近一次进入「在玩」的时间(用于首页续玩卡与停滞天数) */
    val lastPlayedAt: Long = 0,
    /** **首次**通关时间(只在第一次变 DONE 时写,之后不改 —— 否则统计会漂移) */
    val finishedAt: Long = 0,
    /** 累计游玩分钟数 */
    val playtimeMinutes: Int = 0,
    /** 计时器起点(毫秒);0 表示未在校时 */
    val timerStartedAt: Long = 0,

    // ---- 个人评价 ----
    /** 个人评分 1..10,0 = 未评分(故意只给一维总分:多维度最后全是留空) */
    val rating: Int = 0,
    /** 一句话短评/备注 */
    val note: String = "",
    /** 当前所在路线(自由文本,如「Aoi 线」「真结局」) */
    val route: String = "",

    // ---- 标签(内容雷达的用户层) ----
    /** 用户手动加的标签(ContentTag.label 的字符串形式) */
    val userTags: List<String> = emptyList(),
    /** 用户手动否掉的标签(从启发式结果里剔除,永不被顶回来) */
    val removedTags: List<String> = emptyList(),

    // ---- 时间 ----
    val addedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),

    // ---- 本地游戏（Tyranor 引擎接入）----
    /**
     * 这个游戏在手机上的实际目录路径。
     *
     * ## 为什么需要它
     * 游戏库页面要显示「开始游戏」按钮，但**只有真正下载并解压过的游戏
     * 才能启动** —— 光有这个游戏的元数据（名字/封面/评分）不够，
     * 引擎需要真实的游戏文件。
     *
     * 用户点「开始游戏」时，[com.galstruo.app.engine.EngineDispatcher]
     * 需要这个路径去扫描引擎类型并拉起对应的 Activity。
     *
     * ## 什么时候被填
     * 两条路：
     * 1. 用户在详情页手动关联本地目录
     * 2. 下载完成后自动从 `getExternalFilesDir/downloads/` 匹配
     *
     * ## null 的语义
     * `null` = **还没下载**，游戏库里不显示「开始游戏」按钮。
     * 空字符串 `""` 是无效值，等同 null。
     */
    val localPath: String? = null,

    /**
     * 本地目录对应的引擎类型名（[com.galstruo.app.engine.EngineType] 的 name）。
     *
     * 缓存扫描结果 —— 每次进游戏库都重新扫一遍目录太慢
     * （要读 .xp3 / scene.pck 等特征文件）。
     *
     * `null` = 还没扫过，显示按钮时再扫。
     */
    val localEngine: String? = null,

    /**
     * 这个游戏的运行方式，见 [RunMode]。null = 自动。
     * 老数据没有这个字段，读出来是 null，正好等于「自动」，不用迁移。
     */
    val runMode: String? = null,

    /**
     * 电脑模式下的游戏语言，见 [PcLocale]。null = 默认日文。
     * 老数据没有这个字段，读出来是 null，不用迁移。
     */
    val pcLocale: String? = null,

    /**
     * 电脑模式下是否「画面居中放大」：把比屏幕小的游戏窗口放大并放到正中间。
     * null / true = 开（默认），false = 关。老数据没有这个字段，读出来是 null，不用迁移。
     */
    val pcCenterScale: Boolean? = null,
    val pcWindowed: Boolean? = null,
    /** Relative to the local game directory. Only used in PC mode. */
    val pcExe: String? = null,
    /** 游戏目录内的相对路径。只在手选安卓引擎时使用。 */
    val krXp3: String? = null,
    val checkpoints: List<StoryCheckpoint>? = null,
) {
    val isTracked: Boolean get() = status != PlayStatus.NONE

    val hasRating: Boolean get() = rating > 0
    val hasPlaytime: Boolean get() = playtimeMinutes > 0

    /**
     * 这个游戏是否可以「开始游戏」。
     *
     * 判据是**本地目录真的存在且是目录**，不只是路径非空 ——
     * 用户可能把游戏删了但库记录还在。
     *
     * 注意这里做了 IO（`File.exists()` / `isDirectory`）。
     * 游戏库列表最多几十项，每次重组都查一遍是可接受的
     * （Android 的 stat 走 page cache，几十次是微秒级）。
     * 如果将来库里有几百个游戏再考虑缓存。
     */
    val canLaunch: Boolean
        get() {
            val p = localPath
            if (p.isNullOrBlank()) return false
            return try {
                val f = java.io.File(p)
                f.isDirectory && f.exists()
            } catch (_: Exception) {
                false
            }
        }

    /**
     * 时长展示:12.5h / 45m / 空串表示未记录。
     *
     * ## 修掉的小缺陷
     * 原实现是 `if (m == 0) "${h}h" else "$h.${m * 10 / 60}h"`。
     * 判据用的是「分钟余数是否为 0」,但小数位是从分钟算出来的 ——
     * 余数不为 0 而**小数位算出 0** 时,会输出 `5.0h` 这种怪值:
     * ```
     * 300 min → 5h      余数 0     → "5h"
     * 301 min → 5.0h    余数 1,小数位 0 → "5.0h"   ← 同一档内格式不一致
     * 305 min → 5.0h    余数 5,小数位 0 → "5.0h"
     * ```
     * 列表里上下两行一个写 `5h`、一个写 `5.0h`,看着像两个不同的量。
     * 现在按**最终要显示的那一位**判断:小数位是 0 就退化成整数。
     */
    val playtimeLabel: String
        get() = when {
            playtimeMinutes <= 0 -> ""
            playtimeMinutes < 60 -> "${playtimeMinutes}m"
            else -> {
                val h = playtimeMinutes / 60
                val tenths = (playtimeMinutes % 60) * 10 / 60
                if (tenths == 0) "${h}h" else "$h.${tenths}h"
            }
        }
}

/**
 * 我的游戏库:纯本地、全量 JSON 落盘。
 *
 * 与 [com.galstruo.app.data.local.FavoriteStore] 的分工:
 * 收藏夹 = 「想不想玩」的轻量标记;库 = 「玩到什么程度」的重量记录。
 * 两者共用 gid 主键,收藏一部游戏**不会**自动进库(避免把库撑成垃圾场)。
 */
object LibraryStore : JsonStore<LibraryEntry>("library.json") {

    /** 单次计时的结算上限。设为 24 小时:足够覆盖通宵,又能拦住"忘了停表几天" */
    private const val MAX_SESSION_MINUTES = 24 * 60

    private val _entries = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val entries: StateFlow<List<LibraryEntry>> = _entries

    /** 读取本地数据。启动时在 IO 线程调用 */
    fun load() {
        _entries.value = parseList(readRaw(), LibraryEntry::class.java)
    }

    private fun commit(list: List<LibraryEntry>) {
        _entries.value = list
        persist(list)
    }

    fun find(gid: Long): LibraryEntry? = _entries.value.firstOrNull { it.gid == gid }

    /** 加入库 / 整条替换(保留 addedAt;时长与计时器不因普通编辑丢失) */
    fun upsert(entry: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(entry.gid)
        val merged = if (old == null) {
            entry.copy(addedAt = now, updatedAt = now)
        } else {
            entry.copy(
                checkpoints = entry.checkpoints ?: old.checkpoints,
                addedAt = old.addedAt,
                updatedAt = now,
                timerStartedAt = entry.timerStartedAt.takeIf { it != 0L } ?: old.timerStartedAt,
                // 时长只增不减(同步/恢复时也不会缩水)
                playtimeMinutes = maxOf(entry.playtimeMinutes, old.playtimeMinutes),
                finishedAt = entry.finishedAt.takeIf { it != 0L } ?: old.finishedAt,
            )
        }
        commit(listOf(merged) + _entries.value.filterNot { it.gid == entry.gid })
    }

    /**
     * 只改状态。
     *
     * `finishedAt` 的语义是**首次通关时间**,所以:
     * - 第一次变 DONE → 落章;
     * - 已经是 DONE 再点 DONE → 保留原时间;
     * - 改成其它状态(比如误触「弃坑」)→ **不清除**历史通关记录。
     *
     * 旧实现写成 `if (status == DONE) now else 0L`,一次误触就会把通关时间抹掉,
     * 月度/年度统计里那条记录直接消失。
     */
    fun setStatus(gid: Long, status: Int, seed: LibraryEntry) {
        val existing = find(gid)

        // ============================================================
        // 「未开始」不该把游戏塞进游戏库（用户报的 bug）
        // ============================================================
        //
        // ## 之前的错误
        // 这行是 `val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)` ——
        // 条目不存在时**无条件新建**。于是详情页「我的记录」里点一下
        // 「未开始」这个 chip，游戏就被加进游戏库了。
        //
        // 用户的直觉是对的：「未开始」= 我还没动这个游戏，
        // 凭什么都还没开始就出现在我的库里？
        //
        // ## 现在的行为
        // - 条目**已存在** + 点「未开始」→ 把状态改回 NONE（保留在库里，
        //   因为用户已经主动加过它，只是想把进度清零）
        // - 条目**不存在** + 点「未开始」→ 什么都不做。游戏不进库。
        //
        // 这样「未开始」就从「创建一个空记录」变成了「取消我的进度」，
        // 语义和 UI 的视觉暗示一致（未选中的 chip 点一下不该产生副作用）。
        if (existing == null && status == PlayStatus.NONE) {
            return
        }

        val now = System.currentTimeMillis()
        val old = existing ?: seed.copy(gid = gid, addedAt = now)
        val finished = when {
            status == PlayStatus.DONE && old.finishedAt == 0L -> now   // 首次通关
            else -> old.finishedAt                                     // 保留历史
        }
        var next = old.copy(
            status = status,
            updatedAt = now,
            lastPlayedAt = if (status == PlayStatus.PLAYING) now else old.lastPlayedAt,
            finishedAt = finished,
        )
        // 离开「在玩」时把没结算的计时先落账,避免时长丢失
        if (status != PlayStatus.PLAYING && next.timerStartedAt != 0L) {
            next = settleTimer(next)
        }
        commit(listOf(next) + _entries.value.filterNot { it.gid == gid })
    }

    fun setRating(gid: Long, rating: Int, seed: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        commit(
            listOf(old.copy(rating = rating.coerceIn(0, 10), updatedAt = now)) +
                _entries.value.filterNot { it.gid == gid }
        )
    }

    fun setNote(gid: Long, note: String, seed: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        commit(
            listOf(old.copy(note = note.take(500), updatedAt = now)) +
                _entries.value.filterNot { it.gid == gid }
        )
    }

    fun setRoute(gid: Long, route: String, seed: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        commit(
            listOf(old.copy(route = route.take(60), updatedAt = now)) +
                _entries.value.filterNot { it.gid == gid }
        )
    }

    // ============================================================
    // 封面回填
    // ============================================================

    /**
     * 补一个库条目的封面。
     *
     * ## 什么时候需要
     * 老版本下载流程创建库条目时**没有传 coverUrl** ——
     * 于是那些游戏的封面是 null，在游戏库里显示成一片灰色占位块，
     * 用户完全认不出是哪个游戏。
     *
     * 修好下载流程只覆盖「以后新下载的」，**已经下过的老记录仍然是灰的**。
     * 这个方法给 UI 一个回填通道：拿到封面后写回来。
     *
     * ## 为什么不在这里自己拉网络
     * 这一层是纯本地存储，不该依赖网络和 API。
     * 拉封面的逻辑（月幕 `gameDetail(gid)`）留在 UI/ViewModel 层，
     * 拿到之后调这里写回。
     *
     * ## 只在原来没有封面时才写
     * 用户可能已经手动换过封面（将来会支持），
     * 或者详情页写入的是更准确的那张 —— 不要用旧数据覆盖新数据。
     *
     * @param coverUrl 拿到的封面地址
     * @return 是否真的写入了
     */
    fun setCoverIfMissing(gid: Long, coverUrl: String?): Boolean {
        if (coverUrl.isNullOrBlank()) return false
        val old = find(gid) ?: return false
        // 已经有封面就不动
        if (!old.coverUrl.isNullOrBlank()) return false
        commit(
            listOf(old.copy(coverUrl = coverUrl, updatedAt = System.currentTimeMillis())) +
                _entries.value.filterNot { it.gid == gid }
        )
        return true
    }

    /**
     * 所有**缺封面**的库条目 gid。
     *
     * UI 用它在进游戏库时决定要不要发起补图请求。
     * 返回 gid 而不是整个条目 —— 调用方只需要知道「要补哪几个」。
     */
    fun gidsMissingCover(): List<Long> =
        _entries.value
            .filter { it.coverUrl.isNullOrBlank() && it.gid > 0 }
            .map { it.gid }
    // ============================================================
    // 本地游戏目录关联
    // ============================================================

    @Synchronized
    internal fun attachIfEmpty(gid: Long, path: String, engineName: String, seed: LibraryEntry): Boolean {
        val old = find(gid)?.localPath
        if (!old.isNullOrBlank()) return old == path
        setLocalGame(gid, path, engineName, seed)
        return true
    }

    /**
     * 给一个库条目关联本地游戏目录。
     *
     * ## 什么时候调用
     * - 用户在详情页手动选择游戏目录
     * - 下载完成后自动匹配到已有目录
     *
     * ## 为什么同时存 engine
     * 引擎判定要读特征文件（`.xp3` / `scene.pck` / `system.arc`…），
     * 每次进游戏库都扫一遍太浪费。这里把扫描结果缓存下来，
     * 游戏库列表直接读 `entry.localEngine` 显示引擎名。
     *
     * 目录内容变了（用户换了个游戏）时调用方要重新扫描并再次写入。
     *
     * @param path 游戏根目录的绝对路径
     * @param engineName 扫描出的引擎名（[com.galstruo.app.engine.EngineType.name]）。
     *        传 null 表示还没扫。
     */
    @Synchronized
    fun setLocalGame(
        gid: Long,
        path: String,
        engineName: String?,
        seed: LibraryEntry,
    ) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        commit(
            listOf(
                old.copy(
                    localPath = path,
                    pcWindowed = old.pcWindowed.takeIf { old.localPath == path },
                    pcExe = old.pcExe.takeIf { old.localPath == path },
                    krXp3 = old.krXp3.takeIf { old.localPath == path },
                    localEngine = engineName,
                    updatedAt = now,
                )
            ) + _entries.value.filterNot { it.gid == gid }
        )
    }

    /**
     * 解除本地目录关联（游戏被删了 / 用户想换个版本）。
     *
     * 只清 localPath 和 localEngine，**不动进度和评分** ——
     * 用户只是删了游戏文件，玩过的记录不该一起消失。
     */
    fun clearLocalGame(gid: Long) {
        val old = find(gid) ?: return
        commit(
            listOf(old.copy(localPath = null, localEngine = null, pcWindowed = null, pcExe = null, krXp3 = null)) +
                _entries.value.filterNot { it.gid == gid }
        )
    }
    /**
     * 设置运行方式（自动 / 安卓引擎 / 电脑模式）。
     * 原地替换，不改变条目在库里的顺序。库里没有这个游戏就什么也不做。
     */
    fun setRunMode(gid: Long, mode: String?) {
        val old = find(gid) ?: return
        val m = RunMode.normalize(mode)
        if (old.runMode == m) return
        val updated = old.copy(
            runMode = m,
            updatedAt = System.currentTimeMillis(),
        )
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    internal fun rememberLaunch(gid: Long, plan: com.galstruo.app.engine.LaunchPlan) {
        val old = find(gid) ?: return
        val updated = plan.applyTo(old).copy(updatedAt = System.currentTimeMillis())
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    fun setKrXp3(gid: Long, relativePath: String?) {
        val old = find(gid) ?: return
        val mode = if (relativePath != null) RunMode.ANDROID else old.runMode
        if (old.krXp3 == relativePath && old.runMode == mode) return
        val updated = old.copy(krXp3 = relativePath, runMode = mode, updatedAt = System.currentTimeMillis())
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    fun setPcExe(gid: Long, relativePath: String?) {
        val old = find(gid) ?: return
        val mode = if (relativePath != null) RunMode.PC else old.runMode
        if (old.pcExe == relativePath && old.runMode == mode) return
        val updated = old.copy(pcExe = relativePath, pcWindowed = null, runMode = mode, updatedAt = System.currentTimeMillis())
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    /** 设置电脑模式的游戏语言（日文 / 简体 / 繁体）。存的时候日文记成 null，保持老数据干净。 */
    fun setPcLocale(gid: Long, locale: String?) {
        val old = find(gid) ?: return
        val n = PcLocale.normalize(locale)
        val v = if (n == PcLocale.DEFAULT) null else n
        if (old.pcLocale == v) return
        val updated = old.copy(pcLocale = v, updatedAt = System.currentTimeMillis())
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    /** 设置电脑模式「画面居中放大」。默认开，开的时候记成 null，保持老数据干净。 */
    fun setPcCenterScale(gid: Long, on: Boolean) {
        val old = find(gid) ?: return
        val v: Boolean? = if (on) null else false
        if (old.pcCenterScale == v) return
        val updated = old.copy(pcCenterScale = v, updatedAt = System.currentTimeMillis())
        commit(_entries.value.map { if (it.gid == gid) updated else it })
    }

    /** 手动补时长(计时器不可靠:锁屏、被杀、忘点停,所以必须允许手改) */
    fun addPlaytime(gid: Long, minutes: Int, seed: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        commit(
            listOf(
                old.copy(
                    playtimeMinutes = (old.playtimeMinutes + minutes).coerceAtLeast(0),
                    updatedAt = now,
                    lastPlayedAt = now,
                )
            ) + _entries.value.filterNot { it.gid == gid }
        )
    }

    // ---- 计时器 ----

    fun startTimer(gid: Long, seed: LibraryEntry) {
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
        if (old.timerStartedAt != 0L) return   // 已在计时,不重置起点
        commit(
            listOf(old.copy(timerStartedAt = now, lastPlayedAt = now, updatedAt = now)) +
                _entries.value.filterNot { it.gid == gid }
        )
    }

    /** 停止计时并累加这一段,返回累计分钟数 */
    fun stopTimer(gid: Long): Int {
        val old = find(gid) ?: return 0
        val settled = settleTimer(old)
        commit(listOf(settled) + _entries.value.filterNot { it.gid == gid })
        return settled.playtimeMinutes
    }

    /**
     * 结算计时器。
     *
     * 上限 24 小时而不是原来的 12 小时:12 小时会把正常的通宵长线玩截断且**毫无提示**。
     * 超限时记一条日志,让"时长偏短"这件事至少可追溯。
     */
    private fun settleTimer(e: LibraryEntry): LibraryEntry {
        if (e.timerStartedAt == 0L) return e
        val rawMinutes = ((System.currentTimeMillis() - e.timerStartedAt) / 60_000L)
            .coerceIn(0L, Int.MAX_VALUE.toLong())
            .toInt()
        if (rawMinutes > MAX_SESSION_MINUTES) {
            AppLog.w("gid=${e.gid} 单次计时 ${rawMinutes}min,按 ${MAX_SESSION_MINUTES}min 结算")
        }
        return e.copy(
            playtimeMinutes = e.playtimeMinutes + rawMinutes.coerceAtMost(MAX_SESSION_MINUTES),
            timerStartedAt = 0,
            updatedAt = System.currentTimeMillis(),
        )
    }

    // ---- 标签 ----

    fun addTag(gid: Long, label: String): LibraryEntry? {
        val old = find(gid) ?: return null
        val next = old.copy(
            userTags = (old.userTags + label).distinct().take(20),
            removedTags = old.removedTags - label,
            updatedAt = System.currentTimeMillis(),
        )
        commit(listOf(next) + _entries.value.filterNot { it.gid == gid })
        return next
    }

    fun removeTag(gid: Long, label: String): LibraryEntry? {
        val old = find(gid) ?: return null
        val next = old.copy(
            userTags = old.userTags - label,
            removedTags = (old.removedTags + label).distinct().take(50),
            updatedAt = System.currentTimeMillis(),
        )
        commit(listOf(next) + _entries.value.filterNot { it.gid == gid })
        return next
    }

    // ============================================================
    // 改成正确的游戏（1.7.5，用户答 Q3=c）
    // ============================================================
    //
    // 扫描 / 下载时认错了游戏，或者认不出来（负数 gid 的「未识别」条目），
    // 用户在游戏库长按 →「改成正确的游戏」→ 搜月幕选一个。
    // 这里把旧条目换成新 gid：**只换游戏身份**（gid/名字/封面/发售日/会社），
    // 用户自己的东西（进度、时长、评分、备注、路线、标签、本地目录、加入时间）全部保留。
    // 目标游戏已经在库里 → 两条合并成一条，不会出现两个同名条目。

    /**
     * 把 [oldGid] 条目改成 [target] 这部游戏。
     * @return 合并后的条目；旧条目不存在或 gid 没变时返回 null（什么都不做）。
     */
    fun rekey(oldGid: Long, target: LibraryEntry): LibraryEntry? {
        if (target.gid == 0L || target.gid == oldGid) return null
        val old = find(oldGid) ?: return null
        val existing = find(target.gid)
        val merged = mergeRekey(old, existing, target, System.currentTimeMillis())
        commit(
            listOf(merged) +
                _entries.value.filterNot { it.gid == oldGid || it.gid == target.gid }
        )
        return merged
    }

    /**
     * [rekey] 的合并规则（纯函数，单测直接测它）。
     *
     * - 游戏身份取 [target]；target 没给的字段（比如封面）用库里已有条目的补。
     * - 进度类：旧条目（用户正在操作的那条）优先，它是空的才用 [existing] 的。
     * - 时长取较大值（和 [upsert] 一样「只增不减」，避免重复累加）。
     * - 首次通关取更早的那个；加入时间取更早的；最近游玩取更晚的。
     * - 标签取并集；被用户否掉的标签不会因为合并又冒出来。
     * - 本地目录：旧条目有就用旧条目的（用户就是从这个目录来改的），否则保留 existing 的。
     */
    internal fun mergeRekey(
        old: LibraryEntry,
        existing: LibraryEntry?,
        target: LibraryEntry,
        now: Long,
    ): LibraryEntry {
        val e = existing
        fun earliest(a: Long, b: Long): Long = when {
            a == 0L -> b
            b == 0L -> a
            else -> minOf(a, b)
        }
        val oldHasPath = !old.localPath.isNullOrBlank()
        val removed = (old.removedTags + (e?.removedTags ?: emptyList())).distinct().take(50)
        val tags = (old.userTags + (e?.userTags ?: emptyList()))
            .distinct()
            .filterNot { it in removed }
            .take(20)
        return LibraryEntry(
            gid = target.gid,
            name = target.name.ifBlank { e?.name ?: old.name },
            coverUrl = target.coverUrl?.takeIf { it.isNotBlank() } ?: e?.coverUrl,
            releaseDate = target.releaseDate ?: e?.releaseDate,
            orgName = target.orgName ?: e?.orgName,
            status = if (old.status != PlayStatus.NONE) old.status else (e?.status ?: PlayStatus.NONE),
            lastPlayedAt = maxOf(old.lastPlayedAt, e?.lastPlayedAt ?: 0L),
            finishedAt = earliest(old.finishedAt, e?.finishedAt ?: 0L),
            playtimeMinutes = maxOf(old.playtimeMinutes, e?.playtimeMinutes ?: 0),
            timerStartedAt = old.timerStartedAt.takeIf { it != 0L } ?: (e?.timerStartedAt ?: 0L),
            rating = if (old.rating > 0) old.rating else (e?.rating ?: 0),
            note = old.note.ifBlank { e?.note ?: "" },
            route = old.route.ifBlank { e?.route ?: "" },
            checkpoints = (old.checkpoints.orEmpty() + e?.checkpoints.orEmpty())
                .distinctBy { it.id }.ifEmpty { null },
            userTags = tags,
            removedTags = removed,
            addedAt = earliest(old.addedAt, e?.addedAt ?: 0L).takeIf { it != 0L } ?: now,
            updatedAt = now,
            localPath = if (oldHasPath) old.localPath else e?.localPath,
            localEngine = if (oldHasPath) old.localEngine else e?.localEngine,
            // 运行方式跟着本地文件走：用的是谁的文件夹，就用谁的设置
            runMode = if (oldHasPath) old.runMode else (e?.runMode ?: old.runMode),
            pcLocale = if (oldHasPath) old.pcLocale else (e?.pcLocale ?: old.pcLocale),
            pcWindowed = if (oldHasPath) old.pcWindowed else e?.pcWindowed,
            pcExe = if (oldHasPath) old.pcExe else e?.pcExe,
            krXp3 = if (oldHasPath) old.krXp3 else e?.krXp3,
            pcCenterScale = if (oldHasPath) old.pcCenterScale else (e?.pcCenterScale ?: old.pcCenterScale),
        )
    }

    fun remove(gid: Long) {
        commit(_entries.value.filterNot { it.gid == gid })
    }

    /** 整体替换(导入备份 / 云端恢复) */
    fun replaceAll(list: List<LibraryEntry>) {
        commit(list)
    }

    /** 备份导出前确保数据已落盘 */
    fun flush() {
        persistNow(_entries.value)
    }
}

/** 手账只记录玩家输入的线索，首项为当前游玩位置。 */
data class StoryCheckpoint(
    val id: String = java.util.UUID.randomUUID().toString(),
    val parent: String? = null,
    val route: String = "",
    val slot: String = "",
    val choice: String = "",
    val next: String = "",
    val ending: Boolean = false,
    val created: Long = System.currentTimeMillis(),
)

internal fun List<StoryCheckpoint>.withoutCheckpoint(id: String): List<StoryCheckpoint> {
    val removed = firstOrNull { it.id == id } ?: return this
    return filterNot { it.id == id }.map {
        if (it.parent == id) it.copy(parent = removed.parent) else it
    }
}
