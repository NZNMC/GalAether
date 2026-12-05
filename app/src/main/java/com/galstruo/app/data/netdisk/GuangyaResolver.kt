package com.galstruo.app.data.netdisk

import com.galstruo.app.core.readJson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * 光鸭云盘（guangyapan.com）分享直链解析器。
 *
 * ## 关键结论：**分享解析不需要登录**
 *
 * 这条链路上一版写错了，直接导致光鸭资源全部报"需要登录"。
 * 现在依据光鸭自己的前端 bundle（`/static/js/index.*.js`，本机实测下载）
 * 以及逐个端点的探测结果重写。
 *
 * 探测证据（2026-11，`api.guangyapan.com`）：
 * ```
 * POST /userres/v1/search_share_code        → HTTP 401 {"code":117,"msg":"无效token"}   ← 要登录
 * POST /userres/v1/get_share_summary        → HTTP 200 {"code":112,"msg":"参数错误"}    ← 匿名
 * POST /userres/v1/get_share_access_token   → HTTP 200 {"code":112,"msg":"参数错误"}    ← 匿名
 * POST /userres/v1/get_share_page_files_list→ HTTP 200 {"code":210,"msg":"分享accessToken无效"} ← 匿名
 * POST /userres/v1/get_share_download_url   → HTTP 200 {"code":210,"msg":"分享accessToken无效"} ← 匿名
 * ```
 * 只有 `search_share_code` 回 `117 无效token`；其余四个在**不带任何
 * Authorization 头**的情况下都进入了业务逻辑（返回的是"参数/分享无效"，
 * 而不是"没登录"）。所以匿名解析是可行的。
 *
 * ## 真正的第一步：shareId 就在 URL 里
 *
 * 前端 `bO()` 的实现（bundle 原文）：
 * ```js
 * bO=()=>{
 *   let e = window.location.pathname.split("/").filter(Boolean).pop()||"";
 *   return {
 *     shareId: e,
 *     initCode: new URLSearchParams(location.search).get("code")||void 0,
 *     shareCode: new URLSearchParams(location.search).get("shareCode")||void 0,
 *   }
 * }
 * ```
 * 即 **路径最后一段就是 shareId**，`?code=` 是提取码。
 * 上一版误以为要从 `search_share_code` 把"分享码"换成 shareId ——
 * 那条路要登录，而且根本没有"分享码"这个东西。
 *
 * ## 三步链路（全部匿名）
 * 1. `POST /userres/v1/get_share_access_token` `{shareId, code?}` → `data.accessToken`
 *    **永远要走这一步** —— `accessToken` 是后续接口的必填项，
 *    即使无密码分享也得先换（`code` 为空时不带这个键）
 * 2. `POST /userres/v1/get_share_page_files_list`
 *    `{shareId, accessToken, pageSize, cursor, parentId?}` → `data.list[]`
 * 3. `POST /userres/v1/get_share_download_url` `{fileId, accessToken}` → `data.downloadUrl`
 *
 * > `get_share_summary` 存在但**不需要**：它只回 `needCode`/状态，
 * > 而 `get_share_access_token` 在需要提取码时会自己回 209/210/202。
 * > 少一次往返，错误码还更具体。
 *
 * ## 字段类型是从 400 响应里逼出来的
 * 光鸭用的是强类型 body 绑定，类型不对直接 400 并回显：
 * ```
 * {"shareId":123}      → Mismatch type string with value number   （必须字符串）
 * {"cursor":""}        → Mismatch type int32 with value string    （必须是整数）
 * ```
 * 所以：`shareId` / `fileId` / `accessToken` / `code` 一律**字符串**，
 * `pageSize` / `cursor` 一律**整数**。
 *
 * ## 业务码对照（从 bundle 的 onBusinessError 与 allowCode 抠出）
 * ```
 * 200 / 201  分享不存在 / 已失效
 * 202        分享已过期
 * 209        需要人机验证（提取码输错太多次）
 * 210        分享 accessToken 无效（提取码错，或分享已失效）
 * 205 206 207 504  需要付费（bundle 里 bY=[205,206,207,504]）
 * 241        直链流量超限
 * 254        超过网页下载大小限制
 * 117 / 401  登录态失效（匿名链路不该出现）
 * ```
 */
object GuangyaResolver {

    private const val API = "https://api.guangyapan.com"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    private const val REFERER = "https://www.guangyapan.com/"

