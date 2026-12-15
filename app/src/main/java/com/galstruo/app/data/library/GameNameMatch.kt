package com.galstruo.app.data.library

import com.galstruo.app.data.archive.ArchiveNames
import com.galstruo.app.data.ymgal.YmgalApi

/**
 * 下载下来的文件，到底是不是「当前页面那部游戏」—— 纯字符串逻辑，能直接单测。
 *
 * ## 为什么需要
 * 用户报：「我在命运石之门的资源页下了个别的游戏的资源，下载好之后游戏库显示的却是命运石之门」。
 * 以前下载完成后一律按页面的 gid 登记，文件实际是哪部游戏完全不看。
 *
 * ## 怎么判断
 * 拿文件名（去掉压缩后缀、分卷号、【ons】这类括号、「汉化版」这类后缀）
 * 和页面游戏的所有名字（日文名、中文名、别名）比，统一做简繁归一、去标点、小写：
 * - [Verdict.SAME]：就是这部（名字一样，或者只多了「PC版」「补丁」这类无关字）
 * - [Verdict.PARTIAL]：沾边但拿不准（例如「命运石之门0」和「命运石之门」）
 *   → 调用方拿文件名去月幕精确查一次，查到别的游戏就换过去，查不到仍按页面算
 * - [Verdict.DIFFERENT]：明显是另一部 → 月幕查；查不到就单独建一个「未识别」条目
 * - [Verdict.UNSURE]：文件名没信息（「data.zip」「汉化补丁.rar」、网盘乱码名），
 *   或者文字种类对不上（日文名 vs 中文文件名）没法比 → 按页面算，跟以前一样
 *
 * 拿不准时一律偏向「按页面算」：误判成别的游戏比原来的问题更糟。
 * 真错了，用户可以在游戏库长按 →「改成正确的游戏」。
 */
object GameNameMatch {

    enum class Verdict { SAME, PARTIAL, DIFFERENT, UNSURE }

    /**
     * 月幕那张简繁表（[YmgalApi.S2T]）之外再补的常用字。
     * 只在这里用：文件名常见「命運石之門」「女裝山脈」这类繁体写法，
     * 「运/運」「装/裝」「脉/脈」不在月幕表里就会被误判成另一部游戏。
     */
    private val EXTRA_S2T: Map<Char, Char> = mapOf(
        '运' to '運', '装' to '裝', '脉' to '脈', '这' to '這', '们' to '們',
        '学' to '學', '现' to '現', '与' to '與', '将' to '將', '东' to '東',
        '后' to '後', '来' to '來', '发' to '發', '对' to '對', '个' to '個',
        '万' to '萬', '为' to '為', '样' to '樣', '师' to '師', '亲' to '親',
        '极' to '極', '华' to '華', '灵' to '靈', '兽' to '獸', '恶' to '惡',
        '场' to '場', '车' to '車', '机' to '機', '见' to '見', '进' to '進',
        '远' to '遠', '还' to '還', '选' to '選', '边' to '邊', '达' to '達',
        '过' to '過', '让' to '讓', '认' to '認', '识' to '識', '该' to '該',
        '谁' to '誰', '请' to '請', '调' to '調', '实' to '實', '宝' to '寶',
        '岛' to '島', '岁' to '歲', '归' to '歸', '杀' to '殺', '杂' to '雜',
        '单' to '單', '双' to '雙', '处' to '處', '号' to '號', '叶' to '葉',
        '图' to '圖', '圣' to '聖', '坏' to '壞', '买' to '買', '卖' to '賣',
        '质' to '質', '贵' to '貴', '闪' to '閃', '问' to '問', '阳' to '陽',
        '阴' to '陰', '队' to '隊', '际' to '際', '陆' to '陸', '险' to '險',
        '难' to '難', '鸡' to '雞', '黄' to '黃', '妈' to '媽', '恼' to '惱',
        '凉' to '涼', '温' to '溫', '飞' to '飛', '翅' to '翅', '庄' to '莊',
        '恒' to '恆', '纪' to '紀', '经' to '經', '绝' to '絕', '续' to '續',
        '红' to '紅', '绿' to '綠', '蓝' to '藍', '紫' to '紫', '鲜' to '鮮',
    )
    /** 本身没有游戏信息的文件名 */
    private val RAW_GENERIC = listOf(
        "data", "game", "games", "setup", "install", "installer", "patch", "crack", "update",
        "补丁", "汉化补丁", "存档", "全cg存档", "存档补丁", "新建文件夹", "新建压缩文件",
        "下载", "download", "file", "files", "archive", "ost", "bgm", "原声", "音乐", "画集",
        "cg", "壁纸", "特典", "bonus", "extra", "readme", "说明", "解压密码", "游戏", "gal",
        "galgame", "本体", "安装包", "pc", "android", "apk", "安卓", "资源", "temp", "tmp",
        "new", "test", "output",
    )

