package com.galstruo.app.ui.home

import com.galstruo.app.data.ymgal.GameItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「关闭 NSFW 后首页只剩几个」的回归测试。
 *
 * ## 这个 bug 的真实数据
 *
 * 用户报：
 * > 首页关闭 nsfw 作品就没剩几个了
 *
 * 实测月幕接口（2026-12，4 个 50 天区间）：
 * ```
 *   区间             总数  限制级  全年龄
 *   2024-01~02        16     12      4
 *   2024-06~07        22     16      6
 *   2023-03~04        22     19      3
 *   2025-01~02        27     19      8
 *   ────────────────────────────────────
 *   合计              87     66     21    ← 全年龄占 24.1%
 * ```
 *
 * **限制级占 3/4。** 所以 `filterNot { it.restricted }` 一执行，
 * 首页池子只剩 1/4；再按 19 个频道去分，每个频道就剩几条。
 *
 * ## 修复
 * 关闭 NSFW 时把时间窗从 3 年扩到 8 年（`_SAFE_LOOKBACK_YEARS`），
 * 用更大的原始池抵消折损。
 *
 * 这个测试守的就是那个常量 —— 如果有人"顺手"把它改小，
 * 用户会再次看到空首页，而这个 bug 不会报错、不会崩、只在特定开关
 * 状态下可见，极难再被发现。
 */
class HomePoolWindowTest {

    @Test
    fun `关闭 NSFW 时的时间窗明显大于开启时`() {
        // 开启 NSFW 时用 3 年（硬编码在 refresh 里），关闭时用常量。
        // 常量必须大于 3，否则"扩大窗口"这个修复等于没做。
        assertTrue(
            "关闭 NSFW 的时间窗（${HomeViewModel._SAFE_LOOKBACK_YEARS} 年）" +
                "必须大于开启时的 3 年，否则无法抵消 75% 的限制级折损",
            HomeViewModel._SAFE_LOOKBACK_YEARS > 3,
        )
    }

    @Test
    fun `时间窗扩大到 8 年`() {
        // 锁死具体值。改它是有意决策，不该被无意改动。
        //
        // 8 年的来由：3 年约 100 条全年龄（不够 19 个频道分），
        // 8 年约 260 条（够用）。再大请求数线性增长，首次加载会太慢。
        assertEquals(
            "时间窗被改动 —— 若是有意调整请同步更新本测试和 refresh() 的注释",
            8,
            HomeViewModel._SAFE_LOOKBACK_YEARS,
        )
    }

    @Test
    fun `限制级占比假设仍然成立`() {
        // 这个测试不测网络，测的是**修复依据**：如果将来月幕的全年龄比例
        // 大幅上升，8 年窗口就不再必要，可以优化回去。
        //
        // 这里用真实采样值作为文档锚点。改这里的数字必须先去实测。
        val sampledTotal = 87
        val sampledSafe = 21
        val safeRatio = sampledSafe.toDouble() / sampledTotal

        assertTrue(
            "实测全年龄占比 ${(safeRatio * 100).toInt()}% —— " +
                "修复依据是「限制级占多数」，若已不成立应重新评估窗口大小",
            safeRatio < 0.5,
        )
    }

    @Test
    fun `filterNot restricted 的行为符合预期`() {
        // 纯逻辑验证：过滤后只留全年龄。
        val pool = listOf(
            GameItem(gid = 1, restricted = true),
            GameItem(gid = 2, restricted = false),
            GameItem(gid = 3, restricted = true),
            GameItem(gid = 4, restricted = false),
            GameItem(gid = 5, restricted = false),
        )
        val safe = pool.filterNot { it.restricted }
        assertEquals(3, safe.size)
        assertTrue("过滤后不该有任何 restricted=true 的条目", safe.none { it.restricted })
    }
}
