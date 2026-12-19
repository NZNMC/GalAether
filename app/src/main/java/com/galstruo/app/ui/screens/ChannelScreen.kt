package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.home.HomeChannelBuilder
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.theme.Sp
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import coil.compose.AsyncImage
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText

import com.galstruo.app.data.home.ChannelPoolLoader
import com.galstruo.app.data.home.NextMoeChannels
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.ui.components.ActionPill
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 分区各自保留分页进度，进入作品详情后返回时仍能定位到原来那一行。 */
internal class ChannelPages : androidx.lifecycle.ViewModel() {
    var filtered by mutableStateOf<List<GameItem>>(emptyList())
    var earlier by mutableStateOf<List<GameItem>>(emptyList())
    var month by mutableStateOf<YearMonth?>(null)
    var extraWorks by mutableStateOf<List<NextMoeWork>>(emptyList())
    var nextCursor by mutableStateOf<String?>(null)
    val visited = mutableSetOf<String>()
    var failed by mutableStateOf(false)
    var previousCount by mutableStateOf(-1)
}

@Composable
fun ChannelScreen(
    channelKey: String,
    channelTitle: String,
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel,
    /**
     * 打开 NextMoe 作品。
     *
     * 会社墙的数据来自 NextMoe（月幕没有 orgId / 作品数），
     * 所以会社频道里的条目走这条回调，而不是 [onOpenGame]。
     */
    onOpenNextMoe: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit = {},
) {
    // ============================================================
    // 会社墙：独立分支
    // ============================================================
    //
    // 为什么单独一条分支而不是塞进下面的月幕逻辑：
    // 它用的数据源、布局（2 列网格）、点击回调都不同。
    // 硬合并会让这个函数里全是 if (isHouse) 判断。
    if (channelKey == "houses") {
        HousesChannelScreen(
            title = channelTitle,
            onBack = onBack,
            onOpen = onOpenNextMoe,
            homeViewModel = homeViewModel,
            uiSettings = uiSettings,
        )
        return
    }

    val adult = uiSettings.nsfwAllowed
    val pages = androidx.lifecycle.viewmodel.compose.viewModel<ChannelPages>(key = channelKey + adult)
    val ranked = channelKey == "mustplay"
    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val libMap = remember(library) { library.associateBy { it.gid } }
    val vetoed by VetoStore.tags.collectAsStateWithLifecycle()
    LaunchedEffect(channelKey, adult) {
        if (ranked) homeViewModel.loadNextMoe(adult)
        else if (homeViewModel.latest.isEmpty() && !homeViewModel.loading) homeViewModel.refresh(adult)
    }

    val latest = homeViewModel.latest
    val extra = pages.earlier
    val games = pages.filtered
    var computing by remember(pages) { mutableStateOf(!ranked) }
    LaunchedEffect(pages, latest, extra, libMap, vetoed) {
        if (ranked) return@LaunchedEffect
        computing = true
        pages.filtered = withContext(Dispatchers.Default) {
            HomeChannelBuilder.allGames(channelKey, extra + latest, libMap, adult, vetoed)
        }
        computing = false
    }
    val works = remember(ranked, homeViewModel.calendarWorks, homeViewModel.nmMustPlay, pages.extraWorks, adult) {
        if (!ranked) emptyList() else {
            val pool = (homeViewModel.calendarWorks + homeViewModel.nmMustPlay + pages.extraWorks)
                .distinctBy { it.id }.filter { adult || !it.isAdult }
            NextMoeChannels.mustPlay(pool, YearMonth.now().year, pool.size)
        }
    }
    val count = if (ranked) works.size else games.size
    val cursor = if (pages.visited.isEmpty()) homeViewModel.catalogCursor else pages.nextCursor
    val end = pages.month ?: remember(latest) { ChannelPoolLoader.firstMonth(latest) }
    val hasMore = if (ranked) !cursor.isNullOrBlank() else end.year >= 1900
    val loading = if (ranked) homeViewModel.nmLoading else homeViewModel.loading || computing
    var request by remember { mutableStateOf(false) }
    LaunchedEffect(request) {
        if (!request) return@LaunchedEffect
        pages.failed = false
        try {
            if (ranked && cursor != null) {
                val next = NextMoeRepository.browse(nsfw = adult, limit = 40, cursor = cursor)
                pages.extraWorks = (pages.extraWorks + next.items).distinctBy { it.id }
                pages.visited.add(cursor)
                pages.nextCursor = next.nextCursor?.takeUnless { it in pages.visited }
            } else if (!ranked) {
                val chunk = ChannelPoolLoader.loadQuarter(end)
                pages.earlier = (pages.earlier + chunk).distinctBy { it.gameId }
                pages.month = end.minusMonths(3)
            }
            pages.previousCount = count
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            pages.failed = true
        } finally {
            request = false
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(pageBackground),
        contentPadding = PaddingValues(top = com.galstruo.app.ui.kit.scrollTitleTopPadding(),
            bottom = com.galstruo.app.ui.components.contentBottomInset()),
    ) {
        item(key = "bar") {
            com.galstruo.app.ui.kit.ScrollTitle(title = channelTitle,
                subtitle = if (count == 0) null else "已加载 " + count + " 部" + if (ranked) " · 按评分" else "",
                onBack = onBack)
        }
        if (ranked) {
            items(works, key = { "mp_" + it.id }) { work ->
                GameListRow(item = NextMoeRepository.toGameItem(work), onClick = { onOpenNextMoe(work) },
                    modifier = Modifier.padding(horizontal = Sp.base))
                RowDivider()
            }
        } else {
            items(games, key = { "ch_" + it.gameId }) { game ->
                GameListRow(item = game, onClick = { onOpenGame(game) }, entry = libMap[game.gameId],
                    modifier = Modifier.padding(horizontal = Sp.base))
                RowDivider()
            }
        }
        item(key = "channel_footer") {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                when {
                    request || loading -> com.galstruo.app.ui.components.InlineLoading()
                    pages.failed -> ActionPill(onClick = { request = true }) { Text("加载失败，重试") }
                    hasMore && pages.previousCount == count -> ActionPill(onClick = { request = true }) {
                        Text(if (ranked) "继续加载" else "查找更早的作品")
                    }
                    hasMore -> LaunchedEffect(count, end, cursor) { request = true }
                    count == 0 && ranked -> ActionPill(onClick = { homeViewModel.reloadNextMoe(adult) }) { Text("重新加载") }
                    count == 0 -> Text("暂无符合条件的作品")
                }
            }
        }
    }
}

