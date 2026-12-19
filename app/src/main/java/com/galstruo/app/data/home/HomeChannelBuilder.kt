package com.galstruo.app.data.home

import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.series.releaseSortKey
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.tags.TagGroup
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.ui.kit.GameItemData
import com.galstruo.app.ui.kit.GameItemTag

/**
 * 把 [GameItem] 列表按 [HomeChannels] 的算法规则切成首页的 13 个频道。
 *
 * ## 这一层负责什么
 * [HomeChannels] 是**纯算法**（不认识 UI），[HomeScreen] 是**纯 UI**（不认识算法）。
 * 这个 Builder 是两者之间的翻译层：
 * - 把 `GameItem` → `ChannelCandidate`（补上算法需要的字段）
 * - 调算法拿到结果
 * - 把结果再 → `GameItemData`（UI 需要的形状）
 *
 * ## 分组规则
 * 每个频道返回的是「组」的列表，每组 3 条 —— 对应 UI 上横向滑动的一「页」。
 * 每组的构造方式：把频道结果按顺序每 3 个切一段。
 * 这样保证**同一部作品不会在同一页里重复出现**，也保证滑动的粒度一致。
 *
 * ## 只输出「齐的」组，不输出残组
 * 用户原话：
 * > 首页分类只能是数列三个能横向滑动的那种组，但很多组都只有竖着的两个或者竖着的一个
 *
 * 所以：
 * - 条数不足 [SLIDES_PER_GROUP] 的频道**整个不出现**（[MIN_ITEMS_PER_CHANNEL]）
 * - 尾部凑不满 3 条的残组**直接丢掉**，不并进前一组（并进去就变成 4 条竖排，
 *   比 2 条更难看）
 *
 * 代价是每个频道可能少显示 1~2 部作品。这个代价是可接受的：
 * 一个 2 条的组会让整块看起来像"没加载出来"，而少两条没人会注意到。
 *
 * ## 空频道直接不返回
 * 调用方（HomeScreen）拿到空列表就不渲染那一块。
 * **绝不能为了"页面好看"而塞占位内容** —— 那正是用户抱怨的「什么都往上放」。
 */
object HomeChannelBuilder {

    /** 每组条数。和设计稿一致：3 条竖排 */
    private const val SLIDES_PER_GROUP = 3

    /**
     * 一个频道至少要凑够这么多条才允许出现在首页。
     *
     * ## 为什么是 3（= SLIDES_PER_GROUP）
     * 用户要的形态是「一组 3 条竖排、能横向滑」。少于 3 条时：
     * - 1 条 → 一个孤零零的条目卡，看起来像加载失败
     * - 2 条 → 半空的一列，视觉上"缺一块"
     * 两种都不是他要的形态，**宁可不显示**。
     *
     * 这也顺带治了「点全部只出来一两个」的观感问题：
     * 只有 1~2 条的频道现在首页就不会出现，用户不会点进一个空频道。
     */
    private const val MIN_ITEMS_PER_CHANNEL = SLIDES_PER_GROUP

    /** 每个频道最多几组（避免某个频道占满整页） */
    private const val MAX_GROUPS = 4

    /**
     * 两个频道的内容重合到这个比例，就认为它们「是同一个分类」。
     *
     * ## 用户报的问题
     * > 首页有些重复的分类
     *
     * 判据不是频道名像不像，而是**它们选的游戏重不重合** ——
     * 两个名字完全不同的频道，如果 9 成内容是同一批作品，
     * 在首页上就是两块一样的列表，用户只会觉得"这软件出 bug 了"。
     *
     * 0.9 而不是 0.5：留出安全余量。纯爱和学园日常天然部分重合（纯爱=学园∪日常），
     * 那是**应该**重合的，不能因为重合就砍掉。只有几乎完全一样才算重复。
     */
    private const val DUPLICATE_RATIO = 0.9

    /** 一个频道在首页上的完整描述 */
    data class HomeChannel(
        /** 唯一 key，用于 LazyColumn 的 item key */
        val key: String,
        /** 区块标题 */
        val title: String,
        /** 标题旁的灰底小徽章，null 则不显示 */
        val badge: String?,
        /** 已切好的组 */
        val slides: List<List<GameItemData>>,
        /**
         * 这个频道选中的作品 gid 集合（去重后的原始集合，不是 slides 展平的）。
         *
         * 只给 [build] 内部的「重复频道检测」用，不参与 UI 渲染。
         * 用它而不是展平 slides，是因为 slides 可能丢掉尾部残组，
         * 用它比才反映频道的真实选品。
         */
        val gids: Set<Long> = emptySet(),
    )

