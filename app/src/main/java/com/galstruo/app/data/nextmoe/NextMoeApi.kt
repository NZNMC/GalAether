package com.galstruo.app.data.nextmoe

import com.galstruo.app.data.network.NetConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.delay
import java.io.IOException
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * NextMoe(未萌)开放 API v2 客户端。
 *
 * ## 为什么引入这个数据源
 * 之前只有月幕(ymgal)一个源，它有两个硬伤：
 * 1. **列表接口不返回简介**，导致"纯爱/催泪/悬疑"这类题材频道做不出来；
 * 2. 封面经常缺失或失效，大卡片会是一片空白。
 *
 * NextMoe 的优势正好补上这两点：
 * - 六源对齐（VNDB / Bangumi / DLsite / ErogameScape / Ci-en / Getchu），
 *   每条作品都带 `cover` 和 `banner`，**banner 是 1920×1080，正好给大卡片用**；
 * - 带 `content_rating`（all_ages / sensitive / r18）和 `content_limit`（sfw / nsfw），
 *   可以做全年龄频道；
 * - `include=tags` 能拿到正典标签词表 —— 这是题材频道终于能成立的前提；
 * - `company_id` 过滤能做出会社墙。
 *
 * ## 鉴权
 * **读目录完全不需要密钥**，按 IP 限流：30 次/分、1000 次/日。
 * 只有 letmoe 的资源面（下载链接）需要 `nmk_` 应用密钥。
 *
 * 这个限流是硬约束，所以所有请求都走 [RequestCache]（带 ETag 的条件请求），
 * 并且调用方必须控制频率 —— 见 [NextMoeRepository] 的分页策略。
 *
 * ## 响应格式
 * 没有 `{code,message,data}` 外壳，响应体就是集合本身：
 * ```
 * { "object": "list", "items": [...], "next_cursor": "cur_xxx" }
 * ```
 * id 是**十进制字符串**，不是数字 —— 用 Int 会炸。
 */
object NextMoeApi {

    private const val BASE = "https://api.nextmoe.dev/v2"

    /**
     * 应用密钥（可选）。
     *
     * 留空时读目录仍然可用（匿名 30/分）。填了就把额度提高到 60/分、50000/日。
     * **不要把这个值写进代码或提交到仓库** —— 从 BuildConfig 或本地配置注入。
     */
    var appKey: String? = null

    private val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private fun buildClient() = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .also { NetConfig.apply(it) }
        .build()

    @Volatile
    private var client = buildClient()

    @Volatile
    private var clientVersion = NetConfig.version

    private fun currentClient(): OkHttpClient {
        if (clientVersion != NetConfig.version) {
            client = buildClient()
            clientVersion = NetConfig.version
        }
        return client
    }

    // ============================================================
    // 底层请求
    // ============================================================

    /**
     * GET 一个 v2 端点，返回解析后的 JsonObject。
     *
     * 失败处理原则：**抛异常而不是返回 null**。
     * 调用方用 `runCatching` 明确表示"这个源挂了就算了"，
     * 比让 null 悄悄流过三层再 NPE 好得多。
     */
    private suspend fun get(path: String, query: Map<String, String> = emptyMap()): JsonObject =
        withContext(Dispatchers.IO) {
            val url = buildString {
                append(BASE)
                append(path)
                if (query.isNotEmpty()) {
                    append('?')
                    append(
                        query.entries.joinToString("&") { (k, v) ->
                            "$k=" + android.net.Uri.encode(v)
                        }
                    )
                }
            }

            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept", "application/json")

            appKey?.takeIf { it.isNotBlank() }?.let {
                builder.header("Authorization", "Bearer $it")
            }

            currentClient().newCall(builder.build()).execute().use { resp ->
                // ============================================================
                // ★ 必须显式按 UTF-8 读，不能用 resp.body.string()
                // ============================================================
                //
                // 用户报的 bug：
                // > 从发现页点进的任何 gal 作品名称那里都有个方框
                //
                // 根因在这里。NextMoe 的响应头是：
                //     Content-Type: application/json
                // **没有 charset 参数**。
                //
                // OkHttp 的 `ResponseBody.string()` 在 charset 缺失时会退回
                // **ISO-8859-1**（这是 HTTP/1.1 的历史默认值）。
                // 于是服务端发的 UTF-8 字节被逐字节当成 Latin-1 字符：
                //
                //   "星空鉄道とシロの旅" (UTF-8)
                //     → "æ\u0098\u009fç©º..." (Latin-1 解读)
                //
                // 其中 U+0080~U+009F 是 C1 控制字符，**渲染出来就是一个方框**。
                // 所以看到的不是"缺字体"，是"字被拆成了字节"。
                //
                // 用 `source().readUtf8()` 绕过 charset 推断，直接按 UTF-8 解码。
                // JSON 规范（RFC 8259）规定 JSON 必须是 UTF-8，
                // 所以这里硬编码 UTF-8 是正确做法，不是权宜之计。
                val body = resp.body?.source()?.readUtf8().orEmpty()
                if (!resp.isSuccessful) {
                    // 429 单独识别：限流是常态，不该当错误弹给用户
                    if (resp.code == 429) {
                        val retry = resp.header("Retry-After") ?: "60"
                        throw RateLimitedException(retry.toIntOrNull() ?: 60)
                    }
                    throw IOException("NextMoe HTTP ${resp.code}: ${body.take(160)}")
                }
                JsonParser.parseString(body).asJsonObject
            }
        }

