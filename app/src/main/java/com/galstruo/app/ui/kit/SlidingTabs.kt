package com.galstruo.app.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.components.LocalMotionEnabled
import com.galstruo.app.ui.theme.Motion
import com.galstruo.app.ui.theme.motionSpec
import kotlin.math.abs
import kotlin.math.roundToInt

/** 连续移动一个实色滑块。横拖只预览目标，松手时才切换页面。 */
@Composable
internal fun SlidingTabs(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    expandedBy: Float = 0f,
    content: @Composable (index: Int, focus: Float) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic = LocalHapticFeedback.current
    val motion = LocalMotionEnabled.current
    val select by rememberUpdatedState(onSelect)
    var drag by remember { mutableStateOf<Float?>(null) }
    var pressed by remember { mutableStateOf(false) }
    val last = (count - 1).toFloat()
    val settled by animateFloatAsState(
        drag ?: current.toFloat(),
        animationSpec = motionSpec(if (drag != null) snap() else spring(dampingRatio = 0.88f, stiffness = 760f)),
        label = "滑块吸附",
    )
    val lift by animateFloatAsState(
        if (pressed) 1f else 0f, animationSpec = motionSpec(Motion.slide()), label = "滑块抬起",
    )
    val position = (drag ?: settled).coerceIn(0f, last)
    Row(
        modifier.selectableGroup()
            .pointerInput(count, current, rtl, expandedBy, motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val step = size.width / (count + expandedBy)
                    if (step <= 0f) return@awaitEachGesture
                    val origin = if (rtl) size.width - down.position.x else down.position.x
                    val center = current + (1f + expandedBy) / 2f
                    val grabOffset = (origin / step - center).takeIf { abs(it) <= (1f + expandedBy) / 2f } ?: 0f
                    var dragging = false
                    var nearest = current
                    pressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.singleOrNull() ?: break
                            if (change.id != down.id || change.isConsumed) break
                            val delta = change.position - down.position
                            if (!dragging) {
                                // 纵向手势留给发现页列表，轻点交给各项的 selectable。
                                if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) break
                                if (abs(delta.x) <= viewConfiguration.touchSlop) {
                                    if (!change.pressed) break
                                    continue
                                }
                                dragging = true
                            }
                            change.consume()
                            val x = if (rtl) size.width - change.position.x else change.position.x
                            // 在胶囊边缘按下也不跳动，移动一格后中心完全跟手。
                            val offset = grabOffset * (1f - abs(delta.x) / step).coerceAtLeast(0f)
                            val value = (x / step - (1f + expandedBy) / 2f - offset).coerceIn(0f, last)
                            drag = value
                            if (value.roundToInt() != nearest) {
                                nearest = value.roundToInt()
                                if (motion) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (!change.pressed) {
                                if (nearest != current) select(nearest)
                                break
                            }
                        }
                    } finally {
                        pressed = false
                        drag = null
                    }
                }
            }
            // 仅在滑块内部反转前景色，拖到两个标签中间时两边仍然清晰。
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val step = size.width / (count + expandedBy)
                val start = (if (rtl) last - position else position) * step
                val stretch = lift * (2.dp.toPx() + abs(position - position.roundToInt()) * 8.dp.toPx())
                val left = (start - stretch).coerceAtLeast(0f)
                val right = (start + step * (1f + expandedBy) + stretch).coerceAtMost(size.width)
                val inset = (4.dp.toPx() - 3.dp.toPx() * lift).coerceAtLeast(0f)
                val bounds = Size(right - left, size.height - 2f * inset)
                val corner = CornerRadius(bounds.height / 2f)
                drawRoundRect(colors.onPrimary, Offset(left, inset), bounds, corner, blendMode = BlendMode.SrcAtop)
                drawRoundRect(colors.primary, Offset(left, inset), bounds, corner, blendMode = BlendMode.DstOver)
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val focus = (1f - abs(position - index)).coerceIn(0f, 1f)
            Box(
                Modifier.weight(1f + focus * expandedBy).fillMaxHeight()
                    .selectable(
                        selected = index == current, role = Role.Tab,
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) {
                        if (index != current) {
                            if (motion) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            select(index)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val scale = 1f + 0.055f * lift * focus
                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
                    content(index, focus)
                }
            }
        }
    }
}
