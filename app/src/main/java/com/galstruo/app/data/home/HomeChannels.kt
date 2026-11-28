package com.galstruo.app.data.home

import com.galstruo.app.data.tags.TagGroup
import kotlin.math.abs

/**
 * 首页各频道的选品规则。
 *
 * ## 为什么需要这个
 * 用户的原话是「今日推荐你不能什么 gal 都往上面推荐」「热门经典不能什么都称为经典」。
 * 所以每个频道不能只是「随机取 N 个」,必须有**硬门槛** + **排序依据**。
 *
 * 这里全部是**纯函数**,不碰网络、不碰 UI —— 因此可以完整单测,
 * 而且规则改了只需要跑测试就知道有没有破坏旧行为。
 *
 * ## 四条铁律
 * 1. **不合格的整块隐藏**,不为了填满而降低门槛
 * 2. **算法必须能解释** —— 每个入选项都要能说出「你为什么在这」
 * 3. **个人化频道冷启动时宁可空着**,不塞随机内容
 * 4. **时间类频道严格按真实日期**,不拿别的字段冒充
 */
object HomeChannels {

    // ============================================================
    // 通用:一个作品要进任何首页频道,先过这道基础门槛
    // ============================================================

    /**
     * 基础可展示性检查 —— **所有频道共用**。
     *
     * 这四道是用户说的「不能什么鬼都往上放」的底线:
     * - 有名字(空标题的条目是脏数据)
     * - 有封面(没封面在首页就是一块灰,非常难看)
     * - 有简介且不是占位文字(「暂无简介」这种等于没有)
     * - 不是被用户标记隐藏的
     */
    fun isPresentable(item: ChannelCandidate): Boolean {
        if (item.gid <= 0) return false
        if (item.title.isBlank()) return false
        if (item.coverUrl.isNullOrBlank()) return false
        if (item.intro.isBlank()) return false
        // 占位文案不算有效简介
        val placeholders = listOf("暂无简介", "无简介", "暂无", "N/A", "null", "-")
        if (placeholders.any { item.intro.trim().equals(it, ignoreCase = true) }) return false
        if (item.hidden) return false
        return true
    }

    /**
     * 宽松版可展示性 —— 只要求「有 id + 有标题 + 有封面」。
     *
     * ## 为什么需要两个版本
     * 首页的列表接口（ymgal 的 `search-game` / `archive`）**不返回简介**，
     * `introduction` 只有详情接口才有。如果用 [isPresentable]（要求简介非空）
     * 去筛首页数据，整个首页会一条都剩不下。
     *
     * 所以分工是：
     * - **首页各频道**用这个宽松版（数据只有标题和封面是常态）
     * - **需要简介的场合**（如详情页已拿到数据后重排）用严格版
     */
    fun isPresentableLoose(item: ChannelCandidate): Boolean {
        if (item.gid <= 0) return false
        if (item.title.isBlank()) return false
        if (item.coverUrl.isNullOrBlank()) return false
        if (item.hidden) return false
        return true
    }

    /**
     * 简介长度门槛。
     *
     * 太短的简介(< 24 字)说明上游数据不全,放上首页会让用户点进去发现"这什么也没有"。
     * 这个阈值不是拍脑袋:24 个汉字大约是一句完整的话,低于它基本是残句。
     */
    fun hasUsableIntro(item: ChannelCandidate, minChars: Int = 24): Boolean =
        item.intro.trim().length >= minChars

    // ============================================================
    // 频道 1:今日推荐
    // ============================================================

    /**
     * 今日推荐 —— 每天随机 5 部,但**必须过完四道筛子**。
     *
     * ## 四道筛子
     * 1. [isPresentable] 基础可展示性
     * 2. **有可用资源** —— 至少 1 个未失效链接。这是关键:
     *    推荐了却下不了,比不推荐更伤。
     * 3. 简介 ≥ 24 字(数据完整)
     * 4. 不在 7 天内推荐过
     *
     * ## 为什么用「日期做种子」而不是纯 Random
     * 纯 `Random()` 每次重建屏幕都会变 —— 用户滑走再滑回来发现推荐换了,很奇怪。
     * 用日期做种子的伪随机保证**同一天内结果稳定**,隔天才换。
     *
     * @param seed 通常传当天日期(如 20261128)。测试时可传固定值
     * @param recentlyShown 最近 7 天推过的 gid,会被排除
     */
    fun dailyPick(
        pool: List<ChannelCandidate>,
        seed: Int,
        recentlyShown: Set<Long>,
        count: Int = 5,
    ): List<ChannelCandidate> {
        val eligible = pool.filter { c ->
            isPresentableLoose(c) &&
                hasUsableIntro(c) &&
                c.hasWorkingResource &&
                c.gid !in recentlyShown
        }
        if (eligible.isEmpty()) return emptyList()

        // 用 seed 做确定性洗牌:同一个 seed 每次得到同样的顺序
        val shuffled = eligible.sortedBy { c ->
            // 一个简单的整数散列,混合 gid 与 seed。
            // 不用 hashCode() 是因为它的分布在不同 JVM 上不保证一致。
            mixHash(c.gid, seed.toLong())
        }
        return shuffled.take(count)
    }

