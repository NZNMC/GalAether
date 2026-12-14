package com.galstruo.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.library.LibraryScanner
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 游戏库「扫描」面板。
 *
 * 用户在这里：
 * 1. 添加几个放游戏的文件夹（记在本机设置里，下次打开还在）
 * 2. 点「开始扫描」，把里面已经解压好的游戏一次放进游戏库
 * 3. 看一段大白话结果（加了几个、哪些认不出、哪些文件夹打不开）
 *
 * ## 为什么扫描中不让关面板
 * 扫描跑在这个面板自己的协程里。面板一关协程就被取消，
 * 用户会看到"扫了一半没结果"。所以扫描期间拦住下滑关闭和点外面关闭，
 * 并在界面上写明"别关掉"。
 *
 * ## 为什么只要读权限
 * 扫描只看文件夹里有什么，从不往里写。只申请读权限，用户更放心。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryScanSheet(
    scanDirs: List<String>,
    downloadUri: String,
    settings: SettingsStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanning by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // 扫描中拒绝收起（读的是最新的 scanning 值）
        confirmValueChange = { it != SheetValue.Hidden || !scanning },
    )

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            // 持久授权：重启应用后还能读这个文件夹
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            scope.launch { settings.addScanDir(uri.toString()) }
        }
    }

    fun startScan() {
        if (scanning || scanDirs.isEmpty()) return
        scanning = true
        val dirs = scanDirs.toList()
        scope.launch {
            val text = try {
                runLibraryScan(context, dirs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "扫描时出了点问题，没有扫完。请稍后再试一次。"
            }
            resultText = text
            scanning = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!scanning) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Sp.wide)
                .padding(bottom = Sp.chunk),
        ) {
            Text(
                "扫描游戏文件夹",
                style = AppText.section,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                "选几个放游戏的文件夹，一键把里面已经解压好的游戏放进游戏库。" +
                    "还是压缩包的游戏，要先点「解压」。",
                style = AppText.metaTiny,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Sp.base))

            val result = resultText
            when {
                result != null -> ScanResultBlock(
                    text = result,
                    onAgain = { resultText = null },
                    onDone = onDismiss,
                )

                scanning -> Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = Sp.base),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(Sp.base))
                    Column {
                        Text(
                            "正在扫描…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "游戏多的话要等一会儿，请别关掉这个页面",
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> FolderListBlock(
                    scanDirs = scanDirs,
                    downloadUri = downloadUri,
                    onRemove = { uri -> scope.launch { settings.removeScanDir(uri) } },
                    onAddDownload = { scope.launch { settings.addScanDir(downloadUri) } },
                    onPick = { runCatching { picker.launch(null) } },
                    onScan = ::startScan,
                )
            }
        }
    }
}

/** 文件夹列表 + 「添加文件夹」「开始扫描」两个按钮 */
@Composable
private fun FolderListBlock(
    scanDirs: List<String>,
    downloadUri: String,
    onRemove: (String) -> Unit,
    onAddDownload: () -> Unit,
    onPick: () -> Unit,
    onScan: () -> Unit,
) {
    if (scanDirs.isEmpty()) {
        Text(
            "还没有选文件夹。点下面的「添加文件夹」，选你放游戏的地方。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = Sp.item),
        )
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            scanDirs.forEach { uri ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(Sp.item))
                    Text(
                        scanFolderLabel(uri),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { onRemove(uri) }) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "不再扫这个文件夹",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    // 解压出来的游戏默认就在下载文件夹里，给个一键加入的捷径
    if (downloadUri.isNotBlank() && downloadUri !in scanDirs) {
        TextButton(onClick = onAddDownload) {
            Text("把下载文件夹也加进来")
        }
    }

    Spacer(Modifier.height(Sp.item))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Sp.item),
    ) {
        OutlinedButton(onClick = onPick, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("添加文件夹")
        }
        Button(
            onClick = onScan,
            enabled = scanDirs.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            Text("开始扫描")
        }
    }
}

/** 扫描结果：一段大白话 + 「再扫一次」「完成」 */
@Composable
private fun ScanResultBlock(text: String, onAgain: () -> Unit, onDone: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Spacer(Modifier.height(Sp.base))
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Sp.item),
    ) {
        OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f)) { Text("返回文件夹列表") }
        Button(onClick = onDone, modifier = Modifier.weight(1f)) { Text("完成") }
    }
}

/**
 * 真正干活：把记下的文件夹换成能直接读的路径，交给 LibraryScanner。
 *
 * 换不出路径的文件夹（有的文件管理器不给真实路径）单独告诉用户，
 * 不让它悄悄消失 —— 否则用户会以为"扫过了但里面没游戏"。
 */
internal suspend fun runLibraryScan(context: Context, dirs: List<String>): String {
    val resolved = withContext(Dispatchers.IO) {
        dirs.map { it to runCatching { resolveTreeUri(context, Uri.parse(it)) }.getOrNull() }
    }
    val roots = resolved.mapNotNull { it.second }
    val unreadable = resolved.filter { it.second == null }.map { scanFolderLabel(it.first) }
    val report = if (roots.isEmpty()) null else LibraryScanner.run(roots)
    return buildScanResultText(report?.summary(), unreadable)
}

/** 拼最终给用户看的话（单独抽出来方便测试） */
internal fun buildScanResultText(summary: String?, unreadable: List<String>): String = buildString {
    if (!summary.isNullOrBlank()) append(summary)
    if (unreadable.isNotEmpty()) {
        if (isNotEmpty()) append("\n")
        append("有 ").append(unreadable.size).append(" 个文件夹没法直接读取：")
        append(unreadable.joinToString("、") { "「$it」" })
        append("。可以换一个文件夹，或者在手机设置里给本应用打开「存储」（或「文件和媒体」）权限后再扫。")
    }
    if (isEmpty()) append("没在这些文件夹里找到能玩的游戏。")
}

/** 记下的文件夹 → 给人看的名字，例如「手机存储/Games」 */
internal fun scanFolderLabel(uriString: String): String {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return uriString
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
    return scanFolderLabelOf(uri.authority, docId) ?: (uri.lastPathSegment ?: uriString)
}

/**
 * 纯文字版（不碰安卓类，能单独测试）。
 *
 * - 手机存储：docId 形如 primary:Games/xxx
 * - 存储卡：docId 形如 1A2B-3C4D:Games
 * - 下载提供者：docId 形如 raw:/storage/emulated/0/Download/xx 或 msd:123
 */
internal fun scanFolderLabelOf(authority: String?, docId: String?): String? {
    if (docId.isNullOrBlank()) return null
    val colon = docId.indexOf(':')
    if (colon < 0) return if (authority?.contains("downloads") == true) "下载文件夹" else docId
    val volume = docId.substring(0, colon)
    val rel = docId.substring(colon + 1).trim('/')
    if (volume.equals("raw", ignoreCase = true)) {
        val inPhone = rel.removePrefix("storage/emulated/0").trim('/')
        return if (inPhone.isEmpty()) "手机存储" else "手机存储/$inPhone"
    }
    if (authority?.contains("downloads") == true) return "下载文件夹"
    val place = if (volume.equals("primary", ignoreCase = true)) "手机存储" else "存储卡"
    return if (rel.isEmpty()) place else "$place/$rel"
}
