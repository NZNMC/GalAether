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
) {
    val mode get() = if (engine == EngineType.PC) RunMode.PC else RunMode.ANDROID
    val label get() = if (engine == EngineType.PC)
        (if (windowed) "兼容窗口" else "电脑模式") + " · " + PcLocale.label(locale) else engine.displayName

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

    fun inspect(game: LibraryEntry): CompatibilityReport {
        val dir = game.localPath?.takeIf { it.isNotBlank() }?.let(::File)
        val files = dir?.listFiles()
        if (dir == null || files == null || files.isEmpty()) {
            return CompatibilityReport(EngineType.UNKNOWN, emptyList(), emptyList(),
                if (files == null) "无法读取游戏目录，请检查存储权限或重新关联文件夹。" else "文件夹为空，请先解压游戏。")
        }
        val scan = GameScanner.scan(dir)
        val notes = mutableListOf<String>()
        val plans = mutableListOf<LaunchPlan>()
        var issue: String? = null
        val mode = RunMode.normalize(game.runMode)
        val hasXp3 = files.any { it.extension.equals("xp3", true) && it.isFile }
        val manualKr = game.krXp3?.let { GameScanner.selectedLaunchFile(dir, it, "xp3") }
        val manualPc = game.pcExe?.let { GameScanner.selectedPcExe(dir, it) }
        val exe = GameScanner.pickPcExe(dir)
        if (mode == RunMode.ANDROID && game.krXp3 != null && manualKr == null ||
            mode == RunMode.PC && game.pcExe != null && manualPc == null) {
            issue = "上次指定的启动文件已失效，请试用下方方案或重新选择。"
        }

        if (scan.engine == EngineType.ONS) {
            val assets = OnsAssetCheck.check(dir)
            if (assets.incomplete) {
                issue = "脚本引用的 ${assets.referenced} 项素材中只找到 ${assets.found} 项，请检查资源包。"
            } else if (assets.referenced > 0 && !assets.hasOpaqueArchive) {
                notes += "脚本素材 · 找到 ${assets.found} / ${assets.referenced} 项"
            }
        }
        if (scan.engine != EngineType.KIRIKIRI &&
            scan.engine.displayName in EngineDispatcher.supportedEngineNames()) {
            plans += LaunchPlan(scan.engine)
        }
        if (hasXp3 || scan.engine == EngineType.KIRIKIRI) {
            val kr = GameScanner.pickKrEntry(dir)
            if (kr != null) {
                plans += LaunchPlan(EngineType.KIRIKIRI, kr.name.takeIf { kr.extension.equals("xp3", true) })
                if (!kr.extension.equals("xp3", true)) notes += "启动入口 · " + if (kr == dir) "游戏目录" else kr.name
            } else if (scan.engine == EngineType.KIRIKIRI && manualKr == null) {
                issue = "未找到启动脚本 startup.tjs，请手选 XP3 或补全游戏。"
            }
        }
        if (manualKr != null) plans += LaunchPlan(EngineType.KIRIKIRI, game.krXp3)

        (manualPc ?: exe)?.let { program ->
            GameCheck.architecture(program)?.let { notes += "主程序 · $it" }
            if (files.any { it.name.endsWith(".wmv", true) || it.name.endsWith(".avi", true) })
                notes += "含旧格式视频，若只在片头黑屏可先尝试跳过。"
        }
        val markers = listOf(dir.name) + files.map { it.name }
        val language = when {
            markers.any(chinese::containsMatchIn) -> PcLocale.ZH_CN
            markers.any(traditional::containsMatchIn) -> PcLocale.ZH_TW
            else -> null
        }
        if (language != null && (manualPc != null || exe != null)) notes += "版本提示 · ${PcLocale.label(language)}"
        if (files.any { it.isFile && it.name.startsWith("patch", true) && it.extension.equals("xp3", true) })
            notes += "含 XP3 补丁，建议从主包启动。"
        val programs = listOfNotNull(manualPc?.let { game.pcExe }, exe?.relativeTo(dir)?.path).distinct()
        for (program in programs) {
            val main = LaunchPlan(EngineType.PC, program, language ?: game.pcLocale, game.pcWindowed == true)
            plans += main
            if (language != null && language != PcLocale.normalize(game.pcLocale))
                plans += main.copy(locale = game.pcLocale)
            plans += main.copy(windowed = !main.windowed)
        }
        if (plans.isEmpty() && issue == null) {
            issue = when {
                files.any { it.extension.lowercase() in setOf("zip", "rar", "7z", "001") } -> "发现压缩包，请先完整解压所有分卷。"
                files.any { it.extension.equals("exe", true) } -> "未能确认主程序，请在运行设置里手选 EXE。"
                else -> "没有找到可用入口，请检查是否选中了游戏所在的文件夹。"
            }
        }
        val ranked = plans.distinct().sortedBy { if (it.mode == mode) 0 else 1 }
        return CompatibilityReport(scan.engine, ranked, notes, issue)
    }
}
