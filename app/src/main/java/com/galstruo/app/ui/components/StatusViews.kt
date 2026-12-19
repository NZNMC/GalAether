package com.galstruo.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 骨架屏:与真实列表行**完全同构**(68dp 行高、42×56 封面块、12dp 间隙)。
 *
 * 为什么不用居中 spinner:
 * - 铺满整屏的 spinner 让"加载中"看起来像"卡住"(没有任何进度信息);
 * - 同构骨架让用户在数据到达前就已经知道"这里有 6 个条目,正在出现";
 * - 微光走**颜色插值**而不是位移 shimmer —— 位移 shimmer 每帧重绘渐变,低端机上掉帧。
 */
@Composable
fun ListSkeleton(
    modifier: Modifier = Modifier,
    rows: Int = 6,
    topPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    Column(modifier.fillMaxWidth().padding(top = topPadding)) {
        repeat(rows) {
            SkeletonRow(alpha)
        }
    }
}

/** 单行骨架:结构必须与 [GameListRow] 一致,否则数据到达时会"跳一下" */
@Composable
private fun SkeletonRow(alpha: Float) {
    val base = MaterialTheme.colorScheme.surfaceContainer
    val high = MaterialTheme.colorScheme.surfaceContainerHighest
    val block = androidx.compose.ui.graphics.lerp(base, high, alpha)

    Row(
        Modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .padding(horizontal = Sp.gutter + Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(Sp.rowCoverWidth)
                .height(Sp.rowCoverHeight)
                .clip(Radius.thumbShape)
                .background(block),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            // 标题条 60% 宽 × 12dp
            Box(
                Modifier
                    .fillMaxWidth(0.6f)
                    .height(12.dp)
                    .clip(com.galstruo.app.ui.theme.Radius.continuous(4.dp))
                    .background(block),
            )
            Spacer(Modifier.height(6.dp))
            // meta 条 40% 宽 × 10dp
            Box(
                Modifier
                    .fillMaxWidth(0.4f)
                    .height(10.dp)
                    .clip(com.galstruo.app.ui.theme.Radius.continuous(4.dp))
                    .background(block),
            )
        }
    }
}

/**
 * 空状态:**缩小,不占满**。
 *
 * 56dp 图标 + 32dp padding + 一整屏空白是最典型的"AI 生成 Material"痕迹 ——
 * 它把"没有内容"当成"一个页面"来设计。这里从内容区顶起 30% 处开始,图标 32dp。
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Sp.gutter, end = Sp.gutter, top = Sp.chunk)
                .padding(top = 72.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(Sp.item))
            Text(
                title,
                style = AppText.body,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(Sp.tight))
                Text(
                    subtitle,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(240.dp),
                )
            }
            if (action != null) {
                Spacer(Modifier.height(Sp.item))
                action()
            }
        }
    }
}

/**
 * 错误状态:与空状态同构,只换图标与操作。
 * 错误原文降级为 11sp 一行 —— 技术信息不该占正文位置。
 */
@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: String = "加载失败",
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Sp.gutter, end = Sp.gutter, top = 96.dp),
        ) {
            Icon(
                Icons.Rounded.Warning,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(Sp.item))
            Text(
                title,
                style = AppText.body,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                message,
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(240.dp),
                textAlign = TextAlign.Center,
            )
            if (onRetry != null) {
                Spacer(Modifier.height(Sp.item))
                TextButton(onClick = onRetry) { Text("重试", style = AppText.button) }
            }
        }
    }
}

/**
 * 分页/下拉加载中的**行内**指示器(32dp):
 * 不进骨架、不占整屏,只告诉用户"后面还有"。
 */
@Composable
fun InlineLoading(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(Sp.chunk),
        contentAlignment = Alignment.Center,
    ) {
        // 用 Play 风格三点动画,而不是 Material 转圈 —— 全 App 的加载语言必须统一
        PlayLoadingIndicator(dotSize = 7.dp)
    }
}

/**
 * 分区标题。
 *
 * ## 为什么不能写死高度
 * 之前这里是 `.height(20.dp)`(标题文字的行高),但调用方经常在右侧塞一个
 * `TextButton` / `Button` —— M3 按钮的最小高度是 40dp,放进 20dp 的容器里会被
 * **纵向裁掉一半**,文字看起来被压扁、点按区域也不足。
 *
 * 现在改为 `heightIn(min = …)`:没有操作时紧凑(32dp),有操作时至少留 40dp
 * 让按钮完整显示。这样标题与按钮共用一条中线,视觉上仍是同一行。
 *
 * 教训:**给容器写死高度时,必须确认里面最矮的兄弟元素也能放下**。
 * 文字行高 ≠ 容器高度,一旦放了可点组件就会破。
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) = com.galstruo.app.ui.SizedPart("分区标题") {
    Row(
        modifier
            .fillMaxWidth()
            // 有操作时留出 40dp(按钮最小高度),否则 32dp 足够
            .heightIn(min = if (action != null) 40.dp else 32.dp)
            .padding(horizontal = Sp.gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = AppText.section,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        action?.invoke()
    }
}

/**
 * 分区标题右侧的紧凑文字操作(如「全部」「换一批」「按月浏览」)。
 *
 * 不用裸 `TextButton`:它的默认内边距(左右 12dp、上下 8dp)在标题行里显得笨重,
 * 多个并排时会挤掉标题。这里做成与 chip 同高(30dp)的轻量按钮,
 * 文字用 primary 色,点按区域仍有 40dp 高(靠 `heightIn` + 无最小宽限制)。
 *
 * **`onClick` 必须是最后一个参数**:调用方普遍写成 `SectionAction("全部") { … }`,
 * Kotlin 把尾随 lambda 绑给最后一个形参。若 `onClick` 后面还有 `modifier` 或
 * `enabled`,lambda 会被绑到 `enabled` 上,报
 * `actual type is Function0<Unit>, but Boolean was expected`。
 */
@Composable
fun SectionAction(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = Sp.chipHeight)
            .clip(Radius.chipShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Sp.base),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = AppText.chip,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
            maxLines = 1,
            // 关键:不允许文字被父容器压缩换行/截断
            softWrap = false,
            overflow = TextOverflow.Visible,
        )
    }
}

/**
 * 主色调的紧凑动作按钮(如详情页「查找资源」)。
 *
 * 与 [SectionAction] 的区别:这个是**页面级主动作**,需要实心主色才能被一眼看到;
 * [SectionAction] 是区块内的次要动作,用文字色即可。
 *
 * 高度与 chip 一致(30dp),圆角 8,水平内边距 12 —— 与其他可点物的形状语言统一,
 * 不会因为用了 M3 `Button` 而突然变高变圆。
 */
@Composable
fun FilledActionChip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = Sp.chipHeight)
            .clip(Radius.chipShape)
            .background(
                if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Sp.item),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = AppText.chip,
            color = if (enabled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** 区块之间的 24dp 间距(不许用 16 代替) */
@Composable
fun SectionGap() = Spacer(Modifier.height(Sp.section))
