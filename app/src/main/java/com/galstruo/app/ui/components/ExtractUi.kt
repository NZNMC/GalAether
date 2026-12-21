package com.galstruo.app.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.galstruo.app.data.archive.ExtractManager
import com.galstruo.app.data.archive.ExtractOutcome
import com.galstruo.app.data.archive.ExtractState
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import kotlinx.coroutines.launch

// ============================================================
// 「解压」按钮相关的全部界面（1.7.2）
// ============================================================
//
// 用户要求：下载完**不自动解压**（太占空间），解不解压由用户自己点。
// 所以这里只提供「按钮 + 进度 + 对话框」，真正干活的是 ExtractManager。
//
// 三个地方用到：
//   1. 下载页已完成卡片 → ExtractButton
//   2. 游戏库列表行     → ExtractChip（游戏还不能开始时才出现）
//   3. 游戏库网格封面   → ExtractOverlayChip
// 结果 / 密码 / 失败对话框由 ExtractDialogHost 统一弹，放在 GalStoreApp 最外层，
// 这样不管用户在哪个页面，解压结束都能看到结果。

/**
 * 游戏库用：这个游戏有没有「能解压」的下载记录，有就返回记录 id。
 *
 * 盯着下载记录列表：用户删掉压缩包后按钮会自动消失。
 */
@Composable
fun rememberExtractableRecordId(gid: Long?): String? {
    val records by DownloadManager.records.collectAsState()
    return remember(records, gid) {
        if (gid == null || gid == 0L) null else ExtractManager.extractableRecordFor(gid)?.id
    }
}

/** 这条下载记录现在的解压状态（null = 没在解压） */
@Composable
fun rememberExtractState(recordId: String?): ExtractState? {
    val states by ExtractManager.states.collectAsState()
    return if (recordId == null) null else states[recordId]
}

/** 按钮上显示的字（纯函数，方便单元测试） */
internal fun extractLabel(state: ExtractState?): String = when (state) {
    null -> "解压"
    is ExtractState.Queued -> "排队中"
    is ExtractState.Preparing -> "准备中"
    is ExtractState.Running -> "解压中 " + state.percent.coerceIn(0, 100) + "%"
    is ExtractState.Cancelling -> "正在取消"
}

/** 开始解压，并用一句话告诉用户发生了什么 */
fun startExtract(context: Context, recordId: String, password: String? = null) {
    val ok = ExtractManager.start(context, recordId, password)
    Toast.makeText(
        context,
        if (ok) "开始解压，可以在通知栏看进度" else "这个压缩包已经在解压了",
        Toast.LENGTH_SHORT,
    ).show()
}

/**
 * 点按钮要做的事：
 * - 没在解压 → 开始
 * - 正在解压 / 排队 → 先问「取消解压？」，用户确认才取消（防止手滑）
 * - 正在取消 → 什么都不做
 */
@Composable
private fun rememberExtractAction(recordId: String, state: ExtractState?): () -> Unit {
    val context = LocalContext.current
    var askCancel by remember(recordId) { mutableStateOf(false) }
    // 解压已经结束了，确认框还开着就没意义了，自动关掉
    LaunchedEffect(state == null) { if (state == null) askCancel = false }
    if (askCancel) {
        CancelExtractDialog(
            onConfirm = {
                askCancel = false
                ExtractManager.cancel(recordId)
            },
            onDismiss = { askCancel = false },
        )
    }
    return {
        when (state) {
            null -> startExtract(context, recordId)
            is ExtractState.Cancelling -> Unit
            else -> askCancel = true
        }
    }
}

@Composable
private fun CancelExtractDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("取消解压？") },
        text = {
            Text("现在取消的话，这次解压就停下了，解出来的一半文件不能玩。之后可以再点「解压」从头开始。")
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("取消解压") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("继续解压") } },
    )
}

/**
 * 游戏库**列表行**里的「解压」小胶囊，样子和「开始」胶囊一致
 * （高 28dp，可点区域 48dp 高，理由见 GameListRow 里 LaunchChip 的注释）。
 */
