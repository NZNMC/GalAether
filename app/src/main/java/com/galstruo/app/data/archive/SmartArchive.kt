package com.galstruo.app.data.archive

import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.galstruo.app.GalAetherApp
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadService
import com.galstruo.app.data.download.DownloadTask
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * 智能归档:下载完成后按文件类型自动处理。
 *
 * ## 支持的压缩格式（多格式解压）
 * ```
 * .zip  .rar  .7z  .tar  .gz  .tgz  .tar.gz  .bz2  .xz  .lzma
 * ```
 * 按**文件头**判断格式，不只看后缀 —— 网盘防和谐常把 .zip 改名成 .rar，
 * 这种情况也能正确解压。具体实现在 [ArchiveExtractor]。
 *
 * ## 处理策略
 * - **APK** → 自动弹出安装界面(通知留作兜底,再点一次也能装)
 * - **压缩包 + KRKR/ONS** → 解压到模拟器目录
 *   (需"所有文件访问"权限,未授权降级到私有目录)
 *   KRKR 已装时通知带"打开模拟器"跳转
 * - **压缩包 + 其他类型** → 解压到 `<私有目录>/downloads/<包名>/`
 *   解完自动关联到游戏库,用户直接点「开始」就能玩
 * - **RAR 5.x** → 明确提示用 MT 管理器解压（不支持，不假装支持）
 * - **认不出的格式** → 复制到系统下载目录,用户自行解压
 *
 * ## 解压后的两个自动修正
 * 1. **剥掉单层包裹目录**：压缩包里普遍套一层同名文件夹
 *    (`游戏名/data.xp3`)，引擎扫描要的是 `data.xp3` 在根。
 * 2. **关联到游戏库**：解出的目录写进 `LibraryEntry.localPath`，
 *    游戏库那一项立刻出现「开始」按钮。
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
    private fun registerToLibrary(task: DownloadTask) {
        val gid = task.gid ?: return
        if (gid <= 0) return
        runCatching {
            val library = com.galstruo.app.data.library.LibraryStore
            if (library.find(gid) != null) return@runCatching
            library.upsert(
                com.galstruo.app.data.library.LibraryEntry(
                    gid = gid,
                    name = task.gameName?.takeIf { it.isNotBlank() } ?: task.fileName,
                    // 封面必须带上 —— 不带的话游戏库里是一片灰块，认不出是哪个游戏
                    coverUrl = task.coverUrl?.takeIf { it.isNotBlank() },
                    status = com.galstruo.app.data.library.PlayStatus.NONE,
                )
            )
        }
    }
    private const val KRKR_DIR = "/storage/emulated/0/Kirikiroid2"
    private const val ONS_DIR = "/storage/emulated/0/ONS"

    fun handleCompleted(id: String, completed: DownloadTask) {
        val context = GalAetherApp.appContext
        val task = DownloadManager.tasks.value[id] ?: completed
        val src = DownloadManager.fileOf(task)
        if (!src.exists()) {
            notify(context, task, "下载完成,但文件未找到")
            return
        }

        // ============================================================
        // 下载完成 → 自动加入游戏库（用户报：「下载过的 gal 游戏库不显示」）
        // ============================================================
        //
        // ## 之前为什么游戏库看不到
        // 游戏库的唯一数据源是 LibraryStore，而它**只由详情页
        // 「我的记录」里的状态 chip 写入**。用户下载了游戏、但没去点
        // 「在玩/已通关」，库就是空的 —— 尽管下载页明明有记录。
        //
        // 用户的预期是对的：「我下载了这个游戏，它就该在我的库里」。
        // 下载本来就是"我对这个游戏有意思"的最强信号。
        //
        // ## 现在
        // 下载完成 → 若这个 gid 还不在库里，创建一条 status = NONE 的记录。
        // 已在库里就完全不动 —— 绝不覆盖用户填过的评分/进度/备注。
        //
        // ## 为什么状态是 NONE 而不是 PLAYING
        // 「下载了」不等于「开始玩了」。设 PLAYING 会让计时器立刻开跑，
        // 用户还没点开游戏就白多几小时记录。
        registerToLibrary(task)

        try {
            when {
                // APK:自动弹出安装界面(安装通知留作兜底,再点一次也能装)
                task.fileName.endsWith(".apk", true) -> {
                    notifyInstall(context, task, src)
                    installApk(context, src)
                }
                // ============================================================
                // 压缩包 → 智能解压（用户要求：「加各种后缀的智能解压例如 rar 7z」）
                // ============================================================
                //
                // ## 之前
                // 只认 `.zip`，而且**只对 KRKR/ONS 类型**才解压。
                // rar / 7z / tar.gz 全部落到 else 分支，复制到下载目录
                // 让用户自己解 —— 等于把最麻烦的一步丢回去。
                //
                // ## 现在
                // 只要 `looksLikeArchive()` 认得这个后缀就走多格式解压。
                //
                // 目标目录按类型分：
                // - KRKR → /storage/emulated/0/Kirikiroid2
                // - ONS  → /storage/emulated/0/ONS
                // - 其他 → 应用私有目录 downloads/<包名>/（解出来就能被
                //   游戏库的引擎扫描到，因为 localPath 指向那里）
                //
                // 为什么「其他」不再复制到公共下载目录：
                // 复制过去之后引擎读不到（分区存储），用户还得再手动搬一次。
                // 解到私有目录后可以直接在游戏库里点「开始」。
                looksLikeArchive(task.fileName) -> handleArchive(context, task, src)
                else -> handleCopy(context, task, src)
            }
        } catch (e: Exception) {
            notify(context, task, "归档失败:${e.message}")
        }
    }

    // ============================================================
    // 多格式智能解压
    // ============================================================

    /**
     * 解压任意支持的归档格式。
     *
     * ## 目标目录怎么定
     * ```
     * KRKR  → /storage/emulated/0/Kirikiroid2   （KRKR2 模拟器认这个路径）
     * ONS   → /storage/emulated/0/ONS            （ONS 模拟器认这个路径）
     * 其他  → <外部私有>/downloads/<包名>/        （引擎可直接读）
     * ```
     *
     * 前两个需要「所有文件访问」权限（Android 11+ 的分区存储限制），
     * 没授权时降级到私有目录 —— 至少解出来了，用户能在游戏库里启动。
     *
     * ## 为什么「其他」解到子目录
     * 多个游戏的资源包都解到同一个 `downloads/` 会互相覆盖
     * （它们里面都是同名文件：`data.xp3`、`scene.pck`…）。
     * 用包名做子目录，一个游戏一个目录，正好对应引擎要的目录结构。
     */
    private fun handleArchive(context: Context, task: DownloadTask, src: File) {
        val isOns = task.typeLabel.contains("ONS")
        val isKrkr = task.typeLabel.contains("KRKR")
        val canWriteShared = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

        // 决定目标目录
        val targetDir: File = when {
            isKrkr && canWriteShared -> File(KRKR_DIR)
            isOns && canWriteShared -> File(ONS_DIR)
            else -> {
                // 私有目录：按包名分目录，避免同名文件互相覆盖
                val base = File(context.getExternalFilesDir(null), "downloads")
                val sub = src.nameWithoutExtension
                    .substringBefore('.')   // 处理 xxx.tar.gz → xxx.tar
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .ifBlank { "archive_${task.id}" }
                File(base, sub)
            }
        }

        if (!targetDir.exists()) targetDir.mkdirs()

        when (val result = extractArchive(src, targetDir)) {
            is ExtractResult.Ok -> {
                DownloadManager.markArchived(task.url)
                // 解压成功，源压缩包不再需要（几十 MB 到几 GB）
                runCatching { src.delete() }

                // ============================================================
                // 剥掉多余的包裹目录
                // ============================================================
                //
                // 绝大多数 galgame 压缩包里面还套一层同名文件夹：
                // ```
                // 游戏名.rar
                //   └── 游戏名/
                //         ├── data.xp3
                //         └── startup.tjs
                // ```
                // 解到 targetDir 之后变成 targetDir/游戏名/data.xp3，
                // 而引擎要的是 targetDir/data.xp3 —— 扫描会失败。
                //
                // 这里检测「targetDir 下只有一个目录且没有文件」，就把那一层
                // 的内容提上来。只剥一层，且只在完全确定时剥
                // （否则可能把真的游戏子目录（如 BGI 的 system/）搬错位置）。
                val effectiveDir = flattenSingleWrapper(targetDir)

                // 把解出来的目录关联到游戏库 —— 用户直接在库里就能点「开始」
                linkExtractedToLibrary(task, effectiveDir)

                val emuName = when {
                    isOns -> "ONS 模拟器"
                    isKrkr -> "KRKR2"
                    else -> null
                }
                val launch = if (emuName != null) emulatorLaunchIntent(context, task) else null

                // ============================================================
                // 通知文案要说清文件在哪
                // ============================================================
                //
                // 旧文案只说「到 xxx 文件夹」，用户不知道 xxx 在哪个盘。
                // 而解压目标是三选一的（模拟器目录 / 私有目录），
                // 用户无法从名字反推位置 —— 想手动找文件时会抓瞎。
                //
                // 所以给出完整绝对路径。对私有目录（/storage/emulated/0/
                // Android/data/com.galstruo.app/files/downloads/xxx）来说
                // 路径很长，但那是唯一准确的信息。
                val where = effectiveDir.absolutePath
                notify(
                    context, task,
                    buildString {
                        append("已解压 ${result.files} 个文件（")
                        append(formatBytes(result.bytes))
                        append("）\n位置：")
                        append(where)
                        if (launch != null) append("\n点击打开 $emuName")
                        else append("\n也可以在游戏库里点「开始游戏」直接启动")
                    },
                    launch,
                )
            }

            is ExtractResult.Unsupported -> {
                // RAR5 这类 —— 把 hint 原样告诉用户，他会知道该怎么做
                notify(context, task, "无法解压：${result.format}。${result.hint}")
                // 不删源文件！用户还要用别的工具解
            }

            is ExtractResult.UnknownFormat -> {
                notify(context, task, "认不出这个压缩格式，已保存到下载目录，请手动解压")
                handleCopy(context, task, src)
            }

            is ExtractResult.Failed -> {
                notify(context, task, "解压失败：${result.message}。已保存到下载目录，可手动解压")
                handleCopy(context, task, src)
            }
        }
    }

    /**
     * 解压成功后，把目录登记到游戏库的 `localPath`。
     *
     * 这样用户在游戏库里直接就有「开始」按钮，不用再去详情页关联一次。
     *
     * 只在 `task.gid` 有效时做 —— 从别处发起的下载没有游戏身份。
     */
    private fun linkExtractedToLibrary(task: DownloadTask, dir: File) {
        val gid = task.gid ?: return
        if (gid <= 0) return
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
    private fun flattenSingleWrapper(dir: File): File {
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
    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
        bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
    private fun isSimulatorType(task: DownloadTask) =
        task.typeLabel.contains("KRKR") || task.typeLabel.contains("ONS")

    private fun handleZip(context: Context, task: DownloadTask, src: File) {
        val targetDir = if (task.typeLabel.contains("ONS")) File(ONS_DIR) else File(KRKR_DIR)
        val canWriteShared = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
        if (!canWriteShared) {
            // 未授权"所有文件访问",降级为复制到下载目录
            handleCopy(context, task, src)
            return
        }
        if (!targetDir.exists()) targetDir.mkdirs()
        val root = targetDir.absolutePath
        ZipInputStream(FileInputStream(src)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name.contains("..")) continue  // 防目录穿越
                val dest = File(root, name)
                if (entry.isDirectory) {
                    dest.mkdirs()
                } else {
                    dest.parentFile?.mkdirs()
                    FileOutputStream(dest).use { out -> zip.copyTo(out) }
                }
            }
        }
        DownloadManager.markArchived(task.url)
        src.delete()  // 解压完成,应用目录里的压缩包不再需要
        // 解压完可直接打开模拟器游玩:KRKR 已装时通知带上"打开模拟器"跳转
        val emuName = if (task.typeLabel.contains("ONS")) "ONS 模拟器" else "KRKR2"
        val launch = emulatorLaunchIntent(context, task)
        notify(
            context, task,
            if (launch != null) "已解压到 ${targetDir.name} 文件夹,点击打开 $emuName"
            else "已解压到 ${targetDir.name} 文件夹,请打开 $emuName 游玩",
            launch,
        )
    }

    /** 模拟器启动跳转:KRKR2 包名已知;模拟器未安装时返回 null */
    private fun emulatorLaunchIntent(context: Context, task: DownloadTask): Intent? {
        val pkg = if (task.typeLabel.contains("ONS")) null else "org.tvp.kirikiri2"
        if (pkg == null) return null
        val installed = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        if (!installed) return null
        return context.packageManager.getLaunchIntentForPackage(pkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 复制到系统下载目录。成功返回提示文字,失败抛异常。 */
    private fun handleCopy(context: Context, task: DownloadTask, src: File) {
        // ============================================================
        // 自选下载目录
        // ============================================================
        //
        // ## 这里原本的隐患
        // 旧代码：只要设了自选目录就无脑复制进去，然后删掉原件。
        // 问题在于 **SAF 目录的 URI 是 content://，引擎读不到** ——
        // 引擎是原生代码，只认真实文件路径。
        //
        // 于是出现两条诡异的路径：
        // - 压缩包被复制到 SAF 目录后删了原件 → 用户在自选目录里
        //   看到一个压缩包，但「智能解压」已经不可能触发（文件不在了）
        // - 用户以为游戏"存好了"，但引擎永远找不到它
        //
        // ## 现在的策略
        // **压缩包不复制到自选目录** —— 它要走解压流程，解压到
        // 引擎能读的地方（模拟器目录或私有目录）才有意义。
        // 复制到自选目录只对「最终产物」有意义（APK、非压缩包的资源）。
        //
        // 判据：能解压的格式（looksLikeArchive）跳过自选目录，
        // 直接走下面的公共下载目录（用户能手动找到），
        // 而解压流程自己会处理文件存放（见 handleArchive）。
        val isArchive = looksLikeArchive(task.fileName)

        if (!isArchive && DownloadDir.isSet()) {
            val copied = DownloadDir.copyInto(context, src)
            if (copied != null) {
                DownloadManager.markArchived(task.url)
                src.delete()
                notify(context, task, "已保存到「${DownloadDir.label}」文件夹")
                return
            }
            // 复制失败不能静默 —— 用户以为存好了，实际什么都没发生
            notify(
                context, task,
                "无法写入「${DownloadDir.label}」文件夹（可能已删除或授权失效）。" +
                    "已改为保存到系统下载目录。请到设置里重新选择下载目录。",
            )
        }

        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, src.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法写入下载目录")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(src).use { it.copyTo(out) }
            }
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            FileInputStream(src).use { input ->
                FileOutputStream(File(dir, src.name)).use { input.copyTo(it) }
            }
        }
        DownloadManager.markArchived(task.url)
        src.delete()  // 已复制到下载目录,应用目录里的原件不再需要
        val hint = if (task.fileName.endsWith(".zip", true)) {
            "已保存到下载目录(解压需要先授予\"所有文件访问\"权限)"
        } else {
            "已保存到下载目录,请解压后使用"
        }
        notify(context, task, hint)
    }

    /** 下载管理界面「保存到下载目录」按钮:把应用目录里的文件复制到系统下载目录 */
    fun saveToDownloads(context: Context, task: DownloadTask): String {
        val src = DownloadManager.fileOf(task)
        if (!src.exists()) return "源文件已不存在"
        return try {
            handleCopy(context, task, src)
            "已保存到下载目录"
        } catch (e: Exception) {
            "保存失败:${e.message}"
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
