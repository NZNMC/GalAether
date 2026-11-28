package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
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
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.popular.PopularGames
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.GroupGap
import com.galstruo.app.ui.components.PanelDivider
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.GroupedSection
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.ErrorState
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.ListSkeleton
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.SectionGap
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.components.SectionAction
import com.galstruo.app.ui.components.TopBarAction
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.home.HomeViewModel
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 首页 —— 三层结构,每一层都有明确职责:
 *
 * 1. **继续游玩**(最上面):最近在玩的游戏 + 停滞天数。离线 App 的杀手功能:
 *    「我上次玩到哪了」比「今天有什么新作」重要得多。
 * 2. **横向海报行**:今日推荐 / 最近浏览 / 猜你喜欢。想看封面时看这里。
 * 3. **纵向紧凑行**:最新发行。想扫读时看这里(一屏 8~9 条)。
 *
 * 顶栏是悬浮的:内容从它底下滚过去,滚动时 scrim 逐渐加浓、标题淡入。
 * 高度计算与 OverlayTopBar 同源,不会出现"顶栏盖住内容"。
 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    onOpenKungalLogin: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenStats: () -> Unit,
    uiSettings: UiSettings,
    homeViewModel: HomeViewModel = viewModel(),
) {
    val latest = if (uiSettings.showNsfw) homeViewModel.latest
    else homeViewModel.latest.filterNot { it.restricted }

    LaunchedEffect(uiSettings.showNsfw) { homeViewModel.rollDaily(uiSettings.showNsfw) }

    val hotGames = remember(uiSettings.showNsfw) {
        PopularGames.list.filter { uiSettings.showNsfw || !it.restricted }
    }
    val recent by HistoryStore.history.collectAsStateWithLifecycle()
    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val kungalUser by KungalAuth.user.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { KungalAuth.refresh() }

    val libMap = remember(library) { library.associateBy { it.gid } }

    // 继续游玩:在玩/搁置的,按最近活动排,最多 3 条
    val resume = remember(library) {
        library.filter { it.status == PlayStatus.PLAYING || it.status == PlayStatus.PAUSED }
            .sortedByDescending { it.lastPlayedAt }
            .take(3)
    }

    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }
    val titleScale = 1f - 0.17f * (collapse / 56f)

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = overlayTopBarHeight(),
                bottom = contentBottomInset(),
            ),
        ) {
            // ---- 页面大字标题 ----
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter, vertical = Sp.base),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "GalAether",
                        style = AppText.pageTitle.copy(
                            fontSize = AppText.pageTitle.fontSize * titleScale,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // ---- 继续游玩 ----
            if (uiSettings.showHomeResume && resume.isNotEmpty()) {
                item {
                    GroupedSection(
                        title = "继续游玩",
                        action = { SectionAction("全部") { onOpenLibrary() } },
                    ) {
                        resume.forEachIndexed { i, e ->
                            if (i > 0) PanelDivider()
                            ResumeRow(e, onClick = { onOpenGame(e.toGameItem()) })
                        }
                    }
                }
                item { GroupGap() }
            }

            when {
                homeViewModel.loading -> item { ListSkeleton(rows = 8) }

                homeViewModel.error != null -> item {
                    ErrorState(
                        message = homeViewModel.error.orEmpty(),
                        onRetry = homeViewModel::refresh,
                    )
                }

                else -> {
                    // ---- 今日推荐 ----
                    if (uiSettings.showHomeDaily) {
                        item {
                            GroupedSection(
                                title = "今日推荐",
                                subtitle = "每天换一批",
                                action = {
                                    SectionAction("换一批") {
                                        homeViewModel.rerollDaily(uiSettings.showNsfw)
                                    }
                                },
                            ) {
                                when {
                                    homeViewModel.daily.isEmpty() && homeViewModel.dailyLoading ->
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(180.dp),
                                            contentAlignment = Alignment.Center,
                                        ) { PlayLoadingIndicator() }

                                    homeViewModel.daily.isEmpty() -> Text(
                                        "今天手气不太好,一部都没选出来,点「换一批」再试",
                                        style = AppText.meta,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(Sp.item),
                                    )

                                    else -> LazyRow(
                                        contentPadding = PaddingValues(Sp.item),
                                        horizontalArrangement = Arrangement.spacedBy(Sp.item),
                                    ) {
                                        items(homeViewModel.daily, key = { it.gameId }) { game ->
                                            PosterCard(
                                                game = game,
                                                entry = libMap[game.gameId],
                                                onClick = { onOpenGame(game) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item { GroupGap() }
                    }

                    // ---- 最近浏览 ----
                    if (uiSettings.showHomeRecent && recent.isNotEmpty()) {
                        item {
                            GroupedSection(title = "最近浏览") {
                                LazyRow(
                                    contentPadding = PaddingValues(Sp.item),
                                    horizontalArrangement = Arrangement.spacedBy(Sp.item),
                                ) {
                                    items(recent.take(10), key = { "h_${it.gid}" }) { entry ->
                                        val game = GameItem(
                                            gid = entry.gid,
                                            mainName = entry.name,
                                            mainImg = entry.coverUrl,
                                        )
                                        PosterCard(
                                            game = game,
                                            entry = libMap[entry.gid],
                                            onClick = { onOpenGame(game) },
                                        )
                                    }
                                }
                            }
                        }
                        item { GroupGap() }
                    }

                    // ---- 猜你喜欢 ----
                    if (uiSettings.showHomeForYou && homeViewModel.forYou.isNotEmpty()) {
                        item {
                            GroupedSection(title = "猜你喜欢", subtitle = "基于你的收藏与游玩记录") {
                                LazyRow(
                                    contentPadding = PaddingValues(Sp.item),
                                    horizontalArrangement = Arrangement.spacedBy(Sp.item),
                                ) {
                                    items(homeViewModel.forYou, key = { "fy_${it.gameId}" }) { game ->
                                        PosterCard(
                                            game = game,
                                            entry = libMap[game.gameId],
                                            onClick = { onOpenGame(game) },
                                        )
                                    }
                                }
                            }
                        }
                        item { GroupGap() }
                    }

                    // ---- 热门经典 ----
                    if (uiSettings.showHomeHot && hotGames.isNotEmpty()) {
                        item {
                            GroupedSection(title = "热门经典") {
                                hotGames.take(6).forEachIndexed { i, pg ->
                                    if (i > 0) PanelDivider(startInset = 62.dp)
                                    val game = PopularGames.toGameItem(pg)
                                    GameListRow(
                                        item = game,
                                        onClick = { onOpenGame(game) },
                                        entry = libMap[pg.gid],
                                        showRadar = false,
                                    )
                                }
                            }
                        }
                        item { GroupGap() }
                    }

                    // ---- 最新发行 ----
                    if (uiSettings.showHomeLatest && latest.isNotEmpty()) {
                        item {
                            GroupedSection(title = "最新发行", subtitle = "按发售日倒序") {
                                latest.forEachIndexed { i, game ->
                                    if (i > 0) PanelDivider(startInset = 62.dp)
                                    val radar = RadarEngine.fromItem(game)
                                    GameListRow(
                                        item = game,
                                        onClick = { onOpenGame(game) },
                                        entry = libMap[game.gameId],
                                        radar = radar.effective.toList(),
                                        showRadar = uiSettings.showRadarInList,
                                        showLibraryMeta = uiSettings.showLibraryMeta,
                                        showWarning = radar.hasWarning,
                                    )
                                }
                            }
                        }
                    }

                    if (latest.isEmpty() && homeViewModel.daily.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Rounded.Search,
                                title = "当前列表为空",
                                subtitle = "可能已按设置隐藏限制级内容,可在设置里打开",
                            )
                        }
                    }

                    item {
                        Text(
                            "游戏信息来自月幕Galgame(ymgal.games)· 资源版权归原作者所有,请支持正版",
                            style = AppText.statLabel,
                            color = MaterialTheme.colorScheme.outline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.gutter, vertical = Sp.section),
                        )
                    }
                }
            }
        }

        // ---- 悬浮顶栏 ----
        OverlayTopBar(
            title = "GalAether",
            scrollOffset = collapse,
            showTitle = false,
            actions = {
                TopBarAction(
                    icon = Icons.Rounded.Insights,
                    contentDescription = "数据统计",
                    onClick = onOpenStats,
                )
            },
        )

        // ---- 顶栏右侧的搜索/头像浮层 ----
        // 必须用 overlayTopBarHeight() 而不是 Sp.topBarHeight + 8:
        // 后者少了状态栏那一段,刘海机上会被状态栏图标压住。
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = overlayTopBarHeight() + Sp.base)
                .padding(end = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            CircleButton(
                icon = Icons.Rounded.Search,
                contentDescription = "搜索",
                onClick = onOpenSearch,
            )
            CircleButton(
                icon = Icons.Rounded.Person,
                contentDescription = "鲲galgame 账号",
                onClick = onOpenKungalLogin,
                avatarUrl = kungalUser?.avatar,
            )
        }
    }
}

