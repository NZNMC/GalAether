package com.galstruo.app.data.tags

import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem

/**
 * 内容雷达 —— 本地启发式 + 用户可编辑的标签系统。
 *
 * ## 为什么必须本地算
 * 月幕开放接口**没有 tags 字段**(实测:只有 gid/name/chineseName/introduction/mainImg/
 * releaseDate/haveChinese/restricted/website/releases/staff/characters/extensionName)。
 * 所以任何"从服务端拉标签"的设计都是空中楼阁。这里的做法是:
 *
 * 1. **启发式**:从简介正文 + 作品名 + 附加信息里扫关键词,推断题材雷点;
 * 2. **半可靠**:月幕的 `restricted` 布尔是权威的 18+ 标记,直接用;
 * 3. **用户可编辑**:用户能手动加/删标签,本地覆盖引擎结果,永不被覆盖回去。
 *
 * 结果分两类:
 * - [Warning] 类(NTR/猎奇/致郁/寝取/触手/猎奇血腥):踩雷点,列表里要用 Error 色调提醒;
 * - [Flavor] 类(纯爱/百合/日常/悬疑/泣系/后宫/学园/奇幻/科幻/推理):题材口味,用 Neutral。
 *
 * ## 已知局限
 * 关键词启发式一定会有漏判和误判。所以界面上**永远允许用户改**,
 * 且不显示任何"这是官方标签"的暗示。这是本功能能被信任的前提。
 */
enum class ContentTag(
    val label: String,
    val group: TagGroup,
    /** 关键词(小写匹配;中文直接匹配,日文/英文别名放同一组) */
    val keywords: List<String>,
) {
    // ---- 雷点(踩雷会毁体验,Error 色调) ----
    NTR(
        "NTR", TagGroup.WARNING,
        listOf("ntr", "寝取", "寝取り", "netorare", "浮気", "不倫", "出轨", "背叛", "夺爱", "ntl", "bss"),
    ),
    RYONA(
        "猎奇", TagGroup.WARNING,
        listOf("猎奇", "猟奇", "guro", "グロ", "血腥", "肢解", "残虐", "凌辱", "异种", "異種"),
    ),
    DEPRESSING(
        "致郁", TagGroup.WARNING,
        listOf("致郁", "鬱", "うつ", "绝望", "悲劇", "悲剧", "地獄", "虐心", "黑深残"),
    ),
    DARK(
        "暗黑", TagGroup.WARNING,
        listOf("暗黑", "ダーク", "dark", "复仇", "復讐", "犯罪", "背德"),
    ),
    HORROR(
        "恐怖", TagGroup.WARNING,
        listOf("恐怖", "ホラー", "horror", "怪異", "怪异", "心霊", "咒怨"),
    ),
    SCATOLOGY(
        "特殊癖好", TagGroup.WARNING,
        listOf("スカトロ", "scat", "排泄", "調教", "调教", "触手", "触手責め", "催眠"),
    ),

    // ---- 题材口味(Neutral 色调) ----
    PURE_LOVE(
        "纯爱", TagGroup.FLAVOR,
        listOf("纯爱", "純愛", "纯愛", "純爱", "いちゃらぶ", "恋爱", "戀愛", "lovestory", "1v1"),
    ),
    YURI("百合", TagGroup.FLAVOR, listOf("百合", "yuri", "女子同士", "ガールズラブ", "girls love")),
    BL("BL", TagGroup.FLAVOR, listOf("bl", "ボーイズラブ", "boys love", "耽美")),
    HAREM("后宫", TagGroup.FLAVOR, listOf("后宫", "ハーレム", "harem", "逆ハー")),
    SCHOOL("学园", TagGroup.FLAVOR, listOf("学园", "学園", "school", "校园", "文化祭", "部活")),
    DAILY("日常", TagGroup.FLAVOR, listOf("日常", "ほのぼの", "治愈", "癒し", "温馨")),
    MYSTERY(
        "悬疑", TagGroup.FLAVOR,
        listOf("悬疑", "ミステリ", "mystery", "推理", "サスペンス", "诡计", "叙述"),
    ),
    FANTASY("奇幻", TagGroup.FLAVOR, listOf("奇幻", "ファンタジー", "fantasy", "魔法", "異世界", "异世界")),
    SCIFI("科幻", TagGroup.FLAVOR, listOf("科幻", "sf", "サイエンスフィクション", "scifi", "宇宙")),
    CRY("泣系", TagGroup.FLAVOR, listOf("泣きゲー", "泣系", "催泪", "感动", "感人", "感動")),
    HISTORICAL("历史", TagGroup.FLAVOR, listOf("历史", "歴史", "時代劇", "戦国", "幕末")),
    MILITARY("军事", TagGroup.FLAVOR, listOf("military", "战争", "戦争", "军事", "軍")),
    ADULT(
        "成人向", TagGroup.FLAVOR,
        listOf("18禁", "r18", "成人向", "eroge", "エロゲー", "エロ"),
    ),
    ALL_AGES("全年龄", TagGroup.FLAVOR, listOf("全年龄", "全年齢", "all ages", "all-ages", "健全")),

    // ---- 玩法 ----
    MULTI_END(
        "多结局", TagGroup.FLAVOR,
        listOf("多结局", "マルチエンド", "multiple end", "分岐", "路线"),
    ),
    NUKIGE("拔作", TagGroup.FLAVOR, listOf("nukige", "ヌキゲー", "抜きゲー", "拔作")),
    UTSUTE("郁系", TagGroup.FLAVOR, listOf("鬱ゲー", "utuge", "utugee")),
    ;

    companion object {
        fun fromLabel(label: String): ContentTag? =
            entries.firstOrNull { it.label == label }
    }
}

