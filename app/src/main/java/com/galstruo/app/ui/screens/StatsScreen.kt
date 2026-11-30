package com.galstruo.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import com.galstruo.app.ui.components.pageBackground
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.library.StatsEngine
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.OverlayTopBarWithBack
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import java.util.Calendar

/**
 * 数据统计看板。
 *
 * **结构铁律:零卡片、零圆角容器、零阴影** —— 全部用 surface + hairline + 纯排版。
 * 一旦这里出现圆角卡片,整页就会变成"仪表盘套件",而我们要的是"一页读完的账本"。
 *
 * 图表全部自绘(Canvas + Box),不引图表库:
 * 画 10 根柱子不值得多 200KB 依赖,而且第三方库的默认配色一定和用户色相冲突。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(onBack: () -> Unit) {
    val entries by LibraryStore.entries.collectAsStateWithLifecycle()
    val stats = androidx.compose.runtime.remember(entries) { StatsEngine.compute(entries) }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            contentPadding = PaddingValues(
                // ============================================================
                // 顶部留白：scrollTitleTopPadding() + Sp.filterBarHeight
                // ============================================================
                //
                // 用户报：「我的界面的数据统计界面左上角文字重叠」。
                //
                // 根因：这里原本是 `scrollTitleTopPadding() + Sp.base`（只多 8dp），
                // 而页面底部还挂着一个 `OverlayTopBarWithBack`（L143）——
                // 那是**滚动时才渐显**的覆盖标题栏，它固定浮在屏幕顶部，
                // 高度是 overlayTopBarHeight()（状态栏 + 56dp + 8dp）。
                //
                // 8dp 的列表顶部留白远不足以让开那一条，于是
                //   ScrollTitle("数据统计")  ← 列表内的静态大标题
                //   OverlayTopBarWithBack("数据统计")  ← 浮在顶部的覆盖条
                // 两个「数据统计」画在同一块区域，看起来就是文字重叠。
                //
                // 其他页面（FavoritesScreen L104、LibraryScreen）用的是
                // `Sp.filterBarHeight`（48dp），刚好等于覆盖条的正文高度，不重叠。
                // 这里对齐同样的做法。
                top = scrollTitleTopPadding() + Sp.filterBarHeight,
                bottom = Sp.chunk,
            ),
        ) {
                item(key = "title") {
                    // ============================================================
                    // 这里**不再画标题文字**，只占位
                    // ============================================================
                    //
                    // 用户报：「我的界面的数据统计界面左上角文字重叠」。
                    //
                    // 根因：页面同时存在两个「数据统计」文字：
                    // ```
                    // L143: OverlayTopBarWithBack(title = "数据统计")  ← 浮在顶部，必显
                    // 这里: ScrollTitle(title = "数据统计")            ← 列表第一项
                    // ```
                    // 而 `OverlayTopBar` 系列**刻意不垫底色**（设计如此：
                    // 见 OverlayTopBar.kt 的注释「顶栏已经没有底色，阴影只会
                    // 和悬浮胶囊底栏叠成浮起两片」）。
                    //
                    // 没有底色遮挡 + 顶栏强制 showTitle=true（OverlayTopBarWithBack
                    // L189 写死）→ 列表里的那个大字标题就从顶栏文字下面透出来，
                    // 两个标题叠在一起。
                    //
                    // 为什么别的页面不重叠：它们的 ScrollTitle 是**真标题**，
                    // 而顶栏用 `OverlayTopBar(scrollOffset=..., showTitle=...)`
                    // 让顶栏标题**滚动后才渐显**。StatsScreen 用的是带返回键的
                    // 简化版（showTitle 写死 true），没有这个渐显机制。
                    //
                    // 修法选最直接的一种：列表里那个改成纯占位。
                    // 顶栏已经有「返回」+「数据统计」，页面不需要第二个标题。
                    // 保留 item 是为了维持 LazyColumn 的第一项结构（后面的
                    // index 计算和 sticky 逻辑都不受影响）。
                    Spacer(Modifier.height(Sp.item))
                }
            // ---- 四宫格数字 ----
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = Sp.item),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatCell("${stats.total}", "总条目", Modifier.weight(1f))
                    VerticalHairline()
                    StatCell("${stats.doneCount}", "已通关", Modifier.weight(1f))
                    VerticalHairline()
                    StatCell(stats.totalHoursLabel, "总时长", Modifier.weight(1f))
                    VerticalHairline()
                    StatCell(
                        if (stats.ratedCount == 0) "—" else String.format("%.1f", stats.averageRating),
                        "平均评分",
                        Modifier.weight(1f),
                    )
                }
            }

            item { Spacer(Modifier.height(Sp.section)) }

            // ---- 状态分布:横向堆叠条 ----
            item { SectionHeader("状态分布") }
            item { Spacer(Modifier.height(Sp.base)) }
            item { StatusDistribution(stats) }

            item { Spacer(Modifier.height(Sp.section)) }

            // ---- 评分分布 ----
            item { SectionHeader("我的评分分布") }
            item { Spacer(Modifier.height(Sp.base)) }
            item { RatingDistribution(stats) }

            item { Spacer(Modifier.height(Sp.section)) }

            // ---- Top 标签 ----
            if (stats.topTags.isNotEmpty()) {
                item { SectionHeader("最常见标签") }
                item { Spacer(Modifier.height(Sp.base)) }
                item { TopTags(stats) }
                item { Spacer(Modifier.height(Sp.section)) }
            }

            // ---- 月度完成 ----
            item { SectionHeader("月度完成") }
            item { Spacer(Modifier.height(Sp.base)) }
            item { MonthlyFinished(stats) }

            if (stats.total == 0) {
                item {
                    Spacer(Modifier.height(Sp.section))
                    Text(
                        "库里还没有数据。给游戏标个状态、记一笔时长,这里就会有内容。",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Sp.gutter),
                    )
                }
            }
        }
        OverlayTopBarWithBack(title = "数据统计", onBack = onBack)
    }
}

/** 四宫格单元:数字 28/32 Medium + tnum,标签 11/16 Normal */
@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .padding(horizontal = Sp.item, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            value,
            style = AppText.statNumber,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = AppText.statLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 1dp × 28dp 竖 hairline */
@Composable
private fun VerticalHairline() {
    Box(
        Modifier
            .width(Sp.hairline)
            .height(28.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** 横向堆叠条 + 两列图例(不用 donut:8dp 尺度上比例读不出来) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusDistribution(stats: com.galstruo.app.data.library.LibraryStats) {
    val order = listOf(
        PlayStatus.PLAYING,
        PlayStatus.DONE,
        PlayStatus.PAUSED,
        PlayStatus.DROPPED,
        PlayStatus.NONE,
    )
    val counts = order.associateWith { stats.byStatus[it] ?: 0 }
    val total = counts.values.sum().coerceAtLeast(1)

    Column(Modifier.padding(horizontal = Sp.gutter)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(Sp.base)
                .clip(RoundedCornerShape(4.dp)),
            horizontalArrangement = Arrangement.spacedBy(Sp.hairline),
        ) {
            order.forEach { st ->
                val c = counts[st] ?: 0
                if (c > 0) {
                    Box(
                        Modifier
                            .weight(c.toFloat())
                            .fillMaxHeight()
                            .background(statusColor(st))
                    )
                }
            }
        }
        Spacer(Modifier.height(Sp.base))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Sp.section),
            verticalArrangement = Arrangement.spacedBy(Sp.tight),
            maxItemsInEachRow = 2,
        ) {
            order.forEach { st ->
                val c = counts[st] ?: 0
                if (c == 0) return@forEach
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(Sp.base)
                            .clip(Radius.circle)
                            .background(statusColor(st)),
                    )
                    Spacer(Modifier.width(Sp.tight))
                    Text(
                        PlayStatus.label(st),
                        style = AppText.statLabel,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(Sp.tight))
                    Text(
                        "$c",
                        style = AppText.metaNumber,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // 未开始的单独提示(它在堆叠条里是最灰的那一段)
        val none = counts[PlayStatus.NONE] ?: 0
        if (none > 0) {
            Spacer(Modifier.height(Sp.tight))
            Text(
                "其中 $none 部还没开始(${none * 100 / total}%)",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun statusColor(status: Int) = when (status) {
    PlayStatus.PLAYING -> MaterialTheme.colorScheme.primary
    PlayStatus.DONE -> MaterialTheme.colorScheme.tertiary
    PlayStatus.PAUSED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    PlayStatus.DROPPED -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    else -> MaterialTheme.colorScheme.outlineVariant
}

/**
 * 评分分布:10 根柱,只标最高柱的数字。
 * 文字一律用 Compose Text 叠在 Canvas 外面 —— Canvas.drawText 需要 nativeCanvas,
 * 跨版本行为不稳。
 */
@Composable
private fun RatingDistribution(stats: com.galstruo.app.data.library.LibraryStats) {
    val dist = (1..10).map { it to (stats.ratingDistribution[it] ?: 0) }
    val maxCount = dist.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val primary = MaterialTheme.colorScheme.primary
    val dim = primary.copy(alpha = 0.55f)
    val base = MaterialTheme.colorScheme.outlineVariant
    val maxScore = dist.maxByOrNull { it.second }?.first

    Column(Modifier.padding(horizontal = Sp.gutter)) {
        Box(Modifier.fillMaxWidth().height(48.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val gap = 3.dp.toPx()
                val barW = (size.width - gap * 9) / 10f
                // 基线
                drawLine(
                    color = base,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
                dist.forEachIndexed { i, (_, count) ->
                    val left = i * (barW + gap)
                    val h = if (count == 0) 1.dp.toPx()
                    else (size.height * (count.toFloat() / maxCount)).coerceAtLeast(2.dp.toPx())
                    val top = size.height - h
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(left, top, left + barW, size.height),
                                topLeft = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                                topRight = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                                bottomLeft = androidx.compose.ui.geometry.CornerRadius.Zero,
                                bottomRight = androidx.compose.ui.geometry.CornerRadius.Zero,
                            )
                        )
                    }
                    drawPath(path, color = if (count > 0 && count == maxCount) primary else dim)
                }
            }
            // 最高柱的数值标签
            if (maxScore != null && maxCount > 1) {
                Text(
                    "$maxCount",
                    style = AppText.statLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(start = 0.dp),
                )
            }
        }
        Spacer(Modifier.height(Sp.base))
        Row(Modifier.fillMaxWidth()) {
            dist.forEach { (score, _) ->
                Text(
                    "$score",
                    style = AppText.statLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (stats.ratedCount == 0) {
            Spacer(Modifier.height(Sp.base))
            Text(
                "还没有给任何游戏打分(详情页的「我的记录」里可以打 1–10 分)",
                style = AppText.statLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Top 标签:两列计数表 + 2dp mini bar(不用云图,不用填充式进度条) */
@Composable
private fun TopTags(stats: com.galstruo.app.data.library.LibraryStats) {
    val top = stats.topTags.take(8)
    val maxCount = top.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    Column(Modifier.padding(horizontal = Sp.gutter)) {
        top.chunked(2).forEach { pair ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Sp.gutter),
            ) {
                pair.forEach { (tag, count) ->
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tag,
                                style = AppText.meta,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "$count",
                                style = AppText.metaNumber,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxWidth((count.toFloat() / maxCount).coerceIn(0.05f, 1f))
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
                        )
                        Spacer(Modifier.height(Sp.tight))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** 月度完成:12 根柱,只在 1/4/7/10 月标号(全标会挤死) */
@Composable
private fun MonthlyFinished(stats: com.galstruo.app.data.library.LibraryStats) {
    val currentMonth = Calendar.getInstance().get(Calendar.MONTH) + 1
    val data = (1..12).map { it to (stats.monthlyFinished[it] ?: 0) }
    val maxCount = data.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
    val fg = MaterialTheme.colorScheme.tertiary
    val base = MaterialTheme.colorScheme.outlineVariant
    val marker = MaterialTheme.colorScheme.onSurface

    Column(Modifier.padding(horizontal = Sp.gutter)) {
        Box(Modifier.fillMaxWidth().height(32.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val gap = 4.dp.toPx()
                val barW = (size.width - gap * 11) / 12f
                data.forEachIndexed { i, (month, count) ->
                    val left = i * (barW + gap)
                    if (count == 0) {
                        drawLine(
                            color = base,
                            start = Offset(left, size.height),
                            end = Offset(left + barW, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                    } else {
                        val h = (size.height * (count.toFloat() / maxCount))
                            .coerceAtLeast(2.dp.toPx())
                        drawRect(
                            color = fg,
                            topLeft = Offset(left, size.height - h),
                            size = Size(barW, h),
                        )
                    }
                    // 当前月:柱顶一根 2dp 宽的刻度线,不换色
                    if (month == currentMonth) {
                        drawLine(
                            color = marker,
                            start = Offset(left + barW / 2, 0f),
                            end = Offset(left + barW / 2, 4.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Sp.base))
        Row(Modifier.fillMaxWidth()) {
            (1..12).forEach { m ->
                Text(
                    if (m in listOf(1, 4, 7, 10)) "${m}月" else "",
                    style = AppText.statLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
