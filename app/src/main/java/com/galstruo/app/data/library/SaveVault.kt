package com.galstruo.app.data.library

import android.content.Context
import com.galstruo.app.engine.EngineLauncherLite
import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val LIMIT = 128L * 1024 * 1024
private const val MAX_FILES = 512
private const val INDEX = "galaether.json"
private val slot = Regex("""(?:save\d*|global|gloval|kidoku|envdata|NScrflog|NScrllog|NScrfile|system)\.(?:dat|sav|rpgsave|rmmzsave|lsd|bin|ksd|ons)""", RegexOption.IGNORE_CASE)
private val types = setOf("sav","save","dat","ksd","tjsdata","asd","png","jpg","jpeg","bmp","webp","bin",
    "json","ini","rpgsave","rmmzsave","lsd","sud","sco","gsd","sdt","ons","sid","sl2","txt","cfg","xml","log")
private fun digest() = MessageDigest.getInstance("SHA-256")
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal data class SavePart(val path: String, val size: Long, val hash: String)
internal data class SaveIndex(val format: Int, val game: String, val identity: String, val parts: List<SavePart>)
internal data class Moment(val id: String, val created: Long, val title: String, val parent: String?,
    val auto: Boolean, val count: Int, val size: Long, val fingerprint: String)
internal data class SaveInventory(val count: Int, val bytes: Long, val locations: List<String>)

internal class SaveVault(private val game: File, val folder: File, private val roots: Map<String, File>) {
    companion object {
        fun forGame(context: Context, path: String): SaveVault {
            val dir = File(path).canonicalFile
            require(dir.isDirectory && dir.parentFile != null) { "请重新关联游戏目录" }
            val safe = EngineLauncherLite.scopedName(context, dir.path)
            val scoped = File((context.getExternalFilesDir(null) ?: context.filesDir).canonicalFile, "save")
            val roots = linkedMapOf(
                "slots" to dir,
                "save" to File(dir, "save"), "savedata" to File(dir, "savedata"),
                "saves" to File(dir, "saves"), "renpy" to File(dir, "game/saves"),
                "cmvs" to File(context.filesDir.canonicalFile,"cmvs_user/$safe"),
                "mv" to File(dir, "www/save"), "kr" to File(context.filesDir.canonicalFile, "krkr_mirror/$safe/savedata"),
                "scoped" to File(scoped, safe), "tyrano" to File(scoped, "tyrano/$safe")
            )
            val names = dir.listFiles().orEmpty()
            for (name in listOf("save","saves","savedata")) {
                names.firstOrNull { it.isDirectory && it.name.equals(name,true) }?.let { roots[name] = it }
            }
            val id = digest().digest(dir.path.toByteArray()).hex()
            return SaveVault(dir, File(context.noBackupFilesDir, "time-machine/$id"), roots)
        }
    }

