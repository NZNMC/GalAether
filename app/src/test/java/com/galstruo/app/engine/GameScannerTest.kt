package com.galstruo.app.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * `GameScanner` 的判定优先级测试。
 *
 * ## 为什么这个测试很重要
 *
 * 引擎识别错了，用户看到的不是「识别失败」，而是**「引擎启动后黑屏」**
 * 或者**「认出了但玩不了」**。这种 bug 比崩溃更难排查 ——
 * 崩溃至少有堆栈，误判只有一个不工作的窗口。
 *
 * ## 测什么
 *
 * 每个用例都在临时目录里造出**某个引擎的特征文件组合**，
 * 然后断言扫描器给出正确的引擎。
 *
 * 重点覆盖：
 * 1. 每个主流引擎的正向识别
 * 2. **容易互相抢的判定**（System35 vs System4、KRKR vs WebOther）
 * 3. 认不出来时返回 UNKNOWN 而不是瞎猜
 */
class GameScannerTest {
    @Test fun rendererRetryPreservesTheTrialProgramAndLanguage() {
        val dir = dir("Game.exe","Other.exe")
        val game = com.galstruo.app.data.library.LibraryEntry(localPath = dir.path, pcExe = "Other.exe")
        val (resolvedRoot,automatic) = EngineDispatcher.resolveEntry(dir,null,game.pcExe,null)
        val pinned = File(automatic.launchTarget).relativeTo(resolvedRoot).invariantSeparatorsPath
        assertEquals("Game.exe", pinned)
        assertEquals(automatic.launchTarget, EngineDispatcher.resolveEntry(dir,"PC",pinned,null).second.launchTarget)
        val trial = LaunchPlan(EngineType.PC,"Game.exe","zh_CN",windowed = true)
        val actual = trial.withGraphics(3)
        assertEquals(3,actual.graphicsMode)
        assertFalse(actual.windowed)
        val attempts = GameCompatibility.inspect(actual.applyTo(game)).plans
        val retry = attempts.first { it.graphicsMode == 2 && it.engine == EngineType.PC }
        assertEquals("Game.exe",retry.file)
        assertEquals("zh_CN",retry.locale)
        assertEquals("Other.exe",game.pcExe)
        assertEquals(0,actual.withGraphics(0).graphicsMode)
    }

    @Test fun automaticEntryUsesOneNestedGameButDoesNotGuessBetweenSiblings() {
        val root = dir("tools/Setup.exe", "Summer/Game.exe", "unins000.exe")
        val (mount, first) = EngineDispatcher.resolveEntry(root,null,null,null)
        assertEquals(root.canonicalFile,mount)
        assertEquals(EngineType.PC,first.engine)
        assertEquals(File(root,"Summer/Game.exe").canonicalPath,first.launchTarget)
        File(root,"Winter").mkdir()
        File(root,"Winter/Game.exe").writeText("fixture")
        assertNull(GameScanner.pickPcExe(root))
        assertEquals(EngineType.UNKNOWN,EngineDispatcher.resolveEntry(root,null,null,null).second.engine)
        assertTrue(runCatching { EngineDispatcher.resolveEntry(root,"PC",null,null) }.exceptionOrNull() is java.io.IOException)
        val selected = EngineDispatcher.resolveEntry(root,"PC","Winter/Game.exe",null)
        assertEquals(File(root,"Winter/Game.exe").canonicalPath,selected.second.launchTarget)
    }

    @Test fun doctorAndLauncherAgreeOnNestedEntriesAndIgnoreTools() {
        val root = dir("本体/Disc1/Game/开始游戏.xp3", "tools/archive/Game.exe")
        val game = com.galstruo.app.data.library.LibraryEntry(localPath = root.path)
        val trial = GameCompatibility.inspect(game).plans.single()
        assertEquals("本体/Disc1/Game/开始游戏.xp3", trial.file)
        val auto = EngineDispatcher.resolveEntry(root, null, null, null)
        val manual = EngineDispatcher.resolveEntry(root, trial.mode, null, trial.file)
        assertEquals(auto.first, manual.first)
        assertEquals(auto.second.launchTarget, manual.second.launchTarget)
        assertEquals(EngineType.KIRIKIRI, auto.second.engine)
        assertNull(GameScanner.pickPcExe(root))
        val pc = dir("manual/Readme.exe", "G/Win64/bin/Play.exe")
        assertEquals(File(pc, "G/Win64/bin/Play.exe").canonicalPath,
            EngineDispatcher.resolveEntry(pc, null, null, null).second.launchTarget)
        File(pc,"Other").mkdir()
        File(pc,"Other/nscript.dat").writeText("game")
        assertEquals(EngineType.UNKNOWN, EngineDispatcher.resolveEntry(pc, null, null, null).second.engine)
    }

