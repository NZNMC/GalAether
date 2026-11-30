package com.galstruo.app.data.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * [ArchiveExtractor] 的单元测试。
 *
 * ## 为什么这些测试值得写
 *
 * 解压是**处理外部不可信数据**的入口 —— 用户从网上下载的压缩包
 * 可能是任意内容，包括恶意构造的路径穿越包。
 * 这类 bug 一旦漏出去，就是「解压即被写到系统任意目录」。
 *
 * 所以这里重点测三件事：
 * 1. **路径穿越必须被拦**（`../`、绝对路径、变形）
 * 2. 各格式真的能解出正确内容
 * 3. 不支持的格式给出**结构化**结果而不是崩溃
 *
 * 注意：这些是纯 JVM 测试，不碰 Android API。
 */
class ArchiveExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // ============================================================
    // 后缀识别
    // ============================================================

    @Test
    fun `识别常见压缩包后缀`() {
        listOf(
            "game.zip", "game.rar", "game.7z", "game.tar",
            "game.gz", "game.tgz", "game.bz2", "game.xz", "game.lzma",
            "game.tar.gz",
        ).forEach {
            assertTrue("应该认得 $it", looksLikeArchive(it))
        }
    }

    @Test
    fun `大小写不敏感`() {
        assertTrue(looksLikeArchive("GAME.ZIP"))
        assertTrue(looksLikeArchive("Game.RaR"))
        assertTrue(looksLikeArchive("GAME.7Z"))
    }

    @Test
    fun `非压缩包后缀不误判`() {
        listOf(
            "game.apk", "game.txt", "game.xp3", "game.iso",
            "game.7z.txt",   // 真实后缀是 txt
            "archive",       // 没有后缀
        ).forEach {
            assertFalse("不该认得 $it", looksLikeArchive(it))
        }
    }

    // ============================================================
    // ZIP 正常解压
    // ============================================================

    @Test
    fun `zip 解出文件且在目标目录内`() {
        val zip = tmp.newFile("test.zip")
        makeZip(zip, mapOf("data.xp3" to "hello xp3", "startup.tjs" to "tjs"))

        val out = tmp.newFolder("out")
        val result = extractArchive(zip, out)

        assertTrue("应成功，实际：$result", result is ExtractResult.Ok)
        result as ExtractResult.Ok
        assertEquals(2, result.files)

        assertEquals("hello xp3", File(out, "data.xp3").readText())
        assertEquals("tjs", File(out, "startup.tjs").readText())
    }

    @Test
    fun `zip 支持子目录`() {
        val zip = tmp.newFile("sub.zip")
        makeZip(zip, mapOf("game/data.xp3" to "nested"))

        val out = tmp.newFolder("out2")
        val result = extractArchive(zip, out)

        assertTrue(result is ExtractResult.Ok)
        assertEquals("nested", File(out, "game/data.xp3").readText())
    }

    // ============================================================
    // 路径穿越防护（最重要）
    // ============================================================

    @Test
    fun `拒绝上跳穿越`() {
        val zip = tmp.newFile("evil.zip")
        makeZip(
            zip,
            mapOf(
                "good.txt" to "ok",
                "../../evil.txt" to "pwned",
            )
        )

        val out = tmp.newFolder("safe")
        val result = extractArchive(zip, out)

        assertTrue(result is ExtractResult.Ok)
        // 正常文件解出来了
        assertTrue(File(out, "good.txt").exists())
        // 穿越文件没被写到上级目录
        val escaped = File(out.parentFile, "evil.txt")
        assertFalse("路径穿越没被拦住！写到了 ${escaped.absolutePath}", escaped.exists())
        // 也不该以别的形式散落在临时根目录
        val alsoEscaped = File(tmp.root, "evil.txt")
        assertFalse("路径穿越没被拦住！", alsoEscaped.exists())
    }

    @Test
    fun `拒绝深层穿越`() {
        val zip = tmp.newFile("evil2.zip")
        makeZip(zip, mapOf("a/../../b.txt" to "pwned"))

        val out = tmp.newFolder("safe2")
        extractArchive(zip, out)

        assertFalse(File(out.parentFile, "b.txt").exists())
        assertFalse(File(tmp.root, "b.txt").exists())
    }

    @Test
    fun `拒绝绝对路径条目`() {
        val zip = tmp.newFile("evil3.zip")
        makeZip(zip, mapOf("/tmp/absolute.txt" to "pwned"))

        val out = tmp.newFolder("safe3")
        extractArchive(zip, out)

        // trimStart('/') 之后会变成 out/tmp/absolute.txt —— 仍在 out 内，可接受
        // 关键是**没有**写到系统 /tmp
        assertFalse(File("/tmp/absolute.txt").exists())
    }

    // ============================================================
    // 格式嗅探：后缀骗人
    // ============================================================

    @Test
    fun `后缀是 rar 但内容是 zip 也能解`() {
        // 网盘防和谐常干的事：把 .zip 改成 .rar
        val fake = tmp.newFile("disguised.rar")
        makeZip(fake, mapOf("data.xp3" to "content"))

        val out = tmp.newFolder("out3")
        val result = extractArchive(fake, out)

        assertTrue("按文件头应该认出是 ZIP，实际：$result", result is ExtractResult.Ok)
        assertEquals("content", File(out, "data.xp3").readText())
    }

    @Test
    fun `后缀是 zip 但内容是文本 报未知格式`() {
        val fake = tmp.newFile("notarchive.zip")
        fake.writeText("this is just text, not an archive at all")

        val out = tmp.newFolder("out4")
        val result = extractArchive(fake, out)

        // 读不到 magic，退回后缀猜 → ZIP，然后解压失败
        // 两种结果都可接受，但不能崩
        assertTrue(
            "不该抛异常，应返回结构化结果",
            result is ExtractResult.Ok ||
                result is ExtractResult.Failed ||
                result is ExtractResult.UnknownFormat
        )
    }

    // ============================================================
    // RAR5 明确不支持
    // ============================================================

    @Test
    fun `RAR5 给出明确提示而不是异常`() {
        // 手工构造 RAR5 文件头：Rar!\x1A\x07\x01\x00
        val rar5 = tmp.newFile("new.rar")
        FileOutputStream(rar5).use { out ->
            out.write(
                byteArrayOf(
                    0x52, 0x61, 0x72, 0x21,           // "Rar!"
                    0x1A, 0x07,                       // magic
                    0x01, 0x00,                       // RAR5 标记
                )
            )
            // 补一些假数据
            out.write(ByteArray(100))
        }

        val out = tmp.newFolder("out5")
        val result = extractArchive(rar5, out)

        assertTrue("RAR5 应该返回 Unsupported，实际：$result", result is ExtractResult.Unsupported)
        result as ExtractResult.Unsupported
        assertEquals("RAR 5.x", result.format)
        assertTrue("提示里应该告诉用户怎么办", result.hint.contains("手动解压"))
    }

    // ============================================================
    // TAR / GZIP
    // ============================================================

    @Test
    fun `tar 解压`() {
        val tar = tmp.newFile("test.tar")
        makeTar(tar, mapOf("data.xp3" to "from tar"))

        val out = tmp.newFolder("out6")
        val result = extractArchive(tar, out)

        assertTrue("tar 应成功，实际：$result", result is ExtractResult.Ok)
        assertEquals("from tar", File(out, "data.xp3").readText())
    }

    @Test
    fun `gzip 单文件解压`() {
        val gz = tmp.newFile("data.xp3.gz")
        java.util.zip.GZIPOutputStream(FileOutputStream(gz)).use { out ->
            out.write("gzipped payload".toByteArray())
        }

        val out = tmp.newFolder("out7")
        val result = extractArchive(gz, out)

        assertTrue("gzip 应成功，实际：$result", result is ExtractResult.Ok)
        val extracted = File(out, "data.xp3")
        assertTrue("应解出 data.xp3（去掉 .gz 后缀）", extracted.exists())
        assertEquals("gzipped payload", extracted.readText())
    }

    @Test
    fun `tar_gz 递归解出 tar 内容`() {
        // 先造 tar，再 gzip
        val tar = tmp.newFile("inner.tar")
        makeTar(tar, mapOf("scene.pck" to "siglus data"))

        val tgz = tmp.newFile("bundle.tar.gz")
        java.util.zip.GZIPOutputStream(FileOutputStream(tgz)).use { out ->
            tar.inputStream().use { it.copyTo(out) }
        }

        val out = tmp.newFolder("out8")
        val result = extractArchive(tgz, out)

        assertTrue("tar.gz 应成功，实际：$result", result is ExtractResult.Ok)
        assertEquals("siglus data", File(out, "scene.pck").readText())
    }

    // ============================================================
    // BZIP2 / XZ
    // ============================================================

    @Test
    fun `bzip2 解压`() {
        val bz2 = tmp.newFile("data.txt.bz2")
        FileOutputStream(bz2).use { fos ->
            org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream(fos).use { out ->
                out.write("bzip2 content".toByteArray())
            }
        }

        val out = tmp.newFolder("out9")
        val result = extractArchive(bz2, out)

        assertTrue("bzip2 应成功，实际：$result", result is ExtractResult.Ok)
        assertEquals("bzip2 content", File(out, "data.txt").readText())
    }

    @Test
    fun `xz 解压`() {
        val xz = tmp.newFile("data.txt.xz")
        // XZOutputStream 必须显式给 FilterOptions —— 没有单参数的便利构造
        FileOutputStream(xz).use { fos ->
            org.tukaani.xz.XZOutputStream(fos, org.tukaani.xz.LZMA2Options()).use { out ->
                out.write("xz content".toByteArray())
            }
        }

        val out = tmp.newFolder("out10")
        val result = extractArchive(xz, out)

        assertTrue("xz 应成功，实际：$result", result is ExtractResult.Ok)
        assertEquals("xz content", File(out, "data.txt").readText())
    }

    // ============================================================
    // 边界
    // ============================================================

    @Test
    fun `不存在的文件返回 Failed 而不是抛异常`() {
        val ghost = File(tmp.root, "nope.zip")
        val out = tmp.newFolder("out11")
        val result = extractArchive(ghost, out)

        assertTrue(result is ExtractResult.Failed)
    }

    @Test
    fun `目标目录不存在时自动创建`() {
        val zip = tmp.newFile("auto.zip")
        makeZip(zip, mapOf("a.txt" to "x"))

        val out = File(tmp.root, "deep/nested/dir")
        assertFalse("前提：目录还不存在", out.exists())

        val result = extractArchive(zip, out)
        assertTrue(result is ExtractResult.Ok)
        assertTrue(out.isDirectory)
    }

    // ============================================================
    // 辅助
    // ============================================================

    private fun makeZip(target: File, entries: Map<String, String>) {
        ZipOutputStream(FileOutputStream(target)).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun makeTar(target: File, entries: Map<String, String>) {
        org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(
            FileOutputStream(target)
        ).use { tar ->
            entries.forEach { (name, content) ->
                val bytes = content.toByteArray()
                val entry = org.apache.commons.compress.archivers.tar.TarArchiveEntry(name)
                entry.size = bytes.size.toLong()
                tar.putArchiveEntry(entry)
                tar.write(bytes)
                tar.closeArchiveEntry()
            }
        }
    }
}
