package com.galstruo.app.data.home

import com.galstruo.app.data.tags.TagGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页频道算法测试。
 *
 * 这些测试存在的理由:用户明确要求「不能什么都往上放」。
 * 而"规则"这种东西最容易在下一次重构里被悄悄改坏 ——
 * 比如有人为了"让页面看起来满一点"而把门槛调低。
 * 有了这些测试,那种改动会立刻失败。
 */
class HomeChannelsTest {

    // ------------------------------------------------------------
    // 构造工具
    // ------------------------------------------------------------

    private fun candidate(
        gid: Long = 1L,
        title: String = "测试作品",
        cover: String? = "https://example.com/c.jpg",
        intro: String = "这是一个足够长的简介，用来通过数据完整性门槛，避免被过滤掉。",
        year: Int? = 2015,
        date: String? = "2015-10-30",
        hours: Double? = 35.0,
        sources: Int = 2,
        hasRes: Boolean = true,
        series: Boolean = false,
        sequel: Boolean = false,
        allAges: Boolean = false,
        chinese: Boolean = false,
        routes: Int = 2,
        addedAt: Long = 0L,
        hidden: Boolean = false,
        tags: List<ChannelTag> = emptyList(),
    ) = ChannelCandidate(
        gid = gid,
        title = title,
        coverUrl = cover,
        intro = intro,
        releaseYear = year,
        releaseDate = date,
        playHours = hours,
        sourceCount = sources,
        hasWorkingResource = hasRes,
        hasSeriesRelation = series,
        hasSequel = sequel,
        isAllAges = allAges,
        hasChinese = chinese,
        routeCount = routes,
        addedAt = addedAt,
        hidden = hidden,
        tags = tags,
    )

    private fun tag(
        key: String,
        label: String = key,
        group: TagGroup = TagGroup.FLAVOR,
        warning: Boolean = false,
    ) = ChannelTag(key = key, label = label, category = group, isWarning = warning)

    // ------------------------------------------------------------
    // 基础门槛
    // ------------------------------------------------------------

    @Test
    fun `缺封面的条目不算可展示`() {
        assertFalse(HomeChannels.isPresentable(candidate(cover = null)))
        assertFalse(HomeChannels.isPresentable(candidate(cover = "")))
        assertTrue(HomeChannels.isPresentable(candidate(cover = "https://x/y.jpg")))
    }

    @Test
    fun `占位简介等于没有简介`() {
        // 这是关键:上游经常返回「暂无简介」，如果不拦，首页会出现一堆空壳
        for (placeholder in listOf("暂无简介", "无简介", "暂无", "N/A", "null", "-")) {
            assertFalse(
                "占位文字 [$placeholder] 应该被拒绝",
                HomeChannels.isPresentable(candidate(intro = placeholder)),
            )
        }
    }

    @Test
    fun `被隐藏的条目不进任何频道`() {
        val hidden = candidate(hidden = true, hasRes = true)
        assertTrue(HomeChannels.dailyPick(listOf(hidden), 1, emptySet()).isEmpty())
        assertTrue(HomeChannels.classics(listOf(hidden), 2026).isEmpty())
    }

    @Test
    fun `简介过短的条目不能进今日推荐`() {
        val short = candidate(intro = "很短")
        assertTrue(HomeChannels.dailyPick(listOf(short), 1, emptySet()).isEmpty())
    }

    // ------------------------------------------------------------
    // 今日推荐
    // ------------------------------------------------------------

    @Test
    fun `今日推荐必须排除没有可用资源的条目`() {
        // 用户原话:「你不能什么 gal 都往上面推荐」
        // 推荐了却下不了，是最伤的体验
        val noRes = candidate(gid = 1, hasRes = false)
        val hasRes = candidate(gid = 2, hasRes = true)

        val picked = HomeChannels.dailyPick(listOf(noRes, hasRes), seed = 1, recentlyShown = emptySet())
        assertEquals(1, picked.size)
        assertEquals(2L, picked[0].gid)
    }

    @Test
    fun `今日推荐同一天内结果稳定`() {
        // 用日期做种子:同一天多次调用必须得到同样的结果，
        // 否则用户滑走再滑回来会发现推荐换了
        val pool = (1L..30L).map { candidate(gid = it, title = "作品$it") }

        val first = HomeChannels.dailyPick(pool, seed = 20261128, recentlyShown = emptySet())
        val second = HomeChannels.dailyPick(pool, seed = 20261128, recentlyShown = emptySet())

        assertEquals(first.map { it.gid }, second.map { it.gid })
    }