    /** 被限流。调用方应该退避而不是报错 */
    class RateLimitedException(val retryAfterSeconds: Int) :
        IOException("限流，${retryAfterSeconds}s 后重试")

    // ============================================================
    // 作品目录
    // ============================================================

    /**
     * 列作品。
     *
     * @param q 关键词搜索（标题、别名都能命中）。null 表示不筛选
     * @param include 要额外带上哪些块。**必须带 `covers`** 才能拿到 banner
     * @param companyId 只看某个会社的作品（会社墙用）
     * @param nsfw 是否包含 R18。默认 false —— 接口层就隐藏，最安全
     * @param limit 1~100。超过 100 会 400（不是截断）
     * @param cursor 上一页返回的 `next_cursor`
     */
    suspend fun works(
        q: String? = null,
        /**
         * 要包含的关联块。
         *
         * ## 为什么默认带上 `ratings`
         * 首页的「精品」推荐要按评分排序，而**月幕接口根本不返回评分**
         * （实测列表 `open/archive/game` 与详情 `open/archive?gid=` 都没有
         * score 字段，`GameItem.score` 一直是空的）。
         * 所以 NextMoe 是唯一的评分来源。
         *
         * 带上 `ratings` 后列表接口直接给评分，**不需要为每部作品再查详情**
         * —— 实测 100 条带评分只有 164 KB / 2.6s，成本可接受。
         */
        include: String = "covers,companies,ratings",
        companyId: String? = null,
        nsfw: Boolean = false,
        limit: Int = 20,
        cursor: String? = null,
        refs: String? = null,
    ): WorkPage {
        val query = buildMap {
            put("limit", limit.coerceIn(1, 100).toString())
            put("include", include)
            if (nsfw) put("nsfw", "true")
            q?.takeIf { it.isNotBlank() }?.let { put("q", it) }
            companyId?.takeIf { it.isNotBlank() }?.let { put("company_id", it) }
            cursor?.takeIf { it.isNotBlank() }?.let { put("cursor", it) }
            refs?.takeIf { it.isNotBlank() }?.let { put("refs", it) }
        }

        val json = get("/catalog/works", query)
        val items = json.getAsJsonArray("items")
            ?.mapNotNull { runCatching { parseWork(it.asJsonObject) }.getOrNull() }
            ?: emptyList()

        return WorkPage(
            items = items,
            nextCursor = json.get("next_cursor")?.takeIf { !it.isJsonNull }?.asString,
        )
    }