    /** 光鸭的分享域名。`gypan.com` 是它的短域名。 */
    private val HOSTS = listOf("guangyapan.com", "gypan.com")

    /**
     * 是不是光亚云盘分享链接。
     *
     * 覆盖 `www.guangyapan.com` / `share.guangyapan.com`（分享子域）/
     * `guangyapan.com` / `gypan.com`（短域）。
     *
     * ## 旧实现的 bug
     * ```kotlin
     * HOSTS.any { lower.contains(it) }
     * ```
     * 裸 contains —— `evil.io/?u=guangyapan.com` 会被认成光亚，
     * `guangyapan.com.attacker.io` 同样命中。
     * 现在按 host 边界匹配（[NetdiskUrl.hostMatches]）。
     */
    fun isGuangya(url: String): Boolean = NetdiskUrl.matches(url, HOSTS)

    private fun client() = NetdiskHttp.newClient(
        connectSeconds = 15,
        readSeconds = 25,
        followRedirects = true,
    )

    /**
     * 解析分享链接。
     *
     * @param shareUrl 形如 `https://www.guangyapan.com/s/SHAREID`，提取码可在 `?code=`
     * @param password 提取码（4 位）。无密码分享传 null
     * @param token    可选的登录 token。**分享解析不需要它**，仅为兼容旧调用保留；
     *                 传了就会作为 `Authorization: Bearer` 带上（会员直链等场景有用）
     */
    suspend fun resolve(
        shareUrl: String,
        password: String? = null,
        token: String? = null,
    ): NetdiskResolver.ResolvedLink {
        // ---- 第 1 步：shareId 直接从 URL 拿 ----
        val shareId = extractShareId(shareUrl)
            ?: throw IOException("这个光鸭链接里找不到分享 ID：$shareUrl")

        val auth = token
            ?.takeIf { it.isNotBlank() }
            ?.let { if (it.startsWith("Bearer ", ignoreCase = true)) it else "Bearer $it" }
            ?: ""

        // URL 上带的 ?code= 优先于外部传进来的
        val code = extractCodeFromUrl(shareUrl)?.takeIf { it.isNotBlank() }
            ?: password?.takeIf { it.isNotBlank() }

        // ---- 第 2 步：换取分享 accessToken（**总是**要换）----
        //
        // ## 为什么不需要先问 get_share_summary
        // `get_share_summary` 只回 `needCode` / 状态，而 `get_share_access_token`
        // 在需要提取码时会自己回 209/210/202 —— 少一次往返，且错误码更具体。
        //
        // ## 为什么无密码分享也要换
        // 一开始以为"没设提取码就不用换 token"，实测是错的：
        // ```
        // {"shareId":"...","pageSize":50,"cursor":0}                    → 112 参数错误
        // {"shareId":"...","pageSize":50,"cursor":0,"accessToken":""}   → 112 参数错误
        // ```
        // `accessToken` 是**必填且不能为空**的。前端 bundle 里也是无条件调用：
        // ```js
        // let t = await gL("/userres/v1/get_share_access_token",
        //                  {method:"POST", body:{shareId:e, code:a}});
        // s.current = a; l(t.data.accessToken); n("success")
        // ```
        // `code` 未定义时 JSON 序列化会直接丢掉这个键，服务端就按
        // "无密码分享"处理 —— 所以这里密码为空时不带 `code` 字段。
        val tokenBody = buildString {
            append("""{"shareId":"""").append(esc(shareId)).append(""""""")
            if (!code.isNullOrBlank()) {
                append(""","code":"""").append(esc(code)).append(""""""")
            }
            append("}")
        }
        val tokenResp = postJson("/userres/v1/get_share_access_token", tokenBody, auth)
        val accessToken = tokenResp.getAsJsonObject("data")?.strOrNull("accessToken")
            ?: throw IOException(
                if (code.isNullOrBlank())
                    "光鸭没有返回分享访问令牌（分享可能已失效，或需要提取码）"
                else
                    "光鸭提取码不对，或分享已失效"
            )

        // ---- 第 3 步：列文件，拿 fileId ----
        val entry = firstFile(shareId, accessToken, auth)
            ?: throw IOException("这个光鸭分享里没有可下载的文件")

        // ---- 第 4 步：取直链 ----
        val dlBody = buildString {
            append("""{"fileId":"""").append(esc(entry.id)).append(""""""")
            append(""","accessToken":"""").append(esc(accessToken)).append(""""""")
            append("}")
        }
        val dl = postJson("/userres/v1/get_share_download_url", dlBody, auth)
        val dlData = dl.getAsJsonObject("data")
        val url = dlData?.strOrNull("downloadUrl")
            ?: dlData?.strOrNull("signedURL")
            ?: dlData?.strOrNull("signedUrl")
            ?: dl.strOrNull("downloadUrl")
            ?: throw IOException("光鸭没有返回下载直链（分享可能已失效，或被限制了）")

        return NetdiskResolver.ResolvedLink(
            directUrl = url,
            fileName = dlData?.strOrNull("fileName")
                ?: entry.name
                ?: "光鸭文件",
            sizeBytes = dlData?.longOrNull("fileSize")
                ?: entry.size
                ?: 0L,
            referer = REFERER,
            userAgent = UA,
        )
    }

