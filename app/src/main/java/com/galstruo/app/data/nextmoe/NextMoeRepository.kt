package com.galstruo.app.data.nextmoe

import com.galstruo.app.data.ymgal.GameItem
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * NextMoe 仓库层：缓存、限流退避、以及向旧数据模型的转换。
 *
 * ## 为什么需要这一层
 * [NextMoeApi] 是纯协议实现（发请求、解 JSON）。但直接用它有两个问题：
 * 1. **匿名限流只有 30 次/分** —— 首页一次要拉好几个频道，很容易打满；
 * 2. 现有 UI 全都吃 [GameItem]（月幕的模型），换成 NextMoeWork 要改几十个文件。
 *
 * 所以这一层做两件事：内存缓存 + 转换成 [GameItem]。
 *
 * ## 缓存策略
 * - **作品列表按 (查询条件) 缓存 5 分钟**。首页频道在滚动时会反复请求同样的条件，
 *   没有缓存的话切个 tab 就烧掉几十次额度。
 * - 会社列表缓存 30 分钟（它变化很慢）。
 * - 缓存条目数上限 64，超过就清空 —— 简单粗暴但足够，因为真正的热点就那几个频道。
 *
 * ## 限流退避
 * 命中 429 时不是报错，而是等 `Retry-After` 秒后重试一次。
 * 只重试一次：再失败说明真的打满了，报错让调用方降级更好。
 */
object NextMoeRepository {

    private const val LIST_TTL_MS = 5 * 60 * 1000L
    private const val COMPANY_TTL_MS = 30 * 60 * 1000L
    private const val MAX_CACHE = 64

    private data class Entry<T>(val value: T, val at: Long)

    private val workCache = ConcurrentHashMap<String, Entry<WorkPage>>()
    private val companyCache = ConcurrentHashMap<String, Entry<CompanyPage>>()

    /** 会话内累计请求数，用于界面上提示"限流风险" */
    @Volatile
    var requestCount: Int = 0
        private set

    // ============================================================
    // 对外：搜索 / 列表
    // ============================================================

    /**
     * 搜索作品。
     *
     * @param nsfw 用户是否允许成人内容。**这个参数必须由调用方明确传** ——
     *        默认 false 是安全默认值，不能靠"忘了传"来意外放开
     */
    suspend fun search(
        keyword: String,
        nsfw: Boolean,
        limit: Int = 20,
        cursor: String? = null,
    ): WorkPage {
        if (keyword.isBlank()) return WorkPage(emptyList(), null)
        return cachedWork("s:$keyword:$nsfw:${cursor.orEmpty()}") {
            withRetry { NextMoeApi.works(q = keyword, nsfw = nsfw, limit = limit, cursor = cursor) }
        }
    }

    /**
     * 拉一批作品（不带关键词）。
     *
     * 用于首页的"最新""全年龄""限制级"等不依赖搜索的频道。
     * 注意：v2 的 `/catalog/works` 没有 sort 参数时返回的是目录自然顺序，
     * 不保证是"最新发售"。要按发售日排必须在客户端排 —— 见 [NextMoeChannelSource]。
     */
    suspend fun browse(
        nsfw: Boolean,
        limit: Int = 40,
        cursor: String? = null,
    ): WorkPage {
        return cachedWork("b:$nsfw:${cursor.orEmpty()}") {
            withRetry { NextMoeApi.works(nsfw = nsfw, limit = limit, cursor = cursor) }
        }
    }

    /** 某个会社的作品 */
    /**
     * 会社名录（会社墙的主数据源）。
     *
     * ## 为什么单独开这个方法
     * `NextMoeApi.companies()` 返回的是 `CompanyPage`（带游标），
     * 而会社墙只要一个完整列表。这里把它拍平并加缓存。
     *
     * ## 20 分钟缓存
     * 会社名录变化非常慢（新会社几个月才出一个），
     * 但用户会反复进会社墙看。缓存能省掉大量请求 ——
     * 这对 NextMoe 的 30 次/分限流很关键。
     */
    suspend fun companiesPage(limit: Int = 100): List<NextMoeCompany> {
        val key = "all:$limit"
        companyCache[key]?.let {
            if (System.currentTimeMillis() - it.at < COMPANY_TTL_MS) return it.value.items
        }

        val out = mutableListOf<NextMoeCompany>()
        var cursor: String? = null
        var pages = 0
        while (pages < 3) {
            val page = withRetry { NextMoeApi.companies(limit = limit, cursor = cursor) }
            out += page.items
            cursor = page.nextCursor
            pages++
            if (cursor.isNullOrBlank()) break
        }
        val distinct = out.distinctBy { it.id }
        val page = CompanyPage(items = distinct, nextCursor = null)
        if (companyCache.size >= MAX_CACHE) companyCache.clear()
        companyCache[key] = Entry(page, System.currentTimeMillis())
        return distinct
    }
    /** 会社作品翻页（会社详情页用，第二页起） */
    suspend fun byCompanyPage(
        companyId: String,
        nsfw: Boolean,
        limit: Int = 100,
        cursor: String,
    ): WorkPage {
        return cachedWork("c:$companyId:$nsfw:$cursor") {
            withRetry {
                NextMoeApi.works(
                    companyId = companyId,
                    nsfw = nsfw,
                    limit = limit,
                    cursor = cursor,
                )
            }
        }
    }

