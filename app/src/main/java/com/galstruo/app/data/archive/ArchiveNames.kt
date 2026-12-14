package com.galstruo.app.data.archive

/**
 * 压缩包文件名规则 —— 纯字符串逻辑，不碰文件系统，所以能直接在 JVM 单测里验。
 *
 * ## 为什么单独拎出来
 * 1.7.2 起压缩包**不再自动解压**，而是由用户自己点「解压」按钮（省空间，解不解由用户定）。
 * 按钮要回答几个问题，全都只看文件名就能答：
 * 1. 这个文件是不是压缩包？（决定显不显示「解压」按钮）
 * 2. 是分卷的话，该从哪一卷开始解？（7-Zip 必须从第一卷打开，后续卷不单独显示按钮）
 * 3. 解到哪个文件夹？（下载目录/游戏名/，游戏名要去掉所有压缩后缀和分卷号）
 * 4. 解压成功后如果用户选「删除压缩包」，一共要删哪几个文件（所有分卷都要删）
 *
 * ## 认得的分卷写法
 *     游戏.7z.001  游戏.7z.002 …        ← 7-Zip / 通用切割（.zip.001 .rar.001 .tar.001 同理）
 *     游戏.part1.rar  游戏.part2.rar …   ← WinRAR 新式（part01 / part001 也认）
 *     游戏.rar  游戏.r00  游戏.r01 …     ← WinRAR 老式，第一卷是 .rar
 *     游戏.zip  游戏.z01  游戏.z02 …     ← WinZip 分卷，7-Zip 从 .zip 打开
 *
 * ## 故意不认的
 * 光秃秃的「游戏.001」（前面没有 7z/zip/rar）。真红小站的文件名基本都带格式后缀，
 * 而「.001」也可能是别的数据文件 —— 宁可不显示按钮，也不对非压缩包显示「解压」。
 */
object ArchiveNames {

    /** 一个文件在分卷里的身份 */
    enum class Volume {
        /** 普通的单个压缩包 */
        SINGLE,

        /** 分卷的第一卷（从它开始解，按钮显示在它身上） */
        FIRST,

        /** 分卷的后续卷（不单独显示按钮，交给第一卷） */
        OTHER,
    }

    /** 单文件压缩包后缀。双后缀放前面，保证先匹配 tar.gz 再匹配 gz */
    private val SINGLE_EXTENSIONS = listOf(
        "tar.gz", "tar.bz2", "tar.xz",
        "zip", "rar", "7z", "tar", "tgz", "tbz2", "txz", "gz", "bz2", "xz", "lzma",
    )

    // 用 [.] 和 [0-9] 而不是反斜杠转义：少一层转义，少一类笔误
    private val NUMBERED = Regex("^(.+)[.](7z|zip|rar|tar)[.]([0-9]{3,})$", RegexOption.IGNORE_CASE)
    private val PART_RAR = Regex("^(.+)[.]part([0-9]+)[.]rar$", RegexOption.IGNORE_CASE)
    private val OLD_RAR = Regex("^(.+)[.]r([0-9]{2,})$", RegexOption.IGNORE_CASE)
    private val ZIP_SPLIT = Regex("^(.+)[.]z([0-9]{2,})$", RegexOption.IGNORE_CASE)

    /**
     * 文件夹名最长多少个字符。
     * 安卓文件系统单个名字上限 255 **字节**，中文一个字 3 字节 → 80 字 = 240 字节，留点余量。
     */
    private const val MAX_DIR_NAME = 80

    /** 判断文件身份。不是压缩包返回 null */
    fun volume(fileName: String): Volume? {
        val name = fileName.trim()
        if (name.isEmpty()) return null
        NUMBERED.matchEntire(name)?.let { m ->
            return if (isOne(m.groupValues[3])) Volume.FIRST else Volume.OTHER
        }
        PART_RAR.matchEntire(name)?.let { m ->
            return if (isOne(m.groupValues[2])) Volume.FIRST else Volume.OTHER
        }
        if (OLD_RAR.matches(name) || ZIP_SPLIT.matches(name)) return Volume.OTHER
        return if (singleExtension(name) != null) Volume.SINGLE else null
    }

    /** 是不是压缩包（任何一卷都算） */
    fun isArchive(fileName: String): Boolean = volume(fileName) != null

    /** 这个文件身上要不要显示「解压」按钮：单个包或分卷第一卷才显示 */
    fun showsExtractButton(fileName: String): Boolean {
        val v = volume(fileName)
        return v == Volume.SINGLE || v == Volume.FIRST
    }

    /**
     * 分卷第一卷的文件名（大小写跟原文件保持一致）。
     * 单个包返回它自己；不是压缩包返回 null。
     */
    fun firstVolumeName(fileName: String): String? {
        val name = fileName.trim()
        NUMBERED.matchEntire(name)?.let { m -> return replaceDigits(name, m, 3) }
        PART_RAR.matchEntire(name)?.let { m -> return replaceDigits(name, m, 2) }
        OLD_RAR.matchEntire(name)?.let { m -> return m.groupValues[1] + "." + sameCase(name, m, "rar") }
        ZIP_SPLIT.matchEntire(name)?.let { m -> return m.groupValues[1] + "." + sameCase(name, m, "zip") }
        return if (singleExtension(name) != null) name else null
    }

