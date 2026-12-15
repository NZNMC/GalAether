package com.galstruo.app.data.ymgal

/**
 * 数据的来源 —— 决定点击后进哪一个详情页。
 *
 * ## 为什么需要这个概念（用户报的 bug）
 * 用户原话：
 * > 命运石之门外面显示全年龄点进去后却显示r18并且标题也变了
 * > **外面封面用的哪个源里面就用哪个源 不出现不匹配的情况**
 *
 * 首页/时间轴/会社/随机/精品榜这些列表的数据来自 **NextMoe**
 * （月幕开放接口没有评分、没有分级明细、没有标签），
 * 但详情页路由一直只认月幕 `game/<gid>`。
 *
 * 结果是：卡片显示 NextMoe 的封面 + 标题 + `all_ages`，
 * 点进去却拿到月幕某个 gid 对应的作品 —— 名字和分级自然对不上。
 *
 * 用户给的原则很明确：**外面哪来的，里面就哪来的**。
 * 这个枚举就是把那条原则落成代码。
 */
enum class GameSource {
    /** 月幕（ymgal）—— 列表项自带真实 gid，可直接进 `game/<gid>` */
    YMGAL,

    /**
     * NextMoe —— 列表项的 id 是字符串，**不是月幕 gid**。
     *
     * 点它必须进 `nextmoe/<id>`，绝不能拿它当 gid 去查月幕。
     */
    NEXTMOE,
}

/**
 * 列表/搜索结果条目。
 *
 * 注意接口的**两套 id**:搜索接口用 `id`,发行日期区间与随机接口用 `gid`。
 * 两者是同一个值的不同字段名,[gameId] 做了兼容,调用方一律用 [gameId]。
 */