    @Test fun matchWebHostsAndKeepLegacyRpgOutOfTheMvRuntime() {
        val vn = dir("Game.exe", "resources/app/www/index.html", "resources/app/www/globalData.vndata")
        assertEquals(EngineType.VN, GameScanner.scan(vn).engine)
        val tyrano = dir("Game.exe","www/index.html","www/tyrano/tyrano.js")
        assertEquals(EngineType.TYRANO, GameScanner.scan(tyrano).engine)
        val multiple = dir("www/index.html", "www/js/rmmz_core.js", "game/index.html", "game/tyrano/tyrano.js")
        assertEquals(EngineType.UNKNOWN, EngineDispatcher.resolveEntry(multiple, null, null, null).second.engine)
        val nested = dir("Bundle/www/index.html", "Bundle/www/js/rmmz_core.js",
            "Bundle/game/index.html", "Bundle/game/tyrano/tyrano.js", "Bundle/Game.exe")
        assertTrue(EngineDispatcher.resolveEntry(nested, null, null, null).second.multipleGames)
        assertTrue(GameCompatibility.inspect(com.galstruo.app.data.library.LibraryEntry(localPath = nested.path)).plans.isEmpty())
        File(nested, "Another").mkdir()
        File(nested, "Another/0.txt").writeText("fixture")
        assertTrue(GameScanner.locate(nested).second.multipleGames)
        assertTrue(GameCompatibility.inspect(com.galstruo.app.data.library.LibraryEntry(localPath = nested.path)).plans.isEmpty())
        val mixed = dir("root.pfs", "data.xp3")
        val kr = GameCompatibility.inspect(com.galstruo.app.data.library.LibraryEntry(localPath = mixed.path))
            .plans.single { it.engine == EngineType.KIRIKIRI }
        assertEquals(EngineType.KIRIKIRI, EngineDispatcher.resolveEntry(mixed, kr.mode, null, kr.file).second.engine)
        val legacy = dir("Game.rgss3a", "Game.exe")
        val plans = GameCompatibility.inspect(com.galstruo.app.data.library.LibraryEntry(localPath = legacy.path)).plans
        assertTrue(plans.isNotEmpty() && plans.all { it.engine == EngineType.PC })
        assertTrue(runCatching { EngineDispatcher.resolveEntry(legacy, null, null, null) }.exceptionOrNull() is java.io.IOException)
        assertEquals(EngineType.PC, EngineDispatcher.resolveEntry(legacy, "PC", "Game.exe", null).second.engine)
    }

    @Test fun missingChoicesNeverFallBackToAnotherGameOrSaveFolder() {
        val root = dir("Game.exe", "Story/开始游戏.xp3", "startup.tjs")
        val (saveRoot, entry) = EngineDispatcher.resolveEntry(root,"ANDROID","Game.exe","Story/开始游戏.xp3")
        assertEquals(File(root,"Story").canonicalFile,saveRoot)
        assertEquals("开始游戏.xp3",entry.launchTarget)
        assertEquals(EngineType.KIRIKIRI,EngineDispatcher.resolveEntry(root,null,null,null).second.engine)
        assertTrue(runCatching { EngineDispatcher.resolveEntry(root,"ANDROID",null,"lost.xp3") }.exceptionOrNull() is java.io.IOException)
        assertTrue(runCatching { EngineDispatcher.resolveEntry(root,"PC","old.exe",null) }.exceptionOrNull() is java.io.IOException)
        File(root,"Game.exe").writeText("")
        assertTrue(runCatching { EngineDispatcher.resolveEntry(root,"PC","Game.exe",null) }.exceptionOrNull() is java.io.IOException)
    }



    @get:Rule
    val tmp = TemporaryFolder()

    private fun dir(vararg files: String): File {
        val d = tmp.newFolder()
        files.forEach { path ->
            val f = File(d, path)
            f.parentFile?.mkdirs()
            f.writeText("x")
        }
        return d
    }

