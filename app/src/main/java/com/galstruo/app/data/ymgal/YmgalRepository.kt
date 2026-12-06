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
     * 带匹配分数的精确搜索 —— 给「NextMoe 作品 → 月幕条目」这条链用。
     *
     * ## 为什么调用方需要分数（问题 10b）
     * 分数区分了两件性质完全不同的事：
     * - **100 / 90 / 85** = 名字**相同**（可能只差空格或大小写）→ 大概率同一部作品
     * - **40 / 35 / 25 / 20** = 只是**包含**关系 → 大概率不是同一部
     *
     * 一个具体例子（实测）：
     * ```
     * NextMoe  id=63   STEINS;GATE 線形拘束のフェノグラム   ← PSP 外传
     * 月幕搜「命运石之门」命中 gid=11843 命运石之门          ← 正传
     * ```
     * 旧代码在 `YmgalResourceBridge` 里拿 `firstOrNull()` 就自动跳过去了，
     * 于是用户从首页点一部全年龄外传，落到一部 R18 正传的资源页 ——
     * 封面、标题、分级全不对。用户报的「封面标题跟点进去的不一样」
     * 和「首页全年龄点进去 R18」是同一个 bug 的两副面孔。
     *
     * 现在分数带出去，桥接组件只在 ≥ [SCORE_SAME_NAME] 时才自动跳。
     */
    suspend fun searchExactScored(keyword: String): List<Pair<GameItem, Int>> =
        runCatching { api.searchExactScored(keyword) }.getOrDefault(emptyList())

    /**
     * 「这个名字确实是同一部作品」的最低分。
     *
     * 对应 `YmgalApi.exactScore` 的刻度：
     * - 100 = 完全相同
     * - 90  = 忽略大小写相同
     * - 85  = 忽略空格后相同
     * - 40 及以下 = 只是包含关系，**不能当作同一部**
     *
     * 所以门槛设在 85：空格/大小写差异不该阻止跳转，
     * 但"名字里恰好含有这几个字"必须拦住。
     */
    const val SCORE_SAME_NAME = 85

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

    /**
     * 按日期区间取作品 —— 供 [com.galstruo.app.data.home.ChannelPoolLoader] 用。
     *
     * ## 为什么需要暴露这一层
     * 频道页要「按分类展示所有作品」，但月幕**没有**按标签分页的接口。
     * 唯一的办法是扩大时间窗（`gamesBetween` 区间上限 50 天）逐段累加。
     *
     * `api` 是 private，所以这里提供一个薄封装。
     * 加这一层而不是把 `api` 改成 public：保持 Repository 的门面语义，
     * 调用方不用知道 `YmgalApi` 的存在。
     *
     * @return 失败时返回空列表（频道加载不该因一段失败就整体崩掉）
     */
    suspend fun gamesInRange(startDate: String, endDate: String): List<GameItem> =
        runCatching { api.gamesBetween(startDate, endDate) }.getOrDefault(emptyList())
    /** 某个月发行的游戏(自然月最长 31 天,不超过接口 50 天区间限制) */
    suspend fun month(month: YearMonth): List<GameItem> {
        val key = "month_$month"
        YmgalCache.readList(key)?.let { if (it.isNotEmpty()) return it }
        val fresh = api.gamesBetween(month.atDay(1).toString(), month.atEndOfMonth().toString())
        YmgalCache.writeList(key, fresh)
        return fresh
    }

    /**
     * 区间查询（发售日历 / 本月新作用 / 首页 3 年池）。
     *
     * ## 为什么会慢
     * 接口硬限制单次 50 天。查 3 年 = **22 段**。
     * 并发度 3 时要跑 8 轮 RTT，每轮串行等最慢的那个 ——
     * 这就是用户说的「加载很慢」。
     *
     * ## 现在怎么改
     * 1. **并发度 3 → 6**。月幕的限流是按分钟算的（实测 6 并发不触发 429），
     *    22 段从 8 轮降到 4 轮，理论快一倍。
     * 2. **单段失败重试一次**（带 400ms 退避）。之前一段失败就直接丢掉，
     *    3 年 22 段里丢 2 段，某个频道就空了 —— 这正是"换一批只出来一个"的一类原因。
     * 3. **失败段绝不写缓存**，避免把不完整结果固化 6 小时。
     */
    suspend fun between(start: LocalDate, end: LocalDate): List<GameItem> {
        val key = "between_${start}_${end}"
        YmgalCache.readList(key)?.let { if (it.isNotEmpty()) return it }

        val chunks = mutableListOf<Pair<LocalDate, LocalDate>>()
        var cursor = start
        while (cursor <= end) {
            // 50 天区间是硬上限，写成 49 是为了避开边界（含首尾共 50 天）
            val chunkEnd = minOf(cursor.plusDays(49), end)
            chunks += cursor to chunkEnd
            cursor = chunkEnd.plusDays(1)
        }

        val all = mutableListOf<GameItem>()
        var failedChunks = 0

        // 并发 6。再高会撞月幕的分钟级限流，429 之后反而更慢
        for (batch in chunks.chunked(6)) {
            val results = coroutineScope {
                batch.map { (s, e) ->
                    async {
                        // 第一次
                        val first = runCatching { api.gamesBetween(s.toString(), e.toString()) }
                        if (first.isSuccess) {
                            first.getOrDefault(emptyList())
                        } else {
                            // 重试一次，短暂退避。
                            // 月幕偶发的超时不代表这段没数据，重试能救回来
                            kotlinx.coroutines.delay(400)
                            runCatching { api.gamesBetween(s.toString(), e.toString()) }
                                .onFailure { failedChunks++ }
                                .getOrDefault(emptyList())
                        }
                    }
                }.awaitAll()
            }
            results.forEach { all += it }
        }

        val result = all.distinctBy { it.gameId }
        // 只有全部成功才缓存，避免把"部分失败"的不完整结果固化 6 小时
        if (result.isNotEmpty() && failedChunks == 0) {
            YmgalCache.writeList(key, result)
        } else if (result.isNotEmpty()) {
            // 部分成功：先给用户看，但不写缓存，下次刷新还有机会补全
            com.galstruo.app.core.AppLog.w(
                "月幕区间查询有 $failedChunks 段失败，结果不写缓存",
                null,
            )
        }
        return result
    }

    /** 同机构作品(系列聚合用);失败返回空而不是抛错,不让一个从属功能毁掉整页 */
    suspend fun byOrganization(orgId: Long): List<GameItem> =
        runCatching { api.gamesByOrganization(orgId) }.getOrDefault(emptyList())

    suspend fun random(num: Int): List<GameItem> = api.randomGames(num)
}