data class GameItem(
    val id: Long = 0,
    val gid: Long = 0,
    val name: String? = null,
    val chineseName: String? = null,
    val mainName: String? = null,
    val orgName: String? = null,
    val orgId: Long = 0,
    val mainImg: String? = null,
    val releaseDate: String? = null,
    val haveChinese: Boolean = false,
    val state: String? = null,
    /**
     * 限制级标记 —— **语义是「这部作品的发行版里存在限制级版本」**，不是
     * 「你看到的这一版是限制级」。
     *
     * ## 为什么这个区分是必须的（问题 10 的实测结论）
     * 用户报：
     * > 有些首页显示全年龄但是点进去却显示 R18，例如命运石之门
     *
     * 实测（2026-12，直接调月幕开放接口）：
     * ```
     * gid=11843 命运石之门
     *   /open/archive/game (列表) restricted = true
     *   /open/archive?gid= (详情) restricted = true     ← 两者一致，没有不一致！
     *   releases[].restrictionLevel = R15+ / R17+ / R18+ / 未分级 / 全年龄 …
     * ```
     * 所以**接口从来没错**。错的是我们的理解：
     * 这部作品在月幕数据库里关联了 **103 个发行版**（PC 初回、PSP、PS3、
     * Xbox360、Steam、各种廉价版、各平台汉化版……），其中既有全年龄的
     * 主机版，也有 R18 的 PC 版。月幕把这个聚合成了一个布尔 `restricted=true`。
     *
     * 于是「这边说全年龄、那边说 R18」不是矛盾，是两个引擎在回答
     * **两个不同的问题**：
     * - 月幕 `restricted` = 「这个条目所代表的整个作品系列里，有成人内容版本吗」
     * - NextMoe `content_rating` = 「这一条具体发行版本的分级是什么」
     * 命运石之门在 NextMoe 是 all_ages（它收录的是主机/Steam 那版），
     * 在月幕是 restricted=true（因为它也收录了 PC 18禁版）。
     * **两个都对。**
     *
     * ## 这对代码的约束
     * 1. **不要试图"统一"它们**。降低任一侧的精度去凑一致，会让
     *    「确实有成人版的经典作品」在首页全部消失，或者让限流内容漏出去。
     * 2. 首页用 `restricted` 做**保守过滤**（宁可多挡）—— 这是安全的那个方向。
     * 3. 详情页显示**具体发行版的分级**（`GameDetail.restrictionLevel`，
     *    来自 `releases[]`），而不是这个粗标签。用户点进去要看到的是
     *    「这个版本是 R15+」，不是「这个系列存在 R18 版」。
     * 4. UI 文案不能写死「限制级」/「全年龄」二选一 —— 见
     *    [com.galstruo.app.core.NsfwPolicy.gradeLabelOf]。
     */
    val restricted: Boolean = false,
    /** 评分(接口返回字符串,如 "7.8";"0" 表示无评分) */
    val score: String? = null,
    /**
     * 这条数据**来自哪个源** —— 决定点击后进哪一页。
     *
     * ## 为什么必须有这个字段（用户报的 bug）
     * 用户原话：
     * > 命运石之门外面显示全年龄点进去后却显示r18并且标题也变了
     * > 是不是nextmoe源和月幕源不匹配导致的？
     * > 优先使用月幕 月幕没有的资源再跳nextmoe
     * > 外面封面用的哪个源里面就用哪个源 不出现不匹配的情况
     *
     * ## 根因
     * 首页卡片来自 **NextMoe**（它给评分、给分级），但 `GalStoreApp.openGameRoute`
     * 只拼月幕路由 `game/<id>`：
     * ```
     * openGameRoute(game) = "game/${game.gameId}?orgName=..."
     * ```
     * 而 NextMoe 的 id 是字符串（"4" / "21606"），`toGameItem` 把它
     * **哈希成 Long** 塞进 `gid`。于是点 NextMoe 卡片进的是
     * `game/<哈希值>` —— 那不是任何真实的月幕 gid。
     *
     * 后果两种，都是用户报的现象：
     * 1. 哈希值恰好是某个真实 gid → 打开**另一部作品**
     *    → 「标题变了」「分级变了」（全年龄卡片点进去成了 R18 别的作品）
     * 2. 哈希值不是任何 gid → 详情加载失败
     *
     * ## 修法
     * 数据从哪个源来，就带着那个源的标记；路由按标记分流，
     * 不再假设"所有 GameItem 都是月幕的"。
     *
     * 见 [com.galstruo.app.data.ymgal.GameSource]。
     */
    val source: GameSource = GameSource.YMGAL,

    /**
     * 源侧原始 id —— 只在 [source] != YMGAL 时有意义。
     *
     * ## 为什么需要它（不能靠 Long 哈希反推）
     * NextMoe 的 id 是**十进制字符串**（实测 4 ~ 21606），
     * 而 `GameItem.gid` 是 Long。旧代码用 `id.hashCode()` 填 gid，
     * 那个哈希**不可逆** —— 拿不回来原始 id，也就没法跳对详情页。
     *
     * 月幕条目这里恒为 null（它用 `gameId` 就够）。
     */
    val sourceId: String? = null,
) {
    val gameId: Long get() = if (id != 0L) id else gid

    val displayName: String get() = mainName ?: chineseName ?: name ?: "未知游戏"

    val coverUrl: String?
        get() = mainImg?.let { if (it.startsWith("http")) it else "https://cdn.ymgal.games/$it" }

    /** 评分数值,无评分返回 null(接口用 "0" 表示无) */
    val scoreValue: Float?
        get() = score?.toFloatOrNull()?.takeIf { it > 0f }

    /** 发行年份,取 releaseDate 前 4 位 */
    val releaseYear: String?
        get() = releaseDate?.take(4)?.takeIf { it.length == 4 }
}

/** 搜索分页结果 */
data class SearchPage(
    val result: List<GameItem>? = null,
    val total: Int = 0,
    val hasNext: Boolean = false,
    val pageNum: Int = 1,
    val pageSize: Int = 20,
)

data class GameDetailData(val game: GameDetail? = null)

/**
 * 游戏详情。
 *
 * 这份结构是按**实测返回**建的(2026-11 用 gid=23682 抓过完整响应),
 * 不是照文档猜的 —— 旧代码里 `website`/`releases` 有,但 `extensionName`/`staff`/
 * `characters`/`moreEntry` 全部缺失,导致内容雷达拿不到剧本/原画信息、
 * 系列判定拿不到别名。这次补齐。
 */
