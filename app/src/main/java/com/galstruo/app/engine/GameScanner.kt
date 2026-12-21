package com.galstruo.app.engine

import java.io.File

/**
 * galgame 目录扫描器 —— 识别游戏目录用的是什么引擎。
 *
 * ## 这个文件解决什么问题
 *
 * 用户从网上下载一个 galgame 压到手机里，目录长这样：
 * ```
 * 我的游戏/
 *   ├── data.xp3       ← 这告诉我们要用 KiriKiri
 *   ├── startup.tjs
 *   └── ...
 * ```
 * 但用户不知道「KiriKiri」是什么，更不知道该点哪个引擎。
 *
 * 这个扫描器读一遍目录，判断引擎类型，然后 [EngineLauncherLite] 就能
 * 用对应的 Activity 启动它。
 *
 * ## 为什么不直接搬上游的 EngineScanner
 *
 * 上游 `EngineScanner.kt` 有 **1726 行**，`detectEngine` 一个函数 1135 行。
 * 它支持 32 种引擎、带置信度评分、RuntimeModule 插件匹配、
 * Impacto 游戏目录表、ShiinaRio WARC 头校验、CatSystem2 的 50 分阈值评分……
 *
 * 那是给「通用模拟器」用的，覆盖所有冷门引擎。
 * 我们只需要**主流能跑起来的那些** —— 而且用户手上有游戏时，
 * 一眼就能看出是什么引擎的概率很高。
 *
 * 所以这里重写一个精简版：
 * - 覆盖 12 个最常见引擎（占实际 galgame 95% 以上）
 * - 判据直接来自上游 `detectEngine` 的**判定顺序和阈值**（忠实复制）
 * - 不确定性时返回 UNKNOWN 并让用户手动选，而不是猜错
 *
 * ## 判定顺序（必须与上游一致）
 *
 * 上游的 if-return 链有严格顺序，顺序错了会误判。例如：
 * - `System35` 和 `System4` 都有 `gameexe`/`*.ain` 特征，
 *   靠 `System39.*` 与 `System40.ini` 互斥来区分
 * - `WebOther` 必须排在 `KiriKiri` **之前** —— 否则一个同时有
 *   `index.html` 和 `*.xp3` 的目录会被判成 KRKR
 * - `ONS` 排最后，因为它的特征（`0.txt`）太容易误命中
 *
 * 下面的 `when` 块顺序**照抄**上游，不要重排。
 */
object GameScanner {

    /**
     * 扫描结果。
     *
     * @param engine 识别出的引擎。UNKNOWN 表示没认出来
     * @param confidence 0..100。上游用置信度决定是否自动启动还是问用户
     * @param launchTarget 启动目标。多数引擎是 `"DIR"`（整个目录），
     *        RPG Maker 是具体的 `.rgssad` 文件路径
     * @param titleHint 从目录结构猜出的游戏名（可选）
     */
    data class ScanResult(
        val engine: EngineType,
        val confidence: Int,
        val launchTarget: String,
        val titleHint: String? = null,
        val multipleGames: Boolean = false,
    )

    private fun webEntry(entry: com.core.rpgmaker.RpgGameEntry): EngineType? {
        if (entry.asarPath != null) {
            return com.core.rpgmaker.AsarArchive(File(entry.asarPath)).use { archive ->
                val prefix = listOf("", "www/", "app/", "resources/app/").firstOrNull { archive.has(it + "index.html") }
                    ?: return@use null
                when {
                    archive.has(prefix + "js/rpg_core.js") -> EngineType.RPG_MV
                    archive.has(prefix + "js/rmmz_core.js") -> EngineType.RPG_MZ
                    archive.has(prefix + "globalData.vndata") -> EngineType.VN
                    else -> EngineType.TYRANO
                }
            }
        }
        val folder = entry.contentRoot
        return when {
            File(folder, "js/rpg_core.js").isFile -> EngineType.RPG_MV
            File(folder, "js/rmmz_core.js").isFile -> EngineType.RPG_MZ
            File(folder, "tyrano").isDirectory -> EngineType.TYRANO
            File(folder, "globalData.vndata").isFile -> EngineType.VN
            else -> null
        }
    }

