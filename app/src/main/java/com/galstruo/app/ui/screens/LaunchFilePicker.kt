package com.galstruo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import com.galstruo.app.ui.theme.AppText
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
internal fun LaunchFilePicker(game: LibraryEntry, xp3: Boolean, onTry: ((String) -> Unit)? = null, onDismiss: () -> Unit) {
    val root = game.localPath ?: return
    val extension = if (xp3) "xp3" else "exe"
    val currentChoice = if (xp3) game.krXp3 else game.pcExe
    var folder by rememberSaveable(root, xp3) { mutableStateOf(currentChoice?.substringBeforeLast('/', "").orEmpty()) }
    var selected by rememberSaveable(root, xp3) { mutableStateOf(currentChoice) }
    val automatic by produceState<String?>(null, root, xp3) {
        value = withContext(Dispatchers.IO) {
            val base = File(root)
            val pick = if (xp3) GameScanner.pickKrEntry(base) else GameScanner.pickPcExe(base)
            pick?.takeUnless { it == base }?.relativeTo(base)?.path
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = Radius.continuous(28.dp),
        title = { Text(if (xp3) "选择启动 XP3" else "选择启动 EXE", style = AppText.section) },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth().selectable(selected == null, role = Role.RadioButton) {
                        selected = null
                    }.heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected == null, onClick = null, modifier = Modifier.size(24.dp))
                    Text("自动选择", Modifier.padding(start = 12.dp), style = AppText.body)
                    automatic?.let {
                        Text(it, Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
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
                                    if (!directory && !(file.isFile && file.extension.equals(extension, true))) return@mapNotNull null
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
                            Text(if (entries == null) "正在查找…" else "没有可选的 .$extension 文件或文件夹",
                                modifier = Modifier.padding(vertical = 18.dp))
                        }
                        items(entries.orEmpty(), key = { it.first }) { (name, directory) ->
                            val relative = if (folder.isEmpty()) name else "$folder/$name"
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).then(
                                    if (directory) Modifier.clickable { folder = relative }
                                    else Modifier.selectable(relative == selected, role = Role.RadioButton) { selected = relative }
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (directory) Icon(Icons.Rounded.FolderOpen, "文件夹",
                                    Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                                else RadioButton(selected = relative == selected, onClick = null, modifier = Modifier.size(24.dp))
                                Text(name,
                                    Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                                    style = AppText.body)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val trialFile = selected ?: automatic?.takeIf { it.endsWith(".$extension",true) }
            TextButton(enabled = if (onTry != null) trialFile != null else selected != currentChoice || selected != null, onClick = {
                if (onTry != null) trialFile?.let(onTry)
                else if (xp3) LibraryStore.setKrXp3(game.gid, selected)
                else LibraryStore.setPcExe(game.gid, selected)
                onDismiss()
            }) { Text(if (onTry != null) "试运行" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
