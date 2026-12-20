package com.galstruo.app.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.BuildConfig
import com.galstruo.app.GalAetherApp
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.archive.SmartArchive
import com.galstruo.app.data.update.UpdateChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 主界面和设置共用一次查询，转屏时保留结果和下载进度。 */
internal class AppUpdateViewModel : ViewModel() {
    private var started = false
    private var checking = false
    var manual by mutableStateOf(false)
        private set
    var release by mutableStateOf<UpdateChecker.ReleaseInfo?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    private var download: Job? = null

    fun onLaunch(skippedVersion: String) {
        if (started) return
        started = true
        check(skippedVersion)
    }

    fun checkManually() {
        manual = true
        error = null
        // 用户在启动查询期间点了检查，直接复用请求并显示结果。
        if (!checking) check(null)
    }

    private fun check(skippedVersion: String?) {
        checking = true
        viewModelScope.launch {
            try {
                val latest = UpdateChecker.check()
                if (latest != null && UpdateChecker.isNewer(latest.tag, BuildConfig.VERSION_NAME)) {
                    if (manual || latest.tag != skippedVersion) release = latest
                } else if (manual) {
                    toast(if (latest == null) "没有可用的更新包" else "已是最新版本（${latest.tag}）")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (manual) error = e.message ?: "网络连接失败"
            } finally {
                checking = false
                manual = false
            }
        }
    }

    fun dismiss() {
        if (progress != null) return
        error = null
        release = null
    }

    fun skip(settings: SettingsStore) {
        val info = release ?: return
        dismiss()
        viewModelScope.launch {
            try {
                settings.setSkippedVersion(info.tag)
                toast("已跳过 ${info.tag}")
            } catch (_: java.io.IOException) {
                toast("未能保存跳过的版本")
            }
        }
    }

    fun cancelDownload() { download?.cancel() }

    fun install() {
        val info = release ?: return
        if (progress != null) return
        progress = 0
        download = viewModelScope.launch {
            try {
                val apk = UpdateChecker.downloadApk(info) { percent -> launch { progress = percent } }
                SmartArchive.installApk(GalAetherApp.appContext, apk)
                release = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("更新未完成，${e.message ?: "请稍后重试"}")
            } finally {
                progress = null
            }
        }
    }

    private fun toast(message: String) =
        Toast.makeText(GalAetherApp.appContext, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun AppUpdateDialogHost(
    updates: AppUpdateViewModel,
    settings: SettingsStore,
    skippedVersion: String,
) {
    LaunchedEffect(updates) { updates.onLaunch(skippedVersion) }
    val context = LocalContext.current
    updates.error?.let { reason ->
        AlertDialog(
            onDismissRequest = updates::dismiss,
            title = { Text("检查更新失败") },
            text = { Text("暂时无法读取最新发布，请检查网络或代理后重试。\n\n$reason") },
            confirmButton = { TextButton(onClick = updates::checkManually) { Text("重试") } },
            dismissButton = { TextButton(onClick = updates::dismiss) { Text("关闭") } },
        )
    }
    val info = updates.release ?: return
    val progress = updates.progress
    AlertDialog(
        onDismissRequest = updates::dismiss,
        title = { Text("发现新版本 ${info.tag}") },
        text = {
            Column {
                Text("更新日志", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    plainNotes(info.notes).ifBlank { "本次更新无说明" },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                )
                if (progress == null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { updates.skip(settings) }) { Text("跳过此版本") }
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)))
                            }.onSuccess { updates.dismiss() }.onFailure {
                                Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("浏览器下载") }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("正在下载更新包 $progress%", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = updates::install, enabled = progress == null) {
                Text(if (progress == null) "下载并安装" else "下载中…")
            }
        },
        dismissButton = {
            if (progress == null) TextButton(onClick = updates::dismiss) { Text("稍后") }
            else TextButton(onClick = updates::cancelDownload) { Text("取消下载") }
        },
    )
}

/** 更新日志里的 Markdown 转简单纯文本(标题→圆点、去加粗符号) */
private fun plainNotes(md: String): String = md
    .replace(Regex("""#{1,6}\s+"""), "▪ ")
    .replace("**", "")
    .replace(Regex("""(?m)^[-*]\s+"""), "· ")