    /**
     * 扫描一个目录，判断引擎。
     *
     * @param dir 游戏根目录
     * @return 识别结果。目录不存在或为空时返回 UNKNOWN / confidence 0
     */
    fun scan(dir: File): ScanResult {
        if (!dir.isDirectory) {
            return ScanResult(EngineType.UNKNOWN, 0, "DIR")
        }

        // 列出直接子项（只一层 —— 引擎特征都在根目录）
        val children = dir.listFiles() ?: return ScanResult(EngineType.UNKNOWN, 0, "DIR")
        val files = children.filter { it.isFile }
        val dirs = children.filter { it.isDirectory }

        // 小写文件名集合，方便大小写不敏感匹配
        val names = files.map { it.name.lowercase() }.toSet()
        val dirNames = dirs.map { it.name.lowercase() }.toSet()

        // 扩展名集合（不带点）
        val exts = files.mapNotNull { it.name.substringAfterLast('.', "").lowercase().ifBlank { null } }.toSet()

        // ---- 预计算几个跨引擎复用的判定 ----
        val hasIndexHtml = names.contains("index.html")
        val hasGameexeDat = files.any { GAMEEXE_DAT_RE.matches(it.name) }
        val hasGameexeIni = files.any { GAMEEXE_INI_RE.matches(it.name) }
        // System4 与 System35 的互斥护栏
        val hasSystem40 = names.contains("system40.ini") || names.contains("alicestart.ini")
        val hasSystem39Marker = files.any {
            val n = it.name.lowercase()
            n == "system39.ain" || n == "system39.ini"
        }

        // ============================================================
        // 判定链 —— 顺序照抄上游 EngineScanner.detectEngine
        // ============================================================

        // Siglus 也会把场景和配置放在 Data 下，交给引擎的根目录仍然是游戏目录。
        val dataDir = dirs.firstOrNull { it.name.equals("data", true) }
        val dataFiles = if (hasGameexeDat || hasGameexeIni || "siglusengine.exe" in names) {
            dataDir?.listFiles()?.filter { it.isFile }.orEmpty()
        } else emptyList()
        val hasScene = "scene.pck" in names || dataFiles.any { it.name.equals("scene.pck", true) }
        if (hasScene && (hasGameexeDat || hasGameexeIni || dataFiles.any {
                GAMEEXE_DAT_RE.matches(it.name) || GAMEEXE_INI_RE.matches(it.name)
            })) {
            return ScanResult(EngineType.SIGLUS, 96, "DIR", dir.name)
        }

        // ---- ETHORNELL：system.arc 且头部含 ipl._bp ----
        val systemArc = files.firstOrNull { it.name.lowercase() == "system.arc" }
        if (systemArc != null && EthornellArchiveProbe.hasBootstrap(systemArc)) {
            return ScanResult(EngineType.ETHORNELL, 96, "DIR", dir.name)
        }

        // ---- UK2：uk2.cfg，或 *.mes 头是 UK2 magic ----
        if (names.contains("uk2.cfg")) {
            return ScanResult(EngineType.UK2, 96, "DIR", dir.name)
        }
        files.filter { it.extension.lowercase() == "mes" }.forEach { mes ->
            if (Uk2Probe.isUk2Mes(mes)) {
                return ScanResult(EngineType.UK2, 90, "DIR", dir.name)
            }
        }

        // ---- RealLive / AVG32：gameexe*.ini + seen 存档 ----
        //
        // 两者的区别只看 seen 文件名位数：
        //   seen####.txt（4 位）→ RealLive
        //   seen###.txt （3 位）→ AVG32
        // 这是 VisualArt's 两代引擎的固定命名规则。
        if (hasGameexeIni) {
            val seen4 = files.any { SEEN_REALLIVE_RE.matches(it.name) }
            if (seen4) return ScanResult(EngineType.REALLIVE, 92, "DIR", dir.name)
            val seen3 = files.any { SEEN_AVG32_RE.matches(it.name) }
            if (seen3) return ScanResult(EngineType.AVG32, 92, "DIR", dir.name)
        }
        // seen.txt 单独存在时靠内容探测（PACL 头 = AVG32）
        val seenTxt = files.firstOrNull { it.name.lowercase() == "seen.txt" }
        if (seenTxt != null && Uk2Probe.startsWith(seenTxt, "PACL")) {
            return ScanResult(EngineType.AVG32, 88, "DIR", dir.name)
        }

        if (seenTxt != null && isRealLiveArchive(seenTxt)) {
            return ScanResult(EngineType.REALLIVE, 95, "DIR", dir.name)
        }

        // ---- Siglus 弱特征：只有 scene.pck ----
        if (hasScene) {
            return ScanResult(EngineType.SIGLUS, 85, "DIR", dir.name)
        }

        // ---- YU-RIS：yscfg.dat + .ypf ----
        if (names.contains("yscfg.dat") && exts.contains("ypf")) {
            return ScanResult(EngineType.YURIS, 96, "DIR", dir.name)
        }
        if (exts.contains("ypf")) {
            return ScanResult(EngineType.YURIS, 90, "DIR", dir.name)
        }

        // ---- Artemis：system.ini + system/first.iet，或 root.pfs ----
        val hasFirstIet = dirs.any {
            it.name.equals("system", true) &&
                File(it, "first.iet").exists()
        }
        if (names.contains("system.ini") && hasFirstIet) {
            return ScanResult(EngineType.ARTEMIS, 95, "DIR", dir.name)
        }
        if (names.contains("root.pfs")) {
            return ScanResult(EngineType.ARTEMIS, 95, "DIR", dir.name)
        }
        if (files.any { PFS_PATCH_RE.matches(it.name) }) {
            return ScanResult(EngineType.ARTEMIS, 90, "DIR", dir.name)
        }

        // ---- Tyrano：index.html + tyrano/ 目录 ----
        if (hasIndexHtml && dirNames.contains("tyrano")) {
            return ScanResult(EngineType.TYRANO, 95, "DIR", dir.name)
        }

        // ---- RPG Maker MV / MZ ----
        // NW.js 经常把游戏放在 www 下。只检查宿主能打开的入口，不把说明页当游戏。
        if (hasIndexHtml || "app.asar" in names || listOf("www", "resources", "app", "game", "app.asar").any { it in dirNames }) {
            val candidates = com.core.rpgmaker.RpgGameEntry.candidates(dir)
            if (candidates.size > 1) return ScanResult(EngineType.UNKNOWN, 0, "DIR", multipleGames = true)
            candidates.singleOrNull()?.let { entry ->
                runCatching { webEntry(entry) }.getOrNull()?.let { return ScanResult(it, 95, "DIR", dir.name) }
            }
        }

        // ---- VN（Visual Novel 格式）----
        if (hasIndexHtml && names.contains("globaldata.vndata")) {
            return ScanResult(EngineType.VN, 90, "DIR", dir.name)
        }

        // ---- app.asar 单独存在 → 也是 Tyrano（Electron 打包版）----
        if (names.contains("app.asar")) {
            return ScanResult(EngineType.TYRANO, 80, "DIR", dir.name)
        }

        // ---- RPG Maker XP/VX/VXA：.rgssad 系列 ----
        //
        // 这种情况下 launchTarget 是**具体文件**而不是目录 ——
        // 引擎要读那个归档。
        val rgss = files.firstOrNull {
            val e = it.extension.lowercase()
            e == "rgssad" || e == "rgss2a" || e == "rgss3a"
        }
        if (rgss != null) {
            return ScanResult(EngineType.RPGMAKER, 96, rgss.absolutePath, dir.name)
        }
        if (names.contains("game.ini")) {
            if (dataDir != null) {
                val rxdata = dataDir.listFiles()?.any {
                    val e = it.extension.lowercase()
                    e == "rxdata" || e == "rvdata" || e == "rvdata2"
                } == true
                if (rxdata) {
                    return ScanResult(EngineType.RPGMAKER, 92, "DIR", dir.name)
                }
            }
        }

        // ---- Ren'Py ----
        if (exts.contains("rpa")) {
            return ScanResult(EngineType.RENPY, 96, "DIR", dir.name)
        }
        if (File(dir, "game/script.rpy").exists() || File(dir, "game/options.rpy").exists()) {
            return ScanResult(EngineType.RENPY, 94, "DIR", dir.name)
        }
        if (dirNames.contains("renpy") && (exts.contains("rpy") || exts.contains("rpyc"))) {
            return ScanResult(EngineType.RENPY, 90, "DIR", dir.name)
        }

        // ---- EasyRPG ----
        if (names.contains("rpg_rt.ldb") && names.contains("rpg_rt.lmt")) {
            return ScanResult(EngineType.EASYRPG, 95, "DIR", dir.name)
        }

        // ---- ShiinaRio ----
        val rioIni = files.firstOrNull { it.name.equals("rio.ini", true) }
        if (rioIni != null && files.any { it.extension.lowercase() == "war" }) {
            return ScanResult(EngineType.SHIINARIO, 95, "DIR", dir.name)
        }

        // ---- WebOther 的位置被挪到了链尾（见下方），原因不是口味问题 ----
        //
        // 上游把 WebOther 排在 KiriKiri 之前。在这个 App 里那是**直通启动失败**：
        // EngineDispatcher 把 WEB_OTHER 归入 Unsupported，而 KIRIKIRI 是真接了的引擎。
        // 于是一个「data.xp3 + 顺带一个 index.html（官网/攻略页/打包器残留）」的
        // KRKR 游戏会被判成 WebOther，用户点启动得到「这个引擎还不支持」——
        // 明明装的就是 KRKR 本体。
        //
        // WebOther 本身没有任何正向特征（只等于「有 index.html」），
        // 它是**兜底**而不是**判定**，所以必须排在所有真引擎之后。

        // ============================================================
        // FVP（Fuzz? Visual Presenter）—— 之前完全没识别
        // ============================================================
        //
        // ## 这里补的是什么
        // `EngineDispatcher` 早就有 `EngineType.FVP ->` 的分发分支，
        // 但 `GameScanner` 里**没有 FVP 的识别规则** —— 于是 FVP 游戏
        // 永远返回 UNKNOWN，用户看到「没认出这是什么引擎」。
        //
        // 这是覆盖缺口，不是逻辑错误。分发侧等着，扫描侧不认。
        //
        // ## 判据（来自上游 detectEngine）
        // **硬特征**：根目录有 `*.hcb` 或 `*.bch` —— 这两个是 FVP 的
        // 归档格式，别的引擎不用。
        //
        // **辅助特征**：FVP 把资源分成 9 个固定命名的包
        // （graph / bgm / se / voice…），出现 2 个以上就几乎可以确定。
        // 单靠辅助特征不够 —— 有些非 FVP 游戏也有叫 `bgm.bin` 的文件。
        val fvpHard = exts.contains("hcb") || exts.contains("bch")
        if (fvpHard) {
            val auxHits = FVP_PACK_NAMES.count { names.contains(it) }
            // 有硬特征就算 90；再加辅助包名命中共 3 个以上给 96
            return ScanResult(
                EngineType.FVP,
                if (auxHits >= 3) 96 else 90,
                "DIR",
                dir.name,
            )
        }

        // ---- KiriKiri：xp3 归档，或 startup/config.tjs ----
        if (exts.contains("xp3")) {
            return ScanResult(EngineType.KIRIKIRI, 95, "DIR", dir.name)
        }
        if (names.contains("startup.tjs") || names.contains("config.tjs")) {
            return ScanResult(EngineType.KIRIKIRI, 80, "DIR", dir.name)
        }

        // ---- ONS（ONScripter）----
        //
        // 排最后：`0.txt` 这种名字太容易误命中。
        if (files.any { it.name.lowercase() in ONS_SCRIPT_NAMES }) {
            return ScanResult(EngineType.ONS, 90, "DIR", dir.name)
        }
        if (exts.contains("nsa") || exts.contains("sar")) {
            return ScanResult(EngineType.ONS, 70, "DIR", dir.name)
        }

        // ---- System4：根 System40.ini / AliceStart.ini ----
        if (hasSystem40 && !hasSystem39Marker) {
            return ScanResult(EngineType.XSYS4, 97, "DIR", dir.name)
        }

        // ---- SystemNNN ----
        if (File(dir, "spt/sys.spt").exists()) {
            return ScanResult(EngineType.SYSTEMNNN, 96, "DIR", dir.name)
        }

        // ---- CMVS ----
        if (File(dir, "data/pack/script.cpz").exists()) {
            return ScanResult(EngineType.CMVS, 96, "DIR", dir.name)
        }

        // ---- System35：*.ald 且名字长度 ≥ 6 ----
        //
        // 长度限制是因为 "SA.ALD" 是合法的短名，
        // 但长度 < 6 的 .ald 更可能是别的文件误命名。
        if (!hasSystem40) {
            val alds = files.filter {
                it.extension.lowercase() == "ald" && it.nameWithoutExtension.length >= 6
            }
            if (alds.isNotEmpty()) {
                val conf = if (alds.size >= 2) 90 else 80
                return ScanResult(EngineType.XSYS35, conf, "DIR", dir.name)
            }
        }

        // ---- WebOther：有 index.html，且上面所有真引擎特征都没命中 ----
        //
        // 兜底位（见上方说明）：EngineDispatcher 把 WEB_OTHER 判为 Unsupported，
        // 所以它绝不能抢在任何真引擎前面，否则能跑的游戏会被拒。
        if (hasIndexHtml && !File(dir, "spt/sys.spt").exists()) {
            return ScanResult(EngineType.WEB_OTHER, 70, "DIR", dir.name)
        }

        // ============================================================
        // PC（Windows .exe）—— 最后一道兜底，交给内置的 Winlator 运行
        // ============================================================
        //
        // 只有上面所有 galgame 引擎都没认出来时才走到这里：很多 galgame
        // 本身就带 .exe（KRKR 的 krkr.exe、Siglus 的 SiglusEngine.exe、
        // RPG Maker 的 Game.exe……）。如果把 .exe 规则放前面，能用原生引擎跑的
        // 游戏会被误送进 Windows 兼容层，又慢又耗电。所以它只能排在 WebOther
        // 之后、UNKNOWN 之前。
        //
        // 选哪个 exe：
        // 1. 先排除安装 / 卸载 / 设置 / 运行库 / 崩溃上报这类工具（包括独立引擎）
        // 2. 文件名（不含扩展名）和目录名相同的优先 —— 大多数游戏都这样命名
        // 3. 优先常见游戏主程序，否则取体积最大的那个（同样大时按文件名排序，保证每次结果一致）
        //
        // 置信度给 60：.exe 不是引擎特征，只说明「看起来像 Windows 游戏」。
        // launchTarget 直接写 exe 的绝对路径，分发侧不用再找一遍。
        chooseExe(dir, files)?.let { exe ->
            return ScanResult(EngineType.PC, 60, exe.absolutePath, dir.name)
        }

        // ---- 认不出来 ----
        return ScanResult(EngineType.UNKNOWN, 0, "DIR", dir.name)
    }

