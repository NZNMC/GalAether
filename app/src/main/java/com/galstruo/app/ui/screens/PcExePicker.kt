package com.galstruo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.engine.GameScanner
import com.galstruo.app.ui.theme.Radius
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PcExePicker(game: LibraryEntry, onDismiss: () -> Unit) {
    val root = game.localPath ?: return
    var folder by rememberSaveable(root) { mutableStateOf("") }
    var selected by rememberSaveable(root) { mutableStateOf(game.pcExe) }
    val automatic by produceState<String?>(null, root) {
        value = withContext(Dispatchers.IO) {
            val base = File(root)
            GameScanner.pickPcExe(base)?.relativeTo(base)?.path
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = Radius.continuous(28.dp),
        title = { Text("选择启动程序") },
        text = {
            Column {
                Text(
                    selected?.let { "电脑模式 · $it" } ?: automatic?.let { "自动选择 · $it" } ?: "请指定游戏主程序",
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { selected = null }, enabled = selected != null) {
                    Text("恢复自动选择")
                }
                HorizontalDivider()
                key(folder) {
                    val entries by produceState<List<Pair<String, Boolean>>?>(null, root, folder) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                val base = File(root).canonicalFile
                                val current = File(base, folder).canonicalFile
                                if (!current.toPath().startsWith(base.toPath())) return@runCatching emptyList()
                                current.listFiles().orEmpty().mapNotNull { file ->
                                    val directory = file.isDirectory
                                    if (!directory && !(file.isFile && file.extension.equals("exe", true))) return@mapNotNull null
                                    if (!file.canRead() || file.canonicalFile != file) return@mapNotNull null
                                    file.name to directory
                                }.sortedWith(compareBy({ it.second }, { it.first.lowercase() }))
                            }.getOrDefault(emptyList())
                        }
                    }
                    if (folder.isNotEmpty()) {
                        TextButton(onClick = { folder = folder.substringBeforeLast('/', "") }) {
                            Text("上一级  ·  $folder", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        if (entries.isNullOrEmpty()) item {
                            Text(if (entries == null) "正在查找…" else "这里没有可选的程序或文件夹",
                                modifier = Modifier.padding(vertical = 18.dp))
                        }
                        items(entries.orEmpty(), key = { it.first }) { (name, directory) ->
                            val relative = if (folder.isEmpty()) name else "$folder/$name"
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    if (directory) folder = relative else selected = relative
                                }.heightIn(min = 52.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (directory) Icon(Icons.Rounded.FolderOpen, "文件夹",
                                    Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                                else RadioButton(selected = relative == selected, onClick = null, modifier = Modifier.size(24.dp))
                                Text(if (automatic == relative) "$name  ·  推荐" else name,
                                    Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                                    style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                LibraryStore.setPcExe(game.gid, selected)
                onDismiss()
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
