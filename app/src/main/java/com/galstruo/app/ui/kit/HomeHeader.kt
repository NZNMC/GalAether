package com.galstruo.app.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.ui.theme.AppText
import androidx.compose.material.icons.rounded.Search

/**
 * 首页大标题区:应用名 + 收录数 + 右上角鲲galgame 头像。
 *
 * ## 这不是固定顶栏
 * 它**是列表的第 0 项**,跟着内容一起滚走。这样顶部完全不需要背景色 ——
 * 之前那条"白带"就是因为有一个固定的背景条。
 *
 * ## 滚动时的收回
 * 调用方把 [scrollOffset](已滚动的 dp 数)传进来,这里按下表插值:
 *
 * | 滚动距离 | 标题字号 | 副标题 | 头像 |
 * |---|---|---|---|
 * | 0 | 27sp | 可见 | 1.00 缩放 / 100% 不透明 |
 * | 30dp | 24sp | 淡出中 | 0.97 / 82% |
 * | 56dp+ | 22sp | 隐藏 | 0.88 / 0% |
 *
 * 因为整个区块本身会滚出屏幕,所以这些插值只是"滚走前的一点点交代",
 * 不需要它承担导航功能。
 *
 * @param loggedInAvatar 鲲galgame 头像 URL。为空则显示人形剪影（未登录）
 * @param loginState 登录状态:0 未登录 / 1 已登录 / 2 登录过期
 */
@Composable
fun HomeHeader(
    scrollOffset: Float,
    totalCount: Int,
    loggedInAvatar: String?,
    loginState: Int,
    onAvatarClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 覆盖大标题。默认 "GalAether"，发现页传 "发现"。
     *
     * 这样发现页、下载页、游戏库页都能复用同一套"标题跟着滚走"的实现 ——
     * 它们是同一个视觉元素，不该各写一份。
     */
    titleOverride: String? = null,
    /** 覆盖副标题。null 时显示"已收录 N 部" */
    subtitleOverride: String? = null,
    /**
     * 点搜索按钮。null 时不显示搜索按钮（发现页/下载页等不需要搜索的场景）。
     *
     * ## 为什么放在头像**左侧**
     * 用户明确要求：「在头像左侧加一个搜索按钮，随头像和标题上滑隐藏」。
     *
     * 放右侧会挤掉头像的视觉重量 —— 头像是"账号入口"，是身份锚点，
     * 搜索是"动作"，按 Material 的层级惯例动作应该更靠近内容区。
     * 而且头像带状态点（绿/琥珀），右边再放东西会让那一角变得嘈杂。
     */
    onSearchClick: (() -> Unit)? = null,
) {
    // 0 → 1 的进度,56dp 走完
    val p = (scrollOffset / 56f).coerceIn(0f, 1f)

    // 字号:27sp → 22sp。用 lerp 而不是离散切换,滚动时不会有跳变
    val titleSize = (27f - 5f * p)

    // 副标题:前 40% 就淡完,它是最不重要的
    val subAlpha = (1f - p / 0.4f).coerceIn(0f, 1f)

    // 头像:后 60% 才淡,因为它同时是入口按钮,不该太早消失
    val avatarAlpha = (1f - ((p - 0.4f) / 0.6f).coerceIn(0f, 1f))
    val avatarScale = 1f - 0.12f * ((p - 0.4f) / 0.6f).coerceIn(0f, 1f)

    // 搜索按钮与头像**完全同一条淡出曲线** ——
    // 用户要求「随头像和标题上滑隐藏」，两者同步消失才是一个整体动作。
    // 如果各用各的曲线，滚动时会看到"一个先没了另一个还在"的错位感。
    val searchAlpha = avatarAlpha
    val searchScale = avatarScale

    // 无动画版本:直接用计算值。加 animateFloatAsState 反而会让滚动"拖后腿"
    Row(
        modifier
            .fillMaxWidth()
            // 上边距从 6dp 提到 14dp：
            // 状态栏 inset 由列表的 contentPadding 消费掉之后，
            // 这里再留 14dp 才能让标题与状态栏之间有一个呼吸的空隙。
            // 6dp 时视觉上标题像是"贴着时钟"。
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                titleOverride ?: "GalAether",
                style = AppText.pageTitle.copy(fontSize = AppText.pageTitle.fontSize * (titleSize / 27f)),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subAlpha > 0.01f) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitleOverride ?: "已收录 ${formatCount(totalCount)} 部",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = subAlpha),
                    maxLines = 1,
                )
            }
        }

        // ---- 搜索（在头像左侧）----
        if (onSearchClick != null && searchAlpha > 0.01f) {
            HeaderIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "搜索",
                onClick = onSearchClick,
                alpha = searchAlpha,
                scale = searchScale,
            )
        }

        // ---- 鲲galgame 头像 ----
        if (avatarAlpha > 0.01f) {
            KungalAvatar(
                avatarUrl = loggedInAvatar,
                loginState = loginState,
                onClick = onAvatarClick,
                modifier = Modifier
                    .scale(avatarScale)
                    .then(Modifier),
                alpha = avatarAlpha,
            )
        }
    }
}

