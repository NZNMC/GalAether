package com.galstruo.app.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * ONS 游戏「素材包是否完整」的启动前检查（1.7.5）。
 *
 * 背景：网上流传的一些 ONS 包只剩脚本（nscript.dat / 0.txt），真正的图片、声音在
 * arc.nsa 等素材包里，却被漏掉了。ONScripter 遇到这种包不报错，只会一直黑屏。
 * 这里在启动前先看一眼：脚本里提到的图片/声音，在散文件和所有 .nsa/.sar/.ns2 里能找到多少。
 * 找到的太少，就直接告诉用户「资源不完整」，而不是让他对着黑屏猜。
 *
 * 判定刻意保守：读不懂脚本、或者有读不懂的大素材包时，一律当作「完整」放行——
 * 宁可漏报，也不能把能玩的游戏拦住。
 */
object OnsAssetCheck {

    data class Report(
        /** 脚本里提到的不同素材文件数 */
        val referenced: Int,
        /** 其中在散文件 / 素材包里找到的数量 */
        val found: Int,
        /** 游戏文件夹里的素材包文件名（小写） */
        val archives: List<String>,
        /** 有没有读不懂、又比较大的素材包（有就不下「不完整」的结论） */
        val hasOpaqueArchive: Boolean,
        /** 举几个找不到的文件名，写日志用 */
        val missingSamples: List<String>,
    ) {
        val incomplete: Boolean
            get() = !hasOpaqueArchive &&
                referenced >= MIN_REFS &&
                found.toDouble() / referenced < MIN_FOUND_RATIO
    }

    /** 脚本里提到的素材少于这个数就不下结论（小 demo / 纯文字游戏） */
    const val MIN_REFS = 15

    /** 找到的比例低于这个才算「不完整」 */
    const val MIN_FOUND_RATIO = 0.25

    private const val OPAQUE_ARCHIVE_BYTES = 1L shl 20
    private const val MAX_SCRIPT_BYTES = 64L shl 20
    private const val MAX_HEADER_BYTES = 16L shl 20
    private const val MAX_WALK_FILES = 20_000
    private const val MAX_DEPTH = 4
    private val ISO: Charset = Charsets.ISO_8859_1

    private val MEDIA_EXTS = setOf(
        "bmp", "jpg", "jpeg", "png", "gif", "wav", "ogg", "mp3", "mid", "midi",
        "mpg", "mpeg", "avi", "wmv", "lsp", "spb", "nbz",
    )
    private val ARCHIVE_EXTS = setOf("nsa", "sar", "ns2")
    private val SKIP_DIRS = setOf("sav", "save", ".screenshotcache")

    /** 散文件名里有中文/日文时，脚本里是 GBK 或 Shift_JIS 字节，两种都试 */
    private val NAME_CHARSETS: List<Charset> = listOf("GBK", "Shift_JIS")
        .mapNotNull { runCatching { Charset.forName(it) }.getOrNull() }

    // ------------------------------------------------------------------
    // 入口
    // ------------------------------------------------------------------

    fun check(dir: File): Report {
        val archiveFiles = dir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in ARCHIVE_EXTS }
            .orEmpty()
        val archiveNames = archiveFiles.map { it.name.lowercase() }.sorted()
        val script = runCatching { readScript(dir) }.getOrNull()
            ?: return Report(0, 0, archiveNames, false, emptyList())

        val known = HashSet<String>()
        var opaque = false
        for (a in archiveFiles) {
            val names = archiveEntries(a)
            if (names == null) {
                if (a.length() >= OPAQUE_ARCHIVE_BYTES) opaque = true
            } else {
                known += names
            }
        }
        known += runCatching { looseMedia(dir) }.getOrDefault(emptySet())
        val knownStems = known.mapTo(HashSet()) { stemOf(it) }