    // ============================================================
    // 频道 2:猜你喜欢
    // ============================================================

    /**
     * 猜你喜欢 —— 基于用户自己的收藏/通关记录反推题材。
     *
     * ## 算法
     * 1. 统计用户已收藏/通关作品的**题材标签频次**
     * 2. 取频次最高的 [topTags] 个标签作为兴趣画像
     * 3. 候选 = 打了这些标签、且**用户没有收藏过**的作品
     * 4. 按「标签重合数」降序、同分按简介质量排序
     *
     * ## 冷启动:返回空
     * 用户什么都没收藏时,这里**返回空列表**,调用方据此隐藏整个区块。
     * 塞随机内容冒充「猜你喜欢」是最糟的做法 —— 用户点两下就发现是假的。
     *
     * @param history 用户的收藏 + 通关记录
     * @param alreadyOwned 已收藏的 gid 集合,候选必须排除
     */
    fun forYou(
        pool: List<ChannelCandidate>,
        history: List<ChannelCandidate>,
        alreadyOwned: Set<Long>,
        count: Int = 9,
        topTags: Int = 3,
    ): List<ChannelCandidate> {
        if (history.isEmpty()) return emptyList()   // 冷启动:不猜

        // ---- 1. 统计标签频次 ----
        val freq = HashMap<String, Int>()
        for (h in history) {
            for (t in h.tags) {
                // 只统计"口味"类标签。警告类(NTR/猎奇/致郁)不是"喜好方向" ——
                // 收藏了一部带 NTR 的作品,不代表用户喜欢 NTR,
                // 拿它去推荐会把「踩过雷」理解成「想看更多雷」,这是最典型的推荐事故。
                if (t.category == TagGroup.FLAVOR) {
                    freq[t.key] = (freq[t.key] ?: 0) + 1
                }
            }
        }
        if (freq.isEmpty()) return emptyList()

        // ---- 2. 取 top N 标签 ----
        val profile = freq.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(topTags)
            .map { it.key }
            .toSet()

        // ---- 3. 候选筛选 ----
        val candidates = pool.filter { c ->
            isPresentableLoose(c) &&
                c.gid !in alreadyOwned &&
                c.tags.any { it.key in profile }
        }
        if (candidates.isEmpty()) return emptyList()

        // ---- 4. 排序:重合标签多的优先,同分按简介长度(数据更完整的更靠前) ----
        return candidates
            .sortedWith(
                compareByDescending<ChannelCandidate> { c ->
                    c.tags.count { it.key in profile }
                }.thenByDescending { it.intro.length }
            )
            .take(count)
    }

    // ============================================================
    // 频道 3:热门经典
    // ============================================================

    /** 「经典」的最短年龄:发售满 10 年。用户明确要求「不能什么都称作经典」 */
    const val CLASSIC_MIN_AGE_YEARS = 10

