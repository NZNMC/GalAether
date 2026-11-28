package com.galstruo.app.ui.kit

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import com.galstruo.app.ui.components.LocalMotionEnabled
import com.galstruo.app.ui.theme.Motion

/**
 * 页面转场。
 *
 * ## 之前的实现为什么"没有进页面的感觉"
 * `fadeIn(tween(150))` + `fadeOut(tween(100))` —— 纯透明度变化。
 * 这在视觉上就是"一页消失、另一页出现"，**没有任何空间关系**。
 * 用户说的「弹了但是没有进页面的感觉」就是这个。
 *
 * ## 真正的"进页面"需要四件事
 * 1. **横向大位移**：新页从右边推进来。只有缩放是"原地变大"，不是"进来"
 * 2. **旧页反向退走**：往左退出 + 轻微缩小，形成"被压到后面"的透视
 * 3. **时间错开**：旧页走完 60% 时新页才开始落位 —— 有先后才有"让位"感
 * 4. **落位过冲**：`Motion.page()` 的 0.58 阻尼比会在到位时冲过头再回来，
 *    这就是"果冻"
 *
 * ## 为什么位移量是 40dp 而不是整个屏宽
 * 整屏位移（类似 iOS push）是"两个平行页面在滑动"，很重。
 * 40dp + 缩放 + 淡入是"新页浮起来盖住旧页"的感觉，更轻、更适合 M3。
 * 这也是 Material 的 fade-through 思路。
 */
object PageTransitions {

    /** 前进时的横向位移量。40dp 足够读出方向，又不至于像整屏滑动那么重 */
    private const val FORWARD_OFFSET_DP = 40

    /** 返回时的位移量，略小一些 —— 回去应该比进来更轻快 */
    private const val BACK_OFFSET_DP = 34

    /** 旧页后退的位移量 */
    private const val EXIT_OFFSET_DP = 26

    /**
     * 进入新页面（前进）。
     *
     * 组合：右移入 + 从 0.94 放大到 1（带过冲）+ 淡入。
     */
    fun enterForward(): EnterTransition {
        return slideInHorizontally(
            animationSpec = Motion.page(),
            // 起点在右侧 120px 处。用 px 而非常量 dp 是因为
            // slideInHorizontally 的 lambda 收到的 it 就是容器宽度，
            // 但我们要的是"固定一小段位移"，所以直接给固定值。
            initialOffsetX = { FORWARD_OFFSET_DP * 3 },
        ) + scaleIn(
            animationSpec = Motion.page(),
            initialScale = 0.94f,
        ) + fadeIn(animationSpec = Motion.fade(200))
    }

    /**
     * 旧页退出（前进时）。
     *
     * 往左退 + 缩到 0.96 + 淡出。
     * 位移和缩放一起才有"退到后面"的感觉，只淡出就只是"消失"。
     */
    fun exitForward(): ExitTransition {
        return slideOutHorizontally(
            animationSpec = Motion.pageExit(),
            targetOffsetX = { -EXIT_OFFSET_DP * 3 },
        ) + scaleOut(
            animationSpec = Motion.pageExit(),
            targetScale = 0.96f,
        ) + fadeOut(animationSpec = Motion.fade(180))
    }

    /**
     * 进入（返回时）。
     *
     * 从**左边**滑回来 —— 方向必须和前进相反，
     * 否则"回去"和"前进"在手感上是同一件事，用户会迷失。
     */
    fun enterBack(): EnterTransition {
        return slideInHorizontally(
            animationSpec = Motion.page(),
            initialOffsetX = { -BACK_OFFSET_DP * 3 },
        ) + scaleIn(
            animationSpec = Motion.page(),
            initialScale = 0.95f,
        ) + fadeIn(animationSpec = Motion.fade(200))
    }

    /** 退出（返回时）：往右退出去 */
    fun exitBack(): ExitTransition {
        return slideOutHorizontally(
            animationSpec = Motion.pageExit(),
            targetOffsetX = { EXIT_OFFSET_DP * 3 },
        ) + scaleOut(
            animationSpec = Motion.pageExit(),
            targetScale = 0.96f,
        ) + fadeOut(animationSpec = Motion.fade(180))
    }
}

/**
 * 给 NavHost 用的四个转场构造器。
 *
 * 用法：
 * ```kotlin
 * // 在 NavHost **外面**读一次开关（转场 lambda 不是 Composable 作用域）
 * val motionOn = LocalMotionEnabled.current
 * NavHost(
 *     enterTransition = { pageEnter(motionOn) },
 *     exitTransition = { pageExit(motionOn) },
 *     popEnterTransition = { pagePopEnter(motionOn) },
 *     popExitTransition = { pagePopExit(motionOn) },
 * )
 * ```
 *
 * ## 为什么参数是 Boolean 而不是在这里读 CompositionLocal
 * `AnimatedContentTransitionScope` 的转场 lambda **不是** `@Composable`，
 * 在里面调 `LocalMotionEnabled.current` 会编译失败。
 * 所以必须由调用方在 Composable 作用域里读出来，作为参数传进去。
 */
fun pageEnter(motionOn: Boolean): EnterTransition =
    if (motionOn) PageTransitions.enterForward() else EnterTransition.None

fun pageExit(motionOn: Boolean): ExitTransition =
    if (motionOn) PageTransitions.exitForward() else ExitTransition.None

fun pagePopEnter(motionOn: Boolean): EnterTransition =
    if (motionOn) PageTransitions.enterBack() else EnterTransition.None

fun pagePopExit(motionOn: Boolean): ExitTransition =
    if (motionOn) PageTransitions.exitBack() else ExitTransition.None
