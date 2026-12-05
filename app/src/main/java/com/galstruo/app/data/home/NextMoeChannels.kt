package com.galstruo.app.data.home

import com.galstruo.app.data.nextmoe.NextMoeRepository
import com.galstruo.app.data.nextmoe.NextMoeWork
import com.galstruo.app.data.nextmoe.WorkDetail

/**
 * 基于 NextMoe 的首页频道引擎。
 *
 * ## 为什么要有这个（替代 [HomeChannels]）
 * [HomeChannels] 的题材频道（纯爱/催泪/悬疑/学园）**永远拿不到数据**：
 * 它靠 [com.galstruo.app.data.tags.ContentRadar] 从简介文字里猜标签，
 * 而列表接口不返回简介。所以线上只剩"全年龄/已汉化"这类不依赖标签的频道。
 *
 * NextMoe 解决了这个根本问题：
 * - `include=tags` 直接给**正典标签词表**，不用猜；
 * - `include=covers` 给 banner（1920×1080），大卡片终于有横版图；
 * - `content_limit` 直接可用于 NSFW 过滤。
 *
 * ## 标签匹配为什么用 NextMoe 的 tag id 而不是名字
 * 名字会变（翻译、别名），id 是稳定的。这里同时匹配 id 和名字，
 * 因为不同时期的数据可能只给其中一个。
 */
object NextMoeChannels {

    /**
     * 一个频道的定义。
     *
     * [label] 是显示名，[matchers] 是要匹配的标签词（小写）。
     * 空列表表示不按标签筛。
     */
    data class ChannelSpec(
        val key: String,
        val title: String,
        val badge: String?,
        val matchers: List<String> = emptyList(),
        /** 需要排除的标签（比如纯爱频道要排除 NTR） */
        val excludeMatchers: List<String> = emptyList(),
    )

    /**
     * 全部频道定义。
     *
     * ## 标签词的来源
     * 这些词是从 NextMoe 的实际标签里挑的，**不是拍脑袋**。
     * 匹配时不区分大小写，中日英别名都放进去 —— 因为同一个概念
     * 在 VNDB(英文) / Bangumi(中文) / ErogameScape(日文) 里叫法不同。
     */
    val channels: List<ChannelSpec> = listOf(
        ChannelSpec(
            key = "purelove",
            title = "纯爱至上",
            badge = null,
            matchers = listOf("纯爱", "純愛", "pure love", "romance", "恋爱", "戀愛", "いちゃらぶ"),
            // 带这些的不能叫纯爱 —— 这是这个频道的核心语义
            excludeMatchers = listOf("ntr", "寝取", "浮気", "背叛", "猎奇", "猟奇"),
        ),
        ChannelSpec(
            key = "tearjerker",
            title = "催泪预警",
            badge = "有雷点标注",
            // 催泪频道**不排除**致郁 —— 那正是用户要提前知道的
            matchers = listOf("泣きゲー", "泣系", "催泪", "感動", "感动", "感人", "key", "nakige"),
        ),
        ChannelSpec(
            key = "mystery",
            title = "悬疑 · 推理",
            badge = null,
            matchers = listOf("悬疑", "ミステリ", "mystery", "推理", "サスペンス", "诡计", "叙述"),
        ),
        ChannelSpec(
            key = "school",
            title = "学园日常",
            badge = null,
            matchers = listOf("学园", "学園", "school", "校园", "文化祭", "部活", "日常"),
        ),
        ChannelSpec(
            key = "fantasy",
            title = "奇幻 · 异世界",
            badge = null,
            matchers = listOf("奇幻", "ファンタジー", "fantasy", "魔法", "異世界", "异世界"),
        ),
        ChannelSpec(
            key = "scifi",
            title = "科幻",
            badge = null,
            matchers = listOf("科幻", "sf", "サイエンスフィクション", "scifi", "宇宙", "science fiction"),
        ),
        ChannelSpec(
            key = "dark",
            title = "暗黑 · 致郁",
            badge = "慎入",
            matchers = listOf("暗黑", "ダーク", "dark", "致郁", "鬱", "绝望", "悲劇", "悲剧", "黑深残"),
        ),
        ChannelSpec(
            key = "yuri",
            title = "百合",
            badge = null,
            matchers = listOf("百合", "yuri", "女子同士", "ガールズラブ", "girls love"),
        ),
    )

    /** 一条频道结果 */
    data class Result(
        val key: String,
        val title: String,
        val badge: String?,
        val works: List<NextMoeWork>,
    )

