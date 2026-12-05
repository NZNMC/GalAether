package com.galstruo.app.ui.kit

import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.Sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 响应式断点的回归测试。
 *
 * ## 为什么这几行值得单独测
 *
 * 断点是**全局**行为：所有页面共用 [contentMaxWidthDp]。
 * 它算错不会有编译错误、不会崩、不会在手机上看出来 ——
 * 只在平板上表现为"内容还是铺满"或"白边太宽"，而平板正是最难验证的设备。
 *
 * 这三段逻辑（手机不限宽 / 小平板 720 / 大平板 960）一旦被后续改动
 * 顺手改掉，全 App 会同时失去响应式，且**没有任何报错**。
 * 钉死比事后排查便宜得多。
 *
 * ## 边界值为什么这么取
 *
 * 600 与 840 是 M3 窗口尺寸类的分界。断言放在**分界两侧**
 * （599 / 600、839 / 840）而不是中间值，才能抓到 `<=` 与 `<` 写反的错。
 */
class ResponsiveLayoutTest {

    // ============================================================
    // contentMaxWidthDp —— 手机不限宽
    // ============================================================

    @Test
    fun `phone widths are not limited`() {
        // 常见手机宽度都该返回 null（不限宽）。
        // 返回 null 而不是"等于屏宽"，是让调用方能完全跳过这项布局约束。
        assertNull("360dp 手机", contentMaxWidthDp(360))
        assertNull("390dp 手机", contentMaxWidthDp(390))
        assertNull("430dp 手机", contentMaxWidthDp(430))
    }

    @Test
    fun `just below compact breakpoint is still unlimited`() {
        // 599 < 600 → 手机。这一条防的是把 `<` 写成 `<=`。
        assertNull(contentMaxWidthDp(599))
    }

    // ============================================================
    // contentMaxWidthDp —— 小平板 720
    // ============================================================

    @Test
    fun `medium tablet starts exactly at 600dp`() {
        // 600 是分界点，属于平板 → 720dp。
        assertEquals(720.dp, contentMaxWidthDp(600))
    }

    @Test
    fun `medium tablet range is capped at 720`() {
        assertEquals(720.dp, contentMaxWidthDp(700))
        assertEquals(720.dp, contentMaxWidthDp(800))
        // 839 是小平板最后一个值
        assertEquals(720.dp, contentMaxWidthDp(839))
    }

    // ============================================================
    // contentMaxWidthDp —— 大平板 960
    // ============================================================

    @Test
    fun `expanded starts exactly at 840dp`() {
        // 840 是分界点，属于大平板 → 960dp。
        // 这一条与上一条一起，把 600/840 两个边界都钉在正确的开区间上。
        assertEquals(960.dp, contentMaxWidthDp(840))
    }

    @Test
    fun `expanded range is capped at 960`() {
        assertEquals(960.dp, contentMaxWidthDp(1000))
        assertEquals(960.dp, contentMaxWidthDp(1280))
        // 再宽也不继续放大 —— 行长才是约束，屏宽不是
        assertEquals(960.dp, contentMaxWidthDp(2560))
    }

    // ============================================================
    // contentMaxWidthDp —— 单调性
    // ============================================================

    @Test
    fun `cap never shrinks as screen grows`() {
        // 屏越宽，**实际内容宽度**不该变小。
        // 这条抓的是分档写反（比如大平板档返回了 720）这类错。
        //
        // ## 为什么比较"实际内容宽度"而不是"上限值"
        // 初版这里把 null（不限宽）当成 Float.MAX_VALUE 去比，
        // 结果 599dp（null→MAX）到 600dp（720dp）这一步被判成"变小了"，
        // 测试红了。但那是**测试建模错**，不是实现错：
        //
        // null 的语义是"内容宽度 = 屏宽"，而不是"无穷大"。
        // 599dp 屏上内容宽 599，600dp 屏上内容宽 min(600, 720) = 600
        // —— 实际是**变大**的，完全单调。
        //
        // 正确建模：effective = min(屏宽, 上限 ?: 屏宽)
        val widths = listOf(360, 599, 600, 700, 839, 840, 1000, 1280, 2560)
        var previous = 0f
        for (w in widths) {
            val cap = contentMaxWidthDp(w)
            // 不设上限时，内容宽度就是屏宽
            val effective = if (cap == null) w.toFloat() else minOf(w.toFloat(), cap.value)
            assert(effective >= previous) {
                "屏宽 $w dp 的实际内容宽度 $effective 比更窄屏的 $previous 还小 —— 分档写反了"
            }
            previous = effective
        }
    }

    // ============================================================
    // responsiveHorizontalPaddingDp
    // ============================================================

    @Test
    fun `phone gutter stays at 16dp`() {
        assertEquals(Sp.gutter, responsiveHorizontalPaddingDp(360))
        assertEquals(Sp.gutter, responsiveHorizontalPaddingDp(599))
    }

    @Test
    fun `tablet gutter grows with the breakpoint`() {
        // 小平板 20dp，大平板 24dp
        assertEquals(Sp.wide, responsiveHorizontalPaddingDp(600))
        assertEquals(Sp.wide, responsiveHorizontalPaddingDp(839))
        assertEquals(Sp.section, responsiveHorizontalPaddingDp(840))
        assertEquals(Sp.section, responsiveHorizontalPaddingDp(1280))
    }

    @Test
    fun `horizontal padding never shrinks as screen grows`() {
        val widths = listOf(320, 599, 600, 700, 839, 840, 1280)
        var previous = 0f
        for (w in widths) {
            val p = responsiveHorizontalPaddingDp(w).value
            assert(p >= previous) { "屏宽 $w dp 的水平 padding $p 比更窄屏的 $previous 还小" }
            previous = p
        }
    }

    // ============================================================
    // 断点常量本身
    // ============================================================

    @Test
    fun `breakpoints match material3 window size classes`() {
        // 这两个数字如果改了，全 App 的平板行为一起变。
        // M3 紧凑/中等 = 600，中等/展开 = 840。
        assertEquals(600, Breakpoints.COMPACT_MAX)
        assertEquals(840, Breakpoints.MEDIUM_MAX)
    }

    @Test
    fun `content caps are ordered and within reason`() {
        // 上限必须随断点变宽，且都是可读宽度
        assert(Breakpoints.MEDIUM_CONTENT.value < Breakpoints.EXPANDED_CONTENT.value) {
            "大平板上限应大于小平板上限"
        }
        // 下限 600（再窄就不是"限宽"而是"强制变窄"了）
        assert(Breakpoints.MEDIUM_CONTENT.value >= 600f)
        // 上限 1200（正文超过约 90 字符/行就开始丢行）
        assert(Breakpoints.EXPANDED_CONTENT.value <= 1200f)
    }
}