@Composable
fun ExtractChip(recordId: String, modifier: Modifier = Modifier) {
    val state = rememberExtractState(recordId)
    val onClick = rememberExtractAction(recordId, state)
    val color = if (state == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
    Box(
        modifier
            .height(48.dp)
            .clip(Radius.circle)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .height(28.dp)
                .clip(Radius.circle)
                .background(color.copy(alpha = 0.12f))
                .border(width = 1.dp, color = color.copy(alpha = 0.45f), shape = Radius.circle)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                Icons.Rounded.Unarchive,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = color,
            )
            Text(
                extractLabel(state),
                style = AppText.metaTiny,
                color = color,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** 游戏库**网格封面**右上角的「解压」浮标，和「开始」浮标同款（黑底白字） */
@Composable
fun ExtractOverlayChip(recordId: String, modifier: Modifier = Modifier) {
    val state = rememberExtractState(recordId)
    val onClick = rememberExtractAction(recordId, state)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(Radius.circle)
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                Icons.Rounded.Unarchive,
                contentDescription = "解压游戏",
                modifier = Modifier.size(13.dp),
                tint = Color.White,
            )
            Text(
                extractLabel(state),
                style = AppText.metaTiny,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** 下载页已完成卡片里的「解压」按钮 */
@Composable
fun ExtractButton(recordId: String) {
    val state = rememberExtractState(recordId)
    val onClick = rememberExtractAction(recordId, state)
    OutlinedButton(onClick = onClick, enabled = state !is ExtractState.Cancelling) {
        Text(extractLabel(state), maxLines = 1, softWrap = false)
    }
}

/** 下载页卡片里的解压进度条（没在解压时什么都不显示） */
@Composable
fun ExtractProgressLine(recordId: String, modifier: Modifier = Modifier) {
    val state = rememberExtractState(recordId) ?: return
    Column(modifier.fillMaxWidth()) {
        when (state) {
            is ExtractState.Running -> LinearProgressIndicator(
                progress = { state.percent.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            else -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        val hint = when (state) {
            is ExtractState.Queued -> "前面还有别的压缩包在解压，等它解完就轮到这个"
            is ExtractState.Preparing -> state.note
            is ExtractState.Running -> "正在解压，可以切到别的应用，解完会发通知"
            is ExtractState.Cancelling -> "正在停下来…"
        }
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ============================================================
// 结果对话框（全局只放一个，在 GalStoreApp 里）
// ============================================================

@Composable
fun ExtractDialogHost() {
    val outcome by ExtractManager.dialog.collectAsState()
    when (val o = outcome) {
        null -> Unit
        is ExtractOutcome.Success -> SuccessDialog(o)
        is ExtractOutcome.NeedPassword -> PasswordDialog(o)
        is ExtractOutcome.Failed -> FailedDialog(o)
        // 用户自己点的取消，不需要再弹框告诉他「已取消」
        is ExtractOutcome.Cancelled -> LaunchedEffect(o) { ExtractManager.dismissDialog() }
    }
}

/** 关对话框，顺手把通知栏里同一条「解压结果」通知也清掉（已经看过了） */
private fun closeDialog(context: Context, recordId: String) {
    ExtractManager.dismissDialog()
    runCatching {
        NotificationManagerCompat.from(context).cancel(ExtractManager.resultNotificationId(recordId))
    }
}

@Composable
private fun DialogLine(text: String, emphasis: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (emphasis) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SuccessDialog(o: ExtractOutcome.Success) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember(o) { mutableStateOf(false) }
    var deleting by remember(o) { mutableStateOf(false) }

    val game = if (o.linkedToLibrary) com.galstruo.app.data.library.LibraryStore.entries.collectAsState().value
        .firstOrNull { it.localPath == o.gameDir } else null
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { if (!deleting) confirmDelete = false },
            title = { Text("删除压缩包？") },
            text = {
                Text(
                    "只删下载下来的压缩包（" + o.archiveNames.size + " 个文件），" +
                        "解压出来的游戏不受影响，能省出不少空间。删了之后就不能再解压一次了。"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleting = true
                        scope.launch {
                            val n = runCatching {
                                ExtractManager.deleteArchives(context.applicationContext, o)
                            }.getOrDefault(0)
                            Toast.makeText(
                                context,
                                if (n > 0) "已删除 " + n + " 个压缩包文件" else "没有删掉文件（可能已经被移走了）",
                                Toast.LENGTH_SHORT,
                            ).show()
                            deleting = false
                            confirmDelete = false
                            closeDialog(context, o.recordId)
                        }
                    },
                ) { Text(if (deleting) "正在删除…" else "删除") }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { confirmDelete = false }) { Text("先不删") }
            },
        )
    } else {
        AlertDialog(
            onDismissRequest = { closeDialog(context, o.recordId) },
            title = { Text(if (game != null) "游戏已就绪" else "「" + o.title + "」解压完成", maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (game != null) {
                        DialogLine(game.name)
                        DialogLine(o.engineName ?: "已加入游戏库")
                    } else {
                        DialogLine(o.gameDir)
                        if (!o.engineRecognized && o.note == null) DialogLine("未找到唯一的游戏入口，请在游戏库手动关联。")
                    }
                    if (o.skippedUnsafe > 0) DialogLine("已跳过 ${o.skippedUnsafe} 个路径异常的文件", emphasis = true)
                    o.note?.takeIf { it.isNotBlank() }?.let { DialogLine(it) }
                }
            },
            confirmButton = {
                if (game != null) androidx.compose.material3.Button(onClick = {
                    closeDialog(context, o.recordId)
                    launchGameFromUi(context, o.gameDir, entry = game)
                }) { Text("开始游戏") }
                else TextButton(onClick = { closeDialog(context, o.recordId) }) { Text("知道了") }
            },
            dismissButton = if (o.archiveNames.isNotEmpty()) {
                { TextButton(onClick = { confirmDelete = true }) { Text("删除压缩包") } }
            } else {
                null
            },
        )
    }
}

@Composable
private fun PasswordDialog(o: ExtractOutcome.NeedPassword) {
    val context = LocalContext.current
    // 密码只放在这个对话框的内存里，关掉就没了，**不保存**
    var pw by remember(o) { mutableStateOf("") }
    var visible by remember(o) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { closeDialog(context, o.recordId) },
        title = { Text(if (o.wrongPassword) "密码不对" else "需要密码") },
        text = {
            Column {
                DialogLine(
                    if (o.wrongPassword) "「" + o.title + "」的密码不对，请再输入一次。"
                    else "「" + o.title + "」这个压缩包有密码。如果下载页面或资源说明里写了密码，填在这里。"
                )
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    singleLine = true,
                    label = { Text("解压密码") },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (visible) "隐藏密码" else "显示密码",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "密码只用这一次，不会保存",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = pw.isNotEmpty(),
                onClick = {
                    // 密码原样交出去，不 trim：有的密码本身就带空格
                    val p = pw
                    pw = ""
                    runCatching {
                        NotificationManagerCompat.from(context).cancel(ExtractManager.resultNotificationId(o.recordId))
                    }
                    startExtract(context, o.recordId, p)
                },
            ) { Text("解压") }
        },
        dismissButton = { TextButton(onClick = { closeDialog(context, o.recordId) }) { Text("取消") } },
    )
}

@Composable
private fun FailedDialog(o: ExtractOutcome.Failed) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { closeDialog(context, o.recordId) },
        title = { Text("「" + o.title + "」解压失败", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Text(o.message) },
        confirmButton = { TextButton(onClick = { closeDialog(context, o.recordId) }) { Text("知道了") } },
    )
}

@Composable
internal fun PreparedGameAction(recordId: String, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val records by DownloadManager.records.collectAsState()
    val record = records.firstOrNull { it.id == recordId }
    val path = record?.preparedPath
    if (path == null) { fallback(); return }
    val library by com.galstruo.app.data.library.LibraryStore.entries.collectAsState()
    val game = library.firstOrNull { it.gid == record.gid && it.localPath == path }
    var exists by remember(path) { mutableStateOf(true) }
    LaunchedEffect(path) { exists = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { java.io.File(path).isDirectory } }
    if (game == null || !exists) fallback() else androidx.compose.material3.Button(onClick = {
        if (java.io.File(path).isDirectory) launchGameFromUi(context, path, entry = game)
        else { exists = false; Toast.makeText(context, "游戏目录已移动，请重新关联", Toast.LENGTH_SHORT).show() }
    }) { Text("开始游戏") }
}