    /** 文件名里常见、但和「是哪部游戏」无关的字。长的放前面，先删长的 */
    private val RAW_NOISE = listOf(
        "pc版", "电脑版", "安卓版", "手机版", "移植版", "安卓直装", "直装", "安卓", "android", "手机",
        "krkr2", "krkrz", "krkr", "kirikiri", "吉里吉里", "onscripter", "ons", "tyranor", "tyrano",
        "artemis", "siglus", "游戏本体", "本体", "汉化补丁", "补丁", "存档", "全cg", "解压即玩",
        "免安装", "整合版", "合集", "豪华版", "典藏版", "完全版", "完整", "特典", "游戏", "galgame",
        "硬盘版", "中文", "日文", "日语", "官中", "繁体", "简体", "民汉", "机翻", "精翻", "修正",
        "更新", "final", "fix", "steam", "dlsite", "fanza", "dmm", "setup", "install", "r18",
        "18禁", "全年龄", "无修正", "无修", "步兵", "骑兵", "pc", "版",
    )

    private val GENERIC: Set<String> by lazy { RAW_GENERIC.map { key(it) }.toSet() }
    private val NOISE: List<String> by lazy {
        RAW_NOISE.map { key(it) }.filter { it.isNotEmpty() }.distinct().sortedByDescending { it.length }
    }

    /** 「游戏.part1」「游戏_disc2」这类没被压缩后缀规则吃掉的分卷尾巴 */
    private val PART_TAIL = Regex("""(?i)[\s._-]*(part|分卷|卷|disc|disk|cd)\s*\d+$""")

    /** 网盘随机名：纯数字，或一长串十六进制 */
    private val RANDOM_NAME = Regex("""^[0-9]+$|^[0-9a-f]{8,}$""")

    /**
     * 从文件名得到「游戏名」：去压缩后缀、分卷号、括号、「汉化版」等。
     * 也用作「未识别」条目的显示名和月幕查询关键词。
     */
    fun fileTitle(fileName: String): String {
        val raw = fileName.trim()
        val base = ArchiveNames.baseName(raw).replace(PART_TAIL, "").trim()
        return LibraryScanner.cleanName(base).ifBlank { base.ifBlank { raw } }
    }

    /** 比较用的键：全角转半角、小写、只留字母数字，再简体转繁体 */
    internal fun key(raw: String): String {
        val n = LibraryScanner.normalize(raw)
        val sb = StringBuilder(n.length)
        for (c in n) sb.append(EXTRA_S2T[c] ?: YmgalApi.S2T[c] ?: c)
        return sb.toString()
    }

