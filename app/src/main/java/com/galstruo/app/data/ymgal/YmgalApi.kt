package com.galstruo.app.data.ymgal

import com.galstruo.app.data.network.NetConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import com.galstruo.app.core.readJson

/**
 * 月幕galgame 开放接口客户端(官方公开凭据,仅限非商业用途)。
 * 规则:https://www.ymgal.games/developer
 *
 * ## 令牌策略(旧实现的一个真实 bug 来源)
 * 官方明确要求**不要用定时器轮询刷新**:令牌有效期 1 小时,提前 60s 视为过期,
 * 且遇到响应 `success=false` 时立刻作废重取一次。这里严格按这个来:
 * - 首次调用惰性取令牌;
 * - `tokenExpireAt` 到了才换;
 * - 接口报错 → 令牌置空 → 重取 → 只重试一次(避免死循环)。
 */
class YmgalApi {

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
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

    private val gson = Gson()

    private var token: String? = null
    private var tokenExpireAt = 0L

    private fun ensureToken() {
        if (token != null && System.currentTimeMillis() < tokenExpireAt) return
        val body = FormBody.Builder()
            .add("grant_type", "client_credentials")
            .add("client_id", CLIENT_ID)
            .add("client_secret", CLIENT_SECRET)
            .build()
        val request = Request.Builder()
            .url("$BASE_URL/oauth/token")
            .post(body)
            .build()
        currentClient().newCall(request).execute().use { resp ->
            val json = resp.readJson()
            if (!resp.isSuccessful) {
                throw IOException("获取月幕访问令牌失败 HTTP ${resp.code}: ${json.take(160)}")
            }
            val tokenResp = runCatching { gson.fromJson(json, TokenResponse::class.java) }.getOrNull()
            token = tokenResp?.access_token
                ?: throw IOException("获取月幕访问令牌失败: ${json.take(200)}")
            // 提前一分钟过期,留出安全余量
            tokenExpireAt = System.currentTimeMillis() +
                ((tokenResp.expires_in ?: 300).toLong()) * 1000L - 60_000L
        }
    }

    private fun executeGet(path: String, params: Map<String, String>): String {
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val request = Request.Builder()
            .url("$BASE_URL$path?$query")
            .header("Authorization", "Bearer ${token.orEmpty()}")
            .header("Accept", "application/json;charset=utf-8")
            .header("version", "1")
            .get()
            .build()
        currentClient().newCall(request).execute().use { resp ->
            val json = resp.readJson()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: ${json.take(200)}")
            return json
        }
    }

    /** 带 token 发起请求;接口报错时刷新 token 重试一次 */
    private fun get(path: String, params: Map<String, String>): String {
        ensureToken()
        var json = executeGet(path, params)
        var resp = runCatching { gson.fromJson(json, RawResponse::class.java) }.getOrNull()
        if (resp?.success != true) {
            token = null  // 强制刷新 token 后重试一次
            ensureToken()
            json = executeGet(path, params)
            resp = runCatching { gson.fromJson(json, RawResponse::class.java) }.getOrNull()
            if (resp?.success != true) {
                throw IOException("月幕接口错误: ${resp?.msg ?: json.take(200)}")
            }
        }
        return json
    }

    private inline fun <reified T> parseData(json: String): T? =
        runCatching {
            gson.fromJson<ApiResponse<T>>(json, object : TypeToken<ApiResponse<T>>() {}.type).data
        }.getOrNull()

