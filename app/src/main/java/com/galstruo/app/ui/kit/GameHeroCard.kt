package com.galstruo.app.ui.kit

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/**
 * 「今日推荐」的大卡片:封面 + 从下往上的主色渐变 + 连体标题条。
 *
 * ## 结构
 * ```
 * ┌──────────────────────────────┐
 * │      封面图(铺满,裁切)       │
 * │                              │
 * │   主色渐变:底部实 → 1/2 透明  │  ← 从下往上
 * │  「介绍文字」白字(左下角)      │
 * ├──────────────────────────────┤
 * │ 标题(白字)  时长  ↗          │  ← 实色,与上方同一圆角容器
 * └──────────────────────────────┘
 * ```
 *
 * ## 三处关键实现
 *
 * **1. 渐变到 1/2 处完全透明,不是到顶**
 * 顶部一半保留封面原图 —— 那是用户认脸的地方,压了色就看不清画面了。
 * 只有下半需要压深,因为那里要放白字。
 *
 * **2. 标题条用同一个 Box,不另起容器**
 * 如果标题条是独立的 Box,外圆角只有上半有,下半是直角 —— 就是「内外圆角不同心」。
 * 这里整个卡片只有一个 [Box],`clip` 一次,上下两段拼在里面,
 * 所以四个角必然一致,不存在同心问题。
 *
 * **3. 颜色来自封面,失败退回主题色**
 * [CoverColor] 取不到色时用 `MaterialTheme.colorScheme.primary` 的加深版。
 * 卡片不能因为取色失败就画不出来。
 *
 * @param intro 压在渐变上的介绍文字,建议 1~2 行、不超过 30 字
 * @param duration 时长标签,如 "35h"。传空串则不显示
 */
