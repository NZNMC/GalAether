package com.galstruo.app.data.download

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.galstruo.app.GalAetherApp
import com.galstruo.app.data.archive.SmartArchive
import com.galstruo.app.data.network.NetConfig
import com.galstruo.app.data.shinnku.ShinnkuFile
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** 下载状态 */
enum class DownloadState { QUEUED, DOWNLOADING, DONE, ERROR }

/** 单个下载任务 */
data class DownloadTask(
    val id: String,
    val fileName: String,
    val typeLabel: String,
    val url: String,
    val totalBytes: Long = 0,
    val downloadedBytes: Long = 0,
    val state: DownloadState = DownloadState.QUEUED,
    val error: String? = null,

    /**
     * 发起这次下载的游戏 gid / 游戏名。
     *
     * 详情页发起下载时把自己的身份带上，完成写记录时透传进
     * [DownloadRecord] —— 这样下载页才能：
     * - 点击跳回那个游戏
     * - 让游戏库知道「这个游戏下载过」（显示「开始」按钮）
     *
     * 从别处发起的下载（比如直接贴直链）这两个是 null。
     */
    val gid: Long? = null,
    val gameName: String? = null,
    /**
     * 下载这个直链必须带的请求头。
     *
     * ## 为什么必须存在
     * 网盘直链不是裸 URL 就能下。蓝奏云不带 `Referer` 会返回一段 HTML，
     * 百度不用 `netdisk` 前缀的 UA 直接 403。
     *
     * 所以解析完不能只把 URL 交给下载器 —— 必须把"用什么身份去请求"一起交。
     * 存成 `Map` 而不是几个具名字段，是因为不同网盘需要的头不一样
     * （有的要 Cookie，有的要 x-share-token）。
     *
     * 这个字段**不进下载记录持久化** —— 直链本身都只有几十分钟有效期，
     * 请求头更是和当次解析绑定。恢复下载时必须重新解析。
     */
    val headers: Map<String, String> = emptyMap(),
) {
    val progress: Float
        get() = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else 0f
}

/** 下载记录(持久化,重启 App 后仍可在"下载管理"中看到) */
data class DownloadRecord(
    val url: String,
    val fileName: String,
    val typeLabel: String,
    val fileSize: Long = 0,
    val time: Long = 0,
    val state: String = "DONE",   // DONE / ERROR
    val archived: Boolean = false, // 已归档(复制到下载目录/已解压),源文件可能已删除
    val error: String? = null,

    // ============================================================
    // 来源游戏（用户报的 bug：「下载好的 gal 在游戏库不显示 / 点不进详情页」）
    // ============================================================
    //
    // ## 为什么之前做不到
    // 这个 record 只记了 `fileName`（比如 `xxx.7z`）和 `url`。
    // 但从「文件名」**反推不出是哪个游戏** —— 文件名是资源包的名字，
    // 不是游戏名，而且用户下载的时候明明是在某个游戏的详情页里点的。
    //
    // 信息在下载那一刻是**已知的**（详情页知道自己的 gid），
    // 只是没存下来。于是下载页无法：
    // - 点击跳回那个游戏
    // - 把这条下载跟游戏库里的条目关联起来（→ 游戏库看不到「开始」按钮）
    //
    // ## 现在存下来
    // 默认 null 表示「来源未知」（旧版本的记录、或从别处发起的下载）。
    // 读取时用 `?: ` 兜底，不需要数据迁移。
    /** 发起下载的游戏 gid（月幕 GA 编号）。null = 未知来源 */
    val gid: Long? = null,

    /** 发起下载时的游戏名（用于在下载卡片上显示「来自 xxx」） */
    val gameName: String? = null,
) {
    val id: String get() = url.hashCode().toString()

    /** 能不能点进详情页 */
    val hasGame: Boolean get() = gid != null && gid > 0
}

/**
 * 下载管理器:OkHttp + HTTP Range 断点续传。
 * 任务状态与下载记录通过 StateFlow 暴露,前台服务与界面共同观察。
 */
object DownloadManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    private val gson = Gson()

    private val _tasks = MutableStateFlow<Map<String, DownloadTask>>(emptyMap())
    val tasks: StateFlow<Map<String, DownloadTask>> = _tasks

    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records

    /** 正在执行的网络请求,用于取消 */
    private val activeCalls = ConcurrentHashMap<String, okhttp3.Call>()

    private fun recordsFile(): File = File(GalAetherApp.appContext.filesDir, "download_records.json")

    /** 从本地文件恢复下载记录(应用启动时调用) */
    fun loadRecords() {
        scope.launch {
            val f = recordsFile()
            if (!f.exists()) return@launch
            try {
                val list = gson.fromJson<List<DownloadRecord>>(
                    f.readText(), object : TypeToken<List<DownloadRecord>>() {}.type,
                ) ?: emptyList()
                _records.value = list
            } catch (_: Exception) {
            }
        }
    }

    private fun saveRecords() {
        try {
            recordsFile().writeText(gson.toJson(_records.value))
        } catch (_: Exception) {
        }
    }

    private fun upsertRecord(record: DownloadRecord) {
        val list = _records.value.filterNot { it.url == record.url }.toMutableList()
        list.add(0, record)
        _records.value = list
        saveRecords()
    }

    /** 归档完成(复制/解压成功后调用,源文件可能已删除) */
    fun markArchived(url: String) {
        val rec = _records.value.find { it.url == url } ?: return
        upsertRecord(rec.copy(archived = true))
    }

    /** 删除记录(并清理残留源文件) */
    fun removeRecord(url: String) {
        val rec = _records.value.find { it.url == url }
        rec?.let { recordFile(it).delete() }
        _records.value = _records.value.filterNot { it.url == url }
        saveRecords()
    }

    /** 清空所有已完成记录(未归档的源文件一并删除,失败记录保留) */
    fun clearDoneRecords() {
        _records.value.filter { it.state == "DONE" }.forEach { recordFile(it).delete() }
        _records.value = _records.value.filterNot { it.state == "DONE" }
        saveRecords()
    }

    /** 整体替换记录(导入备份时用) */
    fun replaceRecords(list: List<DownloadRecord>) {
        _records.value = list
        saveRecords()
    }

    /** 记录对应的源文件(应用下载目录内) */
    fun recordFile(record: DownloadRecord): File =
        fileOf(DownloadTask(record.id, record.fileName, record.typeLabel, record.url))

    /** 开始下载一个资源文件(同 URL 已在任务列表中则忽略) */
    fun start(file: ShinnkuFile, gid: Long? = null, gameName: String? = null) {
        val url = file.downloadUrl()
        val id = url.hashCode().toString()
        if (_tasks.value[id]?.state == DownloadState.DOWNLOADING) return
        set(
            id,
            DownloadTask(
                id = id,
                fileName = file.fileName,
                typeLabel = file.type.label,
                url = url,
                gid = gid,
                gameName = gameName,
            )
        )
        // 启动前台服务,显示下载通知
        val context = GalAetherApp.appContext
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        scope.launch { run(id) }
    }

    /**
     * 从一个**任意直链**开始下载。
     *
     * ## 什么时候用
     * 网盘解析（[com.galstruo.app.data.netdisk.NetdiskResolver]）拿到的是
     * 网盘 CDN 的直链，它不是 [ShinnkuFile] 那种"路径派生 URL"的东西，
     * 所以没法走上面那个重载。
     *
     * ## 为什么不做成独立的管理器
     * 下载进度、断点续传、前台服务通知、失败重试、归档整理 —— 这些都和源无关。
     * 复制一份只为了接受不同参数，会让两条下载链路的状态互相看不见
     * （用户在下载页会看到两个割裂的列表）。
     *
     * @param fileName 真实文件名。解析器通常能给到，拿不到就用游戏名 + 通用后缀
     * @param typeLabel 显示在下载页的类型标签，如"网盘"
     */
    /**
     * 从一个**任意直链**开始下载。
     *
     * @param headers 下载时必须带的请求头。网盘直链必须传，
     *   否则会 403 或下载到一段 HTML（详见 [DownloadTask.headers]）
     */
    fun startDirect(
        url: String,
        fileName: String,
        typeLabel: String = "网盘",
        headers: Map<String, String> = emptyMap(),
        /** 发起下载的游戏 gid（详情页传进来，用于下载页跳回详情 + 游戏库关联） */
        gid: Long? = null,
        gameName: String? = null,
    ) {
        if (url.isBlank()) return
        val id = url.hashCode().toString()
        if (_tasks.value[id]?.state == DownloadState.DOWNLOADING) return
        set(
            id,
            DownloadTask(
                id = id,
                fileName = fileName,
                typeLabel = typeLabel,
                url = url,
                headers = headers,
                gid = gid,
                gameName = gameName,
            )
        )
        val context = GalAetherApp.appContext
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        scope.launch { run(id) }
    }

    /** 重新下载(失败后重试) */
    fun retry(id: String) {
        val task = _tasks.value[id] ?: return
        val context = GalAetherApp.appContext
        set(id, task.copy(state = DownloadState.QUEUED, error = null))
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        scope.launch { run(id) }
    }

    /** 从下载记录重试(记录里没有内存任务时用) */
    fun retryRecord(record: DownloadRecord) {
        val context = GalAetherApp.appContext
        set(record.id, DownloadTask(record.id, record.fileName, record.typeLabel, record.url))
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        scope.launch { run(record.id) }
    }

    /**
     * 取消下载。
     *
     * **保留记录并标记为已取消**,不删除记录 —— 旧实现把文件和记录一起删掉,
     * 于是「下载管理」页里条目彻底消失,用户误点一次取消后连"我曾经下过这个"
     * 都看不到,只能重新去搜资源(合集动辄几个 GB)。
     * 现在取消后该条目会留在列表里,可以重试或手动删除。
     */
    fun cancel(id: String) {
        val task = _tasks.value[id]
        activeCalls.remove(id)?.cancel()
        task?.let {
            runCatching { fileOf(it).delete() }
            // 记录改为 CANCELLED(不删),让用户能重试
            val idx = _records.value.indexOfFirst { r -> r.url == it.url }
            if (idx >= 0) {
                val old = _records.value[idx]
                val list = _records.value.toMutableList()
                list[idx] = old.copy(state = "CANCELLED", archived = false)
                _records.value = list
                saveRecords()
            }
        }
        _tasks.value = _tasks.value - id
    }

    private suspend fun run(id: String) {
        val task = _tasks.value[id] ?: return
        val dest = requireNotNull(destFile(id))
        set(id, task.copy(state = DownloadState.DOWNLOADING, error = null))
        try {
            val existing = if (dest.exists()) dest.length() else 0L
            val request = Request.Builder()
                .url(task.url)
                // 默认 UA 是浏览器标识；如果解析器给了专用 UA（百度必须用 netdisk 前缀），
                // 下面的 headers 会覆盖它
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
                // ============================================================
                // 网盘直链必须带的请求头
                // ============================================================
                //
                // 不带的后果（接口文档 §10 第 1 条）：
                // 403，或者"下载成功"但文件其实是一段 HTML 错误页 ——
                // 后者更麻烦，因为用户会以为下完了，打开才发现是 4KB 的网页。
                //
                // 所以这些头必须**每一个分片请求都带**，不是只有第一个。
                // 这里在 Request.Builder 上统一加，Range 请求会自动继承。
                .apply {
                    task.headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .apply { if (existing > 0) header("Range", "bytes=$existing-") }
                .build()
            val call = currentClient().newCall(request)
            activeCalls[id] = call
            call.execute().use { resp ->
                when {
                    resp.code == 416 -> {  // 已完整
                        finish(id, task, existing)
                        return
                    }

                    resp.code != 200 && resp.code != 206 ->
                        throw IOException("HTTP ${resp.code}")

                    else -> {
                        val total = if (resp.code == 206) {
                            resp.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                                ?: (existing + (resp.body?.contentLength() ?: 0))
                        } else {
                            resp.body?.contentLength() ?: -1
                        }
                        val body = resp.body ?: throw IOException("响应为空")
                        var downloaded = if (resp.code == 206) existing else 0L
                        RandomAccessFile(dest, "rw").use { raf ->
                            val channel = raf.channel
                            if (resp.code == 206) raf.seek(existing) else raf.setLength(0)
                            var lastReport = downloaded
                            body.byteStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    channel.write(ByteBuffer.wrap(buf, 0, n))
                                    downloaded += n
                                    // 节流:每 256KB 或完成时更新一次状态
                                    if (downloaded - lastReport >= 256 * 1024) {
                                        lastReport = downloaded
                                        set(id, task.copy(
                                            state = DownloadState.DOWNLOADING,
                                            downloadedBytes = downloaded,
                                            totalBytes = total,
                                        ))
                                    }
                                }
                            }
                        }
                        finish(id, task, downloaded)
                    }
                }
            }
        } catch (e: IOException) {
            if (e.message?.contains("Canceled") == true || !activeCalls.containsKey(id)) return
            val current = _tasks.value[id] ?: return
            val error = e.message ?: "下载失败"
            set(id, current.copy(state = DownloadState.ERROR, error = error))
            upsertRecord(
                DownloadRecord(
                    url = task.url, fileName = task.fileName, typeLabel = task.typeLabel,
                    fileSize = 0, time = System.currentTimeMillis(),
                    state = "ERROR", error = error,
                    gid = task.gid, gameName = task.gameName,
                )
            )
        } finally {
            activeCalls.remove(id)
        }
    }

    /** 下载完成:更新状态、写入记录、触发智能归档 */
    private fun finish(id: String, task: DownloadTask, downloaded: Long) {
        val done = task.copy(state = DownloadState.DONE, downloadedBytes = downloaded, totalBytes = downloaded)
        set(id, done)
        upsertRecord(
            DownloadRecord(
                url = task.url, fileName = task.fileName, typeLabel = task.typeLabel,
                fileSize = downloaded, time = System.currentTimeMillis(), state = "DONE",
                gid = task.gid, gameName = task.gameName,
            )
        )
        SmartArchive.handleCompleted(id, done)
    }

    /** 任务对应的保存文件(应用专属外部目录,无需存储权限) */
    fun fileOf(task: DownloadTask): File {
        val dir = File(GalAetherApp.appContext.getExternalFilesDir(null), "downloads")
        if (!dir.exists()) dir.mkdirs()
        val safeName = task.fileName.replace(Regex("""[\\/:*?"<>|]"""), "_")
        return File(dir, safeName)
    }

    private fun destFile(id: String): File? =
        _tasks.value[id]?.let { fileOf(it) }

    private fun set(id: String, task: DownloadTask) {
        _tasks.value = _tasks.value + (id to task)
    }
}
