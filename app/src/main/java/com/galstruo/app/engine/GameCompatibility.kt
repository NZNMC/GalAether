package com.galstruo.app.engine

import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.PcLocale
import com.galstruo.app.data.library.RunMode
import java.io.File

/** A trial is separate from the library until the player confirms it worked. */
internal data class LaunchPlan(
    val engine: EngineType,
    val file: String? = null,
    val locale: String? = null,
    val windowed: Boolean = false,
    val renderer: Int = 0,
) {
    val mode get() = if (engine == EngineType.PC) RunMode.PC else RunMode.ANDROID
    val graphicsMode get() = when {
        windowed -> 1
        renderer == 2 || renderer == 3 -> renderer
        else -> 0
    }
    val label get() = if (engine == EngineType.PC)
        listOf("标准 · VirGL", "兼容窗口", "Zink", "Gladio")[graphicsMode] + " · " + PcLocale.label(locale)
        else engine.displayName

    // 方案码只描述运行方式，不能携带路径、参数或下载地址。
    fun code() = "GA2/${engine.name}/$graphicsMode/${PcLocale.normalize(locale)}"

    fun withGraphics(mode: Int): LaunchPlan {
        require(engine == EngineType.PC && mode in 0..3)
        return copy(windowed = mode == 1, renderer = if (mode >= 2) mode else 0)
    }

    fun matches(game: LibraryEntry) = engine == EngineType.PC && file == game.pcExe &&
        game.pcWindowed == windowed && PcLocale.normalize(locale) == PcLocale.normalize(game.pcLocale)

    fun applyTo(game: LibraryEntry) = when (engine) {
        EngineType.PC -> game.copy(runMode = mode, pcExe = file, pcLocale = locale, pcWindowed = windowed)
        else -> game.copy(runMode = mode, krXp3 = file)
    }
}

internal data class CompatibilityReport(
    val engine: EngineType,
    val plans: List<LaunchPlan>,
    val notes: List<String>,
    val issue: String? = null,
)

/** Read-only. Call on IO, never on a library list's scrolling path. */
internal object GameCompatibility {
    private val chinese = Regex("汉化|简体|简中|中文版|简中版|(?:^|[^a-z])(?:chs|zh[_-]cn)(?:[^a-z]|$)", RegexOption.IGNORE_CASE)
    private val traditional = Regex("漢化|繁體|繁中|(?:^|[^a-z])(?:cht|zh[_-]tw)(?:[^a-z]|$)", RegexOption.IGNORE_CASE)

    fun fromCode(code: String, plans: List<LaunchPlan>): LaunchPlan? {
        val parts = code.trim().split('/')
        if (parts.size != 4 || parts[0] != "GA2" || parts[3] !in PcLocale.choices) return null
        val candidate = plans.firstOrNull {
            it.engine.name == parts[1] && it.graphicsMode.toString() == parts[2]
        } ?: return null
        return if (candidate.engine == EngineType.PC) candidate.copy(locale = parts[3]) else candidate
    }

