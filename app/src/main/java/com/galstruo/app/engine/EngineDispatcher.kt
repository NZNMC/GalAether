package com.galstruo.app.engine

import android.content.Context
import android.net.Uri
import com.galstruo.app.data.library.RunMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.core.nativeplugin.NativePluginInstallState
import com.core.nativeplugin.NativePluginManager
import com.galstruo.app.engine.plugin.EnginePluginBootstrap
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 引擎调度器 —— 把「扫描结果」变成「真正启动」。
 *
 * ## 职责边界
 * ```
 * GameScanner.scan(dir)          判断这是什么引擎
 *         ↓
 * EngineDispatcher.launch(...)   ← 本文件：按引擎分发到对应启动函数
 *         ↓
 * EngineLauncherLite.launchXxx  组装 Intent + 启动 Activity
 *         ↓
 * engine 模块的 Activity        真正跑游戏
 * ```
 *
 * ## 为什么需要这一层
 * `EngineLauncherLite` 有 11 个 `launchXxx()`，参数各不相同
 * （ONS 要 encoding、Siglus 要 language、Xs4 要 joypad……）。
 * UI 不应该知道这些细节 —— 它只知道「用户点了这个游戏，启动了」。
 *
 * 这一层负责：
 * 1. 按 [EngineType] 分发
 * 2. 给每个引擎填**合理的默认参数**（用户第一次玩不需要调这些）
 * 3. **原生插件保障**（KRKR / ONS / ARTEMIS 的 .so 不在 APK lib/ 里）
 * 4. **把 `launchXxx` 的 `Result` 失败翻译成可展示的原因**
 * 5. 统一错误处理
 * 6. runtime pack 预检（缺 pack 会说清楚而不是闪退）
 */
object EngineDispatcher {

    /**
     * 启动结果。
     *
     * 用 sealed class 而不是 Result<Unit>，因为失败原因要分给 UI 看 ——
     * 「未识别引擎」和「缺运行时包」用户要做的事完全不同。
     */
    sealed interface LaunchOutcome {
        /** 成功拉起引擎 Activity */
        data object Started : LaunchOutcome

        /**
         * 引擎识别出来了，但这个引擎我们还没接。
         *
         * 比如 Ren'Py / Ruffle / EasyRPG —— 上游有对应处理，
         * 但我们这版只接了 11 个主力引擎。
         */
        data class Unsupported(val engine: EngineType) : LaunchOutcome

        /** 认不出引擎。UI 应该让用户手动选 */
        data object UnknownEngine : LaunchOutcome

        /** 目录不存在 / 没权限 */
        data class InvalidPath(val message: String) : LaunchOutcome

        /** 缺运行时包（assets 里没有 / 解压失败） */
        data class MissingRuntime(val packId: String, val detail: String) : LaunchOutcome

        /** 启动过程抛异常 */
        data class Failed(val message: String, val cause: Throwable? = null) : LaunchOutcome
    }

    /**
     * 扫描并启动一个游戏目录。
     *
     * @param context 任意 Context
     * @param gameDir 游戏根目录
     * @param rootUri 用户选择的 SAF 根 URI 字符串。用于存档隔离和
     *        「重新授权」提示。没有就传 `Uri.fromFile(gameDir).toString()`
     */
    suspend fun scanAndLaunch(
        context: Context,
        gameDir: File,
        rootUri: String = Uri.fromFile(gameDir).toString(),
        // 运行方式（见 RunMode）：null = 自动，"ANDROID" = 只用安卓引擎，"PC" = 直接电脑模式
        runMode: String? = null,
        // 电脑模式的系统语言（见 PcLocale）：null = 日语
        pcLocale: String? = null,
        // 电脑模式「画面居中放大」：true = 把小窗口游戏放大并居中（默认）
        pcCenterScale: Boolean = true,
        pcExe: String? = null,
        krXp3: String? = null,
        pcWindowed: Boolean? = null,
        pcGraphics: Int? = null,
        resumeLatest: Boolean = false,
        prepareSaves: suspend (File) -> String? = { null },
        onPcEntry: (String) -> String? = { null },
    ): LaunchOutcome {
        sharedStorageBlocked(context, gameDir)?.let { return it }
        val (root, result) = try {
            withContext(Dispatchers.IO) { resolveEntry(gameDir, runMode, pcExe, krXp3) }
        } catch (e: java.io.IOException) {
            return LaunchOutcome.InvalidPath(e.message ?: "无法读取游戏目录")
        } catch (_: SecurityException) {
            return LaunchOutcome.InvalidPath("请检查游戏目录的读取权限。")
        }
        var session: String? = null
        when (result.engine) {
            EngineType.PC -> {
                if (RunMode.normalize(runMode) == RunMode.ANDROID)
                    return LaunchOutcome.Failed("安卓引擎未能识别这个游戏，请在运行设置中选择电脑模式。")
                val relative = File(result.launchTarget).relativeTo(root.absoluteFile).invariantSeparatorsPath
                session = onPcEntry(relative)
                if (!withContext(Dispatchers.IO) { com.winlator.core.AssetSource.isPackReady(context.applicationContext) })
                    return LaunchOutcome.MissingRuntime(PC_PACK_ID, "首次玩 PC 游戏需要先下载 PC 运行包")
            }
            EngineType.UNKNOWN -> return LaunchOutcome.UnknownEngine
            else -> if (result.engine.displayName !in supportedEngineNames()) return LaunchOutcome.Unsupported(result.engine)
        }
        // 存档恢复和接力必须使用与引擎一致的目录，且只在已确认入口后执行。
        prepareSaves(root)?.let { return LaunchOutcome.InvalidPath(it) }
        // PC 挂载与存档使用规范目录，返回游戏库时保留玩家最初关联的路径。
        val launchRoot = if (result.engine == EngineType.PC) gameDir else root
        return launch(context, result, launchRoot, if (launchRoot == gameDir) rootUri else Uri.fromFile(launchRoot).toString(),
            pcLocale, pcCenterScale, pcWindowed, pcGraphics, resumeLatest, session)
    }