    @Test
    fun `今日推荐换一天会换一批`() {
        val pool = (1L..50L).map { candidate(gid = it, title = "作品$it") }

        val day1 = HomeChannels.dailyPick(pool, seed = 20261128, recentlyShown = emptySet()).map { it.gid }
        val day2 = HomeChannels.dailyPick(pool, seed = 20261129, recentlyShown = emptySet()).map { it.gid }

        // 不断言完全不同（可能偶然重合），但至少要"不完全相同"
        assertTrue("换天应该换一批，但两天结果完全一致", day1 != day2)
    }

    @Test
    fun `今日推荐排除最近推过的`() {
        val pool = (1L..10L).map { candidate(gid = it, title = "作品$it") }
        val shown = setOf(1L, 2L, 3L, 4L, 5L)

        val picked = HomeChannels.dailyPick(pool, seed = 7, recentlyShown = shown)
        assertTrue("不应该再推 recent 里的", picked.none { it.gid in shown })
    }

    @Test
    fun `今日推荐池空时返回空而不是报错`() {
        assertTrue(HomeChannels.dailyPick(emptyList(), 1, emptySet()).isEmpty())
    }

    // ------------------------------------------------------------
    // 猜你喜欢
    // ------------------------------------------------------------

    @Test
    fun `猜你喜欢冷启动返回空`() {
        // 用户什么都没收藏时，宁可整块隐藏，也不塞随机内容冒充
        val pool = (1L..10L).map { candidate(gid = it) }
        assertTrue(HomeChannels.forYou(pool, history = emptyList(), alreadyOwned = emptySet()).isEmpty())
    }

    @Test
    fun `猜你喜欢不统计警告类标签`() {
        // 收藏了一部带 NTR 的作品，不代表喜欢 NTR。
        // 把「踩过雷」理解成「想看更多雷」是推荐系统最典型的事故。
        val ntrTag = tag("NTR", group = TagGroup.WARNING, warning = true)
        val history = listOf(candidate(gid = 1, tags = listOf(ntrTag)))

        val pool = listOf(
            candidate(gid = 2, tags = listOf(ntrTag)),        // 也有 NTR
            candidate(gid = 3, tags = listOf(tag("PURE_LOVE"))),
        )

        val result = HomeChannels.forYou(pool, history, alreadyOwned = setOf(1L))
        // 只统计 FLAVOR，所以兴趣画像为空 → 返回空
        assertTrue("警告类标签不应构成兴趣画像", result.isEmpty())
    }

    @Test
    fun `猜你喜欢推荐口味相近且未收藏的作品`() {
        val pureLove = tag("PURE_LOVE", "纯爱")
        val history = listOf(
            candidate(gid = 1, tags = listOf(pureLove)),
            candidate(gid = 2, tags = listOf(pureLove)),
        )
        val pool = listOf(
            candidate(gid = 3, tags = listOf(pureLove), intro = "一部纯爱作品，简介写得比较完整，长度足够通过门槛。"),
            candidate(gid = 4, tags = listOf(tag("HORROR"))),   // 口味不符
            candidate(gid = 5, tags = listOf(pureLove)),        // 但已收藏
        )

        val result = HomeChannels.forYou(pool, history, alreadyOwned = setOf(1L, 2L, 5L))
        assertEquals(1, result.size)
        assertEquals(3L, result[0].gid)
    }

    @Test
    fun `猜你喜欢按标签重合度排序`() {
        val a = tag("PURE_LOVE", "纯爱")
        val b = tag("NAKI", "泣系")
        val history = listOf(
            candidate(gid = 1, tags = listOf(a, b)),
            candidate(gid = 2, tags = listOf(a, b)),
        )
        val pool = listOf(
            candidate(gid = 3, tags = listOf(a), intro = "只重合一个标签，简介长度适中足够通过门槛测试。"),
            candidate(gid = 4, tags = listOf(a, b), intro = "重合两个标签，应该排在更前面，简介也够长。"),
        )

        val result = HomeChannels.forYou(pool, history, alreadyOwned = emptySet())
        assertEquals(4L, result[0].gid)   // 重合 2 个的在前
    }

    // ------------------------------------------------------------
    // 热门经典
    // ------------------------------------------------------------

    @Test
    fun `不满十年的作品不算经典`() {
        // 用户原话:「不能什么都称为经典」
        val newGame = candidate(gid = 1, year = 2023, series = true)
        assertTrue(HomeChannels.classics(listOf(newGame), currentYear = 2026).isEmpty())
    }

    @Test
    fun `刚好满十年算经典`() {
        val exactly10 = candidate(gid = 1, year = 2016, series = true)
        val result = HomeChannels.classics(listOf(exactly10), currentYear = 2026)
        assertEquals(1, result.size)
    }

