package com.galstruo.app.data.archive

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.galstruo.app.MainActivity
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadRecord
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.engine.EngineType
import com.galstruo.archive7z.ExtractListener
import com.galstruo.archive7z.NativeResult
import com.galstruo.archive7z.SevenZip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** 一个解压任务现在走到哪一步（只放内存，不写盘：压缩包在哪是这台手机自己的事，不能跟着备份走） */
sealed interface ExtractState {
    val recordId: String

    data class Queued(override val recordId: String) : ExtractState
    data class Preparing(override val recordId: String, val note: String) : ExtractState
    data class Running(
        override val recordId: String,
        val doneBytes: Long,
        val totalBytes: Long,
    ) : ExtractState {
        val percent: Int
            get() = if (totalBytes > 0) ((doneBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
    }
    data class Cancelling(override val recordId: String) : ExtractState
}

/** 一次解压的结果，界面用它弹结果框 / 密码框 */
sealed interface ExtractOutcome {
    val recordId: String
    val title: String

    data class Success(
        override val recordId: String,
        override val title: String,
        val gameDir: String,
        val fileCount: Int,
        val skippedUnsafe: Int,
        /** 认出了引擎 = 可以「开始」；认不出 = 显示「这个游戏暂不支持」 */
        val engineRecognized: Boolean,
        val engineName: String?,
        val linkedToLibrary: Boolean,
        val note: String?,
        /** 这一套压缩包（含所有分卷）的文件名，问「要不要删压缩包」时用 */
        val archiveNames: List<String>,
    ) : ExtractOutcome

    data class NeedPassword(
        override val recordId: String,
        override val title: String,
        val wrongPassword: Boolean,
    ) : ExtractOutcome

    data class Failed(
        override val recordId: String,
        override val title: String,
        val message: String,
    ) : ExtractOutcome

    data class Cancelled(override val recordId: String, override val title: String) : ExtractOutcome
}

/**
 * 「解压」按钮背后的全部逻辑（1.7.2）。
 *
 * - 用户点按钮 → [start]；正在解压时再点 → 界面先问「取消解压？」再调 [cancel]
 * - 一次只解一个（其余排队），避免两个大游戏同时抢磁盘
 * - 解压期间由 ExtractService 挂前台通知，防止被系统杀掉
 * - 结果放进 [outcomes] 和 [dialog]，并发一条「解压结果」通知，点通知打开结果框
 * - 密码只在这一次解压里用，**不保存**
 */
object ExtractManager {

    private const val TAG = "Extract"
    const val PROGRESS_CHANNEL_ID = "extract_progress"
    const val RESULT_CHANNEL_ID = "extract_result"
    const val EXTRA_RESULT_RECORD_ID = "com.galstruo.app.extract.RESULT_RECORD_ID"

    /** 预留的空间余量：解压后系统和游戏存档还要用一点 */
    private const val SPACE_MARGIN = 50L * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val oneAtATime = Mutex()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private val _states = MutableStateFlow<Map<String, ExtractState>>(emptyMap())
    val states: StateFlow<Map<String, ExtractState>> = _states

    private val _outcomes = MutableStateFlow<Map<String, ExtractOutcome>>(emptyMap())
    val outcomes: StateFlow<Map<String, ExtractOutcome>> = _outcomes

    private val _dialog = MutableStateFlow<ExtractOutcome?>(null)
    /** 当前要弹给用户看的结果（null = 不弹） */
    val dialog: StateFlow<ExtractOutcome?> = _dialog

    fun isBusy(recordId: String): Boolean = _states.value.containsKey(recordId)

    /**
     * 游戏库用：找这个游戏能点「解压」的那条下载记录。
     * 只认第一卷 / 单个压缩包，且文件还在（路径或 content 地址）。
     */
    fun extractableRecordFor(gid: Long): DownloadRecord? =
        DownloadManager.records.value.firstOrNull { r ->
            r.gid == gid && ArchiveNames.showsExtractButton(r.fileName) &&
                (DownloadManager.recordFile(r).isFile || r.savedUri != null)
        }

    /** 开始解压。已经在解压 / 排队就返回 false */
    @Synchronized
    fun start(context: Context, recordId: String, password: String? = null, automatic: Boolean = false): Boolean {
        if (_states.value.containsKey(recordId)) return false
        val app = context.applicationContext
        val flag = AtomicBoolean(false)
        cancelFlags[recordId] = flag
        setState(ExtractState.Queued(recordId))
        _outcomes.update { it - recordId }
        if (_dialog.value?.recordId == recordId) _dialog.value = null
        runCatching {
            ContextCompat.startForegroundService(app, Intent(app, ExtractService::class.java))
        }.onFailure { Log.w(TAG, "start ExtractService failed", it) }
        scope.launch {
            val outcome = try {
                oneAtATime.withLock {
                    if (flag.get()) ExtractOutcome.Cancelled(recordId, titleOf(recordId))
                    else if (automatic && !shouldPrepare(app, recordId))
                        ExtractOutcome.Cancelled(recordId, titleOf(recordId))
                    else runJob(app, recordId, password, flag)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "extract crashed", t)
                ExtractOutcome.Failed(recordId, titleOf(recordId), "解压时出了意外错误，请再试一次")
            }
            finish(app, outcome)
        }
        return true
    }

    /** 用户确认「取消解压」后调用 */
    fun cancel(recordId: String) {
        val flag = cancelFlags[recordId] ?: return
        flag.set(true)
        _states.update { m ->
            if (m.containsKey(recordId)) m + (recordId to ExtractState.Cancelling(recordId)) else m
        }
    }

    /** 点「解压结果」通知进来时调用，把那次的结果重新弹出来 */
    fun showResult(recordId: String) {
        _outcomes.value[recordId]?.let { _dialog.value = it }
    }

    fun dismissDialog() {
        _dialog.value = null
    }

    /**
     * 删掉这一套压缩包（所有分卷，包括用户自己放进同一文件夹的分卷）。
     * 下载记录保留，下载页会显示「文件已被移走或删除了」。返回删掉了几个文件。
     */
    suspend fun deleteArchives(context: Context, outcome: ExtractOutcome.Success): Int =
        withContext(Dispatchers.IO) {
            var count = 0
            val records = DownloadManager.records.value
            val first = records.singleOrNull { it.id == outcome.recordId } ?: return@withContext 0
            for (name in outcome.archiveNames) {
                val r = records.singleOrNull { it.fileName == name && it.gid == first.gid && it.state == "DONE" } ?: continue
                if (removeSource(context,r)) count++
            }
            count
        }

    // ============================================================
    // 实际干活
    // ============================================================

    private fun sourceIntact(context: Context, r: DownloadRecord): Boolean {
        if (r.fileSize <= 0 || r.state != "DONE" || isBusy(r.id) ||
            DownloadManager.tasks.value[r.id]?.inProgress == true) return false
        return runCatching {
            when {
                r.savedUri != null -> DocumentFile.fromSingleUri(context, Uri.parse(r.savedUri))?.length() == r.fileSize
                else -> DownloadManager.recordFile(r).let {
                    it.isFile && it.length() == r.fileSize && it.canonicalFile == it.absoluteFile &&
                        ArchiveNames.isArchive(it.name) && (r.savedPath == null || r.savedPath == it.absolutePath)
                }
            }
        }.getOrDefault(false)
    }

    private fun removeSource(context: Context, record: DownloadRecord): Boolean {
        if (!sourceIntact(context,record)) return false
        return runCatching {
            if (record.savedUri != null) DocumentFile.fromSingleUri(context,Uri.parse(record.savedUri))?.delete() == true
            else DownloadManager.recordFile(record).delete()
        }.getOrDefault(false)
    }

    internal fun preparedArchives(context: Context, game: LibraryEntry): List<DownloadRecord> {
        val path = game.localPath ?: return emptyList()
        val folder = File(path)
        if (!folder.isDirectory || LibraryStore.find(game.gid)?.localPath != path ||
            com.galstruo.app.engine.GameScanner.scan(folder).engine == EngineType.UNKNOWN) return emptyList()
        return DownloadManager.records.value.filter { rec ->
            rec.gid == game.gid && rec.preparedPath == path && sourceIntact(context,rec)
        }
    }

    internal fun cleanPrepared(context: Context, game: LibraryEntry, chosen: List<DownloadRecord>): Int =
        preparedArchives(context,game).count { it in chosen && removeSource(context,it) }

    private fun shouldPrepare(context: Context, id: String): Boolean {
        val records = DownloadManager.records.value
        val rec = records.singleOrNull { it.id == id } ?: return false
        return SmartArchive.autoPrepare(context) &&
            LibraryStore.find(rec.gid ?: return false)?.localPath.isNullOrBlank() &&
            SmartArchive.readyArchive(rec, records, DownloadManager.tasks.value.values)?.id == id
    }

    private fun runJob(context: Context, recordId: String, password: String?, flag: AtomicBoolean): ExtractOutcome {
        val rec = DownloadManager.records.value.find { it.id == recordId }
            ?: return ExtractOutcome.Failed(recordId, "解压", "找不到这条下载记录了，可能已经被删掉")
        val title = displayName(rec)
        setState(ExtractState.Preparing(recordId, "正在查找压缩包"))
        val sources = when (val s = resolveSources(context, rec, flag)) {
            is Sources.Error -> return ExtractOutcome.Failed(recordId, title, s.message)
            Sources.Cancelled -> return ExtractOutcome.Cancelled(recordId, title)
            is Sources.Ok -> s
        }
        try {
            return extractInto(context, rec, title, sources, password, flag)
        } finally {
            sources.tempDir?.let { runCatching { it.deleteRecursively() } }
        }
    }

    private fun extractInto(
        context: Context,
        rec: DownloadRecord,
        title: String,
        sources: Sources.Ok,
        password: String?,
        flag: AtomicBoolean,
    ): ExtractOutcome {
        val recordId = rec.id
        val target = pickTarget(context, rec, sources)
            ?: return ExtractOutcome.Failed(
                recordId, title,
                "找不到能放游戏的文件夹：你选的下载目录和应用自己的文件夹都写不进去。请检查手机存储空间。",
            )
        val dir = target.dir
        val shortage = AtomicReference<LongArray?>(null)
        val listener = object : ExtractListener {
            override fun onStart(totalBytes: Long, fileCount: Int) {
                setState(ExtractState.Running(recordId, 0L, totalBytes))
                val free = freeBytes(dir)
                if (totalBytes > 0 && free >= 0 && free < totalBytes + SPACE_MARGIN) {
                    shortage.set(longArrayOf(totalBytes, free))
                    flag.set(true)
                }
            }

            override fun onProgress(doneBytes: Long, totalBytes: Long): Boolean {
                if (flag.get()) return false
                setState(ExtractState.Running(recordId, doneBytes, totalBytes))
                return true
            }
        }
        val result = if (SevenZip.isAvailable()) {
            SevenZip.extract(sources.first, dir, password, listener)
        } else {
            Log.w(TAG, "7-Zip unavailable, using fallback: " + SevenZip.loadErrorMessage())
            fallbackExtract(sources, dir)
        }
        Log.i(TAG, "extract " + sources.first.name + " -> " + result)

        if (!result.isOk || result.fileCount <= 0) {
            runCatching { dir.deleteRecursively() }
            val short = shortage.get()
            return when {
                short != null -> ExtractOutcome.Failed(
                    recordId, title,
                    "手机空间不够：解压大约需要 " + SmartArchive.formatBytes(short[0]) +
                        "，现在只剩 " + SmartArchive.formatBytes(short[1]) + "。请清理一些空间后再试。",
                )
                result.isOk -> ExtractOutcome.Failed(recordId, title, "压缩包里没有解出任何文件")
                flag.get() || result.code == NativeResult.CANCELLED ->
                    ExtractOutcome.Cancelled(recordId, title)
                result.needsPassword() -> ExtractOutcome.NeedPassword(
                    recordId, title,
                    wrongPassword = result.code == NativeResult.WRONG_PASSWORD || !password.isNullOrEmpty(),
                )
                else -> ExtractOutcome.Failed(recordId, title, describeFailure(result.code, result.missingVolume))
            }
        }

        val matches = com.galstruo.app.data.library.LibraryScanner.discover(listOf(dir))
        val game = matches.found.singleOrNull()?.takeIf {
            !matches.truncated && result.skippedUnsafe == 0 &&
                it.dir.canonicalFile.toPath().startsWith(dir.canonicalFile.toPath())
        }
        val root = game?.dir ?: dir
        val engine = game?.engine
        val recognized = engine != null && engine != EngineType.UNKNOWN
        val hasGame = rec.linksLibrary
        val linked = engine != null && runCatching {
            SmartArchive.linkExtractedToLibrary(rec, root, engine)
        }.getOrDefault(false)
        if (linked && sources.names.size > 1) {
            DownloadManager.records.value.filter { it.gid == rec.gid && it.fileName in sources.names && it.state == "DONE" }
                .forEach { DownloadManager.markPrepared(it,root.absolutePath) }
        }
        val notes = listOfNotNull(
            sources.note,
            target.note,
            if (result.skippedUnsafe > 0) {
                "有 " + result.skippedUnsafe + " 个文件的路径不安全（会写到游戏文件夹外面），已经跳过。"
            } else null,
            when {
                SmartArchive.isExtra(rec.fileName) -> "可能是补丁或附加内容，已单独保存。"
                matches.found.size > 1 -> "包含多款游戏，请从游戏库扫描此文件夹。"
                hasGame && !linked && recognized -> "保留了已有游戏目录，可在运行设置中手动关联新版本。"
                else -> null
            },
        )
        return ExtractOutcome.Success(
            recordId = recordId,
            title = title,
            gameDir = root.absolutePath,
            fileCount = result.fileCount,
            skippedUnsafe = result.skippedUnsafe,
            engineRecognized = recognized,
            engineName = engine?.takeIf { recognized }?.displayName,
            linkedToLibrary = linked,
            note = notes.joinToString("\n").ifBlank { null },
            archiveNames = sources.names,
        )
    }

    /** 7-Zip 原生库没加载成功时的备用路线：只能解单个压缩包，没有进度、不支持密码 */
    private fun fallbackExtract(sources: Sources.Ok, dir: File): NativeResult {
        if (sources.names.size > 1 || ArchiveNames.volume(sources.first.name) == ArchiveNames.Volume.FIRST) {
            return NativeResult.failure(NativeResult.UNSUPPORTED_METHOD, "split archive without 7-Zip")
        }
        dir.mkdirs()
        return when (val r = extractArchive(sources.first, dir)) {
            is ExtractResult.Ok -> NativeResult(NativeResult.OK, null, null, r.files, 0)
            is ExtractResult.Unsupported ->
                NativeResult.failure(NativeResult.UNSUPPORTED_METHOD, r.format + ": " + r.hint)
            ExtractResult.UnknownFormat -> NativeResult.failure(NativeResult.NOT_ARCHIVE, null)
            is ExtractResult.Failed -> NativeResult.failure(NativeResult.IO_ERROR, r.message)
        }
    }

    // ============================================================
    // 找压缩包（含分卷）
    // ============================================================

    private sealed interface Sources {
        /** first = 交给 7-Zip 的第一卷；tempDir 非空 = 临时复制出来的，用完要删 */
        data class Ok(val first: File, val names: List<String>, val tempDir: File?, val note: String?) : Sources
        data class Error(val message: String) : Sources
        data object Cancelled : Sources
    }

    private class Part(val name: String, val local: File?, val uri: String?)

    private fun resolveSources(context: Context, rec: DownloadRecord, flag: AtomicBoolean): Sources {
        val all = DownloadManager.records.value.filter { it.state == "DONE" && it.gid == rec.gid }
        if (rec.state != "DONE" || rec.fileName != DownloadManager.safeFileName(rec.fileName))
            return Sources.Error("请等待下载完成并检查文件名")
        val firstName = ArchiveNames.firstVolumeName(rec.fileName) ?: rec.fileName
        val names = (ArchiveNames.sameSet(rec.fileName, all.map { it.fileName }) + rec.fileName).distinct()
        if (names.any { it != DownloadManager.safeFileName(it) || all.count { r -> r.fileName == it } != 1 })
            return Sources.Error("分卷文件名重复或无法读取，请核对下载记录")
        val parts = names.mapNotNull { n -> all.find { it.fileName == n } }.map { r ->
            Part(r.fileName, DownloadManager.recordFile(r).takeIf { it.isFile }, r.savedUri)
        }
        val dirs = parts.mapNotNull { it.local?.parentFile?.absolutePath }.distinct()
        val firstPart = parts.find { it.name == firstName }

        // 1. 所有分卷都能按路径读，而且在同一个文件夹 → 直接解，不用复制
        if (parts.all { it.local != null } && dirs.size == 1) {
            val first = firstPart?.local ?: File(dirs[0], firstName).takeIf { it.isFile }
                ?: return Sources.Error(missingFirst(firstName))
            return Sources.Ok(first, names, null, null)
        }
        if (firstPart == null) return Sources.Error(missingFirst(firstName))

        // 2. 有的分卷只能通过系统文件夹接口读，或者分散在不同文件夹 → 临时复制到一起
        val temp = File(File(context.cacheDir, "extract_src"), rec.id)
        runCatching { temp.deleteRecursively() }
        if (!temp.mkdirs() && !temp.isDirectory) {
            return Sources.Error("没法创建临时文件夹，请检查手机存储空间")
        }
        val need = parts.sumOf { sizeOf(context, it) }
        val free = freeBytes(temp)
        if (need > 0 && free >= 0 && free < need + SPACE_MARGIN) {
            runCatching { temp.deleteRecursively() }
            return Sources.Error(
                "应用没法直接读你选的下载目录，需要先临时复制一份压缩包（约 " + SmartArchive.formatBytes(need) +
                    "），但手机只剩 " + SmartArchive.formatBytes(free) + "。请清理一些空间后再试。",
            )
        }
        for ((i, p) in parts.withIndex()) {
            setState(ExtractState.Preparing(rec.id, "正在临时复制压缩包（" + (i + 1) + "/" + parts.size + "）"))
            if (!copyPart(context, p, File(temp, p.name), flag)) {
                runCatching { temp.deleteRecursively() }
                return if (flag.get()) Sources.Cancelled
                else Sources.Error("「" + p.name + "」读不出来（可能被移走或删除了），请重新下载这个文件")
            }
        }
        return Sources.Ok(
            first = File(temp, firstName),
            names = names,
            tempDir = temp,
            note = "应用没法直接读你选的下载目录，所以先临时复制了一份压缩包来解压，解压完已经删掉了。",
        )
    }

    private fun copyPart(context: Context, p: Part, dest: File, flag: AtomicBoolean): Boolean {
        return try {
            val local = p.local
            val uri = p.uri
            val input = when {
                local != null -> local.inputStream()
                uri != null -> context.contentResolver.openInputStream(Uri.parse(uri))
                else -> null
            } ?: return false
            input.use { ins ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        if (flag.get()) return false
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "copy " + p.name + " failed", e)
            false
        }
    }

    private fun sizeOf(context: Context, p: Part): Long {
        p.local?.let { return it.length() }
        val uri = p.uri ?: return 0L
        return runCatching { DocumentFile.fromSingleUri(context, Uri.parse(uri))?.length() ?: 0L }.getOrDefault(0L)
    }

    private fun missingFirst(name: String): String =
        "缺少第一个分卷「" + name + "」。分卷压缩包要把所有分卷都下载完，并放在同一个文件夹里，再点「解压」。"

    // ============================================================
    // 解到哪里
    // ============================================================

    private class Target(val dir: File, val note: String?)

    /**
     * 顺序：你选的下载目录 → （没选目录时）压缩包所在的文件夹 → 应用自己的文件夹（并说明原因）。
     * 目标文件夹已存在且不是空的，就换个名字（游戏名 (2)），绝不覆盖用户已有的文件和存档。
     */
    private fun pickTarget(context: Context, rec: DownloadRecord, sources: Sources.Ok): Target? {
        val name = ArchiveNames.extractDirName(rec.gameName, rec.fileName)
        val chosen = DownloadDir.realPath
        var reason: String? = null
        if (chosen != null) {
            prepareDir(File(chosen), name)?.let { return Target(it, null) }
            reason = "你选的下载目录没法直接写入（可能是没开「存储」权限），"
        } else if (DownloadDir.isSet()) {
            reason = "没能找到你选的下载目录在手机上的真实位置，"
        } else if (sources.tempDir == null) {
            val parent = sources.first.parentFile
            if (parent != null && !isPrivate(context, parent)) {
                prepareDir(parent, name)?.let { return Target(it, null) }
            }
        }
        val privateBase = context.getExternalFilesDir("games") ?: File(context.filesDir, "games")
        val dir = prepareDir(privateBase, name) ?: return null
        return Target(dir, (reason ?: "") + "游戏解压到了应用自己的文件夹里。注意：卸载应用时这个文件夹会被一起删掉。")
    }

    private fun prepareDir(base: File, name: String): File? {
        val dir = uniqueChild(base, name) ?: return null
        val existed = dir.isDirectory
        return try {
            if (!existed && !dir.mkdirs()) return null
            val probe = File(dir, ".galaether_write_test")
            probe.writeText("ok")
            probe.delete()
            dir
        } catch (_: Exception) {
            if (!existed) runCatching { dir.deleteRecursively() }
            null
        }
    }

    private fun uniqueChild(base: File, name: String): File? {
        for (i in 1..99) {
            val d = File(base, if (i == 1) name else "$name ($i)")
            if (!d.exists()) return d
        }
        return null
    }

    private fun isPrivate(context: Context, f: File): Boolean {
        val path = f.absolutePath
        val roots = listOfNotNull(
            context.filesDir, context.cacheDir,
            context.getExternalFilesDir(null)?.parentFile, context.externalCacheDir,
        ).map { it.absolutePath }
        return roots.any { path == it || path.startsWith(it + File.separator) }
    }

    private fun freeBytes(dir: File): Long =
        runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(-1L)

    // ============================================================
    // 收尾：状态、结果通知
    // ============================================================

    private fun finish(context: Context, outcome: ExtractOutcome) {
        val id = outcome.recordId
        cancelFlags.remove(id)
        _outcomes.update { it + (id to outcome) }
        if (outcome !is ExtractOutcome.Cancelled) {
            _dialog.value = outcome
            notifyResult(context, outcome)
        }
        _states.update { it - id }
    }

    private fun setState(s: ExtractState) {
        _states.update { it + (s.recordId to s) }
    }

    private fun titleOf(recordId: String): String =
        DownloadManager.records.value.find { it.id == recordId }?.let { displayName(it) } ?: "解压"

    private fun displayName(rec: DownloadRecord): String =
        rec.gameName?.takeIf { it.isNotBlank() } ?: rec.fileName

    fun resultNotificationId(recordId: String): Int = ("extract:" + recordId).hashCode()

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(PROGRESS_CHANNEL_ID, "解压进度", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(RESULT_CHANNEL_ID, "解压结果", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun notifyResult(context: Context, o: ExtractOutcome) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val text = when (o) {
            is ExtractOutcome.Success ->
                if (o.engineRecognized) "解压完成，可以到游戏库点「开始」玩了"
                else "解压完成，但这个游戏暂不支持（认不出它用的是什么引擎）"
            is ExtractOutcome.NeedPassword ->
                if (o.wrongPassword) "密码不对，点这里重新输入" else "这个压缩包有密码，点这里输入密码"
            is ExtractOutcome.Failed -> "解压失败：" + o.message
            is ExtractOutcome.Cancelled -> return
        }
        runCatching {
            createChannels(context)
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_RESULT_RECORD_ID, o.recordId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                context, resultNotificationId(o.recordId), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val icon = if (o is ExtractOutcome.Success) android.R.drawable.stat_sys_download_done
            else android.R.drawable.stat_notify_error
            val n = NotificationCompat.Builder(context, RESULT_CHANNEL_ID)
                .setSmallIcon(icon)
                .setContentTitle(o.title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            context.getSystemService(NotificationManager::class.java)
                ?.notify(resultNotificationId(o.recordId), n)
        }.onFailure { Log.w(TAG, "notify result failed", it) }
    }
}

/** 把 7-Zip 的错误代码翻译成普通人看得懂的话（纯函数，方便单元测试） */
internal fun describeFailure(code: Int, missingVolume: String?): String = when (code) {
    NativeResult.NEED_PASSWORD -> "这个压缩包有密码，请输入密码"
    NativeResult.WRONG_PASSWORD -> "密码不对，请再试一次"
    NativeResult.MISSING_VOLUME ->
        "缺少分卷" + (missingVolume?.let { "「" + it + "」" } ?: "") +
            "。分卷压缩包（.part1、.part2… 或 .001、.002…）要把所有分卷都下载完，并放在同一个文件夹里，再点「解压」。"
    NativeResult.NOT_ARCHIVE -> "这个文件不是压缩包，或者是认不出来的格式"
    NativeResult.CORRUPT -> "压缩包损坏了（可能没下载完整），建议删掉重新下载"
    NativeResult.UNSUPPORTED_METHOD -> "这个压缩包用了暂时不支持的压缩方式"
    NativeResult.CANCELLED -> "已取消解压"
    NativeResult.IO_ERROR -> "读写文件时出错，请检查存储空间和文件夹权限"
    NativeResult.DISK_FULL -> "手机存储空间不够了，请清理一些空间后再试"
    NativeResult.OPEN_FAILED -> "打不开这个压缩包（文件可能被移走或删除了）"
    NativeResult.OUT_OF_MEMORY -> "手机内存不够，解压中断了。可以关掉其他应用后再试"
    else -> "解压出错了（错误代码 " + code + "）"
}