    /** 与 `NetdiskLogin.Pan.GUANGYA.panKey` 保持一致 */
    private const val PAN_KEY = "gyp"

    // ============================================================
    // 文件列表
    // ============================================================

    private data class FileEntry(val id: String, val name: String?, val size: Long?)

    /**
     * 找第一个**文件**（`resType == 1`）。
     *
     * `resType` 语义来自 bundle：
     * - `resType: 1` 文件
     * - `resType: 2` 文件夹
     *
     * 顶层只有文件夹时会往下钻（最多 8 层，和别的解析器一致）。
     */
    private fun firstFile(
        shareId: String,
        accessToken: String,
        auth: String,
        parentId: String? = null,
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val body = buildString {
            append("""{"shareId":"""").append(esc(shareId)).append(""""""")
            append(""","accessToken":"""").append(esc(accessToken)).append(""""""")
            append(""","pageSize":50,"cursor":0""")
            if (!parentId.isNullOrBlank()) {
                append(""","parentId":"""").append(esc(parentId)).append(""""""")
            }
            append("}")
        }

        val json = runCatching {
            postJson("/userres/v1/get_share_page_files_list", body, auth)
        }.getOrNull() ?: return null

        val list = json.getAsJsonObject("data")?.getAsJsonArray("list") ?: return null
        val folders = mutableListOf<String>()

        for (el in list) {
            val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
            val id = o.strOrNull("fileId") ?: continue
            val resType = o.intOrNull("resType") ?: 0
            val name = o.strOrNull("fileName")

            if (resType == 2) {
                folders += id
            } else {
                return FileEntry(id, name, o.longOrNull("fileSize"))
            }
        }

        for (fid in folders) {
            val found = firstFile(shareId, accessToken, auth, fid, depth + 1)
            if (found != null) return found
        }
        return null
    }

    // ============================================================
    // HTTP
    // ============================================================

    /**
     * POST 一个 JSON 端点，返回**已校验过业务码**的 JSON。
     *
     * 业务码非 0 一律翻译成人话再抛 —— 光鸭的错误码很细，
     * 笼统报"解析失败"用户没法判断下一步该做什么。
     */
    private fun postJson(path: String, body: String, auth: String): JsonObject {
        val b = Request.Builder()
            .url("$API$path")
            .header("User-Agent", UA)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", "https://www.guangyapan.com")
            .header("Referer", REFERER)
            .post(body.toRequestBody("application/json".toMediaType()))
        if (auth.isNotBlank()) b.header("Authorization", auth)

        client().newCall(b.build()).execute().use { resp ->
            val text = resp.readJson()
            val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()

            // 非 JSON（网关拦截页 / 空体）—— 如实报出来，别假装是业务错误
            if (json == null) {
                if (!resp.isSuccessful) throw IOException("光鸭 HTTP ${resp.code}")
                throw IOException("光鸭返回了非 JSON 响应：${text.take(160)}")
            }

            val code = json.intOrNull("code") ?: 0
            if (code == 0) return json

            val msg = json.strOrNull("msg").orEmpty()
            throw when (code) {
                117, 401 -> NetdiskResolver.NeedLoginException(
                    panKey = PAN_KEY,
                    message = "光鸭登录已失效，请重新登录。",
                )

                200, 201 -> IOException("光鸭分享不存在或已失效，可能被分享者删除了")
                202 -> IOException("光鸭分享已过期")
                209 -> IOException("光鸭要求人机验证（提取码输错太多次）。等几分钟，或去浏览器打开这个链接")
                210 -> IOException(
                    if (msg.contains("accessToken", ignoreCase = true))
                        "光鸭分享访问令牌无效：提取码不对，或分享已失效"
                    else
                        "光鸭：${msg.ifBlank { "分享已失效" }}"
                )

                205, 206, 207, 504 -> IOException("这个光鸭分享的下载需要付费/会员，App 内取不到直链")
                241 -> IOException("光鸭直链流量已超限，明天再试或去浏览器打开")
                254 -> IOException("文件超过光鸭网页端下载大小限制，请用光鸭客户端或浏览器")
                // 112 = 参数错误：通常是路径最后一段不是有效 shareId
                112 -> IOException("光鸭链接格式不对（链接里没有有效的分享 ID）。确认这是 /s/<id> 形式的分享链接")
                else -> IOException("光鸭返回错误 $code${if (msg.isNotBlank()) "：$msg" else ""}")
            }
        }
    }