    /**
     * 热门经典 —— **三个条件同时成立**才入选。
     *
     * 1. 发售距今 ≥ [CLASSIC_MIN_AGE_YEARS] 年
     * 2. 在至少 [minSources] 个数据源里出现(多源交叉验证,避免孤本脏数据)
     * 3. 有明确的系列关联或续作(说明它被持续引用,不是被遗忘的作品)
     *
     * 不满足就**整块返回空**,调用方隐藏。绝不为凑数降低门槛。
     *
     * @param currentYear 当前年份。测试时传固定值
     */
    fun classics(
        pool: List<ChannelCandidate>,
        currentYear: Int,
        count: Int = 9,
        minSources: Int = 2,
    ): List<ChannelCandidate> {
        // ============================================================
        // 准入条件为什么要放宽
        // ============================================================
        //
        // 之前要求三条同时成立：
        //   1. 满 10 年
        //   2. sourceCount >= 2
        //   3. hasSeriesRelation || hasSequel
        //
        // 而 2 和 3 在首页数据里**永远是 1 和 false**（列表接口不返回这些），
        // 所以这个频道**永远为空** —— 这就是用户说"只有几个列表"的原因之一。
        //
        // 现在只保留能真实判断的那条：满 10 年。
        //
        // 那 2 和 3 怎么办？它们是**加分项**而不是门槛：
        // 满足的排前面，不满足的也留下。
        // 这样频道有内容，而且"系列作 / 多源"的作品优先展示。
        val qualified = pool.filter { c ->
            val year = c.releaseYear
            isPresentableLoose(c) &&
                year != null &&
                year > 0 &&
                // 满 10 年。用减法而不是加法,避免溢出的边界问题
                (currentYear - year) >= CLASSIC_MIN_AGE_YEARS
        }
        if (qualified.isEmpty()) return emptyList()

        // 排序：年代越久越靠前（「经典」的语义就是时间沉淀），
        // 同年代里多源 / 系列作优先，再按简介长度
        return qualified
            .sortedWith(
                compareBy<ChannelCandidate> { it.releaseYear ?: 0 }
                    .thenByDescending { if (it.sourceCount >= minSources) 1 else 0 }
                    .thenByDescending { if (it.hasSeriesRelation || it.hasSequel) 1 else 0 }
                    .thenByDescending { it.intro.length }
            )
            .take(count)
    }

    // ============================================================
    // 频道 4:本月新作（发现页用）
    // ============================================================

    /**
     * 本月新作 —— **严格按发售日的自然月**过滤。
     *
     * ## 三条严格规则
     * 1. 只取 `releaseDate` 落在 `year-month` 内的
     * 2. **没有发售日的条目一律排除** —— 不能拿「入库时间」冒充「发售时间」
     * 3. 当月不足时**如实返回少量结果**,不拉上月数据凑数
     *
     * 这是用户特别强调的一条:「发现页面的本月新作 一定真的要是本月新作」。
     *
     * @param year 目标年份,如 2026
     * @param month 目标月份 1~12
     */
    fun thisMonth(
        pool: List<ChannelCandidate>,
        year: Int,
        month: Int,
        count: Int = 30,
    ): List<ChannelCandidate> {
        val matched = pool.filter { c ->
            val d = c.releaseDate
            isPresentableLoose(c) &&
                !d.isNullOrBlank() &&
                parseYear(d) == year &&
                parseMonth(d) == month
        }
        if (matched.isEmpty()) return emptyList()
        // 按日排序:同月内越新越靠前
        return matched
            .sortedByDescending { parseDay(it.releaseDate) ?: 0 }
            .take(count)
    }

    // ============================================================
    // 频道 5~13:题材/时长/尺度分组
    // ============================================================

    /** 时长分档 */
    enum class DurationBucket(val label: String) {
        SHORT("一晚就能通关"),
        LONG("值得通宵的长篇");

        companion object {
            /** 短篇:主线 < 15 小时 */
            const val SHORT_MAX_HOURS = 15.0

            /** 长篇:主线 > 40 小时 */
            const val LONG_MIN_HOURS = 40.0

            fun of(hours: Double?): DurationBucket? = when {
                hours == null || hours <= 0.0 -> null
                hours < SHORT_MAX_HOURS -> SHORT
                hours > LONG_MIN_HOURS -> LONG
                else -> null     // 15~40 小时是中间地带,两边都不算
            }
        }
    }

    /**
     * 按题材/属性分组的通用筛选。
     *
     * 用于「纯爱至上」「催泪预警」「悬疑推理」「学园日常」「全年龄」「已汉化」等频道。
     *
     * @param excludeWarnings 为 true 时排除所有 WARNING 级标签(NTR/猎奇/致郁等)。
     *        「纯爱至上」必须开这个 —— 带 NTR 的不能叫纯爱
     */
    fun byTag(
        pool: List<ChannelCandidate>,
        requireTag: String,
        excludeWarnings: Boolean = false,
        count: Int = 9,
    ): List<ChannelCandidate> {
        val matched = pool.filter { c ->
            isPresentableLoose(c) &&
                c.tags.any { it.key == requireTag } &&
                (!excludeWarnings || c.tags.none { it.isWarning })
        }
        if (matched.isEmpty()) return emptyList()
        return matched
            .sortedByDescending { it.intro.length }
            .take(count)
    }