    fun playLock(): RandomAccessFile {
        check(folder.isDirectory || folder.mkdirs())
        return RandomAccessFile(File(folder, ".playing"), "rw")
    }
    fun inUse(): Boolean = playLock().use { f ->
        val lock = try { f.channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
        lock?.release()
        lock == null
    }
    fun relayKey(): String {
        val signature = SaveIdentity.signature(game)
        check(signature.isNotEmpty()) { "无法识别游戏版本，接力已暂停" }
        return game.name + "-" + signature
    }
    fun outgoing(id: String): File {
        relayKey()
        return archive(id).also { read(it) }
    }
    private val gson = Gson()
    private val head get() = File(folder, "current")
    fun current() = head.takeIf { it.isFile }?.readText()
    private fun select(id: String) {
        val temp = File(folder, ".head")
        temp.writeText(id)
        Files.move(temp.toPath(), head.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
    private fun record(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(folder, id)
    }
    fun picture(id: String) = File(record(id), "preview.jpg")
    fun archive(id: String) = File(record(id), "save.zip")
    fun moments(): List<Moment> = folder.listFiles().orEmpty().mapNotNull { dir ->
        runCatching {
            val file = File(dir, "moment.json")
            if (!file.isFile) return@runCatching null
            gson.fromJson(file.readText(), Moment::class.java).takeIf { it.id == dir.name && archive(it.id).isFile }
        }.getOrNull()
    }.sortedByDescending { it.created }

    // 串行化引擎进程的手动快照、主界面的自动快照和恢复。繁忙时不等待游戏线程。
    private fun <T> idle(block: () -> T): T = playLock().use { file ->
        val lock = try { file.channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
        checkNotNull(lock) { "请先完全退出游戏" }
        lock.use { block() }
    }

    fun beginPlaying(): RandomAccessFile {
        val f = playLock()
        try {
            checkNotNull(f.channel.tryLock()) { "存档正在使用" }
            check(!File(folder,"pending.json").exists()) { "请先在游戏空间修复上次中断的恢复" }
            File(folder,"session").writeText(game.path)
            return f
        } catch (e: Exception) {
            f.close()
            throw e
        }
    }
    fun finishPending(): Moment? = locked {
        idle {
            rollback()
            val pending = File(folder,"session")
            if (!pending.exists()) return@idle null
            val moment = captureLocked("返回游戏库",true,null)
            pending.delete()
            moment
        }
    }
    fun recover() = locked { idle { rollback() } }

    private fun <T> locked(block: () -> T): T {
        check(folder.isDirectory || folder.mkdirs()) { "无法创建存档保险箱" }
        RandomAccessFile(File(folder, ".lock"), "rw").use { file ->
            val lock = try { file.channel.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
            checkNotNull(lock) { "正在处理存档，请稍后再试" }
            return lock.use { block() }
        }
    }

    private fun valid(group: String, name: String): Boolean {
        if (name.length !in 1..240 || name.any { it == '\\' || it == ':' || it.code < 32 }) return false
        val parts = name.split('/')
        if (parts.size > 5 || parts.any { it.isBlank() || it.startsWith('.') || it != it.trim() || it.endsWith('.') }) return false
        if (group == "slots") return slot.matches(name)
        return name.substringAfterLast('.',"").lowercase() in types ||
            (group == "renpy" && name.substringAfterLast('/') == "persistent")
    }

    private fun target(key: String): File {
        val group = key.substringBefore('/')
        val name = key.substringAfter('/', "")
        require(valid(group, name)) { "含有不支持的存档路径" }
        val root = roots[group] ?: error("本机不支持这个存档位置")
        val dest = File(root, name)
        require(dest.canonicalFile == dest.absoluteFile && !Files.isSymbolicLink(dest.toPath())) { "存档位置发生变化" }
        return dest
    }

    private fun sources(): Map<String, File> {
        check(game.isDirectory && game.canRead()) { "游戏目录不可用" }
        val found = sortedMapOf<String, File>()
        var bytes = 0L
        for ((group, root) in roots) {
            if (!root.isDirectory || root.canonicalFile != root.absoluteFile) continue
            root.walkTopDown().maxDepth(if (group == "slots") 1 else 5)
                .onEnter { it == root || (!it.name.startsWith('.') && !Files.isSymbolicLink(it.toPath())) }
                .onFail { _, _ -> error("有存档目录无法读取") }
                .forEach { file ->
                    if (!file.isFile || Files.isSymbolicLink(file.toPath())) return@forEach
                    val rel = file.relativeTo(root).invariantSeparatorsPath
                    if (!valid(group, rel)) return@forEach
                    val key = "$group/$rel"
                    found[key] = target(key)
                    bytes += file.length()
                    check(found.size <= MAX_FILES && bytes <= LIMIT) { "单次最多保护 512 个文件、128 MiB" }
                }
        }
        return found
    }
    fun inspect(): SaveInventory {
        val files = sources()
        return SaveInventory(files.size, files.values.sumOf { it.length() },
            files.keys.map { roots.getValue(it.substringBefore('/')).path }.distinct())
    }

    private fun transfer(input: InputStream, out: OutputStream?, key: String, budget: Long): SavePart {
        val hash = digest()
        var size = 0L
        val buffer = ByteArray(32768)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            size += n
            check(size <= budget) { "存档超过大小限制" }
            hash.update(buffer, 0, n)
            out?.write(buffer, 0, n)
        }
        return SavePart(key, size, hash.digest().hex())
    }

    private fun read(zip: File, extract: File? = null): List<SavePart> {
        var remaining = LIMIT
        val parts = mutableListOf<SavePart>()
        val seen = mutableSetOf<String>()
        var index: SaveIndex? = null
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val item = input.nextEntry ?: break
                if (item.name == INDEX) {
                    check(index == null)
                    val meta = java.io.ByteArrayOutputStream()
                    transfer(input, meta, INDEX, 512 * 1024L)
                    index = gson.fromJson(meta.toString("UTF-8"), SaveIndex::class.java)
                } else {
                    check(parts.size < MAX_FILES && seen.add(target(item.name).path.lowercase())) { "重复或过多的存档" }
                    val part = if (extract == null) transfer(input, null, item.name, remaining)
                        else File(extract, parts.size.toString()).outputStream().buffered().use {
                            transfer(input, it, item.name, remaining)
                        }
                    parts += part
                    remaining -= part.size
                }
            }
        }
        val manifest = checkNotNull(index) { "请选择 GalAether 存档包" }
        check(manifest.game == game.name) { "游戏文件夹名称不符，已取消导入" }
        check(manifest.identity == SaveIdentity.signature(game)) { "游戏版本或主程序不匹配，未改动进度" }
        check(manifest.format == 1 && parts.isNotEmpty() && parts == manifest.parts) { "存档校验失败" }
        return parts
    }

    fun capture(title: String, auto: Boolean = false, image: ByteArray? = null): Moment? = locked {
        check(!File(folder,"pending.json").exists()) { "请先恢复上次中断的操作" }
        captureLocked(title, auto, image)
    }
    private fun captureLocked(title: String, auto: Boolean, image: ByteArray?): Moment? {
        val files = sources()
        if (files.isEmpty()) return null
        val staging = Files.createTempDirectory(folder.toPath(), ".building").toFile()
        try {
            val zip = File(staging, "save.zip")
            val parts = mutableListOf<SavePart>()
            var remaining = LIMIT
            val stamps = files.mapValues { it.value.lastModified() to it.value.length() }
            ZipOutputStream(zip.outputStream().buffered()).use { output ->
                output.setLevel(1)
                files.forEach { (key, file) ->
                    output.putNextEntry(ZipEntry(key))
                    val part = file.inputStream().use { transfer(it, output, key, remaining) }
                    parts += part
                    remaining -= part.size
                    output.closeEntry()
                }
                output.putNextEntry(ZipEntry(INDEX))
                output.write(gson.toJson(SaveIndex(1, game.name, SaveIdentity.signature(game), parts)).toByteArray())
                output.closeEntry()
            }
            check(stamps == sources().mapValues { it.value.lastModified() to it.value.length() }) { "游戏正在写入，请稍后再试" }
            val fingerprint = fingerprint(parts)
            val all = moments()
            if (auto && all.find { it.id == current() }?.fingerprint == fingerprint) return null
            check(read(zip) == parts) { "存档校验失败" }
            if (image != null) File(staging, "preview.jpg").writeBytes(image)
            val moment = commit(staging, title, auto, parts, current())
            select(moment.id)
            if (auto) all.filter { it.auto }.drop(5).forEach { record(it.id).deleteRecursively() }
            return moment
        } finally { staging.deleteRecursively() }
    }

    private fun fingerprint(parts: List<SavePart>) = digest().digest(gson.toJson(parts).toByteArray()).hex()
    private fun commit(stage: File, title: String, auto: Boolean, parts: List<SavePart>, parent: String?): Moment {
        val moment = Moment(UUID.randomUUID().toString(), System.currentTimeMillis(), title.trim().take(60),
            parent, auto, parts.size, parts.sumOf { it.size }, fingerprint(parts))
        File(stage, "moment.json").writeText(gson.toJson(moment))
        check(stage.renameTo(record(moment.id))) { "无法保存快照" }
        return moment
    }

    fun receive(input: InputStream, reuse: Boolean = false): Moment = locked {
        relayKey()
        val stage = Files.createTempDirectory(folder.toPath(), ".receive").toFile()
        try {
            val file = File(stage, "save.zip")
            file.outputStream().buffered().use { transfer(input, it, "zip", LIMIT + 2 * 1024 * 1024) }
            val incoming = read(file)
            if (reuse) {
                val hash = fingerprint(incoming)
                moments().firstOrNull { it.fingerprint == hash && runCatching { read(archive(it.id)) == incoming }.getOrDefault(false) }
                    ?.let { return@locked it }
            }
            commit(stage, "接力存档", false, incoming, null)
        } finally { stage.deleteRecursively() }
    }
    fun remove(id: String) = locked {
        check(!File(folder,"pending.json").exists()) { "请先完成中断的恢复" }
        check(record(id).deleteRecursively()) { "无法删除快照" }
        if (current() == id) head.delete()
    }

    private fun replaceFile(src: File, target: File) {
        val parent = requireNotNull(target.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "无法创建存档目录" }
        val tmp = File.createTempFile(".gal-", ".tmp", parent)
        try {
            src.inputStream().use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            Files.move(tmp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    private fun state(file: File, key: String) =
        if (!file.exists()) null else file.inputStream().use { transfer(it,null,key,LIMIT) }

    private fun rollback() {
        val marker = File(folder,"pending.json")
        if (!marker.exists()) return
        val journal = gson.fromJson(marker.readText(),RestoreJournal::class.java)
        val staging = File(folder,"recovery")
        journal.files.forEachIndexed { i, item ->
            val key = item.next.path
            val file = target(key)
            val actual = state(file,key)
            if (actual == item.old) return@forEachIndexed
            check(actual == item.next) { "中断后存档发生变化，已保留恢复材料，请勿覆盖" }
            if (item.old == null) check(file.delete()) { "无法回退新增的存档" }
            else {
                val previous = File(staging,"old-$i")
                check(state(previous,key) == item.old) { "回退材料不完整，已保留原备份" }
                replaceFile(previous,file)
            }
        }
        if (journal.head != null) select(journal.head) else head.delete()
        check(marker.delete()) { "无法完成回退" }
        staging.deleteRecursively()
    }

    private fun liveFingerprint() = fingerprint(sources().map { (key, file) -> checkNotNull(state(file, key)) })

    fun localVersion(): String = locked { idle { liveFingerprint() } }

    fun restore(id: String, expectedLocal: String? = null) = locked {
        idle {
            rollback()
            if (expectedLocal != null) check(liveFingerprint() == expectedLocal) { "本机进度已变，已保留两个版本" }
            val stage = File(folder,"recovery")
            if (stage.exists()) check(stage.deleteRecursively()) { "无法清理上次恢复的临时文件" }
            check(stage.mkdir()) { "无法准备恢复" }
            val marker = File(folder,"pending.json")
            try {
                val moment = moments().first { it.id == id }
                val parts = read(archive(id),stage)
                check(fingerprint(parts) == moment.fingerprint) { "存档包内容已变化" }
                val existing = sources()
                val files = parts.map { target(it.path) }
                check(files.all { !it.exists() || it in existing.values }) { "发现未受保护的同名文件" }
                if (existing.isNotEmpty()) checkNotNull(captureLocked("恢复前的进度",false,null))
                val changes = files.mapIndexed { i,file ->
                    val key = parts[i].path
                    val old = if (file.isFile) {
                        val copy = File(stage,"old-$i")
                        file.inputStream().use { input ->
                            copy.outputStream().use { output ->
                                val data = transfer(input,output,key,LIMIT)
                                output.fd.sync()
                                data
                            }
                        }
                    } else null
                    RestoreFile(old,parts[i])
                }
                val transaction = File(stage,"journal.json")
                transaction.outputStream().use { output ->
                    output.write(gson.toJson(RestoreJournal(current(),changes)).toByteArray())
                    output.fd.sync()
                }
                check(transaction.renameTo(marker)) { "恢复记录写入失败，未覆盖存档" }
                changes.forEachIndexed { i,item ->
                    val file = target(item.next.path)
                    check(state(file,item.next.path) == item.old) { "存档已被其他程序修改" }
                    if (item.old != item.next) replaceFile(File(stage,i.toString()),file)
                }
                select(id)
                check(marker.delete()) { "恢复记录未完成" }
            } catch (e: Exception) {
                if (marker.exists()) {
                    try { rollback() } catch (error: Exception) {
                        throw IllegalStateException("恢复中断，回退尚未完成，已保留恢复材料。请检查空间和权限后重新打开游戏空间。",error)
                    }
                }
                throw e
            } finally {
                if (!marker.exists()) stage.deleteRecursively()
            }
        }
    }
}

internal data class RestoreFile(val old: SavePart?, val next: SavePart)
internal data class RestoreJournal(val head: String?, val files: List<RestoreFile>)
