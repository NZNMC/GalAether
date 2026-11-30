package com.galstruo.app.ui.kit

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 条目卡里的一条:左封面 + 右「标题 / 简介 / 时长+标签」。
 *
 * ## 没有容器
 * 这是**故意**的 —— 上层 [GameItemSlide] 的容器完全透明,
 * 所以这里也不给任何背景/圆角/描边。视觉上 3 条直接排在页面上。
 *
 * ## 为什么用「时长 · 标签」而不是星级
 * 月幕(ymgal)接口**没有评分字段**。显示一个来路不明的分数比不显示更糟,
 * 所以这里只放能确认的事实:时长(来自本地记录或资料)、题材标签、尺度标签。
 *
 * @param duration 时长文字,如 "35h"。空串则不显示
 * @param tags 标签列表。建议最多 3 个,超出由调用方截断
 */
@Composable
fun GameItemRow(
    title: String,
    coverUrl: String?,
    intro: String,
    duration: String,
    tags: List<GameItemTag>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeFallback = MaterialTheme.colorScheme.primary
    var coverColor by remember(coverUrl) { mutableStateOf(themeFallback) }
    val thumbShape = com.kyant.shapes.RoundedRectangle(cornerRadius = 9.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous)

    Row(
        modifier
            .fillMaxWidth()
            .springClickable(onClick = onClick)
            .padding(vertical = Sp.item),
        verticalAlignment = Alignment.Top,
    ) {
        // ---- 封面 44×58(严格 3:4)，带主色渐变压底 ----
        Box(
            Modifier
                .width(44.dp)
                .height(58.dp)
                .clip(thumbShape)
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(coverUrl)
                    .scale(Scale.FILL)
                    .size(176)          // 44dp × 4x 屏足够
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { state ->
                    val bmp = (state.result.drawable as? BitmapDrawable)?.bitmap
                    coverColor = CoverColor.cached(coverUrl, bmp, themeFallback)
                },
            )
            // 封面底部一抹主色:让缩略图与右侧文字有颜色呼应，
            // 也让「加载中/无图」时不至于是一块灰
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.60f to Color.Transparent,
                            1.00f to coverColor.copy(alpha = 0.55f),
                        )
                    )
            )
        }

        Spacer(Modifier.width(11.dp))

        // ---- 右侧文字 ----
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (intro.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    intro,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (duration.isNotBlank() || tags.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (duration.isNotBlank()) {
                        MetaPill(
                            text = duration,
                            background = MaterialTheme.colorScheme.surfaceContainerHigh,
                            foreground = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    tags.take(3).forEach { t ->
                        MetaPill(text = t.text, background = t.background, foreground = t.foreground)
                    }
                }
            }
        }
    }
}

/** 条目卡里的小标签（时长 / 题材 / 尺度 / 会社） */
data class GameItemTag(
    val text: String,
    /** 垫底图形颜色 */
    val background: Color,
    /**
     * 文字颜色。
     *
     * ## 规则变更（用户要求「文字不要着色」）
     * 这个字段**不再用来给文字上彩色**。所有胶囊的文字统一用
     * [MetaPill] 内部的深灰（onSurfaceVariant 的同族色），
     * 颜色只体现在 [background] 的垫底上。
     *
     * 保留字段是为了不改所有调用点；但调用方传什么都会被忽略 ——
     * 见 [MetaPill] 的实现。
     */
    val foreground: Color = Color.Unspecified,
)

/**
 * 小圆角胶囊标签 —— **实色垫底 + 深灰文字**。
 *
 * ## 设计规则（用户明确要求）
 * > 文字不要着色，分类里的小卡片的会社标签用圆角实色图形垫底，不要在前面加色块
 *
 * 所以：
 * 1. **颜色只在背景上**。文字用 `onSurfaceVariant`（深灰），
 *    保证在任何底色上都有足够对比度，也不会"满屏彩色字"。
 * 2. **不在前面加小色块**。之前有些地方是「● 纯爱」那种点 + 字结构，
 *    那是"图形 + 文字"两层信号，视觉上很吵。现在只用胶囊本身。
 * 3. **圆角 6dp**，比之前的 4dp 更圆一点，和 M3 的 expressive 形状
 *    语言（更柔）一致。
 *
 * 为什么用 `Box` 而不是 M3 的 `AssistChip`：
 * 后者有 32dp 最小高度和 8dp 内外边距，放进行内标签行会把行高撑开。
 * M3 的 chip 是为"独立可点的筛选器"设计的，不是行内元数据。
 */
@Composable
fun MetaPill(
    text: String,
    background: Color,
    @Suppress("UNUSED_PARAMETER") foreground: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 6.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .background(background)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = AppText.metaTiny,
            // ★ 关键：永远用中性深灰，不用 foreground。
            // 这是"文字不着色"这条规则唯一的落点 —— 只要这里守住，
            // 全项目的胶囊文字就都是同一种颜色。
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * 一组 3 条 —— **容器完全透明**（这是用户明确要求的"去掉那个有阴影的框"）。
 *
 * ## 为什么还要保留一个固定宽度
 * 横滑(`LazyRow`)需要一个可测的宽度单位,否则「滑到下一组」没有对齐点。
 * 所以这里留了 `slideWidth`,但它是**纯占位**:
 * 无背景色、无圆角、无阴影、无内边距 —— 屏幕上你看不到任何容器。
 *
 * ## 组与组之间靠什么区分
 * 只靠**间距**。`LazyRow` 的 `horizontalArrangement` 用 26dp(比常规的 12dp 大一倍),
 * 滑到下一组时有明确的分页感。这是用户选的「方案 B:完全无分隔」。
 */
@Composable
fun GameItemSlide(
    items: List<GameItemData>,
    onClick: (GameItemData) -> Unit,
    modifier: Modifier = Modifier,
    slideWidth: Dp = 296.dp,
    maxRows: Int = 3,
) {
    Column(
        modifier
            .width(slideWidth)
            // 刻意不加 background / clip / shadow / padding —— 见上面的说明
    ) {
        items.take(maxRows).forEach { data ->
            GameItemRow(
                title = data.title,
                coverUrl = data.coverUrl,
                intro = data.intro,
                duration = data.duration,
                tags = data.tags,
                onClick = { onClick(data) },
            )
        }
    }
}

/**
 * 条目卡的纯数据载体。
 *
 * 单独抽出来是为了让 UI 不依赖具体的数据模型 —— 首页、发现页、搜索结果
 * 的数据结构不一样,但它们都能转换成这个。
 */
data class GameItemData(
    val gid: Long,
    val title: String,
    val coverUrl: String?,
    val intro: String,
    val duration: String,
    val tags: List<GameItemTag>,
    val payload: Any? = null,
)
