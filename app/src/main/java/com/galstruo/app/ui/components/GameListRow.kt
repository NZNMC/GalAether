package com.galstruo.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.galstruo.app.ui.kit.springClickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.material.icons.rounded.PlayArrow

/**
 * 游戏列表的**唯一入口**。所有列表页(首页/分类/搜索/库/历史)都调它,
 * 保证行高、字号、meta 顺序在全 App 一致 —— 这是"密度可信"的前提。
 *
 * ## 为什么是一行小图而不是大卡片
 * 一屏 3 条的大卡片看着"高级",实际上没法扫读。galgame 库动辄几百部,
 * 用户真正要做的是**快速扫过并挑一部**,所以 68dp 紧凑行(一屏 8~9 条)才对。
 *
 * ## meta 行的固定顺序(不要改)
 * `会社 · 年份 · ★评分 · 时长 · 我的评分 · 标签×2`
 * - 每段缺失就**整段跳过**,不留空位(空位会让后面的段错位,扫读就断了);
 * - 标签在行内只给**纯文本**,不渲染徽章 —— 徽章属于详情页。
 *
 * @param entry 若该游戏在「我的库」里有记录,传进来显示状态位/时长/我的评分
 * @param radar 内容雷达算出的标签(只在 showRadar 时取前 2 个)
 * @param showWarning 命中雷点标签时为 true,右侧显示小警示图标(无状态时)
 * @param downloadProgress 0..1,非 null 时右上角画环形进度替代状态图标
 */
