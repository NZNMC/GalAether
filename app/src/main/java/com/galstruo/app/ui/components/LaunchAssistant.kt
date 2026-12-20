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

internal data class LaunchTrial(val original: LibraryEntry, val plan: LaunchPlan) {
    fun current() = LibraryStore.find(original.gid)?.takeIf {
        it.localPath == original.localPath && it.runMode == original.runMode &&
            it.pcWindowed == original.pcWindowed && it.pcExe == original.pcExe && it.krXp3 == original.krXp3 && it.pcLocale == original.pcLocale
    }
}

internal object LaunchAssistant {
    data class Request(val game: LibraryEntry, val error: String? = null, val failed: LaunchPlan? = null)
    var request by mutableStateOf<Request?>(null)
    var returned by mutableStateOf<LaunchTrial?>(null)
    private var watching: Job? = null

    fun begin() {
        watching?.cancel()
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
            states.first { it == Lifecycle.State.RESUMED }
            if (trial.current() != null) returned = trial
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
                    trial.current()?.let { LibraryStore.rememberLaunch(it.gid, trial.plan) }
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
    val colors = MaterialTheme.colorScheme
    val report by produceState<CompatibilityReport?>(null, request) {
        value = withContext(Dispatchers.IO) {
            try {
                GameCompatibility.inspect(game)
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
    AlertDialog(
        onDismissRequest = dismiss, shape = Radius.continuous(28.dp),
        title = { Text("兼容性助手", style = AppText.section) },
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
                    val issue = result.issue ?: request.error
                    if (issue != null) Text(issue, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    if (pcReady == false) Text("首次使用电脑模式需下载运行包。")
                    result.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    val choices = result.plans.filterNot { it == request.failed }
                    if (choices.any { it.engine == EngineType.PC }) {
                        val device = android.os.Build.VERSION.SDK_INT >= 31
                        val snapdragon = EngineDispatcher.isLikelySnapdragon(
                            if (device) android.os.Build.SOC_MANUFACTURER else null,
                            if (device) android.os.Build.SOC_MODEL else null,
                            android.os.Build.HARDWARE, android.os.Build.BOARD)
                        Text(if (snapdragon) "建议先试电脑模式，黑屏时可换兼容窗口。"
                            else "建议先试兼容窗口，关闭强制全屏与多线程渲染。",
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (choices.isNotEmpty()) {
                        Text("试运行 · 确认正常后才会保存", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        choices.forEach { plan ->
                            Surface(
                                shape = Radius.continuous(18.dp), color = colors.surface,
                                onClick = {
                                    dismiss()
                                    val trial = LaunchTrial(game, plan)
                                    val current = trial.current()
                                    if (current != null) launchGameFromUi(context, current.localPath!!, entry = current, trial = trial)
                                },
                            ) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(if (plan.engine == EngineType.PC) Icons.Rounded.Computer else Icons.Rounded.PhoneAndroid,
                                        null, tint = colors.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(plan.label, style = MaterialTheme.typography.titleSmall)
                                        plan.file?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis) }
                                    }
                                    Icon(Icons.Rounded.PlayArrow, "试运行", tint = colors.primary)
                                }
                            }
                        }
                    } else if (request.failed != null) Text("没有其他可用方案，请在运行设置中手动选择启动文件。")
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("关闭") } },
    )
}