/**
 * 顶栏图标按钮。与 [KungalAvatar] 同尺寸（40dp），保证两者视觉重量一致。
 *
 * ## 为什么触摸区 48dp 而视觉 40dp
 * Material 规范要求最小 48dp 命中区。但顶栏里若真占 48dp，
 * 和旁边 40dp 的头像放在一起会显得一大一小。
 *
 * 解法：外层 48dp 只做命中区（透明），内层 40dp 画视觉。
 * 视觉与头像同高，手指容错反而比头像更大。
 */
@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    alpha: Float,
    scale: Float,
) {
    Box(
        Modifier
            .size(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f * alpha)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

/**
 * 鲲galgame 账号头像。点击进账号页。
 *
 * 三种状态用小圆点表达,不占额外空间:
 * - 已登录:右下角绿点
 * - 登录过期:右下角黄点
 * - 未登录:灰底剪影,无点
 */
@Composable
fun KungalAvatar(
    avatarUrl: String?,
    loginState: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
) = com.galstruo.app.ui.SizedPart("头像") {
    // 状态点颜色。
    //
    // 这里是**唯一**允许硬编码色值的地方，理由是：这个点的语义是
    // 「账号状态」（在线/过期），不是「品牌/主题」。如果让它跟着主题色走，
    // 用户把主题改成绿色时，"过期"的警示就失效了。
    // 所以用固定的语义色：绿 = 正常，琥珀 = 需要处理。
    val dotColor = when (loginState) {
        1 -> AccountStatusOnline       // 已登录
        2 -> AccountStatusExpired      // 过期
        else -> null                   // 未登录
    }

    // 外层**不能** clip：
    // 状态点 align 到右下角后会**超出** 40dp 的圆边界，如果外层有 clip(CircleShape)，
    // 超出部分会被裁掉 —— 用户看到的就是"点被套进头像里面"。
    //
    // 正确做法：外层只负责尺寸和点击，裁切交给内层的头像图单独做。
    // 这样头像本身仍是圆的，而状态点可以骑在右下角的弧线上。
    Box(
        modifier
            .size(40.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // 底层:头像图或剪影
        if (!avatarUrl.isNullOrBlank() && loginState != 0) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "鲲galgame 账号",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .then(
                        // 过期时整体降透明度,一眼看出"要重新登录"
                        if (loginState == 2) Modifier.background(Color.Black.copy(alpha = 0.35f))
                        else Modifier
                    ),
                alpha = alpha,
            )
        } else {
            // 未登录:灰底人形剪影
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = "登录鲲galgame",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha * 0.8f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // 白色描边:保证在浅色封面上也有轮廓
        Box(
            Modifier
                .size(40.dp)
                .border(
                    width = 1.5.dp,
                    color = Color.White.copy(alpha = 0.75f * alpha),
                    shape = CircleShape,
                )
        )

        // 状态点
        //
        // 关键：align(BottomEnd) 会把点完全约束在 40dp 圆内，
        // 视觉上就是"嵌在头像里的一个洞"。要让它骑在弧线上必须用 offset 主动外推。
        // 推 3dp 后，11dp 的点约有 1/3 落在圆的边界外 —— 这才是标准的位置。
        if (dotColor != null && alpha > 0.5f) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 3.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    // 2dp 描边用页面底色，让点与头像之间有一圈"切割"
                    .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape),
            )
        }
    }
}

/** 12000 → "12,847" 这样的千分位。数字用 tnum 对齐,读起来更稳 */
private fun formatCount(n: Int): String {
    if (n < 1000) return n.toString()
    val s = n.toString()
    val sb = StringBuilder()
    for ((i, ch) in s.withIndex()) {
        if (i > 0 && (s.length - i) % 3 == 0) sb.append(',')
        sb.append(ch)
    }
    return sb.toString()
}

// ============================================================
// 账号状态的语义色
// ============================================================
// 这两个色值不放进主题调色板,因为它们表达的不是「品牌调性」而是「状态」。
// 放进主题的话,用户换主题时状态含义就会漂移 ——
// 比如主题改成绿色,那「在线」的绿点就失去了区分度。

/** 已登录:绿 */
private val AccountStatusOnline = Color(0xFF3A6449)

/** 登录过期:琥珀 */
private val AccountStatusExpired = Color(0xFFB8860B)