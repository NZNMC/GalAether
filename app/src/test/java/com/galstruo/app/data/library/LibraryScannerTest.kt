package com.galstruo.app.data.library

import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.engine.EngineType
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 游戏库「扫描」的测试。
 *
 * 用临时文件夹模拟手机存储；放了 [MARK] 文件的文件夹就当成「认得出引擎的游戏」，
 * 游戏库和联网查名字都用假的，不碰真实数据也不联网。
 */
class LibraryScannerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val engine: EngineType = EngineType.values().first { it != EngineType.UNKNOWN }
    private val detect: (File) -> EngineType =
        { d -> if (File(d, MARK).isFile) engine else EngineType.UNKNOWN }

    private fun game(parent: File, name: String): File {
        val d = File(parent, name)
        d.mkdirs()
        File(d, MARK).writeText("x")
        return d
    }

    private fun dir(parent: File, name: String): File = File(parent, name).apply { mkdirs() }

    private class FakeStore(initial: List<LibraryEntry> = emptyList()) : LibraryScanner.Store {
        val map = LinkedHashMap<Long, LibraryEntry>().apply { initial.forEach { put(it.gid, it) } }
        val added = mutableListOf<LibraryEntry>()
        val links = mutableListOf<Triple<Long, String, String>>()

        override fun entries(): List<LibraryEntry> = map.values.toList()
        override fun add(entry: LibraryEntry) {
            added += entry
            if (entry.gid !in map) map[entry.gid] = entry
        }
        override fun link(gid: Long, path: String, engine: String, seed: LibraryEntry) {
            links += Triple(gid, path, engine)
            val base = map[gid] ?: seed
            map[gid] = base.copy(localPath = path, localEngine = engine)
        }
    }

    private fun scan(
        roots: List<File>,
        store: FakeStore,
        lookup: suspend (String) -> GameItem? = { null },
    ): LibraryScanner.Report = runBlocking { LibraryScanner.run(roots, store, lookup, detect) }

    // ============================================================
    // 找游戏
    // ============================================================

    @Test
    fun findsNestedGamesButNotInsideAGame() {
        val root = tmp.newFolder("root")
        val a = game(dir(root, "a"), "GameA")
        game(a, "sub")                                   // 游戏自己的子目录，不能算另一个游戏
        game(dir(dir(root, "b"), "c"), "GameB")          // 第 3 层，能找到
        game(dir(dir(dir(root, "d1"), "d2"), "d3"), "TooDeep") // 第 4 层，太深
        val names = LibraryScanner.discover(listOf(root), detect).found.map { it.dir.name }.toSet()
        assertEquals(setOf("GameA", "GameB"), names)
    }

    @Test
    fun skipsHiddenAndSystemFolders() {
        val root = tmp.newFolder("root")
        game(dir(root, ".hidden"), "G1")
        game(dir(root, "Android"), "G2")
        game(root, "G3")
        val names = LibraryScanner.discover(listOf(root), detect).found.map { it.dir.name }
        assertEquals(listOf("G3"), names)
    }

    @Test
    fun missingRootIsReportedNotCrashed() {
        val gone = File(tmp.root, "nope")
        val disc = LibraryScanner.discover(listOf(gone), detect)
        assertTrue(disc.found.isEmpty())
        assertEquals(listOf(gone.path), disc.missingRoots)
    }

    @Test
    fun rootThatIsItselfAGameIsFound() {
        val root = game(tmp.root, "千恋万花")
        val disc = LibraryScanner.discover(listOf(root), detect)
        assertEquals(listOf("千恋万花"), disc.found.map { it.dir.name })
    }

    @Test
    fun stopsAfterTooManyFolders() {
        val root = tmp.newFolder("root")
        repeat(LibraryScanner.MAX_DIRS + 5) { dir(root, "f%05d".format(it)) }
        val disc = LibraryScanner.discover(listOf(root), detect)
        assertTrue(disc.truncated)
    }

    @Test
    fun sameFolderSelectedTwiceCountsOnce() {
        val root = tmp.newFolder("root")
        game(root, "GameA")
        val disc = LibraryScanner.discover(listOf(root, root), detect)
        assertEquals(1, disc.found.size)
    }

    // ============================================================
    // 对上号
    // ============================================================

    @Test
    fun folderAlreadyLinkedIsLeftAlone() {
        val root = tmp.newFolder("root")
        val g = game(root, "随便什么名字")
        val store = FakeStore(listOf(LibraryEntry(gid = 1, name = "千恋万花", localPath = g.absolutePath)))
        val asked = mutableListOf<String>()
        val r = scan(listOf(root), store) { asked += it; null }
        assertTrue(r.outcomes.single() is LibraryScanner.Outcome.AlreadyLinked)
        assertTrue(store.links.isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun linksToLibraryEntryWithSameNameIgnoringSuffix() {
        val root = tmp.newFolder("root")
        val g = game(root, "千恋万花 [汉化硬盘版]")
        val store = FakeStore(listOf(LibraryEntry(gid = 7, name = "千恋万花", rating = 9, note = "好玩")))
        val asked = mutableListOf<String>()
        val r = scan(listOf(root), store) { asked += it; null }
        val o = r.outcomes.single()
        assertTrue(o is LibraryScanner.Outcome.Linked)
        assertEquals(7L, (o as LibraryScanner.Outcome.Linked).gid)
        assertEquals(listOf(Triple(7L, g.absolutePath, engine.name)), store.links)
        assertTrue("对上号了就不该再去网上查", asked.isEmpty())
        assertTrue("已有的游戏不能被重新添加", store.added.isEmpty())
        assertEquals(9, store.map[7]!!.rating)
        assertEquals("好玩", store.map[7]!!.note)
    }

    @Test
    fun nameOnlyContainedIsNotAMatch() {
        val root = tmp.newFolder("root")
        game(root, "命运石之门")
        val store = FakeStore(listOf(LibraryEntry(gid = 3, name = "命运石之门 比翼恋理のだーりん")))
        val r = scan(listOf(root), store)
        val o = r.outcomes.single()
        assertTrue(o is LibraryScanner.Outcome.Unmatched)
        // 不能关联到「比翼恋理」那部上，只能作为未识别条目单独加入
        assertTrue(store.links.none { it.first == 3L })
        assertTrue((o as LibraryScanner.Outcome.Unmatched).gid < 0)
    }

    @Test
    fun twoLibraryEntriesWithSameNameIsTooUnsure() {
        val root = tmp.newFolder("root")
        game(root, "Clannad")
        val store = FakeStore(listOf(LibraryEntry(gid = 1, name = "CLANNAD"), LibraryEntry(gid = 2, name = "clannad")))
        val r = scan(listOf(root), store)
        assertTrue(r.outcomes.single() is LibraryScanner.Outcome.Unmatched)
    }

    @Test
    fun addsNewEntryFromOnlineLookup() {
        val root = tmp.newFolder("root")
        val g = game(root, "サクラノ詩")
        val store = FakeStore()
        val item = GameItem(gid = 100, mainName = "サクラノ詩", mainImg = "https://x/c.jpg", orgName = "枕")
        val asked = mutableListOf<String>()
        val r = scan(listOf(root), store) { asked += it; if (it == "サクラノ詩") item else null }
        val o = r.outcomes.single()
        assertTrue(o is LibraryScanner.Outcome.Added)
        assertEquals(listOf("サクラノ詩"), asked)
        val e = store.added.single()
        assertEquals(100L, e.gid)
        assertEquals("サクラノ詩", e.name)
        assertEquals("https://x/c.jpg", e.coverUrl)
        assertEquals("枕", e.orgName)
        assertEquals(PlayStatus.NONE, e.status)
        assertEquals(listOf(Triple(100L, g.absolutePath, engine.name)), store.links)
    }

    @Test
    fun onlineHitAlreadyInLibraryIsLinkedNotAdded() {
        val root = tmp.newFolder("root")
        game(root, "サクラノ詩")
        val store = FakeStore(listOf(LibraryEntry(gid = 200, name = "Sakura no Uta")))
        val r = scan(listOf(root), store) { GameItem(id = 200, name = "サクラノ詩") }
        assertTrue(r.outcomes.single() is LibraryScanner.Outcome.Linked)
        assertTrue(store.added.isEmpty())
        assertEquals(200L, store.links.single().first)
    }

    @Test
    fun onlineHitWithoutIdIsIgnored() {
        val root = tmp.newFolder("root")
        game(root, "某游戏")
        val store = FakeStore()
        val r = scan(listOf(root), store) { GameItem(name = "某游戏") }
        val o = r.outcomes.single()
        assertTrue(o is LibraryScanner.Outcome.Unmatched)
        // Q4=X: unmatched folders are still added, but only as a local-only entry (negative gid),
        // never linked to gid 0 or to the id-less online hit.
        assertTrue((o as LibraryScanner.Outcome.Unmatched).gid < 0)
        assertEquals(1, store.added.size)
        assertTrue(store.added.single().gid < 0)
        assertTrue(store.links.none { it.first >= 0L })
    }

    @Test
    fun gameLinkedToAnotherExistingFolderIsNotChanged() {
        val root = tmp.newFolder("root")
        val other = tmp.newFolder("elsewhere")
        game(root, "白色相簿2")
        val store = FakeStore(listOf(LibraryEntry(gid = 5, name = "白色相簿2", localPath = other.absolutePath)))
        val r = scan(listOf(root), store)
        val o = r.outcomes.single()
        assertTrue(o is LibraryScanner.Outcome.Conflict)
        assertEquals(other.absolutePath, (o as LibraryScanner.Outcome.Conflict).existingPath)
        assertTrue(store.links.isEmpty())
        assertEquals(other.absolutePath, store.map[5]!!.localPath)
    }

    @Test
    fun oldFolderThatNoLongerExistsIsReplaced() {
        val root = tmp.newFolder("root")
        val g = game(root, "白色相簿2")
        val gone = File(tmp.root, "deleted").absolutePath
        val store = FakeStore(listOf(LibraryEntry(gid = 5, name = "白色相簿2", localPath = gone)))
        val r = scan(listOf(root), store)
        assertTrue(r.outcomes.single() is LibraryScanner.Outcome.Linked)
        assertEquals(g.absolutePath, store.map[5]!!.localPath)
    }

    @Test
    fun sameGameFoundTwiceKeepsFirstFolder() {
        val root = tmp.newFolder("root")
        val first = game(dir(root, "a"), "サクラノ詩")
        game(dir(root, "b"), "サクラノ詩")
        val store = FakeStore()
        val r = scan(listOf(root), store) { GameItem(gid = 100, mainName = "サクラノ詩") }
        assertTrue(r.outcomes[0] is LibraryScanner.Outcome.Added)
        assertTrue(r.outcomes[1] is LibraryScanner.Outcome.Conflict)
        assertEquals(1, store.added.size)
        assertEquals(first.absolutePath, store.map[100]!!.localPath)
    }

    @Test
    fun scanningAgainChangesNothing() {
        val root = tmp.newFolder("root")
        game(root, "サクラノ詩")
        game(root, "千恋万花")
        val store = FakeStore(listOf(LibraryEntry(gid = 7, name = "千恋万花")))
        val lookup: suspend (String) -> GameItem? = { if (it == "サクラノ詩") GameItem(gid = 100, mainName = it) else null }
        scan(listOf(root), store, lookup)
        val linksAfterFirst = store.links.size
        val r2 = scan(listOf(root), store, lookup)
        assertEquals(2, r2.already)
        assertEquals(linksAfterFirst, store.links.size)
    }

    @Test
    fun lookupThatFailsDoesNotStopTheScan() {
        val root = tmp.newFolder("root")
        game(root, "甲游戏")
        game(root, "乙游戏")
        val store = FakeStore()
        val r = scan(listOf(root), store) {
            if (it == "甲游戏") throw RuntimeException("断网") else GameItem(gid = 9, mainName = "乙游戏")
        }
        assertEquals(1, r.unmatched.size)
        assertEquals(1, r.added)
    }

    @Test
    fun onlineLookupsAreLimited() {
        val root = tmp.newFolder("root")
        repeat(LibraryScanner.MAX_ONLINE_LOOKUPS + 5) { game(root, "作品%03d".format(it)) }
        val store = FakeStore()
        var count = 0
        val r = scan(listOf(root), store) { count++; null }
        assertEquals(LibraryScanner.MAX_ONLINE_LOOKUPS, count)
        assertTrue(r.lookupLimited)
        assertEquals(LibraryScanner.MAX_ONLINE_LOOKUPS + 5, r.unmatched.size)
    }

    @Test
    fun unmatchedFolderIsAddedAsLocalOnlyEntry() {
        val root = tmp.newFolder("root")
        val g = game(root, "某个冷门游戏 汉化版")
        val store = FakeStore()
        val r = scan(listOf(root), store)
        val o = r.outcomes.single() as LibraryScanner.Outcome.Unmatched
        assertTrue(o.gid < 0)
        assertEquals("某个冷门游戏", o.name)
        val e = store.added.single()
        assertEquals(o.gid, e.gid)
        assertEquals("某个冷门游戏", e.name)
        assertEquals(GameNameMatch.localOnlyGid("某个冷门游戏"), e.gid)
        assertEquals(listOf(Triple(o.gid, g.absolutePath, engine.name)), store.links)
    }

    @Test
    fun unmatchedFolderIsNotAddedTwice() {
        val root = tmp.newFolder("root")
        game(root, "某个冷门游戏")
        val store = FakeStore()
        scan(listOf(root), store)
        val r2 = scan(listOf(root), store)
        assertEquals(1, r2.already)
        assertEquals(1, store.added.size)
        assertTrue(r2.unmatched.isEmpty())
    }

    @Test
    fun unmatchedGenericFolderUsesParentName() {
        val root = tmp.newFolder("root")
        val parent = dir(root, "冷门游戏甲")
        game(parent, "game")
        val store = FakeStore()
        val r = scan(listOf(root), store)
        val o = r.outcomes.single() as LibraryScanner.Outcome.Unmatched
        assertEquals("冷门游戏甲", o.name)
        assertTrue(o.gid < 0)
    }

    // ============================================================
    // 名字处理
    // ============================================================

    @Test
    fun cleanNameStripsCommonSuffixes() {
        assertEquals("千恋万花", LibraryScanner.cleanName("千恋万花 汉化硬盘版"))
        assertEquals("Summer Pockets", LibraryScanner.cleanName("Summer Pockets v1.02 chs"))
        assertEquals("素晴日", LibraryScanner.cleanName("【汉化】素晴日（完整版）"))
        assertEquals("Rewrite", LibraryScanner.cleanName("Rewrite_[Key]"))
        assertEquals("[汉化]", LibraryScanner.cleanName("[汉化]"))
    }

    @Test
    fun normalizeIgnoresWidthCaseAndPunctuation() {
        assertEquals("summerpockets", LibraryScanner.normalize("Ｓｕｍｍｅｒ Pockets！"))
        assertEquals(LibraryScanner.normalize("白色相簿2"), LibraryScanner.normalize("白色相簿 ２"))
    }

    @Test
    fun genericFolderNameUsesParentName() {
        val root = tmp.newFolder("root")
        val g = dir(dir(root, "千恋万花"), "game")
        val names = LibraryScanner.candidateNames(g, setOf(root.canonicalPath))
        assertTrue(names.contains("千恋万花"))
        assertFalse(names.any { it.equals("game", ignoreCase = true) })
    }

    @Test
    fun selectedFolderNameIsNotUsedAsGameName() {
        val root = tmp.newFolder("我的游戏")
        val g = dir(root, "千恋万花")
        assertEquals(listOf("千恋万花"), LibraryScanner.candidateNames(g, setOf(root.canonicalPath)))
    }

    @Test
    fun gidOfPrefersGid() {
        assertEquals(7L, LibraryScanner.gidOf(GameItem(id = 7)))
        assertEquals(9L, LibraryScanner.gidOf(GameItem(id = 7, gid = 9)))
    }

    // ============================================================
    // 给用户看的话
    // ============================================================

    @Test
    fun summaryWhenNothingFound() {
        val s = LibraryScanner.Report(emptyList(), emptyList(), false, false).summary()
        assertTrue(s.contains("没在这些文件夹里找到能玩的游戏"))
        assertTrue(s.contains("解压"))
    }

    @Test
    fun summaryMentionsEveryKind() {
        val outcomes = listOf(
            LibraryScanner.Outcome.Added(File("A"), 1, "A"),
            LibraryScanner.Outcome.Linked(File("B"), 2, "B"),
            LibraryScanner.Outcome.AlreadyLinked(File("C"), 3, "C"),
            LibraryScanner.Outcome.Conflict(File("D"), 4, "D", "/x"),
            LibraryScanner.Outcome.Unmatched(File("甲"), engine),
        )
        val s = LibraryScanner.Report(listOf("/gone"), outcomes, true, true).summary()
        assertTrue(s, s.contains("找到 5 个游戏"))
        assertTrue(s, s.contains("新加入游戏库 1 个"))
        assertTrue(s, s.contains("和游戏库里已有的游戏对上 1 个"))
        assertTrue(s, s.contains("之前就加过 1 个"))
        assertTrue(s, s.contains("「甲」"))
        assertTrue(s, s.contains("长按"))
        assertTrue(s, s.contains("已经关联了别的文件夹"))
        assertTrue(s, s.contains("1 个文件夹打不开"))
        assertTrue(s, s.contains("只扫了一部分"))
        assertTrue(s, s.contains("没去网上查"))
        for (word in listOf("gid", "null", "Exception", "path", "/x")) {
            assertFalse("不能出现技术词：" + word, s.contains(word))
        }
    }

    @Test
    fun summaryListsAtMostFiveUnknownNames() {
        val outcomes = (1..7).map { LibraryScanner.Outcome.Unmatched(File("未知" + it), engine) }
        val s = LibraryScanner.Report(emptyList(), outcomes, false, false).summary()
        assertTrue(s.contains("「未知5」"))
        assertFalse(s.contains("「未知6」"))
        assertTrue(s.contains(" 等"))
        assertFalse(s.contains("没有改动"))
        assertFalse(s.contains("打不开"))
    }

    // ============================================================
    // PC（只认出 .exe）的文件夹
    // ============================================================

    /** 放了 [MARK] 的算原生引擎游戏，放了 [PC_MARK] 的算 PC */
    private val pcDetect: (File) -> EngineType = { d ->
        when {
            File(d, MARK).isFile -> engine
            File(d, PC_MARK).isFile -> EngineType.PC
            else -> EngineType.UNKNOWN
        }
    }

    private fun pc(parent: File, name: String): File {
        val d = File(parent, name)
        d.mkdirs()
        File(d, PC_MARK).writeText("x")
        return d
    }

    @Test
    fun pcRootWithGamesInsideIsOnlyAContainer() {
        val root = pc(tmp.root, "Download")              // 根目录里有个安装包
        game(root, "GameA")
        pc(root, "PcGame")
        val found = LibraryScanner.discover(listOf(root), pcDetect).found
        assertEquals(listOf("GameA", "PcGame"), found.map { it.dir.name })
        assertEquals(EngineType.PC, found[1].engine)
    }

    @Test
    fun pcFolderHoldingEngineGameIsDropped() {
        val root = tmp.newFolder("root")
        val stash = pc(root, "stash")                    // 不是根目录，但里面是原生游戏
        game(stash, "GameA")
        val names = LibraryScanner.discover(listOf(root), pcDetect).found.map { it.dir.name }
        assertEquals(listOf("GameA"), names)
    }

    @Test
    fun pcGameKeepsItsToolFoldersInside() {
        val root = tmp.newFolder("root")
        val g = pc(root, "PcGame")
        pc(g, "tools")                                   // 游戏自带的工具 exe，不能算另一个游戏
        pc(dir(g, "redist"), "launcher")
        val found = LibraryScanner.discover(listOf(root), pcDetect).found
        assertEquals(listOf("PcGame"), found.map { it.dir.name })
    }

    @Test
    fun pcRootWithNothingInsideIsAGame() {
        val root = pc(tmp.root, "MyPcGame")
        dir(root, "save")
        val found = LibraryScanner.discover(listOf(root), pcDetect).found
        assertEquals(listOf("MyPcGame"), found.map { it.dir.name })
        assertEquals(EngineType.PC, found.single().engine)
    }

    @Test
    fun engineGameStillStopsDescending() {
        val root = tmp.newFolder("root")
        val g = game(root, "GameA")
        pc(g, "tools")                                   // 原生游戏里的 exe 子目录不能单算
        val names = LibraryScanner.discover(listOf(root), pcDetect).found.map { it.dir.name }
        assertEquals(listOf("GameA"), names)
    }

    companion object {
        const val MARK = "game.marker"
        const val PC_MARK = "pc.marker"
    }
}