        val refs = extractRefs(script)
        val missing = refs.filter { it !in known && stemOf(it) !in knownStems }
        return Report(
            referenced = refs.size,
            found = refs.size - missing.size,
            archives = archiveNames,
            hasOpaqueArchive = opaque,
            missingSamples = missing.take(5),
        )
    }

    /** 给用户看的大白话 */
    fun userMessage(r: Report): String {
        val hasMainPack = r.archives.any { it == "arc.nsa" || it == "arc.sar" || it.endsWith(".ns2") }
        val pack = if (hasMainPack) "部分素材包" else "arc.nsa 等素材包"
        return "这个游戏的资源不完整：脚本里用到的 ${r.referenced} 个图片 / 声音文件，只找到了 ${r.found} 个（缺少$pack）。\n" +
            "直接打开只会黑屏。请重新下载完整版，或者把缺的 .nsa 文件放进游戏文件夹再试。"
    }

    // ------------------------------------------------------------------
    // 脚本
    // ------------------------------------------------------------------

    /** nscript.dat（每字节 xor 0x84）优先，其次 0.txt~99.txt 按顺序拼起来；nt2/nt3 读不懂 → null */
    internal fun readScript(dir: File): String? {
        val files = dir.listFiles()?.filter { it.isFile } ?: return null
        files.firstOrNull { it.name.lowercase() == "nscript.dat" }?.let { f ->
            readCapped(f)?.let { return decodeNscript(it) }
        }
        val txt = files.filter { isNumberedTxt(it.name) }
            .sortedBy { it.name.lowercase().removeSuffix(".txt").toIntOrNull() ?: 0 }
        if (txt.isEmpty()) return null
        val sb = StringBuilder()
        for (f in txt) readCapped(f)?.let { sb.append(String(it, ISO)).append('\n') }
        return sb.toString().ifBlank { null }
    }

    internal fun decodeNscript(bytes: ByteArray): String {
        val out = ByteArray(bytes.size)
        for (i in bytes.indices) out[i] = (bytes[i].toInt() xor 0x84).toByte()
        return String(out, ISO)
    }

    internal fun isNumberedTxt(name: String): Boolean {
        val n = name.lowercase()
        if (!n.endsWith(".txt")) return false
        val stem = n.removeSuffix(".txt")
        return stem.length in 1..2 && stem.all { it in '0'..'9' }
    }

    /** 一行一行找成对的引号，取出像素材文件名的那些（统一小写、/ 分隔） */
    internal fun extractRefs(script: String): Set<String> {
        val out = LinkedHashSet<String>()
        for (line in script.lineSequence()) {
            var i = 0
            while (true) {
                val a = line.indexOf('"', i)
                if (a < 0) break
                val b = line.indexOf('"', a + 1)
                if (b < 0) break
                val raw = line.substring(a + 1, b)
                if (raw.length <= 160) normalizeRef(raw)?.let { out += it }
                i = b + 1
            }
        }
        return out
    }

    /** ":a;bmp\\foo.bmp" → "bmp/foo.bmp"；不是素材 / 带变量的 → null */
    internal fun normalizeRef(raw: String): String? {
        var s = raw.substringAfterLast(';').trim()
        if (s.isEmpty() || s.contains('$') || s.contains('%')) return null
        s = s.replace('\\', '/').trimStart('/')
        if (s.startsWith("./")) s = s.substring(2)
        val ext = s.substringAfterLast('.', "").lowercase()
        if (ext !in MEDIA_EXTS) return null
        return lowerAscii(s)
    }

    // ------------------------------------------------------------------
    // 散文件
    // ------------------------------------------------------------------

    internal fun looseMedia(dir: File): Set<String> {
        val out = HashSet<String>()
        var seen = 0
        fun walk(d: File, prefix: String, depth: Int) {
            val kids = d.listFiles() ?: return
            for (k in kids) {
                if (++seen > MAX_WALK_FILES) return
                if (k.isDirectory) {
                    if (depth < MAX_DEPTH && k.name.lowercase() !in SKIP_DIRS) {
                        walk(k, prefix + k.name + "/", depth + 1)
                    }
                } else if (k.name.substringAfterLast('.', "").lowercase() in MEDIA_EXTS) {
                    out += nameKeys(prefix + k.name)
                }
            }
        }
        walk(dir, "", 0)
        return out
    }

    private fun nameKeys(rel: String): List<String> {
        if (rel.all { it.code < 128 }) return listOf(lowerAscii(rel))
        return NAME_CHARSETS.map { lowerAscii(String(rel.toByteArray(it), ISO)) }
    }

    // ------------------------------------------------------------------
    // 素材包目录（只读文件头里的文件名表，不解压）
    // ------------------------------------------------------------------

    /** 读不懂 → null */
    internal fun archiveEntries(f: File): List<String>? = runCatching {
        when (f.extension.lowercase()) {
            "nsa" -> parseSarLike(f, nsa = true)
            "sar" -> parseSarLike(f, nsa = false)
            "ns2" -> parseNs2(f)
            else -> null
        }
    }.getOrNull()

    /**
     * SAR：u16 文件数 + u32 数据起点（大端），每条：文件名\0 + 偏移 4 + 长度 4。
     * NSA：同上，每条多 1 字节压缩方式和 4 字节原始长度（共 13 字节）。
     */
    private fun parseSarLike(f: File, nsa: Boolean): List<String>? {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len < 6) return null
            val count = raf.readUnsignedShort()
            val dataOffset = raf.readInt().toLong() and 0xFFFFFFFFL
            if (count == 0 || dataOffset < 6 || dataOffset > len || dataOffset > MAX_HEADER_BYTES) return null
            val head = ByteArray((dataOffset - 6).toInt())
            raf.readFully(head)
            val tail = if (nsa) 13 else 8
            val names = ArrayList<String>(count)
            var p = 0
            repeat(count) {
                val z = indexOfZero(head, p)
                if (z < 0 || z + 1 + tail > head.size) return null
                names += normalizeEntry(String(head, p, z - p, ISO))
                p = z + 1 + tail
            }
            return names
        }
    }

    /** NS2：u32 头长度（小端），每条："文件名" + u32 大小，头以 'e' 结尾 */
    private fun parseNs2(f: File): List<String>? {
        RandomAccessFile(f, "r").use { raf ->
            val len = raf.length()
            if (len < 4) return null
            val b = ByteArray(4)
            raf.readFully(b)
            val off = (b[0].toLong() and 0xFF) or ((b[1].toLong() and 0xFF) shl 8) or
                ((b[2].toLong() and 0xFF) shl 16) or ((b[3].toLong() and 0xFF) shl 24)
            if (off < 4 || off > len || off > MAX_HEADER_BYTES) return null
            val head = ByteArray((off - 4).toInt())
            raf.readFully(head)
            val q = '"'.code.toByte()
            val names = ArrayList<String>()
            var p = 0
            while (p < head.size && head[p] == q) {
                var e = p + 1
                while (e < head.size && head[e] != q) e++
                if (e + 5 > head.size) break
                names += normalizeEntry(String(head, p + 1, e - p - 1, ISO))
                p = e + 5
            }
            return names.ifEmpty { null }
        }
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    private fun normalizeEntry(name: String): String =
        lowerAscii(name.replace('\\', '/').trimStart('/'))

    /** 只把 A-Z 变小写，其他字节原样保留（GBK/SJIS 字节不能乱动） */
    internal fun lowerAscii(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(if (c in 'A'..'Z') c + 32 else c)
        return sb.toString()
    }

    private fun stemOf(path: String): String =
        path.substringAfterLast('/').substringBeforeLast('.')

    private fun indexOfZero(b: ByteArray, from: Int): Int {
        var i = from
        while (i < b.size) {
            if (b[i].toInt() == 0) return i
            i++
        }
        return -1
    }

    private fun readCapped(f: File): ByteArray? =
        if (f.length() in 1..MAX_SCRIPT_BYTES) runCatching { f.readBytes() }.getOrNull() else null
}