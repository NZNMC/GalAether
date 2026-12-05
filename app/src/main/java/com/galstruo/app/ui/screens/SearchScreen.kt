package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.ErrorState
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.InlineLoading
import com.galstruo.app.ui.components.ListSkeleton
import com.galstruo.app.ui.components.NsfwFirstEncounterNotice
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.OverlayTopBarWithBackNav
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.search.SearchViewModel
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 搜索页。
 *
 * 搜索框放在悬浮顶栏里(与返回键同一行):进这一页唯一的目的就是输入,
 * 不该让输入框随内容滚走。
 *
 * 筛选只保留三个高频项:全部 / 官方中文 / 排序(显示当前值)。
 * 月幕接口没有服务端筛选,全部本地算。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    searchViewModel: SearchViewModel = viewModel(),
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // 输入框内容同时存进 ViewModel(用于搜索)与 rememberSaveable(进程重建后恢复)。
    // 只用 ViewModel 的话,进程被系统回收再回来时输入框会清空。
    var query by rememberSaveable { mutableStateOf(searchViewModel.keyword) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val history by SearchHistoryStore.keywords.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        when {
            searchViewModel.loading -> Column(Modifier.padding(top = overlayTopBarHeight())) {
                ListSkeleton(rows = 8)
            }

            searchViewModel.error != null && searchViewModel.allResults.isEmpty() -> Box(
                Modifier.padding(top = overlayTopBarHeight()),
            ) {
                ErrorState(
                    title = "没有结果",
                    message = searchViewModel.error.orEmpty(),
                    onRetry = searchViewModel::search,
                )
            }

            searchViewModel.allResults.isEmpty() -> {
                if (history.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.Search,
                        title = "输入关键词开始搜索",
                        subtitle = "支持中文名、日文原名与常用外号(如「罚抄」)",
                        modifier = Modifier.padding(top = overlayTopBarHeight()),
                    )
                } else {
                    Column(Modifier.padding(top = overlayTopBarHeight() + Sp.base)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.gutter),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "搜索历史",
                                style = AppText.section,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { SearchHistoryStore.clear() }) {
                                Text("清空", style = AppText.chip)
                            }
                        }
                        Spacer(Modifier.height(Sp.base))
                        FlowRow(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Sp.gutter),
                            horizontalArrangement = Arrangement.spacedBy(Sp.base),
                            verticalArrangement = Arrangement.spacedBy(Sp.base),
                        ) {
                            history.forEach { kw ->
                                FilterChip(kw, selected = false, onClick = {
                                    query = kw
                                    searchViewModel.onKeywordChange(kw)
                                    searchViewModel.search()
                                    keyboard?.hide()
                                })
                            }
                        }
                    }
                }
            }

            else -> {
                // 筛选 + 排序
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = overlayTopBarHeight())
                        .height(Sp.filterBarHeight)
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
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = overlayTopBarHeight() + Sp.filterBarHeight,
                        bottom = contentBottomInset(),
                    ),
                ) {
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

        // 顶栏:返回键 + 搜索框嵌在同一行
        Box(Modifier.fillMaxWidth()) {
            OverlayTopBar(
                title = "",
                showTitle = false,
                navigationIcon = { OverlayTopBarWithBackNav(onBack) },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    )
                    .height(Sp.topBarHeight)
                    .padding(start = 48.dp, end = Sp.gutter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        searchViewModel.onKeywordChange(it)
                    },
                    placeholder = { Text("搜索游戏名(中文/日文)", style = AppText.meta) },
                    singleLine = true,
                    textStyle = AppText.body,
                    shape = Radius.chipShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        searchViewModel.search()
                        keyboard?.hide()
                    }),
                    trailingIcon = {
                        Row {
                            if (query.isNotBlank()) {
                                IconButton(onClick = {
                                    query = ""
                                    searchViewModel.onKeywordChange("")
                                }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "清空",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            IconButton(onClick = {
                                searchViewModel.search()
                                keyboard?.hide()
                            }) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = "搜索",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .focusRequester(focus),
                )
            }
        }
    }
}

private fun sortLabel(opt: SearchViewModel.SortOption): String = when (opt) {
    SearchViewModel.SortOption.DEFAULT -> "相关度"
    SearchViewModel.SortOption.NEWEST -> "最新"
    SearchViewModel.SortOption.OLDEST -> "最早"
    SearchViewModel.SortOption.TOP_RATED -> "评分"
}
