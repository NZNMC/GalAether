package com.galstruo.app.ui.kit

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * 从封面取色的**背景光晕**。
 *
 * ## 为什么需要它
 * 用户说：「首页的颜色不够多，莫奈取色基本没派上用场」。
 *
 * 这是一个准确的观察。之前取色只用在两处 ——
 * 大卡片的底部渐变和标题条。而这两处都是**暗色**（为了压白字），
 * 所以在首页上你看到的是"一张图 + 一条深色带"，整体依然是白底 + 灰字，
 * 看不出颜色。取色引擎在跑，但结果被压暗到接近黑色，等于白算。
 *
 * ## 这里的做法
 * 在一个区块背后铺一层**大范围的柔和径向渐变**，
 * 颜色来自该区块第一张封面的主色，但亮度拉到 0.55~0.65
 * （不承担文字，所以不需要压暗）。
 *
 * 视觉上像是"封面的颜色在页面上洇开了一片" ——
 * 每个区块的下方带一点不同的色温，滚过首页时颜色是在变的。
 *
 * ## 为什么不整屏一个色
 * 整屏一个色会让人以为"换了个主题"，而不是"内容有颜色"。
 * 每个区块各自带色，才有"翻彩色杂志"的感觉。
 *
 * ## 性能
 * - 只在**区块第一张图**加载成功时算一次（不是每张都算）
 * - 结果进 [CoverColor] 的缓存，滚动来回不重复计算
 * - 32×32 降采样，单次耗时 < 2ms
 */
@Composable
fun rememberCoverGlow(
    imageUrl: String?,
    fallback: Color = Color.Transparent,
): Color {
    var glow by remember(imageUrl) { mutableStateOf(fallback) }
    val context = LocalContext.current

    if (imageUrl.isNullOrBlank()) return fallback

    // 用 AsyncImage 加载（Coil 会走内存/磁盘缓存，几乎零成本），
    // 加载成功后取色。不自己发请求。
    //
    // 这个 Box 是 0 尺寸的 —— 只为了拿 onSuccess 回调，不参与布局。
    Box(Modifier.fillMaxSize(0f)) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(imageUrl)
                // 取色只需要很小尺寸，让 Coil 直接解码小图，省内存
                .size(64)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                val bmp: Bitmap? = (state.result.drawable as? BitmapDrawable)?.bitmap
                if (bmp != null) {
                    glow = CoverColor.cached(
                        key = imageUrl,
                        bitmap = bmp,
                        fallback = fallback,
                        // 0.55 = 做装饰用的亮度下限（不承载文字，可以亮）
                        minLuminance = 0.55f,
                    )
                }
            },
        )
    }

    return glow
}

/**
 * 区块背景光晕层。
 *
 * 铺在区块内容的**下面**，从顶部中心向外扩散淡出。
 *
 * @param color 来自 [rememberCoverGlow]
 * @param intensity 整体不透明度。0.20 左右在浅色主题上是"能看出有颜色"，
 *   再高就会像色块
 */
@Composable
fun CoverGlow(
    color: Color,
    modifier: Modifier = Modifier,
    intensity: Float = 0.20f,
) {
    if (color == Color.Transparent) return

    Box(
        modifier
            .background(
                Brush.radialGradient(
                    // 中心略偏上：视觉重心在区块开头，和"从封面洇出来"的直觉一致
                    center = androidx.compose.ui.geometry.Offset.Unspecified,
                    radius = 900f,
                    colors = listOf(
                        color.copy(alpha = intensity),
                        color.copy(alpha = intensity * 0.45f),
                        Color.Transparent,
                    ),
                )
            )
    )
}
