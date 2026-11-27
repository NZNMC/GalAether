package com.galstruo.app.data.library

/**
 * 剧透闸门 —— 「查资料被剧透」是中文圈最常被骂的痛点。
 *
 * 参照 VNDB 的 `hide spoilers / show minor spoilers / spoil me!` 三档,
 * 以及鲲的「无剧透 13 / 轻微剧透 0 / 严重剧透 1」分组。
 *
 * 作用范围(全部在本地完成,不依赖任何服务端标记):
 * - 简介正文:安全模式下截断,点「展开」才全显示;
 * - 攻略类附属资源:spoilerLevel 高于闸门的直接不显示;
 * - 角色信息:次要角色默认折叠;
 * - 标签:标记为剧透的标签在安全模式下不渲染。
 */
enum class SpoilerGate(val label: String, val description: String) {
    SAFE("安全", "简介截断、隐藏剧透标签与攻略"),
    LIGHT("轻微", "显示轻微剧透内容"),
    FULL("全开", "全部显示,包括结局相关"),
    ;

    /** 该闸门下允许显示的剧透级别上限 */
    val maxLevel: Int
        get() = when (this) {
            SAFE -> 0
            LIGHT -> 1
            FULL -> 2
        }

    companion object {
        fun fromName(n: String?): SpoilerGate =
            entries.firstOrNull { it.name == n } ?: SAFE
    }
}

/** 简介截断:安全模式下只给前 [SAFE_CHARS] 字,句末优先 */
object SpoilerText {
    const val SAFE_CHARS = 120

    fun truncate(text: String, gate: SpoilerGate): Pair<String, Boolean> {
        if (gate != SpoilerGate.SAFE || text.length <= SAFE_CHARS) return text to false
        // 尽量在标点处断开,避免半句话
        val window = text.take(SAFE_CHARS + 40)
        val cut = window.lastIndexOfAny(charArrayOf('。', '!', '?', '…', '!', '?', '.', '」'))
        val head = if (cut > SAFE_CHARS * 0.6f) window.take(cut + 1) else text.take(SAFE_CHARS)
        return head.trimEnd() + "…" to true
    }
}

/**
 * 「今天玩什么」抽卡器的输入。
 *
 * @param mood 心情筛(剧情/拔作/纯爱/短篇…),空 = 不限
 */
data class DrawRequest(
    val mood: Set<String> = emptySet(),
    val lengthBucket: LengthBucket? = null,
    val excludeVetoed: Boolean = true,
)

/**
 * 统计引擎:把一个库算成一块看板。
 *
 * 全部本地。不引入图表库 —— 规范里的柱状/堆叠条都用 Canvas + Box 画得出来,
 * 引一个 200KB 的图库只为画 10 根柱子不划算。
 */
data class LibraryStats(
    val total: Int = 0,
    val byStatus: Map<Int, Int> = emptyMap(),
    val totalPlaytimeMinutes: Int = 0,
    val averageRating: Float = 0f,
    val ratedCount: Int = 0,
    val ratingDistribution: Map<Int, Int> = emptyMap(),
    val topTags: List<Pair<String, Int>> = emptyList(),
    val monthlyFinished: Map<Int, Int> = emptyMap(),
    val yearlyFinished: Map<String, Int> = emptyMap(),
) {
    val totalHoursLabel: String
        get() = when {
            totalPlaytimeMinutes <= 0 -> "0h"
            totalPlaytimeMinutes < 60 -> "${totalPlaytimeMinutes}m"
            else -> "${totalPlaytimeMinutes / 60}h"
        }

    val doneCount: Int get() = byStatus[PlayStatus.DONE] ?: 0
    val playingCount: Int get() = byStatus[PlayStatus.PLAYING] ?: 0
}

object StatsEngine {

    fun compute(entries: List<LibraryEntry>): LibraryStats {
        if (entries.isEmpty()) return LibraryStats()
        val byStatus = entries.groupingBy { it.status }.eachCount()
        val rated = entries.filter { it.rating > 0 }
        val distribution = (1..10).associateWith { score -> rated.count { it.rating == score } }

        // 标签:用户手动标签 + 内容是推算结果的合并统计
        val tagCounts = mutableMapOf<String, Int>()
        entries.forEach { e ->
            e.userTags.forEach { tagCounts[it] = (tagCounts[it] ?: 0) + 1 }
        }
        val topTags = tagCounts.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value }

        // 月度完成:按 finishedAt 的月份聚合(当前年)
        val monthly = mutableMapOf<Int, Int>()
        val yearly = mutableMapOf<String, Int>()
        entries.filter { it.finishedAt > 0 }.forEach { e ->
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = e.finishedAt }
            val month = cal.get(java.util.Calendar.MONTH) + 1
            monthly[month] = (monthly[month] ?: 0) + 1
            val year = cal.get(java.util.Calendar.YEAR).toString()
            yearly[year] = (yearly[year] ?: 0) + 1
        }

        return LibraryStats(
            total = entries.size,
            byStatus = byStatus,
            totalPlaytimeMinutes = entries.sumOf { it.playtimeMinutes },
            averageRating = if (rated.isEmpty()) 0f else rated.sumOf { it.rating }.toFloat() / rated.size,
            ratedCount = rated.size,
            ratingDistribution = distribution,
            topTags = topTags,
            monthlyFinished = monthly,
            yearlyFinished = yearly,
        )
    }
}
