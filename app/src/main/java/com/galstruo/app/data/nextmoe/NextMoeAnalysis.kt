package com.galstruo.app.data.nextmoe

import com.galstruo.app.data.library.LengthBucket
import com.galstruo.app.data.library.RunOnAndroid
import com.galstruo.app.data.tags.ContentRadar
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine

/**
 * 用 **NextMoe 自己的字段**重算数据分析 —— 问题 9 的第二半。
 *
 * ============================================================
 * 一、用户的要求与实测约束
 * ============================================================
 *
 * 用户原文：
 * > 而且月幕资源页有的那些功能nextmoe也要有 如引擎显示 长篇还是短篇
 * > 有无汉化 数据分析 我的记录 我的评分 本地游戏 补丁存档攻略添加这些功能
 *
 * 用户对歧义的答复：
 * > **全部都要，数据分析用 NextMoe 字段重算**
 *
 * 「重算」是关键词 —— 不能拿月幕的 `GameDetail` 来充数，因为
 * NextMoe 页根本没有那个对象；也不能复用 `LengthBucket.estimate(detail)`，
 * 它的判据是 `introduction.length` + `staff.size`，而 NextMoe 的这两个字段
 * **实测都是空的**（见下）。
 *
 * ## 实测（2026-12，600 部作品全量扫描 + 详情抽样）
 *
 * ```
 * medium             全部 "galgame"（600/600）→ 无法用于判定类型
 * content_limit      sfw 570 / nsfw 30
 * tags[].display_name 有值（bangumi 源），但字段名是 display_name 不是 name
 * releases[].platform win / swi / and / ios / ps4 —— **有 and 就能判安卓原生**
 * releases[].language 全部为空（56 条 releases，非空 0）→ **无法判汉化**
 * intro              空（detail 顶层，实测 len=0）→ 无法估长短篇
 * single_ending      bool，有值
 * ratings            6 个源：bangumi 492 / vndb 480 / erogamescape 452 /
 *                    howlongtobeat 192 / dlsite 187 / nextmoe 154
 * HLTB 的 score      30~100（vndb 是 2.68~9.02）→ **不是小时数，是归一化分**
 * ```
 *
 * 所以本文件的做法分两类，**严格区分**：
 *
 * | 功能 | 能不能算 | 依据 |
 * |---|---|---|
 * | 手机可运行性 | ✅ 能 | `releases[].platform` 里有 `and` / `ios` |
 * | 内容雷达 | ✅ 能 | `RadarEngine.fromItem()`（现成，吃 GameItem） |
 * | 分级标记 | ✅ 能 | `content_rating` / `content_limit`（已有 NsfwPolicy） |
 * | 单结局 | ✅ 能 | `single_ending` |
 * | 长度（短/中/长篇） | ❌ **不能** | intro 空、无 staff、HLTB 不是小时 |
 * | 汉化状态 | ❌ **不能** | `language` 全空，`haveChinese` 是月幕字段 |
 *
 * **不能算的两个，返回值是 `UNKNOWN` 并给出「暂无数据」** ——
 * 不猜、不拿别的字段凑、不默认成某个值。
 * 用户报过「首页全年龄点进去 R18」那类问题的本质就是**标注与实际不符**，
 * 在这里编一个"短篇"出来是同一种错误的翻版。
 *
 * ============================================================
 * 二、为什么不复用 HealthEngine / ChineseStatusEngine
 * ============================================================
 *
 * `HealthEngine.estimate(detail: GameDetail?)` 和
 * `ChineseStatusEngine.infer(detail: GameDetail)` 的入参都是月幕的 `GameDetail`。
 * NextMoe 页造不出那个对象（造一个假的就等于伪造数据）。
 *
 * 而且即使硬塞也会给出**错误**结论：
 * - `estimate` 靠 `introLen >= 250` 判 MEDIUM，而 NextMoe 的 intro 是空串
 *   → 恒等于 `UNKNOWN`，看起来"工作了"其实什么都没做
 * - `infer` 第一行是 `if (!detail.haveChinese) return NONE` ——
 *   NextMoe 没有 `haveChinese` 字段，硬填 false 就是**谎报"生肉"**
 *
 * 所以这里另写，并且把「数据不足」显式表达出来，而不是让它们看起来有结论。
 */
object NextMoeAnalysis {

    /**
     * 一项分析的结论。
     *
     * @param label 给用户看的短文本（如 `安卓原生` / `暂无数据`）
     * @param known `false` = 数据不足，这个结论**不是**推断结果
     * @param detail 补充说明（为什么这样判 / 为什么判不了）
     */
    data class Finding(
        val label: String,
        val known: Boolean,
        val detail: String = "",
    )

