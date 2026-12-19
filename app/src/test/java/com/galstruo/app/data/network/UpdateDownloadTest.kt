package com.galstruo.app.data.network

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UpdateDownloadTest {
    @Test fun invalidMirrorFallsBackWithoutReplacingThePreviousFileBeforeValidation() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val routes = mutableListOf<String>()
        val folder = Files.createTempDirectory("update-fallback").toFile()
        try {
            server.createContext("/") { exchange ->
                val mirror = exchange.requestURI.path.startsWith("/mirror/")
                routes += if (mirror) "mirror" else "direct"
                val bytes = if (mirror) "html".toByteArray() else "good".toByteArray()
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.start()
            val base = "http://127.0.0.1:${server.address.port}/"
            val dest = folder.resolve("update.apk").apply { writeText("old") }
            val progress = mutableListOf<Int>()
            runBlocking {
                FileDownloader.download(base + "app.apk", dest, { progress.add(it) }, base + "mirror/", 4L) {
                    assertEquals("old", dest.readText())
                    if (it.readText() != "good") throw java.io.IOException("invalid")
                }
            }
            assertEquals(listOf("mirror", "direct"), routes)
            assertEquals("good", dest.readText())
            assertEquals(100, progress.last())
            assertEquals(listOf(dest), folder.listFiles()!!.toList())
        } finally {
            server.stop(0)
            folder.deleteRecursively()
        }
    }
}