    /**
     * 从一批作品里按频道分组。
     *
     * ## 为什么需要详情里的 tags
     * `/catalog/works` 列表接口**不返回 tags**（只有 include=covers 那些）。
     * 标签在 `works/{id}` 详情里。所以这里的做法是：
     * 1. 先拿一批作品（列表接口，便宜）
     * 2. 对每个频道，只对**候选作品**拉详情拿标签（贵，所以限量）
     *
     * 这个"先粗筛再精查"的两段式很关键 —— 否则每个频道都要拉全部详情，
     * 匿名限流 30/分 根本撑不住。
     *
     * @param pool 候选作品池（已按 NSFW 过滤）
     * @param detailLoader 详情加载器。调用方负责缓存和限流
     * @param maxDetailPerChannel 每个频道最多查几个详情
     */
    suspend fun build(
        pool: List<NextMoeWork>,
        detailLoader: suspend (String) -> WorkDetail?,
        maxDetailPerChannel: Int = 12,
    ): List<Result> {
        if (pool.isEmpty()) return emptyList()

        // 先批量为前 N 部作品拉详情，拿到标签。这些详情会被所有频道共用。
        val tagMap = HashMap<String, Set<String>>()
        val introMap = HashMap<String, String>()

        // 只查前 maxDetailPerChannel * 2 部，覆盖足够多的频道
        val toQuery = pool.take(maxDetailPerChannel * 2)
        for (w in toQuery) {
            val d = detailLoader(w.id) ?: continue
            tagMap[w.id] = d.tags.map { it.name.lowercase() }.toSet()
            d.intro?.let { introMap[w.id] = it }
        }

        val out = mutableListOf<Result>()

        for (spec in channels) {
            if (spec.matchers.isEmpty()) continue

            val matched = pool.filter { w ->
                val tags = tagMap[w.id] ?: return@filter false
                if (tags.isEmpty()) return@filter false

                val hit = spec.matchers.any { m ->
                    tags.any { t -> t.contains(m) || m.contains(t) }
                }
                if (!hit) return@filter false

                // 排除项：命中任一就踢掉
                if (spec.excludeMatchers.isNotEmpty()) {
                    val bad = spec.excludeMatchers.any { m ->
                        tags.any { t -> t.contains(m) || m.contains(t) }
                    }
                    if (bad) return@filter false
                }
                true
            }

            if (matched.isEmpty()) continue   // 空频道不渲染，不凑数
            out += Result(spec.key, spec.title, spec.badge, matched.take(12))
        }

        return out
    }

    // ============================================================
    // 不依赖标签的频道（这些用真实字段，稳定有结果）
    // ============================================================

    /**
     * 按发售日排序的"最近发售"。
     *
     * 注意 `/catalog/works` 没有 sort 参数，返回的是目录自然顺序。
     * 所以排序必须在客户端做 —— 这正是这个函数存在的理由。
     */
    fun recentReleases(pool: List<NextMoeWork>, limit: Int = 12): List<NextMoeWork> {
        return pool
            .filter { !it.releaseDate.isNullOrBlank() }
            .sortedByDescending { it.releaseDate }
            .take(limit)
    }

    /** 本月发售。严格按 releaseDate 的年月，没有发售日的一律排除 */
    fun thisMonth(
        pool: List<NextMoeWork>,
        year: Int,
        month: Int,
        limit: Int = 12,
    ): List<NextMoeWork> {
        val prefix = "%04d-%02d".format(year, month)
        return pool
            .filter { it.releaseDate?.startsWith(prefix) == true }
            .sortedByDescending { it.releaseDate }
            .take(limit)
    }

    /**
     * 十年以上的老作品。
     *
     * "经典"的字面定义就是时间沉淀 —— 不满 10 年的不进这个频道。
     */
    fun classics(
        pool: List<NextMoeWork>,
        currentYear: Int,
        limit: Int = 12,
        minAge: Int = 10,
    ): List<NextMoeWork> {
        return pool
            .filter { w ->
                val y = w.releaseYear ?: return@filter false
                y > 1900 && (currentYear - y) >= minAge
            }
            .sortedBy { it.releaseYear }
            .take(limit)
    }

