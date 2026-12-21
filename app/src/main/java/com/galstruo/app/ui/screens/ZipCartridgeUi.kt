package com.galstruo.app.ui.screens

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.core.rpgmaker.ZipCartridge
import com.galstruo.app.data.library.SaveVault
import com.galstruo.app.engine.EngineLauncherLite
import com.galstruo.app.engine.EngineType
import com.galstruo.app.engine.GameCompatibility
import com.galstruo.app.engine.LaunchPlan
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.ui.components.launchGameFromUi
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val zipTypes = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

@Composable
internal fun rememberCartridgePicker(): () -> Unit {
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) source = it.toString()
    }
    source?.let { CartridgeDialog(it) { source = null } }
    return { picker.launch(zipTypes) }
}

@Composable
internal fun CartridgeDialog(source: String, dismiss: () -> Unit) = key(source) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var games by remember { mutableStateOf(emptyList<ZipCartridge.Game>()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var patch by rememberSaveable { mutableStateOf<String?>(null) }
    var patchId by remember { mutableStateOf<String?>(null) }
    var matched by remember { mutableIntStateOf(0) }
    var inspecting by remember { mutableStateOf(true) }
    var starting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val game = games.find { it.id == selected }
    val local = game?.kind == ZipCartridge.Kind.LOCAL
    var prepared by remember(game, patch) { mutableStateOf<File?>(null) }
    var options by remember(game, patch) { mutableStateOf(emptyList<LaunchPlan>()) }
    var progress by remember { mutableIntStateOf(0) }
    var bytes by remember(game, patch) { mutableLongStateOf(game?.bytes ?: 0L) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) {
            patchId = null
            patch = it.toString()
        }
    }

    LaunchedEffect(source) {
        try {
            games = withContext(Dispatchers.IO) { ZipCartridge.inspect(context, source) }
            if (selected == null) selected = games.singleOrNull()?.id
            if (selected != null && games.none { it.id == selected }) {
                selected = null
                patch = null
                error = "游戏包已变更，请重新选择"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? IllegalArgumentException)?.message ?: "无法读取，请选择保存在本机的完整 ZIP，或先解压。"
        } finally {
            inspecting = false
        }
    }
    LaunchedEffect(game, patch) {
        val item = game ?: return@LaunchedEffect
        val layer = patch ?: return@LaunchedEffect
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                ZipCartridge.mount(context, source, item.id, layer).use { Triple(it.patchCount, it.patchId, it.expandedSize) }
            }
            bytes = result.third
            matched = result.first
            patchId = result.second
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = (e as? IllegalArgumentException)?.message ?: "补丁读取失败，请换一个本地 ZIP"
        }
    }
    val checking = patch != null && patchId == null && error == null
    AlertDialog(
        onDismissRequest = { if (local || !starting) dismiss() },
        title = { Text("ZIP 卡带") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (local && starting) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("正在准备游戏 · $progress%")
                } else if (inspecting || checking || starting) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (game == null && games.isNotEmpty()) {
                    Text("选择要玩的游戏")
                    games.forEach { item ->
                        FilledTonalButton(onClick = { selected = item.id; error = null }, modifier = Modifier.fillMaxWidth()) {
                            val label = if (games.count { it.title == item.title } > 1) item.folder.trimEnd('/') else item.title
                            Text("$label · ${item.kind.label}")
                        }
                    }
                }
                if (game != null) {
                    Text(game.title, style = MaterialTheme.typography.titleMedium)
                    val size = Formatter.formatShortFileSize(context, bytes)
                    if (local) {
                        Text(if (prepared == null) "此游戏需要真实文件。首次准备将展开 $size 到应用内，下次直接复用。" else "已准备 · $size")
                    } else {
                        Text("${game.kind.label} · ${game.files} 个文件 · 免展开 $size")
                    }
                    if (games.size > 1) {
                        TextButton(enabled = !starting, onClick = {
                            selected = null; patch = null; patchId = null; error = null
                        }) { Text("换一款游戏") }
                    }
                    if (patch == null) {
                        OutlinedButton(enabled = !starting, onClick = { picker.launch(zipTypes) }) {
                            Text("添加临时补丁 ZIP")
                        }
                    } else {
                        if (patchId != null) Text("本次替换 $matched 项。补丁单独存档，再次加载同一补丁可继续。")
                        TextButton(enabled = !starting, onClick = { patch = null; patchId = null; error = null }) {
                            Text("移除补丁")
                        }
                    }
                    val ready = prepared
                    if (ready != null) {
                        options.forEach { plan ->
                            FilledTonalButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    launchGameFromUi(context, ready.path, forceMode = plan.mode, entry = null,
                                        preparedExe = plan.file.takeIf { plan.engine == EngineType.PC },
                                        preparedXp3 = plan.file.takeIf { plan.engine == EngineType.KIRIKIRI })
                                    dismiss()
                                }
                            ) {
                                Text(if (plan.engine == EngineType.PC) "电脑模式 · ${plan.file}" else "启动 · ${plan.engine.displayName}")
                            }
                        }
                    }
                    Text("仅运行可信的游戏和补丁。存档单独保存在本机，再次选择同一游戏即可读档。",
                        style = MaterialTheme.typography.bodySmall)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(enabled = local || !starting, onClick = dismiss) { Text(if (local && starting) "取消" else "关闭") } },
        confirmButton = {
            if (game != null && prepared == null) {
                Button(enabled = !starting && (patch == null || patchId != null), onClick = {
                    starting = true
                    progress = 0
                    error = null
                    scope.launch {
                        try {
                            if (local) {
                                val (dir, report) = withContext(Dispatchers.IO) {
                                    val parent = File(context.noBackupFilesDir, "zip-installed")
                                    val ready = File(parent, game.saveKey(patchId))
                                    if (ready.isDirectory) {
                                        check(ready.canonicalFile.parentFile == parent.canonicalFile &&
                                            !java.nio.file.Files.isSymbolicLink(ready.toPath()))
                                    } else {
                                        ZipCartridge.mountChecked(context, source, patch, patchId, ready).use { cart ->
                                            val total = cart.expandedSize.coerceAtLeast(1)
                                            cart.prepareLocal(parent) { done ->
                                                ensureActive()
                                                progress = (done * 100 / total).toInt()
                                            }
                                        }
                                    }
                                    ready to GameCompatibility.inspect(LibraryEntry(localPath = ready.path))
                                }
                                prepared = dir
                                options = report.plans.distinctBy { it.engine to it.file }
                                if (options.isEmpty()) error = report.issue ?: "没有可用的启动方案，请手动解压后在游戏库中选择入口。"
                                return@launch
                            }
                            val root = withContext(Dispatchers.IO) {
                                File(context.noBackupFilesDir, "zip-play/${game.saveKey(patchId)}").also {
                                    check(it.isDirectory || it.mkdirs()) { "无法创建存档目录，请检查可用空间" }
                                    SaveVault.forGame(context, it.path).recover()
                                }
                            }
                            EngineLauncherLite.launchTyrano(
                                context, root.path, Uri.fromFile(root).toString(), game.title,
                                type = when (game.kind) {
                                    ZipCartridge.Kind.MV -> "RPG"
                                    ZipCartridge.Kind.MZ -> "RMMZ"
                                    ZipCartridge.Kind.TYRANO -> "Tyrano"
                                    ZipCartridge.Kind.VN -> "VN"
                                    else -> "WebOther"
                                },
                                useRpgMakerRuntime = game.mz || game.kind == ZipCartridge.Kind.MV,
                                rpgMakerVersion = "v2",
                                zipSource = source, zipPatch = patch, zipPatchId = patchId,
                            ).getOrThrow()
                            dismiss()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = (e as? IllegalStateException)?.message ?: "准备失败，请检查游戏包、可用空间和存档目录"
                        } finally {
                            starting = false
                        }
                    }
                }) { Text(if (local) "准备游戏" else "开始游戏") }
            }
        },
    )
}