/** 标签分组:决定徽章色调与筛选语义 */
enum class TagGroup { WARNING, FLAVOR }

/**
 * 单条内容的雷达结果。
 *
 * @param heuristic 引擎从文本里推断出来的标签
 * @param userAdded 用户手动加的
 * @param userRemoved 用户手动删掉的(从 heuristic 里剔除)
 */
data class ContentRadar(
    val heuristic: Set<ContentTag> = emptySet(),
    val userAdded: Set<ContentTag> = emptySet(),
    val userRemoved: Set<ContentTag> = emptySet(),
    val restricted: Boolean = false,
) {
    /** 最终生效的标签 */
    val effective: Set<ContentTag>
        get() = (heuristic - userRemoved) + userAdded

    /** 只会命中雷点标签(界面上要显眼提醒的那几个) */
    val warnings: List<ContentTag>
        get() = effective.filter { it.group == TagGroup.WARNING }.sortedBy { it.ordinal }

    val flavors: List<ContentTag>
        get() = effective.filter { it.group == TagGroup.FLAVOR }.sortedBy { it.ordinal }

    /** 有雷点 → 列表行要标一个警示位 */
    val hasWarning: Boolean get() = warnings.isNotEmpty()
}

/**
 * 雷达引擎:纯函数,**不碰任何 IO**,方便单测和组合。
 *
 * 输入是月幕详情/列表里能拿到的所有文字,输出一组标签。
 * 设计原则:宁缺勿滥 —— 命中阈值偏低,靠用户编辑纠偏,而不是靠保守漏掉。
 */
object RadarEngine {

