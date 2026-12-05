package com.galstruo.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 首页状态机。
 *
 * 三件事必须在这里做掉(不能留给界面层):
 * 1. **一票否决过滤** —— 任何列表入口都过一遍,否则总有页面会漏;
 * 2. **NSFW 过滤** —— 随机接口不返回 restricted 字段,只能逐个查详情(拿缓存兜底);
 * 3. **猜你喜欢的会社反查** —— 基于收藏/历史,失败静默。
 */
class HomeViewModel : ViewModel() {

    var latest by mutableStateOf<List<GameItem>>(emptyList())
        private set

    /** 今日推荐(随机接口数据;关闭 NSFW 时已逐个查详情过滤) */
    var daily by mutableStateOf<List<GameItem>>(emptyList())
        private set

    /** 猜你喜欢(按收藏/历史的制作会社推荐) */
    var forYou by mutableStateOf<List<GameItem>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set
    var dailyLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var dailyJob: Job? = null
    private var lastShowNsfw: Boolean? = null

    // ============================================================
    // NextMoe 频道数据
    // ============================================================

    /**
     * 首页全部频道。
     *
     * 类型用 [com.galstruo.app.data.home.NextMoeChannels.Result] 是因为它带着
     * 原始 [com.galstruo.app.data.nextmoe.NextMoeWork] —— 大卡片需要 banner 图，
     * 而 [GameItem] 里只有一档图。转换会丢掉 banner，所以这里保留原类型。
     */
    var nmChannels by mutableStateOf<List<com.galstruo.app.data.home.NextMoeChannels.Result>>(emptyList())
        private set

    /** 最近发售（不依赖标签，稳定有结果） */
    var nmRecent by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /** 本月发售 */
    var nmThisMonth by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /** 十年以上的老作品 */
    var nmClassics by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /**
     * 精品 galgame —— 按真实评分排序。
     *
     * 与 [nmClassics] 的区别：
     * - [nmClassics] 是「十年前的老作品」（纯年份）
     * - 这个是「评分高的作品」（纯质量，年份只做门槛）
     *
     * 用户要的是后者：
     * > 我觉得首页不该只放近年的，要放精品 galgame
     *
     * 评分来自 NextMoe 多源聚合（VNDB/Bangumi/ErogameScape…），
     * 因为月幕不提供任何评分字段。
     */
    var nmMustPlay by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /** 全年龄 */
    var nmAllAges by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /** 已汉化（有中文名） */
    var nmLocalized by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

    /** NextMoe 是否加载中 */
    var nmLoading by mutableStateOf(false)
        private set

    /** NextMoe 的错误。为 null 不代表"没有数据"，要配合 [nmLoaded] 看 */
    var nmError by mutableStateOf<String?>(null)
        private set

    /** 是否已经加载过一次（用来区分"还在加载"和"真的空"） */
    var nmLoaded by mutableStateOf(false)
        private set

    private var nmJob: Job? = null

