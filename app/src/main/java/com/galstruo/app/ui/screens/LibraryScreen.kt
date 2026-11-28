package com.galstruo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.ListStyle
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.series.releaseSortKey
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.FilterBar
import com.galstruo.app.ui.components.FilterChipSpec
import com.galstruo.app.ui.components.GameGridCell
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.TopBarAction
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp

/** 库页的排序方式 */
private enum class LibrarySort(val label: String) {
    RECENT("最近活动"),
    RATING("我的评分 ↓"),
    TITLE("名称 A→Z"),
    RELEASE("发售日 ↓"),
    PLAYTIME("时长 ↓"),
    ;

    companion object {
        fun fromName(n: String?): LibrarySort =
            entries.firstOrNull { it.name == n } ?: RECENT
    }
}

/**
 * 我的游戏库 —— 本应用真正的核心页面。
 *
 * 解决「收藏和进度无处统一」这个痛点:所有玩过的游戏都在这里,
 * 一行一个,右边是状态图标,左边是封面,中间是 meta。
 *
 * 顶部 48dp 单行筛选(状态 + 排序),滚动时吸顶贴在悬浮顶栏下方。
 * 默认紧凑行(一屏 8~9 条),想封面就切网格。
 *
 * **两种列表各自是根容器**,不做"LazyColumn 里嵌 LazyVerticalGrid" ——
 * 那样内层没有虚拟化,库大了会一次性组合全部格子;
 * 而且单元格高度随屏宽与字体缩放变化,任何硬编码的行高总和都会算错。
 */
@Composable
fun LibraryScreen(
    onOpenGame: (Long, String?) -> Unit,
    onOpenStats: () -> Unit,
    uiSettings: UiSettings,
) {
    val entries by LibraryStore.entries.collectAsStateWithLifecycle()

    var filterStatus by rememberSaveable { mutableStateOf(-1) }
    var sortName by rememberSaveable { mutableStateOf(LibrarySort.RECENT.name) }
    val sort = LibrarySort.fromName(sortName)
    var grid by rememberSaveable {
        mutableStateOf(uiSettings.listStyle == ListStyle.GRID)
    }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scrollOffset by remember {
        derivedStateOf {
            val idx = if (grid) gridState.firstVisibleItemIndex
            else listState.firstVisibleItemIndex
            val off = if (grid) gridState.firstVisibleItemScrollOffset
            else listState.firstVisibleItemScrollOffset
            if (idx > 0) 56f else (off / 3f).coerceIn(0f, 56f)
        }
    }

    val shown = remember(entries, filterStatus, sort) {
        val filtered = if (filterStatus < 0) entries else entries.filter { it.status == filterStatus }
        when (sort) {
            LibrarySort.RECENT -> filtered.sortedByDescending { maxOf(it.updatedAt, it.lastPlayedAt) }
            LibrarySort.RATING -> filtered.sortedWith(
                compareByDescending<LibraryEntry> { it.rating }.thenByDescending { it.updatedAt }
            )
            LibrarySort.TITLE -> filtered.sortedBy { it.name }
            // 发售日:用解析后的整数降序,缺日期的排最后(不能直接比字符串)
            LibrarySort.RELEASE -> filtered.sortedWith(
                compareByDescending<LibraryEntry> { releaseSortKey(it.releaseDate) == 0 }
                    .thenByDescending { releaseSortKey(it.releaseDate) }
            )
            LibrarySort.PLAYTIME -> filtered.sortedByDescending { it.playtimeMinutes }
        }
    }

    val topInset = overlayTopBarHeight() + Sp.filterBarHeight
    val bottomInset = contentBottomInset()

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        when {
            entries.isEmpty() -> EmptyState(
                icon = Icons.Rounded.Favorite,
                title = "游戏库还是空的",
                subtitle = "在游戏详情页的「我的记录」里选一个状态,游戏就会出现在这里",
                modifier = Modifier.padding(top = overlayTopBarHeight()),
            )

            grid -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Sp.gutter,
                    end = Sp.gutter,
                    top = topInset,
                    bottom = bottomInset,
                ),
                horizontalArrangement = Arrangement.spacedBy(Sp.item),
                verticalArrangement = Arrangement.spacedBy(Sp.item),
            ) {
                gridItems(shown, key = { it.gid }) { e ->
                    GameGridCell(
                        item = e.toGameItem(),
                        onClick = { onOpenGame(e.gid, e.orgName) },
                        entry = e,
                    )
                }
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topInset, bottom = bottomInset),
            ) {
                items(shown, key = { it.gid }) { e ->
                    GameListRow(
                        item = e.toGameItem(),
                        onClick = { onOpenGame(e.gid, e.orgName) },
                        entry = e,
                    )
                    RowDivider()
                }
            }
        }

        // 顶栏
        OverlayTopBar(
            title = "游戏库",
            scrollOffset = scrollOffset,
            showTitle = false,
            actions = {
                TopBarAction(
                    icon = Icons.Rounded.Insights,
                    contentDescription = "数据统计",
                    onClick = onOpenStats,
                )
            },
        )

        // 吸顶筛选条:紧贴顶栏下方
        if (entries.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = overlayTopBarHeight())
                    .height(Sp.filterBarHeight),
            ) {
                FilterBar(
                    chipGroups = listOf(
                        listOf(FilterChipSpec("全部 ${entries.size}", filterStatus < 0) {
                            filterStatus = -1
                        }) + PlayStatus.filterable.map { st ->
                            FilterChipSpec(
                                "${PlayStatus.label(st)} ${entries.count { it.status == st }}",
                                filterStatus == st,
                            ) { filterStatus = st }
                        }
                    ),
                    sortLabel = sort.label,
                    onSortClick = { sortMenuOpen = true },
                    // 右侧筛选按钮在这里用作"切换列表形态":库页没有需要抽屉的复杂筛选,
                    // 把最常用的"行/网格"动作放上去比再开一层 sheet 更直接
                    onFilterClick = { grid = !grid },
                    activeFilterCount = 0,
                    stickyBackground = true,
                )
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                ) {
                    LibrarySort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label, style = AppText.body) },
                            onClick = {
                                sortName = option.name
                                sortMenuOpen = false
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 库条目 → 列表条目(列表行与网格都吃 GameItem) */
private fun LibraryEntry.toGameItem(): GameItem = GameItem(
    gid = gid,
    mainName = name,
    mainImg = coverUrl,
    releaseDate = releaseDate,
    orgName = orgName,
)
