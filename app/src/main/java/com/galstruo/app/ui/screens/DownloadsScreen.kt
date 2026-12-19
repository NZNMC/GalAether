package com.galstruo.app.ui.screens

import com.galstruo.app.ui.kit.contentWidthLimit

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
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * 下载管理:集中管理所有下载。
 * - 下载中:进度 + 取消
 * - 下载失败:重试 / 删除
 * - 已完成:安装(APK)/ 保存到下载目录 / 打开下载目录 / 删除
 * 记录持久化在本地,重启 App 后依然可见。
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
@Composable
fun DownloadsScreen(
    /**
     * 点下载卡片跳回游戏详情页。
     *
     * ## 用户报的 bug：「下载页面点不进游戏详情页」
     *
     * 根因不是 UI 少了点击，而是**下载记录里没有游戏身份** ——
     * `DownloadRecord` 只存了 `fileName` 和 `url`，
     * 从「xxx.7z」这种文件名反推不出是哪个游戏。
     *
     * 现在 `DownloadRecord` 加了 `gid` / `gameName`（下载时从详情页带进来），
     * 老记录这两个字段是 null，此时卡片不可点 —— 这比点了跳到错误页面好。
     */
    onOpenGame: ((gid: Long, gameName: String?) -> Unit)? = null,
) {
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

    Box(Modifier.fillMaxSize().background(pageBackground).contentWidthLimit(840.dp)) {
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
                    // ============================================================
                    // 水平内边距（用户报：「卡片靠近屏幕边缘」「已完成三个字靠近屏幕边缘」）
                    // ============================================================
                    //
                    // 之前这里只有 top 和 bottom，**没有 horizontal** ——
                    // Card 在 LazyColumn 里默认 fillMaxWidth，于是卡片的圆角
                    // 直接贴到屏幕左右边缘，看起来像被切掉。
                    //
                    // 用 Sp.gutter（16dp）是全 App 统一的屏幕水平留白 token。
                    // 注意标题「下载」和 SectionTitle「已完成 · N」也在同一个
                    // LazyColumn 里，所以这一改它们也跟着有边距了 ——
                    // 用户提到的「已完成三个字靠近屏幕边缘」正是这个原因。
                    start = Sp.gutter,
                    end = Sp.gutter,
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
                            // 有来源游戏才给入口 —— gid 是下载时从详情页带进来的，
                            // 旧记录没有，此时按钮不出现（避免点了跳错页）
                            onOpenGame = if (onOpenGame != null && rec.hasGame) {
                                {
                                    onOpenGame(rec.gid!!, rec.gameName)
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

    }

    deleteTarget?.let { rec ->
        // 每次弹窗都重新查一次磁盘,不用 remember(rec) 缓存 ——
        // 用户可能刚用文件管理器删掉了文件,而 rec 对象没变。
        val fileExists = remember(rec, deleteTarget) { DownloadManager.privateFile(rec).exists() }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除这条记录?") },
            text = {
                // 注意 if/else 的优先级:以前这样写会让 else 分支拼接两段、
                // if 分支只拼一段,文件存在时第二句提示就丢了
                val existsLine = if (fileExists) {
                    "将同时删除应用自己文件夹里的这份下载文件。"
                } else {
                    "应用自己的文件夹里已经没有这个文件了。"
                }
                Text(
                    "${rec.fileName}\n\n$existsLine\n" +
                        "已保存到你选的下载目录（或系统「下载」文件夹）的文件、已解压出来的游戏都不受影响。"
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
                        "已保存到你选的下载目录（或系统「下载」文件夹）的文件、已解压出来的游戏都不受影响。"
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
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = com.galstruo.app.ui.SizedPart("分区标题") {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(top = 8.dp),
    )
}

@Composable
private fun ActiveRow(task: DownloadTask, modifier: Modifier = Modifier) = com.galstruo.app.ui.SizedPart("下载任务") {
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
                            .clip(com.galstruo.app.ui.theme.Radius.continuous(4.dp))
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
                            if (task.state == DownloadState.QUEUED) {
                                append(if (task.retryNumber > 0) "网络中断 · 等待重连" else "排队中")
                            } else if (task.totalBytes > 0) append((task.progress * 100).toInt()).append("%")
                            else append(formatSize(task.downloadedBytes))
                            if (task.bytesPerSecond > 0) append(" · ").append(formatSize(task.bytesPerSecond)).append("/s")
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
            //
            // ★ 修：32dp 的命中区 → 视觉仍 32dp，命中区 48dp
            //
            // 旧写法 `.size(32.dp).springClickable{...}` —— 可点区域只有 32dp，
            // 而这是「取消下载」这种**必须点得准**的操作（点歪了下载继续跑）。
            // 现在外层 48dp 命中盒包住 32dp 的视觉块。
            //
            // 注意 `springClickable` 放在视觉块上、还是命中盒上：
            // 必须放命中盒上 —— 放视觉块上的话，命中区就还是 32dp。
            Box(
                Modifier
                    .size(48.dp)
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
                .clip(com.galstruo.app.ui.theme.Radius.continuous(2.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(task.progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(com.galstruo.app.ui.theme.Radius.continuous(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun ErrorRow(rec: DownloadRecord, onDelete: () -> Unit, modifier: Modifier = Modifier) = com.galstruo.app.ui.SizedPart("失败记录") {
    // ============================================================
    // ★ 修：Row 里「长文件名 + 重试 + 删除」抢空间
    // ============================================================
    //
    // 旧写法：
    // ```
    // Card { Row(Modifier.padding(start = 16.dp, ...)) {   // ← 只有 start，没有 end
    //     Column(weight(1f)) { Text(文件名); Text(错误原因) }
    //     TextButton("重试")                                  // ~62dp
    //     TextButton("删除")                                  // ~62dp
    // }}
    // ```
    //
    // 两个问题：
    // 1. **`padding` 只给了 start，没有 end** —— 右侧「删除」按钮的文字
    //    紧贴 Card 的右边界，圆角处会被裁掉半个字（120dp 圆角 24dp，
    //    按钮文字离边界 0dp 时正好落在弧线上）。
    // 2. 两个 TextButton 没有 weight，溢出时先压 weight 兄弟，
    //    文件名被压到只剩 "…"，错误原因（往往是最关键的信息，如
    //    "403 Forbidden" / "空间不足"）会被压成空白。
    //
    // 修法：补齐 end padding，并给两个按钮 `softWrap=false`
    // 保证按钮文字不被压成竖排；文件名/错误原因保持 weight(1f) 吃剩余空间。
    Card(shape = com.kyant.shapes.RoundedRectangle(cornerRadius = 24.dp, style = com.kyant.shapes.RoundedCornerStyle.Continuous), modifier = modifier.pressScale()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = { DownloadManager.retryRecord(rec) }) {
                Text("重试", maxLines = 1, softWrap = false)
            }
            TextButton(onClick = onDelete) {
                Text("删除", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DoneRow(
    context: Context,
    rec: DownloadRecord,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** 有来源游戏时给个「看详情」入口 */
    onOpenGame: (() -> Unit)? = null,
) = com.galstruo.app.ui.SizedPart("已下载") {
    val file = remember(rec) { DownloadManager.recordFile(rec) }
    val fileExists = remember(rec) { file.exists() }
    // 只通过系统文件夹选择器保存时没有真实路径，只有 content:// 地址，要单独问系统
    val savedUriExists = remember(rec) { rec.savedPath == null && uriStillExists(context, rec) }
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
            // ---- 来源游戏（用户报：下载页点不进详情页）----
            //
            // 正数 gid：可点的「来自 xxx」，点了进详情页。
            // 负数 gid（游戏库里「未识别」的本地条目）：没有详情页，
            // 只显示一行灰色、点不动的「来自 xxx」，告诉用户它挂在哪个条目上。
            // 旧记录没有 gid（那时还没存）→ 不显示。
            if (rec.linksLibrary && !rec.gameName.isNullOrBlank()) {
                Text(
                    "来自「${rec.gameName}」",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (rec.hasGame) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (rec.hasGame && onOpenGame != null) {
                        Modifier.clickable(onClick = onOpenGame)
                    } else {
                        Modifier
                    },
                )
                Spacer(Modifier.height(6.dp))
            }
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
                    rec.savedPath != null && fileExists -> "已保存到：" + rec.savedPath
                    savedUriExists -> "已保存到你选的下载目录"
                    rec.savedPath != null || rec.savedUri != null -> "文件已被移走或删除了"
                    rec.archived -> "已保存到下载目录"
                    fileExists -> "文件在应用自己的文件夹里，可以点「保存到下载目录」"
                    else -> "源文件已删除"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // ---- 解压（1.7.2）：只有压缩包才有，下载完不自动解压，用户自己点 ----
            val canExtract = remember(rec) {
                com.galstruo.app.data.archive.ArchiveNames.showsExtractButton(rec.fileName) &&
                    (fileExists || rec.savedUri != null)
            }
            if (canExtract) {
                Spacer(Modifier.height(8.dp))
                com.galstruo.app.ui.components.ExtractProgressLine(rec.id)
            }
            Spacer(Modifier.height(8.dp))
            // ============================================================
            // ★ 修：底部这一排按钮以前没有滚动、没有换行、没有 weight
            // ============================================================
            //
            // 旧写法：
            // ```
            // Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            //     if (isApk && fileExists) Button("安装")               // ~64dp
            //     if (!isApk && !archived && fileExists)
            //         Button("保存到下载目录")                          // ~140dp
            //     if (archived) OutlinedButton("打开下载目录")          // ~140dp
            //     OutlinedButton("删除")                                // ~76dp
            // }
            // ```
            //
            // 最坏的组合是「保存到下载目录 + 删除」同时出现：
            // 140 + 8 + 76 = 224dp，Card 的内容宽只有
            // 360（屏） − 32（列表 horizontal padding）
            // − 32（Card 内部 padding 16×2）= 296dp —— 勉强够。
            // 但一旦系统字体放大（设置页有「大」档 + 无障碍可再放大），
            // 140dp 的按钮会变成 ~180dp，总宽 264dp+，
            // 加上 M3 Button 自带的 24dp 水平内容内边距，
            // **「删除」直接被推出 Card 右边界并裁掉** —— 用户点不到删除。
            //
            // 现在改成 `FlowRow`：宽度不够时自动换行到下一排。
            // 为什么不是 `horizontalScroll`：
            // 这一排是**终态动作**（安装/保存/删除），用户必须看全才知道有哪些选项；
            // 横滑会让最后一个按钮"藏起来"，反而更糟。
            // FlowRow 换行后所有按钮都可见、都点得到。
            androidx.compose.foundation.layout.FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
                if (canExtract) {
                    com.galstruo.app.ui.components.ExtractButton(rec.id)
                }
                OutlinedButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
private fun DoneFilterChip(label: String, selected: Boolean, onClick: () -> Unit) = com.galstruo.app.ui.SizedPart("筛选") {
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
 * 打开下载目录（文件管理器）。
 *
 * ## 之前为什么「点了没效果」（用户报的）
 *
 * 旧实现第一优先级是：
 * ```kotlin
 * Intent(ACTION_VIEW).setDataAndType(treeUri, MIME_TYPE_DIR)
 * ```
 * 也就是把 SAF 的 `content://...tree/...` URI 当成「要查看的东西」。
 *
 * **绝大多数文件管理器不支持这个**，包括 MT 管理器 ——
 * tree URI 是给 `DocumentFile` API 用的，不是给 `FileProvider` 那种
 * 文件浏览用的。系统会静默地什么都不做（或者闪一下又退回），
 * 于是在用户看来就是「点了没有效果」。
 *
 * ## 现在的策略（按成功率排序）
 *
 * 1. **已知真实路径** → `ACTION_VIEW` + `file://` + `resource/folder` MIME。
 *    MT 管理器、Solid Explorer、Mixplorer 都认这个。
 *    问题：Android 7+ 的 StrictMode 禁止暴露 `file://`，
 *    所以要 catch `FileUriExposedException` 后降级。
 *
 * 2. **只有 SAF tree URI** → 发 `ACTION_VIEW` 但用 `DocumentsContract`
 *    的标准 MIME，并**同时**给出 `EXTRA_INITIAL_URI` 提示。
 *    部分 ROM 的「文件」应用能吃这个。
 *
 * 3. **都不行** → 退化到 `ACTION_OPEN_DOCUMENT_TREE` 让用户自己选
 *    （至少能让他知道文件在哪）。
 *
 * 4. **连选择器都没有** → Toast 告诉他去哪找。
 *
 * ## 为什么不用 ACTION_GET_CONTENT
 * 它是「选文件」，不是「查看目录」，语义不对，且返回的 URI 也不是
 * 我们要打开的目录。
 */
/**
 * 只通过系统文件夹选择器保存的记录（没有真实路径，只有 content:// 地址）：
 * 问一下系统这个文件还在不在。查不到、权限没了，都当作不在。
 */
private fun uriStillExists(context: Context, rec: DownloadRecord): Boolean {
    val raw = rec.savedUri ?: return false
    return runCatching {
        DocumentFile.fromSingleUri(context, Uri.parse(raw))?.exists() == true
    }.getOrDefault(false)
}

private fun openDownloadsFolder(context: Context) {
    // ---- 策略 1：真实文件路径 + file:// ----
    //
    // 自选目录时如果能拿到真实路径，直接用路径打开 ——
    // 这是 MT 管理器唯一稳定认的方式。
    val realPath = DownloadDir.realPath
    if (!realPath.isNullOrBlank()) {
        val opened = try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        Uri.fromFile(File(realPath)),
                        "resource/folder",
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        } catch (_: Exception) {
            // FileUriExposedException（Android 7+）或没有能处理的应用
            false
        }
        if (opened) return
    }

    // ---- 策略 2：应用私有下载目录（真实路径，永远可读）----
    //
    // getExternalFilesDir(null)/downloads 是应用专属目录，
    // 不需要任何权限，路径一定存在且可访问。
    val appDownloads = File(context.getExternalFilesDir(null), "downloads")
    if (appDownloads.isDirectory) {
        val opened = try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.fromFile(appDownloads), "resource/folder")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        } catch (_: Exception) {
            false
        }
        if (opened) return
    }

    // ---- 策略 3：SAF tree URI（部分 ROM 吃）----
    val treeUri = DownloadDir.treeUri
    if (treeUri != null) {
        val opened = try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(treeUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            )
            true
        } catch (_: Exception) {
            false
        }
        if (opened) return
    }

    // ---- 策略 4：系统"下载"合集 ----
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "*/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        return
    } catch (_: Exception) {
        // 继续
    }

    // ---- 策略 5：让用户自己选目录（至少能定位）----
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
    } catch (_: Exception) {
        // 全挂了 —— 把路径告诉用户，让他手动去
        Toast.makeText(
            context,
            "找不到能打开文件夹的应用。文件在：${appDownloads.absolutePath}",
            Toast.LENGTH_LONG,
        ).show()
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
