package com.galstruo.app.data.update

import com.galstruo.app.GalAetherApp
import com.galstruo.app.data.network.FileDownloader
import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.readJson

/**
 * 检查更新:查询 GitHub Releases 的最新版本,下载安装包后唤起安装器。
 * GitHub 在国内下载经常失败,查询与下载都会依次回退国内加速镜像。
 * 进入主界面时检查一次，也可从设置手动检查。仅在用户确认后下载安装包。
 */
object UpdateChecker {

    private const val REPO = "NZNMC/GalAether"

    /** 查询接口的加速镜像前缀(依次回退) */
    private const val ACCELERATOR = "https://v4.gh-proxy.org/"
    private val apiMirrors = listOf(
        ACCELERATOR,
        "",
        "https://gh-proxy.com/",
        "https://ghfast.top/",
    )

    /** 最新版本信息 */
    data class ReleaseInfo(
        val tag: String,
        val apkUrl: String,
        val notes: String,
        val size: Long,
        val digest: String?,
    )

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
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

    /** 查询最新发布(没有带 APK 附件的发布时返回 null) */
    suspend fun check(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val apiUrl = "https://api.github.com/repos/$REPO/releases/latest"
        var lastError: Exception? = null
        for (url in apiMirrors.map { it + apiUrl }) {
            try {
                val info = checkOnce(url)
                if (info != null) return@withContext info
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IOException("检查更新失败:${lastError?.message ?: "未知错误"}")
    }

    private fun checkOnce(apiUrl: String): ReleaseInfo? {
        val request = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache")
            .build()
        currentClient().newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val obj = JsonParser.parseString(resp.readJson()) as? JsonObject
                ?: return null
            if (obj.get("draft")?.asBoolean == true || obj.get("prerelease")?.asBoolean == true) return null
            val tag = obj.get("tag_name")?.asString?.trim() ?: return null
            val assets = obj.getAsJsonArray("assets") ?: return null
            val apk = assets.firstOrNull {
                it.asJsonObject.get("name")?.asString?.endsWith(".apk", true) == true
            }?.asJsonObject ?: return null
            val url = apk.get("browser_download_url")?.asString ?: return null
            if (!url.startsWith("https://github.com/$REPO/releases/download/") ||
                !url.endsWith(".apk", true)) return null
            val size = apk.get("size")?.asLong ?: return null
            if (size !in 1..512L * 1024 * 1024) return null
            val digest = apk.get("digest")?.takeIf { it.isJsonPrimitive }?.asString
                ?.takeIf { it.startsWith("sha256:") }?.substringAfter(':')
            return ReleaseInfo(tag, url, obj.get("body")?.takeIf { it.isJsonPrimitive }
                ?.asString.orEmpty().take(2000), size, digest)
        }
    }

    /** 简单版本比较(忽略 v 前缀与 -M 后缀,按数字段逐段比较) */
    fun isNewer(remote: String, local: String): Boolean {
        val r = remote.removePrefix("v").substringBefore('-').split('.')
        val l = local.substringBefore('-').split('.')
        val n = maxOf(r.size, l.size)
        for (i in 0 until n) {
            val rv = r.getOrNull(i)?.toIntOrNull() ?: 0
            val lv = l.getOrNull(i)?.toIntOrNull() ?: 0
            if (rv != lv) return rv > lv
        }
        // 同一数字版本的正式版也应提示测试版用户更新。
        return '-' !in remote && local.substringAfter('-', "").startsWith("beta", ignoreCase = true)
    }

    /** 下载安装包到应用缓存目录(直连失败自动换加速镜像),onProgress 回调下载百分比 */
    suspend fun downloadApk(info: ReleaseInfo, onProgress: (Int) -> Unit = {}): File {
        val dir = File(GalAetherApp.appContext.cacheDir, "update").apply { mkdirs() }
        return FileDownloader.download(info.apkUrl, File(dir, "GalAether-update.apk"), onProgress,
            accelerator = ACCELERATOR, expectedSize = info.size) { file ->
            if (info.digest != null) {
                val hash = java.security.MessageDigest.getInstance("SHA-256")
                file.inputStream().buffered().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        hash.update(buffer, 0, n)
                    }
                }
                val actual = hash.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(info.digest, true)) throw IOException("更新包校验失败")
            }
            verifyPackage(file)
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyPackage(file: File) {
        val app = GalAetherApp.appContext
        val pm = app.packageManager
        val flags = android.content.pm.PackageManager.GET_SIGNATURES
        val current = pm.getPackageInfo(app.packageName, flags)
        val candidate = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IOException("安装包无效")
        val signatures = current.signatures
        if (candidate.packageName != app.packageName || signatures.isNullOrEmpty() ||
            candidate.signatures?.toSet() != signatures.toSet() || candidate.versionCode <= current.versionCode
        ) throw IOException("安装包签名或版本不匹配")
    }
}
