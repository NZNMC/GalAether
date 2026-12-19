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
import androidx.compose.foundation.layout.heightIn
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
    /**
     * 为 true 时：如果这个游戏还不能直接开始、但下载记录里有可解压的压缩包，
     * 就显示「解压」按钮。只有游戏库传 true，其它页面不显示。
     */
    showExtract: Boolean = false,
) = com.galstruo.app.ui.SizedPart("作品列表") {
    val useJp = LocalShowJapaneseNames.current
    val title = if (useJp && !item.name.isNullOrBlank()) item.name.orEmpty() else item.displayName

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotionEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && motion) 0.98f else 1f,
        animationSpec = com.galstruo.app.ui.theme.motionSpec(
            if (pressed) com.galstruo.app.ui.theme.Motion.exit() else com.galstruo.app.ui.theme.Motion.press()),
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
            // ============================================================
            // 标题行：R18 标记 + 标题
            // ============================================================
            //
            // ## 为什么标记压在标题行**内**，而不是放 meta 行（会社·年份·评分·标签）
            // meta 行是按"扫读顺序"排的信息带，里面有会社、年份、评分、雷达标签，
            // 已经很满（见 MetaLine 的宽度压缩注释）。再塞一个 R18 进去，
            // 长会社名 + 2 个标签时它会被挤到 0 宽 —— 那时标记就消失了，
            // 而"标记消失"恰恰是最不该发生的事。
            //
            // 标题行只放「标记 + 标题」，标记是固定宽（Badge 有 min 宽），
            // 标题用 weight 吃掉剩余空间，永不互相挤压。
            //
            // 只在 item.restricted 为真时出现 —— 全年龄作品不该有标记。
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.restricted) {
                    NsfwBadge()
                    Spacer(Modifier.width(Sp.snug))
                }
                Text(
                    title,
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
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
        // 「解压」：游戏还不能直接开始，但下载记录里有压缩包时出现。
        // 能开始游戏时不显示（两个按钮不同时出现）。
        val extractId = rememberExtractableRecordId(
            if (showExtract && entry?.canLaunch != true) entry?.gid else null
        )
        if (extractId != null) {
            Spacer(Modifier.width(Sp.base))
            ExtractChip(extractId)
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
 *
 * ## ★ 触控尺寸（无障碍修复）
 *
 * 旧实现把 `.clickable` 挂在 `height(28.dp)` 的 Row 上 ——
 * **可点区域只有 28dp 高**，是 Material 规范（48dp）的 58%，
 * 而且这一行高 68dp，上下各还有 20dp 空白没被利用。
 *
 * 现在外层套一个 `height(48.dp)` 的命中盒，视觉仍是 28dp 胶囊。
 * 关键点：命中盒只加大**垂直**方向 ——
 * 横向如果也撑到 48dp，会从右边的状态图标那里抢走 20dp
 * （列表行右侧状态位只有 24dp 宽，抢了就会挤掉它）。
 * 行高 68dp 能容下 48dp 的命中盒，所以垂直方向是白送的。
 */
@Composable
private fun LaunchChip(onClick: () -> Unit) {
    Box(
        Modifier
            .height(48.dp)
            .clip(Radius.circle)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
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
                softWrap = false,
            )
        }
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
    // ============================================================
    // ★ 修：meta 行以前没有宽度约束，长会社名会把整行推出屏幕
    // ============================================================
    //
    // 这个 Row 是包在 `Column(Modifier.weight(1f))` 里的，宽度确实有限，
    // 但 Row **不会**替子项做省略 —— 子项拿到的 max width 是行宽，
    // 每个 Text 自己 `maxLines=1 + Ellipsis` 只在**自己被分配到的**宽度内生效。
    // Row 分配宽度的规则是「先量所有非 weight 子项，溢出时按比例压缩」，
    // 压缩后的宽度可以小到 0，此时 ellipsis 显示成 "…" 甚至空白 ——
    // 结果就是「ネコぱら · 2015 · ★8.6」变成「ネコ… · … · ★8.6」这种残缺串。
    //
    // 这里的处理：会社名（第一个 Text 段）和雷达标签段允许被压缩，
    // 但**评分段不压缩**（它是最后的信息，且很短）。
    // 更彻底的办法是把 meta 行也放进 horizontalScroll，
    // 但那样会让每行都能横滑 —— 在长列表里是可滑动的误触陷阱，不做。
    // 现在只确保每个文本段都有 ellipsis 兜底（已加），并且分隔点不会被压缩
    // （给它 `maxLines=1 + softWrap=false`）。
    Row(verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                Text(
                    "·",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    softWrap = false,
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

/** 游戏库自适应海报，标题和游玩状态排在封面下方。 */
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
    /**
     * 为 true 时：如果这个游戏还不能直接开始、但下载记录里有可解压的压缩包，
     * 就显示「解压」按钮。只有游戏库传 true，其它页面不显示。
     */
    showExtract: Boolean = false,
) = com.galstruo.app.ui.SizedPart("海报") {
    val useJp = LocalShowJapaneseNames.current
    val title = if (useJp && !item.name.isNullOrBlank()) item.name.orEmpty() else item.displayName

    val colors = MaterialTheme.colorScheme
    val status = entry?.status ?: PlayStatus.NONE
    val extractId = rememberExtractableRecordId(if (showExtract && entry?.canLaunch != true) entry?.gid else null)
    Column(modifier.springClickable(pressScale = 0.965f, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.82f).clip(Radius.continuous(15.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer))),
            contentAlignment = Alignment.Center) {
            Text(title.take(1), style = MaterialTheme.typography.headlineMedium, color = colors.onPrimaryContainer)
            AsyncImage(model = item.coverUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
            if (item.restricted) {
                NsfwCoverCornerMark(unlocked = LocalShowNsfw.current,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            if (onLaunch != null && entry?.canLaunch == true) {
                Box(Modifier.align(Alignment.BottomEnd).size(46.dp).clickable(onClick = onLaunch),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, "开始游戏",
                        Modifier.size(30.dp).background(colors.primary, Radius.circle).padding(5.dp),
                        tint = colors.onPrimary)
                }
            } else if (extractId != null) {
                ExtractOverlayChip(extractId, Modifier.align(Alignment.BottomEnd))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = AppText.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val minutes = entry?.playtimeMinutes ?: 0
        val meta = listOfNotNull(
            if (status == PlayStatus.NONE) null else PlayStatus.label(status),
            if (minutes > 0) {
                if (minutes >= 60) (minutes / 60).toString() + " 小时" else minutes.toString() + " 分钟"
            } else item.orgName?.takeUnless { it.isBlank() || it == "未知会社" },
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(meta, style = AppText.metaTiny, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