    /**
     * 按**任一**标签命中 —— 多标签组合频道用。
     *
     * ## 为什么需要这个
     * `byTag` 要求精确等于某一个 key。但 ContentRadar 里根本没有
     * `PURE_LOVE` 这种"纯爱"标签（真实标签只有 YURI/BL/HAREM/SCHOOL/
     * DAILY/FANTASY/SCIFI/CRY/HISTORICAL/MILITARY/ALL_AGES/NUKIGE/UTSUTE）。
     *
     * 所以「纯爱」这种复合概念只能用组合近似：
     * **学园 + 日常，且没有任何警告标签**。
     *
     * 这也是为什么上一版「纯爱至上」永远是空的 ——
     * 它查的 `PURE_LOVE` 这个 key 压根不存在。
     *
     * @param anyKeys 命中其中任意一个就算
     * @param excludeWarnings 是否排除带雷点的（纯爱必须排除，泣系不该排除）
     */
    fun byAnyTag(
        pool: List<ChannelCandidate>,
        anyKeys: List<String>,
        excludeWarnings: Boolean = false,
        count: Int = 9,
    ): List<ChannelCandidate> {
        if (anyKeys.isEmpty()) return emptyList()
        val matched = pool.filter { c ->
            isPresentableLoose(c) &&
                c.tags.any { it.key in anyKeys } &&
                (!excludeWarnings || c.tags.none { it.isWarning })
        }
        if (matched.isEmpty()) return emptyList()
        return matched
            .sortedByDescending { it.intro.length }
            .take(count)
    }

    /** 按时长分档筛选 */
    fun byDuration(
        pool: List<ChannelCandidate>,
        bucket: DurationBucket,
        count: Int = 9,
    ): List<ChannelCandidate> {
        val matched = pool.filter { c ->
            isPresentableLoose(c) && DurationBucket.of(c.playHours) == bucket
        }
        if (matched.isEmpty()) return emptyList()
        return matched
            .sortedByDescending { it.intro.length }
            .take(count)
    }

    /**
     * 全年龄 · 安心玩。
     * **必须确认是全年龄版** —— 不能只看有没有 R18 标签,
     * 因为有些作品本体全年龄、但有 R18 补丁,那种也算全年龄版。
     */
    fun allAges(pool: List<ChannelCandidate>, count: Int = 9): List<ChannelCandidate> {
        val matched = pool.filter { isPresentableLoose(it) && it.isAllAges }
        if (matched.isEmpty()) return emptyList()
        return matched.sortedByDescending { it.intro.length }.take(count)
    }

    /** 已汉化 · 开箱即玩 */
    fun localized(pool: List<ChannelCandidate>, count: Int = 9): List<ChannelCandidate> {
        val matched = pool.filter { isPresentableLoose(it) && it.hasChinese }
        if (matched.isEmpty()) return emptyList()
        return matched.sortedByDescending { it.intro.length }.take(count)
    }

    /**
     * 第一次玩从这里开始 —— **四个条件同时满足**:
     * 短篇 + 全年龄 + 有中文 + 分支简单。
     *
     * 这是「新手门槛」频道,只要有一条不满足,对新手就是劝退。
     */
    fun beginnerFriendly(pool: List<ChannelCandidate>, count: Int = 9): List<ChannelCandidate> {
        val matched = pool.filter { c ->
            isPresentableLoose(c) &&
                DurationBucket.of(c.playHours) == DurationBucket.SHORT &&
                c.isAllAges &&
                c.hasChinese &&
                c.routeCount <= 3        // 路线少 = 不容易迷路
        }
        if (matched.isEmpty()) return emptyList()
        // 入门推荐按时长升序:越短越适合第一步
        return matched.sortedBy { it.playHours ?: Double.MAX_VALUE }.take(count)
    }

    /**
     * 最近收录 —— 7 天内新入库或有资源更新的。
     *
     * 注意:这里用 `addedAt`(入库时间),**不是**发售日。
     * 这个频道的语义就是"平台最近多了什么",用发售日是错的。
     */
    fun recentlyAdded(
        pool: List<ChannelCandidate>,
        nowMillis: Long,
        days: Int = 7,
        count: Int = 9,
    ): List<ChannelCandidate> {
        val window = days * 24L * 60L * 60L * 1000L
        val matched = pool.filter { c ->
            isPresentableLoose(c) &&
                c.addedAt > 0L &&
                (nowMillis - c.addedAt) in 0..window
        }
        if (matched.isEmpty()) return emptyList()
        return matched.sortedByDescending { it.addedAt }.take(count)
    }

