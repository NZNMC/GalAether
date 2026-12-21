package com.galstruo.app.ui.components

import androidx.compose.foundation.layout.width
import android.content.Context
import androidx.lifecycle.lifecycleScope
import com.galstruo.app.data.library.LibraryEntry
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.RunMode
import com.galstruo.app.data.network.PcPackPhase
import com.galstruo.app.data.network.PcPackProgress
import com.galstruo.app.data.network.PcPackService
import com.galstruo.app.data.network.PcRuntimePack
import com.galstruo.app.engine.EngineDispatcher
import com.galstruo.app.engine.GameScanner
import com.galstruo.app.ui.screens.describeLaunchOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

// ============================================================
// 「PC 运行包」下载提示（1.7.4）
// ============================================================
//
// 用户点电脑游戏的「开始游戏」，但 PC 运行包（Winlator 资源，约 120 MB）还没下载时：
// 不再只弹一句 Toast，而是弹对话框让用户一键下载；
// 下载完直接点「开始游戏」接着玩（用户要的「一键即玩」）。
//
// 真正下载的是 PcPackService（前台服务，通知栏有进度），这里只管界面。
// 对话框由 PcPackDialogHost 统一弹，挂在 GalStoreApp 最外层（和 ExtractDialogHost 一起）。

/** 等着下运行包的那个游戏（本地目录路径）；null = 不弹对话框 */
private object PcPackPrompt {
    data class Pending(val path: String, val trial: LaunchTrial?, val entry: LibraryEntry?, val exe: String?)
    val pending = MutableStateFlow<Pending?>(null)

    fun dismiss() {
        pending.value = null
    }
}

/** 这次启动失败是不是因为「PC 运行包还没下」 */
internal fun isPcPackMissing(outcome: EngineDispatcher.LaunchOutcome): Boolean =
    outcome is EngineDispatcher.LaunchOutcome.MissingRuntime &&
        outcome.packId == EngineDispatcher.PC_PACK_ID

// ============================================================
// 「用电脑模式运行」提示（1.7.5）
// ============================================================
//
// 用户点「开始游戏」，按「自动 / 安卓引擎」没跑起来，但文件夹里其实有电脑游戏的 .exe：
// 直接弹对话框问一句「用电脑模式运行？」，不用让用户自己去游戏库里找「运行方式」。

/** 等着问「用电脑模式运行」的那个游戏；reason 是一句短的失败原因 */
data class PcModeAsk(val path: String, val reason: String)

object PcModePrompt {
    private val _pending = MutableStateFlow<PcModeAsk?>(null)
    val pending: StateFlow<PcModeAsk?> = _pending.asStateFlow()

    fun request(path: String, reason: String) {
        _pending.value = PcModeAsk(path, reason)
    }

    fun dismiss() {
        _pending.value = null
    }
}

/**
 * 这次失败值不值得问「用电脑模式运行」（纯函数，方便测试；文件夹里有没有 .exe 由调用方另外判断）：
 * - 已经是电脑模式还失败 → 不问（再问一遍还是同样的结果）
 * - 认不出引擎 / 引擎不支持 → 问
 * - 启动出错 → 只有用户手动选了「安卓引擎」时才问；
 *   「自动」下出错有可能本来就是按电脑游戏跑的，再问电脑模式没意义
 * - 缺运行包、路径不对 → 不问（换模式也解决不了）
 */
internal fun shouldOfferPcMode(outcome: EngineDispatcher.LaunchOutcome, runMode: String?): Boolean =
    when (RunMode.normalize(runMode)) {
        RunMode.PC -> false
        RunMode.ANDROID -> outcome is EngineDispatcher.LaunchOutcome.UnknownEngine ||
            outcome is EngineDispatcher.LaunchOutcome.Unsupported ||
            outcome is EngineDispatcher.LaunchOutcome.Failed
        else -> outcome is EngineDispatcher.LaunchOutcome.UnknownEngine ||
            outcome is EngineDispatcher.LaunchOutcome.Unsupported
    }

