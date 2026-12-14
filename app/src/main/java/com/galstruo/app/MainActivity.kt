package com.galstruo.app

import android.content.Intent
import android.os.Bundle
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
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.ThemeMode
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.archive.ExtractManager
import com.galstruo.app.ui.GalStoreApp
import com.galstruo.app.ui.theme.GalStoreTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 从「解压结果」通知点进来：把那次的结果框重新弹出来。
        // 只在第一次创建时处理，转屏重建不会重复弹
        if (savedInstanceState == null) handleExtractIntent(intent)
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

    /** 应用已经开着时点「解压结果」通知，会走这里而不是 onCreate */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExtractIntent(intent)
    }

    private fun handleExtractIntent(intent: Intent?) {
        val id = intent?.getStringExtra(ExtractManager.EXTRA_RESULT_RECORD_ID) ?: return
        // 用掉就删，避免以后别的原因重新投递同一个 intent 时又弹一次
        intent.removeExtra(ExtractManager.EXTRA_RESULT_RECORD_ID)
        ExtractManager.showResult(id)
    }
}
