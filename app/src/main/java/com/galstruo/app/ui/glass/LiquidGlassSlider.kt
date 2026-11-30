package com.galstruo.app.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule

/**
 * 液态玻璃滑块。
 *
 * ## 效果
 * 轨道是液态玻璃胶囊，滑块（thumb）是实心圆，带弹性跟随。
 * 拖动时 thumb 轻微拉伸（像水滴被拉着走）。
 *
 * ## 交互
 * - 点击轨道任意位置 → 跳到该值
 * - 水平拖动 → 连续调节
 *
 * ## 参数
 * @param value 当前值，必须在 [valueRange] 内
 * @param onValueChange 拖动中持续回调（用于实时预览）
 * @param onValueChangeFinished 松手时回调一次（用于持久化）
 *
 * 分成两个回调是刻意的：DataStore 写入是异步磁盘 IO，
 * 拖动时每一帧都写会把主线程拖住。
 */
@Composable
fun LiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    backdrop: com.kyant.backdrop.Backdrop,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val trackHeight = 16.dp
    val thumbSize = 24.dp

    // 拖动中的临时值。不为 null 时优先用它（避免外部 value 更新滞后导致抖动）
    var dragging by remember { mutableFloatStateOf(Float.NaN) }

    val fraction = ((if (dragging.isNaN()) value else dragging) - valueRange.start) /
        (valueRange.endInclusive - valueRange.start)

    // thumb 位置用弹簧跟随，让点击跳变也是滑过去而不是瞬移
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.fastCoerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 900f),
        label = "glassSliderThumb",
    )

    val primary = MaterialTheme.colorScheme.primary
    val offColor = MaterialTheme.colorScheme.surfaceContainerHighest

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(thumbSize + 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val usableWidth = maxWidth - thumbSize
        val fadePx = with(density) { 10.dp.toPx() }

        // ---- 轨道 ----
        Box(
            Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(2f.dp.toPx())
                        lens(6f.dp.toPx(), 12f.dp.toPx())
                    },
                    onDrawSurface = {
                        // 轨道底：中性灰
                        drawRect(offColor)
                        // 已走过部分：主色
                        val w = size.width
                        val filled = w * animatedFraction.fastCoerceIn(0f, 1f)
                        drawRect(
                            primary,
                            size = androidx.compose.ui.geometry.Size(filled, size.height),
                        )
                        drawRect(Color.White.copy(alpha = 0.08f), blendMode = BlendMode.Overlay)
                    },
                )
                .clip(RoundedCornerShape(50)),
        )

        // ---- 手势层（铺满，比轨道高，容易点中） ----
        Box(
            Modifier
                .fillMaxWidth()
                .height(thumbSize + 12.dp)
                .pointerInput(enabled, usableWidth, valueRange) {
                    if (!enabled) return@pointerInput
                    // 点击跳转
                    detectTapGestures { pos ->
                        val f = ((pos.x - thumbSize.toPx() / 2) / usableWidth.toPx())
                            .fastCoerceIn(0f, 1f)
                        val v = valueRange.start + f * (valueRange.endInclusive - valueRange.start)
                        dragging = v
                        onValueChange(v)
                        onValueChangeFinished?.invoke()
                    }
                }
                .pointerInput(enabled, usableWidth, valueRange) {
                    if (!enabled) return@pointerInput
                    // 拖动
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = value },
                        onDragEnd = {
                            dragging = Float.NaN
                            onValueChangeFinished?.invoke()
                        },
                        onDragCancel = { dragging = Float.NaN },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val cur = if (dragging.isNaN()) value else dragging
                            val deltaF = dragAmount / usableWidth.toPx()
                            val deltaV = deltaF * (valueRange.endInclusive - valueRange.start)
                            val nv = (cur + deltaV).fastCoerceIn(
                                valueRange.start, valueRange.endInclusive
                            )
                            dragging = nv
                            onValueChange(nv)
                        },
                    )
                },
        )

        // ---- thumb ----
        Box(
            Modifier
                .offset(x = usableWidth * animatedFraction.fastCoerceIn(0f, 1f))
                .size(thumbSize)
                .clip(CircleShape),
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(thumbSize)) {
                // 拖动时轻微拉伸：横椭圆，像水滴被拉着走
                val stretch = if (!dragging.isNaN()) 1.12f else 1f
                drawOval(
                    color = Color.White,
                    topLeft = androidx.compose.ui.geometry.Offset(
                        -size.width * (stretch - 1f) / 2f, 0f
                    ),
                    size = androidx.compose.ui.geometry.Size(size.width * stretch, size.height),
                )
            }
        }
    }
}