    // ============================================================
    // 1. 手机可运行性 —— 唯一有权威依据的一项
    // ============================================================

    /**
     * 从 `releases[].platform` 判断能不能在手机上跑。
     *
     * ## 为什么这一项可信
     * 它不是"猜引擎再推模拟器"，而是**发行版事实**：
     * NextMoe 明确记录了这部作品出过哪些平台的版本。
     * `and` = Android，`ios` = iOS —— 有就是有官方移动版。
     *
     * ## 实测分布（Summer Pockets，56 条 releases）
     * ```
     * win x39  swi x7  and x4  ios x4  ps4 x2
     * ```
     * 有 `and` → 安卓原生。这是用户最关心的信息（"能不能直接装"）。
     *
     * ## 与 `RunnerEngine.judge` 的区别
     * 那个是靠**引擎关键词**推「要用哪个模拟器」，是启发式。
     * 这里判断的是「**有没有**官方安卓版」，是事实。
     * 两者互补：有 `and` 就不用模拟器；没有 `and` 但有 `win` 才轮到引擎推断。
     */
    fun runOnAndroid(work: NextMoeWork, releases: List<NextMoeRelease>): Finding {
        val platforms = releases.mapNotNull { it.platform?.lowercase() }.toSet()

        // 没有 releases 数据时不能下结论
        if (platforms.isEmpty()) {
            return Finding(
                label = RunOnAndroid.UNKNOWN.label,
                known = false,
                detail = "NextMoe 没有记录这部作品的发行平台",
            )
        }

        val hasAndroid = platforms.contains("and") || platforms.contains("android")
        val hasIos = platforms.contains("ios")
        val hasPc = platforms.contains("win") || platforms.contains("pc")

        return when {
            hasAndroid -> Finding(
                label = RunOnAndroid.NATIVE.label,
                known = true,
                detail = "NextMoe 记录有 Android 发行版，可以直接安装",
            )
            hasIos -> Finding(
                label = "仅 iOS",
                known = true,
                detail = "只有 iOS 发行版，安卓上要用模拟器",
            )
            hasPc -> Finding(
                label = RunOnAndroid.EMULATOR.label,
                known = true,
                detail = "只有 PC 发行版，手机上需要模拟器",
            )
            else -> Finding(
                label = "其他平台",
                known = true,
                detail = "发行平台：${platforms.joinToString(" / ")}",
            )
        }
    }

    // ============================================================
    // 2. 内容雷达 —— 复用现成引擎，因为它的入参正好能对上
    // ============================================================

    /**
     * 内容雷达。
     *
     * ## 为什么这一项可以复用
     * `RadarEngine.fromItem(item: GameItem)` 只吃「名字 + restricted」，
     * 而 `NextMoeRepository.toGameItem(work)` 已经能产出 `GameItem`。
     * 也就是说这条路径**本来就有**，只是一直没在 NextMoe 页接上。
     *
     * ## 但标签要额外加
     * `fromItem` 只扫名字。NextMoe 还有 `tags[]`（bangumi 源），
     * 那里面常有「百合」「NTR」「纯爱」这类题材词 —— 月幕开放接口没有这个。
     * 所以这里把标签文本也送进扫描，覆盖面比月幕页更好。
     */
    fun radar(work: NextMoeWork, tags: List<NextMoeTag>): ContentRadar {
        val base = RadarEngine.fromItem(NextMoeRepository.toGameItem(work))
        if (tags.isEmpty()) return base

        // 标签名 + 名字一起扫。复用 RadarEngine 的关键词表，
        // 但入口是它的公开方法 —— 这里不复制一份关键词表（那是漂移的起点）。
        val tagBlob = tags.joinToString(" ") { it.name }
        val extra = RadarEngine.fromItem(
            com.galstruo.app.data.ymgal.GameItem(
                name = tagBlob,
                chineseName = null,
                mainName = null,
                restricted = work.isAdult,
            )
        )
        val merged = (base.heuristic + extra.heuristic)
            // 互斥修正：能判出全年龄就不该同时有成人向
            .let { if (it.contains(ContentTag.ALL_AGES)) it - ContentTag.ADULT else it }
        return base.copy(heuristic = merged)
    }

    // ============================================================
    // 3. 长度 —— 数据不足，如实标注
    // ============================================================

