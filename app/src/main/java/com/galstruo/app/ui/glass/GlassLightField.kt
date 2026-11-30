package com.galstruo.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 液态玻璃的「光斑底层」。
 *
 * ## 为什么必须有这一层（这是玻璃看起来像塑料的根本原因）
 *
 * 官方 demo 的 backdrop 后面是一张**壁纸照片**（`wallpaper_light`）。
 * 玻璃抓的是那张照片的像素 —— 有明暗、有色彩、有纹理，
 * 所以 `vibrancy() + blur() + lens()` 处理后能显出玻璃的层次。
 *
 * 我们的页面底色是 `surfaceContainerLowest` —— **一个纯色**。
 * 玻璃抓纯色，模糊后还是同一个纯色，折射也没东西可折，
 * 结果就是一块磨砂塑料。用户原话：
 * > 悬浮栏垫的实色部分很生硬 并没有液态玻璃 反而像固态塑料
 *
 * 这不是实现错了（现在 `ui/glass/kyant/` 下是官方原版源码），
 * 是**内容决定的**：没有可抓的层次，玻璃无从表现。
 *
 * ## 这一层做什么
 * 在页面内容**背后**画几团柔和的径向光斑：
 * - 位置刻意不居中、不对称（居中会显得像装饰图案）
 * - 颜色取主题色系的低饱和变体，跟主题联动
 * - 半径很大、衰减很缓 —— 光斑之间要有重叠，形成连续的明度梯度
 *
 * 玻璃滑过这些光斑时，模糊 + 折射就会产生真实的"液体在光下流动"的观感。
 *
 * ## 为什么不用壁纸图片
 * 1. 增加 APK 体积（一张 1080p 壁纸压到 200KB 也是白给）
 * 2. 用户换主题时图片不会跟着变
 * 3. 光斑是矢量的，任意分辨率都不糊
 *
 * ## 用法
 * ```
 * Box {
 *     GlassLightField(Modifier.fillMaxSize())   // 先画光斑
 *     PageContent()                              // 内容盖在上面
 * }
 * ```
 * 关键是它必须在 `layerBackdrop` 录制范围内 —— 也就是和内容同一个 Box。
 */
@Composable
fun GlassLightField(
    modifier: Modifier = Modifier,
    lightTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme().not(),
) {
    // 三团光斑的配色。刻意用低饱和：
    // 饱和度高的光斑透过模糊后会变成脏色块，而不是"光"。
    val c1 = if (lightTheme) Color(0xFFD8E4FF) else Color(0xFF1B2A4A)
    val c2 = if (lightTheme) Color(0xFFFFE3EC) else Color(0xFF3A1F35)
    val c3 = if (lightTheme) Color(0xFFE2F5E9) else Color(0xFF16302C)

    Box(
        modifier.drawBehind {
            drawLightSpots(lightTheme, c1, c2, c3)
        }
    )
}

/**
 * 画光斑。抽成独立函数方便复用（比如平板的侧栏背景也想用同一套）。
 */
private fun DrawScope.drawLightSpots(
    lightTheme: Boolean,
    c1: Color,
    c2: Color,
    c3: Color,
) {
    val w = size.width
    val h = size.height

    // 半径按屏幕短边算，保证不同尺寸下比例一致
    val r = minOf(w, h)

    // ---- 光斑 1：左上偏中，冷色 ----
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                c1.copy(alpha = if (lightTheme) 0.90f else 0.75f),
                c1.copy(alpha = 0f),
            ),
            center = Offset(w * 0.22f, h * 0.18f),
            radius = r * 1.15f,
        ),
        radius = r * 1.15f,
        center = Offset(w * 0.22f, h * 0.18f),
    )

    // ---- 光斑 2：右中，暖色。和 1 重叠 → 形成连续的明度过渡 ----
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                c2.copy(alpha = if (lightTheme) 0.80f else 0.65f),
                c2.copy(alpha = 0f),
            ),
            center = Offset(w * 0.92f, h * 0.46f),
            radius = r * 1.05f,
        ),
        radius = r * 1.05f,
        center = Offset(w * 0.92f, h * 0.46f),
    )

    // ---- 光斑 3：左下，绿色。压在最下面，给底部导航栏那一带一点变化 ----
    //
    // 这团最重要：底部导航栏就浮在这里。如果底部是均匀的纯色，
    // 玻璃滑过去毫无变化 —— 这一团让玻璃在底部也能显出流动感。
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                c3.copy(alpha = if (lightTheme) 0.85f else 0.70f),
                c3.copy(alpha = 0f),
            ),
            center = Offset(w * 0.30f, h * 0.97f),
            radius = r * 1.25f,
        ),
        radius = r * 1.25f,
        center = Offset(w * 0.30f, h * 0.97f),
    )

    // ---- 一层极淡的垂直渐变：制造"上亮下暗"的整体光向 ----
    //
    // 光斑本身是局部的圆，没有全局方向。加这一层之后，
    // 玻璃在不同高度会呈现不同的明度 —— 这是"厚度"的暗示。
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (lightTheme) 0.22f else 0.05f),
                Color.Transparent,
                Color.Black.copy(alpha = if (lightTheme) 0.03f else 0.18f),
            ),
        )
    )
}