    // ============================================================
    // 常量与正则（与上游一致）
    // ============================================================

    /**
     * FVP 的 9 个资源包名（小写）。
     *
     * FVP 把资源按类型固定命名成这几个包，与 `*.hcb` / `*.bch`
     * 一起构成识别特征。来自上游 `FVP_PACK_NAMES`。
     */
    private val FVP_PACK_NAMES = listOf(
        "graph.bin", "graph_vis.bin", "bgm.bin", "se.bin", "se_env.bin",
        "se_sys.bin", "voice.bin", "voice2.bin", "etc.bin",
    )
    /** ONS 的脚本文件名。小写比较 */
    private val ONS_SCRIPT_NAMES = setOf(
        "0.txt", "00.txt", "nscript.dat", "onscript.nt2", "onscript.nt3",
    )

    /** Artemis 补丁包：`xxx.pfs.001` 这种 */
    private val PFS_PATCH_RE = Regex("""^[^.]+\.pfs\.\d{3}$""", RegexOption.IGNORE_CASE)

    /**
     * Siglus 的 gameexe 文件名。
     *
     * 上游用 `^gameexe(en|zh|zhtw|de|es|fr|id)?\.dat$` ——
     * 本地化版本会在中间插语言码。
     */
    private val GAMEEXE_DAT_RE = Regex(
        """^gameexe(en|zh|zhtw|de|es|fr|id)?\.dat$""",
        RegexOption.IGNORE_CASE,
    )
    private val GAMEEXE_INI_RE = Regex(
        """^gameexe(en|zh|zhtw|de|es|fr|id)?\.ini$""",
        RegexOption.IGNORE_CASE,
    )

