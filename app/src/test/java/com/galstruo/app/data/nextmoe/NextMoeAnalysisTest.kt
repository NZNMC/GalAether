package com.galstruo.app.data.nextmoe

import com.galstruo.app.data.library.LengthBucket
import com.galstruo.app.data.library.RunOnAndroid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `NextMoeAnalysis` 的判据测试 —— 问题 9 第二半的守卫。
 *
 * ## 这个测试守什么
 * 用户报过的最难查的一类 bug 是「标注与实际不符」
 * （「首页显示全年龄，点进去却显示 R18」）。根因是两边字段语义不同，
 * 却被当成同一个东西展示。
 *
 * 所以在 NextMoe 页做「数据分析」时，最大的风险不是算错，
 * 而是**在没有数据时编一个结论**。这几条测试专门守那个边界。
 */
class NextMoeAnalysisTest {

    private fun work(
        id: String = "4",
        name: String = "Summer Pockets",
        localized: String? = "夏日口袋",
        rating: String = "all_ages",
        limit: String = "sfw",
    ) = NextMoeWork(
        id = id,
        displayName = name,
        localizedName = localized,
        releaseDate = "2018-06-29",
        contentRating = rating,
        contentLimit = limit,
        medium = "galgame",
        coverUrl = null,
        bannerUrl = null,
        coverWidth = null,
        coverHeight = null,
        companyName = null,
        companyId = null,
    )

    private fun rel(platform: String?, language: String? = null) =
        NextMoeRelease(id = "1", platform = platform, language = language, releaseDate = null)

    // ============================================================
    // 手机可运行性 —— 唯一有事实依据的一项
    // ============================================================

    @Test
    fun `有 and 发行版就是安卓原生`() {
        val f = NextMoeAnalysis.runOnAndroid(
            work(),
            listOf(rel("win"), rel("and"), rel("ios")),
        )
        assertTrue("有 and 平台就该判成可原生运行", f.known)
        assertEquals(RunOnAndroid.NATIVE.label, f.label)
    }

    @Test
    fun `只有 win 就是需要模拟器`() {
        val f = NextMoeAnalysis.runOnAndroid(work(), listOf(rel("win"), rel("win"), rel("swi")))
        assertTrue(f.known)
        assertEquals(RunOnAndroid.EMULATOR.label, f.label)
    }

    @Test
    fun `只有 ios 单独说明`() {
        // 只有 iOS 不能判成"安卓原生"，也不能判成"仅 PC"——
        // 那两种都说错了。单独一档才对（用户可能想用 iOS 设备玩）。
        val f = NextMoeAnalysis.runOnAndroid(work(), listOf(rel("ios")))
        assertEquals("仅 iOS", f.label)
    }

    @Test
    fun `没有发行版数据时不编结论`() {
        // 这是关键守卫。空 releases 时如果返回 EMULATOR/PC_ONLY，
        // 就是在没有依据的情况下给用户一个"手机上跑不了"的判断。
        val f = NextMoeAnalysis.runOnAndroid(work(), emptyList())
        assertFalse("没有平台数据时必须标 known=false", f.known)
        assertEquals(RunOnAndroid.UNKNOWN.label, f.label)
    }

    // ============================================================
    // 长短篇 —— 数据不足，必须如实标"暂无"
    // ============================================================

    @Test
    fun `没有长度依据时返回未知而不是猜一个`() {
        // 实测：NextMoe 的 intro 为空、无 staff、HLTB score 是归一化分不是时长。
        // 所以无标签时**只能**返回 UNKNOWN。
        val f = NextMoeAnalysis.length(listOf(NextMoeTag("4", "Galgame")))
        assertFalse("没有依据时必须标 known=false", f.known)
        assertEquals(LengthBucket.UNKNOWN.label, f.label)
    }

    @Test
    fun `标签里写明短篇才认短篇`() {
        val f = NextMoeAnalysis.length(listOf(NextMoeTag("1", "短編")))
        assertTrue(f.known)
        assertEquals(LengthBucket.SHORT.label, f.label)
    }

    @Test
    fun `标签里写明长篇才认长篇`() {
        val f = NextMoeAnalysis.length(listOf(NextMoeTag("1", "長編")))
        assertTrue(f.known)
        assertEquals(LengthBucket.LONG.label, f.label)
    }

