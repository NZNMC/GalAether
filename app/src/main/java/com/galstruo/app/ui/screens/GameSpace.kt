package com.galstruo.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.library.*
import com.galstruo.app.data.sync.WebDavSync
import com.galstruo.app.engine.GameCheck
import com.galstruo.app.engine.DialoguePack
import com.galstruo.app.engine.TranslationService
import com.galstruo.app.data.archive.ExtractManager
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadRecord
import com.galstruo.app.ui.components.PreferenceCard
import com.galstruo.app.ui.kit.SlidingTabs
import com.galstruo.app.ui.theme.Radius
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.*

private fun storageSize(bytes: Long) = if (bytes < 1048576) "${(bytes + 1023) / 1024} KB" else "%.1f MB".format(bytes / 1048576.0)
private data class VaultAction(val title: String, val body: String, val perform: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameSpace(game: LibraryEntry, settings: UiSettings, journal: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    val date = remember { SimpleDateFormat("MM.dd  HH:mm", Locale.CHINA) }
    var vault by remember(game.localPath) { mutableStateOf<SaveVault?>(null) }
    var info by remember { mutableStateOf<SaveInventory?>(null) }
    var list by remember { mutableStateOf(emptyList<Moment>()) }
    var head by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var legacy by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf(emptyList<String>()) }
    var confirm by remember { mutableStateOf<VaultAction?>(null) }
    var translating by remember { mutableStateOf<Job?>(null) }
    var pending by remember { mutableStateOf<List<String>?>(null) }
    var service by remember { mutableStateOf<com.galstruo.app.engine.TranslationProfile?>(null) }
    var archives by remember { mutableStateOf(emptyList<DownloadRecord>()) }
    var version by remember { mutableIntStateOf(0) }
    val titles = listOf("时光机", "分支", "接力", "文件")
    fun runTask(task: suspend (SaveVault) -> String) {
        if (busy) return
        busy = true
        notice = ""
        scope.launch {
            try {
                notice = withContext(Dispatchers.IO) {
                    task(vault ?: SaveVault.forGame(context,game.saveRoot().path))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = if (e is java.io.IOException) "操作未完成，请检查文件权限、空间或网络" else
                    e.message?.takeIf { it.any { ch -> ch.code in 0x4e00..0x9fff } }?.take(100) ?: "操作失败，请检查存档和游戏目录"
            } finally {
                version++
                busy = false
            }
        }
    }
    fun restore(m: Moment) {
        confirm = VaultAction("恢复这个时刻？", "请先退出游戏。将备份已有进度，再覆盖快照中的同名文件。其他存档槽会保留。请勿恢复来源不明或版本不符的存档。") {
            runTask { it.restore(m.id); "已恢复，请进入游戏读档" }
        }
    }
    fun cloud(id: String?) {
        confirm = VaultAction(if (id != null) "上传接力存档" else "接收接力存档",
            if (id != null) "向你配置的 WebDAV 上传此快照，将覆盖同名游戏的云端进度。只上传存档包，不含截图。"
            else "只接收自己信任的存档。下载后可在时光机查看，确认版本一致后再恢复。") {
            runTask { v ->
                WebDavSync.relay(settings, v.relayKey(), v, id)
                if (id != null && WebDavSync.enabled(context,v)) {
                    WebDavSync.setAutomatic(context,settings,v,true)
                    "已手动上传，下次启动会重新核对两端进度"
                } else if (id != null) "已上传接力存档" else "已接收，请在时光机查看"
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) selected?.let { id ->
            runTask { v ->
                v.outgoing(id).inputStream().use { input ->
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { input.copyTo(it) }
                }
                "已导出存档包"
            }
        }
    }
    val receive = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask { v ->
            checkNotNull(context.contentResolver.openInputStream(uri)).use { v.receive(it) }
            "已导入时光机，原有进度未改变"
        }
    }
    LaunchedEffect(game.localPath, version) {
        try {
            val v = withContext(Dispatchers.IO) { SaveVault.forGame(context,game.saveRoot().path) }
            vault = v
            withContext(Dispatchers.IO) { if (!v.inUse()) v.finishPending() }
            list = withContext(Dispatchers.IO) { v.moments() }
            head = withContext(Dispatchers.IO) { v.current() }
            info = withContext(Dispatchers.IO) { v.inspect() }
        } catch (e: CancellationException) { throw e }
        catch (_: UnassignedSave) { legacy = true }
        catch (e: Exception) { if (notice.isBlank()) notice = e.message?.take(90) ?: "无法读取存档" }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy) close() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.91f).padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("游戏空间", style = MaterialTheme.typography.headlineSmall)
                    Text(game.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = c.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                FilledTonalButton(onClick = journal, enabled = !busy) { Text("剧情树") }
            }
            Spacer(Modifier.height(16.dp))
            SlidingTabs(titles.size, page, { page = it }, Modifier.fillMaxWidth().height(46.dp)) { index, _ ->
                Text(titles[index], style = MaterialTheme.typography.labelLarge)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
            if (notice.isNotBlank()) Text(notice, Modifier.padding(top = 10.dp), color = c.primary,
                style = MaterialTheme.typography.bodyMedium)
            if (translating != null) TextButton(onClick = { translating?.cancel() }) { Text("暂停翻译") }
            key(page) {
                LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = com.galstruo.app.ui.components.contentBottomInset())) {
                    when (page) {
                        0 -> {
                            item {
                                Surface(color = c.primaryContainer, shape = Radius.continuous(26.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(when (info?.count) {
                                            null -> "正在检查存档"
                                            0 -> "等待首次存档"
                                            else -> "${info?.count} 个文件  ·  ${storageSize(info?.bytes ?: 0)}"
                                        }, style = MaterialTheme.typography.titleLarge)
                                        Text(if (info?.count == 0) "请先在游戏内保存。部分引擎或自定义存档位置暂不支持。"
                                            else "退出游戏后自动备份变更，保留最近 6 次。手动快照单独保留。",
                                            style = MaterialTheme.typography.bodyMedium)
                                        Button(enabled = !busy && (info?.count ?: 0) > 0, onClick = { editing = true }) {
                                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                            Text("保存此刻")
                                        }
                                    }
                                }
                            }
                            items(list, key = { it.id }) { m ->
                                var more by remember { mutableStateOf(false) }
                                val parent = list.find { it.id == m.parent }
                                val picture = vault?.picture(m.id)
                                PreferenceCard {
                                    if (picture != null && picture.isFile) AsyncImage(picture, "快照画面",
                                        Modifier.fillMaxWidth().heightIn(max = 168.dp), contentScale = ContentScale.Crop)
                                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text((if (head == m.id) "当前 · " else "") + m.title,
                                                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text(date.format(Date(m.created)) + "  ·  " + storageSize(m.size),
                                                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                                            if (parent != null) Text("↳ " + parent.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall, color = c.primary)
                                        }
                                        TextButton(enabled = !busy, onClick = {
                                            restore(m)
                                        }) { Text("恢复") }
                                        Box {
                                            IconButton(enabled = !busy, onClick = { more = true }) { Icon(Icons.Rounded.MoreVert,"快照操作") }
                                            DropdownMenu(more,{ more = false }) {
                                                DropdownMenuItem(text = { Text("导出到文件") }, onClick = {
                                                    more = false
                                                    selected = m.id
                                                    export.launch("GalAether-${m.created}.zip")
                                                })
                                                DropdownMenuItem(text = { Text("上传到 WebDAV") }, onClick = { more = false; cloud(m.id) })
                                                DropdownMenuItem(text = { Text("删除快照",color = c.error) }, onClick = {
                                                    more = false
                                                    confirm = VaultAction("删除这份快照？","仅删除所选备份，不会修改游戏存档。") {
                                                        runTask { it.remove(m.id); "已删除快照" }
                                                    }
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        1 -> item {
                            Text("存档分支", style = MaterialTheme.typography.titleMedium)
                            Text(if (list.isEmpty()) "先保存一个时刻。读回旧快照后，新的存档会从那里分支。"
                                else "点节点恢复存档。新快照会接在当前节点下。",
                                Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant)
                            val branches = remember(list) { branchRows(list.map {
                                StoryNode(it.id,it.parent,it.title,date.format(Date(it.created)),it.created)
                            }) }
                            branches.forEach { row ->
                                BranchRow(row,row.node.id == head) {
                                    if (!busy) restore(list.first { it.id == row.node.id })
                                }
                            }
                        }
                        2 -> item {
                            PreferenceCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("在另一台设备继续",style = MaterialTheme.typography.titleMedium)
                                    val auto = remember(vault,version) { vault?.let { WebDavSync.enabled(context,it) } == true }
                                    Row(Modifier.fillMaxWidth(),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text("自动接力",Modifier.weight(1f))
                                        Switch(checked = auto,enabled = !busy && vault != null,onCheckedChange = { enable ->
                                            if (!enable) runTask { WebDavSync.setAutomatic(context,settings,it,false); "已关闭自动接力" }
                                            else confirm = VaultAction("为这款游戏开启自动接力？",
                                                "启动前接收 WebDAV 存档，退出后上传进度。仅使用自己信任的云盘。两边都改过时保留两个版本，手动恢复云端进度后再同步。") {
                                                runTask {
                                                    check(settings.webdavEnabled) { "请先在我的页面开启 WebDAV 同步" }
                                                    WebDavSync.setAutomatic(context,settings,it,true)
                                                    WebDavSync.exchange(context,settings,it,false) ?: "已开启自动接力"
                                                }
                                            }
                                        })
                                    }
                                    Text("两边使用相同游戏版本和文件夹名。点快照右侧的 ⋮ 导出或上传，在新设备接收后再恢复。",
                                        style = MaterialTheme.typography.bodyMedium,color = c.onSurfaceVariant)
                                    Button(enabled = !busy,onClick = { receive.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed")) }) { Text("导入存档包") }
                                    FilledTonalButton(enabled = !busy,onClick = { cloud(null) }) { Text("从 WebDAV 接收") }
                                    Text("只导入自己信任的存档。卸载应用前请先导出。",style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        else -> item {
                            PreferenceCard {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("离线汉化",style = MaterialTheme.typography.titleMedium)
                                    Text("预先翻译 RPG Maker MV/MZ 或 Tyrano 的普通对白，游玩时打开本机嵌字。", style = MaterialTheme.typography.bodySmall)
                                    FilledTonalButton(enabled = !busy, onClick = {
                                        runTask { v ->
                                            check(!v.inUse()) { "请先退出游戏" }
                                            val unprocessed = DialoguePack.pending(context, File(requireNotNull(game.localPath)))
                                            if (unprocessed.isEmpty()) "没有待翻译的明文对白，可能已翻译或格式不支持"
                                            else {
                                                val profile = TranslationService.load(context)
                                                check(profile.text.isNotBlank()) { "请先在 AI 翻译中心选择文本模型" }
                                                withContext(Dispatchers.Main) { pending = unprocessed; service = profile }
                                                "找到 ${unprocessed.size} 段待翻译对白"
                                            }
                                        }
                                    }) { Text("扫描游戏对白") }
                                    HorizontalDivider()
                                    Text("存档位置",style = MaterialTheme.typography.titleMedium)
                                    Text(info?.locations?.joinToString("\n")?.ifBlank { "未发现支持的存档" } ?: "暂无结果",
                                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                                    FilledTonalButton(enabled = !busy, onClick = {
                                        runTask {
                                            val result = GameCheck.files(File(game.localPath!!))
                                            val prepared = ExtractManager.preparedArchives(context, game)
                                            withContext(Dispatchers.Main) { report = result; archives = prepared }
                                            "检查完成，未修改任何文件"
                                        }
                                    }) { Text("检查分卷、补丁与重复文件") }
                                    if (archives.isNotEmpty()) {
                                        val bytes = archives.sumOf { it.fileSize }
                                        OutlinedButton(enabled = !busy, onClick = {
                                            val chosen = archives
                                            confirm = VaultAction("删除已解压的原始包？",
                                                chosen.joinToString("\n") { it.fileName } + "\n只删除以上下载文件，保留游戏目录和存档。") {
                                                runTask { v ->
                                                    check(!v.inUse()) { "请先退出游戏" }
                                                    val n = ExtractManager.cleanPrepared(context, game, chosen)
                                                    val remaining = ExtractManager.preparedArchives(context, game)
                                                    withContext(Dispatchers.Main) { archives = remaining }
                                                    "已清理 $n 个文件"
                                                }
                                            }
                                        }) { Text("清理原始包 · ${storageSize(bytes)}") }
                                    }
                                    report.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { source ->
        val profile = service ?: return@let
        val root = File(requireNotNull(game.localPath))
        var size by remember(source) { mutableIntStateOf(40) }
        val batch = source.take(size)
        fun hide() { pending = null; service = null }
        AlertDialog(onDismissRequest = { hide() },
            title = { Text("确认翻译范围") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("将发送 ${batch.size} 段到 ${profile.endpoint().host} · ${profile.text}，最多 ${(batch.size+3)/4} 次请求，可能计费。请仅处理有权翻译的内容。")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(40,200,400).forEach { n ->
                            FilterChip(selected = size == n, onClick = { size = n },label = { Text("$n 段") })
                        }
                    }
                    Text("以下为发送的原文，可能包含剧透。",style = MaterialTheme.typography.labelMedium)
                    Text(batch.joinToString("\n"),style = MaterialTheme.typography.bodySmall)
                }
            },
            dismissButton = { TextButton(onClick = { hide() }) { Text("取消") } },
            confirmButton = { Button(onClick = {
                hide()
                busy = true
                notice = "正在翻译…"
                translating = scope.launch {
                    var done = 0
                    try {
                        withContext(Dispatchers.IO) {
                            DialoguePack.generate(context, root, batch, profile) { count ->
                                done = count
                                scope.launch { if (busy) notice = "已翻译 $count / ${batch.size}" }
                            }
                        }
                        notice = "已保存 $done 段。打开本机嵌字即可离线使用"
                    } catch (e: CancellationException) {
                        notice = "已暂停，保存了 $done 段。再次扫描可继续"
                        throw e
                    } catch (_: Exception) {
                        notice = "已保存 $done 段，请检查模型或网络，再次扫描可继续"
                    } finally { translating = null; busy = false }
                }
            }) { Text("发送并翻译") } })
    }
    if (legacy) {
        fun resolve(adopt: Boolean) {
            legacy = false
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        com.galstruo.app.engine.EngineLauncherLite.scopedName(context,game.saveRoot().canonicalPath,adopt)
                    }
                    version++
                } catch (_: Exception) { notice = "分配失败，请重新打开游戏空间" }
            }
        }
        AlertDialog(onDismissRequest = close,title = { Text("同名旧存档属于这款游戏吗？") },
            text = { Text("${game.name}\n${game.localPath}\n\n确认后才会沿用旧存档。若属于其他游戏，请新建独立存档，原文件会保留。") },
            confirmButton = { Button(onClick = { resolve(true) }) { Text("沿用旧存档") } },
            dismissButton = { TextButton(onClick = { resolve(false) }) { Text("新建独立存档") } })
    }
    if (editing) {
        var title by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("保存此刻") },
            text = { OutlinedTextField(title, { title = it.take(50) }, singleLine = true,
                label = { Text("路线或选择（选填）") }) },
            confirmButton = { Button(onClick = {
                editing = false
                val label = title.trim().ifBlank { "手动快照" }
                runTask { v -> checkNotNull(v.capture(label)) { "没有识别到存档" }; "已保存快照" }
            }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
    }
    confirm?.let { request ->
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(request.title) }, text = { Text(request.body) },
            confirmButton = { Button(onClick = { confirm = null; request.perform() }) { Text("确定") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } })
    }
}