    /** RealLive 用 4 位场景号：seen1000.txt */
    private val SEEN_REALLIVE_RE = Regex("""^seen\d{4}\.txt$""", RegexOption.IGNORE_CASE)

    /** AVG32 用 3 位场景号：seen100.txt */
    private val SEEN_AVG32_RE = Regex("""^seen\d{3}\.txt$""", RegexOption.IGNORE_CASE)

    // RealLive 的 SEEN.TXT 有 10,000 个小端偏移、长度对，首个有效场景可能在末尾。
    private fun isRealLiveArchive(file: File): Boolean {
        val length = file.length()
        val indexSize = 10_000 * 8
        if (length <= indexSize) return false
        val bytes = ByteArray(indexSize)
        try {
            file.inputStream().use { java.io.DataInputStream(it).readFully(bytes) }
        } catch (_: java.io.IOException) {
            return false
        }
        val entries = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var hasScript = false
        while (entries.hasRemaining()) {
            val offset = entries.int
            val size = entries.int
            if (offset == 0 && size == 0) continue
            if (offset < indexSize || size <= 0 || offset.toLong() + size > length) return false
            hasScript = true
        }
        return hasScript
    }

    // 放在名称和体积排序之前，避免大体积的工具、引擎宿主抢占游戏入口。
    private val PC_TOOL = Regex(
        """unins|unwise|卸载|卸載|アンインスト|削除|설치제거|removegame|setup|install|安装|安裝|インストール|redist|directx|dx(setup|websetup)|dotnetfx|crash(handler|report|pad)|updater|unpacker|config|环境设定|環境設定|游戏设置|修复工具|引擎|[_ .-]engine$""",
        RegexOption.IGNORE_CASE,
    )
    private val PC_AUXILIARY = Regex(
        """(wfm|winhandler|settings?|update|patch(er)?|unpack|unrar|7z[ag]?|unrealcefsubprocess|notification_helper|helper|editor|unity|unityplayer|engine|gameengine|siglusengine|reallive|avg32|krkrz?|kirikiri|artemis|bgi|onscripter|nscripter|renpy|nw(js)?|electron|pythonw?|rpg_rt)([_. -]?(x86|x64|32|64|v?[0-9.]+|cn|chs|cht|jp|en))*""",
        RegexOption.IGNORE_CASE,
    )
    private val PC_NON_GAME_DIRS = setOf(
        "redist", "_commonredist", "directx", "vcredist", "tools", "engine", "runtime",
        "support", "installer", "uninstall", "plugins", "renpy", "lib", "运行库", "工具",
        "manual", "docs", "help", "readme", "dxsetup", "patch", "patches", "backup", "saves", "save",
        "android", "lost.dir", "system volume information", "__macosx", "补丁", "升级补丁", "说明",
    )