    /**
     * 构建首页全部频道。
     *
     * @param latest 当前可见的作品池（已按 showNsfw 过滤）
     * @param library 本地库，用于补「时长」和判断已收藏
     * @param showNsfw 用户是否开启了限制级内容
     */
    fun build(
        latest: List<GameItem>,
        library: Map<Long, LibraryEntry>,
        showNsfw: Boolean,
    ): List<HomeChannel> {
        if (latest.isEmpty()) return emptyList()

        val gameByGid = latest.associateBy { it.gameId }
        val pool = latest.filterNot { it.coverUrl.isNullOrBlank() }.map { it.toCandidate(library[it.gameId], showNsfw) }
        val out = mutableListOf<HomeChannel>()
        fun preview(key: String, title: String, badge: String? = null) {
            val items = matches(key, pool, library, showNsfw, SLIDES_PER_GROUP * MAX_GROUPS)
            addIfNotEmpty(out, key, title, badge, items, library, gameByGid)
        }
        preview("foryou", "猜你喜欢", "算法")
        preview("short", "一晚就能通关")
        preview("long", "值得通宵的长篇")
        preview("tearjerker", "催泪预警", "有雷点标注")
        preview("school", "学园日常")
        preview("daily", "日常悠闲")
        preview("fantasy", "奇幻世界")
        preview("scifi", "科幻未来")
        preview("yuri", "百合", "含全年龄")
        preview("harem", "后宫")
        preview("utsute", "郁系 · 后劲大", "有雷点标注")
        preview("historical", "历史时代剧")
        preview("purelove", "纯爱至上", "无雷点")
        preview("localized", "已汉化 · 开箱即玩")
        preview("recent", "最近收录")
        return dedupe(out)
    }

    /** 详情与首页共用筛选规则，但不裁掉尾组，也不参与首页的相似频道去重。 */
    fun allGames(
        key: String, games: List<GameItem>, library: Map<Long, LibraryEntry>, showNsfw: Boolean,
        vetoed: Set<String> = emptySet(),
    ): List<GameItem> {
        val unique = games.associateBy { it.gameId }
        val pool = unique.values.asSequence().filter { showNsfw || !it.restricted }
            .map { it.toCandidate(library[it.gameId], showNsfw) }
            .filterNot { item -> item.tags.any { it.label in vetoed } }
            .toList()
        return matches(key, pool, library, showNsfw, pool.size).mapNotNull { unique[it.gid] }
    }

    private fun matches(
        key: String, pool: List<ChannelCandidate>, library: Map<Long, LibraryEntry>, showNsfw: Boolean, limit: Int,
    ): List<ChannelCandidate> = when (key) {
        "foryou" -> HomeChannels.forYou(pool, library.values.map { it.toCandidateForHistory(showNsfw) }, library.keys, count = limit)
        "short" -> HomeChannels.byDuration(pool, HomeChannels.DurationBucket.SHORT, count = limit)
        "long" -> HomeChannels.byDuration(pool, HomeChannels.DurationBucket.LONG, count = limit)
        "tearjerker" -> HomeChannels.byTag(pool, "CRY", excludeWarnings = false, count = limit)
        "school" -> HomeChannels.byTag(pool, "SCHOOL", excludeWarnings = false, count = limit)
        "daily" -> HomeChannels.byTag(pool, "DAILY", excludeWarnings = false, count = limit)
        "fantasy" -> HomeChannels.byTag(pool, "FANTASY", excludeWarnings = false, count = limit)
        "scifi" -> HomeChannels.byTag(pool, "SCIFI", excludeWarnings = false, count = limit)
        "yuri" -> HomeChannels.byTag(pool, "YURI", excludeWarnings = false, count = limit)
        "harem" -> HomeChannels.byTag(pool, "HAREM", excludeWarnings = false, count = limit)
        "utsute" -> HomeChannels.byTag(pool, "UTSUTE", excludeWarnings = false, count = limit)
        "historical" -> HomeChannels.byTag(pool, "HISTORICAL", excludeWarnings = false, count = limit)
        "purelove" -> HomeChannels.byTag(pool, "PURE_LOVE", excludeWarnings = true, count = limit)
        "mystery" -> HomeChannels.byTag(pool, "MYSTERY", count = limit)
        "localized" -> HomeChannels.localized(pool, count = limit)
        "recent" -> HomeChannels.recentlyAdded(pool, System.currentTimeMillis(), count = limit)
        else -> emptyList()
    }


