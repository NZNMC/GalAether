package com.galstruo.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.engine.*
import com.galstruo.app.data.network.PcRuntimePack
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun LibraryEntry.currentLaunchSettings() = LibraryStore.find(gid)?.takeIf {
    it.localPath == localPath && it.runMode == runMode &&
        it.pcWindowed == pcWindowed && it.pcExe == pcExe && it.krXp3 == krXp3 && it.pcLocale == pcLocale
}

internal data class LaunchTrial(val original: LibraryEntry, val plan: LaunchPlan) {
    fun current() = original.currentLaunchSettings()
}

internal object LaunchAssistant {
    data class Request(val game: LibraryEntry, val error: String? = null, val failed: LaunchPlan? = null, val graphics: Boolean = false,
        val failedMode: Int = -1, val requestedMode: Int = -1, val graphicsStage: Int = -1,
        val running: LaunchPlan? = null)
    var request by mutableStateOf<Request?>(null)
    var returned by mutableStateOf<LaunchTrial?>(null)
    private var watching: Job? = null
    private var stoppedTrial: LaunchTrial? = null

    // PC 模式跨进程。只接受本次启动回传的渲染器，不从外部 Intent 读取可执行文件。
    private var pcSession: String? = null
    private var pcLaunch: LaunchTrial? = null
    private var confirmPc = false

    fun watchPc(id: String, actual: LaunchTrial, trial: Boolean) {
        pcSession = id
        pcLaunch = actual
        confirmPc = trial
    }

    fun finishPc(id: String, mode: Int, diagnosis: Boolean): LaunchTrial? {
        if (id != pcSession || mode !in 0..3) return null
        val launch = pcLaunch ?: return null
        pcSession = null
        pcLaunch = null
        if (launch.current() == null) return null
        val actual = launch.copy(plan = launch.plan.withGraphics(mode))
        if (!diagnosis && confirmPc) returned = actual
        return actual
    }

    fun onReturn() {
        val trial = stoppedTrial ?: return
        stoppedTrial = null
        if (trial.current() != null) returned = trial
    }

    private fun history(context: android.content.Context) =
        context.getSharedPreferences("confirmed-launches", android.content.Context.MODE_PRIVATE)

    fun confirmed(context: android.content.Context, game: LibraryEntry): LaunchPlan? {
        val json = history(context).getString(game.localPath ?: return null, null) ?: return null
        return runCatching {
            val obj = org.json.JSONObject(json)
            LaunchPlan(EngineType.valueOf(obj.getString("engine")), obj.optString("file").ifBlank { null },
                obj.optString("locale").ifBlank { null }, obj.getBoolean("windowed"), obj.optInt("renderer", 0))
        }.getOrNull()
    }

    fun remember(context: android.content.Context, trial: LaunchTrial) {
        val game = trial.current() ?: return
        val path = game.localPath ?: return
        val plan = trial.plan
        LibraryStore.rememberLaunch(game.gid, plan)
        val json = org.json.JSONObject().put("engine", plan.engine.name)
            .put("file",plan.file).put("locale",plan.locale).put("windowed",plan.windowed).put("renderer",plan.renderer)
        history(context).edit().putString(path,json.toString()).apply()
    }

    fun forget(context: android.content.Context, game: LibraryEntry) {
        history(context).edit().remove(game.localPath ?: return).apply()
    }

    fun begin() {
        watching?.cancel()
        pcSession = null
        pcLaunch = null
        stoppedTrial = null
        returned = null
        request = null
    }

    // Started means the intent was sent. Only a player can confirm a working picture and sound.
    fun watch(activity: ComponentActivity, trial: LaunchTrial) {
        watching = activity.lifecycleScope.launch {
            val states = activity.lifecycle.currentStateFlow
            withTimeoutOrNull(120_000) {
                states.first { it == Lifecycle.State.CREATED }
            } ?: return@launch
            stoppedTrial = trial
            states.first { it == Lifecycle.State.RESUMED }
            onReturn()
        }
    }
}

