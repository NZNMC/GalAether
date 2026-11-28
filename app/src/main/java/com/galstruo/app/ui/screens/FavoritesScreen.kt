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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.local.FavoriteGame
import com.galstruo.app.data.local.FavoriteStatus
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.FilterBar
import com.galstruo.app.ui.components.FilterChipSpec
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 收藏夹 —— 「想不想玩」的轻量标记。
 *
 * 与游戏库的分工:
 * - **收藏** = 还没开始,先存着("看到个不错的,以后再说");
 * - **库** = 已经在玩/玩过,记进度。
 *
 * 两者用同一个 gid,在详情页点收藏只进收藏夹,选一个游玩状态才进库 ——
 * 这样库不会被"顺手收藏"撑成垃圾场。
 */
@Composable
fun FavoritesScreen(
    onOpenGame: (GameItem) -> Unit,
    uiSettings: UiSettings,
) {
    val favorites by FavoriteStore.favorites.collectAsStateWithLifecycle()
    var filterStatus by remember { mutableStateOf(-1) }

    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }

    val shown = remember(favorites, filterStatus) {
        if (filterStatus < 0) favorites else favorites.filter { it.status == filterStatus }
    }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        if (favorites.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Favorite,
                title = "还没有收藏",
                subtitle = "在游戏详情页点右上角的心形图标,就会收藏到这里",
                modifier = Modifier.padding(top = scrollTitleTopPadding()),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = scrollTitleTopPadding() + Sp.filterBarHeight,
                    bottom = contentBottomInset(),
                ),
            ) {
                item(key = "title") {
                    ScrollTitle(title = "收藏", subtitle = " 部收藏")
                }
                items(shown, key = { it.gid }) { fav ->
                    FavoriteRow(
                        fav = fav,
                        useJp = uiSettings.showJapaneseNames,
                        onClick = { onOpenGame(fav.toGameItem()) },
                    )
                    RowDivider()
                }
            }
        }


        // 状态筛选条
        if (favorites.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = scrollTitleTopPadding())
                    .height(Sp.filterBarHeight),
            ) {
                FilterBar(
                    chipGroups = listOf(
                        listOf(FilterChipSpec("全部 ${favorites.size}", filterStatus < 0) {
                            filterStatus = -1
                        }) + listOf(
                            FavoriteStatus.WANT,
                            FavoriteStatus.PLAYING,
                            FavoriteStatus.DONE,
                        ).map { st ->
                            FilterChipSpec(
                                "${FavoriteStatus.label(st)} ${favorites.count { it.status == st }}",
                                filterStatus == st,
                            ) { filterStatus = st }
                        }
                    ),
                    sortLabel = "",
                    onSortClick = {},
                    onFilterClick = {},
                    activeFilterCount = 0,
                    stickyBackground = true,
                    showSortAndFilter = false,
                )
            }
        }
    }
}

/** 收藏行:与 GameListRow 同构(68dp),额外显示收藏状态与备注 */
@Composable
private fun FavoriteRow(
    fav: FavoriteGame,
    useJp: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.gutter + Sp.base),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = fav.coverUrl,
            contentDescription = fav.name,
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
                fav.name,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                buildList {
                    add(FavoriteStatus.label(fav.status))
                    fav.releaseDate?.take(4)?.let { add(it) }
                    fav.note.takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · "),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Sp.base))
        Icon(
            if (fav.status != FavoriteStatus.NONE) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = null,
            tint = if (fav.status != FavoriteStatus.NONE) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
            modifier = Modifier
                .padding(4.dp)
                .height(20.dp)
                .width(20.dp),
        )
    }
}

/** 收藏记录 → 列表条目 */
private fun FavoriteGame.toGameItem(): GameItem = GameItem(
    gid = gid,
    mainName = name,
    mainImg = coverUrl,
    releaseDate = releaseDate,
)