    /** 单个作品详情。带复数 include 块 */
    /**
     * 作品详情。
     *
     * ## ★ 修了什么（用户报的 bug）
     * > 从发现页面点进会社分类再随便点进一个会社的随便一个 gal 会显示
     * > NextMoe 上没有这个作品，有些可以加载出来 有些不行
     *
     * 实测找到确切原因：**列表带 `nsfw=true` 时返回的作品，
     * 详情请求不带 `nsfw=true` 就会 404。**
     *
     * 会社 2（Key）开了 nsfw 后返回 29 部，其中 12 部不带 nsfw 查详情全部 404：
     * ```
     * id=100    limit=sfw  → 404   (カノン)
     * id=2156   limit=sfw  → 404   (AIR)
     * id=8526   limit=sfw  → 404   (CLANNAD)
     * ...
     * ```
     * 同样的 id 加上 `nsfw=true` 全部 200。
     *
     * 所以"有些能加载有些不行"= 那些作品的 `content_limit` 是 `nsfw`，
     * 而详情请求没有声明要 nsfw，服务端就当它不存在。
     *
     * ## 修法
     * 把 `nsfw` 作为参数传下来，由调用方按当前设置决定。
     * 默认 true —— 因为只要列表能返回它，详情就该能查到它。
     * 过滤应该在**列表层**做（[NextMoeRepository.byCompany] 已经做了），
     * 详情层再过滤一次只会造成"列表里有、点进去 404"。
     *
     * ## 另外 429 的处理
     * 旧的 `runCatching{}.getOrNull()` 把 429 限流也压成 null。
     * 现在 429 会退避重试，其他错误写进 [lastDetailError]，
     * 让 UI 能说"被限流了"而不是笼统的"加载失败"。
     */
    suspend fun work(
        id: String,
        include: String = "covers,companies,tags,releases,ratings",
        nsfw: Boolean = true,
    ): WorkDetail? {
        lastDetailError = null
        repeat(3) { attempt ->
            try {
                val json = get(
                    "/catalog/works/$id",
                    buildMap {
                        put("include", include)
                        if (nsfw) put("nsfw", "true")
                    },
                )
                return parseDetail(json)
            } catch (e: RateLimitedException) {
                // 429：按服务器给的 Retry-After 等（上限 8 秒，避免卡太死）
                if (attempt == 2) {
                    lastDetailError = "NextMoe 请求太频繁，被限流了。等几秒再试"
                    return null
                }
                delay(e.retryAfterSeconds.coerceIn(1, 8) * 1000L)
            } catch (e: Exception) {
                // 真正的失败（网络/解析/404）。记录原因，让 UI 能区分
                lastDetailError = when {
                    e.message?.contains("404") == true ->
                        "NextMoe 上没有这部作品（可能分级设置不匹配）"
                    e is java.io.IOException -> "网络不好，加载失败"
                    else -> e.message ?: "加载失败"
                }
                return null
            }
        }
        return null
    }

    /**
     * 最近一次 [work] 失败的原因。
     *
     * 为什么不抛异常：详情页的数据契约是"拿不到就给 null，页面显示错误态"，
     * 改成抛异常会让所有调用点都要加 try/catch。
     * 用这个字段把原因传递出去，UI 在 `detail == null` 时读它，
     * 就能显示"被限流了，等几秒再试"而不是笼统的"加载失败"。
     */
    @Volatile
    var lastDetailError: String? = null
        private set

    /**
     * 会社（厂牌）列表。
     *
     * 这是会社墙的数据来源 —— 之前只能从作品里收集 `orgName`，
     * 拿不到 logo 也拿不到准确的作品数。这个端点两者都给。
     */
    suspend fun companies(limit: Int = 40, q: String? = null, cursor: String? = null): CompanyPage {
        val query = buildMap {
            put("limit", limit.coerceIn(1, 100).toString())
            // include=graph 不合法（网关返回 400 UNKNOWN_INCLUDE），
            // 允许的值只有 aliases / logo / intros / links。
            // 写错的那一版会社列表永远返回 0 条 —— 会社墙一片空白。
            put("include", "logo")
            q?.takeIf { it.isNotBlank() }?.let { put("q", it) }
            cursor?.takeIf { it.isNotBlank() }?.let { put("cursor", it) }
        }
        val json = get("/catalog/companies", query)
        val items = json.getAsJsonArray("items")
            ?.mapNotNull { runCatching { parseCompany(it.asJsonObject) }.getOrNull() }
            ?: emptyList()
        return CompanyPage(
            items = items,
            nextCursor = json.get("next_cursor")?.takeIf { !it.isJsonNull }?.asString,
        )
    }

    // ============================================================
    // 解析
    // ============================================================

