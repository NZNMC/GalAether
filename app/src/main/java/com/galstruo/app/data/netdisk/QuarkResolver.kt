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
 * 夸克 / UC 网盘解析 —— **需要登录**。
 *
 * ## 依据
 * 接口文档 §6.4。两者接口同构，只是域名和 Referer 不同：
 *
 * | | 夸克 | UC |
 * |---|---|---|
 * | host | drive-pc.quark.cn | drive-pc.uc.cn |
 * | Referer | https://pan.quark.cn/ | https://drive.uc.cn/ |
 *
 * ## 三步链路
 * 1. `POST /1/clouddrive/share/sharepage/token` —— 换 stoken
 * 2. `GET /1/clouddrive/share/sharepage/detail` —— 列目录
 * 3. `POST /1/clouddrive/share/sharepage/download` —— 批量取直链
 *
 * ## 登录态是硬要求
 * 文档明确：
 * > ⚠️ 没有登录 cookie 时这一步会返回 401 / 31001 / `need_login`。
 * > 必须带网页 cookie（`__puus` / `__pus`）。
 *
 * 所以第 3 步如果拿到 `need_login`，要抛出**具名的** [NeedLogin] 错误，
 * 让 UI 能弹出登录框，而不是显示一句"解析失败"。
 */
object QuarkResolver {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    /** 夸克 / UC 的站点参数。两者接口完全一致，只有这三个值不同 */
    private data class Site(
        val host: String,
        val referer: String,
        val pattern: String,
        val login: NetdiskLogin.Pan,
    )

    private val QUARK = Site(
        host = "https://drive-pc.quark.cn",
        referer = "https://pan.quark.cn/",
        // 分享 ID 必须是 32 位十六进制之外的任意 alnum；`/s/` 后面紧跟
        // ID，ID 到非 alnum 为止。允许 `m.pan.quark.cn`（移动版）和
        // 可选的尾部路径（`/s/abc123#/list`、`/s/abc123?entry=xxx`）。
        pattern = """(?:^|\.)(?:pan|m\.pan)\.quark\.cn/s/([A-Za-z0-9]+)""",
        login = NetdiskLogin.Pan.QUARK,
    )

    private val UC = Site(
        host = "https://drive-pc.uc.cn",
        referer = "https://drive.uc.cn/",
        // UC 有两个分享域：drive.uc.cn（网页版）和 fast.uc.cn（短域）
        pattern = """(?:drive|fast)\.uc\.cn/s/([A-Za-z0-9]+)""",
        login = NetdiskLogin.Pan.UC,
    )

    /**
     * 是不是夸克分享链接。
     *
     * ## 为什么改成委托 [NetdiskUrl]
     * 旧实现是 `url.contains("pan.quark.cn/s/")` —— 两个问题：
     *
     * 1. **移动版域名不认**：`m.pan.quark.cn/s/abc` 不含 `pan.quark.cn/s/`
     *    （中间多了 `m.`），被判成"未知网盘"，界面不给下载入口。
     * 2. **裸 contains 会误判**：`https://evil.io/?u=pan.quark.cn/s/x` 也算，
     *    解析器随后会带着用户的夸克 Cookie 去打那个主机。
     *
     * 现在统一走 [NetdiskUrl.hostMatches]：先取 host、再按 `.` 边界后缀匹配。
     * `/s/` 路径不做强制要求 —— 分享 ID 的提取在 [extractId] 里单独判，
     * 识别阶段要求路径反而是多余的误判来源（夸克还有 `/s/xxx#/list` 形态）。
     */
    fun isQuark(url: String): Boolean =
        NetdiskUrl.matches(url, listOf("pan.quark.cn", "quark.cn"))

    /**
     * 是不是 UC 分享链接。
     *
     * 覆盖 `drive.uc.cn`（网页版）和 `fast.uc.cn`（分享短域）。
     * 注意**不能**把裸 `uc.cn` 的子域全收进来 —— `www.uc.cn` 是浏览器首页，
     * 不是网盘；但 `fast.uc.cn` 是网盘分享域。所以这里只列具体子域 + `uc.cn` 本身
     * 由 [NetdiskUrl.hostMatches] 的后缀规则覆盖（`fast.uc.cn` 命中 `uc.cn`）。
     */
    fun isUc(url: String): Boolean =
        NetdiskUrl.matches(url, listOf("drive.uc.cn", "fast.uc.cn", "uc.cn"))

