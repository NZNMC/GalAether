package com.core.rpgmaker

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipCartridgeTest {
    @get:Rule val folder = TemporaryFolder()

    private fun zip(name: String, items: Map<String, ByteArray>) = folder.newFile(name).also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            for ((path, data) in items) {
                out.putNextEntry(ZipEntry(path))
                out.write(data)
                out.closeEntry()
            }
        }
    }

    private fun game(root: String, mz: Boolean = false) = mapOf(
        root + "index.html" to "<html><head></head><body></body></html>".toByteArray(),
        root + (if (mz) "js/rmmz_core.js" else "js/rpg_core.js") to "original".toByteArray(),
        root + "data/System.json" to "{}".toByteArray(),
        root + "data/Actors.json" to "原文".toByteArray()
    )

    @Test fun independentlyMountGamesAndRemovePatchWithoutChangingSaves() {
        val base = zip("original.zip", game("甲/www/") + game("乙/", true))
        val snapshot = base.readBytes()
        val games = ZipCartridge.inspect(base.inputStream())
        val mv = games.single { !it.mz }
        val mz = games.single { it.mz }
        assertNotEquals(mv.id, mz.id)
        val translation = zip("translated.zip", mapOf(
            "汉化/www/data/Actors.json" to "译文".toByteArray(),
            "汉化/www/js/rpg_core.js" to "unwanted".toByteArray(),
            "汉化/www/data/Missing.json" to "new".toByteArray()
        ))
        val saves = folder.newFolder(mv.saveKey(null))
        ZipCartridge.mount(base.inputStream(), mv.id).use { archive ->
            assertTrue(RpgMakerFsBridge(saves, saves, archive).writeText("progress.txt", "slot 1"))
        }
        ZipCartridge.mount(base.inputStream(), mv.id) { translation.inputStream() }.use { archive ->
            assertEquals(1, archive.patchCount)
            assertNotNull(archive.patchId)
            val patched = folder.newFolder(mv.saveKey(archive.patchId))
            val fs = RpgMakerFsBridge(patched, patched, archive)
            assertNull(fs.readText("progress.txt"))
            assertTrue(fs.readdir(".").contains("index.html"))
            assertEquals("译文", fs.readText("data/actors.json"))
            assertEquals("original", fs.readText("js/rpg_core.js"))
            assertFalse(fs.exists("data/Missing.json"))
            assertFalse(fs.exists("../乙/index.html"))
            assertNull(archive.read("乙/index.html"))
            assertTrue(fs.writeText("progress.txt", "patch save"))
        }
        val renamed = File(folder.root, "renamed.zip")
        assertTrue(base.renameTo(renamed))
        assertArrayEquals(snapshot, renamed.readBytes())
        ZipCartridge.mount(renamed.inputStream(), mv.id) { translation.inputStream() }.use { archive ->
            val patched = File(folder.root, mv.saveKey(archive.patchId))
            assertEquals("patch save", RpgMakerFsBridge(patched, patched, archive).readText("progress.txt"))
        }
        ZipCartridge.mount(renamed.inputStream(), mv.id).use { archive ->
            val fs = RpgMakerFsBridge(saves, saves, archive)
            assertEquals("原文", fs.readText("data/Actors.json"))
            assertEquals("slot 1", fs.readText("progress.txt"))
        }
        ZipCartridge.mount(renamed.inputStream(), mz.id).use { archive ->
            val other = folder.newFolder(mz.id)
            assertNull(RpgMakerFsBridge(other, other, archive).readText("progress.txt"))
            assertTrue(archive.has("js/rmmz_core.js"))
        }
        assertFalse(File(saves, "data").exists())
    }

    @Test fun realServerInjectsLargeScriptsAndServesConcurrentMediaRanges() {
        val track = ByteArray(700_000) { (it * 13 + it / 1000).toByte() }
        val source = zip("media.zip", game("") + mapOf(
            "audio/bgm/test.ogg" to track, "audio/se/tap.m4a" to track.copyOf(160),
            "js/large.js" to ByteArray(310_000) { 32 }
        ))
        val id = ZipCartridge.inspect(source.inputStream()).single().id
        val root = folder.newFolder()
        ZipCartridge.mount(source.inputStream(), id).use { archive ->
            val server = RpgMakerLocalHttpServer(root, archive, ByteArray(0),
                scriptAppends = mapOf("js/large.js" to "hookLoaded()".toByteArray()), earlyHtml = "<!-- early -->")
            val pool = Executors.newFixedThreadPool(3)
            try {
                server.start()
                fun request(path: String) = (URL("http://127.0.0.1:${server.port}/$path").openConnection() as HttpURLConnection).apply {
                    readTimeout = 5000
                    connectTimeout = 5000
                    setRequestProperty("Connection", "close")
                }
                val home = request("index.html")
                assertTrue(home.inputStream.use { it.readBytes().decodeToString().contains("<!-- early -->") })
                val cookie = home.getHeaderField("Set-Cookie").substringBefore(';')
                val js = request("js/large.js")
                js.setRequestProperty("Cookie", cookie)
                assertTrue(js.inputStream.use { it.readBytes().decodeToString().contains("hookLoaded()") })
                val tap = request("audio/se/tap.ogg")
                tap.setRequestProperty("Cookie", cookie)
                assertEquals("audio/mp4", tap.contentType)
                assertArrayEquals(track.copyOf(160), tap.inputStream.use { it.readBytes() })
                val offsets = listOf(0, 503_216, 623_455, 99_887, 300_009)
                val requests = offsets.map { start ->
                    pool.submit<ByteArray> {
                        val connection = request(if (start == 0) "audio/bgm/test.ogg" else "audio/bgm/test.m4a")
                        connection.setRequestProperty("Cookie", cookie)
                        connection.setRequestProperty("Range", "bytes=$start-${start + 4095}")
                        assertEquals(206, connection.responseCode)
                        assertEquals("audio/ogg", connection.contentType)
                        connection.inputStream.use { it.readBytes() }
                    }
                }
                offsets.zip(requests).forEach { (start, response) ->
                    assertArrayEquals(track.copyOfRange(start, start + 4096), response.get())
                }
                assertTrue(root.listFiles().orEmpty().isEmpty())
            } finally {
                pool.shutdownNow()
                server.stop()
            }
        }
    }

    @Test fun webAndNativeCanCoexistAndOnlyOneGameIsPrepared() {
        val base = zip("collection.zip", mapOf(
            "Tyrano/Game.exe" to byteArrayOf(1), "Tyrano/www/INDEX.HTML" to "web".toByteArray(),
            "Tyrano/www/tyrano/tyrano.js" to byteArrayOf(1), "VN/index.html" to byteArrayOf(1),
            "VN/globalData.vndata" to byteArrayOf(1), "Other/index.html" to "html".toByteArray(),
            "Other/Game.exe" to byteArrayOf(1),
            "KR/Game.exe" to byteArrayOf(1), "KR/data.xp3" to ByteArray(180_000) { it.toByte() },
            "KR/data/Actors.json" to "original".toByteArray(), "tools/setup.exe" to byteArrayOf(1)
        ))
        val games = ZipCartridge.inspect(base.inputStream())
        assertEquals(setOf(ZipCartridge.Kind.TYRANO, ZipCartridge.Kind.VN, ZipCartridge.Kind.WEB, ZipCartridge.Kind.LOCAL),
            games.map { it.kind }.toSet())
        ZipCartridge.mount(base.inputStream(), games.single { it.kind == ZipCartridge.Kind.TYRANO }.id).use {
            assertEquals("web", it.read("index.html")!!.decodeToString())
            assertNull(it.read("Game.exe"))
        }
        val parent = folder.newFolder()
        val id = games.single { it.kind == ZipCartridge.Kind.LOCAL }.id
        ZipCartridge.mount(base.inputStream(), id).use { cart ->
            assertThrows(InterruptedException::class.java) { cart.prepareLocal(parent) { throw InterruptedException() } }
            assertTrue(parent.listFiles().orEmpty().isEmpty())
            val ready = cart.prepareLocal(parent) {}
            assertEquals(180_000L, File(ready,"data.xp3").length())
            assertFalse(File(ready, "Tyrano").exists())
            File(ready, "slot1").writeText("saved")
            assertEquals("saved", File(cart.prepareLocal(parent) { fail() }, "slot1").readText())
        }
        val patch = zip("layer.zip", mapOf("data/Actors.json" to "replacement".toByteArray(), "Game.exe" to byteArrayOf(9)))
        ZipCartridge.mount(base.inputStream(), id) { patch.inputStream() }.use { cart ->
            val ready = cart.prepareLocal(parent) {}
            assertEquals("replacement", File(ready, "data/Actors.json").readText())
            assertArrayEquals(byteArrayOf(1), File(ready, "Game.exe").readBytes())
            assertFalse(File(ready,"slot1").exists())
        }
    }

    @Test fun rejectAmbiguousOrChangedGameAndUnsafePaths() {
        val ordinary = game("")
        val id = ZipCartridge.inspect(zip("one.zip", ordinary).inputStream()).single().id
        val changed = zip("two.zip", ordinary + ("data/System.json" to "version 2".toByteArray()))
        assertThrows(IllegalArgumentException::class.java) { ZipCartridge.mount(changed.inputStream(), id) }
        listOf(ordinary + game("nested/"), ordinary + ("../outside" to byteArrayOf()),
            mapOf("game.exe" to byteArrayOf())).forEachIndexed { n, content ->
            val input = zip("invalid$n.zip", content).inputStream()
            assertThrows(IllegalArgumentException::class.java) { ZipCartridge.inspect(input) }
            assertFalse(input.channel.isOpen)
        }
        val patch = zip("ambiguous.zip", mapOf("a/data/System.json" to byteArrayOf(), "b/data/System.json" to byteArrayOf()))
        val current = ZipCartridge.inspect(changed.inputStream()).single()
        assertThrows(IllegalArgumentException::class.java) {
            ZipCartridge.mount(changed.inputStream(), current.id) { patch.inputStream() }
        }
    }
}