    /**
     * 从详情页的富文本算标签。详情页有 introduction(简介正文)、
     * extensionName(别名)、staff(jobName 里有"剧本/原画/音乐")、releases(平台/语言/分级)。
     */
    fun fromDetail(detail: GameDetail): ContentRadar {
        val blob = buildString {
            append(detail.name.orEmpty()); append(' ')
            append(detail.chineseName.orEmpty()); append(' ')
            append(detail.introduction.orEmpty()); append(' ')
            detail.extensionName?.forEach { append(it.name.orEmpty()).append(' ') }
            detail.staff?.forEach {
                append(it.jobName.orEmpty()).append(' ')
                append(it.empDesc.orEmpty()).append(' ')
            }
            detail.releases?.forEach {
                append(it.releaseName.orEmpty()).append(' ')
                append(it.platform.orEmpty()).append(' ')
                append(it.releaseLanguage.orEmpty()).append(' ')
                append(it.restrictionLevel.orEmpty()).append(' ')
            }
            detail.moreEntry?.forEach {
                append(it.key.orEmpty()).append(' ')
                append(it.value.orEmpty()).append(' ')
            }
        }
        val tags = scan(blob)
        return ContentRadar(
            heuristic = tags + resolveRating(detail),
            restricted = detail.restricted,
        )
    }

    /**
     * 分级判定 —— 只认规范等级词,**不做松散的字符包含**。
     *
     * 旧实现用 `level.contains("18")` 判 R18,于是「2018年全年龄版」这种字符串
     * 会被判成成人向,作品在关闭 NSFW 时直接被隐藏。这里改成精确词表:
     * - 先看全年龄声明(它的优先级高于 R18,因为「全年齢版」里可能同时出现别的词);
     * - 再看 R18 词表;
     * - `detail.restricted` 是接口给的权威布尔,直接采信。
     */
    private fun resolveRating(detail: GameDetail): Set<ContentTag> {
        val level = buildString {
            append(detail.restrictionLevel.orEmpty()).append(' ')
            detail.releases?.forEach { append(it.restrictionLevel.orEmpty()).append(' ') }
            append(detail.typeDesc.orEmpty())
        }.lowercase()

        val allAges = ALL_AGES_TOKENS.any { level.contains(it) }
        val r18 = R18_TOKENS.any { level.contains(it) } || detail.restricted

        return when {
            allAges && !detail.restricted -> setOf(ContentTag.ALL_AGES)
            r18 -> setOf(ContentTag.ADULT)
            else -> emptySet()
        }
    }

    /** 分级关键词表(精确 token,避免 "18" 命中年份这类误判) */
    private val R18_TOKENS = listOf(
        "r18", "18+", "18禁", "成人向", "成人", "adult", "zol", "エロ", "eroge", "nsfw",
    )
    private val ALL_AGES_TOKENS = listOf(
        "全年龄", "全年齢", "all ages", "all-ages", "一般向", "健全",
    )

    /**
     * 从列表条目算标签。列表接口只有名字,信息量很少 ——
     * 但仍能从别名/作品名里抓到"完全版/NTR/学园"这类字眼。
     * 列表页拿不到详情时先给个粗判,进详情后再被 [fromDetail] 覆盖。
     */
    fun fromItem(item: GameItem): ContentRadar {
        val blob = buildString {
            append(item.name.orEmpty()); append(' ')
            append(item.chineseName.orEmpty()); append(' ')
            append(item.mainName.orEmpty())
        }
        return ContentRadar(
            heuristic = scan(blob),
            restricted = item.restricted,
        )
    }

    /** 关键词扫描:一次遍历所有标签的所有关键词 */
    private fun scan(raw: String): Set<ContentTag> {
        if (raw.isBlank()) return emptySet()
        // Locale.ROOT:避免土耳其语等 locale 下 "I/i" 的大小写折叠差异
        val text = raw.lowercase(java.util.Locale.ROOT)
        val hit = mutableSetOf<ContentTag>()
        for (tag in ContentTag.entries) {
            for (kw in tag.keywords) {
                if (kw.isBlank()) continue
                if (text.contains(kw)) {
                    hit += tag
                    break
                }
            }
        }
        // 互斥修正:能判出"全年龄"就不该同时有"成人向"
        if (hit.contains(ContentTag.ALL_AGES)) hit -= ContentTag.ADULT
        return hit
    }
}
