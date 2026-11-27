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
) {
    val isTracked: Boolean get() = status != PlayStatus.NONE

    val hasRating: Boolean get() = rating > 0
    val hasPlaytime: Boolean get() = playtimeMinutes > 0

    /** 时长展示:12.5h / 45m / 空串表示未记录 */
    val playtimeLabel: String
        get() = when {
            playtimeMinutes <= 0 -> ""
            playtimeMinutes < 60 -> "${playtimeMinutes}m"
            else -> {
                val h = playtimeMinutes / 60
                val m = playtimeMinutes % 60
                if (m == 0) "${h}h" else "$h.${m * 10 / 60}h"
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
        val now = System.currentTimeMillis()
        val old = find(gid) ?: seed.copy(gid = gid, addedAt = now)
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