    private fun chooseExe(dir: File, files: List<File>): File? {
        val candidates = files.filter {
            if (!it.extension.equals("exe", true)) return@filter false
            val stem = it.nameWithoutExtension
            !PC_TOOL.containsMatchIn(stem) &&
                !PC_AUXILIARY.matches(stem) && it.canRead() && it.length() > 0
        }
        if (candidates.isEmpty()) return null
        val title = dir.name.lowercase()
        val sidecars = files.mapTo(hashSetOf()) { it.name.lowercase() }
        return candidates.maxWithOrNull(compareBy<File>(
            { it.nameWithoutExtension.equals(title, true) },
            {
                val name = it.nameWithoutExtension.lowercase()
                "${name}.ini" in sidecars || "${name}.xp3" in sidecars || File(dir, "${it.nameWithoutExtension}_Data").isDirectory
            },
            { it.nameWithoutExtension.length >= 3 && title.contains(it.nameWithoutExtension, ignoreCase = true) },
            { it.nameWithoutExtension.lowercase() in setOf("game", "play", "start", "启动游戏", "开始游戏") },
            { !it.nameWithoutExtension.equals("launcher", true) },
            { it.length() }, { it.name.lowercase() },
        ))
    }

    private val krStartNames = listOf("启动游戏", "开始游戏", "游戏启动", "啟動遊戲", "開始遊戲",
        "遊戲啟動", "ゲーム起動", "ゲーム開始", "startgame", "gamestart")
    private val krResources = Regex(
        "(?:bgm?|bgimage|fgimage|evimage|image|voice|sound|music|se|movie|video|audio|font|patch|update|语音|音声|补丁|背景)[0-9]*"
    )