    internal fun resolveEntry(dir: File, runMode: String?, pcExe: String?, krXp3: String?): Pair<File, GameScanner.ScanResult> {
        fun invalid(reason: String): Nothing = throw java.io.IOException(reason)
        if (!dir.isDirectory || !dir.canRead()) invalid("目录不存在或无法读取，请检查存储权限。")
        val mode = RunMode.normalize(runMode)
        if (mode == RunMode.ANDROID && krXp3 != null) {
            val file = GameScanner.selectedLaunchFile(dir, krXp3, "xp3")
                ?: invalid("指定的 XP3 已失效，请在运行设置中重新选择。")
            return (file.parentFile ?: invalid("无法访问 XP3 所在的目录")) to
                GameScanner.ScanResult(EngineType.KIRIKIRI, 100, file.name, dir.name)
        }
        val located = if (mode == RunMode.PC) null else GameScanner.locate(dir)
        val base = located?.first ?: dir
        val scan = located?.second
        if (scan?.engine == EngineType.UNKNOWN) return dir to scan
        if (scan?.engine == EngineType.KIRIKIRI) {
            val entry = GameScanner.pickKrEntry(base)
                ?: invalid("未找到 startup.tjs，请在运行设置中手动选择启动 XP3。")
            return base to scan.copy(launchTarget = if (entry == base) "DIR" else entry.name)
        }
        if (scan != null && scan.engine != EngineType.UNKNOWN && scan.engine != EngineType.PC) {
            if (scan.engine == EngineType.RPGMAKER && com.core.rpgmaker.RpgGameEntry.find(base) == null)
                invalid("这是旧版 RPG Maker 工程，请选择电脑模式和游戏 EXE。")
            return base to scan
        }
        val manual = pcExe.takeIf { mode == RunMode.PC }
        val program = when {
            manual != null -> GameScanner.selectedPcExe(dir, manual)
                ?: invalid("指定的 EXE 已失效，请在运行设置中重新选择。")
            scan?.engine == EngineType.PC -> resolvePcExe(scan,dir)
            else -> GameScanner.pickPcExe(dir)
        }
        if (program == null) {
            invalid("无法确定唯一的游戏主程序，请在运行设置中手动选择 EXE。")
        }
        if (program.length() == 0L) invalid("启动程序为空，请检查是否已完整解压。")
        if (program.toPath().any { ':' in it.toString() }) invalid("游戏路径里有冒号，请修改目录名后重试。")
        val canonicalDir = dir.canonicalFile
        val target = program.canonicalFile
        if (!isUnderDir(target,canonicalDir)) invalid("启动文件不在该游戏目录内，请重新选择。")
        return canonicalDir to GameScanner.ScanResult(EngineType.PC, if (manual == null) 60 else 100, target.absolutePath, dir.name)
    }