@Composable
internal fun LaunchAssistantHost() {
    val context = LocalContext.current
    LaunchAssistant.returned?.let { trial ->
        AlertDialog(
            shape = Radius.continuous(28.dp),
            onDismissRequest = { LaunchAssistant.returned = null },
            title = { Text("游戏运行正常吗？", style = AppText.section) },
            text = { Text(listOfNotNull(trial.original.name, trial.plan.label, trial.plan.file).joinToString("\n")) },
            confirmButton = {
                TextButton(onClick = {
                    LaunchAssistant.remember(context,trial)
                    LaunchAssistant.returned = null
                }) { Text("正常，记住方案") }
            },
            dismissButton = {
                TextButton(onClick = {
                    LaunchAssistant.returned = null
                    trial.current()?.let { LaunchAssistant.request = LaunchAssistant.Request(it, "已保留原设置，可以换个方案。", trial.plan) }
                }) { Text("换个方案") }
            },
        )
    }
    val request = LaunchAssistant.request ?: return
    val game = request.game
    var confirmed by remember(request) { mutableStateOf(LaunchAssistant.confirmed(context,game)) }
    val colors = MaterialTheme.colorScheme
    var sharing by remember(request) { mutableStateOf(false) }
    var code by remember(request) { mutableStateOf("") }
    var more by remember(request) { mutableStateOf(false) }
    val report by produceState<CompatibilityReport?>(null, request) {
        value = withContext(Dispatchers.IO) {
            try {
                GameCompatibility.inspect(request.running?.applyTo(game) ?: game)
            } catch (_: Exception) {
                CompatibilityReport(EngineType.UNKNOWN, emptyList(), emptyList(), "无法检查文件，请重新选择游戏目录。")
            }
        }
    }
    val pcReady by produceState<Boolean?>(null, request, report) {
        if (report?.plans?.any { it.engine == EngineType.PC } == true)
            value = withContext(Dispatchers.IO) { PcRuntimePack.isReady(context) }
    }
    val dismiss = { LaunchAssistant.request = null }
    fun tryPlan(plan: LaunchPlan) {
        val trial = LaunchTrial(game, plan)
        val current = trial.current()
        dismiss()
        if (current?.localPath != null) launchGameFromUi(context, current.localPath, entry = current, trial = trial)
    }
    var picking by remember(request) { mutableStateOf<Boolean?>(null) }
    picking?.let { xp3 ->
        com.galstruo.app.ui.screens.LaunchFilePicker(game, xp3, onTry = { path ->
            tryPlan(if (xp3) LaunchPlan(EngineType.KIRIKIRI, path)
                else LaunchPlan(EngineType.PC, path, game.pcLocale, game.pcWindowed == true))
        }) { picking = null }
        return
    }
    AlertDialog(
        onDismissRequest = dismiss, shape = Radius.continuous(28.dp),
        title = { Text(if (request.graphics) "游戏医生 · 画面故障" else "兼容性助手", style = AppText.section) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(game.name.ifBlank { File(game.localPath.orEmpty()).name }, style = AppText.body,
                    color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val result = report
                if (result == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("正在检查本地游戏文件…")
                } else {
                    val diagnosis = com.winlator.core.PcDiagnosis.advice(request.graphicsStage)
                    if (diagnosis.isNotBlank()) {
                        Surface(color = colors.secondaryContainer, shape = Radius.continuous(18.dp)) {
                            Text(diagnosis, Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    val issue = result.issue ?: request.error
                    if (issue != null) Text(issue, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    if (pcReady == false) Text("首次使用电脑模式需下载运行包。")
                    if (game.localPath != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (request.graphics || game.pcExe != null || result.plans.isEmpty() ||
                                result.plans.any { it.engine == EngineType.PC }) {
                                FilledTonalButton(onClick = { picking = false }) { Text("选择 EXE") }
                            }
                            if (result.engine == EngineType.KIRIKIRI || game.krXp3 != null ||
                                result.plans.any { it.engine == EngineType.KIRIKIRI }) {
                                FilledTonalButton(onClick = { picking = true }) { Text("选择 XP3") }
                            }
                        }
                    }
                    result.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    val device = android.os.Build.VERSION.SDK_INT >= 31
                    val snapdragon = EngineDispatcher.isLikelySnapdragon(
                        if (device) android.os.Build.SOC_MANUFACTURER else null,
                        if (device) android.os.Build.SOC_MODEL else null,
                        android.os.Build.HARDWARE, android.os.Build.BOARD)
                    val imported = if (sharing) GameCompatibility.fromCode(code, result.plans) else null
                    val requested = result.plans.firstOrNull {
                        it.engine == EngineType.PC && it.graphicsMode == request.requestedMode &&
                            (request.running == null || request.running.file == it.file)
                    }?.copy(locale = request.running?.locale ?: game.pcLocale)
                    val choices = (listOfNotNull(imported, requested) + result.plans).distinct().filterNot {
                        it == request.failed && it != imported
                    }.sortedBy {
                        when {
                            it == imported -> -3
                            it == requested -> -2
                            request.graphics && it.engine == EngineType.PC && it.graphicsMode == request.failedMode -> 8
                            request.running != null && it.engine == EngineType.PC && it.file != request.running.file -> 7
                            it == confirmed -> -1
                            it.engine != EngineType.PC -> 0
                            it.windowed == (request.graphics || !snapdragon) && it.renderer == 0 -> 1
                            it.renderer == 0 -> 2
                            it.renderer == (if (snapdragon) 2 else 3) -> 3
                            else -> 4
                        }
                    }
                    if (confirmed != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("本机验证过 · " + confirmed?.label, modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { LaunchAssistant.forget(context,game); confirmed = null }) { Text("清除记录") }
                        }
                    }
                    if (choices.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { sharing = !sharing }) { Text(if (sharing) "收起" else "用方案码") }
                            confirmed?.let { verified ->
                                TextButton(onClick = {
                                    val clip = android.content.ClipData.newPlainText("GalAether", verified.code())
                                    context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                                    android.widget.Toast.makeText(context,"已复制方案码，不含游戏路径",android.widget.Toast.LENGTH_SHORT).show()
                                }) { Text("复制已验证方案") }
                            }
                        }
                        if (sharing) {
                            OutlinedTextField(code, { code = it.take(80) }, singleLine = true,
                                label = { Text("粘贴这款游戏的方案码") },
                                supportingText = { Text(when {
                                    code.isBlank() -> "只匹配本机已有的游戏入口"
                                    imported == null -> "方案不匹配，请核对引擎和游戏版本"
                                    else -> "已匹配 · " + imported.label
                                }) })
                        }
                    }
                    if (choices.isNotEmpty()) {
                        Text("试运行 · 确认正常后才会保存", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        val shown = if (more) choices else choices.take(3)
                        shown.forEach { plan ->
                            Surface(
                                shape = Radius.continuous(18.dp), color = colors.surface,
                                onClick = { tryPlan(plan) },
                            ) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(if (plan.engine == EngineType.PC) Icons.Rounded.Computer else Icons.Rounded.PhoneAndroid,
                                        null, tint = colors.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(plan.label + if (plan == confirmed) "  ✓" else "", style = MaterialTheme.typography.titleSmall)
                                        plan.file?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                    }
                                    Icon(Icons.Rounded.PlayArrow, "试运行", tint = colors.primary)
                                }
                            }
                        }
                        if (choices.size > 3) TextButton(onClick = { more = !more }) {
                            Text(if (more) "收起" else "其他启动方案（${choices.size - 3}）")
                        }
                    } else if (request.failed != null) Text("没有其他可用方案，请在运行设置中手动选择启动文件。")
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("关闭") } },
    )
}
