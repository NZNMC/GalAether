package com.galstruo.app.data.library

import com.galstruo.app.core.AppLog
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import com.galstruo.app.engine.EngineType
import com.galstruo.app.engine.GameScanner
import java.io.File
import java.text.Normalizer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 游戏库「扫描」：一次扫完用户选的几个文件夹，把里面已经解压好的游戏放进游戏库。
 *
 * ## 流程
 * 1. 找游戏：从每个选中的文件夹往下最多找 [MAX_DEPTH] 层，
 *    用 [GameScanner] 认引擎。认出来就算一个游戏，不再往它里面找
 *    （游戏自己的 save / plugin 子目录不会被当成另一个游戏）。
 *    例外是 PC（只认出了 .exe）：.exe 不是引擎特征，下载目录里放个安装包
 *    也会被认成 PC，所以 PC 文件夹还要接着往里找，最后由 [resolvePc] 决定留谁。
 * 2. 对上号，按下面的顺序：
 *    - 这个文件夹本来就关联在某个游戏上：不动，记为「之前就加过」
 *    - 文件夹名和游戏库里某个游戏的名字一致（忽略空格、标点、大小写、
 *      「汉化版」「硬盘版」这类后缀）：关联上去
 *    - 都不是：拿文件夹名去月幕查，只有「同名」（分数不低于
 *      [YmgalRepository.SCORE_SAME_NAME]）且只有一部时才认，
 *      然后新建游戏库条目，带上封面
 *    - 还是认不出：也加入游戏库（v1.7.5 起），编号用负数、没有详情页，
 *      名字用文件夹名；用户可以在游戏库长按改成正确的游戏
 *
 * ## 绝不覆盖用户的数据
 * - 只写 localPath / localEngine，评分、进度、备注、时长一律不碰
 * - 某个游戏已经关联了**另一个还存在的**文件夹时，不改它（记为冲突）
 * - 名字只是「包含」关系的不认 —— 「命运石之门」和
 *   「命运石之门 比翼恋理のだーりん」是两部作品
 */
object LibraryScanner {

    /** 从选中的文件夹往下最多找几层（选中的那层算第 0 层） */
    const val MAX_DEPTH = 3

    /** 最多看多少个文件夹。防止用户选了整个手机存储卡住 */
    const val MAX_DIRS = 3000

    /** 一次扫描最多去月幕查多少次名字 */
    const val MAX_ONLINE_LOOKUPS = 60

    /** 不往里面找的文件夹（系统目录、回收站、隐藏目录） */
    private val SKIP_DIRS = setOf(
        "android", "lost.dir", "\$recycle.bin", "system volume information",
        "dcim", "pictures", "music", "movies", "ringtones", "alarms", "notifications",
    )

    /** 这些名字太常见，不能拿来认游戏，要改用上一层文件夹的名字 */
    private val GENERIC_NAMES = setOf(
        "game", "games", "data", "files", "bin", "main", "app", "游戏", "本体", "游戏本体",
    )

    data class Found(val dir: File, val engine: EngineType)

    data class Discovery(
        val found: List<Found>,
        val missingRoots: List<String>,
        val truncated: Boolean,
    )

    sealed class Outcome {
        abstract val dir: File

        /** 这个文件夹本来就关联着这部游戏 */
        data class AlreadyLinked(override val dir: File, val gid: Long, val name: String) : Outcome()

        /** 关联到了游戏库里已有的游戏 */
        data class Linked(override val dir: File, val gid: Long, val name: String) : Outcome()

        /** 新加入游戏库 */
        data class Added(override val dir: File, val gid: Long, val name: String) : Outcome()

        /** 这部游戏已经关联了另一个还存在的文件夹，没有改动 */
        data class Conflict(
            override val dir: File,
            val gid: Long,
            val name: String,
            val existingPath: String,
        ) : Outcome()

        /**
         * 认不出是哪部游戏。
         * v1.7.5 起也会加入游戏库：[gid] 是负数（见 [GameNameMatch.localOnlyGid]），
         * 没有详情页，[name] 用文件夹名。用户可以在游戏库长按改成正确的游戏。
         */
        data class Unmatched(
            override val dir: File,
            val engine: EngineType,
            val gid: Long = 0L,
            val name: String = dir.name,
        ) : Outcome()
    }