    /**
     * 用已知的扫描结果启动。
     *
     * [EngineType.UNKNOWN] 时返回 [LaunchOutcome.UnknownEngine] ——
     * 交给 UI 弹引擎选择列表。
     */
    suspend fun launch(
        context: Context,
        result: GameScanner.ScanResult,
        gameDir: File,
        rootUri: String,
        pcLocale: String? = null,
        pcCenterScale: Boolean = true,
        pcWindowed: Boolean? = null,
        pcGraphics: Int? = null,
        resumeLatest: Boolean = false,
        pcSession: String? = null,
    ): LaunchOutcome {
        val dir = gameDir.absolutePath
        val title = result.titleHint ?: gameDir.name

        return try {
            when (result.engine) {
                // PC（Windows .exe）游戏：内置 Winlator，详见下方「PC 游戏」一节
                EngineType.PC -> launchPc(context, result, gameDir, pcLocale, pcCenterScale, pcWindowed, pcGraphics, pcSession)

                // ============================================================
                // KiriKiri —— 最主流的 galgame 引擎
                // ============================================================
                //
                // 默认参数说明：
                // - `renderer = "opengl"`：绝大多数 KRKR 游戏在 GLES 上正常；
                //   如果黑屏可以改成 software
                // - `skipStartupDialogs = true`：跳过引擎自带的配置对话框
                //   （手机上那些对话框很难点）
                // - `defaultFont = ""` + `forceDefaultFont = false`：
                //   **必须显式传**。上游 issue #74：不传的话引擎会读上次
                //   残留的 XML 配置，导致字体永远是被强制过的那个。
                //   注意这两个是 Boolean / String，不是 "0" 字符串 ——
                //   Intent extra 的类型必须对，写 "0" 会让 getBooleanExtra
                //   恒读 false。
                EngineType.KIRIKIRI -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchKirikiri(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        launchTarget = result.launchTarget.takeIf { it != "DIR" },
                        renderer = "opengl",
                        skipStartupDialogs = true,
                        scopedSaveDir = true,
                        defaultFont = "",
                        forceDefaultFont = false,
                    )
                }

                // ============================================================
                // ONS（ONScripter）
                // ============================================================
                //
                // `encoding = "gbk"`：中文汉化的 ONS 游戏绝大多数是 GBK。
                // 日文原版是 sjis。选错会全是乱码 —— 如果用户报乱码，
                // 这里改成 sjis 或让用户在设置里选。
                EngineType.ONS -> {
                    // 1.7.5：素材包不完整（只剩脚本、缺 arc.nsa 等）时 ONScripter 只会一直黑屏。
                    // 启动前先查一下，不完整就直接告诉用户，别让他对着黑屏猜。
                    // 检查本身出任何问题都放行（宁可漏报，不能拦住能玩的游戏）。
                    val assets = runCatching { OnsAssetCheck.check(File(dir.toString())) }.getOrNull()
                    if (assets != null && assets.incomplete) {
                        android.util.Log.w(
                            "EngineDispatcher",
                            "ONS assets incomplete: ${assets.found}/${assets.referenced} " +
                                "archives=${assets.archives} missing=${assets.missingSamples}",
                        )
                        LaunchOutcome.Failed(OnsAssetCheck.userMessage(assets), null)
                    } else {
                        dispatch(context, result.engine) {
                            EngineLauncherLite.launchOns(
                                context = context,
                                gameDir = dir,
                                rootUri = rootUri,
                                title = title,
                                encoding = "gbk",
                                scopedSaveDir = true,
                                ignoreCutout = true,
                            )
                        }
                    }
                }

                // ============================================================
                // Artemis
                // ============================================================
                EngineType.ARTEMIS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchArtemis(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // RPG Maker XP / VX / VX Ace
                // ============================================================
                //
                // ## 这里补的是什么
                // `GameScanner` 早就能识别 `.rgssad` / `.rgss2a` / `.rgss3a`
                // 和 `data/*.rxdata`，但 `EngineDispatcher` 把它归在
                // `Unsupported` 里 —— 于是用户导入 RPG Maker 游戏，
                // 扫描成功、却被告知「引擎暂未接入」。
                //
                // 而 engine 的 `RpgMakerActivity` 是完整移植的，
                // `launchTyrano` 用 `useRpgMakerRuntime = true` 就走它。
                //
                // ## 两个必须传对的参数
                // - `type = "RPG"`：不能留默认的 "Tyrano"，否则 engine
                //   按 Tyrano 的目录结构找文件，找不到就黑屏
                // - `useRpgMakerRuntime = true`：切到 RpgMakerActivity
                //
                // 传错的后果是「能开但存不了档」—— 因为 RPG Maker 的
                // 存档路径与 Tyrano 不同，用错 runtime 会写到引擎读不到的位置。
                EngineType.RPGMAKER -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RPG",
                        useRpgMakerRuntime = true,
                        resumeLatest = resumeLatest,
                    )
                }

                // ============================================================
                // SystemNNN（spt/sys.spt）
                // ============================================================
                //
                // ## 这里补的是什么
                // 扫描器早就能识别 `spt/sys.spt`，manifest 里也一直挂着
                // `com.tyranor.runtime.systemnnn.PlayerActivity` ——
                // 但**没有任何代码调用它**。用户导入 SystemNNN 游戏，
                // 扫描成功、却落在 Unsupported 里被告知「引擎暂未接入」。
                //
                // 这是移植时漏掉的一整条链路：活动在、壳在、只差这一行分发。
                EngineType.SYSTEMNNN -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchSystemNnn(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // Tyrano / VN / WebOther（WebView 壳，TyranoActivity）
                // ============================================================
                EngineType.TYRANO -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "Tyrano",
                    )
                }

