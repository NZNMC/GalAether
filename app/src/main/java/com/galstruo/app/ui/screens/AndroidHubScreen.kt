package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import com.galstruo.app.ui.components.ActionPill
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.home.AndroidRelease
import com.galstruo.app.data.home.AndroidReleases
import com.galstruo.app.ui.components.panelColor
import com.galstruo.app.ui.kit.contentWidthLimit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AndroidEntrances(onOpen: (Boolean) -> Unit) = com.galstruo.app.ui.SizedPart("安卓入口") {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Portal(false, "安卓游戏", Icons.Rounded.Android, onOpen)
        Portal(true, "移植资讯", Icons.Rounded.Newspaper, onOpen)
    }
}

@Composable
private fun RowScope.Portal(news: Boolean, title: String, icon: ImageVector, onOpen: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = { onOpen(news) }, modifier = Modifier.weight(1f),
        shape = com.galstruo.app.ui.theme.Radius.continuous(22.dp),
        color = if (news) colors.tertiaryContainer else colors.primaryContainer,
        contentColor = if (news) colors.onTertiaryContainer else colors.onPrimaryContainer) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(23.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AndroidHubScreen(startNews: Boolean, onBack: () -> Unit, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    var news by rememberSaveable { mutableStateOf(startNews) }
    var query by rememberSaveable { mutableStateOf("") }
    var chinese by rememberSaveable { mutableStateOf(false) }
    var entries by remember { mutableStateOf(emptyList<AndroidRelease>()) }
    var page by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    suspend fun load(next: Int, refresh: Boolean) {
        if (busy) return
        busy = true
        error = false
        try {
            val (list, hasMore) = AndroidReleases.fetch(context.cacheDir, next, refresh)
            entries = (if (next == 1) list else entries + list).distinctBy { it.id }
            page = next
            more = hasMore
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
            if (entries.isEmpty()) entries = AndroidReleases.cached(context.cacheDir)
        } finally {
            busy = false
        }
    }
    LaunchedEffect(Unit) { load(1, false) }
    val shown = remember(news, query, chinese, entries) {
        val all = AndroidReleases.featured + entries
        val group = if (news) all.filter { it.date.isNotEmpty() }.sortedByDescending { it.date }
            else all.filterNot { it.newsOnly }
        group.filter { item ->
            (news || !chinese || item.chinese) && listOf(item.title, item.alias, item.label).any {
                it.contains(query.trim(), ignoreCase = true)
            }
        }.distinctBy { if (news) it.id else it.title.lowercase() }
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(colors.surfaceContainerLowest).statusBarsPadding().imePadding()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(310.dp), state = grid,
            modifier = Modifier.fillMaxSize().contentWidthLimit(1120.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = com.galstruo.app.ui.components.contentBottomInset()),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                com.galstruo.app.ui.kit.ScrollTitle(
                    title = if (news) "移植资讯" else "安卓游戏",
                    onBack = onBack,
                    actions = {
                        IconButton(enabled = !busy, onClick = { scope.launch { load(1, true) } }) {
                            Icon(Icons.Rounded.Refresh, "刷新发行记录")
                        }
                    },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (news) "按发行日期排列，含再版" else "已发行 · 原生安卓",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                    ActionPill(onClick = {
                        news = !news
                        query = ""
                        scope.launch { grid.scrollToItem(0) }
                    }) { Text(if (news) "安卓游戏" else "移植资讯") }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    OutlinedTextField(value = query, onValueChange = { query = it.take(100) }, singleLine = true,
                        shape = com.galstruo.app.ui.theme.Radius.continuous(28.dp), modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        placeholder = { Text("筛选已加载的作品") },
                        trailingIcon = if (query.isEmpty()) null else { { IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, "清空")
                        } } })
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (news) "最新动态 · ${shown.size}" else "可玩作品 · ${shown.size}",
                            style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        if (!news) FilterChip(selected = chinese, onClick = { chinese = !chinese },
                            label = { Text("支持中文") }, leadingIcon = if (!chinese) null else { {
                                Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                            } })
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (error) Text("发行记录未更新，已保留本地内容。",
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    if (shown.isEmpty() && !busy) Text("当前列表没有匹配的作品，可更换关键词或取消筛选。")
                }
            }
            itemsIndexed(shown, key = { _, entry -> entry.id }) { i, entry ->
                ReleaseCard(entry, news, i, onSearch)
            }
            if (more) item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton(enabled = !busy, onClick = { scope.launch { load(page + 1, true) } }) {
                    Text(if (busy) "加载中…" else "加载更早的发行记录")
                }
            }
        }
    }
}

@Composable
private fun ReleaseCard(item: AndroidRelease, news: Boolean, index: Int, onSearch: (String) -> Unit) = com.galstruo.app.ui.SizedPart("发行卡片") {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val accent = when (index % 3) {
        0 -> colors.primaryContainer
        1 -> colors.tertiaryContainer
        else -> colors.secondaryContainer
    }
    Card(shape = com.galstruo.app.ui.theme.Radius.continuous(22.dp), colors = CardDefaults.cardColors(containerColor = panelColor)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = if (index % 2 == 0) CircleShape else com.galstruo.app.ui.theme.Radius.continuous(14.dp), color = accent) {
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        Icon(when {
                            news && !item.fromCatalog -> Icons.Rounded.Campaign
                            news -> Icons.Rounded.Event
                            item.source == "Google Play" -> Icons.Rounded.Shop
                            else -> Icons.Rounded.SportsEsports
                        }, null)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val byline = if (news) item.date + " · " + item.source else item.alias.takeUnless {
                        it.isBlank() || it.equals(item.title, true)
                    } ?: item.source
                    Text(byline, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(if (news && item.fromCatalog) "安卓正式版发行 · ${item.label}" else item.label,
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { onSearch(item.title) }) { Text("站内搜索") }
                FilledTonalButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                        .onFailure { Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show() }
                }) {
                    Text(if (item.source == "Google Play") "Google Play" else if (item.source == "VNDB") "发行页" else "开发者公告")
                }
            }
        }
    }
}