    private fun dirWithFolder(folder: String, vararg files: String): File {
        val d = tmp.newFolder()
        File(d, folder).mkdirs()
        files.forEach { path ->
            val f = File(d, path)
            f.parentFile?.mkdirs()
            f.writeText("x")
        }
        return d
    }

    // ============================================================
    // 主流引擎正向识别
    // ============================================================

    @Test
    fun `混合目录按游戏给出两套建议且试运行不会修改旧设置`() {
        val root = dir("启动游戏.XP3", "patch.xp3", "Game.exe", "unins000.exe", "简体中文.txt")
        val game = com.galstruo.app.data.library.LibraryEntry(localPath = root.path, pcLocale = "ja_JP")
        val report = GameCompatibility.inspect(game)
        assertEquals(EngineType.KIRIKIRI, report.plans.first().engine)
        assertEquals("启动游戏.XP3", report.plans.first().file)
        val chinese = report.plans.first { it.engine == EngineType.PC }
        assertEquals("Game.exe", chinese.file)
        assertEquals("zh_CN", chinese.applyTo(game).pcLocale)
        assertEquals(null, game.pcExe)
        assertEquals("ja_JP", game.pcLocale)
        assertTrue(report.plans.none { it.file == "unins000.exe" })
    }

    @Test
    fun `无效手选提示修复且不自动运行辅助程序`() {
        val root = dir("setup.exe", "voice.xp3", "patch.xp3")
        val game = com.galstruo.app.data.library.LibraryEntry(
            localPath = root.path, runMode = "ANDROID", krXp3 = "deleted.xp3")
        val report = GameCompatibility.inspect(game)
        assertTrue(report.issue != null)
        assertTrue(report.plans.isEmpty())
    }

    @Test
    fun `XP3索引里的启动脚本优先于误导性的包名`() {
        val root = dir("启动游戏.xp3", "data.xp3", "剧情.XP3", "bgm.xp3")
        val entry = GameScanner.pickKrEntry(root) {
            if (it.name == "剧情.XP3") """[{"n":"Startup.tjs","s":123,"d":false}]"""
            else """[{"n":"sample/startup.tjs"},{"n":"bg.jpg"}]"""
        }
        assertEquals("剧情.XP3", entry?.name)
    }

    @Test
    fun `无法读取特殊索引时识别中英文入口且避开素材包`() {
        for (name in listOf("启动游戏.XP3", "【开始游戏】中文版.xp3", "開始遊戲.xp3", "Start Game.xp3")) {
            val root = dir(name, "data.xp3", "patch.xp3", "voice01.xp3")
            assertEquals(name, GameScanner.pickKrEntry(root) { null }?.name)
        }
        assertEquals(null, GameScanner.pickKrEntry(dir("patch.xp3", "voice01.xp3", "bgm.xp3")) { null })
        assertEquals("startup.tjs", GameScanner.pickKrEntry(dir("startup.tjs", "data.xp3")) { "[]" }?.name)
    }

    @Test
    fun `手选XP3可进入子目录而不能越界或换成EXE`() {
        val root = dir("data.xp3", "补丁/汉化.XP3", "Game.exe")
        val picked = GameScanner.selectedLaunchFile(root, "补丁/汉化.XP3", "xp3")
        assertEquals(File(root, "补丁/汉化.XP3").canonicalFile, picked)
        assertTrue(picked!!.delete())
        assertEquals(null, GameScanner.selectedLaunchFile(root, "补丁/汉化.XP3", "xp3"))
        assertEquals(null, GameScanner.selectedLaunchFile(root, "Game.exe", "xp3"))
        assertEquals(null, GameScanner.selectedLaunchFile(root, "补丁/../data.xp3", "xp3"))
    }

    @Test
    fun `同名和体积排序不能让卸载器或引擎抢占启动入口`() {
        val d = tmp.newFolder("SiglusEngine")
        for (name in listOf("SiglusEngine", "游戏卸载", "Story_Uninstall", "アンインストール", "krkrZ", "engine64", "config", "BGI")) {
            File(d, "$name.exe").writeBytes(ByteArray(1024))
        }
        assertEquals(null, GameScanner.pickPcExe(d))
        File(d, "other.exe").writeBytes(ByteArray(4096))
        val main = File(d, "Story.exe").apply { writeText("x") }
        File(d, "Story_Data").mkdir()
        assertEquals(main, GameScanner.pickPcExe(d))
        assertEquals(main.absolutePath, GameScanner.scan(d).launchTarget)
    }