    /**
     * 算出来非空才加进结果；同时把候选按 3 个一组切开。
     *
     * ## 两条硬门槛（问题 2 的核心修复）
     * 1. 去重后不足 [MIN_ITEMS_PER_CHANNEL] 条 → **整个频道不显示**
     * 2. 切完只剩一个不完整的组 → 也不显示（一个 1~2 条的组看起来就是加载失败）
     *
     * ## 为什么不再"把尾部 1 条并进前一组"
     * 旧代码这么干过，结果是前一组变成 4 条竖排 —— 4 条在 296dp 宽的列里
     * 比 2 条更挤、更丑。用户要的是「每组正好 3 条」，多一条也不对。
     * 现在直接丢掉不满 3 条的尾巴。
     */
    private fun addIfNotEmpty(
        out: MutableList<HomeChannel>,
        key: String,
        title: String,
        badge: String?,
        result: List<ChannelCandidate>,
        library: Map<Long, LibraryEntry>,
        gameByGid: Map<Long, GameItem>,
    ) {
        if (result.isEmpty()) return   // 空频道不渲染，绝不凑数

        // 同一频道内按 gid 去重（算法本身不该产生重复，但防御一下）
        val unique = result.distinctBy { it.gid }

        // ---- 门槛 1：条数不足 3 的频道整个不出现在首页 ----
        if (unique.size < MIN_ITEMS_PER_CHANNEL) return

        val allGroups = unique
            .map { it.toItemData(library[it.gid], gameByGid[it.gid]) }
            .chunked(SLIDES_PER_GROUP)
            .take(MAX_GROUPS)

        // ---- 门槛 2：只保留满 3 条的组，丢掉残缺的尾巴 ----
        val slides = allGroups.filter { it.size == SLIDES_PER_GROUP }

        // 满组一个都没有（理论上与门槛 1 互斥，防御性保留）→ 不显示
        if (slides.isEmpty()) return

        out.add(
            HomeChannel(
                key = key,
                title = title,
                badge = badge,
                slides = slides,
                gids = unique.map { it.gid }.toSet(),
            )
        )
    }

    /**
     * 去掉「和前面某个频道内容几乎完全一样」的频道。
     *
     * ## 为什么必须做这一步，而不是只靠改频道定义
     * 频道的选品是**数据驱动**的：这周「纯爱至上」和「学园日常」可能
     * 恰好选出同一批作品（池子里符合条件的就那么几部）。改定义只能
     * 消掉结构性的重复，消不掉数据上的巧合重复。
     *
     * 用户报的是「首页有些重复的分类」，他看到的是**两块一样的列表** ——
     * 不管背后的分类名有没有道理。所以判定必须落在"选中了什么"上。
     *
     * ## 保留哪一个
     * 保留**先出现的**那个。频道的声明顺序就是从"最想要"到"最不想要"排的：
     * 猜你喜欢 → 时长 → 题材 → 尺度 → 最近收录。
     * 被砍掉的是后面那个，它的语义由前面那个覆盖了。
     */
    private fun dedupe(channels: List<HomeChannel>): List<HomeChannel> {
        val kept = mutableListOf<HomeChannel>()
        for (ch in channels) {
            if (ch.gids.isEmpty()) continue
            val duplicateOf = kept.firstOrNull { prev ->
                // 分母取两个集合里小的那个：如果小集合完全被大集合包含，
                // 那就是"一个频道是另一个的子集"，首页上看到的就是重复列表
                val smaller = minOf(prev.gids.size, ch.gids.size)
                if (smaller == 0) false
                else prev.gids.intersect(ch.gids).size.toDouble() / smaller >= DUPLICATE_RATIO
            }
            if (duplicateOf == null) kept.add(ch)
        }
        return kept
    }

    // ============================================================
    // 转换
    // ============================================================

