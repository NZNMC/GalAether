package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.popular.PopularGames
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.SectionGap
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.discover.DiscoverViewModel
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 发现页 —— 解决「选择困难」与「不知道有什么新作」。
 *
 * 三个固定入口(不做无限信息流):
 * 1. **本月新作**:ymgal 发行日期区间接口(窗口不超过 50 天,正好一个月);
 * 2. **今天玩什么**:从随机池抽 3 部,可按心情筛 —— 汪洋里唯一有效的解法;
 * 3. **热门经典**:人工精选清单(写死在应用里,不依赖网络)。
 *
 * 否决标签(Veto)在 ViewModel 层就生效,不必每个页面各写一遍过滤。
 */
@Composable
fun DiscoverScreen(
    onOpenGame: (GameItem) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCategory: () -> Unit,
    uiSettings: UiSettings,
    discoverViewModel: DiscoverViewModel = viewModel(),
) {
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }
    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val libGids = remember(library) { library.map { it.gid }.toSet() }

    LaunchedEffect(Unit) { discoverViewModel.load(uiSettings.showNsfw) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = overlayTopBarHeight(),
                bottom = contentBottomInset(),
            ),
        ) {
            // ---- 本月新作 ----
            item {
                SectionHeader("本月新作") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onOpenCategory) {
                            Text("按月浏览", style = AppText.chip)
                        }
                        TextButton(onClick = { discoverViewModel.reloadMonth(uiSettings.showNsfw) }) {
                            Text("刷新", style = AppText.chip)
                        }
                    }
                }
            }
            item {
                when {
                    discoverViewModel.monthLoading -> ListSkeletonInline(rows = 3)

                    discoverViewModel.monthError != null -> Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Sp.gutter),
                    ) {
                        Text(
                            discoverViewModel.monthError.orEmpty(),
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    discoverViewModel.monthGames.isEmpty() -> Text(
                        "这个月还没有收录的作品",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Sp.gutter),
                    )

                    else -> Column {
                        discoverViewModel.monthGames.forEach { game ->
                            val radar = RadarEngine.fromItem(game)
                            GameListRow(
                                item = game,
                                onClick = { onOpenGame(game) },
                                radar = radar.effective.toList(),
                                showRadar = uiSettings.showRadarInList,
                                showWarning = radar.hasWarning,
                            )
                            RowDivider()
                        }
                    }
                }
            }

            item { SectionGap() }

            // ---- 今天玩什么 ----
            item {
                SectionHeader("今天玩什么") {
                    TextButton(onClick = { discoverViewModel.draw(uiSettings.showNsfw) }) {
                        Text("换一批", style = AppText.chip)
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = Sp.gutter)) {
                    Text(
                        "从随机池里抽 3 部。可以只抽短篇、只抽纯爱,或者干脆全随机。",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Sp.base))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Sp.base),
                    ) {
                        listOf(
                            null to "不限",
                            ContentTag.PURE_LOVE to "纯爱",
                            ContentTag.CRY to "泣系",
                            ContentTag.YURI to "百合",
                            ContentTag.MYSTERY to "悬疑",
                        ).forEach { (tag, label) ->
                            FilterChip(
                                label,
                                selected = discoverViewModel.mood == tag,
                                onClick = { discoverViewModel.selectMood(tag) },
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Sp.item)) }
            item {
                when {
                    discoverViewModel.drawLoading -> Box(
                        Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }

                    discoverViewModel.drawn.isEmpty() -> Text(
                        "点「换一批」抽三部试试",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Sp.gutter),
                    )

                    else -> LazyRow(
                        contentPadding = PaddingValues(horizontal = Sp.gutter),
                        horizontalArrangement = Arrangement.spacedBy(Sp.item),
                    ) {
                        items(discoverViewModel.drawn, key = { it.gameId }) { game ->
                            DrawnCard(
                                game = game,
                                inLibrary = game.gameId in libGids,
                                onClick = { onOpenGame(game) },
                            )
                        }
                    }
                }
            }

            item { SectionGap() }

            // ---- 热门经典 ----
            item {
                SectionHeader("热门经典") {
                    TextButton(onClick = onOpenSearch) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(Sp.tight))
                        Text("搜索", style = AppText.chip)
                    }
                }
            }
            item {
                val hot = remember(uiSettings.showNsfw) {
                    PopularGames.list.filter { uiSettings.showNsfw || !it.restricted }
                }
                Column {
                    hot.forEach { pg ->
                        val game = PopularGames.toGameItem(pg)
                        GameListRow(
                            item = game,
                            onClick = { onOpenGame(game) },
                            showRadar = false,
                        )
                        RowDivider()
                    }
                }
            }
        }

        OverlayTopBar(
            title = "发现",
            scrollOffset = collapse,
            showTitle = false,
        )
    }
}

/** 抽卡结果卡:海报 + 标题 + 一行 meta */
@Composable
private fun DrawnCard(
    game: GameItem,
    inLibrary: Boolean,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .width(132.dp)
            .clickable(onClick = onClick),
    ) {
        Box {
            AsyncImage(
                model = game.coverUrl,
                contentDescription = game.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(Radius.posterShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            if (inLibrary) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(Sp.base)
                        .size(7.dp)
                        .clip(Radius.circle)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        Spacer(Modifier.height(Sp.snug))
        Text(
            game.displayName,
            style = AppText.rowTitle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(40.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            buildList {
                game.releaseYear?.let { add(it) }
                game.scoreValue?.let {
                    add("★${if (it % 1f == 0f) it.toInt().toString() else String.format(java.util.Locale.ROOT, "%.1f", it)}")
                }
                game.orgName?.takeIf { it.isNotBlank() && it != "默认机构" }?.let { add(it) }
            }.joinToString(" · "),
            style = AppText.metaTiny,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 局部骨架屏(只需要几行时用它,避免整屏铺满) */
@Composable
private fun ListSkeletonInline(rows: Int) {
    com.galstruo.app.ui.components.ListSkeleton(rows = rows)
}