/** 对话框里那句短的失败原因（纯函数，方便测试） */
internal fun pcModeReason(outcome: EngineDispatcher.LaunchOutcome): String = when (outcome) {
    is EngineDispatcher.LaunchOutcome.Unsupported -> "「${outcome.engine.displayName}」引擎暂时还不支持。"
    is EngineDispatcher.LaunchOutcome.Failed -> "用安卓引擎没能启动：${outcome.message}"
    else -> "没认出这是哪种安卓引擎的游戏。"
}

/** 按本地文件夹找游戏库里对应条目的 gid；不在库里就是 null */
internal fun libraryGidForPath(path: String): Long? {
    val key = normalizeLocalPath(path) ?: return null
    return LibraryStore.entries.value
        .firstOrNull { normalizeLocalPath(it.localPath) == key }
        ?.gid
}

/**
 * 游戏库 / 详情页的「开始游戏」统一走这里：
 * - 启动成功 → 不打扰（引擎界面马上盖上来）
 * - 缺 PC 运行包 → 弹下载对话框
 * - 其他失败 → Toast 说清原因（Toast 跨 Activity 可见，Snackbar 会被引擎界面盖住）
 */
private var preparingGame: kotlinx.coroutines.Job? = null

internal fun launchGameFromUi(
    context: Context,
    path: String,
    forceMode: String? = null,
    entry: LibraryEntry? = libraryGidForPath(path)?.let(LibraryStore::find),
    trial: LaunchTrial? = null,
    resumeLatest: Boolean = false,
    preparedExe: String? = null,
    preparedXp3: String? = null,
) {
    val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
        .filterIsInstance<androidx.activity.ComponentActivity>().firstOrNull() ?: return
    val attempt = trial ?: if (preparedExe == null && forceMode == RunMode.PC && entry != null && entry.runMode != RunMode.PC)
        LaunchTrial(entry, com.galstruo.app.engine.LaunchPlan(com.galstruo.app.engine.EngineType.PC, entry.pcExe, entry.pcLocale, entry.pcWindowed == true))
        else null
    val settings = attempt?.let { it.plan.applyTo(it.original) } ?: entry
    val runMode = forceMode ?: settings?.runMode
    if (preparingGame?.isActive == true) {
        Toast.makeText(context, "游戏正在启动，请稍候", Toast.LENGTH_SHORT).show()
        return
    }
    LaunchAssistant.begin()
    val dir = File(path)
    preparingGame = activity.lifecycleScope.launch {
        val session = java.util.UUID.randomUUID().toString()
        var actualExe: String? = null
        val outcome = EngineDispatcher.scanAndLaunch(
            context = activity,
            gameDir = dir,
            rootUri = Uri.fromFile(dir).toString(),
            runMode = runMode,
            pcLocale = settings?.pcLocale,
            pcCenterScale = settings?.pcCenterScale != false,
            pcExe = preparedExe ?: settings?.pcExe,
            onPcEntry = { file ->
                actualExe = file
                session.takeIf { entry != null }
            },
            krXp3 = preparedXp3 ?: settings?.krXp3,
            pcWindowed = settings?.pcWindowed,
            resumeLatest = resumeLatest,
            prepareSaves = { root ->
                val ready = withContext(Dispatchers.IO) {
                    runCatching {
                        val vault = com.galstruo.app.data.library.SaveVault.forGame(activity,root.path)
                        vault.recover()
                        com.galstruo.app.data.sync.WebDavSync.automatic(activity.applicationContext,vault,false)
                    }
                }
                if (!activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                    throw kotlinx.coroutines.CancellationException("已离开启动页面")
                ready.getOrNull()?.let { Toast.makeText(activity,it,Toast.LENGTH_LONG).show() }
                ready.exceptionOrNull()?.let { problem ->
                    if (problem is com.galstruo.app.data.library.UnassignedSave) problem.message ?: "请选择存档位置"
                    else "存档正在使用或恢复中，请先退出游戏并在游戏空间检查"
                }
            },
            pcGraphics = attempt?.plan?.graphicsMode ?: settings?.let { game ->
                LaunchAssistant.confirmed(activity, game)?.takeIf { it.matches(game) }?.graphicsMode
            },
        )
        when {
            outcome is EngineDispatcher.LaunchOutcome.Started -> {
                val file = actualExe
                if (file != null && entry != null) {
                    val plan = com.galstruo.app.engine.LaunchPlan(com.galstruo.app.engine.EngineType.PC, file, settings?.pcLocale)
                    LaunchAssistant.watchPc(session, LaunchTrial(entry,plan), attempt != null)
                } else attempt?.let { LaunchAssistant.watch(activity, it) }
            }
            isPcPackMissing(outcome) -> PcPackPrompt.pending.value = PcPackPrompt.Pending(path, attempt, entry, actualExe)
            entry != null -> LaunchAssistant.request = LaunchAssistant.Request(
                entry, if (shouldOfferPcMode(outcome, runMode)) pcModeReason(outcome)
                else describeLaunchOutcome(outcome), attempt?.plan,
            )
            shouldOfferPcMode(outcome, runMode) && GameScanner.hasPcExe(dir) ->
                PcModePrompt.request(path, pcModeReason(outcome))
            else -> Toast.makeText(context, describeLaunchOutcome(outcome), Toast.LENGTH_LONG).show()
        }
    }
}

internal fun normalizeLocalPath(path: String?): String? {
    val p = path?.trim()?.trimEnd('/', '\\') ?: return null
    return p.ifEmpty { null }
}

/** 字节数 → 「12.3 MB」（按 1000 进位，和「约 120 MB」的说法一致；纯函数，方便测试） */
internal fun formatPackMb(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes.coerceAtLeast(0L) / 1_000_000.0)

/** 对话框里那一行进度文字（纯函数，方便测试） */
internal fun pcPackProgressLine(p: PcPackProgress): String = when (p.phase) {
    PcPackPhase.CHECKING ->
        "正在检查已下载的文件 " + p.fileNo + "/" + p.fileCount
    PcPackPhase.DOWNLOADING -> {
        val head = "已完成 " + p.fileNo + "/" + p.fileCount + " 个文件 · " +
            p.percent.coerceIn(0, 100) + "%"
        if (p.totalBytes > 0) {
            head + "（" + formatPackMb(p.doneBytes) + " / " + formatPackMb(p.totalBytes) + "）"
        } else {
            head
        }
    }
    PcPackPhase.READY -> "下载完成"
    PcPackPhase.ERROR -> p.error ?: "下载失败"
    PcPackPhase.IDLE -> ""
}

/** 进度条该画多满（0..1）：检查阶段按文件个数，下载阶段按字节 */
internal fun pcPackFraction(p: PcPackProgress): Float = when (p.phase) {
    PcPackPhase.CHECKING ->
        if (p.fileCount > 0) (p.fileNo.toFloat() / p.fileCount).coerceIn(0f, 1f) else 0f
    PcPackPhase.READY -> 1f
    else -> p.percent.coerceIn(0, 100) / 100f
}
/** 全局只挂一个：GalStoreApp 里和 ExtractDialogHost 放在一起 */
@Composable
fun PcPackDialogHost() {
    LaunchAssistantHost()
    PcModeAskDialog()
    val pending by PcPackPrompt.pending.collectAsState()
    val progress by PcRuntimePack.progress.collectAsState()
    val request = pending ?: return
    val context = LocalContext.current
    // 标着 READY 但文件其实不在了（比如刚在设置里删掉）→ 当成没下载，重新问
    val reallyReady = remember(progress.phase) {
        progress.phase == PcPackPhase.READY && PcRuntimePack.isReady(context)
    }
    when {
        progress.phase == PcPackPhase.CHECKING || progress.phase == PcPackPhase.DOWNLOADING ->
            PcPackDownloadingDialog(progress)
        progress.phase == PcPackPhase.ERROR -> PcPackErrorDialog(progress)
        reallyReady -> PcPackReadyDialog(request)
        else -> PcPackAskDialog()
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 还没下载：问一句要不要下 */
@Composable
private fun PcPackAskDialog() {
    val context = LocalContext.current
    var starting by remember { mutableStateOf(false) }
    // 服务 5 秒还没动静就把按钮还给用户，免得卡在「正在开始…」
    LaunchedEffect(starting) {
        if (starting) {
            delay(5_000)
            starting = false
        }
    }
    AlertDialog(
        onDismissRequest = { PcPackPrompt.dismiss() },
        title = { Text("需要先下载 PC 运行包") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("这是电脑（Windows）游戏，要先下载一次 PC 运行包才能玩。")
                Text("大小约 120 MB，只下载一次，所有电脑游戏共用。建议连 Wi-Fi。")
                HintText("下载在后台进行，通知栏能看进度；中途断了，再点下载会接着下。")
            }
        },
        confirmButton = {
            TextButton(
                enabled = !starting,
                onClick = {
                    starting = true
                    PcPackService.start(context)
                },
            ) { Text(if (starting) "正在开始…" else "下载") }
        },
        dismissButton = { TextButton(onClick = { PcPackPrompt.dismiss() }) { Text("取消") } },
    )
}

/** 「用电脑模式运行？」对话框（见 [PcModePrompt]） */
@Composable
private fun PcModeAskDialog() {
    val ask by PcModePrompt.pending.collectAsState()
    val a = ask ?: return
    val context = LocalContext.current
    val exeName = remember(a.path) { GameScanner.pickPcExe(File(a.path))?.name }
    AlertDialog(
        onDismissRequest = { PcModePrompt.dismiss() },
        title = { Text("用电脑模式运行？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(a.reason, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "这个文件夹里有电脑游戏的程序" + (exeName?.let { "（$it）" } ?: "") +
                        "，可以用应用自带的电脑模式运行试试。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val path = a.path
                    PcModePrompt.dismiss()
                    launchGameFromUi(context, path, RunMode.PC)
                },
            ) { Text("用电脑模式运行") }
        },
        dismissButton = { TextButton(onClick = { PcModePrompt.dismiss() }) { Text("取消") } },
    )
}

private fun goBackground(context: Context) {
    PcPackPrompt.dismiss()
    Toast.makeText(context, "在后台继续下载，下载完通知栏会提醒", Toast.LENGTH_SHORT).show()
}

/** 检查 / 下载中：进度条 + 后台下载 + 取消（取消要再确认一次，防手滑） */
@Composable
private fun PcPackDownloadingDialog(p: PcPackProgress) {
    val context = LocalContext.current
    var askCancel by remember { mutableStateOf(false) }
    if (askCancel) {
        AlertDialog(
            onDismissRequest = { askCancel = false },
            title = { Text("取消下载？") },
            text = { Text("已经下好的部分会保留，下次点下载会接着下。") },
            confirmButton = {
                TextButton(onClick = {
                    askCancel = false
                    PcPackService.cancel(context)
                }) { Text("取消下载") }
            },
            dismissButton = { TextButton(onClick = { askCancel = false }) { Text("继续下载") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { goBackground(context) },
        title = {
            Text(if (p.phase == PcPackPhase.CHECKING) "正在检查 PC 运行包" else "正在下载 PC 运行包")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(
                    progress = { pcPackFraction(p) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(pcPackProgressLine(p))
                HintText("可以点「后台下载」先去干别的，下载完通知栏会提醒。")
            }
        },
        confirmButton = { TextButton(onClick = { goBackground(context) }) { Text("后台下载") } },
        dismissButton = { TextButton(onClick = { askCancel = true }) { Text("取消下载") } },
    )
}

/** 下载失败：说原因 + 重试（断点续传） */
@Composable
private fun PcPackErrorDialog(p: PcPackProgress) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { PcPackPrompt.dismiss() },
        title = { Text("PC 运行包下载失败") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pcPackProgressLine(p))
                HintText("已经下好的部分会保留，点「重试」会接着下。")
            }
        },
        confirmButton = { TextButton(onClick = { PcPackService.start(context) }) { Text("重试") } },
        dismissButton = { TextButton(onClick = { PcPackPrompt.dismiss() }) { Text("关闭") } },
    )
}

/** 下载好了：一键开始刚才那个游戏 */
@Composable
private fun PcPackReadyDialog(request: PcPackPrompt.Pending) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { PcPackPrompt.dismiss() },
        title = { Text("PC 运行包下载好了") },
        text = {
            Text("点「开始游戏」就能玩。第一次启动要先解包，大约 1–3 分钟，请耐心等待，不要退出。")
        },
        confirmButton = {
            TextButton(onClick = {
                PcPackPrompt.dismiss()
                val entry = request.entry?.currentLaunchSettings()
                if ((request.entry != null && entry?.localPath != request.path) || request.exe == null) {
                    Toast.makeText(context, "游戏设置已变更，请从游戏库重新启动", Toast.LENGTH_SHORT).show()
                } else launchGameFromUi(context, request.path, RunMode.PC, entry, request.trial, preparedExe = request.exe)
            }) { Text("开始游戏") }
        },
        dismissButton = { TextButton(onClick = { PcPackPrompt.dismiss() }) { Text("稍后") } },
    )
}


