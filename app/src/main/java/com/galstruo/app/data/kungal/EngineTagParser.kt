package com.galstruo.app.data.kungal

/**
 * 网盘资源 → 运行平台/引擎标签。
 *
 * ## 用户的需求（问题 6）
 * > 资源页的下载的网盘分类（鲲galgame）没有标注游戏是哪个版本的，
 * > 例如 krkr pc ons 等
 *
 * 他要的是「这条资源是哪个版本」—— 这在 galgame 场景里是**下载前必须知道的事**：
 * 同一部作品在手机上能不能跑，完全取决于它是 PC 原生包还是 krkr/tyranor 模拟器包。
 *
 * ## 为什么不从标题猜
 * 先做了实测（2026-12，鲲galgame 搜索页，50 条资源），结论是**载荷里有结构化字段**：
 *
 * ```
 * resource_platforms : win | and | ios
 * resource_runtimes  : native-win | native-and | native-ios
 *                      | kirikiroid2 | tyranor | tyranor-next
 *                      | winlator | emulator
 * resource_type      : game | collection
 * ```
 *
 * 实测分布（50 条）：
 * ```
 *   native-win                       43 条   ← PC 版是绝大多数
 *   native-win + native-and           1 条
 *   native-win + kirikiroid2 + tyranor + tyranor-next + emulator   2 条
 *   native-win + native-and + tyranor 1 条
 *   native-win + native-and + native-ios + winlator + kirikiroid2 1 条
 *   emulator（只有这一个）             1 条
 *   native-and                        1 条
 * ```
 *
 * 所以主路径走**结构化字段**，标题正则只是兜底：
 * - 官方接口（登录后）返回的资源没有这些字段 → 退回看 [KungalResource.title]
 * - 有些上传者会在 title 里写 `【PC】` / `KRKR➕️TY模拟器➕️PC`，
 *   那种情况下标题的信息比字段更全（能看出"同一包里既有 krkr 又有 TY"）
 *
 * 两边都用：字段优先，标题补充 —— 因为字段只说"这个包能跑在哪些运行时上"，
 * 而标题偶尔会说明"里面分了几个子包"。取并集不会错（两个都是真实信息）。
 *
 * ## 为什么标签要短
 * 资源列表行里已经有「kungal」「官方」两个 Badge + 文件大小 + 提取码，
 * 横向空间极窄。`Kirikiri` 这种长单词会直接把标题挤成一列字。
 * 所以输出的是 2~8 个字符的短标签（`PC` / `KRKR` / `ONS` / `TY`）。
 */
object EngineTagParser {

    /**
     * 一个引擎/平台标签。
     *
     * @param text 显示文字（短，2~8 字符）
     * @param isEmulator true = 需要模拟器才能跑（krkr/tyranor/ons/winlator），
     *   false = 原生平台（PC/安卓直装/iOS）。
     *
     * 这个区分是**实际有用的信息**：原生包点开就能装，
     * 模拟器包还需要用户先在 App 里配好对应引擎（本项目有 engine/ 那一套）。
     * UI 用不同色调区分，用户一眼能看出"这条我能不能直接玩"。
     */
    data class Tag(val text: String, val isEmulator: Boolean)

    // ============================================================
    // 上游 runtime 原值 → 短标签
    // ============================================================
    //
    // 这张表是**唯一真相源**。新增 runtime 值时只改这里。
    // key 必须与鲲galgame 载荷里的原值逐字节一致（小写、连字符）。
    private val RUNTIME_TAGS: Map<String, Tag> = mapOf(
        // ---- 原生平台 ----
        "native-win" to Tag("PC", isEmulator = false),
        "native-and" to Tag("安卓直装", isEmulator = false),
        "native-ios" to Tag("iOS", isEmulator = false),
        // ---- 模拟器 ----
        // kirikiroid2 是安卓上的 krkr 模拟器；包本身是 krkr 引擎的游戏
        "kirikiroid2" to Tag("KRKR", isEmulator = true),
        "tyranor" to Tag("TY", isEmulator = true),
        "tyranor-next" to Tag("TY", isEmulator = true),
        // winlator 是安卓上跑 Windows exe 的兼容层，不是游戏引擎，
        // 但它决定了"这个包在手机上能不能跑"，对用户同样关键
        "winlator" to Tag("Winlator", isEmulator = true),
        // "emulator" 是鲲站给"通用模拟器包"的兜底标记，具体哪个引擎不知道
        "emulator" to Tag("模拟器", isEmulator = true),
    )

    /**
     * 上游 platform 原值 → 短标签。
     *
     * 只在 [RUNTIME_TAGS] 没命中时用 —— platform 比 runtime 粗
     * （`and` 不区分"安卓直装"和"krkr 模拟器包"），有 runtime 就优先 runtime。
     */
    private val PLATFORM_TAGS: Map<String, Tag> = mapOf(
        "win" to Tag("PC", isEmulator = false),
        "and" to Tag("安卓", isEmulator = false),
        "ios" to Tag("iOS", isEmulator = false),
    )