data class GameDetail(
    val gid: Long = 0,
    val name: String? = null,
    val chineseName: String? = null,
    val introduction: String? = null,
    val mainImg: String? = null,
    val publishTime: String? = null,
    val releaseDate: String? = null,
    val haveChinese: Boolean = false,
    val restricted: Boolean = false,
    val state: String? = null,
    /** 作品类型(GAME / ...);GAME 之外还有别的类型值 */
    val type: String? = null,
    val typeDesc: String? = null,
    val country: String? = null,
    /** 制作机构 id —— 系列聚合的主键之一 */
    val developerId: Long = 0,
    val publisher: Long = 0,
    val website: List<WebsiteLink>? = null,
    val releases: List<Release>? = null,
    /** 别名(日文原名、英文名、罗马字),聚合搜索去重与系列归一化的钥匙 */
    val extensionName: List<ExtensionName>? = null,
    val staff: List<Staff>? = null,
    val characters: List<CharacterRef>? = null,
    /** 自由键值(有人往里塞「18X补丁发布时间」「特殊码」),内容雷达会一起扫 */
    val moreEntry: List<MoreEntry>? = null,
) {
    val displayName: String get() = chineseName ?: name ?: "未知游戏"

    val coverUrl: String?
        get() = mainImg?.let { if (it.startsWith("http")) it else "https://cdn.ymgal.games/$it" }

    val releaseYear: String?
        get() = releaseDate?.take(4)?.takeIf { it.length == 4 }

    /**
     * 官方中文版是否是**独立发行版**(releases 里有一条 Chinese 且有 releaseName)。
     *
     * 这条用来区分「官方中文」与「民间汉化」:`haveChinese` 只是一个布尔,
     * 而 releases 里有 Chinese 语言版本的,才是官方出过中文版。
     */
    val hasOfficialChineseRelease: Boolean
        get() = releases.orEmpty().any {
            it.releaseLanguage?.contains("Chinese", true) == true ||
                it.releaseLanguage?.contains("中文") == true
        }

    /** 可运行的平台集合(从 releases 里抽,去重保序) */
    val platforms: List<String>
        get() = releases.orEmpty().mapNotNull { it.platform?.takeIf { p -> p.isNotBlank() } }.distinct()

    /** 是否出过安卓版 —— 手机党的第一个问题 */
    val hasAndroidRelease: Boolean
        get() = platforms.any { it.contains("Android", true) || it.contains("安卓") }

    /** 分级文案(全年龄 / 18禁 / 15+ …),取第一个非空的 */
    val restrictionLevel: String?
        get() = releases.orEmpty().mapNotNull { it.restrictionLevel?.takeIf { l -> l.isNotBlank() } }
            .firstOrNull()

    /**
     * 详情页分级（v1.7.5）：只看日文 / 中文 / 多语言发行版里的最高分级。
     * 详情页的遮罩、红条、简介遮挡都用它；首页过滤仍用 [restricted]。
     */
    val detailGrade: com.galstruo.app.core.NsfwPolicy.DetailGrade
        get() = com.galstruo.app.core.NsfwPolicy.detailGrade(
            releases = releases.orEmpty().map { it.releaseLanguage to it.restrictionLevel },
            restricted = restricted,
        )

    /** 剧本/原画/音乐等 staff,按 jobName 分组 */
    fun staffByJob(): Map<String, List<String>> =
        staff.orEmpty()
            .filter { it.empName != null }
            .groupBy { it.jobName?.takeIf { j -> j.isNotBlank() } ?: "其他" }
            .mapValues { (_, v) -> v.mapNotNull { it.empName }.distinct() }
}

/** 官网链接(详情接口的 website 字段是对象数组) */
data class WebsiteLink(
    val title: String? = null,
    val link: String? = null,
)

/** 别名条目:中文译名 / 日文原名 / 英文名 / 罗马字 */
data class ExtensionName(
    val name: String? = null,
    val type: String? = null,
    val desc: String? = null,
)

/** 制作人员(sid 是这条任职记录 id,pid 是人员 id) */
data class Staff(
    val sid: Long = 0,
    val pid: Long = 0,
    /** 人员名(未公开时为 "None") */
    val empName: String? = null,
    /** 具体的担当描述,例如 "Logo & game system design" */
    val empDesc: String? = null,
    /** 职位:剧本 / 原画 / 音乐 / 其他 */
    val jobName: String? = null,
)

/** 角色引用(cid 角色 id,cvId 声优 id,position 1=主角 2=配角) */
data class CharacterRef(
    val cid: Long = 0,
    val cvId: Long = 0,
    val characterPosition: Int = 0,
)

/** moreEntry 里的自由键值 */
data class MoreEntry(
    val key: String? = null,
    val value: String? = null,
)

/** 发行版本:平台 + 语言 + 分级 */
data class Release(
    val id: Long? = null,
    val releaseName: String? = null,
    val relatedLink: String? = null,
    val platform: String? = null,
    val releaseLanguage: String? = null,
    val restrictionLevel: String? = null,
)