    data class Report(
        val missingRoots: List<String>,
        val outcomes: List<Outcome>,
        val truncated: Boolean,
        val lookupLimited: Boolean,
    ) {
        val added: Int get() = outcomes.count { it is Outcome.Added }
        val linked: Int get() = outcomes.count { it is Outcome.Linked }
        val already: Int get() = outcomes.count { it is Outcome.AlreadyLinked }
        val conflicts: Int get() = outcomes.count { it is Outcome.Conflict }
        val unmatched: List<Outcome.Unmatched> get() = outcomes.filterIsInstance<Outcome.Unmatched>()

        /** 给用户看的一段话（大白话，不带技术词） */
        fun summary(): String = buildString {
            if (outcomes.isEmpty()) {
                append("没在这些文件夹里找到能玩的游戏。")
                append("\n请确认选的是放游戏的文件夹，并且游戏已经解压过（压缩包要先点「解压」）。")
            } else {
                append("找到 ").append(outcomes.size).append(" 个游戏")
                val parts = listOfNotNull(
                    added.takeIf { it > 0 }?.let { "新加入游戏库 $it 个" },
                    linked.takeIf { it > 0 }?.let { "和游戏库里已有的游戏对上 $it 个" },
                    already.takeIf { it > 0 }?.let { "之前就加过 $it 个" },
                )
                if (parts.isNotEmpty()) append("：").append(parts.joinToString("，"))
                append("。")
                val un = unmatched.size
                if (un > 0) {
                    append("\n有 ").append(un).append(" 个认不出是哪部游戏，也先加进游戏库了：")
                    append(unmatched.take(5).joinToString("、") { "「" + it.dir.name + "」" })
                    if (un > 5) append(" 等")
                    append("。在游戏库里长按它，可以改成正确的游戏。")
                }
                if (conflicts > 0) {
                    append("\n有 ").append(conflicts)
                    append(" 个游戏在游戏库里已经关联了别的文件夹，没有改动。")
                }
            }
            if (missingRoots.isNotEmpty()) {
                append("\n有 ").append(missingRoots.size)
                append(" 个文件夹打不开（可能被删了或没有权限），已跳过。")
            }
            if (truncated) {
                append("\n文件夹太多，只扫了一部分。建议只选放游戏的那几个文件夹。")
            }
            if (lookupLimited) {
                append("\n认不出名字的游戏太多，有一部分没去网上查。")
            }
        }
    }

    /** 游戏库的读写，抽成接口是为了能单独测试 */
    interface Store {
        fun entries(): List<LibraryEntry>
        fun add(entry: LibraryEntry)
        fun link(gid: Long, path: String, engine: String, seed: LibraryEntry)
    }

    object LiveStore : Store {
        override fun entries(): List<LibraryEntry> = LibraryStore.entries.value
        override fun add(entry: LibraryEntry) {
            if (LibraryStore.find(entry.gid) == null) LibraryStore.upsert(entry)
        }
        override fun link(gid: Long, path: String, engine: String, seed: LibraryEntry) =
            LibraryStore.setLocalGame(gid, path, engine, seed)
    }

    /** 用名字查游戏；查不到或拿不准返回 null */
    suspend fun ymgalLookup(keyword: String): GameItem? {
        val hits = YmgalRepository.searchExactScored(keyword)
            .filter { it.second >= YmgalRepository.SCORE_SAME_NAME && gidOf(it.first) > 0 }
        if (hits.isEmpty()) return null
        val top = hits.maxOf { it.second }
        // 最高分有两部不同的作品（比如原版和重制版同名）就拿不准，不认
        return hits.filter { it.second == top }.distinctBy { gidOf(it.first) }.singleOrNull()?.first
    }

    // ============================================================
    // 第一步：找游戏
    // ============================================================

