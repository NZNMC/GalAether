package com.galstruo.app.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.IntOffset
import com.galstruo.app.ui.components.LocalMotionEnabled

/**
 * 全应用动效参数的**唯一来源**。
 *
 * ## 为什么要集中
 * 之前每个地方各写各的：有的用 `tween(150)`，有的用 `tween(300)`，
 * 有的干脆没动画。结果就是"点了之后啪一下变了"——用户说的「没有动画」。
 *
 * 集中之后有两件好处：
 * 1. 手感统一。所有"按下去弹回来"的东西回弹幅度一样，不会有的弹有的不弹；
 * 2. 一处可调。觉得整体太弹或太稳，只改这里的 dampingRatio，全局跟着变。
 *
 * ## 为什么用 spring 而不是贝塞尔曲线
 * 用户要的是「特别 Q 弹」。手写 overshoot 贝塞尔要调 4 个控制点，
 * 而且不同时长的过冲量不一致。`spring` 是物理模型 —— 阻尼比小于 1
 * 就自然会过冲再回落，时长由 stiffness 决定，**过冲幅度由阻尼比单独控制**。
 * 这才是真正可控的"Q 弹"。
 *
 * 而且 Compose 的 spring 是中断友好的：动画播到一半又点一下，
 * 它会从当前速度继续，而不是跳回起点重新来。这是贝塞尔做不到的。
 */
object Motion {

    // ============================================================
    // 阻尼比的含义（scale 用）
    // ============================================================
    // 1.0  = 临界阻尼，不过冲（"稳"）
    // 0.7  = 轻微过冲，专业手感
    // 0.55 = 明显过冲（"Q"）
    // 0.35 = 弹得很厉害，用多了廉价
    //
    // 用户要"特别 Q 弹"，所以按下回弹用 0.45，比默认更弹但不失控。

    /**
     * 按压回弹 —— 所有可点元素按下时缩小，松手弹回。
     *
     * ## 参数调整（用户反馈"动效不够弹"）
     * 从 `dampingRatio = 0.45, stiffness = 620` 调到 `0.32 / 520`：
     *
     * - 阻尼比 0.45 → 0.32：过冲幅度从约 6% 提到约 14%，
     *   松手那一下会明显"荡"过去再回来
     * - stiffness 620 → 520：稍微慢一点，让回弹过程**看得见**。
     *   太快（>700）时过冲只持续 60ms，人眼捕捉不到，等于没弹
     *
     * 这个量在 44dp 的元素上是"Q 弹"，再低（<0.25）就变成橡皮糖了。
     */
    fun <T> press(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.32f,
        stiffness = 520f,
    )

    /**
     * 位置移动 —— 指示器、滑块、抽屉。
     *
     * 0.62 的阻尼比过冲约 2.5%，这个量在滑动类元素上刚好：
     * 能感觉到"弹到位"，但不会越过目标位置太远让人怀疑点错了。
     */
    fun <T> slide(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.62f,
        stiffness = 420f,
    )

    /**
     * 入场 —— 区块、卡片、列表项出现。
     *
     * 比 [slide] 更稳（0.72），因为入场元素多，
     * 每个都明显过冲会让页面"抖动"。
     */
    fun <T> enter(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.72f,
        stiffness = 320f,
    )

    /**
     * 退场 —— 比入场快且阻尼更高。
     *
     * "退场要干脆"是动画的基本原则：用户已经在看新东西了，
     * 旧东西慢慢消失只会碍事。
     */
    fun <T> exit(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.9f,
        stiffness = 600f,
    )

    /**
     * 页面转场 —— **这是"进页面"感觉的核心**。
     *
     * 0.58 的阻尼比，配 340 的 stiffness：
     * 新页会在约 12% 的时长处过冲到目标尺寸的 1.012 倍，然后回落。
     * 那一下过冲就是"果冻"的来源。
     *
     * 参数不能太软（stiffness < 300 会显得慢悠悠），
     * 也不能太硬（> 500 过冲就看不出来了）。
     */
    fun <T> page(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.58f,
        stiffness = 340f,
    )

    /** 旧页后退 —— 干脆地让开，不参与果冻感 */
    fun <T> pageExit(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.9f,
        stiffness = 560f,
    )

    /** 透明度变化。透明度不需要过冲，用 tween 更省 */
    fun fade(durationMillis: Int = 220) =
        androidx.compose.animation.core.tween<Float>(
            durationMillis = durationMillis,
            easing = androidx.compose.animation.core.FastOutSlowInEasing,
        )

    /**
     * 区块依次入场的错开间隔（毫秒）。
     *
     * 55ms 是实测比较舒服的值：既看得出"依次"，
     * 又不会让最后一个元素等到 1 秒后（6 个元素 = 275ms）。
     */
    const val STAGGER_MS = 55

    /**
     * 错开延迟上限。
     *
     * 超过这个值就不再增加延迟 —— 否则一个 20 项的列表
     * 最后一项要等 1.1 秒才出现，用户会以为卡住了。
     */
    const val STAGGER_CAP_MS = 330

    /** 第 [index] 个元素的入场延迟（已封顶） */
    fun staggerDelay(index: Int): Int =
        (index * STAGGER_MS).coerceAtMost(STAGGER_CAP_MS)

    /** 位移阈值：让 spring 在误差小于 1px 时就停，避免空转 */
    val offsetThreshold = IntOffset.VisibilityThreshold

    /** 缩放阈值：0.5% 的差异人眼看不出来，用它做停止阈值 */
    val scaleThreshold = 0.005f
}

/**
 * 尊重系统/应用内的动画开关。
 *
 * ## 为什么不能只用 spring
 * 用户可能在系统里开了「移除动画」（无障碍设置），
 * 也可能在 App 设置里关了动画。两种情况都必须退回瞬时切换 ——
 * 否则对前庭功能敏感的用户会不适，这是无障碍的硬要求。
 *
 * 用法：
 * ```kotlin
 * val spec = motionSpec(Motion.press())
 * ```
 */
@Composable
@ReadOnlyComposable
fun <T> motionSpec(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> {
    return if (LocalMotionEnabled.current) spec
    else androidx.compose.animation.core.snap()
}
