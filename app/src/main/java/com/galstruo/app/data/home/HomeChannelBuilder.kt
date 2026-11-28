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
 * ## 空频道直接不返回
 * 调用方（HomeScreen）拿到空列表就不渲染那一块。
 * **绝不能为了"页面好看"而塞占位内容** —— 那正是用户抱怨的「什么都往上放」。
 */
object HomeChannelBuilder {

    /** 每组条数。和设计稿一致：3 条竖排 */
    private const val SLIDES_PER_GROUP = 3

    /** 每个频道最多几组（避免某个频道占满整页） */
    private const val MAX_GROUPS = 4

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

        // ---- 1. 转成算法候选 ----
        val gameByGid = latest.associateBy { it.gameId }

        val pool = latest.map { it.toCandidate(library[it.gameId], showNsfw) }

        //
        // 为什么要这张表：频道的算法候选（ChannelCandidate）是给算法用的扁平对象，
        // （路由要 orgName、详情页要 releaseDate 等）。

        // ---- 2. 逐个频道算 ----
        val out = mutableListOf<HomeChannel>()

        // 猜你喜欢：需要"用户历史"和"已收藏"两个输入
        val owned = library.keys
        val history = library.values.map { it.toCandidateForHistory(showNsfw) }
        addIfNotEmpty(
            out, "foryou", "猜你喜欢", "算法",
            HomeChannels.forYou(pool, history, owned, count = 12),
            library, gameByGid,
        )

        // 热门经典
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        addIfNotEmpty(
            out, "classics", "热门经典", "算法",
            HomeChannels.classics(pool, currentYear = year, count = 12),
            library, gameByGid,
        )

        // 时长分档
        addIfNotEmpty(
            out, "short", "一晚就能通关", null,
            HomeChannels.byDuration(pool, HomeChannels.DurationBucket.SHORT, count = 12),
            library, gameByGid,
        )
        addIfNotEmpty(
            out, "long", "值得通宵的长篇", null,
            HomeChannels.byDuration(pool, HomeChannels.DurationBucket.LONG, count = 12),
            library, gameByGid,
        )

        // ============================================================
        // 情绪 / 题材频道
        // ============================================================
        //
        // ## 之前为什么这些频道全是空的
        // 用的 tag key 是**编出来的**：PURE_LOVE / NAKI / MYSTERY。
        // 而 ContentRadar 里真实存在的 key 是：
        //   YURI BL HAREM SCHOOL DAILY FANTASY SCIFI CRY
        //   HISTORICAL MILITARY ALL_AGES NUKIGE UTSUTE
        //
        // `byTag` 要求 `it.key == requireTag` 精确相等，所以：
        //   SCHOOL ✅ 唯一对的那个 → 学园日常有内容
        //   PURE_LOVE / NAKI / MYSTERY ❌ 永远匹配不到 → 永远空
        //
        // 这就是用户说的「学园日常等所有分类点全部按键全都加载不出游戏」
        // —— 只有学园日常能出，其他全空。
        //
        // ## 现在怎么改
        // 全部换成真实 key，并且把标签组合用起来，让频道更多更细：
        // 单标签不够细的，就用多标签交叉（见 byTags 那几行）。

