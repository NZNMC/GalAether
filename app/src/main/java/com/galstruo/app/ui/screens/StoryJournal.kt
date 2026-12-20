package com.galstruo.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.StoryCheckpoint
import com.galstruo.app.data.library.withoutCheckpoint
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StoryJournal(
    game: LibraryEntry,
    games: List<LibraryEntry>,
    select: (Long) -> Unit,
    close: () -> Unit,
) = com.galstruo.app.ui.SizedPart("回坑手账") {
    val points = game.checkpoints.orEmpty()
    val current = points.firstOrNull()
    var tree by rememberSaveable(game.gid) { mutableStateOf(points.isNotEmpty()) }
    var hint by remember(game.gid,current?.id) { mutableStateOf(false) }
    val branches = remember(points) { branchRows(points.map {
        StoryNode(it.id,it.parent,it.route, listOfNotNull(
            it.slot.takeIf(String::isNotBlank)?.let { number -> "存档 $number" },
            if (it.ending) "结局" else "剧情节点").joinToString(" · "), it.created)
    }) }
    var picker by remember { mutableStateOf(false) }
    var edit by rememberSaveable(game.gid) { mutableStateOf<String?>(null) }
    var parent by rememberSaveable(game.gid) { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<StoryCheckpoint?>(null) }
    fun save(list: List<StoryCheckpoint>) {
        LibraryStore.find(game.gid)?.let { LibraryStore.upsert(it.copy(checkpoints = list)) }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            Modifier.fillMaxWidth().fillMaxHeight(0.88f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = com.galstruo.app.ui.components.contentBottomInset()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("回坑手账", style = MaterialTheme.typography.headlineMedium)
                TextButton(onClick = { picker = true }) {
                    Text(game.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("  换游戏  ▾")
                }
                if (current == null) {
                    Text("上次玩到哪里？记下游戏里的存档编号和选择。读档走另一条线时，从旧记录新建分支。",
                        style = MaterialTheme.typography.bodyLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { parent = current?.id; edit = "" }) {
                        Text(if (current == null) "记下第一个存档" else "接着记")
                    }
                    if (current != null) {
                        FilledTonalButton(onClick = { parent = null; edit = "" }) { Text("新路线") }
                    }
                }
                if (points.isNotEmpty()) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        FilterChip(selected = tree, onClick = { tree = !tree },
                            label = { Text(if (tree) "剧情树 · ${points.count { it.ending }} 个结局" else "查看剧情树") })
                        Spacer(Modifier.width(8.dp))
                        if (!current?.next.isNullOrBlank()) TextButton(onClick = { hint = !hint }) {
                            Text(if (hint) "收起" else "只看下一步")
                        }
                    }
                    if (hint) Text(current?.next.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty())
                    if (tree) Text("点节点切换手账进度，恢复游戏存档请用时光机。", style = MaterialTheme.typography.bodySmall)
                }
                if (!tree) Text("手账只记录线索，请在游戏里另行存档。", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (tree) item {
                Column {
                    branches.forEach { row ->
                        BranchRow(row,current?.id == row.node.id) {
                            val chosen = points.first { it.id == row.node.id }
                            save(listOf(chosen) + (points - chosen))
                            tree = false
                        }
                    }
                }
            }
            items(if (tree) emptyList() else points, key = { it.id }) { point ->
                val active = current == point
                val origin = points.find { it.id == point.parent }
                var reveal by remember { mutableStateOf(false) }
                var menu by remember { mutableStateOf(false) }
                Surface(shape = com.galstruo.app.ui.theme.Radius.continuous(24.dp), color = if (active)
                    MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val date = SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.CHINA).format(Date(point.created))
                        Text((if (active) "当前进度  ·  " else "") + date, style = MaterialTheme.typography.labelMedium)
                        Text(point.route, style = MaterialTheme.typography.titleLarge)
                        if (point.slot.isNotBlank() || point.ending) {
                            Text(listOfNotNull(point.slot.takeIf { it.isNotBlank() }?.let { "存档 $it" },
                                if (point.ending) "已达成结局" else null).joinToString("  ·  "),
                                style = MaterialTheme.typography.titleSmall)
                        }
                        if (origin != null) Text("分支来自 " + origin.route + "  " + origin.slot,
                            style = MaterialTheme.typography.bodySmall)
                        if (reveal) {
                            if (point.choice.isNotBlank()) Text("上次  " + point.choice)
                            if (point.next.isNotBlank()) Text("下次  " + point.next)
                        }
                        Row {
                            if (point.choice.isNotBlank() || point.next.isNotBlank()) {
                                TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "隐藏剧情" else "回顾剧情") }
                            }
                            TextButton(onClick = { parent = point.id; edit = "" }) { Text("开分支") }
                            Box {
                                TextButton(onClick = { menu = true }) { Text("更多") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    if (!active) DropdownMenuItem(text = { Text("设为当前进度") }, onClick = {
                                        menu = false
                                        save(listOf(point) + (points - point))
                                    })
                                    DropdownMenuItem(text = { Text("编辑") }, onClick = {
                                        menu = false
                                        parent = point.parent
                                        edit = point.id
                                    })
                                    DropdownMenuItem(text = { Text("删除记录") }, onClick = { menu = false; remove = point })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (picker) {
        var query by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picker = false }, title = { Text("选择游戏") }, text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("搜索游戏库") }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(games.filter { it.name.contains(query.trim(), true) }, key = { it.gid }) { entry ->
                        TextButton(onClick = { picker = false; select(entry.gid) }) { Text(entry.name) }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { picker = false }) { Text("关闭") } })
    }
    remove?.let { point ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("删除这条记录？") },
            text = { Text("后续分支会保留，游戏存档不受影响。") },
            confirmButton = { TextButton(onClick = { save(points.withoutCheckpoint(point.id)); remove = null }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("取消") } })
    }
    edit?.let { id ->
        val original = points.find { it.id == id }
        val from = points.find { it.id == parent }
        var route by rememberSaveable { mutableStateOf(original?.route ?: from?.route ?: game.route) }
        var slot by rememberSaveable { mutableStateOf(original?.slot.orEmpty()) }
        var choice by rememberSaveable { mutableStateOf(original?.choice.orEmpty()) }
        var next by rememberSaveable { mutableStateOf(original?.next.orEmpty()) }
        var ending by rememberSaveable { mutableStateOf(original?.ending ?: false) }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text(if (original != null) "编辑记录" else "记下进度") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    from?.let { Text("接续  " + it.route + "  " + it.slot) }
                    OutlinedTextField(route, { route = it.take(48) }, label = { Text("路线或章节") }, singleLine = true)
                    OutlinedTextField(slot, { slot = it.take(24) }, label = { Text("存档编号（选填）") }, singleLine = true)
                    OutlinedTextField(choice, { choice = it.take(1000) }, label = { Text("剧情与选择") }, maxLines = 5)
                    OutlinedTextField(next, { next = it.take(500) }, label = { Text("下次做什么") }, maxLines = 3)
                    FilterChip(selected = ending, onClick = { ending = !ending }, label = { Text(if (ending) "✓ 已达成结局" else "标为结局") })
                }
            }, confirmButton = {
                Button(enabled = route.isNotBlank(), onClick = {
                    val point = (original ?: StoryCheckpoint(parent = parent)).copy(route = route.trim(),
                        slot = slot.trim(), choice = choice.trim(), next = next.trim(), ending = ending)
                    save(if (original == null) listOf(point) + points else points.map { if (it.id == id) point else it })
                    edit = null
                }) { Text("保存") }
            }, dismissButton = { TextButton(onClick = { edit = null }) { Text("取消") } })
    }
}