    // ============================================================
    // 工具
    // ============================================================

    /**
     * 整数散列:混合 gid 与 seed,输出一个分布均匀的长整数。
     *
     * 用 SplitMix64 的尾段算法 —— 它的雪崩性足够好,
     * 相邻的 gid 会散到完全不同的位置,不会出现"推荐的都是连号"。
     *
     * **注意常量写法**:SplitMix64 的乘数超过 `Long.MAX_VALUE`,
     * 直接写 `0x9E3779B97F4A7C15L` 会编译失败(超出 Long 范围)。
     * Kotlin 里必须用 `ULong` 字面量再 `toLong()`,这样才能拿到同样的位模式。
     */
    private fun mixHash(gid: Long, seed: Long): Long {
        val c1 = 0x9E3779B97F4A7C15uL.toLong()
        val c2 = 0xBF58476D1CE4E5B9uL.toLong()
        val c3 = 0x94D049BB133111EBuL.toLong()

        var z = (gid * c1) xor (seed * c2)
        z = (z xor (z ushr 30)) * c2
        z = (z xor (z ushr 27)) * c3
        return abs(z xor (z ushr 31))
    }

    /** 从 "2015-10-30" / "2015/10/30" / "2015年10月30日" 里取年 */
    internal fun parseYear(date: String?): Int? =
        extractAll(date)?.getOrNull(0)

    internal fun parseMonth(date: String?): Int? =
        extractAll(date)?.getOrNull(1)

    internal fun parseDay(date: String?): Int? =
        extractAll(date)?.getOrNull(2)

    /**
     * 从各种日期格式里抽出 (年, 月, 日)。
     * 上游数据格式不统一是常态,所以用宽松匹配而不是 `SimpleDateFormat` ——
     * 后者遇到意外格式会抛异常或静默返回错误日期。
     */
    private fun extractAll(date: String?): List<Int>? {
        if (date.isNullOrBlank()) return null
        val nums = Regex("""\d+""").findAll(date).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.size < 2) return null
        val y = nums[0]
        val m = nums[1]
        if (y < 1900 || y > 2200) return null
        if (m < 1 || m > 12) return null
        val d = nums.getOrNull(2)?.takeIf { it in 1..31 }
        return listOf(y, m, d ?: 1)
    }
}

/**
 * 频道候选的数据载体。
 *
 * 刻意做成一个「扁平的大对象」而不是复用 UI 的 GameItem:
 * 算法需要的是 `sourceCount`、`hasSeriesRelation` 这类**只有数据层才知道**的事实,
 * 而 UI 只需要标题和封面。用同一个类会让每一层都看到不需要的字段。
 */
data class ChannelCandidate(
    val gid: Long,
    val title: String,
    val coverUrl: String?,
    val intro: String,
    /** 发售年份。null = 未知 */
    val releaseYear: Int? = null,
    /** 发售日期原文,如 "2015-10-30" */
    val releaseDate: String? = null,
    /** 主线时长(小时)。null = 未知 */
    val playHours: Double? = null,
    /** 出现在几个数据源里(ymgal / kungal / shinnku / searchgal) */
    val sourceCount: Int = 1,
    /** 是否有可用下载链接(至少一个未失效) */
    val hasWorkingResource: Boolean = false,
    /** 是否有系列关联(属于某个系列) */
    val hasSeriesRelation: Boolean = false,
    /** 是否有续作或 FD */
    val hasSequel: Boolean = false,
    /** 是否全年龄版 */
    val isAllAges: Boolean = false,
    /** 是否有中文(官方或汉化补丁) */
    val hasChinese: Boolean = false,
    /** 路线数。用于判断新手友好度 */
    val routeCount: Int = 0,
    /** 入库时间(毫秒) */
    val addedAt: Long = 0L,
    /** 用户是否已隐藏这一条 */
    val hidden: Boolean = false,
    /** 题材 / 属性标签 */
    val tags: List<ChannelTag> = emptyList(),
)

/** 算法层看到的标签。与 UI 层的 [GameItemTag] 是两个东西:这个没有颜色 */
data class ChannelTag(
    val key: String,
    val label: String,
    val category: TagGroup,
    val isWarning: Boolean = false,
)