    fun inspect(game: LibraryEntry): CompatibilityReport {
        val dir = game.localPath?.takeIf { it.isNotBlank() }?.let(::File)
        val files = dir?.listFiles()
        if (dir == null || files == null || files.isEmpty()) {
            return CompatibilityReport(EngineType.UNKNOWN, emptyList(), emptyList(),
                if (files == null) "无法读取游戏目录，请检查存储权限或重新关联文件夹。" else "文件夹为空，请先解压游戏。")
        }
        val (base, scan) = GameScanner.locate(dir)
        val notes = mutableListOf<String>()
        val content = if (base == dir) files else base.listFiles().orEmpty()
        if (base != dir) notes += "游戏目录 · " + base.relativeTo(dir.canonicalFile).invariantSeparatorsPath
        val legacyRpg = scan.engine == EngineType.RPGMAKER && com.core.rpgmaker.RpgGameEntry.find(base) == null
        if (legacyRpg) notes += "旧版 RPG Maker 使用 Windows 运行时，请选择游戏 EXE。"
        if (scan.engine != EngineType.UNKNOWN && scan.engine != EngineType.PC &&
            scan.engine.displayName !in EngineDispatcher.supportedEngineNames())
            notes += "${scan.engine.displayName} 暂无安卓引擎，若有 Windows 版本可尝试电脑模式。"
        val plans = mutableListOf<LaunchPlan>()
        var issue: String? = null
        val mode = RunMode.normalize(game.runMode)
        val hasXp3 = content.any { it.extension.equals("xp3", true) && it.isFile }
        val manualKr = game.krXp3?.let { GameScanner.selectedLaunchFile(dir, it, "xp3") }
        val manualPc = game.pcExe?.let { GameScanner.selectedPcExe(dir, it) }
        val exe = if (scan.multipleGames) null else GameScanner.pickPcExe(dir)
        if (scan.multipleGames) issue = "找到多个游戏，请重新关联要玩的游戏子目录。"
        if (mode == RunMode.ANDROID && game.krXp3 != null && manualKr == null ||
            mode == RunMode.PC && game.pcExe != null && manualPc == null) {
            issue = "上次指定的启动文件已失效，请试用下方方案或重新选择。"
        }

        if (scan.engine == EngineType.ONS) {
            val assets = OnsAssetCheck.check(base)
            if (assets.incomplete) {
                issue = "脚本引用的 ${assets.referenced} 项素材中只找到 ${assets.found} 项，请检查资源包。"
            } else if (assets.referenced > 0 && !assets.hasOpaqueArchive) {
                notes += "脚本素材 · 找到 ${assets.found} / ${assets.referenced} 项"
            }
        }
        if (!legacyRpg && scan.engine != EngineType.KIRIKIRI &&
            scan.engine.displayName in EngineDispatcher.supportedEngineNames()) {
            plans += LaunchPlan(scan.engine)
        }
        if (hasXp3 || scan.engine == EngineType.KIRIKIRI) {
            val kr = GameScanner.pickKrEntry(base)
            if (kr != null && (scan.engine == EngineType.KIRIKIRI || kr.extension.equals("xp3", true))) {
                plans += LaunchPlan(EngineType.KIRIKIRI, kr.takeIf { it.extension.equals("xp3", true) }?.let {
                    it.canonicalFile.relativeTo(dir.canonicalFile).invariantSeparatorsPath
                })
                if (!kr.extension.equals("xp3", true)) notes += "启动入口 · " + if (kr == base) "游戏目录" else kr.name
            } else if (scan.engine == EngineType.KIRIKIRI && manualKr == null) {
                issue = "未找到启动脚本 startup.tjs，请手选 XP3 或补全游戏。"
            }
        }
        if (manualKr != null) plans += LaunchPlan(EngineType.KIRIKIRI, game.krXp3)

        (manualPc ?: exe)?.let { program ->
            val arch = GameCheck.architecture(program)
            notes += "主程序 · " + program.name + (arch?.let { " · $it" } ?: "")
            if (program.length() == 0L) issue = "所选 EXE 是空文件，请检查压缩包或重新选择。"
            if (arch == "ARM64") notes += "检测到 Windows ARM64 程序，建议改选 x86 或 x64 入口。"

            if (content.any { it.name.endsWith(".wmv", true) || it.name.endsWith(".avi", true) })
                notes += "含旧格式视频，若只在片头黑屏可先尝试跳过。"
        }
        val markers = listOf(dir.name, base.name) + content.map { it.name }
        val language = when {
            markers.any(chinese::containsMatchIn) -> PcLocale.ZH_CN
            markers.any(traditional::containsMatchIn) -> PcLocale.ZH_TW
            else -> null
        }
        if (language != null && (manualPc != null || exe != null)) notes += "版本提示 · ${PcLocale.label(language)}"
        if (content.any { it.isFile && it.name.startsWith("patch", true) && it.extension.equals("xp3", true) })
            notes += "含 XP3 补丁，建议从主包启动。"
        val programs = listOfNotNull(manualPc?.takeIf { it.length() > 0 }?.let { game.pcExe },
            exe?.relativeTo(dir)?.invariantSeparatorsPath).distinct()
        for (program in programs) {
            val main = LaunchPlan(EngineType.PC, program, language ?: game.pcLocale, game.pcWindowed == true)
            plans += main
            if (language != null && language != PcLocale.normalize(game.pcLocale))
                plans += main.copy(locale = game.pcLocale)
            plans += main.copy(windowed = !main.windowed)
            plans += main.copy(windowed = false, renderer = 2)
            plans += main.copy(windowed = false, renderer = 3)
        }
        if (plans.isEmpty() && issue == null) {
            issue = when {
                legacyRpg -> "请补全游戏 EXE 和对应版本的 RPG Maker 运行库。"
                files.any { it.extension.equals("zip", true) } -> "发现 ZIP，请在游戏库右上角打开 ZIP 卡带，或先解压。"
                files.any { it.extension.lowercase() in setOf("rar", "7z", "001") } -> "发现压缩包，请先完整解压所有分卷。"
                files.any { it.extension.equals("exe", true) } -> "未能确认主程序，请在运行设置里手选 EXE。"
                else -> "没有找到可用入口，请检查是否选中了游戏所在的文件夹。"
            }
        }
        val webGame = scan.engine in setOf(EngineType.RPG_MZ, EngineType.RPG_MV)
        if (webGame) {
            notes.add(0, "识别到 ${scan.engine.displayName}。电脑模式黑屏或提示 Failed to initialize graphics 时，先试安卓引擎，避开 Windows 图形初始化。")
            if (game.runMode == RunMode.PC) notes += "切换引擎可能使用不同存档，请先备份。"
        }
        val ranked = plans.distinct().sortedBy {
            when {
                webGame && it.engine == scan.engine -> -1
                it.mode == mode -> 0
                else -> 1
            }
        }
        return CompatibilityReport(scan.engine, ranked, notes, issue)
    }
}