@Composable
fun GameListRow(
    item: GameItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    entry: LibraryEntry? = null,
    radar: List<ContentTag> = emptyList(),
    showRadar: Boolean = true,
    showLibraryMeta: Boolean = true,
    showWarning: Boolean = false,
    downloadProgress: Float? = null,
    /**
     * 点「开始游戏」的回调。
     *
     * 非 null 且 [entry] 的 `canLaunch` 为 true 时才显示按钮 ——
     * 也就是说：**只有本地真的有这个游戏文件**才给启动入口。
     *
     * ## 为什么放在行内
     * 用户在游戏库最常做的事就是「继续玩」。藏进二级菜单
     * 等于每次多点两下 —— 高频操作不该有额外步骤。
     *
     * ## 为什么是右侧小按钮而不是整行点击
     * 整行点击已经用来「打开详情」了。用户需要两个入口：
     * 看信息（点行）和直接开始（点按钮）。
     */
    onLaunch: (() -> Unit)? = null,
) {
    val useJp = LocalShowJapaneseNames.current
    val title = if (useJp && !item.name.isNullOrBlank()) item.name.orEmpty() else item.displayName

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && motion) 0.98f else 1f,
        animationSpec = if (pressed) {
            tween(90)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
        },
        label = "rowPress",
    )

    Row(
        modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            // 行本身不是卡片:只有按下时才有一层浅底 —— 圆角标记"可点",不标记"容器"
            .clip(Radius.chipShape)
            .background(
                if (pressed) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 封面:严格 3:4,圆角 10dp
        AsyncImage(
            model = item.coverUrl,
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(Sp.rowCoverWidth)
                .height(Sp.rowCoverHeight)
                .clip(Radius.thumbShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            MetaLine(
                item = item,
                entry = entry,
                radar = radar,
                showRadar = showRadar,
                showLibraryMeta = showLibraryMeta,
            )
        }
        // ============================================================
        // 「开始游戏」按钮（只在本地真的有游戏文件时出现）
        // ============================================================
        //
        // 判据是 entry.canLaunch —— 它会真的去 stat 那个目录。
        // 用户删了游戏文件但库记录还在时，按钮自动消失，
        // 不会出现「点了没反应」。
        //
        // 放在状态图标**左边**：右侧 24dp 的 StatusIcon 是最贴近
        // 边缘的视觉锚点，不该被按钮挤掉。
        if (onLaunch != null && entry?.canLaunch == true) {
            Spacer(Modifier.width(Sp.base))
            LaunchChip(onClick = onLaunch)
        }

        // 右侧状态位 24dp;无状态就留空(空是最强的安静)
        Spacer(Modifier.width(Sp.base))
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                downloadProgress != null -> RingProgress(downloadProgress)
                entry != null && entry.status != PlayStatus.NONE -> StatusIcon(entry.status)
                showWarning -> Icon(
                    Icons.Rounded.WarningAmber,
                    contentDescription = "含雷点标签",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * 「开始游戏」小胶囊。
 *
 * ## 视觉设计
 * 用 primary 色的**描边 + 半透明填充**而不是实心主色 ——
 * 实心按钮在一列游戏里会变成一堆抢眼的色块，
 * 而这是个高频但不紧急的动作（不像「下载」那样需要强调）。
 *
 * 尺寸刻意做小（高 28dp / 字号 11sp）：它必须比标题轻，
 * 否则整行会被按钮主导。图标用 PlayArrow 而非文字「开始」——
 * 中文三个字在 28dp 高度里会挤。
 */
@Composable
private fun LaunchChip(onClick: () -> Unit) {
    Row(
        Modifier
            .height(28.dp)
            .clip(Radius.circle)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                shape = Radius.circle,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            "开始",
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}
/** 列表行之间的 1dp 分隔线:内缩 62dp,与标题左对齐 */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {    Box(
        modifier
            .fillMaxWidth()
            .padding(start = Sp.gutter + Sp.base + Sp.rowCoverWidth + Sp.item, end = Sp.gutter)
            .height(Sp.hairline)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    )
}

/** meta 行:会社 · 年份 · ★评分 · 时长 · 我的评分 · 标签×2,缺项整段跳过 */
@Composable
private fun MetaLine(
    item: GameItem,
    entry: LibraryEntry?,
    radar: List<ContentTag>,
    showRadar: Boolean,
    showLibraryMeta: Boolean,
) {
    val parts = remember(item, entry, radar, showRadar, showLibraryMeta) {
        buildList {
            item.orgName?.takeIf { it.isNotBlank() && it != "默认机构" }
                ?.let { add(MetaPart.Text(it, MetaKind.Org)) }
            item.releaseYear?.let { add(MetaPart.Text(it, MetaKind.Dim)) }
            item.scoreValue?.let { add(MetaPart.Score(it)) }
            if (showLibraryMeta) {
                entry?.takeIf { it.playtimeMinutes > 0 }
                    ?.let { add(MetaPart.Text(it.playtimeLabel, MetaKind.Dim)) }
                entry?.takeIf { it.rating > 0 }
                    ?.let { add(MetaPart.Text("我 ${it.rating}", MetaKind.Org)) }
            }
            if (showRadar) {
                radar.take(2).forEach { add(MetaPart.Text(it.label, MetaKind.Dim)) }
            }
        }
    }
    if (parts.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                Text(
                    "·",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(horizontal = Sp.tight),
                )
            }
            when (part) {
                is MetaPart.Score -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        formatScore(part.value),
                        style = AppText.metaNumber,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                is MetaPart.Text -> Text(
                    part.text,
                    style = AppText.meta,
                    color = when (part.kind) {
                        MetaKind.Org -> MaterialTheme.colorScheme.primary
                        MetaKind.Dim -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private sealed interface MetaPart {
    data class Text(val text: String, val kind: MetaKind) : MetaPart
    data class Score(val value: Float) : MetaPart
}

private enum class MetaKind { Org, Dim }

/** 评分显示:8 而不是 8.0,但 8.5 保留小数 */
internal fun formatScore(v: Float): String =
    if (v % 1f == 0f) v.toInt().toString() else String.format("%.1f", v)

/** 状态图标:只有非"未开始"才画 */
@Composable
private fun StatusIcon(status: Int) {
    val pair = when (status) {
        PlayStatus.PLAYING -> Icons.Rounded.PlayCircle to MaterialTheme.colorScheme.primary
        PlayStatus.DONE -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.tertiary
        PlayStatus.PAUSED -> Icons.Rounded.PauseCircle to MaterialTheme.colorScheme.onSurfaceVariant
        PlayStatus.DROPPED -> Icons.Rounded.Block to MaterialTheme.colorScheme.outline
        else -> return
    }
    Icon(
        pair.first,
        contentDescription = PlayStatus.label(status),
        tint = pair.second,
        modifier = Modifier.size(20.dp),
    )
}

/** 24dp 环形下载进度:底 outlineVariant,进度 primary,从 -90° 起 */
@Composable
private fun RingProgress(progress: Float) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val fg = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(24.dp)) {
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = track,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke),
        )
        drawArc(
            color = fg,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/**
 * 2 列海报网格单元(收藏页/画廊用)。**文字绝不压在封面上** ——
 * 158dp 宽下压字不可扫读,还要逐图算对比度,得不偿失。
 *
 * 网格只回答三件事:这是哪个游戏、哪年、几分。
 */
@Composable
fun GameGridCell(
    item: GameItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    entry: LibraryEntry? = null,
    /**
     * 点封面上「开始」浮标的回调。语义与 [GameListRow.onLaunch] 一致：
     * 只有 `entry.canLaunch` 为 true 才显示。
     */
    onLaunch: (() -> Unit)? = null,
) {
    val useJp = LocalShowJapaneseNames.current
    val title = if (useJp && !item.name.isNullOrBlank()) item.name.orEmpty() else item.displayName

    Column(
        modifier
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 12.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .springClickable(pressScale = 0.965f, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 12.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            AsyncImage(
                model = item.coverUrl,
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            // ---- 底部渐变：进度条和标签在任何封面上都要看得清 ----
            if (entry != null && entry.status != PlayStatus.NONE) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.55f),
                            )
                        )
                )
            }

            // ============================================================
            // 「开始游戏」浮标（右上角）
            // ============================================================
            //
            // 网格视图里每张封面右下角已经被状态标签占了，
            // 右上角是空的 —— 放这里不会和封面本身的主体（人物脸）
            // 冲突（galgame 封面的人脸几乎都在中下部）。
            //
            // 用半透明黑底 + 白图标而不是主色调：封面颜色千变万化，
            // 只有中性色在任何封面上都清晰。
            if (onLaunch != null && entry?.canLaunch == true) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(Radius.circle)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(onClick = onLaunch)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "开始游戏",
                        modifier = Modifier.size(13.dp),
                        tint = Color.White,
                    )
                    Text(
                        "开始",
                        style = AppText.metaTiny,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }

            // ---- 状态标签（左上角）----            // 之前是个 7dp 小圆点 —— 用户看不出颜色代表什么。
            // 改成带文字的标签，一眼就知道"正在玩"还是"已通关"
            val st = entry?.status ?: PlayStatus.NONE
            if (st != PlayStatus.NONE) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 5.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                        .background(
                            when (st) {
                                PlayStatus.DONE -> Color(0xFF3A6449).copy(alpha = 0.92f)
                                PlayStatus.PLAYING -> Color(0xFF3A4D8F).copy(alpha = 0.92f)
                                else -> Color.White.copy(alpha = 0.9f)
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        PlayStatus.label(st),
                        style = AppText.metaTiny,
                        color = if (st == PlayStatus.DONE || st == PlayStatus.PLAYING) {
                            Color.White
                        } else {
                            Color(0xFF2A3A6B)
                        },
                    )
                }
            }

            // ---- 进度条（压底边，不占额外高度）----
            if (st != PlayStatus.NONE) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(
                                fraction = when (st) {
                                    PlayStatus.DONE -> 1f
                                    PlayStatus.PLAYING -> 0.45f
                                    else -> 0.12f
                                }
                            )
                            .fillMaxSize()
                            .background(Color.White)
                    )
                }
            }
        }

        Spacer(Modifier.height(Sp.snug))

        Column(Modifier.height(38.dp)) {
            Text(
                title,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                buildString {
                    val mins = entry?.playtimeMinutes ?: 0
                    if (mins > 0) {
                        val h = mins / 60
                        val m = mins % 60
                        if (h > 0) append("${h}h")
                        if (m > 0) append("${m}m")
                        append(" · ")
                    }
                    append(item.orgName?.takeIf { it.isNotBlank() } ?: "未知会社")
                },
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
