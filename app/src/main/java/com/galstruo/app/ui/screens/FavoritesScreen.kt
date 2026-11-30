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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton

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
    // 长按后要编辑哪个收藏（null = 没弹表）
    var actionTarget by remember { mutableStateOf<FavoriteGame?>(null) }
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
                        // ============================================================
                        // 长按打开操作表
                        // ============================================================
                        //
                        // ## 补的是什么缺口
                        // `FavoriteStore.update(gid, status, note)` 和
                        // `FavoriteStore.remove(gid)` 一直存在，但**零调用** ——
                        // 收藏页能按状态筛选、能显示备注，却没有任何 UI
                        // 去**设置**它们。用户实际上：
                        // - 设不了收藏状态（「想看 / 在看 / 看完」只有筛选没有设置）
                        // - 写不了备注（备注栏永远空）
                        // - 取消不了收藏（只能去详情页再点心形）
                        //
                        // 这是移植/迭代过程中遗留下来的功能缺口，
                        // 不是 bug —— 代码是好的，只是没有入口。
                        //
                        // ## 为什么用长按
                        // 单击已经用来「打开详情」了（用户最常做的事）。
                        // 用长按打开菜单不占用额外视觉空间，也不打断单击路径。
                        // 详情页的「我的记录」已经是显式 UI，这里补的是
                        // **从收藏页快速管理**的能力。
                        onLongClick = { actionTarget = fav },
                    )
                    RowDivider()
                }
            }
        }


        // ============================================================
        // 长按操作表：设置状态 / 写备注 / 取消收藏
        // ============================================================
        actionTarget?.let { target ->
            FavoriteEditDialog(
                fav = target,
                onDismiss = { actionTarget = null },
                onSave = { status, note ->
                    FavoriteStore.update(target.gid, status, note)
                    actionTarget = null
                },
                onRemove = {
                    FavoriteStore.remove(target.gid)
                    actionTarget = null
                },
            )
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
    /** 长按：打开状态/备注编辑表 */
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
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

/**
 * 收藏编辑弹窗。
 *
 * ## 为什么补这个
 * `FavoriteStore.update(gid, status, note)` 和 `remove(gid)` 一直存在
 * 但**零调用** —— 收藏页能筛选状态、能显示备注，却没有设置入口。
 * 用户实际上无法设置收藏状态、写备注、或从收藏页取消收藏。
 *
 * ## 为什么用 AlertDialog 而不是 BottomSheet
 * 这个操作只有三项（状态 / 备注 / 取消收藏），用 Dialog 更轻，
 * 不需要用户理解"从底部滑上来的面板"这层隐喻。
 * 而且它是**编辑**语义（改完点保存），不是**选择**语义。
 */
@Composable
private fun FavoriteEditDialog(
    fav: FavoriteGame,
    onDismiss: () -> Unit,
    onSave: (status: Int, note: String) -> Unit,
    onRemove: () -> Unit,
) {
    var status by remember(fav.gid) { mutableStateOf(fav.status) }
    var note by remember(fav.gid) { mutableStateOf(fav.note) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                fav.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                Text(
                    "收藏状态",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Sp.base))
                // 四个状态用可换行的 FlowRow 排，小屏也不会挤
                Row(horizontalArrangement = Arrangement.spacedBy(Sp.base)) {
                    listOf(
                        FavoriteStatus.WANT,
                        FavoriteStatus.PLAYING,
                        FavoriteStatus.DONE,
                    ).forEach { st ->
                        val selected = status == st
                        TextButton(
                            onClick = { status = st },
                            modifier = Modifier
                                .clip(Radius.chipShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    } else {
                                        androidx.compose.ui.graphics.Color.Transparent
                                    }
                                ),
                        ) {
                            Text(
                                FavoriteStatus.label(st),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Sp.item))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    label = { Text("备注", style = MaterialTheme.typography.labelMedium) },
                    placeholder = {
                        Text(
                            "为什么收藏它？（选填）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = Radius.chipShape,
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(status, note) }) { Text("保存") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) {
                    Text("取消收藏", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}