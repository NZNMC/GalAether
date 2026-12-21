package com.galstruo.app.engine

import com.galstruo.app.data.archive.ArchiveNames
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest

internal object GameCheck {
    fun architecture(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { data ->
            if (data.readUnsignedShort() != 0x4d5a) return null
            data.seek(60)
            data.seek(Integer.reverseBytes(data.readInt()).toLong())
            if (data.readInt() != 0x50450000) return null
            when (data.readUnsignedShort()) {
                0x4c01 -> "x86 · 32 位"
                0x6486 -> "x64 · 64 位"
                0x64aa -> "ARM64"
                else -> null
            }
        }
    }.getOrNull()

    fun files(root: File): List<String> = buildList {
        require(root.isDirectory && root.canRead()) { "无法读取目录" }
        val entries = root.walkTopDown().maxDepth(3).onEnter {
            it == root || !it.name.startsWith('.') && !Files.isSymbolicLink(it.toPath())
        }.filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.take(3001).toList()
        val files = entries.take(3000)
        add("检查了 ${files.size} 个文件 · 最多三层")
        if (entries.size > files.size) add("仅展示前 3000 个文件的结果")
        fun describe(title: String, group: List<File>) {
            if (group.isNotEmpty()) add("$title · ${group.size} 项\n" +
                group.take(3).joinToString("、") { it.relativeTo(root).path } + if (group.size > 3) " …" else "")
        }
        val (_, scan) = GameScanner.locate(root)
        if (scan.engine != EngineType.UNKNOWN) add("识别引擎 · " + scan.engine.displayName)
        GameScanner.pickPcExe(root)?.let { add("电脑模式入口 · ${it.relativeTo(root)}" + (architecture(it)?.let { s -> " · $s" } ?: "")) }
        describe("字体", files.filter { it.extension.lowercase() in listOf("ttf","ttc","otf") })
        describe("视频", files.filter { it.extension.lowercase() in listOf("mpg","wmv","mp4","avi","webm","ogv") })
        describe("补丁线索", files.filter { Regex("patch|补丁|汉化|漢化", RegexOption.IGNORE_CASE).containsMatchIn(it.name) })
        val archives = files.filter { ArchiveNames.isArchive(it.name) }
        describe("压缩包及分卷", archives)
        val missing = linkedSetOf<String>()
        val split = Regex("""^(.+?)(\d{1,6})(\.rar)?$""", RegexOption.IGNORE_CASE)
        for ((dir, volumes) in archives.groupBy { it.parentFile }) {
            val names = volumes.map { it.name.lowercase() }.toSet()
            for (v in volumes) {
                val first = ArchiveNames.firstVolumeName(v.name) ?: continue
                if (first.lowercase() !in names) missing.add(File(dir,first).relativeTo(root).path)
                val match = split.matchEntire(v.name) ?: continue
                val number = match.groupValues[2]
                val end = number.toIntOrNull() ?: continue
                if (end !in 2..1000 || missing.size >= 8) continue
                for (n in 1 until end) {
                    val name = match.groupValues[1] + n.toString().padStart(number.length,'0') + match.groupValues[3]
                    if (name.lowercase() !in names) missing.add(File(dir,name).relativeTo(root).path)
                    if (missing.size >= 8) break
                }
            }
        }
        if (missing.isNotEmpty()) add("疑似缺卷\n" + missing.take(8).joinToString("、"))
        // 只对同体积的压缩包读取内容，不把同名或同体积当成重复。
        var budget = 512L * 1024 * 1024
        var skipped = false
        for ((size, group) in archives.groupBy { it.length() }) {
            if (group.size < 2 || size == 0L) continue
            if (size > budget / group.size) { skipped = true; continue }
            budget -= size * group.size
            val duplicates = group.groupBy { file ->
                val hash = MessageDigest.getInstance("SHA-256")
                file.inputStream().buffered().use { stream ->
                    val buf = ByteArray(65536)
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        hash.update(buf,0,n)
                    }
                }
                hash.digest().toList()
            }
            duplicates.values.filter { it.size > 1 }.forEach {
                describe("内容相同 · 多占 ${androidSize(size * (it.size - 1))}", it)
            }
        }
        if (skipped) add("大文件超过本次 512 MiB 比对预算，未判为重复")
    }

    private fun androidSize(bytes: Long) = if (bytes < 1024) "$bytes B" else if (bytes < 1048576) "${bytes / 1024} KB" else "%.1f MiB".format(bytes / 1048576.0)
}