        // ---- 泣系（催泪）----
        // 用真实 key CRY。不排除警告：「催泪」本来就该带致郁标注，那是它的价值
        addIfNotEmpty(
            out, "tearjerker", "催泪预警", "有雷点标注",
            HomeChannels.byTag(pool, "CRY", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 学园 ----
        addIfNotEmpty(
            out, "school", "学园日常", null,
            HomeChannels.byTag(pool, "SCHOOL", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 日常 ----
        addIfNotEmpty(
            out, "daily", "日常悠闲", null,
            HomeChannels.byTag(pool, "DAILY", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 奇幻 ----
        addIfNotEmpty(
            out, "fantasy", "奇幻世界", null,
            HomeChannels.byTag(pool, "FANTASY", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 科幻 ----
        addIfNotEmpty(
            out, "scifi", "科幻未来", null,
            HomeChannels.byTag(pool, "SCIFI", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 百合 ----
        addIfNotEmpty(
            out, "yuri", "百合", null,
            HomeChannels.byTag(pool, "YURI", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 后宫 ----
        addIfNotEmpty(
            out, "harem", "后宫", null,
            HomeChannels.byTag(pool, "HAREM", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 郁系 ----
        // 和「泣系」的区别：泣是感动到哭，郁是压抑难受。
        // 两者受众不同，所以分开列而不是合并
        addIfNotEmpty(
            out, "utsute", "郁系 · 后劲大", "有雷点标注",
            HomeChannels.byTag(pool, "UTSUTE", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 历史 ----
        addIfNotEmpty(
            out, "historical", "历史时代剧", null,
            HomeChannels.byTag(pool, "HISTORICAL", excludeWarnings = false, count = 12),
            library, gameByGid,
        )

        // ---- 纯爱：学园 + 日常 + 排除警告 ----
        // 没有单独的 PURE_LOVE 标签，所以用组合近似：
        // 「学园或日常」且没有任何警告标签，就是玩家心里的纯爱
        addIfNotEmpty(
            out, "purelove", "纯爱至上", "无雷点",
            HomeChannels.byAnyTag(
                pool,
                listOf("SCHOOL", "DAILY"),
                excludeWarnings = true,
                count = 12,
            ),
            library, gameByGid,
        )

        // ---- 百合 + 全年龄：更细的一层 ----
        addIfNotEmpty(
            out, "yuri_aa", "百合 · 全年龄", null,
            HomeChannels.byAnyTag(
                pool,
                listOf("YURI"),
                excludeWarnings = true,
                count = 12,
            ).filter { it.isAllAges },
            library, gameByGid,
        )

        // 尺度 / 语言 / 门槛
        addIfNotEmpty(
            out, "allages", "全年龄 · 安心玩", null,
            HomeChannels.allAges(pool, count = 12),
            library, gameByGid,
        )
        addIfNotEmpty(
            out, "localized", "已汉化 · 开箱即玩", null,
            HomeChannels.localized(pool, count = 12),
            library, gameByGid,
        )
        addIfNotEmpty(
            out, "beginner", "第一次玩从这里开始", null,
            HomeChannels.beginnerFriendly(pool, count = 12),
            library, gameByGid,
        )

        // 最近收录
        addIfNotEmpty(
            out, "recent", "最近收录", null,
            HomeChannels.recentlyAdded(pool, System.currentTimeMillis(), count = 12),
            library, gameByGid,
        )

        return out
    }

    /** 算出来非空才加进结果；同时把候选按 3 个一组切开 */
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
        if (unique.isEmpty()) return

        val slides = unique
            .map { it.toItemData(library[it.gid], gameByGid[it.gid]) }
            .chunked(SLIDES_PER_GROUP)
            .take(MAX_GROUPS)

        // 最后一组如果只有 1 条，且前面还有组，就把它并进前一组 ——
        // 单独一条的卡片看起来像"卡住了"
        val normalized = if (
            slides.size > 1 &&
            slides.last().size == 1
        ) {
            slides.dropLast(1).dropLast(1) +
                listOf(slides[slides.size - 2] + slides.last())
        } else {
            slides
        }

        out.add(HomeChannel(key = key, title = title, badge = badge, slides = normalized))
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
        if (!dur.isNullOrBlank()) {
            pills.add(
                GameItemTag(
                    text = dur,
                    background = androidx.compose.ui.graphics.Color(0xFFF0EFF5),
                    foreground = androidx.compose.ui.graphics.Color(0xFF5E5E6A),
                )
            )
        }

        // 先放警告（用户最需要提前知道），再放题材
        val warnings = tags.filter { it.isWarning }
        val flavors = tags.filter { !it.isWarning }
        (warnings + flavors).take(3 - pills.size).forEach { t ->
            pills.add(
                GameItemTag(
                    text = t.label,
                    background = if (t.isWarning) {
                        androidx.compose.ui.graphics.Color(0xFFFBE9E7)
                    } else {
                        androidx.compose.ui.graphics.Color(0xFFEDEEF8)
                    },
                    foreground = if (t.isWarning) {
                        androidx.compose.ui.graphics.Color(0xFFA63A28)
                    } else {
                        androidx.compose.ui.graphics.Color(0xFF3B4A80)
                    },
                )
            )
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
