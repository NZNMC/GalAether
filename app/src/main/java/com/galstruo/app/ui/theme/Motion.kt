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
    // 按下快速收紧，松开允许小幅过冲。大面积位移使用更高阻尼，避免来回晃动。
    fun <T> press(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.46f, stiffness = 930f)
    fun <T> slide(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.72f, stiffness = 680f)
    fun <T> enter(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.70f, stiffness = 580f)
    fun <T> exit(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 1050f)
    fun <T> page(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.69f, stiffness = 610f)
    fun <T> pageExit(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.94f, stiffness = 740f)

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
    const val STAGGER_MS = 36

    /**
     * 错开延迟上限。
     *
     * 超过这个值就不再增加延迟 —— 否则一个 20 项的列表
     * 最后一项要等 1.1 秒才出现，用户会以为卡住了。
     */
    const val STAGGER_CAP_MS = 216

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