                EngineType.VN -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "VN",
                    )
                }

                EngineType.WEB_OTHER -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "WebOther",
                    )
                }

                // ============================================================
                // RPG Maker MV / MZ（同一套壳，走 RpgMakerActivity 运行时）
                // ============================================================
                //
                // 这两个类型要 `useRpgMakerRuntime = true`（:rpgmaker 进程，v1/v2 运行时），
                // 且 TYPE 必须是 `RPG` / `RMMZ` —— 传错会让宿主注入错误的 JS hook，
                // 存档桥与输入重映射静默失效（游戏能开，但存不了档）。
                EngineType.RPG_MV -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RPG",
                        useRpgMakerRuntime = true,
                        resumeLatest = resumeLatest,
                    )
                }

                EngineType.RPG_MZ -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchTyrano(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        type = "RMMZ",
                        useRpgMakerRuntime = true,
                        resumeLatest = resumeLatest,
                    )
                }

                // ============================================================
                // Siglus（Key / VisualArt's 后期）
                // ============================================================
                EngineType.SIGLUS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchSiglus(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        language = null, // auto
                    )
                }

                // ============================================================
                // RealLive / AVG32 / UK2 —— 都走 framebuffer 宿主
                // ============================================================
                //
                // 这三个是 VisualArt's 的老引擎，共用同一个
                // FramebufferGameActivity，靠 GAMES_ENGINE extra 区分。
                EngineType.REALLIVE,
                EngineType.AVG32,
                EngineType.UK2,
                -> {
                    val engineId = when (result.engine) {
                        EngineType.REALLIVE -> "reallive"
                        EngineType.AVG32 -> "avg32"
                        else -> "uk2"
                    }
                    dispatch(context, result.engine) {
                        EngineLauncherLite.launchFramebuffer(
                            context = context,
                            gameDir = dir,
                            rootUri = rootUri,
                            title = title,
                            engineId = engineId,
                            nls = "auto",
                        )
                    }
                }

                // ============================================================
                // FVP
                // ============================================================
                EngineType.FVP -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchFvp(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                }

                // ============================================================
                // Ethornell / BGI
                // ============================================================
                EngineType.ETHORNELL -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchEthornell(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        nls = "sjis",
                    )
                }

                // ============================================================
                // System35 / System4
                // ============================================================
                EngineType.XSYS35 -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchXs35(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        renderer = "auto",
                    )
                }

                EngineType.XSYS4 -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchXs4(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                        scopedSaveDir = true,
                        encoding = "sjis",
                        joypad = "auto",
                    )
                }

                // ============================================================
                // CMVS
                // ============================================================
                //
                // CMVS 宿主不是靠 Intent 启动游戏，而是读 `filesDir/launch.cfg`；
                // 本层没有生成该文件的职责（游戏布局只有 CMVS 自己的解包流程知道），
                // 所以这里会稳定返回失败 —— 至少要让用户看见原因，
                // 而不是点了之后什么都没发生。
                EngineType.CMVS -> dispatch(context, result.engine) {
                    EngineLauncherLite.launchCmvs(
                        context = context,
                        gameDir = dir,
                        rootUri = rootUri,
                        title = title,
                    )
                }

                // ============================================================
                // 以下引擎上游支持、但我们这版确实没接
                // ============================================================
                //
                // 返回 Unsupported 而不是崩溃 —— UI 可以告诉用户
                // 「这个引擎还不支持」并给出替代方案（比如用外部模拟器）。
                //
                // ## 已接但曾经躺在这一组里的
                // Tyrano / VN / WebOther / RPG_MV / RPG_MZ 全部改到上面去了：
                // engine 模块的 `TyranoActivity` 与 `RpgMakerActivity` 是**完整移植**过来的
                // （读全了 LaunchContract 的 SCOPED_SAVE_*/WEB_*/RPG_* 契约），
                // 它们之前被判 Unsupported 不是能力缺失，只是调度器没接。
                EngineType.RENPY,
                EngineType.RUFFLE,
                EngineType.EASYRPG,
                EngineType.YURIS,
                EngineType.CATSYSTEM2,
                EngineType.IMPACTO,
                EngineType.SHIINARIO,
                EngineType.RUNTIME_MODULE,
                EngineType.ANDROID_APP,
                EngineType.PSP,
                EngineType.NINTENDO_SWITCH,
                -> LaunchOutcome.Unsupported(result.engine)

                EngineType.UNKNOWN -> LaunchOutcome.UnknownEngine
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            // ActivityNotFoundException（引擎 Activity 没注册到 Manifest）
            // 是最常见的失败原因之一，单独说明
            val msg = when {
                e is android.content.ActivityNotFoundException ->
                    "找不到引擎页面：${e.message}。可能是 engine 的 Activity 没有注册到 AndroidManifest"
                else -> e.message ?: e::class.java.simpleName
            }
            LaunchOutcome.Failed(msg, e)
        }
    }

    // ================================================================
    // PC 游戏（Windows .exe）—— 内置 Winlator
    // ================================================================

    /** MissingRuntime 里用的 packId：UI 看到它就去下载 PC 运行包。 */
    const val PC_PACK_ID = "winlator"

    /** 和 Winlator 的 Container.MAX_DRIVE_LETTERS 保持一致。 */
    private const val PC_MAX_DRIVES = 8

    /** 防连点：同一时间只允许一个 PC 游戏处于“准备启动”状态。 */
    private val pcLaunching = AtomicBoolean(false)

    /** 「非骁龙提示」只弹一次：记在这个 SharedPreferences 里。 */
    private const val PC_PREFS = "galaether_pc"
    private const val KEY_SOC_WARNED = "soc_warned_v1"

    /**
     * 判断手机是不是高通骁龙芯片（纯函数，方便测试）。
     *
     * Winlator 的图形驱动（Turnip）只支持骁龙的 Adreno 显卡；
     * 天玑 / 麒麟 / Exynos / Tensor 也能试，但可能黑屏、很卡或闪退。
     * - Android 12+：优先看 SOC_MANUFACTURER（骁龙机上是 "QTI"）
     * - 更老的系统：看 SOC_MODEL / HARDWARE / BOARD 里有没有 qcom、sm8550 这类字样
     */
    internal fun isLikelySnapdragon(
        socManufacturer: String?,
        socModel: String?,
        hardware: String?,
        board: String?,
    ): Boolean {
        val soc = socManufacturer?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (soc.isNotEmpty() && soc != "unknown") {
            return soc == "qti" || soc.contains("qualcomm") || soc.contains("qcom")
        }
        return looksQcom(socModel) || looksQcom(hardware) || looksQcom(board)
    }

    private fun looksQcom(v: String?): Boolean {
        val s = v?.trim()?.lowercase(Locale.ROOT) ?: return false
        if (s.contains("qcom") || s.contains("qualcomm") || s.contains("snapdragon")) return true
        for (p in arrayOf("sm", "sdm", "msm", "apq")) {
            if (s.length > p.length && s.startsWith(p) && s[p.length].isDigit()) return true
        }
        return false
    }

    /** 第一次玩电脑游戏时，如果不是骁龙，弹一句提示（只弹一次，不拦着启动）。 */
    private fun warnNonSnapdragonOnce(app: Context) {
        try {
            val sp = app.getSharedPreferences(PC_PREFS, Context.MODE_PRIVATE)
            if (sp.getBoolean(KEY_SOC_WARNED, false)) return
            val s31 = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
            val snapdragon = isLikelySnapdragon(
                if (s31) android.os.Build.SOC_MANUFACTURER else null,
                if (s31) android.os.Build.SOC_MODEL else null,
                android.os.Build.HARDWARE,
                android.os.Build.BOARD,
            )
            sp.edit().putBoolean(KEY_SOC_WARNED, true).apply()
            if (!snapdragon) {
                toastOnMain(
                    app,
                    "提示：你的手机可能不是高通骁龙芯片。电脑游戏在骁龙上最稳定，其他芯片也能试，但可能黑屏、很卡或闪退（这个提示只出现一次）",
                )
            }
        } catch (ignored: Throwable) {
            // 检测失败就当没提示过，不影响启动
        }
    }

    /**
     * PC 游戏启动入口（UI 线程，只做快速检查）。
     *
     * 慢的步骤（首次解压运行环境、建容器、挂载盘符、拉起 Winlator 界面）
     * 全部放进后台线程 [runPcLaunch]，主线程不会卡住。
     */
    private suspend fun launchPc(
        context: Context,
        result: GameScanner.ScanResult,
        gameDir: File,
        pcLocale: String?,
        pcCenterScale: Boolean = true,
        pcWindowed: Boolean? = null,
        pcGraphics: Int? = null,
        session: String? = null,
    ): LaunchOutcome {
        val app = context.applicationContext
        val exe = resolvePcExe(result, gameDir)
            ?: return LaunchOutcome.Failed("这个文件夹里没找到能运行的 .exe，请确认游戏已经解压完整", null)
        if (!com.winlator.core.AssetSource.isPackReady(app)) {
            return LaunchOutcome.MissingRuntime(PC_PACK_ID, "首次玩 PC 游戏需要先下载 PC 运行包")
        }
        val exeFile = canonicalOf(exe)
        val dirFile = canonicalOf(gameDir)
        val mountDir = if (isUnderDir(exeFile, dirFile)) dirFile else (exeFile.parentFile ?: dirFile)
        val exePath = exeFile.absolutePath
        val mountPath = mountDir.absolutePath
        if (exePath.contains(':') || mountPath.contains(':')) {
            return LaunchOutcome.Failed("游戏路径里有冒号「:」，PC 运行环境识别不了，请把文件夹名里的冒号去掉后再试", null)
        }
        return preparePcLaunch(pcLaunching, prepare = {
            warnNonSnapdragonOnce(app)
            toastOnMain(app, "正在准备 PC 运行环境…")
            withContext(Dispatchers.IO) {
                preparePcIntent(app, exePath, mountPath, pcLocale, pcCenterScale).apply {
                    putExtra(com.core.engine.LaunchContract.PC_FALLBACK_PATH, mountPath)
                    putExtra("gal_library_path", gameDir.absolutePath)
                    session?.let { putExtra("gal_pc_session", it) }
                    val soc = android.os.Build.VERSION.SDK_INT >= 31
                    val snapdragon = isLikelySnapdragon(
                        if (soc) android.os.Build.SOC_MANUFACTURER else null,
                        if (soc) android.os.Build.SOC_MODEL else null,
                        android.os.Build.HARDWARE, android.os.Build.BOARD)
                    putExtra("gal_prefer_compatibility", !snapdragon)
                    pcWindowed?.let { putExtra("galaether_window", it) }
                    pcGraphics?.takeIf { it in 0..3 }?.let { putExtra("gal_graphics_trial", it) }
                }
            }
        }) { intent ->
            if (context is androidx.lifecycle.LifecycleOwner) {
                check(context.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                    "应用已切到后台，请回到游戏库重新启动。"
                }
            }
            app.startActivity(intent)
        }
    }

    internal suspend fun <T> preparePcLaunch(
        busy: AtomicBoolean,
        prepare: suspend () -> T,
        start: (T) -> Unit,
    ): LaunchOutcome {
        if (!busy.compareAndSet(false, true)) return LaunchOutcome.Failed("另一个游戏正在准备中，请稍后再试。")
        return try {
            val target = prepare()
            start(target)
            LaunchOutcome.Started
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            LaunchOutcome.Failed("PC 游戏启动失败：${e.message ?: e::class.java.simpleName}", e)
        } finally {
            busy.set(false)
        }
    }

    private fun preparePcIntent(app: Context, exePath: String, mountPath: String, pcLocale: String?,
                                pcCenterScale: Boolean): android.content.Intent {
        if (com.winlator.xenvironment.RootFSInstaller.isInstallNeeded(app)) {
            toastOnMain(app, "第一次启动要解压 PC 运行环境，大约需要 1～3 分钟，请不要退出应用…")
        }
        var halfShown = false
        val ok = com.winlator.xenvironment.RootFSInstaller.installIfNeededHeadless(app) { p ->
            if (p >= 50 && !halfShown) {
                halfShown = true
                toastOnMain(app, "PC 运行环境准备中…已完成一半")
            }
        }
        check(ok) { "PC 运行环境准备失败，请重新下载 PC 运行包后再试" }
        val container = com.winlator.container.ContainerManager(app).getOrCreateDefaultContainer()
        check(container != null) { "找不到 PC 运行容器，请重试" }
        val current: String = container.drives ?: ""
        val newDrives = pcDrivesFor(current, mountPath)
        check(newDrives != null) { "PC 运行环境识别不了这个游戏的位置，请把游戏文件夹移动到手机的 Download 文件夹后再试" }
        if (newDrives != current) {
            container.drives = newDrives
            container.saveData()
        }
        return android.content.Intent(app, com.winlator.XServerDisplayActivity::class.java)
            .putExtra("container_id", container.id)
            .putExtra("exec_path", exePath)
            // 电脑模式语言：日语 / 简体中文 / 繁体中文，决定代码页和字体，防乱码
            .putExtra("galaether_locale", com.galstruo.app.data.library.PcLocale.normalize(pcLocale))
            // 画面居中放大：比屏幕小的游戏窗口放大并放到正中间（游戏里侧边菜单也能随时开关）
            .putExtra("galaether_force_fullscreen", pcCenterScale)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 找到要运行的 exe：优先用扫描结果里的 launchTarget，不行就重新扫一次这个文件夹。 */
    private fun resolvePcExe(result: GameScanner.ScanResult, gameDir: File): File? {
        val target = result.launchTarget
        if (!target.isNullOrBlank() && target != "DIR") {
            val f = File(target).let { if (it.isAbsolute) it else File(gameDir, target) }
            return f.takeIf { it.isFile && it.extension.equals("exe", true) && isUnderDir(canonicalOf(it), canonicalOf(gameDir)) }
        }
        val again = runCatching { GameScanner.scan(gameDir) }.getOrNull() ?: return null
        if (again.engine != EngineType.PC) return null
        val t2 = again.launchTarget
        if (t2.isNullOrBlank() || t2 == "DIR") return null
        val f2 = File(t2).let { if (it.isAbsolute) it else File(gameDir, t2) }
        return if (f2.isFile && f2.name.endsWith(".exe", ignoreCase = true)) f2 else null
    }

    /**
     * 计算挂载后的盘符串（Winlator 格式：`D:/path1E:/path2`）。
     *
     * Winlator 的 unixToDOSPath 取“第一个路径是目标前缀”的盘符，所以：
     * - 第一个命中的盘符正好是游戏目录或它的上级目录 → 原样返回；
     * - 已有盘符正好指向游戏目录 → 把它挪到最前；
     * - 否则分配一个空闲字母（D..Y）放到最前；8 个都占满时，
     *   踢掉最后一个不是 D:/E: 的映射。
     * 路径为空或含冒号返回 null（冒号会破坏盘符串格式）。
     */
    internal fun pcDrivesFor(drives: String?, mountPath: String): String? {
        val target = mountPath.trimEnd('/')
        if (target.isEmpty() || target.contains(':')) return null
        val list = parseDrives(drives ?: "").toMutableList()
        val first = list.firstOrNull { target.startsWith(it.second) }
        if (first != null) {
            val p = first.second.trimEnd('/')
            if (p.isEmpty() || p == target || target.startsWith("$p/")) return drives ?: ""
        }
        val same = list.indexOfFirst { it.second.trimEnd('/') == target }
        if (same >= 0) {
            val e = list.removeAt(same)
            list.add(0, e)
            return joinDrives(list)
        }
        val used = list.map { it.first.uppercaseChar() }.toSet()
        var letter: Char? = if (list.size < PC_MAX_DRIVES) ('D'..'Y').firstOrNull { it !in used } else null
        if (letter == null) {
            val idx = list.indexOfLast { it.first.uppercaseChar() != 'D' && it.first.uppercaseChar() != 'E' }
            if (idx < 0) return null
            letter = list.removeAt(idx).first
        }
        list.add(0, letter to target)
        return joinDrives(list)
    }

    /** 和 Winlator Container.drivesIterator 相同的解析方式。 */
    internal fun parseDrives(drives: String): List<Pair<Char, String>> {
        val out = ArrayList<Pair<Char, String>>()
        var index = drives.indexOf(':')
        while (index > 0) {
            val next = drives.indexOf(':', index + 1)
            val end = if (next != -1) next - 1 else drives.length
            if (end < index + 1) break
            out.add(drives[index - 1] to drives.substring(index + 1, end))
            index = next
        }
        return out
    }

    private fun joinDrives(list: List<Pair<Char, String>>): String =
        list.joinToString("") { "${it.first}:${it.second}" }

    private fun isUnderDir(child: File, dir: File): Boolean {
        return child != dir && child.toPath().startsWith(dir.toPath())
    }

    private fun canonicalOf(f: File): File =
        runCatching { f.canonicalFile }.getOrDefault(f.absoluteFile)

    private fun toastOnMain(app: Context, msg: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { android.widget.Toast.makeText(app, msg, android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    // ================================================================
    // 启动包装
    // ================================================================

    /**
     * 统一启动包装：插件保障 → 真正拉起 → 把失败翻译成 [LaunchOutcome]。
     *
     * ## 为什么必须检查 `Result`
     * `EngineLauncherLite.launchXxx()` 全部是 `runCatching { ... }`，前置校验
     * （游戏目录不存在、runtime pack 解压失败、存档目录建不出来、
     * Ethornell 的 `nls` 非法、CMVS 缺 `launch.cfg` ……）都以 **失败 Result**
     * 的形式返回，而不是抛异常。
     *
     * 旧实现直接 `LaunchOutcome.Started`，等于把这些失败全部吞掉：
     * 用户点「开始游戏」，界面提示「已启动」，然后什么都没发生 ——
     * 这是「引擎跑不起来」里最难排查的一类，因为日志里连异常都没有。
     */
    private inline fun dispatch(
        context: Context,
        engine: EngineType,
        launch: () -> Result<Unit>,
    ): LaunchOutcome {
        pluginBlocker(context, engine)?.let { return it }
        launch().exceptionOrNull()?.let { return classifyLaunchFailure(it) }
        return LaunchOutcome.Started
    }

    /**
     * KRKR / ONS / ARTEMIS 的 `.so` 不在 APK 的 `lib/` 里（见 `app/build.gradle.kts`
     * 的 jniLibs excludes），而是打成 `assets/nativeplugins/<engine>.zip.xz`，
     * 由 [EnginePluginBootstrap] 解压到 `filesDir/engine_plugins/<engine>/current/arm64-v8a/`。
     * 引擎宿主按**绝对路径** `System.load` 那里的 so，没解压就是启动即失败。
     *
     * ## 为什么这里不直接调 `ensureForLaunch()`
     * `ensureForLaunch()` 在未安装时会**同步**解压（kirikiroid2 13.5MB + artemis 5.4MB），
     * 而本函数的调用方在 UI 线程（`GalStoreApp` 的 `onLaunchGame` 里紧跟着弹 Toast）。
     * 首次点启动若正好撞上预装没跑完，同步解压会把主线程卡住 → ANR。
     *
     * 所以先只**读**状态（纯 prefs + 文件存在性，无 IO 放大）：
     * - 已安装且启用 → 放行
     * - 已安装但被用户关掉 → 调 `ensureForLaunch` 强制启用（只写 prefs，很快）
     * - 未安装 → 预装还在跑，让用户重试即可，不阻塞主线程
     * - 目录损坏 → 明确报错，让用户重装插件
     */
    private fun pluginBlocker(context: Context, engine: EngineType): LaunchOutcome? {
        val engineId = when (engine) {
            EngineType.KIRIKIRI -> "kirikiroid2"
            EngineType.ONS -> "ons"
            EngineType.ARTEMIS -> "artemis"
            else -> return null
        }
        val state = try {
            when (engine) {
                EngineType.KIRIKIRI -> NativePluginManager.kirikiroid2InstallState(context)
                EngineType.ONS -> NativePluginManager.onsInstallState(context)
                else -> NativePluginManager.artemisInstallState(context)
            }
        } catch (_: Throwable) {
            // 读状态本身失败不该阻断启动：交给宿主自己的 loadLibraries 报错。
            return null
        }
        return when (state) {
            NativePluginInstallState.INSTALLED_ENABLED -> null
            NativePluginInstallState.INSTALLED_DISABLED -> {
                val failure = EnginePluginBootstrap.ensureForLaunch(context, engine)
                if (failure == null) {
                    null
                } else {
                    LaunchOutcome.MissingRuntime(
                        packId = engineId,
                        detail = "引擎插件被关闭且无法自动启用，请在设置里重新启用 $engineId 插件",
                    )
                }
            }
            NativePluginInstallState.NOT_INSTALLED -> LaunchOutcome.MissingRuntime(
                packId = engineId,
                detail = "引擎插件正在首次解压（$engineId），请稍等几秒再点一次「开始游戏」",
            )
            NativePluginInstallState.INVALID -> LaunchOutcome.MissingRuntime(
                packId = engineId,
                detail = "引擎插件文件不完整（$engineId），请重新安装或清除应用数据后重试",
            )
        }
    }

    /**
     * `launchXxx` 失败 → [LaunchOutcome]。
     *
     * 这里只按**消息内容**粗分类，不做脆弱的结构判断：
     * `require`/`check` 抛出的 `IllegalArgumentException`/`IllegalStateException`
     * 都带中文说明，直接透传给 UI 比替换成「启动失败」有用得多。
     */
    private fun classifyLaunchFailure(cause: Throwable): LaunchOutcome {
        val message = cause.message?.takeIf { it.isNotBlank() }
        val text = message ?: cause::class.java.simpleName
        val lowered = text.lowercase(Locale.ROOT)
        val runtimeRelated = lowered.contains("运行库") ||
            lowered.contains("runtime pack") ||
            lowered.contains("assets/engine-runtime") ||
            lowered.contains("解压失败")
        return when {
            cause is android.content.ActivityNotFoundException -> LaunchOutcome.Failed(
                "找不到引擎页面：${cause.message}。可能是 engine 的 Activity 没有注册到 AndroidManifest",
                cause,
            )
            runtimeRelated -> LaunchOutcome.MissingRuntime(
                packId = guessPackId(lowered),
                detail = text,
            )
            cause is IllegalArgumentException -> LaunchOutcome.InvalidPath(text)
            else -> LaunchOutcome.Failed(text, cause)
        }
    }

    private fun guessPackId(loweredMessage: String): String = when {
        loweredMessage.contains("krkrsdl3") -> "krkrsdl3"
        loweredMessage.contains("siglus") -> "siglus"
        loweredMessage.contains("fvp") || loweredMessage.contains("librfvp") -> "fvp"
        loweredMessage.contains("ethornell") -> "ethornell"
        loweredMessage.contains("xsystem") -> "xsystem"
        loweredMessage.contains("cmvs") -> "cmvs"
        loweredMessage.contains("systemnnn") -> "systemnnn"
        loweredMessage.contains("ijk") -> "ijk"
        else -> "unknown"
    }

    /**
     * Android 11+ 共享存储可读性检查。
     *
     * `MANAGE_EXTERNAL_STORAGE` 已在清单里声明，但没有它时 `File.isDirectory`
     * 依然可能返回 true，而 `listFiles()` 直接给 null —— 扫描器只能回 `UNKNOWN`，
     * 用户看到「认不出引擎」。把真实原因提前说出来。
     *
     * 只对**共享存储**路径做提示：应用私有目录（`filesDir` / `getExternalFilesDir`）
     * 不需要该权限，误报会挡住正常启动。
     */
    private fun sharedStorageBlocked(context: Context, gameDir: File): LaunchOutcome? {
        val path = try {
            gameDir.canonicalPath
        } catch (_: Throwable) {
            gameDir.absolutePath
        }
        if (isUnderAppPrivateStorage(context, path)) return null
        if (!isSharedStoragePath(path)) return null
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            (
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                    runCatching { android.os.Environment.isExternalStorageManager() }.getOrDefault(false)
            )
        if (granted) return null
        return LaunchOutcome.InvalidPath(
            "没有存储权限，读不到 ${gameDir.absolutePath}。" +
                "请在 系统设置 → 应用 → GalAether → 权限 中允许「存储」或「文件和媒体」后重试",
        )
    }

    /**
     * 应用私有目录（`filesDir` / `cacheDir` / `getExternalFilesDir`）不需要
     * `MANAGE_EXTERNAL_STORAGE`，误报会挡住正常启动。
     */
    private fun isUnderAppPrivateStorage(context: Context, canonicalPath: String): Boolean {
        val roots = buildList {
            // 显式标注 String? —— canonicalPath 是平台类型 String!，
            // runCatching 的泛型参数在 delegate 链里推断不出来。
            runCatching { context.applicationContext.filesDir.canonicalPath }
                .getOrNull()?.let { add(it) }
            runCatching { context.applicationContext.cacheDir.canonicalPath }
                .getOrNull()?.let { add(it) }
            runCatching {
                context.applicationContext.getExternalFilesDir(null)?.canonicalPath.orEmpty()
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        // 一个都拿不到时保守放行：宁可让宿主自己报错，也不要在能用的设备上误报。
        if (roots.isEmpty()) return true
        return roots.any { canonicalPath.startsWith(it) }
    }

    /**
     * `/storage/emulated/0/...`、`/storage/<卷>/...`、`/sdcard/...` 都算共享存储。
     * 应用私有外部目录（`/storage/emulated/0/Android/data/<pkg>/...`）不算。
     */
    private fun isSharedStoragePath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        if (normalized.contains("/Android/data/")) return false
        if (normalized.contains("/Android/obb/")) return false
        return normalized.startsWith("/storage/") || normalized.startsWith("/sdcard/")
    }

    /**
     * 预检所有 runtime pack 是否就绪。
     *
     * ## 为什么要预检
     * 引擎首次启动时会调 `NativeRuntimePack.ensure()` 从 assets 解压
     * 大体积 .so（siglus 24MB / krkrsdl3 27MB / rfvp 40MB…）。
     * 这个过程要几十秒，且如果 assets 里缺包会直接失败。
     *
     * 在用户点「开始游戏」时先跑一遍预检，可以在启动前就发现
     * 「这个安装包是坏的」，而不是让用户对着黑屏等一分钟。
     *
     * @return 缺的 pack id 列表。空列表表示全部就绪
     */
    /**
     * 当前**真正支持**的引擎显示名清单。
     *
     * ## 为什么要暴露这个
     * `Unsupported` 的错误提示要告诉用户「当前支持哪些」。如果那个列表
     * 是硬编码在 UI 里的字符串，那么每次接入新引擎都会忘记更新它 ——
     * 这次审计就发现 UI 的清单里漏了 RPG Maker 和 SystemNNN。
     *
     * 所以把它放在这里，与 `launch()` 的 when 分支**在同一文件**，
     * 改分支时更容易同时看到这个清单。
     *
     * 注意：`EASYRPG` / `RENPY` / `SHIINARIO` / `YURIS` 不在里面 ——
     * engine 模块没有这四个引擎的宿主 Activity，扫描器认得出但跑不了。
     * 它们的正确归宿是「告诉用户用外部模拟器」而不是假装支持。
     */
    fun supportedEngineNames(): List<String> = listOf(
        EngineType.KIRIKIRI,
        EngineType.ONS,
        EngineType.ARTEMIS,
        EngineType.TYRANO,
        EngineType.SIGLUS,
        EngineType.REALLIVE,
        EngineType.AVG32,
        EngineType.UK2,
        EngineType.FVP,
        EngineType.ETHORNELL,
        EngineType.XSYS35,
        EngineType.XSYS4,
        EngineType.CMVS,
        EngineType.SYSTEMNNN,
        EngineType.RPGMAKER,
        EngineType.RPG_MV,
        EngineType.RPG_MZ,
        EngineType.VN,
        EngineType.WEB_OTHER,
    ).map { it.displayName }
    fun preflightRuntimePacks(context: Context): List<String> {
        // ============================================================
        // 单一事实源：GalAetherApp.RUNTIME_PACKS
        // ============================================================
        //
        // ## 为什么改成引用而不是各写一份
        // 之前这里是一份硬编码的字符串列表，而
        // `GalAetherApp.RUNTIME_PACKS` 是另一份常量列表 ——
        // **同样的 8 个 pack 写了两遍**。
        //
        // 两份清单必然漂移：将来上游加一个 pack，改了 A 处忘了 B 处，
        // 结果就是「启动前预检说齐了，实际 bootJob 没解压」——
        // 症状是首次启动某个引擎必然失败，而且日志里看不出原因。
        //
        // 现在只有一处定义（GalAetherApp.RUNTIME_PACKS），
        // 这里直接引用。改任何一个引擎的 pack 清单只需动一个地方。
        //
        // 注意：GalAetherApp.RUNTIME_PACKS 是 private —— 需要改成 internal。
        val required = com.galstruo.app.GalAetherApp.RUNTIME_PACKS
        return required.filter { packId ->
            try {
                // 直接用 engine 模块的公开 API。
                // NativeRuntimePack.ensure 返回 true 表示
                // 「已解压且校验通过，可以 dlopen」。
                !com.core.nativeplugin.NativeRuntimePack.ensure(context, packId)
            } catch (_: Exception) {
                true
            }
        }
    }
}
