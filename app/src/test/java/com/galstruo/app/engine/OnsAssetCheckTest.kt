package com.galstruo.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipFile

/**
 * 1.7.5 ONS「素材包不完整」启动前检查（[OnsAssetCheck]）：
 * - 只剩脚本、缺 arc.nsa → 判为不完整（女装山脉那种包）
 * - 素材在散文件 / .nsa / .ns2 里都能找到 → 完整
 * - 读不懂的大素材包、素材引用太少 → 不下结论（放行）
 */
class OnsAssetCheckTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val iso = Charsets.ISO_8859_1
    private val gbk: Charset = Charset.forName("GBK")

    private fun refs(n: Int) = (1..n).map { "bmp/bg$it.bmp" }

    private fun script(refs: List<String>): String = buildString {
        append("*define\ngame\n*start\n")
        refs.forEachIndexed { i, r ->
            append("bg ").append('"').append(r.replace('/', '\\')).append('"').append(',').append(i % 10).append('\n')
        }
        append("lsp 1,").append('"').append(":a;sys/cursor.bmp").append('"').append(",0,0\n")
        append("mov %0,1\nend\n")
    }

    private fun writeNscriptBytes(dir: File, bytes: ByteArray) {
        val b = bytes.copyOf()
        for (i in b.indices) b[i] = (b[i].toInt() xor 0x84).toByte()
        File(dir, "nscript.dat").writeBytes(b)
    }

    private fun writeNscript(dir: File, text: String) = writeNscriptBytes(dir, text.toByteArray(iso))

    private fun writeNsa(f: File, entries: List<String>) {
        val head = ByteArrayOutputStream()
        for (e in entries) {
            head.write(e.toByteArray(iso))
            head.write(0)
            head.write(ByteArray(13))
        }
        val h = head.toByteArray()
        val off = 6 + h.size
        val out = ByteArrayOutputStream()
        out.write((entries.size shr 8) and 0xFF)
        out.write(entries.size and 0xFF)
        out.write((off ushr 24) and 0xFF)
        out.write((off shr 16) and 0xFF)
        out.write((off shr 8) and 0xFF)
        out.write(off and 0xFF)
        out.write(h)
        f.writeBytes(out.toByteArray())
    }

    private fun writeNs2(f: File, entries: List<String>) {
        val head = ByteArrayOutputStream()
        for (e in entries) {
            head.write('"'.code)
            head.write(e.toByteArray(iso))
            head.write('"'.code)
            head.write(ByteArray(4))
        }
        head.write('e'.code)
        val h = head.toByteArray()
        val off = 4 + h.size
        val out = ByteArrayOutputStream()
        out.write(off and 0xFF)
        out.write((off shr 8) and 0xFF)
        out.write((off shr 16) and 0xFF)
        out.write((off ushr 24) and 0xFF)
        out.write(h)
        f.writeBytes(out.toByteArray())
    }

    private fun backslashed(list: List<String>) = list.map { it.replace('/', '\\') }

    @Test
    fun scriptOnly_noArchives_isIncomplete() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        val r = OnsAssetCheck.check(dir)
        assertEquals(31, r.referenced)
        assertEquals(0, r.found)
        assertTrue(r.incomplete)
        val msg = OnsAssetCheck.userMessage(r)
        assertTrue(msg, msg.contains("资源不完整"))
        assertTrue(msg, msg.contains("arc.nsa"))
        assertFalse(msg, msg.contains("**"))
    }

    @Test
    fun cursorOnlyArchive_likeRealSample_isIncomplete() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        writeNsa(File(dir, "arc1.nsa"), listOf("sys\\cursor.bmp"))
        val r = OnsAssetCheck.check(dir)
        assertEquals(listOf("arc1.nsa"), r.archives)
        assertEquals(1, r.found)
        assertTrue(r.incomplete)
        assertTrue(OnsAssetCheck.userMessage(r).contains("arc.nsa"))
    }

    @Test
    fun everythingInNsa_isComplete() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        writeNsa(File(dir, "arc.nsa"), backslashed(refs(30)) + "sys\\cursor.bmp")
        val r = OnsAssetCheck.check(dir)
        assertEquals(31, r.found)
        assertFalse(r.incomplete)
    }

    @Test
    fun everythingInNs2_isComplete() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        writeNs2(File(dir, "00.ns2"), backslashed(refs(30)))
        val r = OnsAssetCheck.check(dir)
        assertEquals(30, r.found)
        assertFalse(r.incomplete)
    }

    @Test
    fun looseFiles_anyCase_isComplete() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        for (ref in refs(30)) {
            val f = File(dir, ref.replace(".bmp", ".BMP").replace("bmp/", "BMP/"))
            f.parentFile?.mkdirs()
            f.writeBytes(byteArrayOf(1))
        }
        val r = OnsAssetCheck.check(dir)
        assertTrue(r.toString(), r.found >= 30)
        assertFalse(r.incomplete)
    }

    @Test
    fun sameNameDifferentExtension_countsAsFound() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        File(dir, "bmp").mkdirs()
        for (i in 1..30) File(dir, "bmp/bg$i.png").writeBytes(byteArrayOf(1))
        assertFalse(OnsAssetCheck.check(dir).incomplete)
    }

    @Test
    fun chineseLooseName_matchesGbkScript() {
        val dir = tmp.newFolder("game")
        val names = (1..20).map { "bmp/背景$it.bmp" }
        writeNscriptBytes(dir, script(names).toByteArray(gbk))
        File(dir, "bmp").mkdirs()
        for (n in names) File(dir, n).writeBytes(byteArrayOf(1))
        val r = OnsAssetCheck.check(dir)
        assertTrue(r.toString(), r.found >= 20)
        assertFalse(r.incomplete)
    }

    @Test
    fun unreadableBigArchive_givesBenefitOfDoubt() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(30)))
        File(dir, "arc.nsa").writeBytes(ByteArray((1 shl 20) + 10))
        val r = OnsAssetCheck.check(dir)
        assertTrue(r.hasOpaqueArchive)
        assertFalse(r.incomplete)
    }

    @Test
    fun fewReferences_notJudged() {
        val dir = tmp.newFolder("game")
        writeNscript(dir, script(refs(5)))
        val r = OnsAssetCheck.check(dir)
        assertTrue(r.referenced < OnsAssetCheck.MIN_REFS)
        assertFalse(r.incomplete)
    }

    @Test
    fun noScript_notJudged() {
        val dir = tmp.newFolder("game")
        File(dir, "arc.nsa").writeBytes(byteArrayOf(1, 2, 3))
        val r = OnsAssetCheck.check(dir)
        assertEquals(0, r.referenced)
        assertFalse(r.incomplete)
    }

    @Test
    fun numberedTxtScript_isRead() {
        val dir = tmp.newFolder("game")
        File(dir, "0.txt").writeBytes(script(refs(30)).toByteArray(iso))
        val r = OnsAssetCheck.check(dir)
        assertEquals(31, r.referenced)
        assertTrue(r.incomplete)
    }

    @Test
    fun isNumberedTxt_rules() {
        assertTrue(OnsAssetCheck.isNumberedTxt("0.txt"))
        assertTrue(OnsAssetCheck.isNumberedTxt("00.TXT"))
        assertTrue(OnsAssetCheck.isNumberedTxt("99.txt"))
        assertFalse(OnsAssetCheck.isNumberedTxt("100.txt"))
        assertFalse(OnsAssetCheck.isNumberedTxt("readme.txt"))
        assertFalse(OnsAssetCheck.isNumberedTxt("0.dat"))
    }

    @Test
    fun normalizeRef_rules() {
        assertEquals("bmp/foo.bmp", OnsAssetCheck.normalizeRef(":a;bmp\\Foo.BMP"))
        assertEquals("bgm/01.ogg", OnsAssetCheck.normalizeRef("./bgm/01.ogg"))
        assertEquals("se/a.wav", OnsAssetCheck.normalizeRef("\\se\\a.wav"))
        assertNull(OnsAssetCheck.normalizeRef("foo.txt"))
        assertNull(OnsAssetCheck.normalizeRef("\$var.bmp"))
        assertNull(OnsAssetCheck.normalizeRef("%0.bmp"))
        assertNull(OnsAssetCheck.normalizeRef("hello world"))
        assertNull(OnsAssetCheck.normalizeRef(""))
    }

    @Test
    fun lowerAscii_keepsNonAscii() {
        assertEquals("abc\u00C4", OnsAssetCheck.lowerAscii("ABC\u00C4"))
    }

    /** 用户给的真实样本（只在这台电脑上有，别处自动跳过） */
    @Test
    fun realSample_nvzhuangShanmai_isIncomplete() {
        val zip = File("C:/Users/Administrator/Downloads/【ons】女装山脉(1).zip")
        assumeTrue(zip.isFile)
        val out = tmp.newFolder("real")
        ZipFile(zip, gbk).use { z ->
            for (e in z.entries().asSequence()) {
                val f = File(out, e.name)
                if (e.isDirectory) {
                    f.mkdirs()
                    continue
                }
                f.parentFile?.mkdirs()
                z.getInputStream(e).use { ins -> f.outputStream().use { ins.copyTo(it) } }
            }
        }
        val dir = out.walkTopDown().first { File(it, "nscript.dat").isFile }
        val r = OnsAssetCheck.check(dir)
        println("REAL_SAMPLE $r")
        println("REAL_MSG " + OnsAssetCheck.userMessage(r))
        assertTrue(r.toString(), r.incomplete)
    }
}