    @Test
    fun `经典频道不再要求多源和系列关系`() {
        // ============================================================
        // 这条测试的语义变了，说明为什么
        // ============================================================
        //
        // 旧规则要求 sourceCount >= 2 且 (hasSeriesRelation || hasSequel)。
        // 但首页数据来自月幕的列表接口，那个接口**不返回**这两项 ——
        // HomeChannelBuilder 里它们是硬编码的 `1` 和 `false`。
        //
        // 结果：「热门经典」这个频道**永远为空**。
        // 这就是用户报的"首页只有几个列表"的直接原因之一。
        //
        // 新规则：满 10 年就算经典（这是"经典"的字面定义）。
        // 多源 / 系列关系降级为**排序加分项**，不再是准入门槛。
        //
        // 下面验证：单源、无系列关联的老作品也能进频道
        // （否则这个频道在实际数据里永远是空的）。

        val singleSourceNoSeries = candidate(
            gid = 1, year = 2004, sources = 1, series = false, sequel = false,
        )
        assertEquals(
            "满 10 年的作品就该是经典，不该因为数据源不给 series 信息就排除",
            1,
            HomeChannels.classics(listOf(singleSourceNoSeries), currentYear = 2026).size,
        )
    }

    @Test
    fun `经典排序仍然优先多源和系列作`() {
        // 虽然不再是门槛，但这些信号仍然有意义 ——
        // 同年代的作品里，多源 / 有续作的应该排前面
        val plain = candidate(gid = 1, year = 2004, sources = 1, series = false)
        val multi = candidate(gid = 2, year = 2004, sources = 3, series = false)
        val series = candidate(gid = 3, year = 2004, sources = 1, sequel = true)

        val result = HomeChannels.classics(listOf(plain, multi, series), currentYear = 2026)
        assertEquals("三部都该入选", 3, result.size)
        // multi 有多源加分，应该排在 plain 前面
        assertTrue(
            "多源作品应排在单源之前",
            result.indexOfFirst { it.gid == 2L } < result.indexOfFirst { it.gid == 1L },
        )
    }

    @Test
    fun `没有发售年的作品不算经典`() {
        val noYear = candidate(gid = 1, year = null, series = true, sources = 3)
        assertTrue(HomeChannels.classics(listOf(noYear), currentYear = 2026).isEmpty())
    }

    @Test
    fun `经典按年代升序排列`() {
        val old = candidate(gid = 1, year = 2004, sources = 3, series = true)
        val newer = candidate(gid = 2, year = 2010, sources = 3, series = true)

        val result = HomeChannels.classics(listOf(newer, old), currentYear = 2026)
        assertEquals(2004, result[0].releaseYear)   // 更老的在前
    }

    // ------------------------------------------------------------
    // 本月新作
    // ------------------------------------------------------------

    @Test
    fun `本月新作严格按发售月过滤`() {
        // 用户原话:「发现页面的本月新作 一定真的要是本月新作」
        val thisMonth = candidate(gid = 1, date = "2026-11-15")
        val lastMonth = candidate(gid = 2, date = "2026-10-30")
        val nextMonth = candidate(gid = 3, date = "2026-12-01")

        val result = HomeChannels.thisMonth(listOf(thisMonth, lastMonth, nextMonth), year = 2026, month = 11)
        assertEquals(1, result.size)
        assertEquals(1L, result[0].gid)
    }

    @Test
    fun `没有发售日的条目不能进本月新作`() {
        // 关键:不能拿「入库时间」冒充「发售时间」
        val noDate = candidate(gid = 1, date = null)
        assertTrue(HomeChannels.thisMonth(listOf(noDate), year = 2026, month = 11).isEmpty())
    }

    @Test
    fun `本月新作当月不足时不凑数`() {
        // 只有 2 部就返回 2 部，不拉上月数据填充
        val only2 = listOf(
            candidate(gid = 1, date = "2026-11-01"),
            candidate(gid = 2, date = "2026-11-20"),
        )
        assertEquals(2, HomeChannels.thisMonth(only2, year = 2026, month = 11).size)
    }

    @Test
    fun `本月新作支持多种日期格式`() {
        val formats = listOf(
            candidate(gid = 1, date = "2026-11-15"),
            candidate(gid = 2, date = "2026/11/16"),
            candidate(gid = 3, date = "2026年11月17日"),
        )
        val result = HomeChannels.thisMonth(formats, year = 2026, month = 11)
        assertEquals("三种格式都应被识别", 3, result.size)
    }

    @Test
    fun `非法日期不影响其他条目`() {
        val bad = candidate(gid = 1, date = "不是日期")
        val good = candidate(gid = 2, date = "2026-11-15")
        val result = HomeChannels.thisMonth(listOf(bad, good), year = 2026, month = 11)
        assertEquals(1, result.size)
        assertEquals(2L, result[0].gid)
    }

    // ------------------------------------------------------------
    // 时长分档
    // ------------------------------------------------------------

