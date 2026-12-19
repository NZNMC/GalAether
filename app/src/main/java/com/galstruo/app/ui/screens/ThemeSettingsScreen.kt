package com.galstruo.app.ui.screens

import androidx.compose.foundation.selection.toggleable
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.components.ActionPill
import androidx.compose.ui.graphics.graphicsLayer
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.Coil
import com.galstruo.app.BuildConfig
import com.galstruo.app.data.FontSize
import com.galstruo.app.data.ListStyle
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.ThemeMode
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.archive.SmartArchive
import com.galstruo.app.data.download.DownloadDir
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.emulator.Emulator
import com.galstruo.app.data.emulator.EmulatorRepository
import com.galstruo.app.data.library.SpoilerGate
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.network.NetConfig
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.TagGroup
import com.galstruo.app.data.update.UpdateChecker
import com.galstruo.app.ui.components.ColorWheel
import com.galstruo.app.ui.components.PreferenceCard
import com.galstruo.app.ui.components.PreferenceDivider
import com.galstruo.app.ui.components.PreferenceSection
import com.galstruo.app.ui.components.StatusBarProtection
import com.galstruo.app.ui.glass.glassLightField
import com.galstruo.app.ui.kit.contentWidthLimit
import com.galstruo.app.ui.theme.DEFAULT_SEED_HUE
import com.galstruo.app.ui.theme.LocalAppDarkTheme
import com.galstruo.app.ui.theme.m3RoleColor
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Rectangle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    coil.annotation.ExperimentalCoilApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
@Composable
fun ThemeSettingsScreen(
    settings: SettingsStore,
    uiSettings: UiSettings,
    onBack: () -> Unit,
    /**
     * 打开某个网盘的登录页（用 WebView 打开官网，用户自己登录）。
     *
     * 传 panKey（"quark" / "baidu" / …），主框架据此导航到
     * `netdiskLogin/{pan}` 路由。
     */
    onOpenNetdiskLogin: (String) -> Unit = {},
    /** 打开「法律与许可」二级页面。null 时不显示该入口（详情页复用本组件时用得上）。 */
    onOpenLegal: (() -> Unit)? = null,
    /** 打开开发者页。null 时不显示入口。 */
    onOpenDeveloper: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var hue by remember(uiSettings.seedHue) {
        mutableFloatStateOf(if (uiSettings.seedHue in 0..359) uiSettings.seedHue.toFloat() else DEFAULT_SEED_HUE)
    }
    // 外部服务配置：本地编辑态，点保存才写回 DataStore
    var netdiskHost by rememberSaveable(uiSettings.netdiskHost) {
        mutableStateOf(uiSettings.netdiskHost)
    }
    var nextMoeKey by rememberSaveable(uiSettings.nextMoeKey) {
        mutableStateOf(uiSettings.nextMoeKey)
    }
    // 解析服务的连通性测试状态
    var probing by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<String?>(null) }
    // 数据统计:收藏数、下载完成数、图片缓存大小
    val context = LocalContext.current
    val favorites by FavoriteStore.favorites.collectAsStateWithLifecycle()
    val records by DownloadManager.records.collectAsStateWithLifecycle()
    val doneCount = records.count { it.state == "DONE" }
    var cacheSizeText by remember { mutableStateOf("计算中…") }
    LaunchedEffect(Unit) {
        cacheSizeText = withContext(Dispatchers.IO) {
            formatSize(Coil.imageLoader(context).diskCache?.size ?: 0L)
        }
    }
    fun clearCache() {
        scope.launch {
            withContext(Dispatchers.IO) {
                Coil.imageLoader(context).diskCache?.clear()
                Coil.imageLoader(context).memoryCache?.clear()
            }
            cacheSizeText = "0 B"
            Toast.makeText(context, "图片缓存已清除", Toast.LENGTH_SHORT).show()
        }
    }
    // 网络代理(修改立即生效)
    //
    // 这些输入框用 rememberSaveable 而不是 remember(uiSettings.x) 播种。
    // `remember(uiSettings.proxyHost)` 的 key 是 DataStore 里的值,而输入框的
    // onValueChange 又立刻写 DataStore → 写回 → key 变化 → **用新值重新初始化**,
    // 形成一个"打字 → 外部变化 → 重置编辑态"的回路。慢设备上表现为光标跳动、
    // 输入丢字。这里只在首次进入时播种,之后由本地状态主导。
    var proxyOn by rememberSaveable { mutableStateOf(uiSettings.proxyEnabled) }
    var proxyHost by rememberSaveable { mutableStateOf(uiSettings.proxyHost) }
    var proxyPort by rememberSaveable { mutableStateOf(uiSettings.proxyPort.toString()) }

    fun applyProxy() {
        val port = proxyPort.toIntOrNull() ?: 7890
        NetConfig.update(proxyOn, proxyHost.trim(), port)
        scope.launch { settings.setProxy(proxyOn, proxyHost.trim(), port) }
    }

    // 自选下载目录(系统文件夹选择器)
    var dirLabel by remember { mutableStateOf("") }
    var directoryUri by remember(uiSettings.downloadUri) { mutableStateOf(uiSettings.downloadUri) }
    LaunchedEffect(directoryUri) {
        if (directoryUri.isNotBlank() && !DownloadDir.isSet()) {
            DownloadDir.update(Uri.parse(directoryUri))
        }
        dirLabel = withContext(Dispatchers.IO) { DownloadDir.label }.ifBlank {
            if (directoryUri.isNotBlank()) "自选目录（无法读取名称）" else ""
        }
    }
    val dirLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                // 持久授权,重启后仍可写入所选文件夹
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
            }
            DownloadDir.update(uri)
            scope.launch { settings.setDownloadUri(uri.toString()) }
            directoryUri = uri.toString()
            Toast.makeText(context, "下载目录已设置", Toast.LENGTH_SHORT).show()
        }
    }

    // 检查更新(GitHub Releases 直连失败自动回退国内加速镜像)
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0) }
    var updateInfo by remember { mutableStateOf<UpdateChecker.ReleaseInfo?>(null) }
    var updateFailure by remember { mutableStateOf<String?>(null) }

    fun checkUpdate() {
        if (checkingUpdate) return
        scope.launch {
            checkingUpdate = true
            try {
                val latest = UpdateChecker.check()
                // 用户点过"跳过此版本"的版本不再弹窗提示
                updateInfo = latest?.takeIf {
                    it.tag != uiSettings.skippedVersion &&
                        UpdateChecker.isNewer(it.tag, BuildConfig.VERSION_NAME)
                }
                if (updateInfo == null) {
                    Toast.makeText(
                        context,
                        if (latest != null && latest.tag == uiSettings.skippedVersion) {
                            "最新版 ${latest.tag} 已跳过,不再提示"
                        } else if (latest == null) {
                            "GitHub 最新发布没有可用的 APK 安装包"
                        } else {
                            "已是最新版本（${latest.tag}）"
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } catch (e: Exception) {
                updateFailure = e.message ?: "网络连接失败"
            } finally {
                checkingUpdate = false
            }
        }
    }

    // Galgame 模拟器:应用内下载安装包后唤起系统安装
    val installedEmulators = remember { mutableStateMapOf<String, Boolean>() }
    LifecycleResumeEffect(Unit) {
        EmulatorRepository.list.forEach { emulator ->
            installedEmulators[emulator.name] = EmulatorRepository.isInstalled(context, emulator)
        }
        onPauseOrDispose { }
    }
    var emulatorBusy by remember { mutableStateOf<String?>(null) }
    var emulatorProgress by remember { mutableStateOf(0) }

    fun installEmulator(emulator: Emulator) {
        if (emulatorBusy != null) return
        scope.launch {
            emulatorBusy = emulator.name
            emulatorProgress = 0
            try {
                val apk = EmulatorRepository.download(emulator) { emulatorProgress = it }
                Toast.makeText(context, "下载完成,正在打开安装…", Toast.LENGTH_SHORT).show()
                SmartArchive.installApk(context, apk)
            } catch (e: Exception) {
                Toast.makeText(context, "下载失败:${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                emulatorBusy = null
            }
        }
    }

    // 关于:隐私政策 / 开源许可 / 免责声明 / 开发信息
    var showPrivacy by remember { mutableStateOf(false) }
    var showLicense by remember { mutableStateOf(false) }
    var showDisclaimer by remember { mutableStateOf(false) }
    var showDevInfo by remember { mutableStateOf(false) }

    // ============================================================
    // NSFW 年龄门禁
    // ============================================================
    //
    // 判据与法律理由见 com.galstruo.app.core.NsfwPolicy 的文件头，
    // 这里只负责把「开关」和「确认」串起来。
    //
    // 关键点：**开关本身不直接写 showNsfw**。它问的是
    // NsfwPolicy.isAgeConfirmed —— 没确认过就先把确认对话框拿出来，
    // 确认之后才真正把开关打开（见下面的 onCheckedChange）。
    //
    // 两个状态：
    // - showNsfwConfirm = 当前是否显示确认对话框
    // - 对话框里的两个按钮各自决定"确认为真"还是"什么都不变"
    var showNsfwConfirm by remember { mutableStateOf(false) }

    /** 首次确认还是重新确认（文案不同，但都必须走完整流程） */
    val nsfwNeedsReconfirm = remember(uiSettings.nsfwAgeConfirmedAt, uiSettings.nsfwAgeConfirmVersion) {
        com.galstruo.app.core.NsfwPolicy.needsReconfirm(
            uiSettings.nsfwAgeConfirmedAt,
            uiSettings.nsfwAgeConfirmVersion,
        )
    }

    /** 本机是否已经确认过**当前版本**的年龄告知（不看 showNsfw） */
    val nsfwAgeOk = uiSettings.nsfwAgeConfirmed

    /**
     * 用户拨动「显示限制级内容」开关时的**唯一入口**。
     *
     * 三个分支：
     * 1. 关掉 → 直接关。**不清除确认时间戳** —— 下次开启不用重新确认
     * 2. 想打开但没确认过 → 弹对话框，开关保持关闭
     * 3. 想打开且已确认 → 直接打开
     *
     * 为什么不写成 `if (want && !nsfwAgeOk) { dialog = true }; if (want) setShowNsfw(want)`：
     * 那样会先弹对话框、同时把开关也打开 —— 用户看到开关是开的、
     * 内容是出来的，但对话框还挂在那里问"你满 18 了吗"。
     * 顺序必须是"先确认，后生效"。
     */
    fun onToggleNsfw(want: Boolean) {
        when {
            !want -> scope.launch { settings.setShowNsfw(false) }
            nsfwAgeOk -> scope.launch { settings.setShowNsfw(true) }
            else -> showNsfwConfirm = true
        }
    }

    // ============================================================
    // 云同步（GitHub 登录 / WebDAV 配置 / 同步状态）
    // ============================================================
    //
    // ★ 这一块的状态与逻辑**已经全部搬到各自的 Screen 文件里**：
    //   - GitHub 登录态 / 自动同步开关 / 设备码登录框 / 退出确认
    //       → GithubSyncScreen.kt 的 GithubSyncBlock
    //   - WebDAV 地址 / 账号 / 密码 / 测试连接
    //       → WebdavSyncScreen.kt 的 WebdavSyncBlock
    //   - 同步状态 / 立即同步 / 从云端恢复
    //       → GithubSyncScreen.kt 的 SyncStatusBlock
    //
    // 原因：这三块现在各有一个**独立页面**（「我的」页的三个按钮），
    // 设置页这里只是第二个入口。状态若留在本函数体里，独立页就用不上，
    // 于是必然演变成两套会漂移的实现（改了设置页忘了独立页）。
    // 状态跟着内容走，两个入口调同一个 @Composable。
    //
    // 本函数体不再需要 syncStatus / webdavUrl / showGitLogin 等局部变量。

    var sizing by rememberSaveable { mutableStateOf(false) }
    if (sizing) {
        com.galstruo.app.ui.SizeEditor(uiSettings.componentSizes, dismiss = { sizing = false }) { values ->
            scope.launch { settings.setComponentSizes(values) }
            sizing = false
        }
    }
    SettingsPages(
        animationsEnabled = uiSettings.animationsEnabled,
        glassEnabled = uiSettings.glassEnabled,
        onBack = onBack,
        directory = dirLabel,
        chooseDirectory = { dirLauncher.launch(null) },
        checkingUpdate = checkingUpdate,
        checkUpdate = ::checkUpdate,
    ) { category ->
        when (category) {
            SettingsCategory.Appearance -> {
                SettingsGroup("主色调") {
                    val supportsWallpaper = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    val followsWallpaper = supportsWallpaper && uiSettings.dynamicColor
                    var wheelOpen by rememberSaveable { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("谷歌蓝" to 258, "樱粉" to 5, "薄荷绿" to 168,
                            "青紫" to 310, "珊瑚橙" to 43, "柠檬黄" to 105).forEach { (name, presetHue) ->
                            val selected = !followsWallpaper && uiSettings.seedHue == presetHue
                            val swatch = m3RoleColor(presetHue.toFloat(), "primary", LocalAppDarkTheme.current)
                            Box(Modifier.weight(1f).height(44.dp).springClickable {
                                hue = presetHue.toFloat()
                                scope.launch { settings.setSeedHue(presetHue) }
                            }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(31.dp).background(swatch, androidx.compose.foundation.shape.CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    Icon(if (selected) Icons.Rounded.Check else Icons.Rounded.Circle, name,
                                        Modifier.size(18.dp), tint = if (selected) MaterialTheme.colorScheme.onPrimary else swatch)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (followsWallpaper) "系统配色" else "自选色调", Modifier.weight(1f))
                        ActionPill(onClick = { wheelOpen = !wheelOpen }) { Text(if (wheelOpen) "收起色环" else "自定义") }
                    }
                    if (wheelOpen) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            ColorWheel(
                                modifier = Modifier.size(166.dp),
                                hue = hue,
                                onHueChange = {
                                    hue = it
                                    scope.launch { settings.setSeedHue(it.toInt()) }
                                },
                            )
                        }
                    }
                    if (supportsWallpaper) {
                        SettingsToggle("跟随壁纸取色", uiSettings.dynamicColor) {
                            scope.launch { settings.setDynamicColor(it) }
                        }
                    }
                }
                SettingsGroup("深色模式") {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = uiSettings.themeMode == mode,
                                onClick = { scope.launch { settings.setThemeMode(mode) } },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ThemeMode.entries.size,
                                ),
                            ) {
                                Text(
                                    when (mode) {
                                        ThemeMode.SYSTEM -> "系统"
                                        ThemeMode.LIGHT -> "浅色"
                                        ThemeMode.DARK -> "深色"
                                    },
                                    modifier = Modifier.semantics {
                                        if (mode == ThemeMode.SYSTEM) contentDescription = "跟随系统"
                                    },
                                )
                            }
                        }
                    }
                }
                SettingsGroup("界面与导航") {
                    SettingsToggle("液态玻璃", uiSettings.glassEnabled) {
                        scope.launch { settings.setGlassEnabled(it) }
                    }
                    SettingsToggle("平板模式", uiSettings.tabletMode) {
                        scope.launch { settings.setTabletMode(it) }
                    }
                    if (uiSettings.tabletMode) {
                        SettingsToggle("游戏库双栏", uiSettings.tabletTwoPane) {
                            scope.launch { settings.setTabletTwoPane(it) }
                        }
                    }
                    SettingsToggle("界面动画", uiSettings.animationsEnabled) {
                        scope.launch { settings.setAnimationsEnabled(it) }
                    }
                }
                PreferenceCard {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("页面与组件大小", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        ActionPill(onClick = { sizing = true }, primary = true) { Text("调整") }
                    }
                }
                MoreSettings("字体与列表") {
                    SettingsToggle("显示日文原名", uiSettings.showJapaneseNames) {
                        scope.launch { settings.setShowJapaneseNames(it) }
                    }
                    PreferenceDivider(Modifier.padding(vertical = 12.dp))
                    Text(
                        "字体大小",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        FontSize.entries.forEachIndexed { index, size ->
                            SegmentedButton(
                                selected = uiSettings.fontSize == size,
                                onClick = { scope.launch { settings.setFontSize(size) } },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = FontSize.entries.size,
                                ),
                            ) {
                                Text(
                                    when (size) {
                                        FontSize.SMALL -> "小"
                                        FontSize.NORMAL -> "标准"
                                        FontSize.LARGE -> "大"
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "游戏库默认布局",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ListStyle.entries.forEachIndexed { index, style ->
                            SegmentedButton(
                                selected = uiSettings.listStyle == style,
                                onClick = { scope.launch { settings.setListStyle(style) } },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = ListStyle.entries.size,
                                ),
                            ) {
                                Text(
                                    when (style) {
                                        ListStyle.ROW -> "单行列表"
                                        ListStyle.GRID -> "海报网格"
                                    }
                                )
                            }
                        }
                    }
                }
            }
            SettingsCategory.Content -> {
                SettingsGroup("剧透与列表") {
                    Text(
                        uiSettings.spoilerGate.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Spacer(Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SpoilerGate.entries.forEachIndexed { index, gate ->
                            SegmentedButton(
                                selected = uiSettings.spoilerGate == gate,
                                onClick = { scope.launch { settings.setSpoilerGate(gate) } },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = SpoilerGate.entries.size,
                                ),
                            ) { Text(gate.label) }
                        }
                    }
                    PreferenceDivider(Modifier.padding(vertical = 12.dp))
                    SettingsToggle("列表显示题材标签", uiSettings.showRadarInList) {
                        scope.launch { settings.setShowRadarInList(it) }
                    }
                    SettingsToggle("列表显示我的进度", uiSettings.showLibraryMeta) {
                        scope.launch { settings.setShowLibraryMeta(it) }
                    }
                    SettingsToggle(
                        "显示限制级内容",
                        uiSettings.nsfwAllowed,
                        if (nsfwAgeOk) null else "仅限年满 18 周岁",
                        ::onToggleNsfw,
                    )
                }
                val vetoed by VetoStore.tags.collectAsStateWithLifecycle()
                MoreSettings("屏蔽题材", if (vetoed.isEmpty()) "无" else "已选 " + vetoed.size + " 项") {
                    Text(
                        "减少推荐含这些标签的作品。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Start),
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        ContentTag.entries
                            .filter { it.group == TagGroup.WARNING }
                            .forEach { tag ->
                                val on = vetoed.contains(tag.label)
                                FilterChip(
                                    label = { Text(tag.label) },
                                    selected = on,
                                    onClick = { VetoStore.toggle(tag.label) },
                                )
                            }
                    }
                }
                MoreSettings("首页栏目") {
                    SettingsToggle("近期发售", uiSettings.showHomeDaily) {
                        scope.launch { settings.setShowHomeDaily(it) }
                    }
                    SettingsToggle("精品 galgame", uiSettings.showHomeHot) {
                        scope.launch { settings.setShowHomeHot(it) }
                    }
                    SettingsToggle("猜你喜欢", uiSettings.showHomeForYou) {
                        scope.launch { settings.setShowHomeForYou(it) }
                    }
                    SettingsToggle("继续游玩", uiSettings.showHomeResume) {
                        scope.launch { settings.setShowHomeResume(it) }
                    }
                }
            }
            SettingsCategory.Network -> {
                SettingsGroup("下载与存储") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("下载目录", style = MaterialTheme.typography.bodyLarge)
                            Text(dirLabel.ifBlank { "系统下载文件夹" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        ActionPill(onClick = { dirLauncher.launch(null) }) { Text("更改") }
                    }
                    if (dirLabel.isNotBlank()) {
                        var usable by remember(directoryUri) { mutableStateOf<Boolean?>(null) }
                        LaunchedEffect(directoryUri) {
                            usable = withContext(Dispatchers.IO) {
                                runCatching { DownloadDir.isUsable(context) }.getOrDefault(false)
                            }
                        }
                        val engineReadable = remember(directoryUri) {
                            runCatching { DownloadDir.engineReadable }.getOrDefault(false)
                        }
                        Text(
                            when {
                                usable == null -> "正在检查目录…"
                                usable == false ->
                                    "文件夹不可用，已改存系统下载目录。请重新选择。"
                                !engineReadable ->
                                    "解压后保存在应用内，可从游戏库启动。"
                                else -> "下载和解压均保存到此处"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (usable == null || (usable == true && engineReadable)) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (dirLabel.isNotBlank()) {
                        ActionPill(onClick = {
                            DownloadDir.update(null)
                            directoryUri = ""
                            dirLabel = ""
                            scope.launch { settings.setDownloadUri("") }
                        }) { Text("恢复默认") }
                    }
                    PreferenceDivider(Modifier.padding(vertical = 12.dp))
                    com.galstruo.app.ui.components.PcPackSettingsRow()
                }
                SettingsGroup("数据与缓存") {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        contentPadding = PaddingValues(0.dp),
                        supportingContent = { Text(cacheSizeText) },
                        trailingContent = { ActionPill(onClick = ::clearCache) { Text("清除缓存") } },
                    ) { Text("图片缓存") }
                    Text(
                        "收藏 ${favorites.size} 部 · 已下载 $doneCount 个",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MoreSettings("网络代理", if (proxyOn) "已开启" else "关闭") {
                    SettingsToggle("使用 HTTP 代理", proxyOn) {
                        proxyOn = it
                        applyProxy()
                    }
                    if (proxyOn) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = proxyHost,
                                onValueChange = {
                                    proxyHost = it
                                    applyProxy()
                                },
                                label = { Text("地址") },
                                placeholder = { Text("127.0.0.1") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            OutlinedTextField(
                                value = proxyPort,
                                onValueChange = {
                                    proxyPort = it.filter { c -> c.isDigit() }.take(5)
                                    applyProxy()
                                },
                                label = { Text("端口") },
                                placeholder = { Text("7890") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(110.dp),
                            )
                        }
                    }
                }
                SettingsGroup("应用更新") {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("GalAether", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${BuildConfig.VERSION_NAME} · GitHub Releases",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ActionPill(primary = true, onClick = ::checkUpdate, enabled = !checkingUpdate) {
                            Text(if (checkingUpdate) "检查中…" else "检查更新")
                        }
                    }
                }
            }
            SettingsCategory.Accounts -> {
                MoreSettings("网盘账号", "登录管理") {
                    Text(
                        "夸克、UC、天翼、百度和迅雷需登录后下载。123、阿里和蓝奏无需登录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))

                    // 登录状态变化时重组 —— 从资源区登录完回来，这里会立刻变"已登录"
                    val loginVersion by com.galstruo.app.data.netdisk.NetdiskLogin.version
                        .collectAsStateWithLifecycle()

                    // ★ 网盘列表抽到 NetdiskAccountScreen.kt 的 [NetdiskAccountList]。
                    // 「我的」页有独立的「网盘账号」页面，两处必须同一份实现 ——
                    // 否则一边加了新网盘、另一边没加，用户会看到两个不一致的清单。
                    //
                    // 版本号从外面传进去（这里已经 collect 了一份，别重复订阅）。
                    NetdiskAccountList(
                        loginVersion = loginVersion,
                        onOpenNetdiskLogin = onOpenNetdiskLogin,
                    )

                    Spacer(Modifier.height(4.dp))
                    Text(
                        "请在网盘官网输入账号和密码。登录后的 Cookie 仅加密保存在本机，不会上传。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MoreSettings("网盘解析服务", if (netdiskHost.isBlank()) "默认" else "自定义") {
                    OutlinedTextField(
                        value = netdiskHost,
                        onValueChange = { netdiskHost = it },
                        label = { Text("自建服务地址（选填）") },
                        placeholder = { Text("http://192.168.1.10:6400") },
                        supportingText = {
                            Text(
                                when {
                                    netdiskHost.isBlank() ->
                                        "留空使用默认服务"
                                    probeResult != null -> probeResult!!
                                    else -> "填了就只用它，不再走公共实例"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    probeResult?.startsWith("✓") == true ->
                                        MaterialTheme.colorScheme.primary
                                    probeResult?.startsWith("✗") == true ->
                                        MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (netdiskHost.isNotBlank()) {
                            ActionPill(
                                onClick = {
                                    netdiskHost = ""
                                    probeResult = null
                                    scope.launch { settings.setNetdiskHost("") }
                                },
                            ) { Text("恢复默认", maxLines = 1, softWrap = false) }
                        }
                        // 测试连接：填完能立刻知道通不通，不用等真正下载才发现
                        ActionPill(
                            enabled = !probing,
                            onClick = {
                                scope.launch {
                                    probing = true
                                    probeResult = null
                                    val r = com.galstruo.app.data.netdisk.NetdiskProbe.probe(netdiskHost)
                                    probeResult = when (r) {
                                        is com.galstruo.app.data.netdisk.NetdiskProbe.Result.Ok ->
                                            "✓ 连接正常（${r.latencyMs}ms）"
                                        is com.galstruo.app.data.netdisk.NetdiskProbe.Result.ServiceError ->
                                            "✗ ${r.hint}"
                                        is com.galstruo.app.data.netdisk.NetdiskProbe.Result.Unreachable ->
                                            "✗ ${r.reason}"
                                    }
                                    probing = false
                                }
                            },
                        ) {
                            Text(if (probing) "测试中…" else "测试连接", maxLines = 1, softWrap = false)
                        }
                        ActionPill(
                            onClick = {
                                scope.launch {
                                    settings.setNetdiskHost(netdiskHost)
                                    Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) { Text("保存", maxLines = 1, softWrap = false) }
                    }
                }
                MoreSettings("NextMoe 密钥", if (uiSettings.nextMoeKey.isBlank()) "未设置" else "已保存") {
                    OutlinedTextField(
                        value = nextMoeKey,
                        onValueChange = { nextMoeKey = it },
                        label = { Text("应用密钥") },
                        placeholder = { Text("nmk_live_...") },
                        supportingText = {
                            Text(
                                if (nextMoeKey.isBlank()) "可选，留空匿名使用"
                                else "保存后生效",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (nextMoeKey.isNotBlank()) {
                            ActionPill(
                                onClick = {
                                    nextMoeKey = ""
                                    scope.launch { settings.setNextMoeKey("") }
                                },
                            ) { Text("清除") }
                        }
                        ActionPill(
                            onClick = {
                                scope.launch {
                                    settings.setNextMoeKey(nextMoeKey)
                                    Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                                }
                            },
                        ) { Text("保存") }
                    }
                }
                MoreSettings("云同步", "GitHub · WebDAV") {
                    GithubSyncBlock(settings = settings, uiSettings = uiSettings, scope = scope)
                    Spacer(Modifier.height(12.dp))
                    WebdavSyncBlock(settings = settings, uiSettings = uiSettings, scope = scope)
                    Spacer(Modifier.height(12.dp))
                    SyncStatusBlock(scope = scope)
                }
            }
            SettingsCategory.Emulators -> {
                SettingsGroup("系统权限") {
                    val hasAllFiles = remember { mutableStateOf(
                        com.galstruo.app.ui.onboarding.hasStorageAccess(context)
                    ) }
                    val storagePermDenied = remember { mutableStateOf(false) }
                    val storagePermActivity = remember(context) {
                        var c: android.content.Context? = context
                        while (c is android.content.ContextWrapper && c !is android.app.Activity) {
                            c = c.baseContext
                        }
                        c as? android.app.Activity
                    }
                    val storagePermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
                    ) { _ ->
                        hasAllFiles.value = com.galstruo.app.ui.onboarding.hasStorageAccess(context)
                        if (!hasAllFiles.value) {
                            val act = storagePermActivity
                            // 两个权限都不再给解释机会 = 用户勾了「不再询问」，弹框已经失效
                            storagePermDenied.value = act != null &&
                                com.galstruo.app.ui.onboarding.STORAGE_PERMISSIONS.none {
                                    act.shouldShowRequestPermissionRationale(it)
                                }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "存储权限",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                if (hasAllFiles.value) {
                                    "已授权 · 引擎可以读写手机存储"
                                } else {
                                    "自选下载目录、解压和读取 SD 卡游戏需要此权限"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasAllFiles.value) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ActionPill(
                            enabled = !hasAllFiles.value,
                            onClick = {
                                if (storagePermDenied.value) {
                                    // 弹框已失效：去「本应用详情 → 权限」手动开
                                    val opened = runCatching {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                android.net.Uri.parse("package:" + context.packageName),
                                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }.isSuccess
                                    if (!opened) {
                                        // 极少数 ROM 没有详情页，退到系统设置首页
                                        runCatching {
                                            context.startActivity(
                                                android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                } else {
                                    runCatching {
                                        storagePermLauncher.launch(
                                            com.galstruo.app.ui.onboarding.STORAGE_PERMISSIONS.toList().toTypedArray()
                                        )
                                    }
                                }
                            },
                        ) {
                            Text(
                                when {
                                    hasAllFiles.value -> "已开启"
                                    storagePermDenied.value -> "去系统设置"
                                    else -> "去授权"
                                }
                            )
                        }
                    }
                    // ============================================================
                    // 从系统设置返回时刷新授权状态
                    // ============================================================
                    //
                    // LaunchedEffect(Unit) 只在首次组合时跑一次：用户去系统设置开了权限
                    // 再返回，状态不会更新，会以为没生效。LifecycleResumeEffect 专门为
                    // "从别的界面返回时刷新"设计，会自动处理生命周期。
                    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                        hasAllFiles.value = com.galstruo.app.ui.onboarding.hasStorageAccess(context)
                        if (hasAllFiles.value) storagePermDenied.value = false
                        onPauseOrDispose { }
                    }
                }
                MoreSettings("外部模拟器", emulatorBusy?.let { "下载中" } ?: "管理") {
                    EmulatorRepository.list.forEachIndexed { index, emulator ->
                        if (index > 0) {
                            PreferenceDivider(Modifier.padding(vertical = 12.dp))
                        }
                        val busy = emulatorBusy == emulator.name
                        Text(emulator.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${emulator.desc}\n${emulator.version} · ${emulator.source}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (busy) {
                            LinearProgressIndicator(
                                progress = { emulatorProgress / 100f },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                when {
                                    busy -> "正在下载 $emulatorProgress%"
                                    installedEmulators[emulator.name] == true -> "已安装"
                                    else -> ""
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            if (emulator.apkUrl != null) {
                                ActionPill(primary = true, enabled = !busy, onClick = { installEmulator(emulator) }) {
                                    Text(if (busy) "下载中" else "下载安装")
                                }
                            } else {
                                ActionPill(onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(emulator.pageUrl)))
                                }) { Text("打开下载页") }
                            }
                        }
                    }
                }
            }
            SettingsCategory.About -> {
                SettingsLinks(listOf(
                    SettingsLink("隐私政策", "个人信息与本地数据", Icons.Rounded.PrivacyTip) { showPrivacy = true },
                    SettingsLink("法律与许可", "用户协议、开源许可与字体授权", Icons.Rounded.Description) {
                        if (onOpenLegal != null) onOpenLegal() else showLicense = true
                    },
                    SettingsLink("免责声明", "版权与合规说明", Icons.Rounded.Policy) { showDisclaimer = true },
                ))
                SettingsLinks(listOfNotNull(
                    onOpenDeveloper?.let {
                        SettingsLink("开发者", "NZNMC · KurumiEstrella", Icons.Rounded.Code, action = it)
                    },
                    SettingsLink("开发信息", "GalAether ${BuildConfig.VERSION_NAME} · 构建与数据来源", Icons.Rounded.Info) {
                        showDevInfo = true
                    },
                ))
            }
        }
    }
    // 检查失败时保留明确状态和重试入口，不再只给一个一闪而过的 Toast。
    updateFailure?.let { reason ->
        AlertDialog(
            onDismissRequest = { updateFailure = null },
            title = { Text("检查更新失败") },
            text = {
                Text(
                    "暂时无法读取 GitHub 的最新发布。请检查网络或代理后重试。\n\n$reason",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        updateFailure = null
                        checkUpdate()
                    },
                ) { Text("重试") }
            },
            dismissButton = {
                TextButton(onClick = { updateFailure = null }) { Text("关闭") }
            },
        )
    }

    // 发现新版本弹窗(下载带进度,失败可用浏览器兜底)
    updateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { updateInfo = null },
            title = { Text("发现新版本 ${info.tag}") },
            text = {
                Column {
                    Text(
                        "更新日志",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (info.notes.isBlank()) "本次更新无说明" else plainNotes(info.notes),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                updateInfo = null
                                scope.launch { settings.setSkippedVersion(info.tag) }
                                Toast.makeText(context, "已跳过 ${info.tag}", Toast.LENGTH_SHORT).show()
                            },
                        ) { Text("跳过此版本") }
                    }
                    if (downloadingUpdate) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { updateProgress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "正在下载更新包 $updateProgress%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            downloadingUpdate = true
                            updateProgress = 0
                            try {
                                val apk = UpdateChecker.downloadApk(info) { updateProgress = it }
                                Toast.makeText(
                                    context, "下载完成,正在打开安装…", Toast.LENGTH_SHORT,
                                ).show()
                                SmartArchive.installApk(context, apk)
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context, "下载失败:${e.message}", Toast.LENGTH_LONG,
                                ).show()
                            } finally {
                                downloadingUpdate = false
                                updateInfo = null
                            }
                        }
                    },
                    enabled = !downloadingUpdate,
                ) { Text(if (downloadingUpdate) "下载中…" else "下载并安装") }
            },
            dismissButton = {
                TextButton(onClick = {
                    // 浏览器保留官方直连备用。
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)))
                    updateInfo = null
                }, enabled = !downloadingUpdate) { Text("浏览器下载") }
            },
        )
    }
    // 隐私政策弹窗
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("隐私政策") },
            text = { Text(PRIVACY_TEXT, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { showPrivacy = false }) { Text("知道了") }
            },
        )
    }
    // 开源许可弹窗
    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("开源许可") },
            text = { Text(LICENSE_TEXT, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { showLicense = false }) { Text("知道了") }
            },
        )
    }
    // 免责声明弹窗
    if (showDisclaimer) {
        AlertDialog(
            onDismissRequest = { showDisclaimer = false },
            title = { Text("免责声明") },
            text = { Text(DISCLAIMER_TEXT, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { showDisclaimer = false }) { Text("知道了") }
            },
        )
    }
    // 开发信息弹窗:版本/包名/构建/数据来源
    if (showDevInfo) {
        AlertDialog(
            onDismissRequest = { showDevInfo = false },
            title = { Text("开发信息") },
            text = {
                Text(
                    buildString {
                        append("应用名称:GalAether\n")
                        append("版本:${BuildConfig.VERSION_NAME}(构建号 ${BuildConfig.VERSION_CODE})\n")
                        append("包名:${BuildConfig.APPLICATION_ID}\n")
                        append("开发者:NZNMC\n")
                        append("代码仓库:github.com/NZNMC/GalAether\n")
                        append("开源协议:GNU GPL-2.0(含 Tyranor-Next 引擎、Winlator(LGPL-2.1),不可改为其他协议)\n")
                        append("系统要求:安卓 8.0 及以上 · arm64-v8a(minSdk 26 / targetSdk 28)\n")
                        append("构建环境:Kotlin 2.4.21 · Jetpack Compose · AGP 9.3.3\n")
                        append("\n数据来源:\n")
                        append("· 月幕Galgame(ymgal.games)— 游戏资料\n")
                        append("· 真红小站(shinnku.com)— 下载资源\n")
                        append("· 鲲galgame(kungal.com)— 网盘资源\n")
                        append("· SearchGal — 多资源站聚合\n")
                    },
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { showDevInfo = false }) { Text("知道了") }
            },
        )
    }
    // ============================================================
    // NSFW 年龄确认对话框
    // ============================================================
    //
    // ## 为什么这个对话框必须逐条讲清楚，而不是一句"你成年了吗"
    // 旧版本只有一句话：「你确认已年满 18 周岁,并了解且遵守所在地区的
    // 相关法律法规吗?」—— 三个问题：
    //
    // 1. **没有说明会发生什么**。用户不知道点"确认"之后应用会开始展示
    //    成人内容。同意一个"自己不知道内容是什么"的条款，在法律上站不住。
    // 2. **把两件事塞进一个问句**（成年 + 守法），用户没法分开回答。
    // 3. **没有提到地区差异**。「所在地区的法律法规」太笼统，
    //    某些地区完全禁止此类内容，用户在这里根本得不到可操作的信息。
    //
    // 现在拆成三条独立陈述（见 NSFW_CONFIRM_BODY），一条一个问题。
    //
    // ## 为什么按钮文案是「我已满 18 岁，继续」而不是「确定」
    // 「确定」是一个**没有内容**的确认 —— 用户点它只是在关掉弹窗。
    // 「我已满 18 岁」是一句**用户做出的陈述**，它才是这次确认的实质内容。
    // 这一条在各国年龄验证的合规实践里是共识：按钮文本必须复述被确认的事实。
    //
    // ## 为什么"重新确认"和"首次确认"共用同一个对话框
    // 内容完全一样（都是完整的告知），只是标题与按钮文案不同。
    // 把告知文本按"是不是第一次"裁短，等于说"老用户不需要再知道一遍" ——
    // 那与版本号机制（告知变化就要重新确认）自相矛盾。
    if (showNsfwConfirm) {
        AlertDialog(
            onDismissRequest = { showNsfwConfirm = false },
            title = {
                Text(
                    if (nsfwNeedsReconfirm) "告知已更新，请重新确认"
                    else "开启限制级内容前请确认"
                )
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        // ★ 文本来自 NsfwPolicy.CONFIRM_BODY —— 唯一来源。
                        // 详情页的页内解锁对话框用的是同一份，
                        // 两处各写一份必然漂移（见那边的注释）。
                        com.galstruo.app.core.NsfwPolicy.CONFIRM_BODY,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        com.galstruo.app.core.NsfwPolicy.CONFIRM_RECORD_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showNsfwConfirm = false
                    scope.launch {
                        // 顺序很重要：先落确认记录，再开开关。
                        //
                        // 反过来的话，两次 DataStore 写入之间存在一个极短窗口，
                        // 此时 showNsfw=true 但确认记录还是 0 —— canShowNsfw 判 false，
                        // 内容不显示。虽然只持续几毫秒，但若进程恰好在中间被杀，
                        // 用户会得到一个"开关开着、内容不出"的持久状态。
                        // 先写确认记录则任何中断点都落在"没开"而非"开了但无效"。
                        settings.confirmNsfwAge(com.galstruo.app.core.NsfwPolicy.CONFIRM_VERSION)
                        settings.setShowNsfw(true)
                    }
                }) {
                    Text(
                        if (nsfwNeedsReconfirm) "我仍已满 18 岁，继续"
                        else "我已满 18 岁，继续"
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showNsfwConfirm = false }) { Text("取消") }
            },
        )
    }
    // ============================================================
    // 云同步相关的三个对话框已随逻辑一起搬走
    // ============================================================
    //
    // 「从云端恢复」确认框、「GitHub 设备码登录」框、「退出 GitHub」确认框
    // 现在都在 GithubSyncScreen.kt 里，由对应的 @Composable 块自己管理
    // （SyncStatusBlock / GithubSyncBlock）。设置页这里不再持有它们的开关状态，
    // 也不再画一遍 —— 否则同一个对话框会有两个定义，改文案就会漂。
    //
    // 设置页的「云同步」区块只是调用那两个块，行为和独立页面完全一致。
}