    /**
     * 标题兜底正则。
     *
     * ## 什么时候用
     * 只在**结构化字段完全没给**（`runtimes` 和 `platforms` 都空）时启用。
     * 官方接口返回的资源就是这种情况 —— 它只有 `type/language/platform`
     * 三个中文字符串拼成的标题。
     *
     * ## 为什么不能无条件用
     * 标题里出现 "PC" 这两个字母的方式太多了：
     * `【PC】` 是平台标注，但 `PC-98` 是一款 1982 年的日本电脑（很多老 galgame
     * 的原始平台），`PCE` 是 PC Engine 主机。无条件按标题匹配会把
     * "PC-98 版" 误标成 "PC 版"，那两条信息对用户意义完全不同。
     *
     * 所以这里的正则刻意写成"带括号/带分隔符"的形式，要求它出现在
     * 标注位（`【】` `[]` `()` 内，或独立成词）。
     *
     * 匹配顺序有意义：先匹配长的（`tyranor` 在 `ty` 之前），
     * 否则 `tyranor` 会被 `ty` 抢先吃掉一半。
     */
    private val TITLE_PATTERNS: List<Pair<Regex, Tag>> = listOf(
        // ---- 模拟器（长词优先）----
        Regex("""(?i)\b(tyranor-next|tyranor)\b""") to Tag("TY", true),
        Regex("""(?i)\b(kirikiroid2?|krkr2?|吉里吉里)\b""") to Tag("KRKR", true),
        Regex("""(?i)\bonscripter\b|\bons\b""") to Tag("ONS", true),
        Regex("""(?i)\bwinlator\b""") to Tag("Winlator", true),
        Regex("""(?i)\bartemis\b""") to Tag("ARTEMIS", true),
        Regex("""(?i)\bsiglus\b""") to Tag("SIG", true),
        Regex("""(?i)\breallive\b|\breal\s*live\b""") to Tag("RY", true),
        Regex("""(?i)\bcat\s*system\s*2\b""") to Tag("CS2", true),
        Regex("""(?i)\bren'?py\b""") to Tag("RPY", true),
        Regex("""(?i)\brpg\s*maker\s*(mv|mz)?\b""") to Tag("RPGM", true),
        // ---- 原生平台 ----
        Regex("""(?i)\bandroid\b|\b安卓直装\b|\b直装版?\b""") to Tag("安卓直装", false),
        // PC 必须带标注符号或独立成词，避免吃掉 PC-98 / PCE
        Regex("""【\s*PC\s*】|\[\s*PC\s*\]|\(\s*PC\s*\)|(?i)(?<![A-Za-z0-9])pc(?![A-Za-z0-9-])""") to
            Tag("PC", false),
    )

    /**
     * 从一条资源里解析出标签。
     *
     * 返回顺序：原生平台在前，模拟器在后 —— 用户先要知道"在哪个系统上"，
     * 再知道"要不要装模拟器"。
     */
    fun tagsOf(res: KungalResource): List<Tag> {
        val out = LinkedHashMap<String, Tag>()

        // ---- 1. 结构化字段优先 ----
        for (rt in res.runtimes) {
            RUNTIME_TAGS[rt.lowercase()]?.let { out.putIfAbsent(it.text, it) }
        }
        for (pf in res.platforms) {
            PLATFORM_TAGS[pf.lowercase()]?.let { out.putIfAbsent(it.text, it) }
        }

        // ---- 2. 标题补充 ----
        //
        // 不只在"字段全空"时补，而是**总是**补一遍：
        // 实测中有一条 title 是 `KRKR➕️TY模拟器➕️PC`，而它的 runtimes 只有
        // `[native-win, kirikiroid2, tyranor, tyranor-next, emulator]` ——
        // 字段里没有 PC 之外的平台说明，但标题说明"三合一包"。
        // 两边信息不冲突（都是真的），取并集信息更全。
        //
        // 去重用 text 做 key：`putIfAbsent` 保证字段优先，标题不会覆盖。
        val title = res.title + " " + res.note
        if (title.isNotBlank()) {
            for ((regex, tag) in TITLE_PATTERNS) {
                if (regex.containsMatchIn(title)) out.putIfAbsent(tag.text, tag)
            }
        }

        if (out.isEmpty()) return emptyList()

        // 原生在前、模拟器在后；同类内保持发现顺序
        val natives = out.values.filter { !it.isEmulator }
        val emus = out.values.filter { it.isEmulator }
        return natives + emus
    }

    /**
     * 只要一行文字（给不适合放多个 Badge 的紧凑场景）。
     *
     * 例：`PC · KRKR`
     */
    fun labelOf(res: KungalResource): String =
        tagsOf(res).joinToString(" · ") { it.text }

    /**
     * 是否是合集。
     *
     * 鲲galgame 的 `resource_type` 有两个值：`game`（单体）和 `collection`（合集）。
     * 合集里有多个游戏，用户点下载前该知道 —— 体积通常也大一个量级。
     */
    fun isCollection(res: KungalResource): Boolean =
        res.resourceType.equals("collection", ignoreCase = true)
}