    @Test
    fun `手选子目录程序时不允许越界或悄悄改用另一个 EXE`() {
        val d = dir("game.exe", "中文 路径/启动.EXE", "story.txt")
        val other = dir("other.exe")
        val relative = "中文 路径/启动.EXE"
        assertEquals(File(d, relative).canonicalFile, GameScanner.selectedPcExe(d, relative))
        assertEquals(null, GameScanner.selectedPcExe(d, "../${other.name}/other.exe"))
        assertEquals(null, GameScanner.selectedPcExe(d, File(other, "other.exe").absolutePath))
        assertEquals(null, GameScanner.selectedPcExe(d, "story.txt"))
        File(d, relative).delete()
        assertEquals(null, GameScanner.selectedPcExe(d, relative))
    }

    @Test
    fun `识别后段才有剧本的 RealLive 包并拒绝越界目录`() {
        val d = dir("gameexe.ini", "SEEN.TXT", "RealLive.exe")
        val archive = File(d, "SEEN.TXT")
        val bytes = java.nio.ByteBuffer.allocate(80064).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bytes.putInt(9999 * 8, 80000)
        bytes.putInt(9999 * 8 + 4, 64)
        archive.writeBytes(bytes.array())
        assertEquals(EngineType.REALLIVE, GameScanner.scan(d).engine)
        bytes.putInt(9999 * 8 + 4, Int.MAX_VALUE)
        archive.writeBytes(bytes.array())
        // 损坏的包不交给原生引擎，也不应误启通用 RealLive 宿主。
        assertEquals(EngineType.UNKNOWN, GameScanner.scan(d).engine)
    }

    @Test
    fun `Siglus 可从 Data 下读取场景特征`() {
        val d = dir("Gameexe.ini", "Data/Scene.pck", "SiglusEngine.exe")
        assertEquals(EngineType.SIGLUS, GameScanner.scan(d).engine)
        assertEquals(null, GameScanner.pickPcExe(d))
        assertEquals("SiglusEngine.exe", GameScanner.selectedPcExe(d, "SiglusEngine.exe")?.name)
    }

    @Test
    fun `电脑模式和自动模式不把大型辅助程序误当游戏`() {
        val d = dir("Game.exe", "UnityCrashHandler64.exe", "Crashpad_Handler.exe", "vc_redist.x64.exe", "launcher.exe")
        File(d, "launcher.exe").writeBytes(ByteArray(1024))
        assertEquals(File(d, "Game.exe").absolutePath, GameScanner.scan(d).launchTarget)
        assertEquals(File(d, "Game.exe"), GameScanner.pickPcExe(d))
        val nested = dir("settings.exe", "Redist/helper.exe", "Story/Story.exe")
        assertEquals(File(nested, "Story/Story.exe"), GameScanner.pickPcExe(nested))
        assertEquals(null, GameScanner.pickPcExe(dir("Updater.exe", "unins000.exe", "vc_redist.x64.exe")))
    }