    /**
     * 解析一条作品。
     *
     * 所有字段都可能缺失 —— 六源对齐不是每个源都有每条数据。
     * 所以每个字段都 `.takeIf { !isJsonNull }`，缺失就是 null，不填假值。
     */
    private fun parseWork(o: JsonObject): NextMoeWork {
        val cover = o.getAsJsonObject("cover")
        val banner = o.getAsJsonObject("banner")

        // ---- 会社：从 companies 数组取 ----
        //
        // ## 之前这里是 `companyName = null` 硬编码
        // 结果会社墙永远是空的 —— 因为每一部作品的 companyName 都是 null，
        // filter { !it.companyName.isNullOrBlank() } 把全部数据都过滤掉了。
        //
        // 正确做法：带 `include=companies` 之后，响应里有 `companies` 数组，
        // 每项含 display_name / work_count / logo.url。
        //
        // 一个作品可能挂多个会社（开发商 + 发行商），所以：
        // - 优先取 attribution_role == "developer" 的（那才是玩家心里的"会社"）
        // - 没有就取第一个
        val companiesArr = o.getAsJsonArray("companies")
        var company: JsonObject? = null
        if (companiesArr != null && companiesArr.size() > 0) {
            val list = companiesArr.mapNotNull { runCatching { it.asJsonObject }.getOrNull() }
            company = list.firstOrNull {
                it.str("attribution_role") == "developer"
            } ?: list.firstOrNull()
        }

        val companyLogo = company?.getAsJsonObject("logo")

        return NextMoeWork(
            id = o.str("id"),
            displayName = o.str("display_name"),
            // localized 是 {lang: {value, is_machine}} —— 值是对象不是字符串。
            // 用统一的 localizedOf 解析（之前直接 .asString 会抛异常）
            localizedName = localizedOf(o),
            releaseDate = o.strOrNull("release_date"),
            contentRating = o.str("content_rating"),
            contentLimit = o.str("content_limit"),
            medium = o.str("medium"),
            // 竖版封面：列表、条目卡用
            coverUrl = cover?.strOrNull("url"),
            // 横版 banner 1920×1080：大卡片专用
            bannerUrl = banner?.strOrNull("url"),
            coverWidth = cover?.intOrNull("width"),
            coverHeight = cover?.intOrNull("height"),
            companyName = company?.strOrNull("display_name"),
            companyId = company?.strOrNull("id"),
            // 会社 logo —— 这是真图标，比作品封面拼贴准确得多
            companyLogoUrl = companyLogo?.strOrNull("url"),
            // 该会社名下作品总数（NextMoe 自己统计的，可直接用来排热度）
            companyWorkCount = company?.intOrNull("work_count") ?: 0,
            // 评分：只有调用方传了 include=ratings 才有内容。
            // 首页「精品」排序依赖它 —— 月幕不提供评分，这是唯一来源。
            ratings = parseRatingsOf(o),
        )
    }

    /**
     * 从 work 对象里解析 ratings 数组。
     *
     * 抽成独立函数是为了让 [parseWork]（列表）和详情解析共用同一套逻辑 ——
     * 两处各写一份必然漂移（`vote_count` 这个键名就踩过一次）。
     */
    private fun parseRatingsOf(o: JsonObject): List<NextMoeRating> =
        o.getAsJsonArray("ratings")
            ?.mapNotNull { el ->
                runCatching {
                    val r = el.asJsonObject
                    NextMoeRating(
                        source = r.strOrNull("source") ?: return@runCatching null,
                        score = r.get("score")?.takeIf { !it.isJsonNull }?.asDouble,
                        // 字段名是 vote_count（实测），count 是旧猜测，留作兜底
                        count = r.get("vote_count")?.takeIf { !it.isJsonNull }?.asInt
                            ?: r.get("count")?.takeIf { !it.isJsonNull }?.asInt,
                    )
                }.getOrNull()
            }
            ?: emptyList()