    private fun krPriority(file: File): Int {
        if (file.name.equals("startup.tjs", true)) return 1
        if (file.name.equals("0.ebk", true)) return 6
        if (file.name.equals("config.tjs", true)) return 8
        val stem = file.nameWithoutExtension.lowercase().filter { it.isLetterOrDigit() }
        return when {
            krResources.matches(stem) -> 7
            krStartNames.any { it in stem } || stem in listOf("启动", "啟動", "开始", "開始", "start", "startup", "launch") -> 0
            stem == "data" -> 2
            stem == "main" || stem == "game" -> 3
            stem in listOf("scenario", "scn", "script") -> 5
            else -> 4
        }
    }

    // Only inspect the directory index, never extract game data. A custom index
    // that the bundled reader cannot open still gets the filename fallback.
    private fun krIndex(file: File): String? = try {
        com.core.archive.Xp3Core.ensureLoaded()
        com.core.archive.Xp3Core.xp3ListEntries(file.absolutePath)
    } catch (_: java.io.IOException) {
        null
    } catch (_: LinkageError) {
        null
    }

    /** Called on IO by both the picker and the launcher. */
    fun pickKrEntry(dir: File, readIndex: (File) -> String? = ::krIndex): File? {
        val entries = dir.listFiles().orEmpty().filter {
            (it.extension.equals("xp3", true) || it.name.equals("startup.tjs", true) ||
                it.name.equals("config.tjs", true) || it.name.equals("0.ebk", true)) &&
                selectedLaunchFile(dir, it.name, it.extension) != null
        }.sortedWith(compareBy(::krPriority, { it.name.lowercase() }, { it.name }))
        var fallback: File? = null
        for (file in entries) {
            if (file.name.equals("startup.tjs", true)) return file
            if (file.name.equals("config.tjs", true)) return fallback ?: dir
            if (!file.extension.equals("xp3", true)) return fallback ?: file
            val index = readIndex(file)
            if (index == null) {
                if (fallback == null && krPriority(file) < 7) fallback = file
            } else if (index.contains("\"n\":\"startup.tjs\"", ignoreCase = true) ||
                index.contains("\"n\":\"./startup.tjs\"", ignoreCase = true)) {
                return file
            }
        }
        return fallback
    }

