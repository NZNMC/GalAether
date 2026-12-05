package com.galstruo.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.category.CategoryViewModel
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.ErrorState
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.components.GameListRow
import com.galstruo.app.ui.components.ListSkeleton
import com.galstruo.app.ui.components.NsfwFirstEncounterNotice
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.Sp

/**
 * 分类浏览:按发行月份看月幕收录的作品。
 *
 * 结构极简 —— 一行横向月份 chip + 一个紧凑列表。
 * 月份 chip 行落在 contentPadding 之内,不会被悬浮顶栏压住
 * (这是 BUG-1 修好后所有列表页统一继承的行为)。
 */
@Composable
fun CategoryScreen(
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
    vm: CategoryViewModel = viewModel(),
) {
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }
    val games = if (uiSettings.nsfwAllowed) vm.games else vm.games.filterNot { it.restricted }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding() + Sp.filterBarHeight,
                bottom = contentBottomInset(),
            ),
        ) {
                item(key = "title") {
                    ScrollTitle(title = "分类浏览", subtitle = null)
                }
            when {
                vm.loading -> item { ListSkeleton(rows = 8) }

                vm.error != null -> item {
                    ErrorState(message = vm.error.orEmpty(), onRetry = { vm.load(vm.selected) })
                }

                games.isEmpty() -> item {
                    EmptyState(
                        icon = Icons.Rounded.CalendarMonth,
                        title = vm.selected.toString(),
                        subtitle = if (uiSettings.nsfwAllowed) {
                            "这个月没有收录发行的游戏"
                        } else {
                            "这个月只有限制级作品,已按设置隐藏"
                        },
                    )
                }

                else -> items(games, key = { it.gameId }) { game ->
                    // ============ 首次遇到限制级内容的告知（一次性）============
                    //
                    // 挂在**第一条**限制级作品之前，而不是列表最顶部：
                    // 让提示紧贴它所解释的内容，用户不需要在页面里去找
                    // "刚才那句说的是哪个东西"。
                    //
                    // `games.firstOrNull { it.restricted } == game` 保证只在
                    // 真正第一条上出现；列表重排/切换月份时会跟着换位置，
                    // 而 `alreadyShown` 用 rememberSaveable 记住"这次会话说过了"，
                    // 所以最多出现一次。
                    if (uiSettings.nsfwAllowed && game.restricted &&
                        games.firstOrNull { it.restricted }?.gameId == game.gameId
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
            }
        }

        // 悬浮顶栏

        // 月份 chip 行:吸在顶栏正下方
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = scrollTitleTopPadding())
                .height(Sp.filterBarHeight)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Sp.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Sp.base),
        ) {
            vm.months.forEach { month ->
                FilterChip(
                    label = month.toString(),
                    selected = month == vm.selected,
                    onClick = { vm.select(month) },
                )
            }
        }
    }
}