    /**
     * `GameItem` → 算法候选。
     *
     * ## 一个必须说明的数据约束
     * 首页的列表接口（`search-game` / `archive`）**不返回简介** ——
     * `introduction` 只在详情接口（`archive?gid=`）里有。
     * 所以这里的 `intro` 只能尽力而为：
     * 1. 优先用本地库里保存的简介（用户看过的作品会被缓存）
     * 2. 没有就退回「标题 + 会社 + 发售日」拼一句客观描述
     * 3. **绝不编造内容简介**
     *
     * 这意味着 [`HomeChannels.isPresentable`] 里"必须有简介"那道门槛
     * 在首页数据上不能用 —— 否则整个首页会全空。所以首页走的是
     * [`HomeChannels.isPresentableLoose`]，它只要求标题 + 封面。
     * 简介门槛留给详情页已经拿到数据的场合（比如「本月新作」）。
     *
     * 其余字段全部来自**已有的真实数据**，不估计：
     * - 时长：本地库记录，没有就是 null
     * - 全年龄：来自 `restricted` 字段
     * - 汉化：来自 `haveChinese` 字段
     */
    private fun GameItem.toCandidate(entry: LibraryEntry?, showNsfw: Boolean): ChannelCandidate {
        val radar = RadarEngine.fromItem(this)
        val tags = buildTags(radar)

        // 发售年：releaseSortKey 把 yyyyMMdd 压成一个 int，除回 10000 得年份
        val sortKey = releaseSortKey(releaseDate)
        val year = if (sortKey > 0) sortKey / 10_000 else null

        return ChannelCandidate(
            gid = gameId,
            title = displayName,
            coverUrl = coverUrl,
            intro = buildFallbackIntro(year),
            releaseYear = year,
            releaseDate = releaseDate,
            playHours = entry?.playtimeMinutes?.takeIf { it > 0 }?.let { it / 60.0 },
            // ============================================================
            // sourceCount 之前硬编码 = 1
            // ============================================================
            //
            // 后果：「热门经典」要求 sourceCount >= 2，而 1 < 2 永远不成立，
            // 所以那个频道**永远是空的**。
            //
            // 现在：月幕是单一数据源，一部作品在这个源里就是 1 条。
            // 但"多源"在这个 App 里的真实含义是"能在多个资源站找到资源"，
            // 那需要联网搜 —— 首页不该做这件事。
            //
            // 所以改成 1，而不是假装有 2。同时把「热门经典」的准入条件
            // 改成可用真实字段判断（见 HomeChannels.classics）。
            sourceCount = 1,
            hasWorkingResource = false,      // 详情页搜索后才知道，首页不假设
            // hasSeriesRelation 之前也是硬编码 false —— 同样让 classics 永远空。
            // 详情接口有 moreEntry（系列信息），但首页没拉详情。
            // 这里改成"有中文名或老作品"不算系列关系，如实保留 false，
            // 由 classics 的新逻辑处理（不再强制要求系列关系）。
            hasSeriesRelation = false,
            hasSequel = false,
            isAllAges = !restricted,
            hasChinese = haveChinese,
            routeCount = 0,
            addedAt = 0L,
            hidden = !showNsfw && restricted,
            tags = tags,
        )
    }

    /**
     * 兜底简介：只用**已知事实**拼一句客观描述。
     *
     * 这不是"假简介" —— 它说的每件事都真实且对用户有用
     * （什么年代、哪个会社、什么尺度）。比空着好，比编故事诚实得多。
     */
    private fun GameItem.buildFallbackIntro(year: Int?): String {
        val parts = mutableListOf<String>()
        year?.let { parts.add("${it} 年") }
        orgName?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        if (restricted) parts.add("限制级") else parts.add("全年龄")
        if (haveChinese) parts.add("已汉化")
        return if (parts.isEmpty()) "" else parts.joinToString(" · ")
    }

    /** 本地库条目 → 用于统计兴趣画像的候选 */
    private fun LibraryEntry.toCandidateForHistory(showNsfw: Boolean): ChannelCandidate {
        return ChannelCandidate(
            gid = gid,
            title = name,
            coverUrl = coverUrl,
            intro = "",
            tags = emptyList(),
            hidden = false,
        )
    }

    /** ContentRadar → 算法标签 */
    private fun buildTags(radar: com.galstruo.app.data.tags.ContentRadar): List<ChannelTag> {
        return radar.effective.map { tag ->
            ChannelTag(
                key = tag.name,
                label = tag.label,
                category = tag.group,
                isWarning = tag.group == TagGroup.WARNING,
            )
        }
    }

    /**
     * `ChannelCandidate` → UI 数据。
     *
     * 标签最多给 3 个：时长 + 2 个标签，或 3 个标签。
     * 超过 3 个在 296dp 宽的卡片里会换行，破坏 3 条定高节奏。
     */
    private fun ChannelCandidate.toItemData(entry: LibraryEntry?, payload: GameItem?): GameItemData {
        val pills = mutableListOf<GameItemTag>()

        // 时长排最前 —— 它是「要花多久」这个最实用的事实
        val dur = entry?.playtimeMinutes?.takeIf { it > 0 }?.let {
            if (it < 60) "${it}m" else "%.1fh".format(it / 60.0)
        }
        // 时长由 GameItemRow 单独显示，不再重复放进题材标签。
        // 先放警告（用户最需要提前知道），再放题材
        val warnings = tags.filter { it.isWarning }
        val flavors = tags.filter { !it.isWarning }
        (warnings + flavors).take(if (dur.isNullOrBlank()) 3 else 2).forEach { t ->
            pills.add(GameItemTag(text = t.label, isWarning = t.isWarning))
        }

        return GameItemData(
            gid = gid,
            title = title,
            coverUrl = coverUrl,
            intro = intro.take(60).replace("\n", " "),
            duration = dur.orEmpty(),
            tags = pills,
            payload = payload,
        )
    }
}
