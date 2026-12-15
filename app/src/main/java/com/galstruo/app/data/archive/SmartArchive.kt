package com.galstruo.app.data.archive

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.galstruo.app.GalAetherApp
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadPlacement
import com.galstruo.app.data.download.DownloadService
import com.galstruo.app.data.download.DownloadTask
import com.galstruo.app.data.library.DownloadGameResolver
import com.galstruo.app.data.library.ResolvedGame
import java.io.File

/**
 * 下载完成后的处理（1.7.2 起）。
 *
 * ## 处理策略
 * - **APK** → 留在应用私有目录，自动弹出安装界面（安装器要从这里读）
 * - **其他所有文件（压缩包也算）** → 搬到用户在设置里选的下载文件夹，
 *   具体怎么搬、失败怎么退见 [DownloadPlacement]
 *
 * ## 不再自动解压
 * 用户要求：「专门做一个解压按钮吧 免得下载完之后自带解压游戏太占空间」。
 * 解不解压由用户自己点「解压」按钮决定。以前那套「KRKR/ONS 解到模拟器目录」
 * 的逻辑也一起删掉了 —— 应用自带引擎，不依赖外部模拟器。
 *
 * 这里保留解压后要用到的两个工具：[flattenSingleWrapper]（剥掉压缩包里多套的
 * 一层文件夹）和 [linkExtractedToLibrary]（把解出的目录关联到游戏库）。
 */
object SmartArchive {

    // ============================================================
    // 下载完成 → 游戏库
    // ============================================================

    /**
     * 把下载完成的游戏登记进游戏库。
     *
     * 只在 `task.gid` 有效、且库里还没有这个 gid 时才创建。
     *
     * ## 为什么不更新已有条目
     * 用户可能在很久以前就玩过这个游戏（有进度、评分、时长），
     * 现在只是重新下了个资源。这时候覆盖成新记录 = 把他的历史抹掉。
     * 所以：**有就完全不动**。
     *
     * ## 为什么静默失败
     * 登记失败（JSON 写盘出错等）不应该影响下载本身的归档流程。
     * 用户要的是"文件下好了"，库记录是附带的便利。
     */
    private fun registerToLibrary(resolved: ResolvedGame?) {
        val r = resolved ?: return
        if (r.gid == 0L) return
        runCatching {
            val library = com.galstruo.app.data.library.LibraryStore
            if (library.find(r.gid) != null) return@runCatching
            // 封面必须带上 —— 不带的话游戏库里是一片灰块，认不出是哪个游戏
            library.upsert(r.toEntry())
        }
    }

    /**
     * 认定这个文件到底是哪部游戏。
     *
     * 用户报：「在命运石之门的资源页下了个别的游戏的资源，下载好之后游戏库显示的却是命运石之门」。
     * 规则见 [DownloadGameResolver]；认定结果写回下载记录，之后解压 / 关联游戏库都按它来。
     * 出任何错都退回「按发起下载的页面算」（和以前一样）。
     */
    private fun resolveGame(task: DownloadTask): Pair<DownloadTask, ResolvedGame?> {
        val resolved = runCatching { DownloadGameResolver.Live.resolveBlocking(task) }.getOrNull()
            ?: return task to null
        if (resolved.gid == task.gid && resolved.name == task.gameName && resolved.coverUrl == task.coverUrl) {
            return task to resolved
        }
        runCatching { DownloadManager.setRecordGame(task.url, resolved.gid, resolved.name, resolved.coverUrl) }
        return task.copy(gid = resolved.gid, gameName = resolved.name, coverUrl = resolved.coverUrl) to resolved
    }
    /** 下载完成时由 [DownloadManager] 在后台线程调用 */
    fun handleCompleted(id: String, completed: DownloadTask) {
        val context = GalAetherApp.appContext
        val pageTask = DownloadManager.tasks.value[id] ?: completed
        val src = DownloadManager.fileOf(pageTask)
        if (!src.exists()) {
            notify(context, pageTask, "下载完成，但文件找不到了")
            return
        }

        // 下载完成 → 自动加入游戏库（用户报：「下载过的 gal 游戏库不显示」）。
        // 已在库里就完全不动 —— 绝不覆盖用户填过的评分/进度/备注。
        // 先认定是哪部游戏（文件名明显是别的游戏时不再算到页面那部头上）
        val (task, resolved) = resolveGame(pageTask)
        registerToLibrary(resolved)

        try {
            if (task.fileName.endsWith(".apk", true)) {
                notifyInstall(context, task, src)
                installApk(context, src)
                return
            }
            notify(context, task, placeFile(context, task, src))
        } catch (e: Exception) {
            notify(context, task, "保存文件时出错：" + DownloadPlacement.describeError(e))
        }
    }

    /**
     * 把文件搬到用户选的文件夹并更新下载记录，返回给用户看的一句话。
     * 做磁盘 IO，必须在后台线程调用。
     */
    private fun placeFile(context: Context, task: DownloadTask, src: File): String {
        return when (val r = DownloadPlacement.place(context, src)) {
            is DownloadPlacement.Result.Placed -> {
                DownloadManager.markSaved(task.url, r.path, r.uri)
                buildString {
                    r.note?.let { append(it).append('\n') }
                    append("已保存到").append(r.where)
                    if (looksLikeArchive(task.fileName)) {
                        append("。想玩的话，到游戏库或「下载」页点「解压」")
                    }
                }
            }
            is DownloadPlacement.Result.KeptPrivate ->
                "文件暂时留在应用自己的文件夹里，可以在「下载」页重试保存。\n" + r.reason
        }
    }