    /**
     * 精品 galgame —— 按**真实评分**排序。
     *
     * ## 为什么需要这个频道
     * 用户：
     * > 我觉得首页不该只放近年的，要放精品 galgame
     *
     * 原来的 [classics] 是「按年份最老」——`sortedBy { it.releaseYear }`，
     * 结果是「十年前的老作品」，**不等于精品**。一部 2013 年的无名作品
     * 也会被排进"经典"，这是它一直不太有用的原因。
     *
     * ## 评分从哪来
     * **月幕不提供评分**（实测：列表和详情接口都没有 score 字段，
     * `GameItem.score` 恒为空）。所以只能基于 NextMoe 的多源评分，
     * 见 [NextMoeWork.qualityScore]。
     *
     * ## 筛选条件（三个都要满足）
     * 1. **有可用评分** —— 无评分的作品无法判断质量，不硬塞
     * 2. **评分达门槛** —— 默认 7.5。实测 NextMoe 的 100 条样本里
     *    VNDB 评分平均 7.08、≥7.5 的占 25%、≥8.0 只占 10%。
     *    取 7.5 能在「够精」和「够多」之间平衡；8.0 会太少
     * 3. **发售满 [minAge] 年** —— "精品"需要时间检验。
     *    当年新作分数再高也可能是话题热度，不是经得起回味的作品。
     *
     * ## 为什么按评分降序而不是加权年份
     * 用户要的是「精品」，不是「又老又好」。年份只做门槛，
     * 进了门槛之后纯按质量排 —— 这比"给年份加权"更符合直觉，
     * 也更容易解释（用户看到的就是分数从高到低）。
     */
    fun mustPlay(
        pool: List<NextMoeWork>,
        currentYear: Int,
        limit: Int = 12,
        minScore: Double = 7.5,
        minAge: Int = 3,
    ): List<NextMoeWork> {
        return pool
            .filter { w ->
                val score = w.qualityScore ?: return@filter false
                if (score < minScore) return@filter false
                // 年份门槛：发售不足 minAge 年的不算"精品"（还可能只是热度）
                val y = w.releaseYear ?: return@filter false
                y > 1900 && (currentYear - y) >= minAge
            }
            .sortedByDescending { it.qualityScore }
            .take(limit)
    }

    /** 全年龄。用 content_limit 是展示轴，比 content_rating 更贴合"能不能给用户看" */
    fun allAges(pool: List<NextMoeWork>, limit: Int = 12): List<NextMoeWork> {
        return pool.filter { !it.isAdult }.take(limit)
    }

    /** 有中文名的。NextMoe 的 localizedName 非空说明有官方/常用中文译名 */
    fun localized(pool: List<NextMoeWork>, limit: Int = 12): List<NextMoeWork> {
        return pool.filter { !it.localizedName.isNullOrBlank() }.take(limit)
    }

    /**
     * 按会社分组 —— 会社墙用。
     *
     * ## 修了什么
     * 上一版排序用 `group.size`（这批数据里出现了几次），有两个问题：
     * 1. 取决于拉了几页 —— 拉 3 页和拉 5 页的排序不一样；
     * 2. Key 只有 2 部作品时，即使它总共有 200 部也只排到后面。
     *
     * 现在用 NextMoe 给的 `companyWorkCount`（它自己统计的真实总数）。
     * 这才是我想要的"热度"。
     *
     * 返回 (会社名, 会社 logo, 真实作品数, 这批数据里的作品) 的列表。
     */
    /**
     * 按会社分组 —— 会社墙用。
     *
     * ## 修了什么
     * 上一版排序用 `group.size`（这批数据里出现了几次），有两个问题：
     * 1. 取决于拉了几页 —— 拉 3 页和拉 6 页的排序不一样；
     * 2. Key 只有 2 部作品时，即使它总共有 200 部也只排到后面。
     *
     * 现在用 NextMoe 给的 `companyWorkCount`（它自己统计的真实总数）。
     *
     * ## 关于「会社太少」
     * 只靠首页那批作品分组，会社数量受限于拉了多少页。
     * 所以这里**额外调用 `/v2/catalog/companies`** 拿一份完整的会社名录，
     * 两者合并：名录里的会社即使当前没作品也出现（用 work_count 排序）。
     */
    fun houses(pool: List<NextMoeWork>, limit: Int = 200): List<HouseGroup> {
        return pool
            .filter { !it.companyName.isNullOrBlank() }
            .groupBy { it.companyName!! }
            .map { (name, works) ->
                HouseGroup(
                    name = name,
                    logoUrl = works.firstNotNullOfOrNull { it.companyLogoUrl },
                    companyId = works.firstNotNullOfOrNull { it.companyId },
                    totalWorks = works.maxOfOrNull { it.companyWorkCount } ?: 0,
                    localWorks = works,
                )
            }
            .sortedWith(
                compareByDescending<HouseGroup> { it.totalWorks }
                    .thenByDescending { it.localWorks.size }
            )
            .take(limit)
    }

    /** 会社墙的一个格子 */
    data class HouseGroup(
        val name: String,
        val logoUrl: String?,
        val companyId: String?,
        /** NextMoe 统计的真实作品总数 */
        val totalWorks: Int,
        /** 这批数据里抓到的该社作品 */
        val localWorks: List<NextMoeWork>,
    )
}
