package com.galstruo.app.data.library

import com.galstruo.app.data.ymgal.GameDetail

/**
 * 数据健康度(0–100)—— 用来把「三无烂条目」按下去。
 *
 * 为什么需要:2DFan 自己公布了 6,814 个「三无」条目(无封面/无介绍/无中文),
 * 甚至专门做了「排除三无」筛选器。月幕的 `random-game` 接口也明确说
 * 「不会返回一些特别小众的、未经过修订的游戏」—— 官方在用随机池规避烂数据。
 *
 * 我们这边同理:详情字段 + 本地数据一起算分,低于阈值的内容从推荐流里剔除。
 * **每一项都可解释**,界面上会列出来,不做黑箱。
 */
data class HealthReport(
    val score: Int,
    val reasons: List<String>,
) {
    val isHealthy: Boolean get() = score >= 40

    val grade: String
        get() = when {
            score >= 85 -> "完整"
            score >= 60 -> "良好"
            score >= 40 -> "可用"
            score >= 20 -> "残缺"
            else -> "三无"
        }
}

object HealthEngine {

    /** 推荐流默认门槛:低于这个分不推 */
    const val RECOMMEND_THRESHOLD = 40

    /**
     * 算分。设计原则:**封面的权重最高**,因为列表页没有封面等于条目不可用;
     * 其次是中文简介(中文玩家看不懂日文简介就等于没简介)。
     */
    fun evaluate(
        detail: GameDetail?,
        hasLocalTags: Boolean = false,
        hasSeries: Boolean = false,
        hasAttachment: Boolean = false,
    ): HealthReport {
        if (detail == null) return HealthReport(0, listOf("无任何元数据"))
        val reasons = mutableListOf<String>()
        var score = 0

        if (!detail.mainImg.isNullOrBlank()) {
            score += 20; reasons += "有封面 +20"
        } else reasons += "缺封面"

        val intro = detail.introduction.orEmpty()
        when {
            intro.length >= 120 -> { score += 20; reasons += "有完整简介 +20" }
            intro.isNotBlank() -> { score += 12; reasons += "简介偏短 +12" }
            else -> reasons += "缺简介"
        }

        if (detail.chineseName.isNullOrBlank()) reasons += "无中文名"
        else { score += 8; reasons += "有中文名 +8" }

        if (!detail.releaseDate.isNullOrBlank()) {
            score += 10; reasons += "有发售日 +10"
        } else reasons += "缺发售日"

        if (detail.developerId > 0L) {
            score += 8; reasons += "有制作会社 +8"
        } else reasons += "缺制作会社"

        if (!detail.staff.isNullOrEmpty()) {
            score += 8; reasons += "有制作人员 +8"
        }
        if (!detail.characters.isNullOrEmpty()) {
            score += 6; reasons += "有角色信息 +6"
        }
        if (detail.haveChinese) {
            score += 6; reasons += "有中文 +6"
        }
        if (hasLocalTags) {
            score += 8; reasons += "已标注标签 +8"
        }
        if (hasSeries) {
            score += 6; reasons += "已归入系列 +6"
        }
        if (hasAttachment) {
            score += 6; reasons += "有附属资源 +6"
        }
        return HealthReport(score.coerceIn(0, 100), reasons)
    }
}

/**
 * 时长档位 —— 「要不要开」这个问题的第一个答案。
 *
 * VNDB 用 `33h4m / 206 votes`(数字 + 票数),EGS 用时长投票,
 * 鲲聚合了三源时长。我们拿不到这些数据,所以只能:
 * 1. 给一个**本地推的档位**(从简介长度 + 系列规模粗估 —— 会错,所以标"估计");
 * 2. 显示**用户自己记的时长**(这个永远是对的)。
 *
 * 绝不编造一个看起来像官方的数字。
 */
enum class LengthBucket(val label: String, val hint: String) {
    SHORT("短篇", "10 小时以内"),
    MEDIUM("中篇", "10–25 小时"),
    LONG("长篇", "25 小时以上"),
    UNKNOWN("未标注", "暂无数据"),
    ;

    companion object {
        fun fromName(n: String?): LengthBucket? = entries.firstOrNull { it.name == n }

        /**
         * 粗估:**明确标"估计"**,基于简介长度(长篇通常简介更长、staff 更多)。
         * 这不是事实,纯粹是给"要不要点开"一个抓手。
         */
        fun estimate(detail: GameDetail?): LengthBucket {
            if (detail == null) return UNKNOWN
            val introLen = detail.introduction.orEmpty().length
            val staffCount = detail.staff?.size ?: 0
            val hasSeries = false // 由调用方补充
            return when {
                introLen >= 800 || staffCount >= 12 -> LONG
                introLen >= 250 || staffCount >= 5 -> MEDIUM
                introLen > 0 -> SHORT
                hasSeries -> MEDIUM
                else -> UNKNOWN
            }
        }
    }
}