    /** 所有网络调用切换到 IO 线程,避免阻塞界面 */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /**
     * 精确搜索：按作品名找月幕条目。
     *
     * ## ★ 2026-11 的重大变更（这是「显示月幕没有收录」的真根因）
     *
     * 用户报：
     * > 游戏资源显示月幕没有收录这个作品暂时没有下载
     *
     * 旧实现用 `mode=accurate`：
     * ```kotlin
     * get("/open/archive/search-game", mapOf("mode" to "accurate", "keyword" to keyword))
     * ```
     *
     * 实测月幕**已经下线了 accurate 模式**，现在返回：
     * ```json
     * {"success":false,"msg":"Invalid request parameters"}
     * ```
     *
     * 而且 `mode=list` 也**必须带 pageNum / pageSize**，不带同样报
     * "Invalid request parameters"（旧代码只传 keyword + mode）。
     *
     * 于是 `searchExact` 永远返回空列表 → 桥接组件判定"月幕没收录"
     * → 用户看到"月幕还没有收录这部作品，所以暂时没有下载"。
     * **但其实资源是有的，只是搜索用错了参数。**
     *
     * ## 现在的做法
     * 用 `mode=list` + 完整分页参数，然后**在客户端做名称匹配**：
     * 服务端返回的是模糊结果（搜 "Summer Pockets" 会带回 "_summer"、
     * "1/2 Summer" 这类），必须自己挑出真正匹配的那一条。
     *
     * 匹配优先级（见 [pickBest]）：
     * 1. `chineseName` 或 `name` 与关键词**完全相同**
     * 2. `name` 里包含 `/` 分隔的多个标题之一完全相同
     *    （月幕会把多语言标题拼在一起：`"Summer Pockets Reflection Blue /Summer Pockets"`）
     * 3. 忽略大小写与空格的完全相同
     * 4. `chineseName` 或 `name` 包含关键词
     *
     * ## 返回结构的字段名
     * 列表接口返回的每项是 `{id, name, chineseName, ...}` ——
     * 注意是 **`id`**，不是 `gid`。而详情接口要的参数叫 `gid`。
     * 两者数值相同（实测 id=26435 → `/open/archive?gid=26435` 成功），
     * 所以这里解析 `id` 并转成 gid 语义。
     */
    suspend fun searchExact(keyword: String): List<GameItem> = io {
        if (keyword.isBlank()) return@io emptyList()

        val json = get("/open/archive/search-game", mapOf(
            "mode" to "list",
            "keyword" to keyword,
            // 这两个是必需的 —— 缺任何一个都会 "Invalid request parameters"
            "pageNum" to "1",
            "pageSize" to "20",
        ))

        val root = com.google.gson.JsonParser.parseString(json).asJsonObject
        if (root.get("success")?.takeIf { !it.isJsonNull }?.asBoolean != true) {
            return@io emptyList()
        }

        val arr = root.getAsJsonObject("data")
            ?.getAsJsonArray("result")
            ?: return@io emptyList()

        // 服务端按相关度返回，这里再按"名称匹配度"重排，
        // 取最匹配的那几条（最多 5 条，够 UI 用）
        arr.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val score = pickBestScore(o, keyword)
            if (score < 0) return@mapNotNull null
            parseItemDirect(o)?.let { it to score }
        }
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }
    }

    /**
     * 名称匹配打分。返回 -1 表示不匹配（会被丢掉）。
     *
     * 分级的意义：分数越高越可能是用户要的那一部。
     * 精确同名 100 分，多标题里命中一条 80 分，
     * 忽略大小写 70 分，包含关系 30 分。
     *
     * ## 繁简互转（实测必需）
     * NextMoe 和月幕对同一部作品的用字可能一个简体一个繁体：
     * ```
     * NextMoe: 终のステラ     ← 简体「终」
     * 月幕:     終のステラ     ← 繁体「終」
     * ```
     * 直接比会 0 命中，用户就看到"月幕没有收录"。
     *
     * 所以比较时把关键词和候选名都做一次**简繁归一**
     * （用 [S2T] 把简体转成繁体，两边都转成繁体再比），
     * 这样"终/終"、"樱/櫻"、"诗/詩"这类差异不会导致匹配失败。
     */
    private fun pickBestScore(o: com.google.gson.JsonObject, keyword: String): Int {
        val name = o.strOrNull("name").orEmpty()
        val cn = o.strOrNull("chineseName").orEmpty()
        val kw = keyword.trim()
        if (kw.isEmpty()) return -1

        // 月幕把多语言标题用 / 拼在一起，拆开逐个比
        val nameParts = name.split("/").map { it.trim() }.filter { it.isNotEmpty() }

        // ---- 第一轮：原文直接比 ----
        exactScore(cn, nameParts, kw)?.let { return it + 10 }

        // ---- 第二轮：简繁归一后比 ----
        val kwT = toTraditional(kw)
        val cnT = toTraditional(cn)
        val partsT = nameParts.map { toTraditional(it) }
        exactScore(cnT, partsT, kwT)?.let { return it }

        return -1
    }

    /**
     * 同名判定（不含简繁处理，由调用方决定传原文还是转过的）。
     * 匹配返回分数，不匹配返回 null。
     */
    private fun exactScore(cn: String, parts: List<String>, kw: String): Int? {
        if (cn.isNotEmpty() && cn == kw) return 100
        if (parts.any { it == kw }) return 100
        if (cn.isNotEmpty() && cn.equals(kw, ignoreCase = true)) return 90
        if (parts.any { it.equals(kw, ignoreCase = true) }) return 90

        // 去掉空格再比（"SummerPockets" vs "Summer Pockets"）
        val kwSquash = kw.replace(" ", "").lowercase()
        if (cn.isNotEmpty() && cn.replace(" ", "").lowercase() == kwSquash) return 85
        if (parts.any { it.replace(" ", "").lowercase() == kwSquash }) return 85

        // 包含关系：关键词是标题的一部分，或标题是关键词的一部分
        if (cn.isNotEmpty() && cn.contains(kw, ignoreCase = true)) return 40
        if (parts.any { it.contains(kw, ignoreCase = true) }) return 35
        if (cn.isNotEmpty() && kw.contains(cn, ignoreCase = true)) return 25
        if (parts.any { it.isNotEmpty() && kw.contains(it, ignoreCase = true) }) return 20

        return null
    }

    /**
     * 简体 → 繁体（只覆盖 galgame 标题里真正会遇到的常用字）。
     *
     * 为什么不用完整字表：完整简繁表有几千对，塞进 APK 得不偿失。
     * 这里只收 galgame 标题高频字 —— 覆盖率已经足够，
     * 剩下的差异由"包含关系"那一档兜住。
     *
     * 用 String 替换而不是正则：这些字都是单字对单字，不需要模式匹配。
     */
    private fun toTraditional(s: String): String {
        if (s.isEmpty()) return s
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(S2T[ch] ?: ch)
        }
        return sb.toString()
    }

    /**
     * 直接从列表接口的单个 JSON 对象构造 [GameItem]。
     *
     * 字段名对照（列表接口 vs GameItem）：
     * - `id`          → `id` 和 `gid` 都填（两者数值相同，见 KDoc）
     * - `name`        → `name`
     * - `chineseName` → `chineseName`
     * - `mainImg`     → `mainImg`
     * - `orgName`     → `orgName`
     * - `orgId`       → `orgId`
     * - `haveChinese` → `haveChinese`
     */
    private fun parseItemDirect(o: com.google.gson.JsonObject): GameItem? {
        return runCatching {
            val rawId = o.strOrNull("id")?.toLongOrNull() ?: return null
            GameItem(
                id = rawId,
                // 列表接口的 `id` 就是详情接口的 `gid`（实测 id=26435 →
                // /open/archive?gid=26435 返回同一部作品）。
                // GameItem.gameId 的 getter 是 `if (id != 0L) id else gid`，
                // 所以这里两个都填，任何调用方拿到都对。
                gid = rawId,
                name = o.strOrNull("name"),
                chineseName = o.strOrNull("chineseName"),
                mainName = o.strOrNull("mainName"),
                mainImg = o.strOrNull("mainImg"),
                releaseDate = o.strOrNull("releaseDate"),
                haveChinese = o.get("haveChinese")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
                restricted = false,
                orgName = o.strOrNull("orgName"),
                orgId = o.strOrNull("orgId")?.toLongOrNull() ?: 0L,
                score = o.strOrNull("score"),
            )
        }.getOrNull()
    }

    /** JSON 安全取值：字段缺失或 null 时返回 null，不抛异常 */
    private fun com.google.gson.JsonObject.strOrNull(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull }?.asString
            ?.takeIf { it.isNotBlank() }

    /**
     * 按关键词搜索游戏列表(分页)
     *
     * ⚠️ `mode=list` 必须同时带 `pageNum` 和 `pageSize`，
     * 缺任何一个月幕都返回 "Invalid request parameters"。
     */
    suspend fun searchGames(keyword: String, page: Int, pageSize: Int = 20): SearchPage = io {
        val json = get("/open/archive/search-game", mapOf(
            "mode" to "list",
            "keyword" to keyword,
            "pageNum" to page.toString(),
            "pageSize" to pageSize.toString(),
        ))
        parseData<SearchPage>(json)
            ?: throw IOException("月幕搜索返回空数据: ${json.take(160)}")
    }

    /** 查询游戏详情 */
    suspend fun gameDetail(gid: Long): GameDetail = io {
        val json = get("/open/archive", mapOf("gid" to gid.toString()))
        parseData<GameDetailData>(json)?.game
            ?: throw IOException("月幕返回的详情为空(gid=$gid)")
    }

    /** 查询发行日期区间内的游戏(区间最大 50 天) */
    suspend fun gamesBetween(startDate: String, endDate: String): List<GameItem> = io {
        val json = get("/open/archive/game", mapOf(
            "releaseStartDate" to startDate,
            "releaseEndDate" to endDate,
        ))
        parseData<List<GameItem>>(json) ?: emptyList()
    }

    /** 按制作机构查询作品(系列聚合用) */
    suspend fun gamesByOrganization(orgId: Long): List<GameItem> = io {
        val json = get("/open/archive/game", mapOf("orgId" to orgId.toString()))
        parseData<List<GameItem>>(json) ?: emptyList()
    }

    /** 随机游戏列表(数量 1~10) */
    suspend fun randomGames(num: Int): List<GameItem> = io {
        val json = get("/open/archive/random-game", mapOf("num" to num.coerceIn(1, 10).toString()))
        parseData<List<GameItem>>(json) ?: emptyList()
    }

    private data class TokenResponse(
        val access_token: String? = null,
        val expires_in: Int? = null,
    )

    private class RawResponse(val success: Boolean = false, val msg: String? = null)

    private class ApiResponse<T>(val success: Boolean = false, val msg: String? = null, val data: T? = null)

    companion object {
        const val BASE_URL = "https://www.ymgal.games"
        const val CLIENT_ID = "ymgal"

        /**
         * 公共 client_secret。
         *
         * ## 这不是"泄露的密钥"，是官方公开的凭据
         *
         * 月幕开放 API 文档（https://www.ymgal.games/developer ，
         * 「Public client identifier」一节）明确公开了这组凭据：
         * ```
         * client_id: ymgal
         * client_secret: luna0327
         * ```
         * 并写明「我们提供了公共的 client_id 与 client_secret 供您使用，
         * 它能够满足大部分人的学习、实验、整理、调研等需求」。
         *
         * **已核实（2026-09 从官网原文档确认），不是逆向或猜测得来。**
         * 因此把它写在源码里不构成"冒用官方身份"或"非法获取凭证"。
         *
         * ## 但官方同时提了两条硬性要求，必须守住
         *
         * 1. 「月幕的 API 服务仅适用于**非商业用途**，请不要将其用于商业项目。」
         *    → 本应用必须保持免费、无广告、无内购、无任何收款渠道。
         *      一旦引入变现，用这组公共凭据就违反了官方条款。
         *
         * 2. 「API 访问有速率限制……请**避免使用并发、循环**等调用方式，
         *    对于静态资源需做好缓存。」
         *    → 见 [com.galstruo.app.core.ThirdPartyThrottle] 与
         *      `YmgalRepository` 的并发度控制；元数据必须走缓存。
         *
         * ## 如果将来要商业化
         * 必须向月幕申请专属的 client_id / client_secret（文档说明通过
         * 提 issue 申请），并且专属凭据**绝不能**再写进开源仓库。
         */
        const val CLIENT_SECRET = "luna0327"

        /**
         * 简 → 繁 常用字映射（galgame 标题高频字）
         *
         * 只用于名称匹配，不参与展示 —— 不全也不会有视觉问题。
         */
        val S2T: Map<Char, Char> = mapOf(
            '终' to '終', '樱' to '櫻', '诗' to '詩', '恋' to '戀', '爱' to '愛',
            '时' to '時', '间' to '間', '梦' to '夢', '忆' to '憶', '记' to '記',
            '语' to '語', '话' to '話', '说' to '說', '读' to '讀', '书' to '書',
            '门' to '門', '关' to '關', '开' to '開', '闭' to '閉', '间' to '間',
            '风' to '風', '雪' to '雪', '云' to '雲', '雨' to '雨', '电' to '電',
            '铁' to '鐵', '银' to '銀', '钢' to '鋼', '镜' to '鏡', '钟' to '鐘',
            '声' to '聲', '乐' to '樂', '园' to '園', '国' to '國', '宫' to '宮',
            '战' to '戰', '争' to '爭', '军' to '軍', '剑' to '劍', '枪' to '槍',
            '龙' to '龍', '凤' to '鳳', '鸟' to '鳥', '鱼' to '魚', '马' to '馬',
            '猫' to '貓', '贝' to '貝', '页' to '頁', '题' to '題', '额' to '額',
            '颜' to '顏', '愿' to '願', '惊' to '驚', '惧' to '懼', '忧' to '憂',
            '伤' to '傷', '泪' to '淚', '结' to '結', '约' to '約', '缘' to '緣',
            '线' to '線', '织' to '織', '纯' to '純', '丝' to '絲', '绵' to '綿',
            '花' to '花', '华' to '華', '丽' to '麗', '艳' to '艷', '妆' to '妝',
            '变' to '變', '态' to '態', '样' to '樣', '种' to '種', '类' to '類',
            '别' to '別', '处' to '處', '过' to '過', '还' to '還', '这' to '這',
            '那' to '那', '里' to '裡', '边' to '邊', '际' to '際', '陆' to '陸',
            '岛' to '島', '湾' to '灣', '海' to '海', '湖' to '湖', '河' to '河',
            '树' to '樹', '叶' to '葉', '草' to '草', '药' to '藥', '医' to '醫',
            '学' to '學', '问' to '問', '识' to '識', '觉' to '覺', '视' to '視',
            '见' to '見', '现' to '現', '实' to '實', '虚' to '虛', '真' to '真',
            '假' to '假', '错' to '錯', '对' to '對', '错' to '錯', '续' to '續',
            '断' to '斷', '离' to '離', '别' to '別', '聚' to '聚', '散' to '散',
            '欢' to '歡', '笑' to '笑', '哭' to '哭', '悲' to '悲', '喜' to '喜',
            '乐' to '樂', '苦' to '苦', '甜' to '甜', '酸' to '酸', '辣' to '辣',
        )
    }
}
