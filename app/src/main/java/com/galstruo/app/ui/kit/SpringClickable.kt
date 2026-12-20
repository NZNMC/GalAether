package com.galstruo.app.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.galstruo.app.ui.components.LocalMotionEnabled
import com.galstruo.app.ui.theme.Motion

/**
 * 给任意可点元素加上"按下缩小、松手弹回"的手感。
 *
 * ## 为什么值得单独做一个 Modifier
 * 用户的诉求是「我特别q弹的动画」。但 Q 弹不是某一处做得好就有的 ——
 * 它必须**处处一致**。如果卡片的回弹幅度是 6%、按钮是 3%、
 * 列表行没有回弹，整体就散掉了。
 *
 * 所以抽成 Modifier，所有可点元素都用同一个参数。
 *
 * ## 为什么缩到 0.94 而不是 0.98
 * 0.98 几乎看不出来，用户会觉得"没反应"。
 * 0.94 是 Material 里按钮按下的标准量级，配 0.45 的阻尼比
 * 松手时会过冲到 1.02 再回来 —— 那一下就是"弹"。
 *
 * ## 为什么加触感反馈
 * 视觉回弹 + 轻微震动，两个通道一起确认"你点到了"。
 * 只做视觉在大屏手机上单手持握时容易感觉不到。
 *
 * 用法：
 * ```kotlin
 * Box(Modifier.springClickable { onClick() })
 * ```
 */
fun Modifier.springClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.92f,
    haptic: Boolean = true,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val motionOn = LocalMotionEnabled.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current

    // 按下时立刻缩（用 press 弹簧，回弹明显）；
    // 松手时回到 1f —— 同一个弹簧会自然过冲一点点，这就是弹性来源
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressScale else 1f,
        animationSpec = if (motionOn) {
            if (pressed) Motion.exit() else Motion.press()
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "springPress",
    )

    // 透明度也跟着变 —— 用户说"点击按钮没有反馈，很干巴"。
    //
    // 单纯缩放的问题：在小元素（如 20dp 的图标按钮）上，
    // 0.92 的缩放只差 1.6dp，几乎看不出来。
    // 但透明度从 1.0 → 0.72 是"整个元素变淡"，在同样的小尺寸上
    // 一眼就能感知到。两者叠加才是"按下去有东西"。
    val alpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.72f else 1f,
        animationSpec = if (motionOn) {
            androidx.compose.animation.core.tween(durationMillis = 90)
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "springPressAlpha",
    )

    val animated = this
        .graphicsLayer {
            scaleX = if (motionOn) scale else 1f
            scaleY = if (motionOn) scale else 1f
            this.alpha = if (motionOn) alpha else 1f
        }
    val click = {
        if (haptic && motionOn) {
            runCatching { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        }
        onClick()
    }
    if (onLongClick == null) {
        animated.clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = click)
    } else {
        animated.combinedClickable(
            interactionSource = interaction, indication = null, enabled = enabled,
            onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = click,
        )
    }
}

/**
 * 区块依次入场的错开延迟。
 *
 * ## 为什么需要它
 * 进页面时如果所有元素同时出现，视觉上是"一整块闪出来"，
 * 没有层次。错开 55ms 之后变成"从上到下依次落位"，
 * 大脑会把它们读成一个序列，页面就显得有节奏。
 *
 * ## 为什么要封顶
 * 20 个元素 × 55ms = 1.1 秒，最后几个会让人觉得卡住了。
 * 封在 330ms（6 个元素）之后不再增加。
 *
 * 用法（在列表项里）：
 * ```kotlin
 * items.forEachIndexed { i, item ->
 *     Box(Modifier.enterStagger(i)) { ... }
 * }
 * ```
 */
@Composable
fun rememberStaggerDelay(index: Int): Int {
    val motionOn = LocalMotionEnabled.current
    return if (motionOn) Motion.staggerDelay(index) else 0
}
