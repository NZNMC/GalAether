package com.galstruo.app.ui.screens

import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.History
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import com.galstruo.app.ui.search.catalogMatches
import com.galstruo.app.ui.components.ActionPill
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.local.SearchHistoryStore
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.ErrorState
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.InlineLoading
import com.galstruo.app.ui.components.ListSkeleton
import com.galstruo.app.ui.components.NsfwFirstEncounterNotice
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.search.SearchViewModel
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    searchViewModel: SearchViewModel = viewModel(),
    initialQuery: String = "",
    catalog: List<GameItem> = emptyList(),
    onOpenAlternate: (com.galstruo.app.data.nextmoe.NextMoeWork) -> Unit,
) {
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val topSpace = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
        72.dp * com.galstruo.app.ui.partScale("搜索框")
    val bar = Modifier.graphicsLayer {
        val hasResults = searchViewModel.allResults.isNotEmpty() || searchViewModel.alternate.isNotEmpty()
        if (!searchViewModel.loading && hasResults)
            translationY = if (list.firstVisibleItemIndex > 0) -size.height
                else -list.firstVisibleItemScrollOffset.toFloat().coerceAtMost(size.height)
        else translationY = 0f
    }
    LaunchedEffect(searchViewModel.loading) { if (searchViewModel.loading) list.scrollToItem(0) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // 输入框内容同时存进 ViewModel(用于搜索)与 rememberSaveable(进程重建后恢复)。
    // 只用 ViewModel 的话,进程被系统回收再回来时输入框会清空。
    var query by rememberSaveable { mutableStateOf(searchViewModel.keyword) }
    val viewed by com.galstruo.app.data.local.HistoryStore.history.collectAsStateWithLifecycle()
    val pool = remember(catalog, viewed, uiSettings.nsfwAllowed) {
        (catalog.filter { uiSettings.nsfwAllowed || !it.restricted } +
            viewed.filter { uiSettings.nsfwAllowed || it.restricted == false }.map { it.toGameItem() })
            .distinctBy { it.gameId }
    }
    val search = {
        if (query.isNotBlank()) {
            searchViewModel.onKeywordChange(query)
            searchViewModel.search(pool, uiSettings.nsfwAllowed)
            keyboard?.hide()
        }
    }
    val suggestions by androidx.compose.runtime.produceState<List<GameItem>>(emptyList(), query, pool) {
        value = emptyList()
        if (query.isNotBlank()) {
            val term = query
            kotlinx.coroutines.delay(90)
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                catalogMatches(term, pool).take(6)
            }
        }
    }
    LaunchedEffect(initialQuery) {
        if (initialQuery.isBlank() && query.isBlank()) runCatching { focus.requestFocus() }
        else if (searchViewModel.keyword.isBlank()) {
            if (query.isBlank()) query = initialQuery
            searchViewModel.onKeywordChange(query)
            search()
        }
    }
    val history by SearchHistoryStore.keywords.collectAsStateWithLifecycle()
    val examples = remember(pool, history) {
        pool.asSequence().map { it.displayName }.distinct()
            .filter { it.length in 2..16 && it !in history }.take(5).toList()
    }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        when {
            searchViewModel.loading -> Column(Modifier.padding(top = topSpace)) {
                ListSkeleton(rows = 8)
            }

            searchViewModel.error != null && searchViewModel.allResults.isEmpty() -> Box(
                Modifier.padding(top = topSpace),
            ) {
                ErrorState(
                    title = if (searchViewModel.error?.startsWith("没有找到") == true) "没有结果" else "搜索暂不可用",
                    message = searchViewModel.error.orEmpty(),
                    onRetry = search,
                )
            }

            searchViewModel.alternate.isNotEmpty() -> LazyColumn(
                state = list, modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topSpace, bottom = contentBottomInset()),
            ) {
                item { Text("来自 NextMoe 的匹配作品", modifier = Modifier.padding(Sp.gutter), style = AppText.section) }
                items(searchViewModel.alternate.filter { uiSettings.nsfwAllowed || !it.isAdult }, key = { it.id }) { work ->
                    androidx.compose.material3.ListItem(
                        modifier = Modifier.clickable { onOpenAlternate(work) },
                        headlineContent = { Text(if (uiSettings.showJapaneseNames) work.displayName else work.title) },
                        supportingContent = { Text(listOfNotNull(work.companyName, work.releaseDate).joinToString(" · ")) },
                        leadingContent = {
                            coil.compose.AsyncImage(model = work.thumbUrl, contentDescription = null,
                                modifier = Modifier.size(54.dp))
                        },
                        colors = androidx.compose.material3.ListItemDefaults.colors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
            searchViewModel.allResults.isEmpty() -> {
                val terms = history.filter { it.contains(query.trim(), ignoreCase = true) }
                var expanded by rememberSaveable { mutableStateOf(false) }
                LazyColumn(Modifier.fillMaxSize().imePadding(),
                    contentPadding = PaddingValues(start = Sp.gutter, end = Sp.gutter, top = topSpace,
                        bottom = contentBottomInset())) {
                    if (query.isNotBlank()) {
                        item {
                            Row(Modifier.fillMaxWidth().clickable { search() }.heightIn(min = 54.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.primary)
                                Text("搜索 “" + query.trim() + "”", Modifier.padding(start = 12.dp),
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        items(suggestions, key = { "suggest_" + it.gameId }) { game ->
                            Row(Modifier.fillMaxWidth().clickable {
                                keyboard?.hide()
                                SearchHistoryStore.add(game.displayName)
                                onOpenGame(game)
                            }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                coil.compose.AsyncImage(model = game.coverUrl, contentDescription = null,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.size(38.dp, 48.dp).clip(Radius.thumbShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer))
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(game.displayName, style = AppText.body, maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    val meta = listOfNotNull(game.orgName, game.releaseYear).joinToString(" · ")
                                    if (meta.isNotBlank()) Text(meta, style = AppText.meta, maxLines = 1)
                                }
                            }
                        }
                    }
                    if (terms.isNotEmpty()) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(top = Sp.base), verticalAlignment = Alignment.CenterVertically) {
                                Text("最近搜索", Modifier.weight(1f), style = AppText.section)
                                if (query.isBlank()) TextButton(onClick = { SearchHistoryStore.clear() }) { Text("清空") }
                            }
                        }
                        items(if (expanded) terms else terms.take(4)) { term ->
                            Row(Modifier.fillMaxWidth().clickable { query = term; search() },
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(term, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                IconButton(onClick = { SearchHistoryStore.remove(term) }) {
                                    Icon(Icons.Rounded.Close, "移除" + term, Modifier.size(17.dp))
                                }
                            }
                        }
                        if (terms.size > 4) item {
                            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起" else "全部记录") }
                        }
                    }
                    if (query.isBlank() && examples.isNotEmpty()) {
                        item { Text("可以试试", Modifier.padding(vertical = 14.dp), style = AppText.section) }
                        item {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                examples.forEach { name ->
                                        FilterChip(name, false) { query = name; search() }
                                    }
                            }
                        }
                    }
                }
            }
            else -> {
                // 筛选 + 排序
                Row(
                    bar
                        .fillMaxWidth()
                        .padding(top = topSpace)
                        .height(Sp.filterBarHeight)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Sp.gutter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Sp.base),
                ) {
                    FilterChip("全部", !searchViewModel.onlyChinese) {
                        if (searchViewModel.onlyChinese) searchViewModel.toggleOnlyChinese()
                    }
                    FilterChip("官方中文", searchViewModel.onlyChinese) {
                        if (!searchViewModel.onlyChinese) searchViewModel.toggleOnlyChinese()
                    }
                    Box {
                        FilterChip(
                            sortLabel(searchViewModel.sort),
                            selected = searchViewModel.sort != SearchViewModel.SortOption.DEFAULT,
                            onClick = { sortMenuOpen = true },
                        )
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            listOf(
                                SearchViewModel.SortOption.DEFAULT to "相关度",
                                SearchViewModel.SortOption.NEWEST to "最新发行",
                                SearchViewModel.SortOption.OLDEST to "最早发行",
                                SearchViewModel.SortOption.TOP_RATED to "评分最高",
                            ).forEach { (opt, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, style = AppText.body) },
                                    onClick = {
                                        searchViewModel.selectSort(opt)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = topSpace + Sp.filterBarHeight,
                        bottom = contentBottomInset(),
                    ),
                ) {
                    if (searchViewModel.results.isEmpty() && searchViewModel.onlyChinese) {
                        item {
                            TextButton(onClick = searchViewModel::toggleOnlyChinese) {
                                Text("没有标注官方中文的结果，查看全部")
                            }
                        }
                    } else if (searchViewModel.localOnly) {
                        item { Text("来自已加载的游戏", modifier = Modifier.padding(Sp.gutter)) }
                    }
                    items(searchViewModel.results, key = { it.gameId }) { game ->
                        // ============ 首次遇到限制级内容的告知（一次性）============
                        //
                        // ## 为什么搜索页特别需要这条
                        // 搜索**不受** `showNsfw` 影响（这是既有产品行为，见设置页文案：
                        // 「搜索不受影响」）—— 所以这里是用户最容易**在未解锁状态下**
                        // 遇到 R18 作品的地方。
                        //
                        // 列表项上的 R18 徽章由 GameListRow 统一打（它只看
                        // `item.restricted`，不看开关），所以"分类标记"这一环是齐的；
                        // 这里补的是"告知"：让用户知道这个开关存在、在哪、能干什么。
                        //
                        // 只在第一条限制级结果前出现，且每次会话最多一次
                        // （`rememberSaveable` 在 NsfwFirstEncounterNotice 内部）。
                        if (game.restricted &&
                            searchViewModel.results.firstOrNull { it.restricted }?.gameId == game.gameId
                        ) {
                            NsfwFirstEncounterNotice(
                                nsfwVisible = true,
                                showSnackbar = null,
                                modifier = Modifier.padding(bottom = Sp.snug),
                            )
                        }
                        val radar = RadarEngine.fromItem(game)
                        GameListRow(
                            item = game,
                            onClick = { onOpenGame(game) },
                            radar = radar.effective.toList(),
                            showRadar = uiSettings.showRadarInList,
                            showLibraryMeta = uiSettings.showLibraryMeta,
                            showWarning = radar.hasWarning,
                        )
                        RowDivider()
                    }
                    item {
                        if (searchViewModel.loadingMore) {
                            InlineLoading()
                        } else if (searchViewModel.hasNext && searchViewModel.error != null) {
                            ActionPill(onClick = searchViewModel::loadMore) { Text("加载失败，点此重试") }
                        } else if (searchViewModel.hasNext) {
                            // key 必须是"已加载条数",不能是 Unit —— 否则只在第一次滚到底时触发,
                            // 之后这个 item 已在组合中、LaunchedEffect 不会再启动,
                            // 用户永远看不到第 3 页。
                            LaunchedEffect(searchViewModel.allResults.size) {
                                searchViewModel.loadMore()
                            }
                        }
                    }
                }
            }
        }

        com.galstruo.app.ui.SizedPart("搜索框") {
            val colors = MaterialTheme.colorScheme
            Row(bar.fillMaxWidth().padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                .height(72.dp).padding(start = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
                BasicTextField(value = query, onValueChange = {
                    query = it.take(128)
                    searchViewModel.onKeywordChange(query)
                }, modifier = Modifier.weight(1f).focusRequester(focus),
                    singleLine = true, textStyle = AppText.body.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    decorationBox = { field ->
                        Row(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, Radius.continuous(26.dp))
                            .heightIn(min = 52.dp).padding(start = 18.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) Text("游戏名、别名、会社", style = AppText.meta,
                                    color = colors.onSurfaceVariant, maxLines = 1)
                                field()
                            }
                            if (query.isNotEmpty()) IconButton(onClick = {
                                query = ""
                                searchViewModel.onKeywordChange("")
                                focus.requestFocus()
                                keyboard?.show()
                            }) { Icon(Icons.Rounded.Close, "清空", Modifier.size(19.dp)) }
                            IconButton(onClick = search, enabled = query.isNotBlank()) {
                                Icon(Icons.Rounded.Search, "搜索", tint = colors.primary)
                            }
                        }
                    })
            }
        }
        com.galstruo.app.ui.components.StatusBarProtection()
    }
}

private fun sortLabel(opt: SearchViewModel.SortOption): String = when (opt) {
    SearchViewModel.SortOption.DEFAULT -> "相关度"
    SearchViewModel.SortOption.NEWEST -> "最新"
    SearchViewModel.SortOption.OLDEST -> "最早"
    SearchViewModel.SortOption.TOP_RATED -> "评分"
}