    /** A missing manual choice must never silently fall back to a different program. */
    fun selectedPcExe(dir: File, relativePath: String): File? =
        selectedLaunchFile(dir, relativePath, "exe")

    fun selectedLaunchFile(dir: File, relativePath: String, extension: String): File? {
        if (!relativePath.endsWith(".$extension", true) || File(relativePath).isAbsolute ||
            relativePath.split('/').any { it == ".." } || '\\' in relativePath || ':' in relativePath) return null
        return runCatching {
            val root = dir.canonicalFile
            File(root, relativePath).canonicalFile.takeIf {
                it.toPath().startsWith(root.toPath()) && it.extension.equals(extension, true) && it.isFile && it.canRead()
            }
        }.getOrNull()
    }

    /** Stop at a game root. Never guess between siblings or after a partial search. */
    private fun <T> childCandidates(root: File, match: (File) -> T?): List<T> {
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        var remaining = 96
        val found = mutableListOf<T>()
        while (queue.isNotEmpty()) {
            val (parent, depth) = queue.removeFirst()
            val children = parent.listFiles() ?: return emptyList()
            for (child in children) {
                if (!child.isDirectory || child.name.startsWith('.') || child.name.lowercase() in PC_NON_GAME_DIRS ||
                    java.nio.file.Files.isSymbolicLink(child.toPath()) || child.canonicalFile.parentFile != parent) continue
                if (--remaining < 0) return emptyList()
                val candidate = match(child)
                if (candidate != null) {
                    found.add(candidate)
                    if (found.size == 2) return found
                } else if (depth < 2) queue.add(child to depth + 1)
            }
        }
        return found
    }

