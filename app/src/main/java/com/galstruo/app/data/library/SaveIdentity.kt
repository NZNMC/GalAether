package com.galstruo.app.data.library

import com.galstruo.app.engine.EngineLauncherLite
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

internal class UnassignedSave : IllegalStateException("发现同名旧存档，请在游戏空间确认归属")

internal object SaveIdentity {
    // 旧存档只有玩家确认才能认领。保留各引擎的公共目录，避免将其用作某款游戏的存档。
    @Synchronized
    fun directory(owners: File, game: File, legacyRoots: List<File> = emptyList(), adopt: Boolean? = null): String {
        val path = game.canonicalPath
        val legacy = EngineLauncherLite.safeSaveName(path)
        check(owners.isDirectory || owners.mkdirs()) { "无法分配存档目录" }
        RandomAccessFile(File(owners,"guard"), "rw").use { f ->
            f.channel.lock().use {
                val separate = File(owners, "separate-" + UUID.nameUUIDFromBytes(path.toByteArray()))
                val reserved = legacy.equals("tyrano",true) || legacy.startsWith("gal-",true) && legacy.length == 40
                var candidate = if (reserved || separate.isFile) "gal-" + UUID.nameUUIDFromBytes("0/$path".toByteArray()) else legacy
                repeat(6) { i ->
                    val record = File(owners,UUID.nameUUIDFromBytes(candidate.lowercase().toByteArray()).toString())
                    if (!record.exists()) {
                        if (candidate == legacy && legacyRoots.any { it.isDirectory && it.list()?.isEmpty() != true }) {
                            when (adopt) {
                                null -> throw UnassignedSave()
                                false -> {
                                    separate.writeText(path)
                                    candidate = "gal-" + UUID.nameUUIDFromBytes("0/$path".toByteArray())
                                    return@repeat
                                }
                                true -> Unit
                            }
                        }
                        val temporary = File(owners,"temp")
                        temporary.writeText(path)
                        check(temporary.renameTo(record)) { "存档位置登记失败" }
                    }
                    if (record.readText() == path) return candidate
                    candidate = "gal-" + UUID.nameUUIDFromBytes("$i/$path".toByteArray())
                }
            }
        }
        error("存档目录冲突")
    }

    // 只采样启动文件与主包的头尾，跨设备时同一版本可匹配，目录同名本身不能作为凭据。
    fun signature(game: File): String {
        val types = setOf("exe","xp3","nsa","arc","rpa","pfs","pak","asar","rgss3a","tjs","ain")
        val markers = game.listFiles().orEmpty().filter { f ->
            f.isFile && f.length() > 0 && f.canonicalFile == f.absoluteFile &&
                (f.extension.lowercase() in types || f.name.lowercase() in setOf("nscript.dat","00.txt","0.txt","game.ini")) &&
                !Regex("^(?:save|system|global|envdata|kidoku|config|log|setting|readme|unins)",RegexOption.IGNORE_CASE)
                    .containsMatchIn(f.name)
        }.sortedBy { it.name }.take(12)
        val projectFiles = listOf("resources/app/www/data/System.json", "resources/app/data/System.json", "www/data/System.json", "data/System.json", "www/js/plugins.js", "js/plugins.js",
            "game/script.rpyc", "game/script.rpy", "data/system/Config.tjs", "www/package.json", "package.json")
        val content = projectFiles.map { File(game,it) }.filter { it.isFile && it.length() > 0 && it.canonicalFile == it.absoluteFile } +
            File(game,"game").listFiles().orEmpty().filter {
                it.extension.equals("rpa",true) && it.isFile && it.canonicalFile == it.absoluteFile
            }.sortedBy { it.name }.take(6)
        val generic = setOf("game.exe","nw.exe","launcher.exe","krkr.exe","krkrz.exe","start.exe","player.exe")
        if (content.isEmpty() && markers.all { it.name.lowercase() in generic }) return ""
        val hash = MessageDigest.getInstance("SHA-256")
        for (f in markers + content) RandomAccessFile(f,"r").use { src ->
            val n = src.length()
            hash.update("${f.relativeTo(game).invariantSeparatorsPath}\u0000$n\u0000".toByteArray())
            val buf = ByteArray(minOf(4096L,n).toInt())
            src.readFully(buf)
            hash.update(buf)
            if (n > 4096) {
                src.seek(n-4096)
                src.readFully(buf)
                hash.update(buf)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}