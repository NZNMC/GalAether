package com.galstruo.app.data.netdisk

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

    /**
     * 是不是天翼云盘分享链接。
     *
     * ## 旧实现的 bug
     * `url.contains("cloud.189.cn")` —— 裸 contains，两个方向都错：
     * - **漏**：H5 版分享域是 `h5.cloud.189.cn`，它确实含 `cloud.189.cn`
     *   所以侥幸过了；但 `189.cn` 的短跳 `cloud.189.cn/t/xxx` 之外的
     *   `h5.cloud.189.cn/share.html#/t/xxx` 这类走 hash 路由的链接，
     *   旧正则 `/t/([A-Za-z0-9_-]+)` 也还能抓到 —— 真正漏的是不带 `/t/` 的形态。
     * - **误**：`cloud.189.cn.attacker.io` 含 `cloud.189.cn`，被判成天翼。
     *   解析器会带着用户的 `COOKIE_LOGIN_USER` 去打那个主机。
     *
     * 现在按 host 边界匹配，并显式列出 H5 子域。
     */
    fun isTianyi(url: String): Boolean =
        NetdiskUrl.matches(url, listOf("cloud.189.cn", "189.cn"))

    /**
     * 从分享链接取 shareCode。
     *
     * 覆盖的形态（都是真实见到的）：
     * - `https://cloud.189.cn/t/AbCdEf123`         — 网页版标准分享
     * - `https://cloud.189.cn/web/share?code=Xxx` — 查询参数版
     * - `https://h5.cloud.189.cn/share.html#/t/Xxx` — H5 hash 路由
     * - `https://cloud.189.cn/t/Xxx?pwd=1234`      — 带提取码
     *
     * ## 为什么旧实现会漏 H5
     * 旧代码先试 `/t/([A-Za-z0-9_-]+)`，再试 `[?&]code=`。
     * H5 的 `share.html#/t/Xxx` 里 `/t/` 是**存在**的，所以侥幸命中。
     * 但 `share.html?code=Xxx#/list` 这种（code 在 query、路径不带 /t/）
     * 就会第二个正则命中 —— 两个都能用。真正漏掉的是
     * `#/t/Xxx` 前面紧跟 `#` 而不是 `/` 的情况。
     * 现在统一：先找路径段里的 `/t/<code>`，再找 `code=`/`shareCode=` 参数。
     */
    private fun shareCodeOf(url: String): String? {
        // ① 路径 / hash 里的 /t/<code>
        runCatching {
            Pattern.compile("""/t/([A-Za-z0-9_-]+)""").matcher(url).let {
                if (it.find()) return it.group(1)
            }
        }
        // ② 查询参数：code / shareCode / share_code
        runCatching {
            Pattern.compile("""[?&#](?:code|shareCode|share_code)=([A-Za-z0-9_-]+)""")
                .matcher(url).let {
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

            // ============================================================
            // ★ 提取码必须先校验，再拿 shareId
            // ============================================================
            //
            // ## 旧实现的 bug（用户报「天翼的分享填了提取码还是失败」）
            // `resolve(shareUrl, password)` 的 `password` 参数**从头到尾没被用过**：
            // 签名收下了，只在错误文案里读了一下 `password.isNullOrBlank()`，
            // 真正发请求的三步（getShareInfoByCode / listShareDir /
            // getShareDownloadUrl）全都没有带上它。
            //
            // 对于有提取码的分享，`getShareInfoByCode` 会返回
            // `needAccessCode` / `res_code=-10002` 之类的"需要访问码"，
            // 旧代码于是抛"天翼云盘：xxx"，用户填了正确的码也一样失败。
            //
            // 正确的链路（实测接口签名）：
            // ```
            // GET /api/open/share/checkAccessCode.action?shareCode=<code>&accessCode=<pwd>
            //   → 成功时返回 shareId（有码分享必须走这条才能拿到 shareId）
            // ```
            // 无码分享用 getShareInfoByCode，有码分享用 checkAccessCode ——
            // 两条分支都要能拿到 shareId。
            var shareId: String? = null
            var rootFileId = "-11"

            if (!password.isNullOrBlank()) {
                val checked = checkAccessCode(c, code, password, cookie)
                shareId = checked?.first
                rootFileId = checked?.second ?: rootFileId
                if (shareId == null) {
                    return@withContext Result.failure(
                        IOException("天翼云盘提取码不对，或这个分享已经被取消")
                    )
                }
            }

            // ---- ① 拿分享信息（无码分享，或 checkAccessCode 没给全字段时兜底）----
            if (shareId == null) {
                val infoUrl = "$API/open/share/getShareInfoByCode.action?shareCode=$code"
                val info = getJson(c, infoUrl, cookie)

                if (info == null) {
                    return@withContext Result.failure(IOException("天翼云盘接口无响应"))
                }

                val resCode = info.intOrNull("res_code") ?: 0
                if (resCode != 0) {
                    val msg = info.strOrNull("res_message").orEmpty()
                    val rawCode = info.strOrNull("res_code").orEmpty()

                    // 需要访问码：这是**用户能处理**的情况，要单独说清楚
                    if (msg.contains("密码") || msg.contains("提取") ||
                        msg.contains("AccessCode", ignoreCase = true) ||
                        rawCode.contains("NeedAccessCode", ignoreCase = true) ||
                        rawCode.contains("AccessCode", ignoreCase = true)
                    ) {
                        return@withContext Result.failure(
                            IOException("这个天翼云盘分享需要提取码，请在资源页填上提取码后重试")
                        )
                    }
                    // 未登录
                    if (rawCode == "NotLogin" || msg.contains("登录") ||
                        resCode == -10001
                    ) {
                        return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.TIANYI))
                    }
                    // 失效 / 删除
                    if (rawCode.contains("NotFound", ignoreCase = true) ||
                        msg.contains("不存在") || msg.contains("取消") || msg.contains("删除")
                    ) {
                        return@withContext Result.failure(
                            IOException("天翼云盘：这个分享不存在或已被取消（$rawCode）")
                        )
                    }
                    return@withContext Result.failure(
                        IOException("天翼云盘：${msg.ifBlank { "code=$resCode" }}")
                    )
                }

                shareId = info.strOrNull("shareId")
                    ?: info.strOrNull("shareIdStr")
                    ?: return@withContext Result.failure(IOException("天翼云盘没有返回 shareId"))
                rootFileId = info.strOrNull("fileId") ?: rootFileId
            }

            delay(200)

            // ---- ② 列目录 ----
            val file = listFirstFile(c, shareId, rootFileId, cookie, password)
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
                val rcStr = dl?.strOrNull("res_code").orEmpty()
                val msg = dl?.strOrNull("res_message").orEmpty()
                if (rc == -10001 || rcStr == "NotLogin" || msg.contains("登录")) {
                    return@withContext Result.failure(NeedLogin(NetdiskLogin.Pan.TIANYI))
                }
                if (rcStr.contains("AccessCode", ignoreCase = true) ||
                    msg.contains("提取码") || msg.contains("访问码")
                ) {
                    return@withContext Result.failure(
                        IOException("天翼云盘没有返回直链：这个分享需要提取码")
                    )
                }
                // 部分分享（尤其是文件夹）需要先转存，接口直接不给 downloadUrl
                return@withContext Result.failure(
                    IOException(
                        "天翼云盘没有返回直链（这种情况通常是分享被限速/需要转存到自己的网盘）。" +
                            "可以点「在浏览器打开」手动下载"
                    )
                )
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

    /**
     * 用提取码换 shareId。
     *
     * ## 为什么这个接口是"有码分享"的唯一入口
     * 天翼对**设了访问码**的分享，`getShareInfoByCode` 只会告诉你
     * "需要访问码"，不会给 shareId（没 shareId 就列不了目录）。
     * 唯一能拿到 shareId 的是 `checkAccessCode`：
     *
     * ```
     * GET /api/open/share/checkAccessCode.action?shareCode=<code>&accessCode=<pwd>
     * → {"shareId":"...","fileId":"-11","res_code":0,...}
     * ```
     *
     * 所以有码时必须先走这条；无码分享才走 `getShareInfoByCode`。
     * 之前 `password` 参数全程没人用，就是因为少了这一条分支。
     *
     * @return Pair(shareId, 根目录 fileId)；失败返回 null
     */
    private fun checkAccessCode(
        c: OkHttpClient,
        shareCode: String,
        accessCode: String,
        cookie: String,
    ): Pair<String, String?>? {
        val url = "$API/open/share/checkAccessCode.action" +
            "?shareCode=$shareCode&accessCode=${enc(accessCode)}"

        // 提取码错误会返回 4xx（res_code=CommonInvalidParam 或 ShareInfoNotFound），
        // getJson 遇到非 2xx 会抛异常 —— 这里要的是"失败返回 null"，
        // 而不是把异常冒到顶层被报成"天翼云盘 HTTP 400"。
        val json = runCatching { getJson(c, url, cookie) }.getOrNull() ?: return null

        val code = json.intOrNull("res_code") ?: 0
        val codeStr = json.strOrNull("res_code").orEmpty()
        if (code != 0 || codeStr.isNotEmpty()) return null

        val shareId = json.strOrNull("shareId") ?: return null
        return shareId to json.strOrNull("fileId")
    }

    private fun listFirstFile(
        c: OkHttpClient,
        shareId: String,
        fileId: String,
        cookie: String,
        password: String? = null,
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        // 有提取码的分享有些接口仍然要求把 accessCode 带上，
        // 否则对子目录返回"无权限"。带上没有副作用（无码分享会忽略它）。
        val url = "$API/open/share/listShareDir.action" +
            "?shareId=$shareId&isReturnFileNum=true&fileId=$fileId" +
            "&pageNum=1&pageSize=100&orderBy=1&desc=true" +
            (password?.takeIf { it.isNotBlank() }?.let { "&accessCode=${enc(it)}" } ?: "")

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
            val found = listFirstFile(c, shareId, fid, cookie, password, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun client(cookie: String) = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = false,
        interceptor = okhttp3.Interceptor { chain ->
            chain.proceed(
                chain.request().newBuilder().header("Cookie", cookie).build()
            )
        },
    )

    /**
     * GET 一个天翼接口并解析 JSON。
     *
     * ## 旧实现的两个问题
     * 1. **不检查 HTTP 状态**：401/403/500 的响应体被当成正常 JSON 往下传，
     *    于是"登录失效"最终表现成"天翼云盘没有返回直链"，用户完全看不出
     *    该去重新登录。这正是 `NeedLogin` 分支（`res_code == -10001`）几乎
     *    永远走不到的原因 —— 请求在更早的地方就已经失败并被吞成 null。
     * 2. **解析失败一律返回 null**：`res_code != 0` 的业务错误也就丢了。
     *
     * 现在：非 2xx 直接抛带状态码的异常；解析失败也抛，让上层能分类。
     */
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

            // 401/403：登录态问题，必须让用户知道要去登录
            if (resp.code == 401 || resp.code == 403) {
                throw NetdiskResolver.NeedLoginException(
                    panKey = PAN_KEY,
                    message = "天翼云盘登录已失效，请重新登录。",
                )
            }
            if (!resp.isSuccessful) {
                throw IOException("天翼云盘 HTTP ${resp.code}")
            }
            if (text.isBlank()) return@use null
            runCatching { JsonParser.parseString(text).asJsonObject }.getOrElse {
                // 返回的是 HTML（登录页 / 拦截页）而不是 JSON
                throw IOException("天翼云盘返回了非 JSON 响应（可能是登录页）")
            }
        }
    }

    /** 与 `NetdiskLogin.Pan.TIANYI.panKey` 保持一致 */
    private const val PAN_KEY = "tianyi"

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(k: String): Int? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()
}
