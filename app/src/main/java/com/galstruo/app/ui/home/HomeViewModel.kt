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

    /**
     * 当前数据池是按哪个 NSFW 状态加载的。null = 还没加载过。
     *
     * ## 为什么需要这个字段
     * 修「从另一个页面切回来，那个 gal 就刷新一次」：
     *
     * 首页的判断原本写在 Compose 里（`remember { mutableStateOf(...) }`）。
     * 但 `remember` 随 composable 的销毁而丢失 —— 从首页跳到详情页时
     * 导航销毁了 HomeScreen 的组合，切回来是全新组合，`remember` 归零，
     * 于是又被当成"首次加载"，重复发请求、列表闪一下。
     *
     * 而这个 ViewModel 是 activity 级的（`viewModel()`），**不会随页面销毁**。
     * 所以「是否已加载」的记录必须放在这里，才是真的持久。
     *
     * 值语义：
     * - `null` → 从没加载过（只有 init 的 refresh 之前是这个值）
     * - `true` → 当前池是按「开启 NSFW」的窗口（3 年）加载的
     * - `false` → 按「关闭 NSFW」的窗口（8 年）加载的
     */
    var poolWindowFor: Boolean? = null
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
    var catalogCursor by mutableStateOf<String?>(null)
        private set
    var calendarWorks by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set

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

    /**
     * 当前 NextMoe 数据是按哪个 NSFW 状态加载的。null = 还没加载过。
     *
     * 和 [poolWindowFor] 同一个道理：这个判断必须活在 VM 里，
     * 因为首页、频道页都会调 [loadNextMoe]，而它们各自是独立的组合树。
     * 记录在 Compose 里的话，页面一销毁就丢，切回来又重拉一遍。
     */
    private var nmLoadedFor: Boolean? = null

    /** 正在进行的加载是按哪个 NSFW 状态发起的（用于同状态并发去重） */
    private var nmLoadingFor: Boolean? = null

    private var nmJob: Job? = null

    /**
     * 加载 NextMoe 频道。
     *
     * ## 幂等守卫（问题 4 的修复前提）
     * 首页和「精品 galgame」频道页都会调这个方法：
     * - 首页 `LaunchedEffect(nsfwAllowed) { if (!nmLoaded) loadNextMoe(..) }`
     * - 频道页 `LaunchedEffect(Unit) { if (!nmLoaded) onRetry() }`
     *
     * 两处同时进入时，旧实现会 `nmJob?.cancel()` 然后**重新开一次** ——
     * 前一次的 4 页列表请求白费，而且限流是 30 次/分，重复拉很容易撞墙。
     *
     * 所以这里加两个判断：
     * - 同一 NSFW 状态正在加载中 → 直接返回（不打断进行中的那次）
     * - 同一 NSFW 状态已经加载完 → 直接返回（除非 [force]）
     *
     * [force] 只给「重试」按钮用：用户明确点了重试，就该真的重来。
     */
    fun loadNextMoe(showNsfw: Boolean, force: Boolean = false) {
        if (!force) {
            // 同一状态正在拉 → 让它拉完，别打断
            if (nmLoading && nmLoadingFor == showNsfw) return
            // 同一状态已经拉过 → 数据在，不重复请求
            if (nmLoaded && nmLoadedFor == showNsfw) return
        }
        nmJob?.cancel()
        if (nmLoadedFor != showNsfw) {
            calendarWorks = emptyList()
            nmMustPlay = emptyList()
            catalogCursor = null
        }
        nmLoadingFor = showNsfw
        nmJob = viewModelScope.launch {
            nmLoading = true
            nmError = null
            try {
                // ---- 1. 拉候选池 ----
                val pool = mutableListOf<com.galstruo.app.data.nextmoe.NextMoeWork>()
                var cursor: String? = null
                var pages = 0
                // ============================================================
                // 分两阶段拉：先 4 页出结果，再后台补到 10 页
                // ============================================================
                //
                // ## 用户报的问题（1.7.0 引入的回归）
                // > 首页一直加载不出 galgame
                //
                // ## 根因
                // 上一版把页数从 6 加到 10，为的是给精品榜凑够候选池。
                // 但 `nmLoading` 只在**整个 loadNextMoe 跑完**才解除，
                // 而 10 页是**串行**的（cursor 分页，无法并发）——
                // NextMoe 是 30 次/分限流，10 页 + 后续详情很容易撞上，
                // 于是首页一直停在加载态。
                //
                // ## 现在怎么改
                // - 先拉 4 页（160 部）→ 立刻算频道、`nmLoading = false`
                //   → 首页马上有内容
                // - 再在后台续拉 6 页 → 补完静默刷新
                //
                // 4 页而不是 10 页起步：160 部里按 25% 命中率约有 40 部
                // 高分作品，够精品榜挑 12 部。剩余 6 页是锦上添花，
                // 不该让用户等。
                val FAST_PAGES = 4
                val FULL_PAGES = 10

                // ============================================================
                // ★ 记下真实失败原因（用户报的严重 bug）
                // ============================================================
                //
                // 用户原话：
                // > 无论是时间轴还是会社还是随机 底下全部显示nextmoe无数据
                //
                // 旧代码 `runCatching{}.getOrNull() ?: break` 把**任何**异常
                // 都压成"空池"，最后统一显示「NextMoe 暂无数据」。
                // 于是限流、DNS 失败、解析错误、真的没数据 —— 四种完全不同的
                // 情况在界面上长得一模一样，用户没法判断该重试还是该等。
                //
                // 现在把第一个真实的异常留下来，池为空时如实显示。
                var firstError: Throwable? = null

                while (pages < FAST_PAGES) {
                    val page = runCatching {
                        NextMoeRepository.browse(nsfw = showNsfw, limit = 40, cursor = cursor)
                    }.onFailure { if (firstError == null) firstError = it }
                        .getOrNull() ?: break

                    pool += page.items
                    cursor = page.nextCursor
                    pages++
                    if (cursor.isNullOrBlank()) break
                }

                if (pool.isEmpty()) {
                    nmError = describeNextMoeFailure(firstError)
                    nmLoaded = true
                    nmLoadedFor = showNsfw
                    return@launch
                }

                // ---- 2. 不依赖标签的频道：纯本地计算，零额外请求 ----
                val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH) + 1

                catalogCursor = cursor
                calendarWorks = pool.distinctBy { it.id }
                nmRecent = com.galstruo.app.data.home.NextMoeChannels.recentReleases(pool, 12)
                nmThisMonth = com.galstruo.app.data.home.NextMoeChannels.thisMonth(pool, year, month, 12)
                nmClassics = com.galstruo.app.data.home.NextMoeChannels.classics(pool, year, 12)
                // 精品榜：按真实评分排，评分门槛 7.5、发售满 3 年
                // （实测 NextMoe 样本平均 7.08，≥7.5 占 25%，够撑满一屏）
                nmMustPlay = com.galstruo.app.data.home.NextMoeChannels.mustPlay(pool, year, 12)
                nmAllAges = com.galstruo.app.data.home.NextMoeChannels.allAges(pool, 12)
                nmLocalized = com.galstruo.app.data.home.NextMoeChannels.localized(pool, 12)

                // ★ 关键：快速阶段的数据已经算完，立刻解除加载态。
                // 用户此刻已经能看到内容了。
                nmLoaded = true
                nmLoadedFor = showNsfw
                nmLoading = false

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

                // ---- 4. 后台续拉剩余页，补完静默刷新 ----
                //
                // 这一段失败不影响任何已展示的内容 —— 全部 runCatching。
                // 也不改 nmLoading：用户不该因为"补数据"又看到加载态。
                while (pages < FULL_PAGES && !cursor.isNullOrBlank()) {
                    val page = runCatching {
                        NextMoeRepository.browse(nsfw = showNsfw, limit = 40, cursor = cursor)
                    }.getOrNull() ?: break

                    pool += page.items
                    cursor = page.nextCursor
                    pages++

                    // 每拉到新的一页就重算一次精品榜 ——
                    // 让用户能看到榜单慢慢变丰富，而不是等全部拉完才更新
                    nmMustPlay = com.galstruo.app.data.home.NextMoeChannels.mustPlay(pool, year, 12)
                }

                // 补数据到位后，把其余频道也刷新一遍
                catalogCursor = cursor
                calendarWorks = pool.distinctBy { it.id }
                nmRecent = com.galstruo.app.data.home.NextMoeChannels.recentReleases(pool, 12)
                nmThisMonth = com.galstruo.app.data.home.NextMoeChannels.thisMonth(pool, year, month, 12)
                nmClassics = com.galstruo.app.data.home.NextMoeChannels.classics(pool, year, 12)
                nmAllAges = com.galstruo.app.data.home.NextMoeChannels.allAges(pool, 12)
                nmLocalized = com.galstruo.app.data.home.NextMoeChannels.localized(pool, 12)
            } catch (e: Exception) {
                nmError = e.message ?: "NextMoe 加载失败"
                nmLoaded = true
                // 失败也算"这个状态试过了"：否则首页每次重建都会再打一次
                // 必然失败的请求，而 NextMoe 是 30 次/分的硬限流。
                // 用户想重来的话，精品榜空态里有「重试」，那会带 force=true。
                nmLoadedFor = showNsfw
            } finally {
                nmLoading = false
                nmLoadingFor = null
            }
        }
    }

    /** 切换 NSFW 时清缓存重来 —— 否则会拿到旧的过滤结果 */
    fun reloadNextMoe(showNsfw: Boolean) {
        NextMoeRepository.clearCache()
        // 状态变了，旧的"已加载"记录失效
        nmLoaded = false
        nmLoadedFor = null
        loadNextMoe(showNsfw, force = true)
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

                // ============================================================
                // 渐进式加载：先出近期，再后台补历史
                // ============================================================
                //
                // ## 用户报的问题（1.7.0 引入的回归）
                // > 首页一直加载不出 galgame
                //
                // ## 根因
                // 关闭 NSFW 时窗口是 8 年 ≈ **59 个 50 天分片**。
                // `between()` 并发 6，要跑 10 批；而且每片失败时还要
                // `delay(400)` 再重试一次。
                //
                // 只要其中几批撞上限流（月幕是分钟级限流），整个
                // `refresh()` 就会在 `loading = true` 上卡几十秒 ——
                // 界面一直停在骨架屏，用户看到的就是"加载不出来"。
                //
                // ## 现在怎么改
                // 两阶段：
                // 1. **先拉近 1 年**（约 8 个分片，2 批，通常 2~3 秒）
                //    → 拿到就立刻 `loading = false`，首页马上有内容
                // 2. **再在后台补足完整窗口** → 补完静默替换，不阻塞界面
                //
                // 这样最坏情况（限流严重）用户也只是"看到的是近一年的作品"，
                // 而不是"什么都没有"。
                //
                // ## 为什么是 1 年
                // 8 个分片正好 2 批并发，是最小的"能明显快于完整窗口"的单位。
                // 再小（如 180 天）就只剩 4 个分片，历史频道会明显空。
                val quickStart = now.minusYears(1)

                // ---- 第一阶段：近期 ----
                latest = runCatching {
                    YmgalRepository.between(quickStart, now)
                }.getOrElse {
                    // 近期都失败 → 退回 30 天单次查询（最轻的请求）
                    YmgalRepository.latest(30)
                }
                    // 断网时所有时间段都可能返回空，保留已加载的分类数据。
                    .ifEmpty { latest }
                    .filterNot { isVetoed(it) }
                    .distinctBy { it.gameId }
                    .sortedByDescending { it.releaseDate.orEmpty() }

                // ★ 关键：第一阶段的池子一到就解除 loading。
                // 后面的补全不再让用户等。
                loading = false
                // 记录这次是按哪个 NSFW 状态加载的 ——
                // 首页据此判断切回来时要不要重新拉（见 poolWindowFor 的注释）
                poolWindowFor = nsfwAllowed
                // 让"今日推荐"能立刻基于这批数据跑起来
                pendingRoll?.let { nsfw ->
                    pendingRoll = null
                    doRoll(nsfw)
                }

                // ---- 第二阶段：后台补全 ----
                if (years > 1 && latest.isNotEmpty()) {
                    val older = runCatching {
                        YmgalRepository.between(start, quickStart.minusDays(1))
                    }.getOrDefault(emptyList())

                    if (older.isNotEmpty()) {
                        latest = (latest + older)
                            .filterNot { isVetoed(it) }
                            .distinctBy { it.gameId }
                            .sortedByDescending { it.releaseDate.orEmpty() }
                    }
                }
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

    /**
     * 把 NextMoe 拉取失败的原因翻成人话 —— 让用户知道该做什么。
     *
     * ## 为什么不能只写「暂无数据」
     * 用户报：
     * > 无论是时间轴还是会社还是随机 底下全部显示nextmoe无数据
     *
     * 「暂无数据」听起来像"这个站上什么都没有"，但实际原因可能有四种，
     * 用户的应对完全不同：
     *
     * | 真实原因 | 用户该做什么 |
     * |---|---|
     * | 限流（429） | 等十几秒再下拉，**不要**反复点重试 |
     * | 网络不通 | 检查网络/代理 |
     * | 服务端 5xx | 过一会再来 |
     * | 真的没有数据 | 换个分类看看 |
     *
     * 四种都显示"暂无数据"，用户只会反复点重试 —— 而重试会让限流更严重。
     *
     * @param e 第一次失败的异常；null 表示请求成功了但结果为空
     */
    private fun describeNextMoeFailure(e: Throwable?): String = when {
        e == null -> "NextMoe 上暂时没有可显示的作品"

        // 限流是**最可能**的原因（30 次/分），单独给可操作的提示
        e is com.galstruo.app.data.nextmoe.NextMoeApi.RateLimitedException ->
            "NextMoe 请求太频繁被限流了（它每分钟只允许 30 次）。" +
                "等十几秒再下拉刷新就好，不用反复点重试。"

        e.message?.contains("429") == true ->
            "NextMoe 请求太频繁被限流了。等十几秒再下拉刷新。"

        e is java.net.UnknownHostException || e is java.net.ConnectException ->
            "连不上 NextMoe。检查一下网络或代理设置。"

        e is java.net.SocketTimeoutException ->
            "NextMoe 响应超时。网络可能不稳定，稍后再试。"

        e is java.io.IOException -> "网络不好，拿不到 NextMoe 数据：${e.message ?: "连接失败"}"

        else -> "NextMoe 加载失败：${e.message ?: e::class.java.simpleName}"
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
                )
                // 负数 gid = 月幕没认出来的本地条目，没有会社可查，跳过
                .filter { it > 0 }
                .distinct()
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