    suspend fun byCompany(companyId: String, nsfw: Boolean, limit: Int = 40): WorkPage {
        return cachedWork("c:$companyId:$nsfw") {
            withRetry { NextMoeApi.works(companyId = companyId, nsfw = nsfw, limit = limit) }
        }
    }

    /** 作品详情（带标签） */
    /**
     * 作品详情。
     *
     * ## `nsfw` 为什么默认 true
     * 用户报：「从会社点进某个 gal 显示 NextMoe 上没有这个作品，
     * 有些可以加载出来有些不行」。
     *
     * 实测原因：列表带 `nsfw=true` 时返回的 R18 作品，
     * 详情请求**不带 `nsfw=true` 就 404**。
     *
     * 过滤应该在列表层做（[byCompany] 已按设置过滤），
     * 详情层再拦一次只会制造"列表里有、点进去 404"的鬼故事。
     * 所以这里默认放行，由列表决定用户能看到什么。
     */
    suspend fun detail(id: String, nsfw: Boolean = true): WorkDetail? {
        return withRetry { NextMoeApi.work(id, nsfw = nsfw) }
    }

    /** 会社列表（会社墙用） */
    suspend fun companies(limit: Int = 40): CompanyPage {
        val key = "all:$limit"
        companyCache[key]?.let { if (System.currentTimeMillis() - it.at < COMPANY_TTL_MS) return it.value }

        val page = withRetry { NextMoeApi.companies(limit = limit) }
        if (page.items.isNotEmpty()) {
            if (companyCache.size >= MAX_CACHE) companyCache.clear()
            companyCache[key] = Entry(page, System.currentTimeMillis())
        }
        return page
    }

    // ============================================================
    // 缓存与重试
    // ============================================================

    private suspend fun cachedWork(key: String, block: suspend () -> WorkPage): WorkPage {
        workCache[key]?.let {
            if (System.currentTimeMillis() - it.at < LIST_TTL_MS) return it.value
        }
        val page = block()
        // 空结果不缓存：可能是临时失败，缓存住会让频道一直空着
        if (page.items.isNotEmpty()) {
            if (workCache.size >= MAX_CACHE) workCache.clear()
            workCache[key] = Entry(page, System.currentTimeMillis())
        }
        return page
    }

    /**
     * 遇到 429 等一下就重试，只重试一次。
     *
     * 退避时间取 `Retry-After`，但**封顶 10 秒** ——
     * 让用户对着转圈等 60 秒比直接降级更糟。
     */
    private suspend fun <T> withRetry(block: suspend () -> T): T {
        requestCount++
        return try {
            block()
        } catch (e: NextMoeApi.RateLimitedException) {
            val wait = e.retryAfterSeconds.coerceIn(1, 10)
            delay(wait * 1000L)
            requestCount++
            block()
        }
    }

    /** 清缓存（切换 NSFW 开关时调，否则会拿到旧过滤结果） */
    fun clearCache() {
        workCache.clear()
        companyCache.clear()
    }

    // ============================================================
    // 转换到旧模型
    // ============================================================

    /**
     * NextMoeWork → GameItem。
     *
     * ## 为什么要转
     * 现有 UI（列表、详情、收藏、历史）全都吃 [GameItem]。直接改它们要动几十个文件，
     * 而且在过渡期两套模型并存反而更乱。所以先转换，等 UI 全部迁到 NextMoe 再删这层。
     *
     * ## 映射上的取舍
     * - `gid` 用 NextMoe 的字符串 id 哈希 —— 它的 id 是十进制字符串，可能超过 Long 范围。
     *   哈希有碰撞风险，但概率极低（几十万条里），而且这个 gid 只用于列表去重，
     *   真正的详情跳转用的是 [NextMoeWork.id]。
     * - `coverUrl` **优先 banner**：大卡片是横版区域，竖版封面会被裁得只剩中间一条。
     * - `restricted` 用 `isAdult`，它同时看 content_limit 和 content_rating。
     */
    fun toGameItem(w: NextMoeWork): GameItem {
        return GameItem(
            id = w.id.hashCode().toLong().let { if (it < 0) -it else it },
            gid = w.id.hashCode().toLong().let { if (it < 0) -it else it },
            name = w.displayName,
            chineseName = w.localizedName,
            mainName = w.title,
            orgName = w.companyName,
            mainImg = w.heroUrl,
            releaseDate = w.releaseDate,
            haveChinese = !w.localizedName.isNullOrBlank(),
            restricted = w.isAdult,
            // 评分：之前硬编码 null，导致 `GameListRow` 里那个
            // `item.scoreValue?.let { add(MetaPart.Score(it)) }` 永远不生效 ——
            // 明明 NextMoe 有 6 个源的评分，界面上却一个都看不到。
            //
            // 现在带过去：`GameItem.scoreValue` 会解析成 Float 并过滤掉 0，
            // 所以没有评分的作品自然不显示这一项，不会出现 "0.0 分"。
            score = w.qualityScore?.let { "%.1f".format(it) },
        )
    }

    fun toGameItems(list: List<NextMoeWork>): List<GameItem> = list.map { toGameItem(it) }
}