    /**
     * 去掉压缩后缀和分卷号后的名字，用来当解压文件夹名的备选。
     * 例：游戏.part1.rar → 游戏；游戏.7z.003 → 游戏；游戏.tar.gz → 游戏
     */
    fun baseName(fileName: String): String {
        val name = fileName.trim()
        NUMBERED.matchEntire(name)?.let { return it.groupValues[1] }
        PART_RAR.matchEntire(name)?.let { return it.groupValues[1] }
        OLD_RAR.matchEntire(name)?.let { return it.groupValues[1] }
        ZIP_SPLIT.matchEntire(name)?.let { return it.groupValues[1] }
        val ext = singleExtension(name)
        return if (ext != null) name.dropLast(ext.length + 1) else name.substringBeforeLast('.', name)
    }

    /**
     * 从 candidates 里挑出和 fileName 属于同一套分卷的全部文件名（包括它自己）。
     * 用于「解压成功后删除压缩包」：只删第一卷会留下一堆没用的后续卷占空间。
     * 单个包只返回它自己。
     */
    fun sameSet(fileName: String, candidates: Collection<String>): List<String> {
        val key = setKey(fileName) ?: return listOf(fileName)
        val hits = candidates.filter { setKey(it) == key }
        return if (hits.isEmpty()) listOf(fileName) else hits
    }

    /**
     * 解压文件夹名：优先用游戏名（下载时记下的中文名），没有就用去掉后缀的文件名。
     * 会把系统不允许出现在文件名里的字符换成下划线。
     */
    fun extractDirName(gameName: String?, fileName: String): String {
        val preferred = gameName?.trim().orEmpty()
        val raw = if (preferred.isNotEmpty()) preferred else baseName(fileName)
        return safeDirName(raw)
    }

    /** 把任意字符串变成安全的文件夹名。洗完是空的就用 fallback */
    fun safeDirName(raw: String, fallback: String = "game"): String {
        val cleaned = buildString {
            for (c in raw) {
                val bad = c.code < 32 || c.code == 92 || c == '"' || c in "/:*?<>|"
                append(if (bad) '_' else c)
            }
        }.trim().trim('.').trim()
        var limited = if (cleaned.length > MAX_DIR_NAME) cleaned.take(MAX_DIR_NAME) else cleaned
        // 截断可能把一个表情/生僻字（两个 char 组成）切成半个，半个字符会变成乱码
        if (limited.isNotEmpty() && limited.last().isHighSurrogate()) limited = limited.dropLast(1)
        limited = limited.trimEnd().trimEnd('.')
        return limited.ifBlank { fallback }
    }

    // ============================================================
    // 内部工具
    // ============================================================

    private fun isOne(digits: String): Boolean = digits.trimStart('0') == "1"

    private fun singleExtension(name: String): String? {
        val lower = name.lowercase()
        return SINGLE_EXTENSIONS.firstOrNull { lower.length > it.length + 1 && lower.endsWith("." + it) }
    }

    /** 把第 group 组的数字换成同样位数的 1（001 / 01 / 1），其余字符原样保留 */
    private fun replaceDigits(name: String, m: MatchResult, group: Int): String {
        val range = m.groups[group]?.range ?: return name
        val width = range.last - range.first + 1
        return name.substring(0, range.first) + "1".padStart(width, '0') + name.substring(range.last + 1)
    }

    /** 老式分卷 .r05 → .rar / .Z02 → .ZIP：按原文件那个字母的大小写来 */
    private fun sameCase(name: String, m: MatchResult, ext: String): String {
        val start = m.groups[2]?.range?.first ?: return ext
        val letter = name[start - 1]
        return if (letter.isUpperCase()) ext.uppercase() else ext
    }

    /** 同一套分卷的归组键（不区分大小写）。不是压缩包返回 null */
    private fun setKey(fileName: String): String? {
        val name = fileName.trim()
        NUMBERED.matchEntire(name)?.let {
            return "n|" + it.groupValues[1].lowercase() + "." + it.groupValues[2].lowercase()
        }
        PART_RAR.matchEntire(name)?.let { return "p|" + it.groupValues[1].lowercase() }
        OLD_RAR.matchEntire(name)?.let { return "r|" + it.groupValues[1].lowercase() }
        ZIP_SPLIT.matchEntire(name)?.let { return "z|" + it.groupValues[1].lowercase() }
        val ext = singleExtension(name) ?: return null
        val base = name.dropLast(ext.length + 1).lowercase()
        return when (ext) {
            "rar" -> "r|" + base   // 老式分卷的第一卷就是 .rar
            "zip" -> "z|" + base   // WinZip 分卷的入口就是 .zip
            else -> "s|" + name.lowercase()
        }
    }
}