/**
 * 年龄确认告知文本已迁移到 [com.galstruo.app.core.NsfwPolicy.CONFIRM_BODY]。
 *
 * ## 为什么不留在这里
 * 详情页（`GameDetailScreen`）点遮罩解锁时用的是**同一份告知**。
 * 两处各写一份必然漂移：一处改了另一处没改，用户看到的两份告知不同 ——
 * 那时「他同意的是哪一版」就回答不了了，而这正是
 * [com.galstruo.app.core.NsfwPolicy.CONFIRM_VERSION] 要解决的问题。
 *
 * 所以文本、版本号、判定函数全部收在 NsfwPolicy 里，UI 层只负责显示。
 * 修改告知文本前先读那边的 `CONFIRM_BODY` 注释（含何时必须提升版本号）。
 */

private const val PRIVACY_TEXT =
    "本应用(GalAether)为个人自用项目:不注册账号,不收集、不上传任何个人信息(包括姓名、手机号、邮箱、位置等),不含广告与统计埋点。\n\n" +
        "应用联网仅用于:获取游戏资料与下载链接(月幕Galgame、Kungal 等站点)、检查更新与下载模拟器安装包(GitHub Releases 及其公开加速镜像)、加载游戏封面图片。\n\n" +
        "收藏、下载记录、设置等数据默认只保存在你的手机本地,不会离开设备。\n\n" +
        "云同步(可选):只有你主动开启后,备份数据(收藏、历史、下载记录、设置)才会发送到你自己的 GitHub 私有 Gist 或 WebDAV 网盘。GitHub 令牌与网盘密码只保存在本机,不会写入任何备份文件。手动导出的备份文件同样不含任何密码。\n\n" +
        "如在设置中启用了网络代理,应用的全部网络请求将按你的配置转发。"

