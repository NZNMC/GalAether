package com.galstruo.app.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.archive.SmartArchive
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadRecord
import com.galstruo.app.data.download.DownloadState
import com.galstruo.app.data.download.DownloadTask
import com.galstruo.app.ui.components.DownloadIcon
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.components.EmptyState
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.Sp
import com.galstruo.app.ui.components.pressScale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText

/**
 * 下载管理:集中管理所有下载。
 * - 下载中:进度 + 取消
 * - 下载失败:重试 / 删除
 * - 已完成:安装(APK)/ 保存到下载目录 / 打开下载目录 / 删除
 * 记录持久化在本地,重启 App 后依然可见。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen() {
    val context = LocalContext.current
    val tasks by DownloadManager.tasks.collectAsStateWithLifecycle()
    val records by DownloadManager.records.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<DownloadRecord?>(null) }
    // 清空已完成记录确认框
    var clearConfirm by remember { mutableStateOf(false) }
    // 已完成区的版本类型筛选
    var doneFilter by remember { mutableStateOf<String?>(null) }

    val active = tasks.values.filter {
        it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING
    }
    val errorRecords = records.filter { it.state == "ERROR" && tasks[it.id]?.state !in listOf(
        DownloadState.QUEUED, DownloadState.DOWNLOADING
    ) }
    val doneRecords = records.filter { it.state == "DONE" && tasks[it.id]?.state !in listOf(
        DownloadState.QUEUED, DownloadState.DOWNLOADING
    ) }
    val shownDone = doneRecords.filter { doneFilter == null || it.typeLabel == doneFilter }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        if (active.isEmpty() && errorRecords.isEmpty() && doneRecords.isEmpty()) {
            Column {
                // 标题也是滚动内容，但空态没有列表，所以直接排
                ScrollTitle(
                    title = "下载",
                    subtitle = "还没有下载记录",
                    modifier = Modifier.padding(top = scrollTitleTopPadding()),
                )
                EmptyState(
                    icon = DownloadIcon,
                    title = "还没有下载记录",
                    subtitle = "去游戏详情页的「下载资源」区,点「下载」后就会出现在这里",
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    // 标题进列表当第一项，所以顶部只要状态栏高度 —— 没有固定栏，没有白条
                    top = scrollTitleTopPadding(),
                    bottom = contentBottomInset(),
                ),
                verticalArrangement = Arrangement.spacedBy(Sp.item),
            ) {
                item(key = "title") {
                    ScrollTitle(
                        title = "下载",
                        subtitle = buildString {
                            if (active.isNotEmpty()) append("${active.size} 个进行中")
                            if (doneRecords.isNotEmpty()) {
                                if (isNotEmpty()) append(" · ")
                                append("已完成 ${doneRecords.size} 个")
                            }
                        }.ifBlank { null },
                    )
                }
                if (active.isNotEmpty()) {
                    item { SectionTitle("下载中 · ${active.size}") }
                    items(active, key = { it.id }) { task ->
                        ActiveRow(task, Modifier.animateItem())
                    }
                }
                if (errorRecords.isNotEmpty()) {
                    item { SectionTitle("下载失败 · ${errorRecords.size}") }
                    items(errorRecords, key = { it.id }) { rec ->
                        ErrorRow(rec, onDelete = { deleteTarget = rec }, modifier = Modifier.animateItem())
                    }
                }
                if (doneRecords.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionTitle("已完成 · ${doneRecords.size}", Modifier.weight(1f))
                            TextButton(onClick = { clearConfirm = true }) {
                                Text("清空", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            DoneFilterChip("全部", doneFilter == null) { doneFilter = null }
                            doneRecords.map { it.typeLabel }.distinct().forEach { type ->
                                DoneFilterChip(type, doneFilter == type) { doneFilter = type }
                            }
                        }
                    }
                    items(shownDone, key = { it.id }) { rec ->
                        DoneRow(
                            context, rec,
                            onDelete = { deleteTarget = rec },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }

    }

    deleteTarget?.let { rec ->
        // 每次弹窗都重新查一次磁盘,不用 remember(rec) 缓存 ——
        // 用户可能刚用文件管理器删掉了文件,而 rec 对象没变。
        val fileExists = remember(rec, deleteTarget) { DownloadManager.recordFile(rec).exists() }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这条记录?") },
            text = {
                // 注意 if/else 的优先级:以前这样写会让 else 分支拼接两段、
                // if 分支只拼一段,文件存在时第二句提示就丢了
                val existsLine = if (fileExists) {
                    "将同时删除应用目录里的下载文件。"
                } else {
                    "文件已不在应用目录中。"
                }
                Text(
                    "${rec.fileName}\n\n$existsLine\n" +
                        "已复制到下载目录 / 已解压到模拟器目录的文件不受影响。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    DownloadManager.removeRecord(rec.url)
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            title = { Text("清空所有已完成记录?") },
            text = {
                Text(
                    "将删除 ${doneRecords.size} 条已完成记录,应用目录里未归档的下载文件也会一并删除。" +
                        "已复制到下载目录 / 已解压到模拟器目录的文件不受影响。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    DownloadManager.clearDoneRecords()
                    clearConfirm = false
                }) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(top = 8.dp),
    )
}

@Composable
private fun ActiveRow(task: DownloadTask, modifier: Modifier = Modifier) {
    // ============================================================
    // 为什么不用 Card
    // ============================================================
    //
    // 项目规范（item-group 契约 v5+v6）明确：列表项不套外容器、不加白色填充、
    // 不加阴影、不加分隔线，纯靠留白分组。
    //
    // 之前这里是 `Card(shape = com.kyant.shapes.RoundedRectangle(cornerRadius = 24.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))` —— 24dp 圆角的
    // 卡片在列表里会形成一个个"孤岛"，而且卡片的白底和页面底色不一致时
    // 会产生用户之前抱怨的"色块分割感"。
    //
    // 现在改成无容器的行：左边图标块、中间信息、右边操作。
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.wide, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // ---- 类型图标 ----
            Box(
                Modifier
                    .size(38.dp)
                    .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 10.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    com.galstruo.app.ui.components.DownloadIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }

            Spacer(Modifier.width(Sp.item))

            Column(Modifier.weight(1f)) {
                Text(
                    task.fileName,
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 类型标签 —— 让用户一眼分出"网盘"和"直链"
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            task.typeLabel,
                            style = AppText.metaTiny,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        buildString {
                            append("${(task.progress * 100).toInt()}%")
                            if (task.totalBytes > 0) {
                                append(" · ")
                                append(formatSize(task.downloadedBytes))
                                append("/")
                                append(formatSize(task.totalBytes))
                            }
                        },
                        style = AppText.metaTiny,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ---- 取消 ----
            Box(
                Modifier
                    .size(32.dp)
                    .clip(com.kyant.shapes.RoundedRectangle(cornerRadius = 8.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous))
                    .springClickable(pressScale = 0.86f) {
                        DownloadManager.cancel(task.id)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "取消下载",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // ---- 进度条（细，压在信息下方）----
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(task.progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun ErrorRow(rec: DownloadRecord, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Card(shape = com.kyant.shapes.RoundedRectangle(cornerRadius = 24.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous), modifier = modifier.pressScale()) {
        Row(
            Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    rec.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${rec.typeLabel} · ${rec.error ?: "下载失败"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = { DownloadManager.retryRecord(rec) }) { Text("重试") }
            TextButton(onClick = onDelete) { Text("删除") }
        }
    }
}

@Composable
private fun DoneRow(
    context: Context,
    rec: DownloadRecord,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val file = remember(rec) { DownloadManager.recordFile(rec) }
    val fileExists = remember(rec) { file.exists() }
    val isApk = rec.typeLabel.contains("安卓") || rec.fileName.endsWith(".apk", true)
    val timeText = remember(rec) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(rec.time))
    }

    Card(
        shape = com.kyant.shapes.RoundedRectangle(cornerRadius = 24.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
        modifier = modifier.pressScale(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                rec.fileName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TypeChip(rec.typeLabel)
                Text(
                    formatSize(rec.fileSize),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    timeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    rec.archived -> "已归档:文件在下载目录或模拟器目录"
                    fileExists -> "文件保存在应用下载目录"
                    else -> "源文件已删除"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isApk && fileExists) {
                    Button(onClick = { SmartArchive.installApk(context, file) }) { Text("安装") }
                }
                if (!isApk && !rec.archived && fileExists) {
                    Button(onClick = {
                        val task = DownloadTask(rec.id, rec.fileName, rec.typeLabel, rec.url)
                        Toast.makeText(context, SmartArchive.saveToDownloads(context, task), Toast.LENGTH_SHORT).show()
                    }) { Text("保存到下载目录") }
                }
                if (rec.archived) {
                    OutlinedButton(onClick = { openDownloadsFolder(context) }) { Text("打开下载目录") }
                }
                OutlinedButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
private fun DoneFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .pressScale()
            .clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun TypeChip(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/**
 * 打开下载目录(文件管理器),逐级兜底:
 * 1. 选了自选目录 → 直接打开它
 * 2. 否则打开系统下载目录(部分手机不支持,会抛异常)
 * 3. 都不行 → 退回系统文件夹选择器,并定位到下载目录
 */
private fun openDownloadsFolder(context: Context) {
    val treeUri = DownloadDir.treeUri
    try {
        val intent = treeUri?.let { uri ->
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } ?: Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return
    } catch (e: Exception) {
        // 落到下面的文件夹选择器兜底
    }
    try {
        context.startActivity(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        "primary:Download",
                    ),
                )
            }
        )
    } catch (e: Exception) {
        Toast.makeText(context, "无法打开下载目录,请用系统文件管理器查看", Toast.LENGTH_SHORT).show()
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
