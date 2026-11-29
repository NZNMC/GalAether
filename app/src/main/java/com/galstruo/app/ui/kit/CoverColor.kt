package com.galstruo.app.ui.kit

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * 从封面图提取主色调,供卡片渐变与标题条使用。
 *
 * ## 为什么自己写而不引 Palette 库
 * `androidx.palette:palette` 会多带一个约 50KB 的依赖,而我们要的东西非常简单:
 * **一个能代表封面氛围、且足够暗能压住白字的颜色**。
 * Palette 提供的是「swatch 集合 + 人群审美学」,那套逻辑对本项目是过度设计。
 *
 * 这里的做法是**量化 + 加权平均**:
 * 1. 把图缩到 32×32(降采样后几百个像素,足够代表整体色相,又几乎不耗 CPU);
 * 2. 每个像素量化到 4bit/通道,相同色归到一个桶里计数;
 * 3. 丢掉过亮(luminance > 0.82)和过暗(< 0.06)的桶 —— 纯白背景和纯黑边框不代表性;
 * 4. 丢掉饱和度极低的桶 —— 灰色不是「主色调」;
 * 5. 剩下的桶里按「出现次数 × 饱和度」加权,取加权平均。
 *
 * ## 为什么要压暗
 * 卡片底部要压白字,而白字在亮背景上不可读。所以最后统一把结果拉到
 * 亮度 0.30 ~ 0.48 这个区间:够暗能压字,又不至于黑成一团。
 *
 * ## 失败兜底
 * 取色失败(图没加载、全灰、全黑)时返回 [fallback]。**调用方必须给兜底色** ——
 * 卡片不能因为取不到色就画不出来。
 */
object CoverColor {

    /** 结果缓存:同一张封面不重复计算(列表滚动时会被反复请求) */
    private val cache = HashMap<String, Color>()
    private const val MAX_CACHE = 160

    /**
     * 从 Bitmap 提取主色。
     *
     * @param bitmap 已解码的封面(调用方负责回收,这里不 recycle)
     * @param fallback 取色失败时的兜底色。**建议传主题 primary**,保证不至于凭空一个色
     * @param minLuminance 结果的最低亮度。默认 0.30 适合"底部压白字"的卡片；
     *   如果这个颜色要拿去做**光晕 / 背景装饰**（不承载文字），传更高的值如 0.55
     */
    fun fromBitmap(bitmap: Bitmap?, fallback: Color, minLuminance: Float = 0.30f): Color {
        if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return fallback

        // 缩到 32×32。这里用 createScaledBitmap 而不是逐像素采样,
        // 因为它内部是 bilinear,比"隔几个像素抓一个"更能代表整体色。
        val small = try {
            Bitmap.createScaledBitmap(bitmap, 32, 32, true)
        } catch (_: Throwable) {
            return fallback
        }

        val pixels = IntArray(32 * 32)
        try {
            small.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        } catch (_: Throwable) {
            return fallback
        } finally {
            if (small !== bitmap) small.recycle()
        }

        // 量化到 4bit/通道 → 最多 4096 个桶
        val buckets = HashMap<Int, LongArray>(256)
        for (p in pixels) {
            val a = (p ushr 24) and 0xFF
            if (a < 128) continue                       // 半透明像素不算
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF

            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val acc = buckets.getOrPut(key) { LongArray(4) }
            acc[0] += r.toLong()
            acc[1] += g.toLong()
            acc[2] += b.toLong()
            acc[3] += 1L
        }

        if (buckets.isEmpty()) return fallback

        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumW = 0.0

        for (acc in buckets.values) {
            val n = acc[3]
            if (n <= 0L) continue
            val r = (acc[0] / n).toInt()
            val g = (acc[1] / n).toInt()
            val b = (acc[2] / n).toInt()

            val c = Color(r, g, b)
            val lum = c.luminance()

            // 过亮:多半是背景/白边;过暗:多半是描边/阴影
            if (lum > 0.82f || lum < 0.06f) continue

            // 饱和度:max-min 归一化。灰色没有"主色调"的概念,丢掉
            val mx = max(r, max(g, b)).toFloat()
            val mn = min(r, min(g, b)).toFloat()
            val sat = if (mx <= 1f) 0f else (mx - mn) / mx
            if (sat < 0.18f) continue

            // 权重 = 像素数 × 饱和度。既看"占多少面积",也看"有多鲜明",
            // 否则大片浅色背景会压过真正的主题色
            val w = n.toDouble() * (0.35 + sat.toDouble())
            sumR += r * w
            sumG += g * w
            sumB += b * w
            sumW += w
        }

        if (sumW <= 0.0) return fallback

        val avg = Color(
            (sumR / sumW).toInt().coerceIn(0, 255),
            (sumG / sumW).toInt().coerceIn(0, 255),
            (sumB / sumW).toInt().coerceIn(0, 255),
        )
        return normalizeForWhiteText(avg, minLuminance)
    }

    /**
     * 带缓存的取色。key 用封面 URL(通常是稳定字符串)。
     * 传 null 或空 key 时直接走 fallback,不污染缓存。
     *
     * 缓存键带上 [minLuminance]，否则同一张图在"卡片底色"和"光晕"
     * 两种用途下会互相污染 —— 后取的那个会拿到先取的亮度。
     */
    fun cached(key: String?, bitmap: Bitmap?, fallback: Color, minLuminance: Float = 0.30f): Color {
        if (key.isNullOrBlank()) return fromBitmap(bitmap, fallback, minLuminance)

        val cacheKey = if (minLuminance > 0.32f) "$key@glow" else key
        cache[cacheKey]?.let { return it }

        val color = fromBitmap(bitmap, fallback, minLuminance)
        if (cache.size >= MAX_CACHE) cache.clear()
        cache[cacheKey] = color
        return color
    }

    /**
     * 把颜色调整到「能压住白字」的亮度区间。
     *
     * 做法是在 HSV 空间里只动 V(明度),保留原本的色相与饱和度 ——
     * 这样粉色还是粉的、蓝色还是蓝的,只是整体被拉暗一点。
     * 直接按比例压 RGB 会把颜色压灰(饱和度跟着掉),所以必须走 HSV。
     *
     * @param minLuminance 下限。0.30 = 压白字用；0.55 = 拿去做光晕/装饰用
     */
    private fun normalizeForWhiteText(color: Color, minLuminance: Float = 0.30f): Color {
        val hsv = FloatArray(3)
        val argb = color.toArgb()
        android.graphics.Color.colorToHSV(argb, hsv)

        val v = hsv[2]
        // 上限用 0.46（压白字的甜点）；下限由调用方决定
        val target = when {
            v > 0.72f -> maxOf(0.46f, minLuminance)
            v < minLuminance -> minLuminance
            else -> v
        }
        hsv[2] = target

        // 饱和度也兜一下:过灰的颜色压上白字会糊。
        // 做装饰/光晕时更要多一点饱和，否则光晕看不出来
        val minSat = if (minLuminance > 0.32f) 0.42f else 0.22f
        if (hsv[1] < minSat) hsv[1] = minSat

        val out = android.graphics.Color.HSVToColor(hsv)
        return Color(out)
    }

    /** 清空缓存(主题切换或数据刷新时可用) */
    fun clearCache() = cache.clear()
}
