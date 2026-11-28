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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.galstruo.app.data.local.HistoryEntry
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.TopBarAction
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import java.util.Calendar

/**
 * 浏览历史:打开过的游戏自动记录(最多 50 条,按时间倒序)。
 *
 * 分组规则很简单:今天 / 昨天 / 更早。不做"这周/本月"这种细分 ——
 * 历史列表的用途是"找回刚才看的那部",不是数据分析。
 */
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpenGame: (Long) -> Unit,
) {
    val history by HistoryStore.history.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 56f
            else (listState.firstVisibleItemScrollOffset / 3f).coerceIn(0f, 56f)
        }
    }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        if (history.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.History,
                title = "还没有浏览记录",
                subtitle = "打开任意游戏详情页就会自动记在这里",
                modifier = Modifier.padding(top = overlayTopBarHeight()),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = overlayTopBarHeight() + Sp.base,
                    bottom = contentBottomInset(),
                ),
            ) {
                items(history, key = { it.gid }) { entry ->
                    HistoryRow(entry, onClick = { onOpenGame(entry.gid) })
                    RowDivider()
                }
            }
        }

        OverlayTopBar(
            title = "浏览历史",
            scrollOffset = collapse,
            showTitle = false,
            navigationIcon = {
                com.galstruo.app.ui.components.OverlayTopBarWithBackNav(onBack)
            },
            actions = {
                if (history.isNotEmpty()) {
                    TopBarAction(
                        icon = Icons.Rounded.DeleteSweep,
                        contentDescription = "清空历史",
                        onClick = { confirmClear = true },
                    )
                }
            },
        )
    }

    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空浏览历史?") },
            text = { Text("只清空浏览记录,收藏与游戏库里的进度不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    HistoryStore.clear()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

/** 历史行:与 GameListRow 同构(68dp),右侧显示相对时间 */
@Composable
private fun HistoryRow(entry: HistoryEntry, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .clip(Radius.chipShape)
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
                formatViewedTime(entry.viewedAt),
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** 相对时间:刚刚 / N 分钟前 / 今天 HH:mm / 昨天 HH:mm / M月d日 */
private fun formatViewedTime(ts: Long): String {
    if (ts <= 0) return ""
    val now = System.currentTimeMillis()
    val diff = now - ts
    if (diff < 60_000) return "刚刚"
    if (diff < 3_600_000) return "${diff / 60_000} 分钟前"

    val cal = Calendar.getInstance()
    val today = Calendar.getInstance()
    cal.timeInMillis = ts
    val sameYear = cal.get(Calendar.YEAR) == today.get(Calendar.YEAR)
    val hhmm = String.format(
        java.util.Locale.ROOT, "%02d:%02d",
        cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE),
    )
    val isSameDay = cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) &&
        sameYear
    if (isSameDay) return "今天 $hhmm"

    val yesterday = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val isYesterday = cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) &&
        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR)
    if (isYesterday) return "昨天 $hhmm"

    return if (sameYear) {
        "${cal.get(Calendar.MONTH) + 1} 月 ${cal.get(Calendar.DAY_OF_MONTH)} 日"
    } else {
        "${cal.get(Calendar.YEAR)}-${String.format(java.util.Locale.ROOT, "%02d", cal.get(Calendar.MONTH) + 1)}-${
            String.format(java.util.Locale.ROOT, "%02d", cal.get(Calendar.DAY_OF_MONTH))
        }"
    }
}

/** 历史记录 → 列表条目(供详情页跳转前的统一处理) */
internal fun HistoryEntry.toGameItem(): GameItem = GameItem(
    gid = gid,
    mainName = name,
    mainImg = coverUrl,
)