@Composable
fun GameHeroCard(
    title: String,
    coverUrl: String?,
    intro: String,
    duration: String,
    tagLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 横版大图（banner）。
     *
     * 大卡片是 284×154 的**横向**区域。竖版封面 crop 进去会被裁掉上下大半，
     * 只剩中间一条 —— 这是之前"大卡片图很怪"的真正原因。
     * NextMoe 的 `banner` 是 1920×1080 横构图，正好适配。
     *
     * 传 null 时自动退回 [coverUrl]，至少不是空白。
     */
    bannerUrl: String? = null,
    cardWidth: androidx.compose.ui.unit.Dp = 284.dp,
    artHeight: androidx.compose.ui.unit.Dp = 154.dp,
    barHeight: androidx.compose.ui.unit.Dp = 50.dp,
    /**
     * 是否限制级作品 —— 为 true 时在封面**右上角**压一个 `R18` 角标。
     *
     * ## 为什么大卡片也需要标记
     * 大卡片是全应用视觉权重最高的元素（284×154，一屏只有一张）。
     * 如果限制级作品在这里没有标记，它看起来会比列表里的限制级作品
     * **更像"这是应用推荐给你的主打内容"** —— 而《网络信息内容生态治理规定》
     * 要的正是"不得让淫秽色情信息与正常信息混同展示"。
     * 标记是区分，不是装饰。
     *
     * ## 为什么不遮封面
     * 大卡片只在 `nsfwAllowed` 为 true 时才会出现（首页的 `latest` 已按判据过滤），
     * 所以走到这里的内容**一定**是用户已确认成年并主动开启后才可见的。
     * 此时再遮一次等于把用户明确要求看的东西再藏起来 —— 那不是保护，是故障。
     * 遮罩只用在「未解锁却通过旁路进入详情页」那条路上（见 NsfwCoverMask）。
     */
    restricted: Boolean = false,
) {
    val themeFallback = MaterialTheme.colorScheme.primary
    // banner 优先：横版区域配横版图，不裁切
    val imageUrl = bannerUrl ?: coverUrl
    var coverColor by remember(imageUrl) { mutableStateOf(themeFallback) }

    // 圆角只在这个 Box 上声明一次,内部所有内容都被它裁切
    val shape = com.kyant.shapes.RoundedRectangle(cornerRadius = 20.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous)

    Box(
        modifier
            .width(cardWidth)
            .clip(shape)
            // 整卡可点。放在 clip 之后：点击涟漪也被裁在圆角内
            .springClickable(pressScale = 0.955f, onClick = onClick)
    ) {
        Column(Modifier.fillMaxWidth()) {

            // ================= 上半：封面 + 渐变 + 介绍 =================
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(artHeight)
            ) {
                // 封面图。用 AsyncImage 并接管 onSuccess 拿到 Bitmap 取色。
                AsyncImage(
                    model = ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                        .data(imageUrl)
                        .scale(Scale.FILL)
                        // 请求小尺寸就够了:卡片宽 284dp，2x 屏约 568px。
                        // 取 512 既能保证清晰，又能让 Palette 取色更快。
                        .size(640)
                        .build(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { state ->
                        // Coil 2.x 的 image 可能是 BitmapDrawable 或 VectorDrawable,
                        // 只有 BitmapDrawable 能取到 Bitmap。取不到就保持主题兜底色。
                        val bmp: Bitmap? = (state.result.drawable as? BitmapDrawable)?.bitmap
                        coverColor = CoverColor.cached(imageUrl, bmp, themeFallback)
                    },
                )

                // 渐变层：底部实色 → 52% 处透明。用 Brush.verticalGradient，
                // colorStops 精确控制三个断点，比两个颜色的线性渐变更贴设计稿。
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.48f to coverColor.copy(alpha = 0.45f),
                                0.78f to coverColor.copy(alpha = 0.90f),
                                1.00f to coverColor,
                            )
                        )
                )

                // ================= 限制级角标（右上角）=================
                //
                // 为什么是右上角：左下角被介绍文字与 tagLabel 占着，
                // 底边是渐变最浓处（白字要压在那里），左上被封面主体（人脸）占着。
                // 右上角是这张卡唯一既安静又显眼的位置。
                //
                // 为什么用实心 error 色而不是半透明白：
                // 大卡片的封面颜色不可控，半透明白压在浅色封面上会完全消失。
                // R18 标记不能"有时候看得见有时候看不见" —— 那是标记失效。
                if (restricted) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(9.dp)
                            .background(
                                MaterialTheme.colorScheme.error.copy(alpha = 0.95f),
                                com.kyant.shapes.RoundedRectangle(cornerRadius = 6.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous),
                            )
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            com.galstruo.app.core.NsfwPolicy.GRADE_BADGE,
                            style = AppText.metaTiny,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // 介绍文字：压在渐变最浓的地方（左下角）
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 15.dp, end = 15.dp, bottom = 11.dp)
                ) {
                    if (!tagLabel.isNullOrBlank()) {
                        // 小标签：半透明白底 + 模糊（模糊在 Compose 里要 31+，
                        // minSdk 26 不支持，所以只用半透明底，视觉上足够）
                        Box(
                            Modifier
                                .background(
                                    Color.White.copy(alpha = 0.22f),
                                    com.kyant.shapes.RoundedRectangle(cornerRadius = 5.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous),
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                tagLabel,
                                style = AppText.metaTiny,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                    if (intro.isNotBlank()) {
                        Text(
                            intro,
                            style = AppText.meta,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            // 白字压在图上必须有描边/阴影，否则浅色封面上会消失
                            modifier = Modifier.background(Color.Transparent),
                        )
                    }
                }
            }

            // ================= 下半：实色标题条（与上面同色，连体） =================
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .background(coverColor)
                    .padding(start = 15.dp, end = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    style = AppText.rowTitle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = true),
                )
                if (duration.isNotBlank()) {
                    Text(
                        duration,
                        style = AppText.metaTiny,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                    )
                }
                // 右侧小箭头：提示「可以点进去」
                Box(
                    Modifier
                        .size(27.dp)
                        .background(Color.White.copy(alpha = 0.20f), RoundedCornerShape(percent = 50)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "↗",
                        style = AppText.metaTiny,
                        color = Color.White,
                    )
                }
            }
        }
    }
}