/** 圆形图标按钮(40dp),头像版本直接显示圆形头像 */
@Composable
private fun CircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    avatarUrl: String? = null,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
            )
        } else {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * 继续游玩行:与普通列表行同构,meta 行显示状态 · 路线 · 时长 · 停滞天数。
 * 停滞天数**只陈述事实,不催促** —— 库是给人放松的,不是待办清单。
 */
@Composable
private fun ResumeRow(entry: LibraryEntry, onClick: () -> Unit) {
    val staleDays = if (entry.lastPlayedAt > 0) {
        ((System.currentTimeMillis() - entry.lastPlayedAt) / 86_400_000L).toInt()
    } else {
        -1
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.gutter + Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entry.coverUrl,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(Sp.rowCoverWidth)
                .height(Sp.rowCoverHeight)
                .clip(Radius.thumbShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                buildList {
                    add(PlayStatus.label(entry.status))
                    entry.route.takeIf { it.isNotBlank() }?.let { add(it) }
                    entry.playtimeLabel.takeIf { it.isNotBlank() }?.let { add(it) }
                    when {
                        staleDays == 0 -> add("今天玩过")
                        staleDays > 0 -> add("${staleDays} 天前")
                    }
                }.joinToString(" · "),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Sp.base))
        Icon(
            Icons.Rounded.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 横向海报卡:108dp 宽、固定 144dp 高封面、文字在封面下方(不压图) */
@Composable
private fun PosterCard(
    game: GameItem,
    entry: LibraryEntry?,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .width(108.dp)
            .clickable(onClick = onClick),
    ) {
        Box {
            AsyncImage(
                model = game.coverUrl,
                contentDescription = game.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .clip(Radius.posterShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            val dot = when (entry?.status) {
                PlayStatus.DONE -> MaterialTheme.colorScheme.tertiary
                PlayStatus.PLAYING -> MaterialTheme.colorScheme.primary
                PlayStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
                PlayStatus.DROPPED -> MaterialTheme.colorScheme.outline
                else -> null
            }
            if (dot != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(Sp.snug)
                        .size(7.dp)
                        .clip(Radius.circle)
                        .background(dot),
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
    }
}

/** 库条目 → 列表条目 */
private fun LibraryEntry.toGameItem(): GameItem = GameItem(
    gid = gid,
    mainName = name,
    mainImg = coverUrl,
    releaseDate = releaseDate,
    orgName = orgName,
)