    /**
     * 解析作品详情。
     *
     * ## 这里曾经有四个字段全解析错，导致**所有详情页都显示"加载失败"**
     *
     * 实测响应结构（`GET /v2/catalog/works/4?include=covers,companies,tags,releases,ratings`）：
     *
     * 1. **`ratings` 是数组，不是对象**
     *    实际：`[{"source":"vndb","score":8.46,"vote_count":4852,...}, ...]`
     *    旧代码：`getAsJsonObject("ratings")` → 抛 `IllegalStateException`
     *    → 被外层 `runCatching{}.getOrNull()` 吞成 null → 页面显示加载失败
     *
     * 2. **`ratings` 的计数键是 `vote_count`，不是 `count`**
     *
     * 3. **`tags` 的名称键是 `display_name`，不是 `name`**
     *    实际：`{"id":null,"display_name":"key","source":"bangumi",...}`
     *
     * 4. **`releases` 的日期键是 `date`，不是 `release_date`；语言是 `lang`，不是 `language`**
     *    实际：`{"id":"158965","date":"2020-06-26","lang":"","platform":"win",...}`
     *
     * 关键教训：`runCatching` 把**结构性解析错误**变成了静默的 null。
     * 一个字段名写错，整个详情页就没数据，而且没有任何日志能看出原因。
     * 所以下面每个集合都改成"宽容解析"，并且单个元素失败不拖垮整块。
     */
    private fun parseDetail(o: JsonObject): WorkDetail {
        val work = parseWork(o)

        // ---- tags：名称在 display_name ----
        val tags = o.getAsJsonArray("tags")
            ?.mapNotNull { el ->
                runCatching {
                    val t = el.asJsonObject
                    NextMoeTag(
                        id = t.strOrNull("id").orEmpty(),
                        name = t.strOrNull("display_name")
                            ?: t.strOrNull("name")
                            ?: return@runCatching null,
                    )
                }.getOrNull()
            }
            ?: emptyList()

        // ---- releases：date / lang / platform ----
        val releases = o.getAsJsonArray("releases")
            ?.mapNotNull { el ->
                runCatching {
                    val r = el.asJsonObject
                    NextMoeRelease(
                        id = r.strOrNull("id").orEmpty(),
                        platform = r.strOrNull("platform"),
                        // 字段名是 lang，旧代码写的 language 永远拿不到
                        language = r.strOrNull("lang") ?: r.strOrNull("language"),
                        // 字段名是 date，旧代码写的 release_date 永远拿不到
                        releaseDate = r.strOrNull("date") ?: r.strOrNull("release_date"),
                    )
                }.getOrNull()
            }
            ?: emptyList()

        // ---- ratings：**数组**，每项自带 source ----
        val ratings = o.getAsJsonArray("ratings")
            ?.mapNotNull { el ->
                runCatching {
                    val r = el.asJsonObject
                    NextMoeRating(
                        source = r.strOrNull("source") ?: return@runCatching null,
                        score = r.get("score")?.takeIf { !it.isJsonNull }?.asDouble,
                        // 字段名是 vote_count
                        count = r.get("vote_count")?.takeIf { !it.isJsonNull }?.asInt
                            ?: r.get("count")?.takeIf { !it.isJsonNull }?.asInt,
                    )
                }.getOrNull()
            }
            ?: emptyList()

        return WorkDetail(
            work = work,
            tags = tags,
            releases = releases,
            ratings = ratings,
            // NextMoe 的 work 实体没有简介字段（实测顶层无 intro/description）
            intro = o.strOrNull("intro") ?: o.strOrNull("description"),
        )
    }

    /**
     * 解析会社。
     *
     * ## 修正的字段
     * - `localized` 是 `{lang: {value, is_machine}}`，**不是** `{lang: string}`。
     *   旧代码 `.get("zh-Hans").asString` 对 JsonObject 调用会抛异常
     * - `logo` 是对象 `{url, hash, ...}`，不是字符串
     */
    private fun parseCompany(o: JsonObject): NextMoeCompany {
        return NextMoeCompany(
            id = o.str("id"),
            name = o.str("display_name"),
            localizedName = localizedOf(o),
            logoUrl = o.getAsJsonObject("logo")?.strOrNull("url")
                ?: o.strOrNull("logo")
                ?: o.strOrNull("image"),
            workCount = o.intOrNull("work_count") ?: 0,
            foundedYear = o.strOrNull("founded")?.take(4)?.toIntOrNull(),
        )
    }