    // ============================================================
    // 解析小工具
    // ============================================================

    /**
     * 从分享链接里抽 shareId —— **就是路径最后一段**。
     *
     * 覆盖形态：
     * ```
     * https://www.guangyapan.com/s/abc123
     * https://guangyapan.com/s/abc123
     * https://gypan.com/s/abc123
     * https://www.guangyapan.com/#/share/abc123     ← hash 路由
     * https://www.guangyapan.com/s/abc123?code=1234 ← 提取码在 query
     * ```
     */
    internal fun extractShareId(url: String): String? {
        // 去掉 query / fragment，两段分开处理
        val withoutQuery = url.substringBefore('?')
        val hashPart = if (withoutQuery.contains('#')) withoutQuery.substringAfter('#') else ""
        val pathPart = withoutQuery.substringBefore('#')

        // 优先看 hash 路由（#/share/xxx），没有再看普通路径
        val fromHash = lastSegment(hashPart)
        if (fromHash != null) return fromHash
        return lastSegment(pathPart)
    }

    /**
     * 取路径里最后一个有意义的段。
     *
     * ## 为什么要先剥掉 scheme + host
     * 直觉写法是"把整条 URL 按 / 切开，跳过含 `.` 的段（那是域名）"。
     * 但那样会**吃掉 shareId 里的点** —— 有些分享 ID 本身带 `.` 或 `-`，
     * 一旦被当成域名跳过，就会退回去拿上一段（`s`），查出完全不存在的分享。
     *
     * 现在显式砍掉 `scheme://host` 前缀，剩下的才是真路径：
     * ```
     * https://www.guangyapan.com/s/abc.123  →  /s/abc.123  →  abc.123
     * ```
     */
    private fun lastSegment(path: String): String? {
        // 砍掉 scheme://host —— 找第一个 '/' 之前的部分并丢弃
        val afterScheme = path.indexOf("://").let { if (it >= 0) path.substring(it + 3) else path }
        val slash = afterScheme.indexOf('/')
        val onlyPath = if (slash >= 0) afterScheme.substring(slash) else ""

        return onlyPath.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            // 跳过路由关键字本身
            .lastOrNull { it != "s" && it != "share" && it.length in 1..64 }
    }

    /** URL 上的 `?code=` / `?pwd=` / `?shareCode=` 提取码 */
    internal fun extractCodeFromUrl(url: String): String? {
        Regex("""[?&](?:code|pwd|password|shareCode|share_code|extract)=([A-Za-z0-9]+)""")
            .find(url)?.let { return it.groupValues[1] }
        return null
    }

    // ============================================================
    // JSON 取值（用 Gson，不用正则 —— 正则会被转义引号和嵌套对象坑）
    // ============================================================

    private fun JsonObject.strOrNull(k: String): String? = runCatching {
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun JsonObject.intOrNull(k: String): Int? = runCatching {
        get(k)?.takeIf { !it.isJsonNull }?.asInt
    }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? = runCatching {
        get(k)?.takeIf { !it.isJsonNull }?.asLong
    }.getOrNull()

    private fun JsonObject.boolOrNull(k: String): Boolean? = runCatching {
        get(k)?.takeIf { !it.isJsonNull }?.asBoolean
    }.getOrNull()

    /** JSON 字符串转义 */
    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
}