    // ============================================================
    // 汉化 —— 最容易谎报的一项
    // ============================================================

    @Test
    fun `language 全空时不判成生肉`() {
        // ## 这条测试在防什么
        // 错误做法是：没有 language → 认为"没中文" → 显示"生肉"。
        // 那是**谎报**。实测 56 条 releases 的 language 全为空，
        // 如果据此判"生肉"，几乎每部作品都会被标成生肉 —— 包括大量有汉化的。
        //
        // 正确做法是标"暂无数据"，并引导用户看资源行的「汉化」标记。
        val f = NextMoeAnalysis.chineseStatus(listOf(rel("win"), rel("and")))
        assertFalse("language 为空时必须标 known=false", f.known)
        assertEquals("暂无数据", f.label)
    }

    @Test
    fun `有中文 language 才算有汉化`() {
        val f = NextMoeAnalysis.chineseStatus(listOf(rel("win", "zh-Hans")))
        assertTrue(f.known)
        assertEquals("有中文版", f.label)
    }

    @Test
    fun `只有日文 language 时明确说无中文`() {
        val f = NextMoeAnalysis.chineseStatus(listOf(rel("win", "ja")))
        assertTrue(f.known)
        assertEquals("无中文版", f.label)
    }

    @Test
    fun `中文名不会让汉化判定变成有中文`() {
        // 「有中文名」≠「游戏内是中文」。这条守的是那条界线：
        // 判据只看 release.language，不看 localizedName。
        // 传一个中文名很明确的作品，但没有 lang 数据 → 仍然必须是"暂无数据"。
        val f = NextMoeAnalysis.chineseStatus(listOf(rel("win")))
        assertFalse(
            "localizedName 存在不应影响汉化判定 —— 那是条目元数据，不是发行版语言",
            f.known,
        )
    }

    // ============================================================
    // 内容雷达
    // ============================================================

    @Test
    fun `标签里的题材词会被扫进雷达`() {
        // 月幕开放接口没有 tags，这是 NextMoe 的增量价值。
        val r = NextMoeAnalysis.radar(
            work(name = "Some Game", localized = null),
            listOf(NextMoeTag("1", "百合"), NextMoeTag("2", "纯爱")),
        )
        assertNotNull(r)
        // 至少应该命中"百合"这个题材（具体标签由关键词表决定，
        // 所以这里只断言"标签参与了扫描"而不是断言某个具体标签）
        assertTrue(
            "标签文本应该参与雷达扫描（月幕页没有这个信息源）",
            r.heuristic.isNotEmpty(),
        )
    }

    @Test
    fun `全年龄作品不会同时被标成人向`() {
        val r = NextMoeAnalysis.radar(
            work(name = "全年龄 治愈 日常", localized = "全年龄治愈日常"),
            emptyList(),
        )
        // RadarEngine.scan 里的互斥修正：判出 ALL_AGES 就剔除 ADULT
        if (r.heuristic.contains(com.galstruo.app.data.tags.ContentTag.ALL_AGES)) {
            assertFalse(
                "判出全年龄后不该同时有成人向标签",
                r.heuristic.contains(com.galstruo.app.data.tags.ContentTag.ADULT),
            )
        }
    }

    // ============================================================
    // 引擎推断
    // ============================================================

    @Test
    fun `名字里的引擎关键词能被识别`() {
        // RunnerEngine 的词典里 krkr / 吉里吉里 / kirikiri 都是 KiriKiri
        val f = NextMoeAnalysis.engineHint(
            work(name = "Game (kirikiri engine)", localized = null),
            emptyList(),
        )
        assertTrue("名字里带 kirikiri 应该能识别出引擎", f.known)
        assertTrue(
            "结论应该是吉里吉里相关，实际是 ${f.label}",
            f.label.contains("吉里吉里") || f.label.contains("KiriKiri"),
        )
    }

    @Test
    fun `没有引擎线索时不编引擎`() {
        val f = NextMoeAnalysis.engineHint(
            work(name = "Summer Pockets", localized = "夏日口袋"),
            listOf(NextMoeTag("4", "Galgame")),
        )
        assertFalse("没有线索时必须标 known=false", f.known)
        assertEquals("引擎未知", f.label)
    }
}
