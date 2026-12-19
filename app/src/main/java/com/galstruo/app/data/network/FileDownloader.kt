package com.galstruo.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 通用文件下载:带进度回调,走全局代理配置。
 * 用于"检查更新"的安装包和设置页模拟器安装包的下载。
 */
object FileDownloader {

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    private var client = buildClient()
    private var clientVersion = NetConfig.version

    /** 代理配置变化时重建客户端 */
    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    /** GitHub 国内加速镜像前缀(依次回退;镜像地址偶尔失效,失效时自动跳到下一个) */
    private val mirrors = listOf(
        "https://gh-proxy.com/",
        "https://ghfast.top/",
    )

    /**
     * 下载 [url] 到 [dest],onProgress 回调百分比 0~100。
     * 回调在 IO 线程执行,更新界面需自行切回主线程。
     */
    suspend fun download(
        url: String, dest: File, onProgress: (Int) -> Unit = {},
        accelerator: String? = null, expectedSize: Long? = null,
        verify: (File) -> Unit = {},
    ): File = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val backups = if (url.startsWith("https://github.com/")) mirrors.map { it + url } else emptyList()
        val routes = listOfNotNull(accelerator?.plus(url), url) + backups
        val client = if (accelerator == null) currentClient() else currentClient().newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
        var lastError: Exception? = null
        for (route in routes) {
            ensureActive()
            val temp = File.createTempFile("download-", ".apk", dest.parentFile)
            try {
                val request = Request.Builder().url(route).build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    val body = resp.body ?: throw IOException("响应为空")
                    val length = body.contentLength()
                    if (expectedSize != null && (length > 0 && length != expectedSize ||
                            body.contentType()?.type == "text")) throw IOException("镜像返回的安装包无效")
                    val total = expectedSize ?: length
                    var read = 0L
                    var lastPercent = -1
                    body.byteStream().use { input ->
                        temp.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                read += n
                                if (expectedSize != null && read > expectedSize) throw IOException("文件过大")
                                out.write(buf, 0, n)
                                if (total > 0) {
                                    val percent = (read * 100 / total).toInt().coerceAtMost(99)
                                    if (percent != lastPercent) onProgress(percent)
                                    lastPercent = percent
                                }
                            }
                        }
                    }
                    if (read == 0L || total > 0 && read != total) throw IOException("文件不完整")
                }
                verify(temp)
                ensureActive()
                java.nio.file.Files.move(temp.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                onProgress(100)
                return@withContext dest
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            } finally {
                temp.delete()
            }
        }
        throw IOException("下载失败：${lastError?.message ?: "未知错误"}")
    }
}