private enum class SettingsCategory(val title: String, val subtitle: String, val icon: ImageVector) {
    Appearance("外观与主题", "配色、深色模式与字体", Icons.Rounded.Palette),
    Content("内容与显示", "剧透保护与列表显示", Icons.Rounded.Visibility),
    Network("网络与下载", "下载、PC 运行包与缓存", Icons.Rounded.CloudDownload),
    Accounts("账号与服务", "网盘、解析与云同步", Icons.Rounded.Cloud),
    Emulators("模拟器与权限", "存储权限与模拟器安装", Icons.Rounded.Devices),
    About("关于与法律", "开发者信息与开源许可", Icons.Rounded.Info),
}

private data class SettingsLink(
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val action: () -> Unit,
)

// 设置页单独使用 Expressive 的形状和动效，沿用应用的色板与字号，不影响其他路由。
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPages(
    animationsEnabled: Boolean,
    glassEnabled: Boolean,
    onBack: () -> Unit,
    directory: String,
    chooseDirectory: () -> Unit,
    checkingUpdate: Boolean,
    checkUpdate: () -> Unit,
    detail: @Composable (SettingsCategory) -> Unit,
) {
    var current by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    val menuScroll = rememberScrollState()
    BackHandler(enabled = current != null) { current = null }
    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        motionScheme = MotionScheme.expressive(),
    ) {
        val canvas = MaterialTheme.colorScheme.surfaceContainerLowest
        AnimatedContent(
            targetState = current,
            modifier = Modifier.fillMaxSize().background(canvas),
            transitionSpec = {
                if (!animationsEnabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val direction = if (targetState == null) -1 else 1
                    val enter = slideInHorizontally(com.galstruo.app.ui.theme.Motion.page()) { direction * it / 5 } +
                        fadeIn(com.galstruo.app.ui.theme.Motion.fade(200))
                    val exit = slideOutHorizontally(com.galstruo.app.ui.theme.Motion.pageExit()) { -direction * it / 8 } +
                        fadeOut(com.galstruo.app.ui.theme.Motion.fade(180))
                    (enter togetherWith exit).using(null)
                }
            },
            label = "设置分类切换",
        ) { page ->
            // 顶栏和正文同进同出。首页保留滚动位置，详情不复用首页的偏移。
            val scroll = if (page == null) menuScroll else rememberScrollState()
            // 顶栏叠放在滚动区之上，只采样本页内容，不录制顶栏自身。
            val backdrop = if (glassEnabled && android.os.Build.VERSION.SDK_INT >= 31) {
                rememberLayerBackdrop()
            } else null
            val wideMenu = page == null && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 760
            val bottomSpace = com.galstruo.app.ui.components.contentBottomInset()
            val barHeight = 60.dp * com.galstruo.app.ui.partScale("标题")
            val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val frost = canvas.copy(alpha = if (LocalAppDarkTheme.current) 0.78f else 0.68f)
            Box(Modifier.fillMaxSize().imePadding()) {
                Column(
                    modifier = Modifier.fillMaxSize()
                        .let { if (backdrop != null) it.layerBackdrop(backdrop).glassLightField() else it }
                        .contentWidthLimit(if (wideMenu) 1024.dp else 640.dp)
                        .verticalScroll(scroll)
                        .heightIn(min = bottomSpace * 5 - WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                        .padding(horizontal = 16.dp)
                        .padding(top = statusBar + barHeight + 12.dp, bottom = bottomSpace),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    if (page == null) {
                        val shortcuts = listOf(
                            SettingsLink("下载目录", directory.ifBlank { "系统下载文件夹" }, Icons.Rounded.FolderOpen,
                                action = chooseDirectory),
                            SettingsLink(if (checkingUpdate) "检查中…" else "检查更新",
                                "GalAether ${BuildConfig.VERSION_NAME}", Icons.Rounded.SystemUpdate,
                                enabled = !checkingUpdate, action = checkUpdate),
                        )
                        val categories = SettingsCategory.entries.map { entry ->
                            SettingsLink(entry.title, entry.subtitle, entry.icon) { current = entry }
                        }
                        if (wideMenu) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                    PreferenceSection("快捷操作") { SettingsLinks(shortcuts, shortcuts = true) }
                                    PreferenceSection("偏好设置") { SettingsLinks(categories.take(2)) }
                                }
                                PreferenceSection("更多设置", Modifier.weight(1f)) { SettingsLinks(categories.drop(2)) }
                            }
                        } else {
                            PreferenceSection("快捷操作") { SettingsLinks(shortcuts, shortcuts = true) }
                            PreferenceSection("设置分类") { SettingsLinks(categories) }
                        }
                    } else {
                        detail(page)
                    }
                }
                com.galstruo.app.ui.SizedPart("标题") {
                TopAppBar(
                    title = { Text(page?.title ?: "设置") },
                    expandedHeight = 60.dp,
                    windowInsets = WindowInsets.statusBars,
                    modifier = Modifier.graphicsLayer {
                        translationY = -scroll.value.toFloat().coerceAtMost(size.height)
                    }.then(if (backdrop == null) Modifier else Modifier.drawPlainBackdrop(
                        backdrop = backdrop,
                        shape = { Rectangle },
                        effects = {
                            vibrancy()
                            blur(16.dp.toPx())
                        },
                        onDrawSurface = { drawRect(frost) },
                    )),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (backdrop == null) canvas else Color.Transparent,
                    ),
                    navigationIcon = {
                        IconButton(onClick = {
                            if (page != null) current = null else if (current == null) onBack()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (page == null) "返回" else "返回设置")
                        }
                    },
                )
                }
                StatusBarProtection()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsLinks(links: List<SettingsLink>, shortcuts: Boolean = false) =
    com.galstruo.app.ui.SizedPart(if (shortcuts) "快捷操作" else "设置分类") {
        PreferenceCard {
            links.forEachIndexed { index, item ->
                if (index > 0) PreferenceDivider(Modifier.padding(start = 62.dp))
                Row(
                    Modifier.fillMaxWidth()
                        .springClickable(enabled = item.enabled, pressScale = 0.985f, onClick = item.action)
                        .padding(horizontal = 14.dp, vertical = if (shortcuts) 14.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val colors = MaterialTheme.colorScheme
                    val pair = when (item.icon) {
                        Icons.Rounded.Palette, Icons.Rounded.SystemUpdate, Icons.Rounded.Devices ->
                            colors.tertiaryContainer to colors.onTertiaryContainer
                        Icons.Rounded.Cloud, Icons.Rounded.Visibility ->
                            colors.secondaryContainer to colors.onSecondaryContainer
                        else -> colors.primaryContainer to colors.onPrimaryContainer
                    }
                    Box(Modifier.size(35.dp).background(pair.first, com.galstruo.app.ui.theme.Radius.continuous(11.dp)),
                        contentAlignment = Alignment.Center) {
                        Icon(item.icon, null, Modifier.size(21.dp), tint = pair.second)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        if (shortcuts) Text(item.summary, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                            color = colors.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
                    }
                    if (shortcuts) {
                        ActionPill(onClick = item.action, enabled = item.enabled) {
                            Text(if (index == 0) "更改" else if (item.enabled) "检查" else "检查中")
                        }
                    } else Icon(Icons.Rounded.ChevronRight, null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) = com.galstruo.app.ui.SizedPart("分组") {
    PreferenceSection(title) {
        PreferenceCard {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsToggle(
    label: String,
    checked: Boolean,
    summary: String? = null,
    onChange: (Boolean) -> Unit,
) = com.galstruo.app.ui.SizedPart("开关") {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch,
            onValueChange = onChange).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun MoreSettings(
    title: String, value: String = "", content: @Composable ColumnScope.() -> Unit,
) = com.galstruo.app.ui.SizedPart("分组") {
    var open by rememberSaveable { mutableStateOf(false) }
    val angle by androidx.compose.animation.core.animateFloatAsState(
        if (open) 90f else 0f, com.galstruo.app.ui.theme.motionSpec(com.galstruo.app.ui.theme.Motion.slide()),
        label = "展开选项",
    )
    PreferenceCard {
        Row(Modifier.fillMaxWidth().springClickable(pressScale = 0.986f) { open = !open }
            .padding(horizontal = 18.dp).heightIn(min = 68.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (value.isNotEmpty()) Text(value, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Rounded.ChevronRight, if (open) "收起" else "展开",
                Modifier.size(20.dp).graphicsLayer { rotationZ = angle }, tint = MaterialTheme.colorScheme.primary)
        }
        val motion = com.galstruo.app.ui.components.LocalMotionEnabled.current
        androidx.compose.animation.AnimatedVisibility(
            visible = open,
            enter = if (motion) androidx.compose.animation.expandVertically(com.galstruo.app.ui.theme.Motion.enter()) + fadeIn(com.galstruo.app.ui.theme.Motion.fade(180)) else EnterTransition.None,
            exit = if (motion) androidx.compose.animation.shrinkVertically(com.galstruo.app.ui.theme.Motion.exit()) + fadeOut(com.galstruo.app.ui.theme.Motion.fade(140)) else ExitTransition.None,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                PreferenceDivider(Modifier.padding(bottom = 8.dp))
                content()
            }
        }
    }
}

// GitHub 设备码登录弹窗（原 GitHubLoginDialog）已整体搬到
// GithubSyncScreen.kt —— 「我的 › GitHub 同步」独立页与设置页共用同一个实现。
// 语义与文案一字未改，只是不再有第二份定义。

private const val DISCLAIMER_TEXT =
    "本应用为个人学习、交流、技术研究用途,不上架应用商店,不用于任何商业目的。\n\n" +
        "本应用本身不存储、不提供任何游戏资源文件。应用内展示的下载链接均为联网时实时检索自第三方公开站点的结果,相关资源的版权归原作者/原版权方所有。\n\n" +
        "请在下载游戏后 24 小时内删除,支持正版,并通过官方渠道购买。使用本应用产生的任何后果由使用者自行承担,与开发者无关。\n\n" +
        "应用内的模拟器(如 KRKR2、ONS)来自各自的官方开源项目,版权归各自作者所有。\n\n" +
        "限制级内容仅向已成年用户开放,请遵守所在地区的法律法规。"

/**
 * 应用内的许可摘要。
 *
 * ## 为什么这里只是摘要
 * 完整的法律文本（免责声明 / 用户协议 / 隐私政策 / 第三方许可 / 开源说明）
 * 在 `docs/legal/` 下，共 2300 余行。把它们硬编码成 Kotlin 常量既臃肿
 * 又会和文档漂移 —— 这个常量之前就因为只写「MIT」而与实际情况矛盾。
 *
 * 所以这里只放**必须让用户一眼看到**的要点：
 * - 整体协议是什么（GPL-2.0，且为什么不能改）
 * - 数据从哪来
 * - 本应用不提供游戏文件
 * - 字体许可要求「显著声明」的那一条
 *
 * 完整文本应随 `docs/legal/` 一起分发（见 assets 同步方案）。
 */
private const val LICENSE_TEXT =
    "【开源协议】\n" +
        "本应用整体采用 GNU General Public License v2.0（GPL-2.0）开源。\n" +
        "代码仓库：github.com/NZNMC/GalAether\n\n" +
        "为什么是 GPL-2.0：\n" +
        "本应用移植了 Tyranor-Next 的引擎模块（GPL-2.0）。GPL 的传染性\n" +
        "要求：凡是把 GPL 代码编译进同一程序的，整个程序都必须以 GPL 发布。\n" +
        "本应用的原创代码也已统一为 GPL-2.0。你可以自由使用、修改、再分发，\n" +
        "但再分发时必须同样采用 GPL-2.0 并提供完整源码。\n" +
        "内置的 Winlator（PC 兼容层）采用 LGPL-2.1，与 GPL-2.0 兼容，可合并在本程序中发布。\n\n" +
        "【本应用不提供游戏】\n" +
        "本应用是空壳工具，不含任何游戏本体、破解补丁或汉化补丁。\n" +
        "游戏资料来自第三方公开接口，资源链接来自第三方公开分享。\n" +
        "所有游戏、角色、商标归各自权利人所有。\n\n" +
        "【第三方开源库】\n" +
        "· AndroidX / Jetpack Compose — Apache-2.0\n" +
        "· OkHttp / Okio — Apache-2.0\n" +
        "· Gson — Apache-2.0\n" +
        "· Coil — Apache-2.0\n" +
        "· commons-compress — Apache-2.0\n" +
        "· kyant0 backdrop / shapes — Apache-2.0\n" +
        "· junrar — UnRar License（仅用于 RAR4 解压）\n" +
        "· tukaani xz — 0BSD\n" +
        "· slf4j — MIT\n" +
        "· Tyranor-Next（引擎模块）— GPL-2.0\n" +
        "· xsystem4 / libsys4 — GPL-2.0\n" +
        "· libsndfile / FFmpeg — LGPL-2.1-or-later\n" +
        "· Winlator（PC 兼容层）— LGPL-2.1\n" +
        "· PC 运行包（Wine / Box64 / DXVK / Mesa 等）为单独下载，许可见 THIRD_PARTY_LICENSES.md §2.9\n" +
        "完整清单（192 个构件逐个核对）见文档目录 docs/legal/THIRD_PARTY_LICENSES.md\n\n" +
        "【字体许可】\n" +
        "本应用使用 HarmonyOS Sans SC 字体，依据\n" +
        "《HarmonyOS Sans Fonts License Agreement》授权使用。\n" +
        "该许可要求在此显著声明字体来源。字体版权归华为技术有限公司所有。\n\n" +
        "【数据来源】\n" +
        "· 月幕 Galgame（ymgal.games）— 游戏资料\n" +
        "· 真红小站（shinnku.com）— 下载资源\n" +
        "· 鲲 galgame（kungal.com）— 网盘资源\n" +
        "· SearchGal — 多资源站聚合\n\n" +
        "【如果你是权利人】\n" +
        "本应用不存储、不分发任何游戏文件，只展示第三方站点上的公开分享链接。\n" +
        "若你认为应用内的某项展示侵犯你的权益，请通过\n" +
        "『法律与许可 → 权利人投诉指引』中列出的方式联系我们，\n" +
        "我们会按该指引承诺的时限（7 个工作日内）核实并处理。\n\n" +
        "完整法律文本见应用内的『法律与许可』页面。"

/** 更新日志里的 Markdown 转简单纯文本(标题→圆点、去加粗符号) */
private fun plainNotes(md: String): String = md
    .replace(Regex("""#{1,6}\s+"""), "▪ ")
    .replace("**", "")
    .replace(Regex("""(?m)^[-*]\s+"""), "· ")

private fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1073741824.0)
    bytes >= 1L shl 20 -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0)
    bytes >= 1L shl 10 -> String.format(java.util.Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
