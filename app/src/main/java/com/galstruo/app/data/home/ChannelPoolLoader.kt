package com.galstruo.app.data.home

import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.delay

/**
 * 频道页的「深度数据池」加载器。
 *
 * ## 为什么需要这个（用户报的问题）
 *
 * > 当不显示nsfw的时候，首页很空，那个三竖列可横滑的小组就只剩几个galgame了，
 * > 然后那个全部键，我要的不是显示首页那个小组的那几个galgame，
 * > 我要的是显示所有的那个分类的galgame
 *
 * ### 根因
 * `ChannelScreen` 用的是 `HomeChannelBuilder.build(latest, ...)` ——
 * 也就是**从首页已经加载的那批数据里过滤**。
 *
 * 而首页的 `latest` 只有 `YmgalRepository.latest(30)` 一个区间
 * （最近 30 天，实测约 20~40 部）。关掉 NSFW 后还能再少一半。
 *
 * 于是「全部」键点进去看到的，只是「首页那 10 部里符合条件的 3 部」，
 * 而不是「月幕上所有符合该分类的作品」。
 *
 * ### 解法
 * 频道页不再只吃首页数据，而是**自己按需扩大时间窗口**：
 *
 * 月幕接口 `gamesBetween(start, end)` 有 50 天区间上限，
 * 所以这里按 50 天一段向前推进，逐段累加，直到：
 * - 候选池足够大（[TARGET_POOL]）
 * - 或者达到时间回溯上限（[MAX_LOOKBACK_DAYS]）
 *
 * ### 为什么按时间而不是按页
 * 月幕**没有**「按标签分页」的接口。`searchGames(keyword, page)` 是
 * 关键词搜索，不是分类浏览。所以想多拿数据只能靠扩大时间窗 ——
 * 这是接口能力决定的，不是设计偏好。
 *
 * ### 为什么有回溯上限
 * 要「所有」理论上可以拉到 2000 年。但：
 * - 每 50 天一段 = 一次网络请求。3 年就要 22 次请求
 * - 用户等不起，第三方站点也不该承受
 *
 * 3 年是个折中：覆盖绝大多数"还有人找资源"的作品。
 * 再老的游戏，用户基本已经知道名字、会直接搜索而不是翻分类。
 */
object ChannelPoolLoader {

    /**
     * 候选池目标条数。
     *
     * 为什么是 300：
     * - 每个频道只显示 `count = 12` 条，但过滤后可能只剩很少
     * - 越稀有的标签（如 HISTORICAL）命中率越低，需要更大的基数
     * - 300 条约等于 1~2 年的新作量，够稀有标签也凑出结果
     */
    private const val TARGET_POOL = 300

    /** 最多回溯多少天（约 3 年） */
    private const val MAX_LOOKBACK_DAYS = 1100L

    /** 单次请求的区间（月幕接口上限 50 天，留安全余量） */
    private const val WINDOW_DAYS = 45L

    /** 相邻两次请求的间隔 —— 保护第三方接口，避免"批量抓取"特征 */
    private const val PACE_MS = 250L

    /**
     * 逐段扩大时间窗，累积候选池。
     *
     * @param seed 首页已有的数据（先当作初始池，避免重复请求）
     * @param onProgress 已加载条数回调（用于界面显示「正在加载更多…」）
     * @return 去重后的候选池。至少包含 [seed] 的内容。
     */
    suspend fun loadDeeper(
        seed: List<GameItem>,
        onProgress: (loaded: Int) -> Unit = {},
    ): List<GameItem> {
        val acc = LinkedHashMap<Long, GameItem>()
        seed.forEach { acc[it.gid] = it }
        onProgress(acc.size)

        // 首页那批是「最近 30 天」。这里从 30 天之前开始往回推，
        // 避免重复拉已经有的区间。
        var endOffset = 30L

        while (acc.size < TARGET_POOL && endOffset < MAX_LOOKBACK_DAYS) {
            val end = java.time.LocalDate.now().minusDays(endOffset)
            val start = end.minusDays(WINDOW_DAYS)

            val chunk = runCatching {
                YmgalRepository.gamesInRange(start.toString(), end.toString())
            }.getOrDefault(emptyList())

            chunk.forEach { acc[it.gid] = it }
            onProgress(acc.size)

            // 空区间的处理：继续往前推，但记录一下 ——
            // 连续多个空区间会自然把 endOffset 推过 MAX，循环终止。
            endOffset += WINDOW_DAYS + 5

            // 节流：这是**批量**循环（可能十几次请求），
            // 与单次用户操作不同，必须给第三方留余地。
            delay(PACE_MS)
        }

        return acc.values.toList()
    }
}
