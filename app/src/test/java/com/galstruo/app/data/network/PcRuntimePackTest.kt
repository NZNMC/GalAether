package com.galstruo.app.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * PC 运行包清单解析与安全校验（PcRuntimePack）。
 *
 * 清单来自网络：路径、文件名、大小、校验值任何一项不合法都要整份拒绝；
 * 随测试附带的真实清单必须能解析，且与代码里固定的 INDEX_SHA256 一致。
 */
class PcRuntimePackTest {
    private val sha = "a".repeat(64)

    private fun file(rel: String, asset: String = rel.replace('/', '_'), bytes: Long = 10L, sha256: String = sha) =
        """{"rel":"$rel","asset":"$asset","bytes":$bytes,"sha256":"$sha256"}"""

    private fun index(vararg files: String, tag: String = PcRuntimePack.TAG, format: Int = 1) =
        """{"format":$format,"packVersion":1,"tag":"$tag","files":[${files.joinToString(",")}]}"""

    private fun assertRejected(text: String) {
        try {
            PcRuntimePack.parseIndex(text)
            fail("should reject: $text")
        } catch (expected: IOException) {
        }
    }

    @Test
    fun parsesValidIndex() {
        val upper = "AB".repeat(32)
        val idx = PcRuntimePack.parseIndex(index(file("box64/a.tzst", bytes = 5L), file("b.json", bytes = 7L, sha256 = upper)))
        assertEquals(PcRuntimePack.TAG, idx.tag)
        assertEquals(1, idx.packVersion)
        assertEquals(2, idx.files.size)
        assertEquals(12L, idx.totalBytes)
        assertEquals("box64_a.tzst", idx.files[0].asset)
        assertEquals(upper.lowercase(), idx.files[1].sha256)
    }

    @Test
    fun rejectsBadHeader() {
        assertRejected(index(file("a"), format = 2))
        assertRejected(index(file("a"), tag = "pc-runtime-0"))
        assertRejected(index())
        assertRejected("""{"format":1,"tag":"${PcRuntimePack.TAG}"}""")
        assertRejected("""{"tag":"${PcRuntimePack.TAG}","files":[${file("a")}]}""")
    }

    @Test
    fun rejectsBadEntries() {
        assertRejected(index(file("../etc/passwd", asset = "x")))
        assertRejected(index(file("/abs", asset = "x")))
        assertRejected(index(file("a", asset = "a/b")))
        assertRejected(index(file("a", asset = "")))
        assertRejected(index(file("a", bytes = 0L)))
        assertRejected(index(file("a", bytes = -1L)))
        assertRejected(index(file("a", sha256 = "a".repeat(63))))
        assertRejected(index(file("a", sha256 = "g".repeat(64))))
        assertRejected(index(file("a"), file("a")))
        assertRejected(index(file(".pack_ready", asset = "x")))
    }

    @Test
    fun safeNames() {
        assertTrue(PcRuntimePack.isSafeName("box64-0.4.4.tzst"))
        assertTrue(PcRuntimePack.isSafeName("a_b+c"))
        assertTrue(PcRuntimePack.isSafeName("x".repeat(200)))
        assertFalse(PcRuntimePack.isSafeName(""))
        assertFalse(PcRuntimePack.isSafeName("."))
        assertFalse(PcRuntimePack.isSafeName(".."))
        assertFalse(PcRuntimePack.isSafeName("x".repeat(201)))
        for (bad in listOf("a/b", "a\\b", "a b", "a:b", "\u4e2d\u6587", "a\u0000b")) {
            assertFalse(bad, PcRuntimePack.isSafeName(bad))
        }
    }

    @Test
    fun safeRelPaths() {
        assertTrue(PcRuntimePack.isSafeRel("box64/box64-0.4.4.tzst"))
        assertTrue(PcRuntimePack.isSafeRel("a/b/c.json"))
        assertTrue(PcRuntimePack.isSafeRel("a/".repeat(199) + "bb"))
        val bad = listOf(
            "", "/a", "a/", "a//b", "a/../b", "./a", "a\\b",
            ".pack_ready", "x/.pack_ready", "x/y.part", "y.tmp", "y.etag",
            "a/".repeat(200) + "b"
        )
        for (rel in bad) assertFalse(rel, PcRuntimePack.isSafeRel(rel))
    }

    @Test
    fun sha256Hex() {
        assertTrue(PcRuntimePack.isSha256Hex(sha))
        assertFalse(PcRuntimePack.isSha256Hex("A".repeat(64)))
        assertFalse(PcRuntimePack.isSha256Hex("a".repeat(65)))
        assertTrue(PcRuntimePack.isSha256Hex(PcRuntimePack.INDEX_SHA256))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", PcRuntimePack.sha256Hex(ByteArray(0)))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", PcRuntimePack.sha256Hex("abc".toByteArray()))
    }

    @Test
    fun sha256OfFileMatchesBytes() {
        val data = ByteArray(600 * 1024) { (it * 31 + 7).toByte() }
        val f = File.createTempFile("pcpack", ".bin")
        try {
            f.writeBytes(data)
            assertEquals(PcRuntimePack.sha256Hex(data), PcRuntimePack.sha256Of(f))
        } finally {
            f.delete()
        }
    }

    @Test
    fun candidateUrlsUseAllMirrors() {
        val urls = PcRuntimePack.candidateUrls("index.json")
        assertEquals(PcRuntimePack.MIRRORS.size, urls.size)
        assertEquals(urls.size, urls.toSet().size)
        assertEquals("https://github.com/NZNMC/GalAether/releases/download/${PcRuntimePack.TAG}/index.json", urls[0])
        for (u in urls) {
            assertTrue(u, u.startsWith("https://"))
            assertTrue(u, u.endsWith("/releases/download/${PcRuntimePack.TAG}/index.json"))
        }
    }

    @Test
    fun bundledReleaseIndexIsValid() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("pc_runtime_index.json")!!.use { it.readBytes() }
        assertEquals(PcRuntimePack.INDEX_SHA256, PcRuntimePack.sha256Hex(bytes))
        val idx = PcRuntimePack.parseIndex(String(bytes, Charsets.UTF_8))
        assertEquals(60, idx.files.size)
        assertEquals(120_698_592L, idx.totalBytes)
        for (e in idx.files) assertEquals(e.rel.replace("/", "__"), e.asset)
    }

    @Test
    fun badMirrorCannotDiscardResumeData() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        val part = java.io.File.createTempFile("gal-pack", ".part")
        try {
            part.writeText("abcd")
            server.createContext("/") { req ->
                val correct = req.requestHeaders.getFirst("Range") == "bytes=4-" && req.requestURI.path == "/good"
                req.responseHeaders.add("Content-Range", if (correct) "bytes 4-7/8" else "bytes 0-3/8")
                req.sendResponseHeaders(206, 4)
                req.responseBody.use { it.write("efgh".toByteArray()) }
            }
            server.start()
            val url = "http://127.0.0.1:${server.address.port}"
            kotlinx.coroutines.runBlocking {
                val result = runCatching { PcRuntimePack.fetchToPart("$url/bad", part, 8L) {} }
                assertTrue(result.isFailure)
                assertEquals("abcd", part.readText())
                PcRuntimePack.fetchToPart("$url/good", part, 8L) {}
            }
            assertEquals("abcdefgh", part.readText())
        } finally {
            server.stop(0)
            part.delete()
        }
    }
}