    /** 判断下载的文件和页面游戏的关系。pageNames 传页面游戏的所有名字，null/空白会被忽略 */
    fun decide(fileName: String, pageNames: Collection<String?>): Verdict {
        val fk = key(fileTitle(fileName))
        if (isGeneric(fk)) return Verdict.UNSURE
        val pks = pageKeys(pageNames)
        if (pks.isEmpty()) return Verdict.UNSURE
        if (fk in pks) return Verdict.SAME

        // 文件名包含页面游戏名：多出来的只是「PC版」「补丁」→ 同一部；多出别的（「0」「比翼恋理」）→ 拿不准
        var rest = fk
        var hit = false
        for (pk in pks) {
            if (rest.contains(pk)) {
                rest = rest.replace(pk, "")
                hit = true
            }
        }
        if (hit) return if (stripNoise(rest).isEmpty()) Verdict.SAME else Verdict.PARTIAL

        val fs = scripts(fk)
        val minLen = if (fs == setOf(Script.LATIN)) 4 else 2
        if (fk.length >= minLen && pks.any { it.contains(fk) }) return Verdict.PARTIAL

        // 文字种类对不上（日文名 vs 中文文件名、英文名 vs 中文文件名）就没法比
        val comparable = pks.filter { (scripts(it) intersect fs).isNotEmpty() }
        if (comparable.isEmpty()) return Verdict.UNSURE

        val fileCore = stripNoise(fk).ifEmpty { fk }
        val best = comparable.maxOf { similarity(fileCore, it) }
        return when {
            best >= 0.8 -> Verdict.SAME
            best >= 0.4 -> Verdict.PARTIAL
            else -> Verdict.DIFFERENT
        }
    }

    /**
     * 认不出是哪部游戏时用的游戏库编号：负数，同一个名字永远得到同一个数。
     * 月幕的 gid 都是正数，所以不会撞上真实游戏；同名文件重复下载也只会落到同一个条目。
     */
    fun localOnlyGid(name: String): Long {
        val k = key(name).ifEmpty { name.trim().lowercase() }
        var h = -3750763034362895579L          // FNV-1a 64 位初值 0xcbf29ce484222325
        for (c in k) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return -((h and Long.MAX_VALUE).coerceAtLeast(1L))
    }

    /** 这个游戏库编号是不是「未识别」的本地条目（没有月幕详情页） */
    fun isLocalOnly(gid: Long): Boolean = gid < 0

    // ============================================================
    // 内部工具
    // ============================================================

    private enum class Script { LATIN, JA, ZH }

    private fun scripts(k: String): Set<Script> {
        var latin = false
        var kana = false
        var han = false
        for (c in k) {
            when {
                c in 'a'..'z' -> latin = true
                c in '\u3040'..'\u30ff' -> kana = true
                c in '\u4e00'..'\u9fff' || c in '\u3400'..'\u4dbf' -> han = true
            }
        }
        val out = HashSet<Script>(2)
        if (latin) out += Script.LATIN
        if (kana) out += Script.JA else if (han) out += Script.ZH
        return out
    }

    private fun pageKeys(pageNames: Collection<String?>): List<String> {
        val out = ArrayList<String>()
        for (n in pageNames) {
            if (n.isNullOrBlank()) continue
            for (part in n.split('/')) {
                if (part.isBlank()) continue
                out += key(LibraryScanner.cleanName(part))
                out += key(part)
            }
        }
        return out.filter { it.length >= 2 && it !in GENERIC }
            .distinct()
            .sortedByDescending { it.length }
    }

    private fun isGeneric(k: String): Boolean =
        k.length < 2 || k in GENERIC || RANDOM_NAME.matches(k) || stripNoise(k).isEmpty()

    private fun stripNoise(s: String): String {
        var r = s
        for (w in NOISE) if (r.contains(w)) r = r.replace(w, "")
        return r
    }

    /**
     * 0..1 的相似度：两字组合的 Dice 系数，和单字 Dice 系数（打 9 折）取大。
     * 单字那档是为了兜住简繁表里没收的字（「女装山脉」vs「女裝山脈」两字组合一个都对不上）。
     */
    internal fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        return maxOf(dice(grams(a, 2), grams(b, 2)), dice(grams(a, 1), grams(b, 1)) * 0.9)
    }

    private fun grams(s: String, n: Int): List<String> =
        if (s.length < n) listOf(s) else (0..s.length - n).map { s.substring(it, it + n) }

    private fun dice(x: List<String>, y: List<String>): Double {
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val pool = y.groupingBy { it }.eachCount().toMutableMap()
        var common = 0
        for (g in x) {
            val c = pool[g] ?: 0
            if (c > 0) {
                common++
                pool[g] = c - 1
            }
        }
        return 2.0 * common / (x.size + y.size)
    }
}