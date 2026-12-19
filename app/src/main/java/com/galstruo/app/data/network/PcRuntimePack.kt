package com.galstruo.app.data.network

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import com.winlator.core.AssetSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** PC 运行包下载阶段 */
enum class PcPackPhase { IDLE, CHECKING, DOWNLOADING, READY, ERROR }

/** PC 运行包下载进度(字节级) */
data class PcPackProgress(
    val phase: PcPackPhase = PcPackPhase.IDLE,
    val doneBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val fileNo: Int = 0,
    val fileCount: Int = 0,
    val error: String? = null,
) {
    val percent: Int
        get() = if (totalBytes > 0) ((doneBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
}

internal data class PcPackEntry(val rel: String, val asset: String, val bytes: Long, val sha256: String)

internal data class PcPackIndex(val packVersion: Int, val tag: String, val files: List<PcPackEntry>) {
    val totalBytes: Long get() = files.sumOf { it.bytes }
}

/**
 * PC 运行包(Winlator 运行文件,约 120 MB)下载器。
 *
 * 运行包放在 GitHub 预发布版 pc-runtime-1 里,不打进 APK(APK 体积上限 150 MB)。
 * 流程:读取内置清单并核对写死的 SHA-256 → 并发下载到 `<rel>.part`
 * (断点续传)→ 校验 SHA-256 → 改名为正式文件 → 全部通过后写 `.pack_ready`。
 * Winlator 侧 AssetSource 只认 `.pack_ready`,且忽略 `.part` / `.tmp`,
 * 所以下载到一半时游戏不会用到残缺文件。
 * 优先使用 v4 加速，失败后切换线路，后续文件优先复用成功线路。
 */
object PcRuntimePack {

    const val TAG = "pc-runtime-1"
    const val PACK_VERSION = 1

    /** index.json 的 SHA-256(写死,镜像返回被篡改或错误页时直接拒绝) */
    const val INDEX_SHA256 = "5e799e9ba8250b1a8a681f332811fc17f72f31e48e47f5523c3c957307492cd0"

    private const val LOG_TAG = "PcRuntimePack"
    private const val REPO = "NZNMC/GalAether"
    private const val PART = ".part"
    private const val UA = "GalAether-PcRuntime/1"
    private const val ATTEMPTS_PER_URL = 2
    private const val PUBLISH_STEP = 256L * 1024

    /** 下载前要求的额外空闲空间 */
    private const val SPACE_MARGIN = 64L * 1024 * 1024

    private val base = "https://github.com/$REPO/releases/download/$TAG/"

    /** 空串 = 直连;其余为加速镜像前缀 */
    private const val FAST_ROUTE = "https://v4.gh-proxy.org/"
    internal val MIRRORS = listOf("", FAST_ROUTE, "https://gh-proxy.com/", "https://ghfast.top/")

    internal fun candidateUrls(asset: String, first: String = ""): List<String> =
        (listOf(first) + (MIRRORS - first)).map { it + base + asset }

    @Volatile private var preferred = FAST_ROUTE

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    @Synchronized
    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    private val _progress = MutableStateFlow(PcPackProgress())
    val progress: StateFlow<PcPackProgress> = _progress

    private val mutex = Mutex()
    private var lastPublished = 0L

    /** 是否正在下载或删除 */
    val isBusy: Boolean get() = mutex.isLocked

    fun isReady(context: Context): Boolean = AssetSource.isPackReady(context.applicationContext)
    /**
     * 确保运行包已就绪:已就绪直接返回 true;否则下载(可续传)。
     * 失败返回 false,原因写在 [progress] 的 error 里;协程取消会照常抛出。
     * 同一时间只有一个下载在跑,重复调用会排队等待前一个结束。
     */
    suspend fun ensure(context: Context): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            if (AssetSource.isPackReady(app)) {
                _progress.value = PcPackProgress(phase = PcPackPhase.READY)
                return@withContext true
            }
            try {
                downloadAll(app)
                true
            } catch (e: CancellationException) {
                _progress.value = PcPackProgress()
                throw e
            } catch (e: Exception) {
                Log.w(LOG_TAG, "PC runtime pack download failed", e)
                _progress.value = _progress.value.copy(
                    phase = PcPackPhase.ERROR,
                    error = e.message ?: e.javaClass.simpleName,
                )
                false
            }
        }
    }

    /** 删除已下载的运行包(设置页「删除 PC 运行包」用) */
    suspend fun delete(context: Context): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val ok = AssetSource.getPackDir(context.applicationContext).deleteRecursively()
            _progress.value = PcPackProgress()
            ok
        }
    }

    /** 已下载到本地的运行包占用字节数(含未完成的 .part) */
    fun localBytes(context: Context): Long =
        AssetSource.getPackDir(context.applicationContext).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private suspend fun downloadAll(context: Context) {
        _progress.value = PcPackProgress(phase = PcPackPhase.CHECKING)
        val bytes = context.assets.open("pc_runtime_index.json").use { it.readBytes() }
        if (sha256Hex(bytes) != INDEX_SHA256) throw IOException("清单校验失败")
        val index = parseIndex(bytes.toString(Charsets.UTF_8))
        preferred = FAST_ROUTE
        val dir = AssetSource.getPackDir(context)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建运行包目录")
        File(dir, AssetSource.READY_MARKER).delete()

        val total = index.totalBytes
        val count = index.files.size
        var done = 0L
        val pending = ArrayList<PcPackEntry>()
        for ((i, e) in index.files.withIndex()) {
            currentCoroutineContext().ensureActive()
            val f = File(dir, e.rel)
            if (f.isFile && f.length() == e.bytes && sha256Of(f) == e.sha256) done += e.bytes else pending += e
            _progress.value = PcPackProgress(PcPackPhase.CHECKING, done, total, i + 1, count)
        }

        val partial = pending.sumOf { e ->
            val p = File(dir, e.rel + PART)
            if (p.isFile) p.length().coerceAtMost(e.bytes) else 0L
        }
        val need = pending.sumOf { it.bytes } - partial
        if (dir.usableSpace < need + SPACE_MARGIN) {
            throw IOException("存储空间不足:还需要约 ${(need + SPACE_MARGIN) / (1024 * 1024)} MB")
        }

        // Give the large rootfs a head start, while smaller files share the other slots.
        val slots = Semaphore(4)
        val received = LongArray(pending.size)
        var completed = count - pending.size
        lastPublished = done
        publish(done, total, completed, count, force = true)
        coroutineScope {
            pending.sortedByDescending { it.bytes }.forEachIndexed { i, entry ->
                launch {
                    slots.withPermit {
                        downloadEntry(entry, dir) { bytes ->
                            synchronized(received) {
                                done += bytes - received[i]
                                received[i] = bytes
                                publish(done, total, completed, count)
                            }
                        }
                        synchronized(received) {
                            done += entry.bytes - received[i]
                            completed++
                            publish(done, total, completed, count, force = true)
                        }
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()

        val marker = File(dir, AssetSource.READY_MARKER)
        val tmp = File(dir, AssetSource.READY_MARKER + ".tmp")
        tmp.writeText("$TAG\n$PACK_VERSION\n")
        if (!tmp.renameTo(marker)) {
            tmp.delete()
            throw IOException("无法写入完成标记")
        }
        _progress.value = PcPackProgress(PcPackPhase.READY, total, total, count, count)
    }

    private fun publish(done: Long, total: Long, fileNo: Int, count: Int, force: Boolean = false) {
        if (!force && abs(done - lastPublished) < PUBLISH_STEP && done < total) return
        lastPublished = done
        _progress.value = PcPackProgress(PcPackPhase.DOWNLOADING, done, total, fileNo, count)
    }

    private suspend fun downloadEntry(entry: PcPackEntry, dir: File, onBytes: (Long) -> Unit) {
        val dest = File(dir, entry.rel)
        dest.parentFile?.let { if (!it.isDirectory && !it.mkdirs() && !it.isDirectory) throw IOException("无法创建目录:${entry.rel}") }
        val part = File(dest.path + PART)
        var lastErr: Exception? = null
        for (attempt in 0 until ATTEMPTS_PER_URL) {
            for (url in candidateUrls(entry.asset, preferred)) {
                currentCoroutineContext().ensureActive()
                try {
                    val fromNetwork = part.length() != entry.bytes
                    fetchToPart(url, part, entry.bytes, onBytes)
                    if (sha256Of(part) != entry.sha256) {
                        part.delete()
                        throw IOException("校验失败:${entry.rel}")
                    }
                    if (dest.exists() && !dest.delete()) throw IOException("无法替换旧文件:${entry.rel}")
                    if (!part.renameTo(dest)) throw IOException("无法保存文件:${entry.rel}")
                    if (fromNetwork) preferred = url.removeSuffix(base + entry.asset)
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w(LOG_TAG, "download ${entry.asset} failed (attempt ${attempt + 1}) via $url", e)
                    lastErr = e
                }
            }
        }
        throw IOException("下载 ${entry.rel} 失败:${lastErr?.message ?: "未知错误"}")
    }
    /** 把 [url] 下载/续传到 [part],结束时 part 长度必须正好等于 [expected] */
    internal suspend fun fetchToPart(url: String, part: File, expected: Long, onBytes: (Long) -> Unit) {
        var existing = if (part.isFile) part.length() else 0L
        if (existing > expected) {
            part.delete()
            existing = 0L
        }
        if (existing == expected) return
        onBytes(existing)

        val builder = Request.Builder().url(url).header("User-Agent", UA)
        if (existing > 0) builder.header("Range", "bytes=$existing-")
        execute(builder.build()) { resp ->
            val append = when {
                resp.code == 206 -> {
                    val start = resp.header("Content-Range")
                        ?.removePrefix("bytes")?.trim()?.substringBefore('-')?.toLongOrNull()
                    // A bad mirror must not discard the prefix already downloaded from another route.
                    if (start != existing) throw IOException("续传位置不对")
                    true
                }
                resp.isSuccessful -> false  // 服务器没理会 Range,回了全量:从头写
                else -> throw IOException("HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IOException("响应为空")
            if (body.contentType()?.subtype == "html") throw IOException("镜像返回网页")
            val len = body.contentLength()
            val startAt = if (append) existing else 0L
            // 镜像偶尔回 200 + HTML 错误页:长度对不上直接拒收,不碰本地已有的 .part
            if (len >= 0 && startAt + len != expected) throw IOException("文件大小不对")
            onBytes(startAt)
            FileOutputStream(part, append).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var written = startAt
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        if (written + n > expected) throw IOException("文件比预期大")
                        out.write(buf, 0, n)
                        written += n
                        onBytes(written)
                    }
                    if (written != expected) throw IOException("下载不完整")
                }
            }
        }
    }
    private inline fun <T> execute(request: Request, block: (Response) -> T): T =
        currentClient().newCall(request).execute().use { block(it) }

    // ------------------------------------------------------------------
    // 清单解析(internal,供单元测试)
    // ------------------------------------------------------------------

    internal fun parseIndex(text: String): PcPackIndex {
        val root = JsonParser.parseString(text).asJsonObject
        val format = root.get("format")?.asInt ?: throw IOException("清单缺少 format")
        if (format != 1) throw IOException("不支持的清单格式:$format")
        val tag = root.get("tag")?.asString
        if (tag != TAG) throw IOException("清单标签不对:$tag")
        val packVersion = root.get("packVersion")?.asInt ?: 0
        val arr = root.getAsJsonArray("files") ?: throw IOException("清单缺少 files")
        val seen = HashSet<String>()
        val files = arr.map { el ->
            val o = el.asJsonObject
            val rel = o.get("rel")?.asString.orEmpty()
            val asset = o.get("asset")?.asString.orEmpty()
            val bytes = o.get("bytes")?.asLong ?: -1L
            val sha = o.get("sha256")?.asString.orEmpty().lowercase()
            if (!isSafeRel(rel)) throw IOException("清单里有非法路径:$rel")
            if (!isSafeName(asset)) throw IOException("清单里有非法文件名:$asset")
            if (bytes <= 0) throw IOException("清单里文件大小不对:$rel")
            if (!isSha256Hex(sha)) throw IOException("清单里校验值不对:$rel")
            if (!seen.add(rel)) throw IOException("清单里有重复文件:$rel")
            PcPackEntry(rel, asset, bytes, sha)
        }
        if (files.isEmpty()) throw IOException("清单为空")
        return PcPackIndex(packVersion, tag, files)
    }
    internal fun isSafeName(name: String): Boolean {
        if (name.isEmpty() || name.length > 200) return false
        if (name == "." || name == "..") return false
        for (c in name) {
            val ok = (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') ||
                c == '.' || c == '_' || c == '+' || c == '-'
            if (!ok) return false
        }
        return true
    }

    internal fun isSafeRel(rel: String): Boolean {
        if (rel.isEmpty() || rel.length > 400) return false
        val parts = rel.split('/')
        for (part in parts) if (!isSafeName(part)) return false
        val last = parts.last()
        if (last == ".pack_ready") return false
        if (last.endsWith(".part") || last.endsWith(".tmp") || last.endsWith(".etag")) return false
        return true
    }

    internal fun isSha256Hex(s: String): Boolean {
        if (s.length != 64) return false
        for (c in s) if (!((c in '0'..'9') || (c in 'a'..'f'))) return false
        return true
    }

    internal fun sha256Hex(bytes: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return toHex(md.digest(bytes))
    }

    internal fun sha256Of(file: java.io.File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        java.io.FileInputStream(file).use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r < 0) break
                if (r > 0) md.update(buf, 0, r)
            }
        }
        return toHex(md.digest())
    }

    private fun toHex(d: ByteArray): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(d.size * 2)
        for (b in d) {
            val v = b.toInt() and 0xff
            sb.append(hex[v ushr 4]).append(hex[v and 0x0f])
        }
        return sb.toString()
    }
}
