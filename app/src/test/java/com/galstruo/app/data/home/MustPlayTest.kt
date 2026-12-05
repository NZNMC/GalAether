package com.galstruo.app.data.home

import com.galstruo.app.data.nextmoe.NextMoeRating
import com.galstruo.app.data.nextmoe.NextMoeWork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「精品 galgame」的评分聚合与筛选测试。
 *
 * ## 背景
 * 用户要求：
 * > 我觉得首页不该只放近年的，要放精品 galgame
 *
 * 但**月幕接口根本不返回评分**（实测列表和详情都没有 score 字段，
 * `GameItem.score` 一直是空的）。所以「精品」只能基于 NextMoe 的
 * 多源评分算 —— 这个测试锁住那套聚合逻辑。
 *
 * ## 最容易被改坏的地方
 * 1. **归一化**：ErogameScape 是 100 分制、DLsite 是 5 分制。
 *    如果直接平均原始值，100 分制的源会独占权重。
 * 2. **样本量门槛**：几十个人打出的 9.5 分不可信。
 * 3. **HLTB 不该参与**：它是时长不是质量。
 */
class MustPlayTest {

    private fun work(
        id: String = "1",
        releaseDate: String? = "2015-06-26",
        ratings: List<NextMoeRating> = emptyList(),
    ) = NextMoeWork(
        id = id,
        displayName = "Test",
        localizedName = null,
        releaseDate = releaseDate,
        contentRating = "all_ages",
        contentLimit = "sfw",
        medium = "galgame",
        coverUrl = null,
        bannerUrl = null,
        coverWidth = null,
        coverHeight = null,
        companyName = null,
        companyId = null,
        ratings = ratings,
    )

    private fun r(source: String, score: Double?, votes: Int?) =
        NextMoeRating(source = source, score = score, count = votes)

    // ============================================================
    // qualityScore 归一化
    // ============================================================

    @Test
    fun `无评分返回 null`() {
        assertNull("没有 ratings 时不该编造评分", work().qualityScore)
    }

    @Test
    fun `单源 VNDB 直接采用`() {
        val w = work(ratings = listOf(r("vndb", 8.5, 1000)))
        assertEquals(8.5, w.qualityScore!!, 0.001)
    }

    @Test
    fun `ErogameScape 的 100 分制要归一到 10 分制`() {
        // 88 分（100 分制）应该变成 8.8，而不是当成 88 分参与平均
        val w = work(ratings = listOf(r("erogamescape", 88.0, 500)))
        assertEquals(
            "100 分制没归一化 —— 会让这个源独占权重",
            8.8,
            w.qualityScore!!,
            0.001,
        )
    }

    @Test
    fun `DLsite 的 5 分制要归一到 10 分制`() {
        val w = work(ratings = listOf(r("dlsite", 4.5, 500)))
        assertEquals(9.0, w.qualityScore!!, 0.001)
    }

    @Test
    fun `HLTB 不参与评分`() {
        // HLTB 是通关时长（小时），不是质量指标
        val w = work(ratings = listOf(r("howlongtobeat", 84.0, 500)))
        assertNull("HLTB 是时长不是评分，不该被当质量用", w.qualityScore)
    }

    @Test
    fun `样本量不足 30 的源被忽略`() {
        // 只有 5 个人打 9.9 分 —— 不可信
        val w = work(ratings = listOf(r("vndb", 9.9, 5)))
        assertNull("样本量 <30 的源应该被忽略", w.qualityScore)
    }

    @Test
    fun `多源加权结果在合理区间`() {
        val w = work(
            ratings = listOf(
                r("vndb", 8.5, 5000),
                r("bangumi", 8.0, 3000),
                r("erogamescape", 85.0, 800),
            )
        )
        val s = w.qualityScore
        assertNotNull(s)
        // 三个源都在 8~8.5 之间，加权后应该也在这个区间
        assertTrue("加权结果 $s 超出预期区间", s!! in 7.9..8.7)
    }

    // ============================================================
    // mustPlay 筛选
    // ============================================================

    @Test
    fun `低于评分门槛的被排除`() {
        val pool = listOf(
            work("a", ratings = listOf(r("vndb", 9.0, 1000))),   // 高
            work("b", ratings = listOf(r("vndb", 6.0, 1000))),   // 低
        )
        val out = NextMoeChannels.mustPlay(pool, currentYear = 2026, minScore = 7.5)
        assertEquals(1, out.size)
        assertEquals("a", out.first().id)
    }

    @Test
    fun `太新的作品被排除`() {
        // "精品"要经得起时间 —— 当年新作分数再高也可能只是话题热度
        val pool = listOf(
            work("old", releaseDate = "2010-01-01", ratings = listOf(r("vndb", 9.0, 1000))),
            work("new", releaseDate = "2025-12-01", ratings = listOf(r("vndb", 9.5, 1000))),
        )
        val out = NextMoeChannels.mustPlay(pool, currentYear = 2026, minAge = 3)
        assertEquals("2025 年的作品不满 3 年，不该进精品榜", 1, out.size)
        assertEquals("old", out.first().id)
    }

    @Test
    fun `按评分降序排列`() {
        val pool = listOf(
            work("mid", ratings = listOf(r("vndb", 8.0, 1000))),
            work("high", ratings = listOf(r("vndb", 9.2, 1000))),
            work("low", ratings = listOf(r("vndb", 7.6, 1000))),
        )
        val out = NextMoeChannels.mustPlay(pool, currentYear = 2026)
        assertEquals(listOf("high", "mid", "low"), out.map { it.id })
    }

    @Test
    fun `无评分的作品不进精品榜`() {
        val pool = listOf(
            work("noScore", ratings = emptyList()),
            work("hasScore", ratings = listOf(r("vndb", 8.5, 1000))),
        )
        val out = NextMoeChannels.mustPlay(pool, currentYear = 2026)
        assertEquals("无评分无法判断质量，不该硬塞进精品榜", 1, out.size)
        assertEquals("hasScore", out.first().id)
    }

    @Test
    fun `空池返回空`() {
        assertTrue(NextMoeChannels.mustPlay(emptyList(), currentYear = 2026).isEmpty())
    }
}