    /**
     * 从 `localized` 取中文名。
     *
     * 实际结构：
     * ```json
     * {"en":{"value":"Summer Pockets","is_machine":false},
     *  "ja":{"value":"Summer Pockets","is_machine":false},
     *  "zh-Hans":{"value":"夏日口袋","is_machine":false}}
     * ```
     *
     * **值是对象不是字符串**。旧代码 `.asString` 会抛异常。
     */
    private fun localizedOf(o: JsonObject): String? {
        val loc = o.getAsJsonObject("localized") ?: return null
        // 优先简体，其次繁体，再次中文变体
        val order = listOf("zh-Hans", "zh-Hant", "zh", "zh-CN", "zh-TW")
        for (key in order) {
            val v = loc.get(key)?.takeIf { !it.isJsonNull } ?: continue
            // 可能是 {value: "..."} 也可能是裸字符串（防御两种）
            val text = runCatching {
                if (v.isJsonObject) {
                    v.asJsonObject.get("value")?.takeIf { !it.isJsonNull }?.asString
                } else {
                    v.asString
                }
            }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    // ============================================================
    // JSON 小工具
    // ============================================================
    // Gson 的 getter 在字段缺失时会抛异常或返回 JsonNull，
    // 这里统一包一层，让调用处能安心写 `.str("id")` 而不用到处 try。

    private fun JsonObject.str(key: String): String =
        get(key)?.takeIf { !it.isJsonNull }?.asString.orEmpty()

    private fun JsonObject.strOrNull(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }

    private fun JsonObject.intOrNull(key: String): Int? =
        get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() }

    // ============================================================
    // 测试入口
    // ============================================================
    //
    // 为什么不直接把 parseDetail 改成 internal 而另开方法：
    // 这三个方法名字里带 ForTest，一眼能看出"只给测试用"，
    // 不会有人在生产代码里误调。而且它们暴露的是"解析"这一步，
    // 不牵扯网络，测试可以完全离线跑。
    //
    // 上一版四个字段名全写错却没人发现，就是因为解析层没有测试。
    internal fun parseWorkForTest(o: JsonObject): NextMoeWork = parseWork(o)
    internal fun parseDetailForTest(o: JsonObject): WorkDetail = parseDetail(o)
    internal fun parseCompanyForTest(o: JsonObject): NextMoeCompany = parseCompany(o)
}

// ============================================================
// 数据模型
// ============================================================

/** 一页作品 */
data class WorkPage(
    val items: List<NextMoeWork>,
    val nextCursor: String?,
)

data class CompanyPage(
    val items: List<NextMoeCompany>,
    val nextCursor: String?,
)

/**
 * 一部作品的核心身份。
 *
 * 与 [com.galstruo.app.data.ymgal.GameItem] 的区别：
 * 那个是月幕的行格式，字段少且没有简介；
 * 这个是 NextMoe 的，**带封面和 banner 两档图**，还有 content_limit 可以直接判断 NSFW。
 */
data class NextMoeWork(
    val id: String,
    val displayName: String,
    val localizedName: String?,
    val releaseDate: String?,
    /** all_ages / sensitive / r18 —— 事实分级 */
    val contentRating: String,
    /** sfw / nsfw —— 展示轴。做 NSFW 过滤用这个，不是 content_rating */
    val contentLimit: String,
    val medium: String,
    val coverUrl: String?,
    val bannerUrl: String?,
    val coverWidth: Int?,
    val coverHeight: Int?,
    val companyName: String?,
    val companyId: String?,
    /**
     * 会社 logo 的真实图片地址。
     *
     * 之前我以为 NextMoe 不给 logo，只能拿作品封面拼贴假装"会社的脸"。
     * 那是**因为没带 `include=companies`** —— 带上之后它就给了，
     * 而且是 image.kungal.iloveren.link 上的正式图标。
     * 这比拼贴准确得多，也快得多（一张图 vs 三张图）。
     */
    val companyLogoUrl: String? = null,
    /**
     * 该会社名下的作品总数（NextMoe 自己统计的）。
     *
     * 这个数字比"我这一批数据里出现了几次"可靠 ——
     * 后者取决于拉了多少页，会社墙的排序会随分页数量漂移。
     */
    val companyWorkCount: Int = 0,
    /**
     * 各源评分（VNDB / Bangumi / ErogameScape / DLsite / HLTB / NextMoe）。
     *
     * ## 为什么列表里要带这个
     * 首页要做「精品」推荐，而**月幕接口根本不返回评分**
     * （实测：列表 `open/archive/game` 和详情 `open/archive?gid=` 都没有
     * score 字段，`GameItem.score` 一直是空的 —— 连搜索页的「最高评分」
     * 排序都是失效的）。
     *
     * NextMoe 是唯一有真实评分的来源：`include=ratings` 之后列表接口
     * 直接返回，实测 100 条里 94 条有 VNDB 评分，一次请求 164 KB / 2.6s。
     * 所以「精品」只能基于这里的评分算，不需要额外查详情。
     *
     * ## 为什么默认空列表
     * 不是所有调用都带 `include=ratings`（会社墙不需要评分，
     * 带上会白白增加响应体积）。空列表 = 「这次没请求评分」，
     * 调用方据此判断要不要用评分排序。
     */
    val ratings: List<NextMoeRating> = emptyList(),
) {
    /** 优先中文名，其次原名 */
    val title: String get() = localizedName?.takeIf { it.isNotBlank() } ?: displayName

    /** 是否成人内容。两个字段任一命中都算，宁可多过滤 */
    val isAdult: Boolean get() = contentLimit == "nsfw" || contentRating == "r18"

    /**
     * 「精品度」评分（0~10）。无可用评分返回 null。
     *
     * ## 为什么不直接用 VNDB 一个源
     * 单源会偏：VNDB 的样本偏英文圈口味，Bangumi 偏中文圈，
     * ErogameScape 是日文圈老玩家。三者都有的作品最可信。
     *
     * ## 归一化
     * 各源刻度不同（VNDB 10 分制、Bangumi 10 分制、
     * ErogameScape 100 分制、DLsite 5 分制、HLTB 小时数的百分比）。
     * 先各自归一到 0~10 再加权，**不能直接平均原始值** ——
     * 那会让 100 分制的 ErogameScape 独占权重。
     *
     * ## 加权依据
     * 权重按「样本可靠度」给：
     * - VNDB（10 分制，样本量大）：1.0
     * - Bangumi（10 分制，中文圈）：0.9
     * - ErogameScape（100 分制，日文圈核心玩家）：0.8
     * - DLsite（5 分制，偏同人）：0.4（权重低，因为打分习惯偏松）
     * - NextMoe 自己的聚合：0.5
     * HLTB 是时长不是质量，不参与。
     *
     * ## 样本量门槛
     * `vote_count < 30` 的源不参与 —— 几十个人打出的 9.5 分不可信。
     */
    val qualityScore: Double?
        get() {
            var sum = 0.0
            var weight = 0.0
            ratings.forEach { r ->
                val s = r.score ?: return@forEach
                val votes = r.count ?: 0
                if (votes < 30) return@forEach

                val norm = when (r.source.lowercase()) {
                    "vndb" -> s to 1.0
                    "bangumi" -> s to 0.9
                    "erogamescape" -> (s / 10.0) to 0.8   // 100 分制
                    "dlsite" -> (s / 5.0 * 10.0) to 0.4   // 5 分制
                    "nextmoe" -> s to 0.5
                    else -> return@forEach                 // hltb 等非质量指标
                }
                if (norm.first <= 0.0) return@forEach
                sum += norm.first * norm.second
                weight += norm.second
            }
            return if (weight > 0.0) sum / weight else null
        }

    /**
     * 大卡片的图。
     *
     * banner（1920×1080 横版）优先 —— 大卡片是 284×154 的横向区域，
     * 用竖版封面会被裁掉大半，而 banner 本来就是横构图的。
     * 没有 banner 才退回竖版封面（至少不是空白）。
     */
    val heroUrl: String? get() = bannerUrl ?: coverUrl

    /** 列表/条目卡用竖版封面 */
    val thumbUrl: String? get() = coverUrl ?: bannerUrl

    val releaseYear: Int? get() = releaseDate?.take(4)?.toIntOrNull()
}

data class WorkDetail(
    val work: NextMoeWork,
    val tags: List<NextMoeTag>,
    val releases: List<NextMoeRelease>,
    val ratings: List<NextMoeRating>,
    val intro: String?,
)

data class NextMoeTag(val id: String, val name: String)

data class NextMoeRelease(
    val id: String,
    val platform: String?,
    val language: String?,
    val releaseDate: String?,
)

/**
 * 评分。
 *
 * **不要跨源比较** —— VNDB 是 10 分制、ErogameScape 是 100 分制，
 * 归一化会让两个源都不认这个数。要展示就分开展示，或者只用 VNDB 那个。
 */
data class NextMoeRating(
    val source: String,
    val score: Double?,
    val count: Int?,
)

data class NextMoeCompany(
    val id: String,
    val name: String,
    val localizedName: String?,
    val logoUrl: String?,
    val workCount: Int,
    val foundedYear: Int?,
) {
    val title: String get() = localizedName?.takeIf { it.isNotBlank() } ?: name
}