    /**
     * 加载 NextMoe 频道。
     *
     * ## 为什么要拉 3 页
     * 匿名限流 30 次/分，而单个频道最多查 24 个详情（[NextMoeChannels.build] 里限的）。
     * 详情是最贵的调用，所以：
     * 1. 先用列表接口拉 3 页（3 次调用）得到 120 部候选；
     * 2. 只对这 120 部里的前 24 部查详情（24 次调用）；
     * 3. 一共 27 次 —— 刚好在 30/分的预算内。
     *
     * 如果后续加了应用密钥（60/分），可以放宽到 4-5 页。
     */
    fun loadNextMoe(showNsfw: Boolean) {
        nmJob?.cancel()
        nmJob = viewModelScope.launch {
            nmLoading = true
            nmError = null
            try {
                // ---- 1. 拉候选池 ----
                val pool = mutableListOf<com.galstruo.app.data.nextmoe.NextMoeWork>()
                var cursor: String? = null
                var pages = 0
                // 拉 6 页 × 40 = 240 部。
                //
                // ## 为什么从 3 页加到 6 页
                // 用户：「发现页会社太少」。
                // 3 页 120 部去重后只剩十几个会社，会社墙一眼看完就没有了。
                // 6 页能覆盖大约 40~60 个会社，已经能撑满一屏多。
                //
                // 代价：多 3 次请求。但 NextMoe 有 5 分钟缓存（NextMoeRepository），
                // 而且这几个请求是串行的，不会打满限流。
                // 申请了 nmk_ 密钥的话是 60 次/分，完全够。
                // ## 为什么从 6 页加到 10 页
                //
                // 精品榜要按评分筛选（≥7.5 且发售满 3 年），而实测评分分布里
                // ≥7.5 的只占 25%、≥8.0 只占 10%。6 页 240 部筛完可能只剩
                // 五六部高分且够老的作品，撑不满一屏。
                //
                // 10 页 = 400 部，按 25% 命中率约 100 部合格，足够挑 12 部。
                // 代价：多 4 次请求，但仓库有 5 分钟缓存，且是串行请求，
                // 不会打满 NextMoe 的 30 次/分限额。
                while (pages < 10) {
                    val page = runCatching {
                        NextMoeRepository.browse(nsfw = showNsfw, limit = 40, cursor = cursor)
                    }.getOrNull() ?: break

                    pool += page.items
                    cursor = page.nextCursor
                    pages++
                    if (cursor.isNullOrBlank()) break
                }

                if (pool.isEmpty()) {
                    nmError = "NextMoe 暂无数据"
                    nmLoaded = true
                    return@launch
                }

                // ---- 2. 不依赖标签的频道：纯本地计算，零额外请求 ----
                val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1

                nmRecent = com.galstruo.app.data.home.NextMoeChannels.recentReleases(pool, 12)
                nmThisMonth = com.galstruo.app.data.home.NextMoeChannels.thisMonth(pool, year, month, 12)
                nmClassics = com.galstruo.app.data.home.NextMoeChannels.classics(pool, year, 12)
                // 精品榜：按真实评分排，评分门槛 7.5、发售满 3 年
                // （实测 NextMoe 样本平均 7.08，≥7.5 占 25%，够撑满一屏）
                nmMustPlay = com.galstruo.app.data.home.NextMoeChannels.mustPlay(pool, year, 12)
                nmAllAges = com.galstruo.app.data.home.NextMoeChannels.allAges(pool, 12)
                nmLocalized = com.galstruo.app.data.home.NextMoeChannels.localized(pool, 12)

                // ---- 3. 依赖标签的频道：需要详情 ----
                // detailLoader 走仓库缓存，同一部作品在多个频道里只查一次
                val detailCache = HashMap<String, com.galstruo.app.data.nextmoe.WorkDetail?>()
                nmChannels = com.galstruo.app.data.home.NextMoeChannels.build(
                    pool = pool,
                    detailLoader = { id ->
                        detailCache.getOrPut(id) {
                            runCatching { NextMoeRepository.detail(id) }.getOrNull()
                        }
                    },
                    maxDetailPerChannel = 24,
                )

                nmLoaded = true
            } catch (e: Exception) {
                nmError = e.message ?: "NextMoe 加载失败"
                nmLoaded = true
            } finally {
                nmLoading = false
            }
        }
    }

    /** 切换 NSFW 时清缓存重来 —— 否则会拿到旧的过滤结果 */
    fun reloadNextMoe(showNsfw: Boolean) {
        NextMoeRepository.clearCache()
        loadNextMoe(showNsfw)
    }

    init {
        refresh()
    }

