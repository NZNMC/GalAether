package com.galstruo.app.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
    lightTheme: Boolean = !com.galstruo.app.ui.theme.LocalAppDarkTheme.current,
) {
    // ============================================================
    // 配色：光斑必须是「接近背景的微亮」，不是「一块颜色」
    // ============================================================
    //
    // ## 浅色
    // 页面底是纯白，光斑用低饱和的浅蓝/浅粉/浅绿。它们比背景**暗一点点**，
    // 所以看起来像"纸上的柔和阴影色块"—— 玻璃抓过去模糊后就是一层有色彩的雾。
    //
    // ## 深色（问题 7 的一部分）
    // 之前深色用的是 0xFF1B2A4A / 0xFF3A1F35 / 0xFF16302C，alpha 0.65~0.75。
    // 那是**中等明度的彩色**，压在 #0A0B0C 的页面底上会显得：
    // - 一大片可见的蓝/紫/绿雾（像壁纸没加载完）
    // - 底部导航栏那片区域被这团雾染成彩色 → 玻璃底栏发色、发脏
    //
    // 用户说"深色模式下的液态玻璃底栏观感有问题"，这是第二个成因
    // （第一个是 `isSystemInDarkTheme()` 用错，见 LiquidBottomTabs）。
    //
    // 现在深色光斑压到"只比背景亮几阶"：
    // - 颜色本身更暗（0xFF12161F 这类）
    // - alpha 降到 0.42~0.55
    // 玻璃抓过去依然有明暗梯度（足够产生折射层次），但**直观看不出颜色**——
    // 这正是真实玻璃在暗环境下的表现：你能感觉到那里有玻璃，但说不出它是什么色。
    val c1 = if (lightTheme) Color(0xFFD8E4FF) else Color(0xFF121A2E)
    val c2 = if (lightTheme) Color(0xFFFFE3EC) else Color(0xFF241428)
    val c3 = if (lightTheme) Color(0xFFE2F5E9) else Color(0xFF0E1E1B)

    // ============================================================
    // 性能：画笔按「尺寸 + 主题」缓存，不再每帧新建
    // ============================================================
    //
    // 之前用 drawBehind，每一帧都会 new 三个 radialGradient + 一个 verticalGradient
    // （每个都会分配 Shader 对象）。底栏玻璃每帧都要重新录制这一层，
    // 低端机上这就是持续的 GC 抖动。
    //
    // drawWithCache 只在尺寸变化、或主题变化导致重组时重建画笔；
    // 平时每帧只是用现成的画笔画 4 次，外观与之前**逐像素一致**。
    Box(
        modifier.drawWithCache {
            val spots = buildLightSpots(size, lightTheme, c1, c2, c3)
            onDrawBehind { drawLightSpots(spots) }
        }
    )
}

/** 一团光斑：画笔 + 圆心 + 半径，全部预先算好。 */
private class LightSpot(val brush: Brush, val center: Offset, val radius: Float)

/** 缓存好的整套光斑（3 团径向 + 1 层全局竖向渐变）。 */
private class LightSpots(val spots: List<LightSpot>, val wash: Brush)

private fun radialSpot(color: Color, alpha: Float, center: Offset, radius: Float) = LightSpot(
    brush = Brush.radialGradient(
        colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
        center = center,
        radius = radius,
    ),
    center = center,
    radius = radius,
)

/**
 * 预先构建光斑。参数、位置、半径、透明度与旧版 drawLightSpots 完全相同。
 */
private fun buildLightSpots(
    size: Size,
    lightTheme: Boolean,
    c1: Color,
    c2: Color,
    c3: Color,
): LightSpots {
    val w = size.width
    val h = size.height

    // 半径按屏幕短边算，保证不同尺寸下比例一致
    val r = minOf(w, h)

    val spots = listOf(
        // ---- 光斑 1：左上偏中，冷色 ----
        radialSpot(c1, if (lightTheme) 0.90f else 0.55f, Offset(w * 0.22f, h * 0.18f), r * 1.15f),
        // ---- 光斑 2：右中，暖色。和 1 重叠 → 形成连续的明度过渡 ----
        radialSpot(c2, if (lightTheme) 0.80f else 0.45f, Offset(w * 0.92f, h * 0.46f), r * 1.05f),
        // ---- 光斑 3：左下，绿色。压在最下面，给底部导航栏那一带一点变化 ----
        //
        // 这团最重要：底部导航栏就浮在这里。如果底部是均匀的纯色，
        // 玻璃滑过去毫无变化 —— 这一团让玻璃在底部也能显出流动感。
        //
        // 深色下这团的 alpha 特意比另两团**更低**（0.42）：
        // 它正好在底栏正下方，alpha 高了会把胶囊染成一块绿雾。
        radialSpot(c3, if (lightTheme) 0.85f else 0.42f, Offset(w * 0.30f, h * 0.97f), r * 1.25f),
    )

    // ---- 一层极淡的垂直渐变：制造"上亮下暗"的整体光向 ----
    //
    // 光斑本身是局部的圆，没有全局方向。加这一层之后，
    // 玻璃在不同高度会呈现不同的明度 —— 这是"厚度"的暗示。
    //
    // 深色下底部那个黑影是 0.12（不是 0.18）：
    // 页面底已经是 #0A0B0C，再压一层黑会让底栏所在区域变成纯黑，
    // 玻璃的容器色反而比背景亮 —— 看着像贴上去的补丁。
    //
    // 注意：旧版 verticalGradient 未指定 startY/endY，默认就是 0 → 绘制区高度，
    // 这里显式写成 0f..h，效果相同。
    val wash = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (lightTheme) 0.22f else 0.045f),
            Color.Transparent,
            Color.Black.copy(alpha = if (lightTheme) 0.03f else 0.12f),
        ),
        startY = 0f,
        endY = h,
    )
    return LightSpots(spots, wash)
}

/**
 * 画光斑。只用缓存好的画笔，不做任何分配。
 */
private fun DrawScope.drawLightSpots(spots: LightSpots) {
    for (i in spots.spots.indices) {
        val s = spots.spots[i]
        drawCircle(brush = s.brush, radius = s.radius, center = s.center)
    }
    drawRect(brush = spots.wash)
}