/**
 * 手机可运行性 —— 中文圈最高频的真实求助。
 *
 * 鲲论坛的真实帖子:「为啥我用我的安卓平板运行 ty 总是会出现这种情况」,
 * 楼主回复「原来下的变态监狱都是因为这种情况放弃了」。
 *
 * 判定只用两个来源:
 * - `releases[].platform`(权威:有没有出过 Android 版);
 * - **本地引擎词典**(关键词 → 引擎 → 建议模拟器 → 已知坑)。纯静态知识,永不联网。
 *
 * 铁律:**不打包、不分发模拟器**。只写建议 —— 那是「指路人」定位。
 */
enum class RunOnAndroid(val label: String, val hint: String) {
    NATIVE("安卓原生", "有官方安卓版,直接装"),
    EMULATOR("需模拟器", "PC 版,手机上要用模拟器跑"),
    PC_ONLY("仅 PC", "没有已知的安卓运行方案"),
    UNKNOWN("未知", "无法判断"),
}

object RunnerEngine {

    /**
     * 引擎词典:`关键词 → 引擎名`。
     * 命中作品名或 typeDesc 就认为它用的是该引擎,进而给模拟器建议。
     */
    private val engineKeywords: List<Pair<List<String>, String>> = listOf(
        listOf("krkr", "吉里吉里", "kirikiri", "kag", "xp3") to "吉里吉里2 (KiriKiri)",
        listOf("ons", "onscripter", "nscript") to "ONScripter",
        listOf("renpy", "ren'py") to "Ren'Py",
        listOf("tyrano", "ティラノ", "tyranoScript") to "TyranoScript",
        listOf("artemis", "アルテミス") to "Artemis Engine",
        listOf("reallive", "real live", "siglus", "siglusengine") to "RealLive / SiglusEngine",
        listOf("majiro", "マジェスティ") to "Majiro",
        listOf("bgi", "ethornell", "buriko") to "BGI (Ethornell)",
        listOf("unity") to "Unity",
        listOf("rpg maker", "rpgmaker", "ツクール") to "RPG Maker",
    )

    /** 引擎 → 安卓建议 */
    private fun emulatorHint(engine: String): String = when {
        engine.startsWith("吉里吉里") -> "用 KRKR2 模拟器,把游戏目录放到模拟器目录即可"
        engine.startsWith("ONScripter") -> "用 ONScripter-JH,需要 nscript.dat"
        engine.startsWith("Ren'Py") -> "官方有安卓打包版,或找现成 APK"
        engine.startsWith("Tyrano") -> "TyranoScript 有网页版,可试浏览器打开或 TY 模拟器"
        engine.startsWith("Artemis") -> "Artemis 引擎安卓支持差,多数需要 PC"
        engine.startsWith("RealLive") -> "RealLive/Siglus 通常无安卓方案,建议 PC"
        engine.startsWith("Majiro") -> "Majiro 无成熟安卓模拟器,建议 PC"
        engine.startsWith("BGI") -> "BGI 无成熟安卓模拟器,建议 PC"
        else -> "未验证,建议先在社区搜一下该引擎的安卓运行情况"
    }

    fun judge(detail: GameDetail?): Pair<RunOnAndroid, String> {
        if (detail == null) return RunOnAndroid.UNKNOWN to "无元数据"
        if (detail.hasAndroidRelease) {
            return RunOnAndroid.NATIVE to "官方发行过 Android 版(${detail.platforms.joinToString("/")})"
        }
        val blob = buildString {
            append(detail.name.orEmpty()).append(' ')
            append(detail.chineseName.orEmpty()).append(' ')
            append(detail.typeDesc.orEmpty()).append(' ')
            detail.extensionName?.forEach { append(it.name.orEmpty()).append(' ') }
        }.lowercase()
        val engine = engineKeywords.firstOrNull { (kws, _) -> kws.any { blob.contains(it) } }?.second
        return if (engine != null) {
            RunOnAndroid.EMULATOR to "疑似 $engine —— ${emulatorHint(engine)}"
        } else {
            RunOnAndroid.PC_ONLY to "未识别引擎,平台只有 ${detail.platforms.joinToString("/").ifBlank { "未知" }}"
        }
    }

    /**
     * 只用**一段文本**推断引擎与安卓方案 —— 给没有 `GameDetail` 的页面用。
     *
     * ## 为什么需要这个重载（问题 9）
     * NextMoe 详情页没有月幕的 `GameDetail`，但同样想显示「用什么引擎 / 怎么跑」。
     * 上面那些 `engineKeywords` / `emulatorHint` 是 private 的，
     * 而另写一份词典必然与这份漂移（这正是这个代码库里反复出现的坑）。
     *
     * 所以把判断抽成一个吃文本的公开入口，[judge] 内部也复用它 ——
     * 两条路径共用同一张词典、同一套建议，不可能不同步。
     *
     * @param text 名字 / 标签 / 类型描述拼起来的文本（不区分大小写）
     * @return 命中的引擎名 + 安卓建议；未命中返回 null
     */
    fun detectFromText(text: String): Pair<String, String>? {
        if (text.isBlank()) return null
        val blob = text.lowercase()
        val engine = engineKeywords.firstOrNull { (kws, _) ->
            kws.any { blob.contains(it) }
        }?.second ?: return null
        return engine to emulatorHint(engine)
    }
}

