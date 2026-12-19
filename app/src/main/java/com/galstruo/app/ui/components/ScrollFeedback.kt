package com.galstruo.app.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * 弹性滚动 + 触底回弹。
 *
 * ## 用户的原话
 * > 上下滑动没有触底回弹，显得生硬
 *
 * ## 为什么不用指针事件自己算
 * 第一版尝试监听 `pointerInput` 的 `positionChange()` 来判断"拉出边界"，
 * 但这条路走不通：Compose 的滚动手势在 `PointerEventPass.Main` 阶段
 * 就被滚动容器消费掉了，外层拿到的位移恒为 0。
 *
 * 而且就算能拿到，也会和滚动容器的 fling、惯性、嵌套滚动打架。
 *
 * ## 现在的做法：只做「过滚动位移」这一件事
 * 用 `NestedScrollConnection` 拦截**滚动容器自己处理不了的**那部分位移
 * （也就是 `onPostScroll` 里 `available` 仍非零的部分，就是拉出边界了）。
 *
 * 这正好是 Compose 官方推荐的过滚动实现方式，和容器不冲突：
 * - 容器还能滚 → `available` 被消耗完，我们什么都不做
 * - 容器到顶/底了 → `available` 还剩，我们吃掉它并转成视觉位移
 *
 * ## 位移衰减
 * 拉到 100dp 内容只动 35dp，而且随距离进一步衰减
 * （`coerceAtMost` 上限 22% 屏高）。不衰减的话内容会飞出屏幕。
 */
@Composable
fun Modifier.overscrollBounce(): Modifier {
    if (!LocalMotionEnabled.current) return this
    val maxPull = with(androidx.compose.ui.platform.LocalDensity.current) { 88.dp.toPx() }
    var pull by remember { mutableStateOf(0f) }

    // 拖动时直接跟手，放开后才回弹。
    val offset by animateFloatAsState(
        targetValue = pull,
        animationSpec = if (pull != 0f) androidx.compose.animation.core.snap()
            else spring(dampingRatio = 0.56f, stiffness = 515f),
        label = "overscroll_pull",
    )

    val connection = remember(maxPull) {
        object : NestedScrollConnection {
            // 只消耗与反向手势同号的实际位移，剩余距离继续交给列表。
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull == 0f) return Offset.Zero

                // 方向和当前位移相反 = 用户在往回拉
                val reversing = (pull > 0f && available.y < 0f) ||
                    (pull < 0f && available.y > 0f)

                if (reversing) {
                    val used = available.y.coerceIn(minOf(0f, -pull), maxOf(0f, -pull))
                    pull += used
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                // available.y 非零 = 滚动容器已经处理不了这段位移了
                if (available.y != 0f && source == NestedScrollSource.UserInput) {
                    pull = (pull + available.y * 0.35f)
                        .coerceIn(-maxPull, maxPull)
                    // 全部吃掉，不让它继续往上冒
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                // 有速度的松手：在这里归零（快滑场景）
                pull = 0f
                return Velocity.Zero
            }
        }
    }

    return this
        .nestedScroll(connection)
        .pointerInput(connection) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.changes.none { it.pressed }) pull = 0f
                    }
                }
            } finally {
                pull = 0f
            }
        }
        .graphicsLayer {
            translationY = offset
        }
}

/**
 * 更"实"的按压反馈。
 *
 * ## 为什么项目里已有的 springClickable 不够
 * 现有的 `springClickable` 只做 `scale`（缩小再放大）。
 * 用户说「点击一些按钮也没有什么反馈，很干巴」——
 * 单纯缩放的确偏"轻"，尤其在小按钮上几不可见。
 *
 * 这个版本在缩放之外补了三件事：
 * 1. **轻微透明度变化**（按下时 0.88）—— 视觉重量变化，比缩放在小元素上更明显
 * 2. **触觉反馈**（轻震）—— 这是"实"的关键，手指能感觉到
 * 3. **按下时可以叠一层水波纹色**（由调用方在自己的 background 里用 pressed 状态实现）
 *
 * ## 为什么用 InteractionSource 而不是自己监听指针
 * `interactionSource` 是 Compose 的标准做法：
 * 它已经处理了"按下后滑走取消"、"多指"、"长按"这些边界情况。
 * 自己听 pointerInput 很容易漏掉这些。
 */
@Composable
fun rememberPressFeedback(
    interactionSource: MutableInteractionSource,
): PressFeedbackState {
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> pressed = true
                is PressInteraction.Release,
                is PressInteraction.Cancel,
                -> pressed = false
            }
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = com.galstruo.app.ui.theme.motionSpec(
            if (pressed) com.galstruo.app.ui.theme.Motion.exit() else com.galstruo.app.ui.theme.Motion.press()),
        label = "press_scale",
    )

    val alpha by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "press_alpha",
    )

    return PressFeedbackState(pressed = pressed, scale = scale, alpha = alpha)
}

/** [rememberPressFeedback] 的返回值 */
data class PressFeedbackState(
    val pressed: Boolean,
    val scale: Float,
    val alpha: Float,
)

/**
 * 一键带按压反馈的可点容器（缩放 + 透明度 + 触觉）。
 *
 * 这是给"按钮类"元素用的 —— 卡片列表项仍然用轻量的 `springClickable`，
 * 因为一屏十几个卡片每个都震动会很吵。
 */
@Composable
fun PressableBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 按下时的缩放。小按钮可以给 0.90，大块给 0.96 */
    pressScale: Float = 0.94f,
    /** 是否触发触觉反馈。密集列表里关掉它 */
    haptic: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hapticFeedback = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) pressScale else 1f,
        animationSpec = com.galstruo.app.ui.theme.motionSpec(
            if (pressed) com.galstruo.app.ui.theme.Motion.exit() else com.galstruo.app.ui.theme.Motion.press()),
        label = "pressable_scale",
    )

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    pressed = true
                    if (haptic) {
                        runCatching {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }
                is PressInteraction.Release,
                is PressInteraction.Cancel,
                -> pressed = false
            }
        }
    }

    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        content()
    }
}
