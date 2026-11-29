package com.galstruo.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * M3 Expressive 风格的多边形加载动画。
 *
 * ## 它长什么样
 * 一个正多边形轮廓在匀速旋转，同时顶点在"呼吸"——
 * 多边形在 3 边和 6 边之间连续变形（3 → 4 → 5 → 6 → 5 → 4 → 3…），
 * 配合旋转看起来像一颗在不断折叠的晶体。
 *
 * 这是 M3 Expressive 里 `LoadingIndicator` 的核心形态：
 * 不用进度条那种"线性推进"，而是**连续的形变**，
 * 表达的是"在处理，请稍等"而不是"完成度 37%"。
 *
 * ## 为什么不用 ProgressIndicator
 * M3 的 `CircularProgressIndicator` 是一个转圈的圆弧。
 * 它的问题是：**和所有其他 App 长得一样**，没有任何辨识度。
 * 而加载中的那一刻是用户盯着屏幕最久的时刻 —— 全屏正中央放一个
 * 有辨识度的动画，观感差别很大。
 *
 * ## 为什么自己画而不是引依赖
 * M3E 的 motion 库还在 experimental，且需要
 * `androidx.compose.material3:material3` 1.4+。
 * 这个动画本质是**一条 Path 的顶点数在变**，
 * 用 `Canvas` 画 20 行就够，不值得为它升级一整套依赖。
 *
 * ## 参数说明
 * - [sides] 控制形变范围，默认 3..6
 * - [size] 视觉尺寸。装在 `Box` 里时由调用方给
 * - [strokeWidth] 线宽，默认按 size 比例算
 */
@Composable
fun PolygonLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    /** 形变边数范围：从 [minSides] 到 [maxSides] 再回来 */
    minSides: Int = 3,
    maxSides: Int = 6,
    strokeWidth: Dp = 2.5.dp,
) {
    // 旋转：一圈 1.5 秒，匀速。转太快会显得焦急
    val rotateTransition = rememberInfiniteTransition(label = "polygon_rotate")
    val rotation by rotateTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation",
    )

    // 形变：3 → 6 → 3，正向反向各 900ms，所以一个完整周期 1.8 秒
    val morphTransition = rememberInfiniteTransition(label = "polygon_morph")
    val morph by morphTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "morph",
    )

    // 缩放呼吸：让它在形变的同时轻微胀缩，观感更"活"
    val pulseTransition = rememberInfiniteTransition(label = "polygon_pulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Canvas(modifier = modifier.size(size)) {
        val radius = (this.size.minDimension / 2f) * pulse
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        // 边数：3 → 6 → 3（morph 在 0..1 往返）
        val sides = (minSides + (maxSides - minSides) * morph).toInt()
            .coerceIn(minSides, maxSides)

        val path = Path().apply {
            for (i in 0 until sides) {
                // 从正上方开始，视觉上比从右侧开始更稳
                val angle = (2 * PI * i / sides) - PI / 2
                val x = center.x + radius * cos(angle).toFloat()
                val y = center.y + radius * sin(angle).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }

        rotate(degrees = rotation, pivot = center) {
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = strokeWidth.toPx()),
            )
        }
    }
}

/**
 * 全屏居中的加载态。
 *
 * ## 为什么单独封装
 * 各个页面的加载态都要"屏幕正中央一个动画 + 一行说明"。
 * 之前每个页面各写各的（有的 `Box` 有的 `Column`，有的偏上有的居中），
 * 看着不统一。收成一个组件，位置和间距就一致了。
 *
 * ## 为什么要把动画放正中央
 * 用户明确要求「放在屏幕最中央」。
 * 从视觉上说这也对：加载态是"整屏暂时无内容"，
 * 视线自然落在几何中心，放别处会让人以为那里有个漏掉的元素。
 *
 * @param fillMaxSize true 时占满父容器（页面级加载）；
 *   false 时只包住内容（局部加载，比如某个区块）
 */
@Composable
fun CenteredLoading(
    modifier: Modifier = Modifier,
    message: String? = null,
    /** 占满父容器 —— 页面级加载用 true */
    fillMaxSize: Boolean = true,
    size: Dp = 44.dp,
) {
    val containerModifier = if (fillMaxSize) modifier.fillMaxSize() else modifier

    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PolygonLoadingIndicator(size = size)
            if (!message.isNullOrBlank()) {
                androidx.compose.foundation.layout.Spacer(
                    Modifier.size(14.dp)
                )
                androidx.compose.material3.Text(
                    message,
                    style = com.galstruo.app.ui.theme.AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