// ------------------------------------------------------------
// 设置页「下载与存储」里的「PC 运行包」一行（1.7.4）
// ------------------------------------------------------------

/** 设置页那一行的状态文字（纯函数，方便测试）；bytes < 0 表示还在算 */
internal fun pcPackSettingsStatus(p: PcPackProgress, ready: Boolean, bytes: Long): String = when {
    p.phase == PcPackPhase.CHECKING || p.phase == PcPackPhase.DOWNLOADING -> pcPackProgressLine(p)
    bytes < 0 -> "计算中…"
    ready -> "已下载 · 占用 " + formatPackMb(bytes) + " · 所有电脑游戏共用"
    p.phase == PcPackPhase.ERROR ->
        "上次下载失败：" + (p.error ?: "未知原因") + "（点「继续下载」会接着下）"
    bytes > 0 -> "没下载完 · 已下 " + formatPackMb(bytes) + "（点「继续下载」会接着下）"
    else -> "未下载 · 约 120 MB"
}

/** 设置页用：看运行包状态、下载 / 检查、删除（删除要再确认一次） */
@Composable
fun PcPackSettingsRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progress by PcRuntimePack.progress.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var bytes by remember { mutableLongStateOf(-1L) }
    var askDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val running = progress.phase == PcPackPhase.CHECKING || progress.phase == PcPackPhase.DOWNLOADING
    // 下载状态一变（或刚删完）就重新看一眼磁盘
    LaunchedEffect(progress.phase, refresh) {
        val r = withContext(Dispatchers.IO) {
            runCatching { PcRuntimePack.isReady(context) to PcRuntimePack.localBytes(context) }
                .getOrDefault(false to 0L)
        }
        ready = r.first
        bytes = r.second
    }
    if (askDelete) {
        AlertDialog(
            onDismissRequest = { if (!deleting) askDelete = false },
            title = { Text("删除 PC 运行包？") },
            text = {
                Text("可以腾出约 " + formatPackMb(bytes) + " 空间。删掉后再玩电脑游戏，需要重新下载（约 120 MB）。")
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleting = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO + NonCancellable) {
                                runCatching { PcRuntimePack.delete(context) }.getOrDefault(false)
                            }
                            deleting = false
                            askDelete = false
                            refresh++
                            Toast.makeText(
                                context,
                                if (ok) "已删除 PC 运行包" else "删除失败，请稍后再试",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                ) { Text(if (deleting) "正在删除…" else "删除") }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { askDelete = false }) { Text("先不删") }
            },
        )
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("PC 运行包", style = MaterialTheme.typography.bodyLarge)
                HintText(pcPackSettingsStatus(progress, ready, bytes))
            }
            if (running) {
                ActionPill(onClick = {}, enabled = false) { Text("下载中…", maxLines = 1, softWrap = false) }
            } else {
                if (bytes > 0) {
                    ActionPill(
                        enabled = !deleting && !PcRuntimePack.isBusy,
                        onClick = { askDelete = true },
                    ) { Text("删除", maxLines = 1, softWrap = false) }
                }
                androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                ActionPill(primary = true, enabled = !deleting, onClick = { PcPackService.start(context) }) {
                    Text(
                        when {
                            ready -> "检查"
                            bytes > 0 -> "继续下载"
                            else -> "下载"
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (ready) {
            HintText("游戏中按返回键打开侧栏，可切换黑屏兼容模式和手柄按键。")
        }
        if (running) {
            LinearProgressIndicator(
                progress = { pcPackFraction(progress) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
    }
}
