package com.galstruo.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import com.galstruo.app.data.library.resumeSaveSessions
import com.core.engine.LaunchContract
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.ThemeMode
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.archive.ExtractManager
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.RunMode
import com.galstruo.app.engine.GameScanner
import com.galstruo.app.ui.GalStoreApp
import com.galstruo.app.ui.components.launchGameFromUi
import com.galstruo.app.ui.components.libraryGidForPath
import com.galstruo.app.ui.components.normalizeLocalPath
import com.galstruo.app.ui.theme.GalStoreTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onStart() {
        super.onStart()
        com.galstruo.app.data.download.DownloadManager.restartIfPending()
        resumeSaveSessions()
        com.galstruo.app.ui.components.LaunchAssistant.onReturn()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 从「解压结果」通知点进来：把那次的结果框重新弹出来。
        // 只在第一次创建时处理，转屏重建不会重复弹
        if (savedInstanceState == null) {
            handleExtractIntent(intent)
            handleRunAsPcIntent(intent)
        }
        val settings = SettingsStore(this)
        setContent {
            // 只收集一份设置:第一份真实设置读到前显示空白,读到后直接渲染真实值。
            // 不能用 collectAsStateWithLifecycle(initialValue = UiSettings()):
            // 默认设置里 onboardingDone=false,会让新手引导在每次启动时闪一下。
            var uiSettings by remember { mutableStateOf<UiSettings?>(null) }
            LaunchedEffect(Unit) {
                settings.uiSettings.collect { uiSettings = it }
            }
            val s = uiSettings
            if (s == null) {
                // 与启动画面同色(用 M3 background 角色的近似值,避免闪白/黑屏)
                val blank = if (isSystemInDarkTheme()) Color(0xFF131318) else Color(0xFFFDFBFF)
                Box(Modifier.fillMaxSize().background(blank))
                return@setContent
            }
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (s.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }
            GalStoreTheme(
                darkTheme = darkTheme,
                dynamicColor = s.dynamicColor,
                seedHue = s.seedHue,
            ) {
                GalStoreApp(settings = settings, uiSettings = s)
            }
        }
    }

    /** 应用已经开着时点「解压结果」通知 / 引擎失败页点「用电脑模式运行」，会走这里而不是 onCreate */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExtractIntent(intent)
        handleRunAsPcIntent(intent)
    }

    private fun handleExtractIntent(intent: Intent?) {
        val id = intent?.getStringExtra(ExtractManager.EXTRA_RESULT_RECORD_ID) ?: return
        // 用掉就删，避免以后别的原因重新投递同一个 intent 时又弹一次
        intent.removeExtra(ExtractManager.EXTRA_RESULT_RECORD_ID)
        ExtractManager.showResult(id)
    }

    /**
     * 引擎失败页的「用电脑模式运行」按钮（1.7.6）。
     *
     * 安卓引擎认错了游戏（比如电脑版游戏里刚好也有 data.xp3）→ 引擎界面里启动失败 →
     * 用户点这个按钮 → 回到这里，改用电脑模式（内置 Winlator）启动。
     * 没下载电脑运行包时，launchGameFromUi 会弹出「下载电脑运行包」对话框。
     *
     * MainActivity 是对外公开的（桌面图标要用），所以别的应用也能发这个 action。
     * 为了安全：只接受**游戏库里已有的**、真实存在、并且里面有 .exe 的文件夹。
     */
    private fun handleRunAsPcIntent(intent: Intent?) {
        val session = intent?.getStringExtra("gal_pc_session")
        val previous = if (session != null) {
            intent.removeExtra("gal_pc_session")
            com.galstruo.app.ui.components.LaunchAssistant.finishPc(session,
                intent.getIntExtra("gal_actual_graphics", -1), intent.hasExtra("gal_diagnose"))
        } else null
        intent?.getStringExtra("gal_diagnose")?.let { path ->
            val graphicsStage = intent.getIntExtra("gal_graphics_stage", -1)
            val failedMode = intent.getIntExtra("gal_failed_graphics", -1)
            val requestedMode = intent.getIntExtra("gal_preferred_graphics", -1)
            intent.removeExtra("gal_diagnose")
            lifecycleScope.launch {
                withTimeoutOrNull(5000) { LibraryStore.entries.first { it.isNotEmpty() } }
                val game = libraryGidForPath(path)?.let { LibraryStore.find(it) } ?: return@launch
                val running = previous?.takeIf { it.original.gid == game.gid && it.current() != null }?.plan
                val lostSession = session != null && running == null
                com.galstruo.app.ui.components.LaunchAssistant.begin()
                com.galstruo.app.ui.components.LaunchAssistant.request =
                    com.galstruo.app.ui.components.LaunchAssistant.Request(game, graphics = true,
                        error = if (lostSession) "上次试运行记录已失效，请重新核对 EXE。" else null,
                        failedMode = failedMode, requestedMode = if (lostSession) -1 else requestedMode,
                        graphicsStage = graphicsStage, running = running)
            }
            return
        }
        if (intent?.action != LaunchContract.ACTION_RUN_AS_PC) return
        val raw = intent.getStringExtra(LaunchContract.PC_MODE_GAME_PATH)
        // 用掉就删，避免转屏 / 重新投递时又启动一次
        intent.removeExtra(LaunchContract.PC_MODE_GAME_PATH)
        intent.action = Intent.ACTION_MAIN
        if (raw.isNullOrBlank()) return
        lifecycleScope.launch {
            // 冷启动时游戏库可能还没读完（GalAetherApp 在后台读），最多等 5 秒
            withTimeoutOrNull(5_000) { LibraryStore.entries.first { it.isNotEmpty() } }
            val path = withContext(Dispatchers.IO) {
                val ok = resolveRunAsPcPath(
                    raw = raw,
                    inLibrary = { libraryGidForPath(it) != null },
                    isDirectory = { File(it).isDirectory },
                    hasPcExe = { path ->
                        val selected = libraryGidForPath(path)?.let { LibraryStore.find(it)?.pcExe }
                        if (selected != null) GameScanner.selectedPcExe(File(path), selected) != null
                        else GameScanner.hasPcExe(File(path))
                    },
                )
                ok
            }
            if (path == null) {
                Toast.makeText(
                    this@MainActivity,
                    "没能用电脑模式打开：请在游戏库里把这个游戏的「运行方式」改成「电脑模式」再试",
                    Toast.LENGTH_LONG,
                ).show()
                return@launch
            }
            launchGameFromUi(this@MainActivity, path, RunMode.PC)
        }
    }
}

/**
 * 「用电脑模式运行」收到的路径能不能用（纯函数，方便测试）。能用就返回规整后的路径，不能用就是 null。
 * - 必须是绝对路径，不能带 ..（防止绕到别的地方）
 * - 必须是游戏库里已有的游戏
 * - 必须是真实存在的文件夹，并且里面有电脑游戏的 .exe
 */
internal fun resolveRunAsPcPath(
    raw: String?,
    inLibrary: (String) -> Boolean,
    isDirectory: (String) -> Boolean,
    hasPcExe: (String) -> Boolean,
): String? {
    val p = normalizeLocalPath(raw) ?: return null
    if (!p.startsWith("/")) return null
    if (p.split('/').any { it == ".." }) return null
    if (!inLibrary(p)) return null
    if (!isDirectory(p)) return null
    if (!hasPcExe(p)) return null
    return p
}