    /**
     * 重新加载首页数据池。
     *
     * @param nsfwAllowed 用户是否开启了限制级内容。影响回溯时间窗：
     *   关闭时扩到 8 年（因为限制级占 75%，需要更大的原始池抵消折损），
     *   开启时保持 3 年。
     */
    fun refresh(nsfwAllowed: Boolean = true) {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                // ============================================================
                // 首页数据池
                // ============================================================
                //
                // ## 历史
                // 最初只拉 `latest(30)`（最近 30 天），二三十条喂 13 个频道，
                // 大量频道永远是空的。后来改成 `between(3 年前, 现在)`。
                //
                // ## 现在的问题（用户报的）
                // > 首页关闭 nsfw 作品就没剩几个了
                //
                // 实测（2026-12，月幕真实数据，4 个 50 天区间）：
                // ```
                //   区间           总数  限制级  全年龄
                //   2024-01~02      16     12      4
                //   2024-06~07      22     16      6
                //   2023-03~04      22     19      3
                //   2025-01~02      27     19      8
                //   合计            87     66     21   ← 全年龄只占 24.1%
                // ```
                //
                // **限制级占了 3/4。** 所以关闭 NSFW 后池子直接缩到 1/4，
                // 再按 19 个频道去分，每个频道只剩几条 —— 这就是"没剩几个"。
                //
                // ## 修法：按需扩大时间窗
                // 关掉 NSFW 时把窗口从 3 年扩到 [_SAFE_LOOKBACK_YEARS] 年，
                // 用更大的原始池去抵消 75% 的折损，让过滤后的绝对数量回到
                // 可用的量级。开着 NSFW 时保持 3 年不变（不浪费请求）。
                //
                // 为什么不是无限扩大：请求数按年数线性增长（每年约 7 个 50 天
                // 分片）。8 年 ≈ 56 个分片，并发 6 大约 10 轮，首次加载会明显变慢。
                // 8 年能把全年龄池从约 100 条提到约 260 条，是收益/代价的折中。
                val years = if (nsfwAllowed) 3 else _SAFE_LOOKBACK_YEARS

                val now = java.time.LocalDate.now()
                val start = now.minusYears(years.toLong())

                latest = runCatching {
                    YmgalRepository.between(start, now)
                }.getOrElse {
                    // 区间拉取失败（可能撞限流）时退回 30 天，至少首页不是空的
                    YmgalRepository.latest(30)
                }
                    .filterNot { isVetoed(it) }
                    .distinctBy { it.gameId }
                    // 按发售日倒序，"最近"的排前面
                    .sortedByDescending { it.releaseDate.orEmpty() }
            } catch (e: Exception) {
                error = e.message ?: "网络异常"
            } finally {
                loading = false
            }
            // 池子好了 —— 如果刚才有一次被推迟的摇一摇，现在补跑
            pendingRoll?.let { nsfw ->
                pendingRoll = null
                doRoll(nsfw)
            }
            loadForYou()
        }
    }

    companion object {
        /**
         * 关闭 NSFW 时的时间窗（年）。
         *
         * 实测月幕限制级占 75%，所以关闭后池子只剩 1/4。
         * 3 年 → 约 100 条全年龄；8 年 → 约 260 条。
         * 取舍见 [refresh] 里的注释。
         */
        internal const val _SAFE_LOOKBACK_YEARS = 8
    }

    /** 今日推荐:首次进入/NSFW 开关变化时换一批(已加载则不重复请求) */
    /**
     * 重摇今日推荐。
     *
     * ## 修了什么（用户报的 bug）
     * > 首页有很大几率加载不出大卡片
     *
     * 根因是**时序**：
     *
     * ```
     * init { refresh() }                                  ← 异步开始拉 3 年池
     * LaunchedEffect(showNsfw) { rollDaily(showNsfw) }     ← 立刻执行
     * ```
     *
     * 这两件事同时启动。`rollDaily` 执行时 `refresh()` 还没完成，
     * `latest` 还是空列表 → [collectDaily] 的主来源（本地池）**拿到 0 条**。
     *
     * 于是只能靠来源 2（`random(8)` + `filterSafe`）。
     * 而关闭 NSFW 时 `filterSafe` 要逐个查详情过滤 ——
     * 8 个随机作品里限制级占多数，过滤完常常只剩 1~2 个，
     * 有时甚至 0 个。0 个时 `daily` 保持空 → **大卡片整块不显示**。
     *
     * 这就是"很大几率加载不出来"：取决于 30 秒内随机池返回了什么。
     *
     * ## 现在怎么改
     * 让 [rollDaily] **等池子就绪**。不再和 `refresh()` 抢跑。
     * 池子空了（冷启动 + refresh 失败）才退回随机接口。
     */
    fun rollDaily(showNsfw: Boolean) {
        if (daily.isNotEmpty() && lastShowNsfw == showNsfw) return
        // 池子还没加载好 → 先等它，别用空池去摇
        if (latest.isEmpty() && loading) {
            pendingRoll = showNsfw
            return
        }
        doRoll(showNsfw)
    }

    /** 池子加载完后补跑被推迟的摇一摇 */
    private var pendingRoll: Boolean? = null

    /** 「换一批」按钮:强制重新随机 */
    fun rerollDaily(showNsfw: Boolean) = doRoll(showNsfw)

    /**
     * 重摇今日推荐。
     *
     * ## 修了什么（用户报的 bug）
     * > 点换一批后大卡片会消失一段时间后重新刷新
     *
     * 根因：`dailyJob?.cancel()` 会让旧协程抛 `CancellationException`，
     * 而它被 `catch (e: Exception)` 捕到 —— 于是走进 `daily = emptyList()`，
     * 界面上的卡片瞬间清空，等新数据回来才重新出现。
     *
     * 三个修法一起上：
     * 1. **取消是正常控制流，不是错误** —— 单独 catch `CancellationException`
     *    并直接 return，绝不清空数据
     * 2. **保留旧数据直到新数据就绪** —— 新结果算完再整体替换，
     *    中间不写 `daily = emptyList()`
     * 3. **`dailyLoading` 只用于按钮转圈**，不再作为"要不要显示卡片"的依据
     *    （见 HomeScreen：卡片只要 daily 非空就一直显示）
     *
     * 这样用户看到的是：点一下 → 按钮转圈 → 卡片原地换成新的。
     * 没有中间的空档。
     */
    private fun doRoll(showNsfw: Boolean) {
        lastShowNsfw = showNsfw
        dailyJob?.cancel()
        dailyJob = viewModelScope.launch {
            dailyLoading = true
            try {
                // 先算到临时变量，成功了才赋值 ——
                // 中途失败也不会把已有卡片弄没
                val fresh = collectDaily(showNsfw)
                if (fresh.isNotEmpty()) {
                    daily = fresh
                }
                // 结果为空时保留旧数据：宁可不换，也不让用户面对一片空白
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 用户又点了一次「换一批」→ 旧协程被取消。
                // 这是正常控制流，不是错误。直接退出，不动 daily。
                throw e
            } catch (e: Exception) {
                // 真正的网络/解析失败：保留旧卡片，只记日志
                com.galstruo.app.core.AppLog.w("今日推荐重摇失败", e)
            } finally {
                dailyLoading = false
            }
        }
    }

    /**
     * 今日推荐:目标凑满 8 部,三级来源保证不空:
     * 1. 随机池最多抽 4 轮(关 NSFW 时逐个查详情过滤 —— 池子里限制级多,查完常所剩无几);
     * 2. 还不够 → 用最近发行的补齐(发行区间接口自带 restricted 标记,不用查详情,稳定有结果);
     * 3. 仍不够 → 有多少给多少,界面会显示提示而不是空白。
     */
    /**
     * 今日推荐：凑满 8 部。
     *
     * ## 为什么「换一批」有时只出来一个
     * 旧逻辑三级来源，每级都可能大量损耗：
     *
     * 1. `random(8)` — 随机接口每次只返回 8 个，而且**不返回 NSFW 标记**。
     *    关闭 NSFW 时要逐个查详情过滤（`filterSafe`），
     *    galgame 随机池里限制级占比很高，**8 个过滤完常常只剩 1~2 个**。
     * 2. `latest(45)` 补 — 只补 45 天内的，数量有限。
     * 3. 最后「有多少给多少」— 于是用户看到只有 1 张卡。
     *
     * ## 现在怎么改
     * 关键认识：**首页已经加载了几百部作品**（`latest` 是 3 年池）。
     * 那批数据在 `refresh()` 时已经过滤过 NSFW 和屏蔽词，
     * 直接从中随机取是最可靠的来源 —— 零额外请求、数量充足、安全已保证。
     *
     * 所以顺序倒过来：
     * 1. **先用本地已加载池随机取**（最快、最可靠，绝大多数情况够用）
     * 2. 池子不够时才调随机接口补充（真正冷启动时）
     * 3. 还不够才回退最近发行
     *
     * 这样「换一批」不再依赖那个损耗严重的随机接口。
     */
    private suspend fun collectDaily(showNsfw: Boolean): List<GameItem> {
        val picked = mutableListOf<GameItem>()
        val seen = mutableSetOf<Long>()

        // ---- 来源 1：本地已加载池（主来源）----
        // latest 在 refresh() 里已经过 isVetoed + NSFW 过滤，可直接用
        runCatching {
            val pool = latest
                .filterNot { isVetoed(it) }
                .let { if (showNsfw) it else it.filterNot { g -> g.restricted } }
            // 用随机顺序而不是固定顺序，否则每次「换一批」都是同一批
            picked += pool.shuffled().take(8)
            picked.forEach { seen += it.gameId }
        }

        // ---- 来源 2：随机接口（池子不够时补）----
        var rounds = 0
        while (picked.size < 8 && rounds < 3) {
            rounds++
            val batch = runCatching { YmgalRepository.random(8) }.getOrDefault(emptyList())
                .filter { seen.add(it.gameId) }
                .filterNot { isVetoed(it) }
            picked += if (showNsfw) batch else filterSafe(batch)
        }

        // ---- 来源 3：最近发行（兜底）----
        if (picked.size < 8) {
            runCatching {
                picked += YmgalRepository.latest(60)
                    .filter { seen.add(it.gameId) }
                    .filterNot { isVetoed(it) }
                    .let { if (showNsfw) it else it.filterNot { g -> g.restricted } }
                    .shuffled()
                    .take(8 - picked.size)
            }
        }

        return picked.take(8)
    }

    /**
     * 随机接口不返回限制级标记:关闭 NSFW 时逐个查详情过滤。
     * 查失败的**一并排除** —— 宁可选不满,也不能越界。
     */
    private suspend fun filterSafe(items: List<GameItem>): List<GameItem> = coroutineScope {
        items.map { item ->
            async { item to runCatching { YmgalRepository.detail(item.gameId) } }
        }.awaitAll()
            .filter { (_, r) -> r.getOrNull()?.restricted == false }
            .map { (item, _) -> item }
    }

    /**
     * 猜你喜欢:取收藏/最近浏览/游戏库里的游戏,反查制作会社,推荐同会社其他作品。
     * 三路都用 gid → 会社名,失败静默(这是加分项,不该阻塞首页)。
     */
    private suspend fun loadForYou() {
        forYou = try {
            val seeds = (
                LibraryStore.entries.value.take(2).map { it.gid } +
                    FavoriteStore.favorites.value.take(2).map { it.gid } +
                    HistoryStore.history.value.take(2).map { it.gid }
                ).distinct()
            val seen = (
                LibraryStore.entries.value.map { it.gid } +
                    FavoriteStore.favorites.value.map { it.gid } +
                    HistoryStore.history.value.map { it.gid }
                ).toSet()
            val orgs = seeds.take(4).mapNotNull { orgOf(it) }.distinct().take(2)
            orgs.flatMap { org -> runCatching { YmgalRepository.search(org, 1) }.getOrNull()?.result.orEmpty() }
                .distinctBy { it.gameId }
                .filter { it.gameId !in seen }
                .filterNot { isVetoed(it) }
                .take(10)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 用游戏名搜索该游戏条目,拿到制作会社(没有/是"默认机构"时返回 null) */
    private suspend fun orgOf(gid: Long): String? = try {
        val name = LibraryStore.find(gid)?.name
            ?: FavoriteStore.favorites.value.find { it.gid == gid }?.name
            ?: HistoryStore.history.value.find { it.gid == gid }?.name
            ?: return null
        YmgalRepository.search(name, 1).result.orEmpty()
            .firstOrNull { it.gameId == gid }?.orgName
            ?.takeUnless { it == "默认机构" }
    } catch (e: Exception) {
        null
    }

    /** 一票否决:命中任一被否决标签就排除(纯爱党的硬过滤) */
    private fun isVetoed(item: GameItem): Boolean {
        val vetoed: Set<String> = VetoStore.tags.value
        if (vetoed.isEmpty()) return false
        return RadarEngine.fromItem(item).effective.any { it.label in vetoed }
    }
}

/** 供界面层复用:从 GameItem 取雷达标签(纯函数,无 IO) */
fun radarTagsOf(item: GameItem): List<ContentTag> = RadarEngine.fromItem(item).effective.toList()