/**
 * 会社墙频道页。
 *
 * ## 为什么用 2 列网格而不是列表
 * 会社卡是「封面拼贴 + 名称 + 作品数」的方块，列表行会把它拉得很宽、
 * 拼贴的封面被压扁。网格才是方块的自然容器。
 *
 * ## 数据来源
 * 只用 NextMoe —— 月幕的列表接口没有 orgId、没有作品数，
 * 做不出"按会社聚合"这件事。
 */
@Composable
private fun HousesChannelScreen(
    title: String,
    onBack: () -> Unit,
    onOpen: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
    homeViewModel: HomeViewModel,
    uiSettings: UiSettings,
) {
    // 会社数据复用首页已经加载的 NextMoe 作品，不额外发请求
    LaunchedEffect(uiSettings.nsfwAllowed) {
        if (!homeViewModel.nmLoaded) homeViewModel.loadNextMoe(uiSettings.nsfwAllowed)
    }

    val pool = remember(homeViewModel.calendarWorks, uiSettings.nsfwAllowed) {
        homeViewModel.calendarWorks.filter { uiSettings.nsfwAllowed || !it.isAdult }
    }

    val houses = remember(pool) {
        pool.filter { !it.companyName.isNullOrBlank() }
            .groupBy { it.companyName!! }
            .entries
            .sortedByDescending { it.value.size }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = com.galstruo.app.ui.kit.scrollTitleTopPadding(),
                bottom = com.galstruo.app.ui.components.contentBottomInset(),
            ),
        ) {
            item(key = "title") {
                com.galstruo.app.ui.kit.ScrollTitle(
                    title = title,
                    subtitle = if (houses.isEmpty()) null else "共 ${houses.size} 个会社",
                    onBack = onBack,
                )
            }

            if (houses.isEmpty()) {
                item(key = "empty") {
                    com.galstruo.app.ui.components.EmptyState(
                        icon = androidx.compose.material.icons.Icons.Rounded.Search,
                        title = "暂时没有会社数据",
                        subtitle = "NextMoe 的会社信息加载中，稍后再看",
                    )
                }
            } else {
                // 两列手动排 —— LazyVerticalGrid 不能嵌在 LazyColumn 里
                houses.chunked(2).forEachIndexed { rowIdx, pair ->
                    item(key = "hrow_$rowIdx") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.wide)
                                .padding(bottom = Sp.base),
                            horizontalArrangement = Arrangement.spacedBy(Sp.base),
                        ) {
                            pair.forEachIndexed { colIdx, entry ->
                                ChannelHouseCard(
                                    name = entry.key,
                                    works = entry.value,
                                    rank = rowIdx * 2 + colIdx,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpen(entry.value.first()) },
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** 会社卡（频道页版本，比首页的横向 chip 更大） */
@Composable
private fun ChannelHouseCard(
    name: String,
    works: List<com.galstruo.app.data.nextmoe.NextMoeWork>,
    rank: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = com.galstruo.app.ui.SizedPart("会社列表") {
    Column(
        modifier
            .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 16.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .springClickable(pressScale = 0.96f, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(88.dp)
        ) {
            if (works.size >= 3) {
                Row(Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = works[0].thumbUrl,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .weight(0.62f)
                            .fillMaxSize(),
                    )
                    Column(Modifier.weight(0.38f)) {
                        AsyncImage(
                            model = works[1].thumbUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                        AsyncImage(
                            model = works[2].thumbUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                }
            } else {
                AsyncImage(
                    model = works.first().coverUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 渐变遮罩保证会社名可读
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0.4f to androidx.compose.ui.graphics.Color.Transparent,
                            1.0f to MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    )
            )

            if (rank < 3) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(com.galstruo.app.ui.theme.Radius.continuous(4.dp))
                        .background(
                            when (rank) {
                                0 -> androidx.compose.ui.graphics.Color(0xFFB8860B)
                                1 -> androidx.compose.ui.graphics.Color(0xFF8A6D3B)
                                else -> androidx.compose.ui.graphics.Color(0xFF4A5B96)
                            }
                        )
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        "TOP ${rank + 1}",
                        style = AppText.metaTiny,
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = Sp.item, vertical = Sp.snug)) {
            Text(
                name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Text(
                "${works.size} 部作品",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