    internal fun locate(dir: File): Pair<File, ScanResult> {
        val top = scan(dir)
        if (top.engine != EngineType.UNKNOWN || top.multipleGames) return dir to top
        val nested = runCatching {
            childCandidates(dir.canonicalFile) { child ->
                val candidate = scan(child)
                when {
                    candidate.multipleGames -> dir to candidate
                    candidate.engine == EngineType.UNKNOWN || candidate.engine == EngineType.WEB_OTHER -> null
                    else -> child to candidate
                }
            }
        }.getOrNull()
        if (nested != null && nested.size > 1) return dir to top.copy(multipleGames = true)
        return nested?.singleOrNull() ?: (dir to top)
    }

    fun pickPcExe(dir: File): File? {
        fun pickIn(d: File) = chooseExe(d, d.listFiles()?.filter { it.isFile }.orEmpty())
        return try {
            val root = dir.canonicalFile
            val program = pickIn(dir) ?: childCandidates(root, ::pickIn).singleOrNull()?.let { File(dir, it.relativeTo(root).path) }
            program?.takeIf { it.canonicalFile.toPath().startsWith(root.toPath()) }
        } catch (_: Exception) {
            null
        }
    }

    /** 文件夹里有没有能当电脑游戏运行的 .exe（失败提示里决定要不要给「用电脑模式运行」） */
    fun hasPcExe(dir: File): Boolean = pickPcExe(dir) != null
}

/**
 * Ethornell 归档探测。
 *
 * 上游的判据：`system.arc` 的文件头里要能找到 `ipl._bp` 字符串
 * （那是 BGI 引擎的启动脚本名）。只检查前 4KB —— 归档头之后是
 * 压缩数据，不会有这个字符串。
 */
internal object EthornellArchiveProbe {
    fun hasBootstrap(file: File): Boolean = try {
        file.inputStream().use { input ->
            val buf = ByteArray(4096)
            val read = input.read(buf)
            if (read <= 0) {
                false
            } else {
                val text = String(buf, 0, read, Charsets.ISO_8859_1)
                // 上游还接受 "PackFile    " 和 "BURIKO ARC20" 头
                text.contains("ipl._bp") ||
                    text.startsWith("PackFile    ") ||
                    text.startsWith("BURIKO ARC20")
            }
        }
    } catch (_: Exception) {
        false
    }
}

/**
 * UK2 / AVG32 的文件头探测。
 */
internal object Uk2Probe {
    /** UK2 的 .mes 文件头魔数 */
    private const val UK2_MAGIC = "<< UK2 TEXT Ver1.00 >>"

    fun isUk2Mes(file: File): Boolean = startsWith(file, UK2_MAGIC)

    /** 读前 [len] 字节，判断是否以 [prefix] 开头 */
    fun startsWith(file: File, prefix: String): Boolean = try {
        val bytes = prefix.toByteArray(Charsets.ISO_8859_1)
        file.inputStream().use { input ->
            val buf = ByteArray(bytes.size)
            val read = input.read(buf)
            read == bytes.size && buf.contentEquals(bytes)
        }
    } catch (_: Exception) {
        false
    }
}