    fun discover(
        roots: List<File>,
        detect: (File) -> EngineType = ::detectEngine,
    ): Discovery {
        val found = ArrayList<Found>()
        val missing = ArrayList<String>()
        val seen = HashSet<String>()
        var visited = 0
        var truncated = false
        val rootKeys = roots.map { canonical(it) }.toSet()
        for (root in roots) {
            if (!root.isDirectory) {
                missing += root.path
                continue
            }
            val queue = ArrayDeque<Pair<File, Int>>()
            queue.addLast(root to 0)
            while (queue.isNotEmpty()) {
                val (dir, depth) = queue.removeFirst()
                if (!seen.add(canonical(dir))) continue
                if (visited >= MAX_DIRS) {
                    truncated = true
                    break
                }
                visited++
                val engine = detect(dir)
                if (engine == EngineType.PC) {
                    // 先记下，但还要往里找（见 resolvePc）
                    found += Found(dir, engine)
                } else if (engine != EngineType.UNKNOWN) {
                    found += Found(dir, engine)
                    continue
                }
                if (depth >= MAX_DEPTH) continue
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                children
                    .filter { it.isDirectory && !shouldSkip(it.name) && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
                    .sortedBy { it.name.lowercase() }
                    .forEach { queue.addLast(it to depth + 1) }
            }
            if (truncated) break
        }
        return Discovery(resolvePc(found, rootKeys), missing, truncated)
    }

    /**
     * 决定认出来的 PC 文件夹留哪些（结果保持 [found] 原来的顺序）：
     * - PC 文件夹里面还找到了别的引擎的游戏：它只是放游戏的上层目录，不算
     * - 用户选的扫描目录本身是 PC，但里面还找到了游戏：同上，不算
     * - 其余的就是一个 PC 游戏，它里面的 PC 子目录（工具、启动器）不再单算
     */
    private fun resolvePc(found: List<Found>, rootKeys: Set<String>): List<Found> {
        if (found.none { it.engine == EngineType.PC }) return found
        val keys = found.map { canonical(it.dir) }
        fun inside(i: Int, j: Int): Boolean =
            i != j && keys[i].startsWith(keys[j] + File.separator)
        val dropped = BooleanArray(found.size)
        for (j in found.indices) {
            if (found[j].engine != EngineType.PC) continue
            val kids = found.indices.filter { inside(it, j) }
            if (kids.isEmpty()) continue
            if (keys[j] in rootKeys || kids.any { found[it].engine != EngineType.PC }) dropped[j] = true
        }
        for (i in found.indices) {
            if (dropped[i] || found[i].engine != EngineType.PC) continue
            val underKeptPc = found.indices.any { j ->
                !dropped[j] && found[j].engine == EngineType.PC && inside(i, j)
            }
            if (underKeptPc) dropped[i] = true
        }
        return found.filterIndexed { i, _ -> !dropped[i] }
    }

    private fun detectEngine(dir: File): EngineType =
        runCatching { GameScanner.scan(dir).engine }.getOrDefault(EngineType.UNKNOWN)

    private fun shouldSkip(name: String): Boolean =
        name.startsWith(".") || name.lowercase() in SKIP_DIRS

    // ============================================================
    // 第二步：对上号
    // ============================================================

    suspend fun run(
        roots: List<File>,
        store: Store = LiveStore,
        lookup: suspend (String) -> GameItem? = { ymgalLookup(it) },
        detect: (File) -> EngineType = ::detectEngine,
    ): Report = withContext(Dispatchers.IO) {
        val disc = discover(roots, detect)
        val rootKeys = roots.map { canonical(it) }.toSet()

        val byGid = LinkedHashMap<Long, LibraryEntry>()
        store.entries().forEach { byGid[it.gid] = it }
        val pathOwner = HashMap<String, Long>()
        byGid.values.forEach { e ->
            e.localPath?.takeIf { it.isNotBlank() }?.let { pathOwner[canonical(File(it))] = e.gid }
        }

        val outcomes = ArrayList<Outcome>()
        var lookups = 0
        var lookupLimited = false

        for (f in disc.found) {
            val path = canonical(f.dir)
            val ownerGid = pathOwner[path]
            val owner = ownerGid?.let { byGid[it] }
            if (owner != null) {
                outcomes += Outcome.AlreadyLinked(f.dir, owner.gid, owner.name)
                continue
            }

            val names = candidateNames(f.dir, rootKeys)
            var target: LibraryEntry? = matchInLibrary(names, byGid.values)
            var isNew = false

            if (target == null) {
                var item: GameItem? = null
                for (kw in names) {
                    if (lookups >= MAX_ONLINE_LOOKUPS) {
                        lookupLimited = true
                        break
                    }
                    lookups++
                    item = try {
                        lookup(kw)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 写日志本身失败（比如单元测试里没有系统日志）也不能让扫描中断
                        runCatching { AppLog.w("扫描：查名字失败 " + kw, e) }
                        null
                    }
                    if (item != null) break
                }
                val gid = item?.let { gidOf(it) }?.takeIf { it > 0 }
                if (item == null || gid == null) {
                    // v1.7.5（用户选 X）：认不出也加入游戏库，免得「扫到了却没加进来」。
                    // 编号用名字算出的负数：同名文件夹每次都得到同一个编号，重复扫描不会加两遍；
                    // 负数没有月幕详情页，界面上不会往详情页跳。
                    val title = names.firstOrNull() ?: cleanName(f.dir.name)
                    val localGid = GameNameMatch.localOnlyGid(title)
                    val old = byGid[localGid]
                    val oldPath = old?.localPath?.takeIf { it.isNotBlank() }
                    if (old != null && oldPath != null && canonical(File(oldPath)) != path && File(oldPath).isDirectory) {
                        outcomes += Outcome.Conflict(f.dir, old.gid, old.name, oldPath)
                        continue
                    }
                    val entry = old ?: LibraryEntry(gid = localGid, name = title, status = PlayStatus.NONE)
                    if (old == null) store.add(entry)
                    store.link(localGid, f.dir.absolutePath, f.engine.name, entry)
                    byGid[localGid] = entry.copy(localPath = f.dir.absolutePath, localEngine = f.engine.name)
                    pathOwner[path] = localGid
                    outcomes += Outcome.Unmatched(f.dir, f.engine, localGid, entry.name)
                    continue
                }
                target = byGid[gid] ?: newEntry(gid, item, f.dir.name).also { isNew = true }
            }

            val t = target
            val existing = t.localPath?.takeIf { it.isNotBlank() }
            if (existing != null && canonical(File(existing)) != path && File(existing).isDirectory) {
                outcomes += Outcome.Conflict(f.dir, t.gid, t.name, existing)
                continue
            }

            if (isNew) store.add(t)
            store.link(t.gid, f.dir.absolutePath, f.engine.name, t)
            byGid[t.gid] = t.copy(localPath = f.dir.absolutePath, localEngine = f.engine.name)
            pathOwner[path] = t.gid
            outcomes += if (isNew) {
                Outcome.Added(f.dir, t.gid, t.name)
            } else {
                Outcome.Linked(f.dir, t.gid, t.name)
            }
        }

        Report(disc.missingRoots, outcomes, disc.truncated, lookupLimited)
    }

    /** 在游戏库里按名字找；同名的有好几部就拿不准，不认 */
    private fun matchInLibrary(names: List<String>, entries: Collection<LibraryEntry>): LibraryEntry? {
        for (n in names) {
            val key = normalize(n)
            if (key.isEmpty()) continue
            val hits = entries.filter { e -> key == normalize(e.name) || key == normalize(cleanName(e.name)) }
            if (hits.size == 1) return hits.single()
        }
        return null
    }

    /**
     * 能拿来认游戏的名字，按可信度排序：
     * 文件夹名（去掉后缀）→ 文件夹原名 → 上一层文件夹的名字（不是用户选的那层时）。
     * 太常见的名字（data、game…）不用。
     */
    internal fun candidateNames(dir: File, rootKeys: Set<String> = emptySet()): List<String> {
        val out = ArrayList<String>()
        fun addFrom(name: String) {
            if (name.isBlank() || name.lowercase() in GENERIC_NAMES) return
            out += cleanName(name)
            out += name.trim()
        }
        addFrom(dir.name)
        val parent = dir.parentFile
        if (parent != null && canonical(parent) !in rootKeys) addFrom(parent.name)
        return out.filter { normalize(it).length >= 2 }.distinctBy { normalize(it) }
    }

    private val BRACKETS = Regex("""\[[^\]]*]|【[^】]*】|\([^)]*\)|（[^）]*）""")
    private val NOISE = Regex(
        """(?i)官方中文版?|简体中文版?|繁体中文版?|中文版|汉化硬盘版|汉化版|硬盘版|汉化|简中|繁中|完整版|免安装版?|绿色版|\bv\d+(\.\d+)*\b|\bver\.?\s*\d+(\.\d+)*|\bchs\b|\bcht\b"""
    )

    /** 去掉括号里的东西和「汉化版」「硬盘版」「v1.02」这类后缀 */
    internal fun cleanName(raw: String): String {
        val s = raw.replace('_', ' ')
            .replace(BRACKETS, " ")
            .replace(NOISE, " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '.', '·', '~', '+', '&')
        return s.ifBlank { raw.trim() }
    }

    /** 比名字用：全角转半角、小写，只留字母和数字 */
    internal fun normalize(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .lowercase()
            .filter { it.isLetterOrDigit() }

    internal fun gidOf(item: GameItem): Long = if (item.gid > 0) item.gid else item.id

    private fun newEntry(gid: Long, item: GameItem, fallback: String): LibraryEntry =
        LibraryEntry(
            gid = gid,
            name = listOf(item.mainName, item.chineseName, item.name)
                .firstOrNull { !it.isNullOrBlank() } ?: fallback,
            coverUrl = item.mainImg?.takeIf { it.isNotBlank() },
            releaseDate = item.releaseDate?.takeIf { it.isNotBlank() },
            orgName = item.orgName?.takeIf { it.isNotBlank() },
            status = PlayStatus.NONE,
        )

    private fun canonical(f: File): String =
        runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
}