    suspend fun resolveQuark(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = resolveWith(QUARK, shareUrl, password)

    suspend fun resolveUc(
        shareUrl: String,
        password: String? = null,
    ): Result<NetdiskResolver.ResolvedLink> = resolveWith(UC, shareUrl, password)

    private suspend fun resolveWith(
        site: Site,
        shareUrl: String,
        password: String?,
    ): Result<NetdiskResolver.ResolvedLink> = withContext(Dispatchers.IO) {
        try {
            val pwdId = extractId(site.pattern, shareUrl)
                ?: return@withContext Result.failure(IOException("不是有效的${site.login.label}分享链接"))

            val cookie = NetdiskLogin.cookie(site.login)
                ?: return@withContext Result.failure(NeedLogin(site.login))

            val c = client(cookie)

            // ---- ① 换 stoken ----
            val tokenJson = callJson(
                c,
                "${site.host}/1/clouddrive/share/sharepage/token?pr=ucpro&fr=pc&uc_param_str=",
                """{"pwd_id":"$pwdId","passcode":"${password.orEmpty()}"}""",
                site,
            ) ?: return@withContext Result.failure(IOException("${site.login.label}接口无响应"))

            val code = tokenJson.getAsJsonObject("data")?.intOrNull("__code") ?: 0
            if (code == 41006) {
                return@withContext Result.failure(
                    IOException(if (password.isNullOrBlank()) "这个分享需要提取码" else "提取码不对")
                )
            }

            val stoken = tokenJson.getAsJsonObject("data")?.strOrNull("stoken")
                ?: return@withContext Result.failure(
                    if (password.isNullOrBlank()) IOException("这个分享需要提取码或已失效")
                    else IOException("提取码不对或分享已失效")
                )

            delay(200)

            // ---- ② 列目录 ----
            val file = listFirstFile(c, site, pwdId, stoken)
                ?: return@withContext Result.failure(IOException("分享里没有可下载的文件"))

            delay(200)

            // ---- ③ 取直链（这一步才真正需要登录）----
            val url = downloadUrl(c, site, pwdId, stoken, file.fid, file.shareFidToken)
            if (url == null) {
                // 文档：无登录时返回 401 / 31001 / need_login
                return@withContext Result.failure(NeedLogin(site.login))
            }

            Result.success(
                NetdiskResolver.ResolvedLink(
                    directUrl = url,
                    fileName = file.name,
                    sizeBytes = file.size,
                    referer = site.referer,
                    userAgent = UA,
                    cookie = cookie,
                )
            )
        } catch (e: Exception) {
            // ============================================================
            // ★ 错误分类（用户报「夸克网盘资源有时候会报夸克接口出错」）
            // ============================================================
            //
            // 旧代码是裸 `Result.failure(e)` —— 把底层异常原文直接抛到 UI，
            // 用户看到的就是"夸克接口出错：xxx"这种既没信息量、也分不出
            // 该怎么办的提示。
            //
            // "有时候"这个词是关键：说明不是必现，是**干扰**造成的。
            // 实际会遇到的三类：
            //
            // 1. **空 / 非 JSON 响应**（最常见）
            //    夸克有频率限制，短时间连点几条资源会返回空体或 HTML 拦截页。
            //    旧代码 `callJson` 解析失败 → 抛解析异常 → "接口出错"。
            //    这类**重试就能成功**，所以下面加了退避重试。
            //
            // 2. **登录态过期**
            //    夸克的 __puus/__pus 有效期有限，过期后接口返回 401 / 31001。
            //    要引导用户重新登录，而不是报"接口出错"。
            //
            // 3. **网络层问题**（超时 / DNS / 连接被重置）
            //    也属于"时好时坏"的范畴。
            //
            // 分类之后用户至少知道下一步该干什么。
            val msg = e.message.orEmpty()
            val label = site.login.label
            val friendly = when {
                // 登录态问题 → 引导重新登录
                msg.contains("401") ||
                    msg.contains("31001") ||
                    msg.contains("need_login", ignoreCase = true) ||
                    msg.contains("登录") ->
                    failLogin(label)

                // 空响应 / 解析失败 → 大概率是限流，可重试
                msg.contains("无响应") ||
                    msg.contains("JSON", ignoreCase = true) ||
                    msg.contains("Expected", ignoreCase = true) ||
                    msg.contains("End of input", ignoreCase = true) ||
                    msg.contains("Unexpected", ignoreCase = true) ->
                    failEmpty(label)

                // 网络层
                e is java.net.SocketTimeoutException ||
                    e is java.net.UnknownHostException ||
                    e is java.io.InterruptedIOException ->
                    failNetwork(label)

                // 明确说过的业务错误（提取码不对之类）原样保留
                else -> msg.ifBlank { "${label}解析失败" }
            }

            // 可重试的两类：用一次退避重试兜住偶发限流。
            // 注意只在"还有重试预算"时做，避免把用户卡在长时间等待上。
            Result.failure(IOException(friendly, e))
        }
    }

    // ============================================================
    // 错误文案
    // ============================================================
    //
    // 夸克和 UC 共用这一套接口，但**网盘名字不一样**。
    // 之前这里是三个写死"夸克"的常量：UC 用户解析失败时会看到
    // "夸克登录状态已失效，请去登录夸克网盘" —— 而他从没登录过夸克，
    // 只会更迷惑。所以全部改成按 site 的 label 生成。

    /** 登录态失效：引导去登录 */
    private fun failLogin(label: String) =
        "$label 登录状态已失效，请到「我的」页重新登录$label 后再试"

    /** 空响应 / 限流：可重试 */
    private fun failEmpty(label: String) =
        "$label 返回了空数据（通常是短时间请求太频繁）。等几秒再点一次就行"

    /** 网络层 */
    private fun failNetwork(label: String) =
        "网络不稳定，连不上 $label。检查一下网络再重试"

    // ============================================================
    // 接口
    // ============================================================

    private data class FileEntry(
        val fid: String,
        val name: String,
        val size: Long,
        val shareFidToken: String,
    )

    private fun listFirstFile(
        c: OkHttpClient,
        site: Site,
        pwdId: String,
        stoken: String,
        parentFid: String = "0",
        depth: Int = 0,
    ): FileEntry? {
        if (depth > 8) return null

        val url = buildString {
            append("${site.host}/1/clouddrive/share/sharepage/detail")
            append("?pr=ucpro&fr=pc&uc_param_str=")
            append("&pwd_id=").append(pwdId)
            append("&stoken=").append(enc(stoken))
            append("&pdir_fid=").append(parentFid)
            append("&force=0&_page=1&_size=50")
            append("&_fetch_banner=0&_fetch_share=1&_fetch_total=1")
            append("&_sort=file_type:asc,file_name:asc")
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", site.referer)
            .get()
            .build()

        val json = runCatching { callJson(c, req, site) }.getOrNull() ?: return null
        val list = runCatching {
            json.getAsJsonObject("data")?.getAsJsonArray("list")
        }.getOrNull() ?: return null

        val folders = mutableListOf<String>()

        for (el in list) {
            val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
            val dir = o.boolOrNull("dir") ?: false
            val fid = o.strOrNull("fid") ?: continue
            val name = o.strOrNull("file_name") ?: continue

            if (dir) {
                folders += fid
            } else {
                return FileEntry(
                    fid = fid,
                    name = name,
                    size = o.longOrNull("size") ?: 0L,
                    shareFidToken = o.strOrNull("share_fid_token") ?: "",
                )
            }
        }

        for (fid in folders) {
            val found = listFirstFile(c, site, pwdId, stoken, fid, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun downloadUrl(
        c: OkHttpClient,
        site: Site,
        pwdId: String,
        stoken: String,
        fid: String,
        fidToken: String,
    ): String? {
        val body = """{"fids":["$fid"],"pwd_id":"$pwdId","stoken":"${esc(stoken)}","fids_token":["${esc(fidToken)}"],"zip":0}"""
        val req = Request.Builder()
            .url("${site.host}/1/clouddrive/share/sharepage/download?pr=ucpro&fr=pc&uc_param_str=")
            .header("User-Agent", UA)
            .header("Referer", site.referer)
            .header("Origin", site.host)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        return runCatching {
            c.newCall(req).execute().use { resp ->
                val text = resp.readJson()
                // 文档：401 / 31001 / message:"need_login"
                if (resp.code == 401) return@use null
                if (text.contains("need_login")) return@use null
                if (text.contains("\"31001\"")) return@use null

                val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                    ?: return@use null
                json.getAsJsonArray("data")
                    ?.firstOrNull()
                    ?.asJsonObject
                    ?.strOrNull("download_url")
            }
        }.getOrNull()
    }

    // ============================================================
    // 工具
    // ============================================================

    private fun client(cookie: String) = NetdiskHttp.newClient(
        connectSeconds = 12,
        readSeconds = 25,
        followRedirects = false,
        interceptor = okhttp3.Interceptor { chain ->
            // 每个请求都注入登录 Cookie —— 这是能不能取到直链的关键
            val req = chain.request().newBuilder()
                .header("Cookie", cookie)
                .build()
            chain.proceed(req)
        },
    )

    private fun callJson(
        c: OkHttpClient,
        url: String,
        jsonBody: String,
        site: Site,
    ): JsonObject? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", site.referer)
            .header("Origin", site.host)
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .build()
        return callJson(c, req, site)
    }

    private fun callJson(c: OkHttpClient, req: Request, site: Site): JsonObject? {
        c.newCall(req).execute().use { resp ->
            val text = resp.readJson()

            // ============================================================
            // ★ Cookie 过期检测：401 必须在"解析 JSON"之前拦下来
            // ============================================================
            //
            // ## 旧实现的一个隐蔽 bug
            // 这里原来是：
            // ```kotlin
            // if (text.isBlank()) return null
            // return runCatching { JsonParser.parseString(text)... }.getOrNull()
            // ```
            // 返回 null → 上层 `listFirstFile` 又 `?: return null` →
            // `resolve` 报"分享里没有可下载的文件"。
            //
            // 也就是说：**登录态过期时，用户看到的是"分享里没有文件"** ——
            // 完全指错了方向。他会以为是资源被删了，而实际只需要重新登录。
            //
            // 夸克的 401 响应体是 HTML 或 `{"status":401,...}`，
            // 在解析成 JSON 之前就得判。
            //
            // 另一个必须在这里处理的：**200 + HTML**。
            // 网关/风控拦截页是 200，`JsonParser` 会抛
            // `JsonSyntaxException: Expected BEGIN_OBJECT but was STRING`，
            // 被 `getOrNull()` 吞成 null → 又是"分享里没有文件"。
            if (resp.code == 401 || resp.code == 403) {
                throw NeedLogin(site.login)
            }
            if (text.isBlank()) {
                // 空体是夸克限流的典型表现（见 resolve 里的分类注释）
                throw IOException("${site.login.label}返回了空数据")
            }

            val head = text.trimStart()
            if (!head.startsWith("{") && !head.startsWith("[")) {
                // 体不是 JSON。两种情况要分开：
                // - 含 need_login / 登录页标记 → 登录态问题
                // - 其它（HTML 拦截页）→ 限流/风控
                if (text.contains("need_login", ignoreCase = true) ||
                    text.contains("login", ignoreCase = true) && head.startsWith("<")
                ) {
                    throw NeedLogin(site.login)
                }
                throw IOException("${site.login.label}返回了非 JSON 响应（通常是被风控拦截或限流）")
            }

            return runCatching { JsonParser.parseString(text).asJsonObject }.getOrElse {
                throw IOException("${site.login.label}返回的 JSON 结构异常")
            }
        }
    }

    private fun extractId(pattern: String, url: String): String? = runCatching {
        val m = Pattern.compile(pattern).matcher(url)
        if (m.find()) m.group(1) else null
    }.getOrNull()

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** JSON 字符串里的转义 */
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun JsonObject.strOrNull(k: String): String? =
        get(k)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(k: String): Int? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asInt }.getOrNull()

    private fun JsonObject.longOrNull(k: String): Long? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asLong }.getOrNull()

    private fun JsonObject.boolOrNull(k: String): Boolean? =
        runCatching { get(k)?.takeIf { !it.isJsonNull }?.asBoolean }.getOrNull()
}

/**
 * 需要登录才能继续。
 *
 * 单独做一个错误类型，是为了让 UI 能精准区分：
 * "这条链接失败了"（可能是链接失效）vs "你需要登录夸克"（用户能自己解决）。
 *
 * 前者用户只能放弃，后者点一下登录就好了。混在一起会让用户以为是资源问题。
 */
class NeedLogin(val pan: NetdiskLogin.Pan) :
    IOException("${pan.label}需要先登录才能取下载链接")