    /**
     * 解压成功后，把目录登记到游戏库的 `localPath`。
     *
     * 这样用户在游戏库里直接就有「开始」按钮，不用再去详情页关联一次。
     *
     * 只在 `task.gid` 有效时做 —— 从别处发起的下载没有游戏身份。
     */
    internal fun linkExtractedToLibrary(task: DownloadTask, dir: File) {
        val gid = task.gid ?: return
        // 负数 = 「未识别」条目，也在游戏库里，照样挂上文件夹
        if (gid == 0L) return
        runCatching {
            val library = com.galstruo.app.data.library.LibraryStore
            val scan = com.galstruo.app.engine.GameScanner.scan(dir)
            // 条目不存在就先建（registerToLibrary 在 handleCompleted 开头已建过，
            // 这里是二次保险 —— 比如用户手动删了记录又重下）
            if (library.find(gid) == null) {
                library.upsert(
                    com.galstruo.app.data.library.LibraryEntry(
                        gid = gid,
                        name = task.gameName?.takeIf { it.isNotBlank() } ?: dir.name,
                        coverUrl = task.coverUrl?.takeIf { it.isNotBlank() },
                    )
                )
            }
            library.setLocalGame(
                gid = gid,
                path = dir.absolutePath,
                engineName = scan.engine.name,
                seed = com.galstruo.app.data.library.LibraryEntry(
                    gid = gid,
                    name = task.gameName?.takeIf { it.isNotBlank() } ?: dir.name,
                    coverUrl = task.coverUrl?.takeIf { it.isNotBlank() },
                ),
            )
        }
    }

    /**
     * 剥掉单层包裹目录。
     *
     * ## 为什么需要
     * galgame 压缩包几乎都套一层同名文件夹：
     * ```
     * 游戏名.rar
     *   └── 游戏名/
     *         ├── data.xp3      ← 引擎特征文件在第二层
     *         └── startup.tjs
     * ```
     * 解到 `targetDir` 后是 `targetDir/游戏名/data.xp3`，
     * 而引擎扫描要的是 `targetDir/data.xp3`。
     *
     * ## 什么时候剥
     * 三个条件同时满足才剥：
     * 1. `targetDir` 下**只有一个**子目录
     * 2. `targetDir` 下**没有任何文件**（有文件说明这层本身就是游戏根）
     * 3. 那个子目录的名字不等于 targetDir 的名字（防自我递归）
     *
     * 只剥一层 —— 有些游戏（BGI 的 `system/`、AliceSoft 的 `data/`）
     * 本身就有必要的子目录，多剥会破坏结构。
     *
     * @return 实际可用的游戏根目录（剥了就是子目录，没剥就是原目录）
     */
    internal fun flattenSingleWrapper(dir: File): File {
        return try {
            val children = dir.listFiles() ?: return dir
            val dirs = children.filter { it.isDirectory }
            val files = children.filter { it.isFile }
            if (dirs.size != 1 || files.isNotEmpty()) return dir

            val inner = dirs.first()
            // 把 inner 的内容逐个移到 dir 下
            val innerChildren = inner.listFiles() ?: return dir
            var moved = 0
            for (child in innerChildren) {
                val dest = File(dir, child.name)
                if (dest.exists()) continue   // 不覆盖（理论上不会冲突）
                if (child.renameTo(dest)) {
                    moved++
                }
            }
            // 只有真的搬空了才算剥成功
            if (moved > 0 && (inner.listFiles()?.isEmpty() != false)) {
                inner.delete()
                dir
            } else {
                // 搬不动（跨挂载点 rename 失败）→ 就用内层当根
                inner
            }
        } catch (_: Exception) {
            dir
        }
    }
    internal fun formatBytes(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
        bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
    /**
     * 下载页「保存到下载目录」按钮：文件还留在应用私有目录时（上次保存失败），
     * 再试一次搬到用户选的文件夹。返回给用户看的一句话。
     */
    fun saveToDownloads(context: Context, task: DownloadTask): String {
        val src = DownloadManager.fileOf(task)
        if (!src.exists()) return "文件已经不在应用文件夹里了"
        return try {
            placeFile(context, task, src)
        } catch (e: Exception) {
            "保存失败：" + DownloadPlacement.describeError(e)
        }
    }

    /** 界面"安装"按钮:唤起安装器(未开启"安装未知应用"时先跳设置) */
    fun installApk(context: Context, apk: File) {
        if (!apk.exists()) return
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            val settings = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settings)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    private fun notifyInstall(context: Context, task: DownloadTask, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        notify(context, task, "下载完成,点击安装", installIntent)
    }

    private fun notify(context: Context, task: DownloadTask, text: String, contentIntent: Intent? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val pending = contentIntent?.let {
            PendingIntent.getActivity(
                context, task.id.hashCode(), it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val builder = NotificationCompat.Builder(context, DownloadService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(task.fileName)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        pending?.let { builder.setContentIntent(it) }
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.notify(task.id.hashCode(), builder.build())
    }
}
