package com.core.rpgmaker

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32

/** A selected game's web root. Neither archive is ever a write destination. */
class ZipCartridge private constructor(
    private val base: Pack,
    private val patch: Pack?,
    val game: Game,
) : RpgArchive {
    enum class Kind(val label: String) {
        MV("RPG Maker MV"), MZ("RPG Maker MZ"), TYRANO("Tyrano"), VN("Visual Novel"), WEB("HTML5"), LOCAL("本地兼容模式")
    }

    data class Game(val id: String, val folder: String, val kind: Kind, val files: Int, val bytes: Long) {
        val mz get() = kind == Kind.MZ
        // Patched games may change the map or database schema. Never share writable state.
        fun saveKey(patchId: String?) = if (patchId == null) id else "$id-$patchId"

        val title: String get() = folder.trimEnd('/').removeSuffix("/www").substringAfterLast('/')
            .takeUnless { it.isBlank() || it == "www" } ?: kind.label
    }

    private class Pack(private val input: FileInputStream) : Closeable {
        val zip: ZipFile = ZipFile.builder().setSeekableByteChannel(input.channel)
            .setIgnoreLocalFileHeader(true).get()
        val entries = linkedMapOf<String, ZipArchiveEntry>()

        fun index() {
            val items = zip.entries
            var total = 0L
            var count = 0
            while (items.hasMoreElements()) {
                val e = items.nextElement()
                require(++count <= 60_000) { "文件数量过多，请解压后启动" }
                val path = e.name
                if (e.isDirectory || path.startsWith("__MACOSX/")) continue
                require(path.length in 1..1024 && path.none { it < ' ' || it == ':' || it == '\\' } &&
                    path.split('/').all { it.isNotEmpty() && it != "." && it != ".." } && !e.isUnixSymlink &&
                    entries.put(path, e) == null) { "ZIP 内存在不安全或重复的路径" }
                require(e.method in listOf(0, 8) && !e.generalPurposeBit.usesEncryption() &&
                    zip.canReadEntryData(e)) { "仅支持未加密的普通 ZIP，请先手动解压" }
                require(e.size in 0..4_294_967_296L && e.crc >= 0 && e.compressedSize >= 0) { "ZIP 条目过大或损坏" }
                total += e.size
                require(total <= 64L * 1024 * 1024 * 1024) { "游戏包过大，请解压后启动" }
            }
        }

        fun games(): List<Game> {
            val names = entries.keys.mapTo(hashSetOf()) { it.lowercase() }
            val roots = linkedMapOf<String, Kind>()
            val local = sortedSetOf<String>()
            val web = mutableListOf<String>()
            val executables = sortedSetOf<String>()
            for ((path, entry) in entries) {
                val name = path.substringAfterLast('/').lowercase()
                val parent = path.substring(0, path.lastIndexOf('/') + 1)
                val dir = parent.lowercase()
                if (name == "index.html") {
                    val mv = dir + "js/rpg_core.js" in names
                    val mz = dir + "js/rmmz_core.js" in names
                    when {
                        mv || mz -> {
                            require(dir + "data/system.json" in names) { "RPG Maker 工程缺少 data/System.json" }
                            roots[parent] = if (mv) Kind.MV else Kind.MZ
                        }
                        dir + "tyrano/tyrano.js" in names || dir + "tyrano/plugins/kag/kag.js" in names ->
                            roots[parent] = Kind.TYRANO
                        dir + "globaldata.vndata" in names -> roots[parent] = Kind.VN
                        else -> web.add(parent)
                    }
                } else if (entry.size > 0 && dir.split('/').none { it in ignoredDirs }) {
                    when {
                        name.endsWith(".exe") -> executables.add(parent)
                        name == "sys.spt" && dir.trimEnd('/').substringAfterLast('/') == "spt" -> local.add(path.dropLast("spt/sys.spt".length))
                        ("/" + path).endsWith("/data/pack/script.cpz", true) -> local.add(path.dropLast("data/pack/script.cpz".length))
                        ("/" + path).endsWith("/resources/app.asar", true) -> local.add(path.dropLast("resources/app.asar".length))
                        name == "scene.pck" && dir.endsWith("data/") && (dir == "data/" || dir.endsWith("/data/")) &&
                            (dir + "gameexe.dat" in names || dir + "gameexe.ini" in names) -> local.add(parent.dropLast(5))
                        name in localNames || name.matches(sceneName) || name.substringAfterLast('.', "") in localExtensions -> local.add(parent)
                    }
                }
            }
            // Ignore an outer NW.js executable and documentation beside a real web project.
            require(roots.size <= 32) { "请将游戏分开打包" }
            for (dir in local) {
                if (roots.keys.none { it.startsWith(dir) || dir.startsWith(it) }) roots[dir] = Kind.LOCAL
                require(roots.size <= 32) { "请将游戏分开打包" }
            }
            for (dir in web.sorted()) {
                if (dir.lowercase().split('/').any { it in ignoredDirs }) continue
                if (roots.keys.none { it.startsWith(dir) || dir.startsWith(it) }) roots[dir] = Kind.WEB
                require(roots.size <= 32) { "请将游戏分开打包" }
            }
            for (dir in executables) {
                if (roots.keys.none { it.startsWith(dir) || dir.startsWith(it) }) roots[dir] = Kind.LOCAL
                require(roots.size <= 32) { "请将游戏分开打包" }
            }
            require(roots.isNotEmpty()) { "没有找到游戏入口，请检查文件或手动解压" }
            require(roots.keys.none { r -> roots.keys.any { it != r && r.startsWith(it) } }) {
                "游戏目录嵌套，请分别打包"
            }
            return roots.toSortedMap().map { (root, kind) ->
                val files = entries.filterKeys { it.startsWith(root) }
                Game(identity(files), root, kind, files.size, files.values.sumOf { it.size })
            }
        }

        override fun close() = try { zip.close() } finally { input.close() }
    }

    private val files = base.entries.filterKeys { it.startsWith(game.folder) }
        .mapKeys { it.key.removePrefix(game.folder) }
    private val directories = hashSetOf("")
    private val folded = hashMapOf<String, String?>()
    private val replacements = linkedMapOf<String, ZipArchiveEntry>()
    val patchCount get() = replacements.size
    val expandedSize get() = game.bytes + replacements.entries.sumOf { (path, e) -> e.size - files.getValue(path).size }
    val patchId: String? get() = if (patch == null) null else identity(replacements)

    init {
        for (path in files.keys) {
            var dir = path.substringBeforeLast('/', "")
            while (directories.add(dir)) {
                require(dir !in files) { "文件名与目录冲突" }
                dir = dir.substringBeforeLast('/', "")
            }
        }
        for (path in files.keys.asSequence() + directories.asSequence()) {
            val lower = path.lowercase()
            folded[lower] = if (lower in folded) null else path
        }
        if (patch != null) {
            var prefix: String? = null
            for ((path, entry) in patch.entries) {
                val match = asset.find(path) ?: continue
                val target = resolve(match.groupValues[1]) ?: continue
                if (target !in files) continue
                val root = path.removeSuffix(match.groupValues[1])
                require((prefix == null || root == prefix) && replacements.put(target, entry) == null) {
                    "补丁内有多套匹配的资源，请只保留一套"
                }
                prefix = root
            }
            require(replacements.isNotEmpty()) { "补丁没有匹配到同路径的数据、图片或音频" }
        }
    }

    private fun resolve(path: String?): String? {
        val key = path.orEmpty().trimEnd('/')
        return if (key in files || key in directories) key else folded[key.lowercase()]
    }

    override fun has(path: String) = resolve(path) != null
    override fun isDirectory(path: String) = resolve(path) in directories
    private fun entry(key: String) = replacements[key] ?: files[key]
    override fun entrySize(path: String?) = resolve(path)?.let { entry(it)?.size }
    override fun children(path: String?): List<Pair<String, Boolean>> {
        val dir = resolve(path) ?: return emptyList()
        if (dir !in directories) return emptyList()
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        val result = linkedMapOf<String, Boolean>()
        for (key in files.keys) if (key.startsWith(prefix)) {
            val rel = key.removePrefix(prefix)
            result[rel.substringBefore('/')] = '/' in rel
        }
        return result.toList()
    }

    @Synchronized
    override fun openStream(path: String): Pair<InputStream, Long>? {
        val key = resolve(path) ?: return null
        val e = entry(key) ?: return null
        val owner = if (key in replacements) requireNotNull(patch) else base
        return owner.zip.getInputStream(e) to e.size
    }

    override fun read(path: String): ByteArray? {
        val key = resolve(path) ?: return null
        val e = entry(key) ?: return null
        if (e.size > 16L * 1024 * 1024) return null
        val bytes = ByteArray(e.size.toInt())
        openStream(key)?.first?.use { stream ->
            java.io.DataInputStream(stream).readFully(bytes)
            if (stream.read() != -1 || CRC32().apply { update(bytes) }.value != e.crc) {
                throw IOException("ZIP 内容损坏")
            }
        } ?: return null
        return bytes
    }

    /** Native runtimes need real paths. Publish only a complete, verified directory, never overwrite saves. */
    fun prepareLocal(parent: File, progress: (Long) -> Unit): File {
        require(game.kind == Kind.LOCAL)
        val key = game.saveKey(patchId)
        val target = File(parent, key)
        if (target.isDirectory) {
            check(target.canonicalFile.parentFile == parent.canonicalFile && !java.nio.file.Files.isSymbolicLink(target.toPath()))
            return target
        }
        check(parent.isDirectory || parent.mkdirs()) { "无法创建游戏目录" }
        check(parent.usableSpace >= expandedSize + 64L * 1024 * 1024) { "本机空间不足，请清理后再试" }
        val staging = java.nio.file.Files.createTempDirectory(parent.toPath(), ".loading-").toFile()
        try {
            var done = 0L
            val buffer = ByteArray(128 * 1024)
            for (keyPath in files.keys) {
                val dest = File(staging, keyPath)
                check(dest.canonicalFile.toPath().startsWith(staging.canonicalFile.toPath()))
                val dir = requireNotNull(dest.parentFile)
                check((dir.isDirectory || dir.mkdirs()) && dest.createNewFile()) { "游戏文件名冲突" }
                val e = requireNotNull(entry(keyPath))
                val crc = CRC32()
                requireNotNull(openStream(keyPath)).first.use { input ->
                    dest.outputStream().buffered().use { out ->
                        var left = e.size
                        while (left > 0) {
                            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                            check(count > 0) { "游戏文件不完整" }
                            out.write(buffer, 0, count)
                            crc.update(buffer, 0, count)
                            left -= count
                            done += count
                            progress(done)
                        }
                        check(input.read() == -1 && crc.value == e.crc) { "游戏文件校验失败" }
                    }
                }
            }
            check(!target.exists() && staging.renameTo(target)) { "准备失败，请重新选择卡带" }
            return target
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    override fun close() { try { patch?.close() } finally { base.close() } }

    companion object {
        const val SOURCE = "gal_zip_source"
        const val PATCH = "gal_zip_patch"
        const val PATCH_ID = "gal_zip_patch_id"
        private val ignoredDirs = setOf("__macosx", "docs", "manual", "help", "redist", "tools", "_commonredist", "directx", "vcredist", "installer", "uninstall", "运行库", "工具")
        private val sceneName = Regex("seen[0-9]{3,4}[.]txt")
        private val localNames = setOf("startup.tjs", "config.tjs", "0.ebk", "0.txt", "00.txt", "nscript.dat",
            "nscr_sec.dat", "onscript.nt2", "onscript.nt3", "scene.pck", "gameexe.ini", "gameexe.dat", "uk2.cfg", "system.arc", "system.ini",
            "system40.ini", "alicestart.ini", "root.pfs", "app.asar", "game.ini", "seen.txt")
        private val localExtensions = setOf("xp3", "hcb", "bch", "nsa", "ns2", "ald", "ain", "mes", "pfs")
        private val asset = Regex("""(?:^|/)(data/[^/]+\.json|(?:img|images|data/(?:bgimage|fgimage|image))/.+\.(?:png|jpe?g|webp)|(?:audio|data/(?:bgm|sound))/.+\.(?:ogg|m4a|wav|mp3))$""", RegexOption.IGNORE_CASE)

        // The ZIP filename, timestamps and compression level do not affect the save slot.
        private fun identity(files: Map<String, ZipArchiveEntry>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            for ((key, e) in files.toSortedMap()) digest.update("$key\u0000${e.size}:${e.crc}\n".toByteArray())
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun open(input: FileInputStream): Pack {
            try {
                val pack = Pack(input)
                try { pack.index() } catch (t: Throwable) { pack.close(); throw t }
                return pack
            } catch (t: Throwable) {
                input.close()
                throw t
            }
        }

        private fun input(context: Context, source: String): FileInputStream {
            if (source.startsWith("/")) return FileInputStream(source)
            val uri = Uri.parse(source)
            require(uri.scheme == "content") { "请从本机选择 ZIP" }
            return ParcelFileDescriptor.AutoCloseInputStream(
                context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("无法打开 ZIP")
            )
        }

        fun mountChecked(context: Context, source: String, patch: String?, expectedPatch: String?, root: File): ZipCartridge {
            val id = root.name.substringBefore('-')
            return mount(context, source, id, patch).also {
                if (it.patchId != expectedPatch || it.game.saveKey(expectedPatch) != root.name) {
                    it.close()
                    throw IllegalArgumentException("游戏或补丁已变更，请重新选择")
                }
            }
        }

        fun inspect(context: Context, source: String) = inspect(input(context, source))
        internal fun inspect(input: FileInputStream) = open(input).use { it.games() }

        fun mount(context: Context, source: String, id: String, patch: String?) =
            mount(input(context, source), id, patch?.let { { input(context, it) } })

        internal fun mount(input: FileInputStream, id: String, patch: (() -> FileInputStream)? = null): ZipCartridge {
            val base = open(input)
            var overlay: Pack? = null
            try {
                val game = base.games().singleOrNull { it.id == id }
                    ?: throw IllegalArgumentException("游戏包已变更，请重新选择")
                overlay = patch?.let { open(it()) }
                return ZipCartridge(base, overlay, game)
            } catch (t: Throwable) {
                try { overlay?.close() } finally { base.close() }
                throw t
            }
        }
    }
}
