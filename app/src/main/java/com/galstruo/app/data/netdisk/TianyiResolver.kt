package com.galstruo.app.data.netdisk

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import com.galstruo.app.core.readJson

/**
 * 天翼云盘解析 —— **需要登录**。
 *
 * 依据接口文档 §6.5。三步：
 * 1. `GET /api/open/share/getShareInfoByCode.action?shareCode=` —— 拿 shareId
 * 2. `GET /api/open/share/listShareDir.action` —— 列目录
 * 3. `GET /api/open/share/getShareDownloadUrl.action` —— 取直链
 *
 * ## 登录态
 * > ⚠️ 未登录通常返回 `res_code: -10001` 或「登录」。需要 `COOKIE_LOGIN_USER`。
 */
object TianyiResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    private const val REFERER = "https://cloud.189.cn/"
    private const val API = "https://cloud.189.cn/api"

    fun isTianyi(url: String): Boolean = url.contains("cloud.189.cn")

    /** 从 `/t/<code>` 或 `?code=<code>` 取 shareCode */
    private fun shareCodeOf(url: String): String? {
        runCatching {
            Pattern.compile("""/t/([A-Za-z0-9_-]+)""").matcher(url).let {
                if (it.find()) return it.group(1)
            }
        }
        runCatching {
            Pattern.compile("""[?&]code=([A-Za-z0-9_-]+)""").matcher(url).let {
                if (it.find()) return it.group(1)
            }
        }
        return null
    }

    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val code = shareCodeOf(shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的天翼云盘分享链接"))

            val cookie = NetdiskLogin.cookie(NetdiskLogin.Pan.TIANYI)
                ?: return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.TIANYI))

            val c = client(cookie)

            // ---- ① 拿分享信息 ----
            val infoUrl = "$API/open/share/getShareInfoByCode.action?shareCode=$code"
            val info = getJson(c, infoUrl, cookie)
                ?: return@withContext Result.failure(IOException("天翼云盘接口无响应"))

            val resCode = info.intOrNull("res_code") ?: 0
            if (resCode != 0) {
                val msg = info.strOrNull("res_message").orEmpty()
                if (msg.contains("密码") || msg.contains("提取")) {
                    return@withContext Result.failure(
                        IOException(if (password.isNullOrBlank()) "这个分享需要提取码" else "提取码不对")
                    )
                }
                return@withContext Result.failure(IOException("天翼云盘：${msg.ifBlank { "code=$resCode" }}"))
            }

            val shareId = info.strOrNull("shareId")
                ?: return@withContext Result.failure(IOException("拿不到 shareId"))

            delay(200)

            // ---- ② 列目录 ----
            val file = listFirstFile(c, shareId, info.strOrNull("fileId") ?: "-11", cookie)
                ?: return@withContext Result.failure(IOException("分享里没有可下载的文件"))

            delay(200)

            // ---- ③ 取直链 ----
            val dlUrl = "$API/open/share/getShareDownloadUrl.action" +
                "?shareId=$shareId&fileId=${file.id}&type=1"
            val dl = getJson(c, dlUrl, cookie)

            val downloadUrl = dl?.strOrNull("downloadUrl")
            if (downloadUrl == null) {
                // 文档：未登录返回 res_code -10001 或 message 含「登录」
                val rc = dl?.intOrNull("res_code")
                val msg = dl?.strOrNull("res_message").orEmpty()
                if (rc == -10001 || msg.contains("登录")) {
                    return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.TIANYI))
                }
                return@withContext Result.failure(IOException("天翼云盘没有返回直链"))
            }

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = downloadUrl,
                    fileName = file.name,
                    sizeBytes = file.size,
                    referer = REFERER,
                    userAgent = UA,
                    cookie = cookie,
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ============================================================

    private data class FileEntry(val id: String, val name: String, val size: Long)

    private fun listFirstFile(
        c: OkHttpClient,
        shareId: String,
        fileId: String,
        cookie: String,
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val url = "$API/open/share/listShareDir.action" +
            "?shareId=$shareId&isReturnFileNum=true&fileId=$fileId" +
            "&pageNum=1&pageSize=100&orderBy=1&desc=true"

        val json = runCatching { getJson(c, url, cookie) }.getOrNull() ?: return null
        val ao = runCatching { json.getAsJsonObject("fileListAO") }.getOrNull() ?: return null

        val folders = mutableListOf<String>()

        // 先看文件列表 —— 找到第一个就返回。
        // 这里不能用 forEach + 非局部 return（内联 lambda 里 return
        // 会直接从 listFirstFile 返回，语义没错但可读性差且容易写错），
        // 用 for 循环更直白。
        val fileArr = ao.getAsJsonArray("fileList")
        if (fileArr != null) {
            for (el in fileArr) {
                val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
                val name = o.strOrNull("name") ?: continue
                val id = o.strOrNull("id") ?: continue
                return FileEntry(id, name, o.longOrNull("size") ?: 0L)
            }
        }

        // 没有文件就钻文件夹
        val folderArr = ao.getAsJsonArray("folderList")
        if (folderArr != null) {
            for (el in folderArr) {
                val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
                o.strOrNull("id")?.let { folders += it }
            }
        }

        for (fid in folders) {
            val found = listFirstFile(c, shareId, fid, cookie, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun client(cookie: String) = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder().header("Cookie", cookie).build()
            )
        }
        .also { NetConfig.apply(it) }
        .build()

    private fun getJson(c: OkHttpClient, url: String, cookie: String): JsonObject? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", REFERER)
            .header("Accept", "application/json;charset=UTF-8")
            .header("Cookie", cookie)
            .get()
            .build()
        return c.newCall(req).execute().use { resp ->
            val text = resp.readJson()
            if (text.isBlank()) return@use null
            runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
        }
    }

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(k: String): Int? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()
}