    /**
     * 长度估计 —— **恒为 UNKNOWN**，但把原因说清楚。
     *
     * ## 为什么不做
     * 三个本来能用的信号，NextMoe 全都没有：
     * ```
     * intro（简介长度）→ 实测 len=0
     * staff（制作人数）→ 字段不存在
     * HLTB 时长       → score 是 30~100 的归一化分，不是小时数
     * ```
     * 唯一剩下的"间接信号"是 tags 里有没有「短編」/「長編」字样，
     * 但实测多数作品只有 meta 标签（`Galgame` 这种），不构成判据。
     *
     * ## 为什么不返回 MEDIUM 之类的"中间值"
     * 用户看到的每一个字都是**结论**。「中篇」会让他以为有依据，
     * 而实际上那是编的。返回 UNKNOWN + 说明，比一个假结论有用 ——
     * 前者告诉用户"这个数据源没有"，后者骗他。
     */
    fun length(tags: List<NextMoeTag>): Finding {
        // 极少数作品的 tags 里会带明显的长度标记，那就用
        val names = tags.mapNotNull { it.name.lowercase().takeIf { s -> s.isNotBlank() } }
        val saysShort = names.any { it.contains("短編") || it.contains("短篇") }
        val saysLong = names.any { it.contains("長編") || it.contains("长篇") }

        return when {
            saysShort -> Finding(LengthBucket.SHORT.label, true, "标签里标注了短篇")
            saysLong -> Finding(LengthBucket.LONG.label, true, "标签里标注了长篇")
            else -> Finding(
                label = LengthBucket.UNKNOWN.label,
                known = false,
                // 说清「是数据源没有，不是我们没做」
                detail = "NextMoe 没有简介字数/制作人数，HowLongToBeat 的分数是归一化分不是时长",
            )
        }
    }

    // ============================================================
    // 4. 汉化状态 —— 数据不足，如实标注
    // ============================================================

    /**
     * 汉化状态 —— **恒为无法判定**。
     *
     * ## 为什么不做
     * 月幕靠 `haveChinese: Boolean` 判，而 NextMoe **没有这个字段**。
     * 唯一相关的是 `releases[].language`，实测 56 条 releases 里
     * **非空 0 条** —— 全空。
     *
     * ## 为什么不能从 `localizedName` 反推
     * 「有中文名」不等于「游戏内是中文」。
     * 大量作品在 catalog 里有中文译名（那是条目元数据），
     * 但发行版本只有日文原版。用前者判后者会**系统地谎报"有汉化"** ——
     * 用户下载后发现是生肉，那种失望比"没标注"严重得多。
     *
     * ## 更可靠的信息在哪
     * 鲲galgame 的资源标题里常写「[汉化]」「[生肉]」，
     * 那是**资源级**信息，已经由 `EngineTagParser` 在资源行上标出来了 ——
     * 所以这个信息没有丢，只是它属于"某条资源"，不属于"这部作品"。
     */
    fun chineseStatus(releases: List<NextMoeRelease>): Finding {
        val langs = releases.mapNotNull { it.language?.lowercase()?.takeIf { s -> s.isNotBlank() } }
        return when {
            langs.isEmpty() -> Finding(
                label = "暂无数据",
                known = false,
                detail = "NextMoe 的发行版没有记录语言；具体某条资源是否汉化，看资源行上的「汉化」标记",
            )
            langs.any { it.contains("zh") || it.contains("chinese") || it.contains("中文") } ->
                Finding("有中文版", true, "发行版语言包含中文")
            else -> Finding(
                label = "无中文版",
                known = true,
                detail = "发行版语言：${langs.distinct().joinToString(" / ")}",
            )
        }
    }

    // ============================================================
    // 5. 引擎/运行环境提示 —— 复用 RunnerEngine 的关键词表
    // ============================================================

    /**
     * 引擎推断与模拟器建议。
     *
     * ## 依据
     * `RunnerEngine` 有一张「关键词 → 引擎 → 建议模拟器」的静态词典，
     * 它的入口吃名字和 typeDesc。NextMoe 有名字和 tags，
     * 拼起来就能命中同一套词典 —— 不新写一份（那是漂移的起点）。
     *
     * ## 与 `runOnAndroid` 的关系
     * 先看 `runOnAndroid`：有官方安卓版就不用管引擎。
     * 只有「仅 PC」时才需要这条来告诉用户用哪个模拟器。
     * 这个先后顺序在 UI 层体现（见 NextMoeAnalysisSection）。
     */
    fun engineHint(work: NextMoeWork, tags: List<NextMoeTag>): Finding {
        val blob = buildString {
            append(work.displayName).append(' ')
            append(work.localizedName.orEmpty()).append(' ')
            tags.forEach { append(it.name).append(' ') }
        }
        val hit = com.galstruo.app.data.library.RunnerEngine.detectFromText(blob)
        return if (hit == null) {
            Finding("引擎未知", false, "名字和标签里没有引擎线索")
        } else {
            Finding(hit.first, true, hit.second)
        }
    }
}