    @Test
    fun `时长分档边界正确`() {
        assertEquals(HomeChannels.DurationBucket.SHORT, HomeChannels.DurationBucket.of(14.9))
        assertEquals(HomeChannels.DurationBucket.LONG, HomeChannels.DurationBucket.of(40.1))
        // 15~40 是中间地带，两边都不算
        assertEquals(null, HomeChannels.DurationBucket.of(15.0))
        assertEquals(null, HomeChannels.DurationBucket.of(30.0))
        assertEquals(null, HomeChannels.DurationBucket.of(40.0))
        assertEquals(null, HomeChannels.DurationBucket.of(null))
        assertEquals(null, HomeChannels.DurationBucket.of(0.0))
    }

    // ------------------------------------------------------------
    // 纯爱 / 其他题材频道
    // ------------------------------------------------------------

    @Test
    fun `纯爱频道必须排除警告标签`() {
        // 带 NTR 的不能叫纯爱 —— 这是这个频道的核心语义
        val pureLove = tag("PURE_LOVE", "纯爱")
        val ntr = tag("NTR", group = TagGroup.WARNING, warning = true)

        val realPure = candidate(gid = 1, tags = listOf(pureLove))
        val fakePure = candidate(gid = 2, tags = listOf(pureLove, ntr))

        val result = HomeChannels.byTag(
            listOf(realPure, fakePure),
            requireTag = "PURE_LOVE",
            excludeWarnings = true,
        )
        assertEquals(1, result.size)
        assertEquals(1L, result[0].gid)
    }

    @Test
    fun `新手友好需要四个条件全满足`() {
        // 短篇 + 全年龄 + 有中文 + 路线少
        val perfect = candidate(gid = 1, hours = 8.0, allAges = true, chinese = true, routes = 2)

        assertEquals(1, HomeChannels.beginnerFriendly(listOf(perfect)).size)

        // 逐一破坏每个条件。注意：不能用 copy() 改字段名，
        // 这里的名字是 candidate() 的形参，不是 ChannelCandidate 的属性
        assertTrue(
            "时长超长不算新手友好",
            HomeChannels.beginnerFriendly(listOf(candidate(gid = 2, hours = 50.0, allAges = true, chinese = true, routes = 2))).isEmpty(),
        )
        assertTrue(
            "非全年龄不算新手友好",
            HomeChannels.beginnerFriendly(listOf(candidate(gid = 3, hours = 8.0, allAges = false, chinese = true, routes = 2))).isEmpty(),
        )
        assertTrue(
            "无中文不算新手友好",
            HomeChannels.beginnerFriendly(listOf(candidate(gid = 4, hours = 8.0, allAges = true, chinese = false, routes = 2))).isEmpty(),
        )
        assertTrue(
            "路线太多不算新手友好",
            HomeChannels.beginnerFriendly(listOf(candidate(gid = 5, hours = 8.0, allAges = true, chinese = true, routes = 5))).isEmpty(),
        )
    }

    @Test
    fun `新手友好按时长升序`() {
        val a = candidate(gid = 1, hours = 10.0, allAges = true, chinese = true, routes = 2)
        val b = candidate(gid = 2, hours = 4.0, allAges = true, chinese = true, routes = 2)

        val result = HomeChannels.beginnerFriendly(listOf(a, b))
        assertEquals(2L, result[0].gid)   // 4 小时的在前
    }

    @Test
    fun `最近收录用入库时间而不是发售日`() {
        val now = 1_700_000_000_000L
        val day = 24L * 60L * 60L * 1000L

        val fresh = candidate(gid = 1, addedAt = now - 2 * day)
        val stale = candidate(gid = 2, addedAt = now - 10 * day)

        val result = HomeChannels.recentlyAdded(listOf(fresh, stale), nowMillis = now)
        assertEquals(1, result.size)
        assertEquals(1L, result[0].gid)
    }

    @Test
    fun `最近收录按时间倒序`() {
        val now = 1_700_000_000_000L
        val day = 24L * 60L * 60L * 1000L

        val older = candidate(gid = 1, addedAt = now - 5 * day)
        val newer = candidate(gid = 2, addedAt = now - 1 * day)

        val result = HomeChannels.recentlyAdded(listOf(older, newer), nowMillis = now)
        assertEquals(2L, result[0].gid)   // 更新的在前
    }

    // ------------------------------------------------------------
    // 全年龄 / 汉化
    // ------------------------------------------------------------

    @Test
    fun `全年龄频道只收全年龄版`() {
        val allAges = candidate(gid = 1, allAges = true)
        val r18 = candidate(gid = 2, allAges = false)

        val result = HomeChannels.allAges(listOf(allAges, r18))
        assertEquals(1, result.size)
        assertEquals(1L, result[0].gid)
    }

    @Test
    fun `汉化频道只收有中文的`() {
        val cn = candidate(gid = 1, chinese = true)
        val raw = candidate(gid = 2, chinese = false)

        val result = HomeChannels.localized(listOf(cn, raw))
        assertEquals(1, result.size)
    }
}