    @Test
    fun `识别 KiriKiri`() {
        val d = dir("data.xp3", "startup.tjs")
        assertEquals(EngineType.KIRIKIRI, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 KiriKiri（只有 xp3 没有 tjs）`() {
        val d = dir("game.xp3")
        assertEquals(EngineType.KIRIKIRI, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 Siglus`() {
        val d = dir("scene.pck", "gameexe.dat")
        assertEquals(EngineType.SIGLUS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 ONS`() {
        val d = dir("0.txt", "nscript.dat")
        assertEquals(EngineType.ONS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 ONS（onscript nt2）`() {
        val d = dir("onscript.nt2")
        assertEquals(EngineType.ONS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 Artemis（root pfs）`() {
        val d = dir("root.pfs", "system.ini")
        assertEquals(EngineType.ARTEMIS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 Artemis（system ini 加 first iet）`() {
        val d = dirWithFolder("system", "system.ini", "system/first.iet")
        assertEquals(EngineType.ARTEMIS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 Tyrano`() {
        val d = dirWithFolder("tyrano", "index.html")
        assertEquals(EngineType.TYRANO, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 RPG Maker XP`() {
        val d = dir("Game.rgssad")
        val r = GameScanner.scan(d)
        assertEquals(EngineType.RPGMAKER, r.engine)
        // 目标必须是那个具体文件，不是目录
        assertTrue("RPGMAKER 的 launchTarget 应该是 .rgssad 文件",
            r.launchTarget.endsWith(".rgssad", ignoreCase = true))
    }

    @Test
    fun `识别 RenPy`() {
        val d = dir("archive.rpa")
        assertEquals(EngineType.RENPY, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 CMVS`() {
        val d = dirWithFolder("data/pack", "data/pack/script.cpz")
        assertEquals(EngineType.CMVS, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 SystemNNN`() {
        val d = dirWithFolder("spt", "spt/sys.spt")
        assertEquals(EngineType.SYSTEMNNN, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 FVP`() {
        val d = dir("data.hcb", "graph.bin")
        assertEquals(EngineType.FVP, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 UK2`() {
        val d = dir("uk2.cfg")
        assertEquals(EngineType.UK2, GameScanner.scan(d).engine)
    }

    @Test
    fun `识别 EasyRPG`() {
        val d = dir("rpg_rt.ldb", "rpg_rt.lmt")
        assertEquals(EngineType.EASYRPG, GameScanner.scan(d).engine)
    }

    // ============================================================
    // 容易互相抢的判定（重点）
    // ============================================================

    /**
     * **KRKR 不能被 WebOther 抢走**。
     *
     * 这是 engine-auditor 修过的 P1：`WEB_OTHER` 原本排在
     * `KIRIKIRI` 之前，于是「既有 index.html 又有 .xp3」的目录
     * 被判成 WebOther（= 不支持），而它其实是正牌 KRKR 游戏。
     *
     * 有些 KRKR 游戏确实带一个 index.html（教程/官网镜像），
     * 而 .xp3 才是引擎真正读的东西。
     */
    @Test
    fun `同时有 index html 和 xp3 时判 KiriKiri 而不是 WebOther`() {
        val d = dir("index.html", "data.xp3")
        val engine = GameScanner.scan(d).engine
        assertEquals(
            "带 index.html 的 KRKR 游戏必须判 KIRIKIRI —— " +
                "判成 WEB_OTHER 会显示「引擎暂未接入」",
            EngineType.KIRIKIRI,
            engine,
        )
    }

    @Test
    fun `只有 index html 才判 WebOther`() {
        val d = dir("index.html")
        assertEquals(EngineType.WEB_OTHER, GameScanner.scan(d).engine)
    }

    /**
     * **System4 和 System35 的互斥**。
     *
     * 两者都有 `gameexe` / `*.ain` 特征，靠 `System40.ini` 与
     * `System39.*` 的互斥来区分。判错会导致用错引擎启动 = 黑屏。
     */
    @Test
    fun `System40 ini 判 System4`() {
        val d = dir("System40.ini", "AliceStart.ini")
        assertEquals(EngineType.XSYS4, GameScanner.scan(d).engine)
    }

    @Test
    fun `System39 ini 不判 System4`() {
        val d = dir("System39.ini")
        // 没有 System40.ini，所以不是 System4；也没有足够特征判 XSYS35
        // （XSYS35 要 .ald 名字长度 >= 6）
        assertTrue(
            "只有 System39.ini 不该判成 System4",
            GameScanner.scan(d).engine != EngineType.XSYS4,
        )
    }

    /**
     * **AVG32 vs RealLive 靠 seen 文件位数区分**。
     *
     * `seen####.txt`（4 位）= RealLive
     * `seen###.txt`（3 位）= AVG32
     *
     * 这是 VisualArt's 两代引擎的固定命名。判错就是引擎不认存档。
     */
    @Test
    fun `seen 四位判 RealLive`() {
        val d = dir("gameexe.ini", "seen1000.txt")
        assertEquals(EngineType.REALLIVE, GameScanner.scan(d).engine)
    }

    @Test
    fun `seen 三位判 AVG32`() {
        val d = dir("gameexe.ini", "seen100.txt")
        assertEquals(EngineType.AVG32, GameScanner.scan(d).engine)
    }

    // ============================================================
    // 边界与兜底
    // ============================================================

    @Test
    fun `空目录返回 UNKNOWN`() {
        val d = tmp.newFolder()
        val r = GameScanner.scan(d)
        assertEquals(EngineType.UNKNOWN, r.engine)
        assertEquals(0, r.confidence)
    }

    @Test
    fun `不存在的目录返回 UNKNOWN 而不是崩溃`() {
        val ghost = File(tmp.root, "does-not-exist")
        val r = GameScanner.scan(ghost)
        assertEquals(EngineType.UNKNOWN, r.engine)
    }

    @Test
    fun `无特征文件的目录返回 UNKNOWN`() {
        val d = dir("readme.txt", "manual.pdf")
        assertEquals(EngineType.UNKNOWN, GameScanner.scan(d).engine)
    }

    /**
     * 识别的引擎必须**都有 confidence > 0** ——
     * confidence 为 0 表示「不确定」，那种情况应该返回 UNKNOWN。
     *
     * 一个非 UNKNOWN 但 confidence = 0 的结果会让 UI 无法判断
     * 该自动启动还是该问用户。
     */
    @Test
    fun `识别成功时置信度大于零`() {
        val cases = mapOf(
            dir("data.xp3") to EngineType.KIRIKIRI,
            dir("scene.pck", "gameexe.dat") to EngineType.SIGLUS,
            dir("0.txt") to EngineType.ONS,
            dir("uk2.cfg") to EngineType.UK2,
        )
        cases.forEach { (d, expected) ->
            val r = GameScanner.scan(d)
            assertEquals(expected, r.engine)
            assertTrue(
                "${expected.name} 的置信度应该是正数，实际 ${r.confidence}",
                r.confidence > 0,
            )
        }
    }

    /**
     * `launchTarget` 永远不能是空串 ——
     * 空串会让 EngineLauncherLite 拼出无效路径。
     */
    @Test
    fun `launchTarget 永不为空`() {
        listOf(
            dir("data.xp3"),
            dir("scene.pck", "gameexe.dat"),
            dir("0.txt"),
            tmp.newFolder(),
        ).forEach { d ->
            val r = GameScanner.scan(d)
            assertTrue(
                "launchTarget 不能为空（引擎 ${r.engine.name}）",
                r.launchTarget.isNotBlank(),
            )
        }
    }

    @Test fun nestedRpgLaunchUsesAndroidBeforePc() {
        val mz = dir("Game.exe","resources/app/index.html","resources/app/js/rmmz_core.js")
        val mv = dir("Game.exe","www/index.html","www/js/rpg_core.js")
        assertEquals(EngineType.RPG_MZ,GameScanner.scan(mz).engine)
        assertEquals(EngineType.RPG_MV,GameScanner.scan(mv).engine)
        val deep = dir("Game.exe", "resources/app/www/index.html", "resources/app/www/js/rpg_core.js")
        assertEquals(EngineType.RPG_MV, GameScanner.scan(deep).engine)
        assertEquals(deep.resolve("resources/app/www").canonicalFile, com.core.rpgmaker.RpgGameEntry.find(deep)?.contentRoot)
        val archive = dir("resources/app.asar", "www/index.html", "www/js/rpg_core.js")
        assertTrue(GameScanner.scan(archive).engine != EngineType.RPG_MV)
        val partial = dir("Game.exe","www/js/rmmz_core.js")
        assertTrue(GameScanner.scan(partial).engine != EngineType.RPG_MZ)
        val shadowed = dir("index.html","www/index.html","www/js/rpg_core.js")
        assertTrue(GameScanner.scan(shadowed).engine != EngineType.RPG_MV)
    }

    @Test fun graphicsProfilesOnlySelectLocalPrograms() {
        val root = dir("Game.exe", "uninstall.exe")
        val original = com.galstruo.app.data.library.LibraryEntry(localPath = root.path)
        val plans = GameCompatibility.inspect(original).plans.filter { it.engine == EngineType.PC }
        assertEquals(setOf(0, 1, 2, 3), plans.map { it.graphicsMode }.toSet())
        val plan = requireNotNull(GameCompatibility.fromCode("GA2/PC/2/zh_CN", plans))
        assertEquals("Game.exe", plan.file)
        assertTrue(plan.matches(plan.applyTo(original)))
        assertFalse(plan.matches(plan.applyTo(original).copy(pcWindowed = null)))
        assertNull(GameCompatibility.fromCode("GA2/PC/2/zh_CN/other.exe", plans))
        assertNull(GameCompatibility.fromCode("GA2/PC/3/ja_JP", emptyList()))
    }
}
