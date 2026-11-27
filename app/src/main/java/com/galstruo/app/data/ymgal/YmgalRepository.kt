package com.galstruo.app.data.ymgal

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * 月幕数据仓库:界面层只与它打交道。
 *
 * 职责边界很明确 —— **它负责"先给旧的、再给新的"**,界面不关心数据来自缓存还是网络。
 * 这是 offline-first 的唯一正确落点:缓存命中就秒回,后台再刷新。
 */
object YmgalRepository {

    private val api = YmgalApi()

    suspend fun search(keyword: String, page: Int): SearchPage = api.searchGames(keyword, page)

    /** 精确模式(支持外号),用于「我要找的到底是哪一个」这类模糊匹配 */
    suspend fun searchExact(keyword: String): List<GameItem> =
        runCatching { api.searchExact(keyword) }.getOrDefault(emptyList())

    /**
     * 详情:缓存优先。
     *
     * 三级回退,保证"永远有东西可显示":
     * 1. 新鲜缓存(7 天内)→ 直接返回,不发网络请求;
     * 2. 网络 → 成功则写缓存并返回;
     * 3. 网络失败 → 退回**任意年龄**的旧缓存(总比空屏好),真没有才抛错。
     */
    suspend fun detail(gid: Long): GameDetail {
        YmgalCache.readDetail(gid)?.let { return it }
        return try {
            val fresh = api.gameDetail(gid)
            YmgalCache.writeDetail(fresh)
            fresh
        } catch (e: Exception) {
            // 网络挂了:过期缓存也认
            YmgalCache.readDetail(gid, maxAgeMs = null) ?: throw e
        }
    }

    /** 强制走网络(详情页下拉刷新用) */
    suspend fun detailFresh(gid: Long): GameDetail {
        val fresh = api.gameDetail(gid)
        YmgalCache.writeDetail(fresh)
        return fresh
    }

    /** 最近 [days] 天发行的游戏(接口要求区间不超过 50 天);带列表缓存 */
    suspend fun latest(days: Long = 30): List<GameItem> {
        val end = LocalDate.now()
        val start = end.minusDays(days)
        val key = "latest_${start}_${end}"
        YmgalCache.readList(key)?.let { if (it.isNotEmpty()) return it }
        val fresh = api.gamesBetween(start.toString(), end.toString())
        YmgalCache.writeList(key, fresh)
        return fresh
    }

    /** 某个月发行的游戏(自然月最长 31 天,不超过接口 50 天区间限制) */
    suspend fun month(month: YearMonth): List<GameItem> {
        val key = "month_$month"
        YmgalCache.readList(key)?.let { if (it.isNotEmpty()) return it }
        val fresh = api.gamesBetween(month.atDay(1).toString(), month.atEndOfMonth().toString())
        YmgalCache.writeList(key, fresh)
        return fresh
    }

    /**
     * 区间查询(发售日历/本月新作用)。
     *
     * 接口硬限制 50 天 —— 超过就拆段。这里**真的并发**(注释以前写着并发、实现却是串行,
     * 查一年要 8 次串行请求),但把并发度限制在 3:月幕有速率限制,
     * 一次打 8 个并发请求很可能直接换来 429。
     */
    suspend fun between(start: LocalDate, end: LocalDate): List<GameItem> {
        val key = "between_${start}_${end}"
        YmgalCache.readList(key)?.let { if (it.isNotEmpty()) return it }

        val chunks = mutableListOf<Pair<LocalDate, LocalDate>>()
        var cursor = start
        while (cursor <= end) {
            val chunkEnd = minOf(cursor.plusDays(49), end)
            chunks += cursor to chunkEnd
            cursor = chunkEnd.plusDays(1)
        }

        // 分批并发,每批 3 个;段内失败不拖垮整体,但确实失败时不伪装成"区间就这么多作品"
        val all = mutableListOf<GameItem>()
        var failedChunks = 0
        for (batch in chunks.chunked(3)) {
            val results = coroutineScope {
                batch.map { (s, e) ->
                    async {
                        runCatching { api.gamesBetween(s.toString(), e.toString()) }
                            .onFailure { failedChunks++ }
                            .getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            results.forEach { all += it }
        }
        val result = all.distinctBy { it.gameId }
        // 只有全部成功才缓存,避免把"部分失败"的不完整结果固化 6 小时
        if (result.isNotEmpty() && failedChunks == 0) {
            YmgalCache.writeList(key, result)
        }
        return result
    }

    /** 同机构作品(系列聚合用);失败返回空而不是抛错,不让一个从属功能毁掉整页 */
    suspend fun byOrganization(orgId: Long): List<GameItem> =
        runCatching { api.gamesByOrganization(orgId) }.getOrDefault(emptyList())

    suspend fun random(num: Int): List<GameItem> = api.randomGames(num)
}
