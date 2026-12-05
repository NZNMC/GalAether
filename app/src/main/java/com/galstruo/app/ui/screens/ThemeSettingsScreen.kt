package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.pageBackground
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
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
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.library.SpoilerGate
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.network.NetConfig
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.TagGroup
import com.galstruo.app.data.sync.GitHubSync
import com.galstruo.app.data.sync.SyncManager
import com.galstruo.app.data.sync.WebDavSync
import com.galstruo.app.data.update.UpdateChecker
import com.galstruo.app.ui.components.GroupedSection
import com.galstruo.app.ui.components.AppSectionPanel
import com.galstruo.app.ui.components.GroupGap
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.OverlayTopBarWithBackNav
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.Sp
import com.galstruo.app.ui.components.ColorWheel
import com.galstruo.app.ui.components.FilterChip
import com.galstruo.app.ui.theme.m3RoleColor
import com.galstruo.app.ui.components.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

@OptIn(
    ExperimentalMaterial3Api::class,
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
        mutableFloatStateOf(if (uiSettings.seedHue in 0..359) uiSettings.seedHue.toFloat() else 212f)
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
        scope.launch(Dispatchers.IO) {
            Coil.imageLoader(context).diskCache?.clear()
            Coil.imageLoader(context).memoryCache?.clear()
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
    LaunchedEffect(uiSettings.downloadUri) {
        if (uiSettings.downloadUri.isNotBlank() && !DownloadDir.isSet()) {
            DownloadDir.update(Uri.parse(uiSettings.downloadUri))
        }
        dirLabel = DownloadDir.label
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
            dirLabel = DownloadDir.label
            Toast.makeText(context, "下载目录已设置", Toast.LENGTH_SHORT).show()
        }
    }

    // 检查更新(GitHub Releases 直连失败自动回退国内加速镜像)
    var checkingUpdate by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableStateOf(0) }
    var updateInfo by remember { mutableStateOf<UpdateChecker.ReleaseInfo?>(null) }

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
                        } else {
                            "已是最新版本"
                        },
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "检查失败:${e.message}", Toast.LENGTH_LONG).show()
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

    // 云同步:GitHub 登录 / WebDAV 配置 / 同步状态
    val syncStatus by SyncManager.status.collectAsStateWithLifecycle()
    var showGitLogin by remember { mutableStateOf(false) }
    var showGitLogout by remember { mutableStateOf(false) }
    var webdavUrl by rememberSaveable { mutableStateOf(uiSettings.webdavUrl) }
    var webdavUser by rememberSaveable { mutableStateOf(uiSettings.webdavUser) }
    var webdavPassword by rememberSaveable { mutableStateOf(uiSettings.webdavPassword) }
    var webdavTesting by remember { mutableStateOf(false) }
    var pullConfirm by remember { mutableStateOf(false) }

    // WebDAV 输入框边输边存(省掉"保存"按钮,改完即生效)
    fun saveWebdavFields() {
        scope.launch {
            settings.setWebdav(uiSettings.webdavEnabled, webdavUrl.trim(), webdavUser.trim(), webdavPassword)
        }
    }

    val syncStatusText = when {
        syncStatus.syncing -> "正在与云端同步…"
        syncStatus.lastMessage.isNotBlank() -> {
            val t = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(syncStatus.lastSyncAt))
            "上次同步 $t · ${syncStatus.lastMessage}"
        }
        else -> "登录 GitHub 或配置 WebDAV 后自动同步"
    }
    Box(Modifier.fillMaxSize().background(pageBackground)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 标题也在这个滚动容器里，所以顶部只让出状态栏高度。
                // 之前是 overlayTopBarHeight()，那是给固定浮层让位 —— 那层就是白条。
                .padding(top = scrollTitleTopPadding())
                .padding(horizontal = Sp.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 标题作为滚动内容的第一项
            ScrollTitle(
                title = "设置",
                onBack = onBack,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Sp.item))
            GroupedSection(title = "主色调") {
                // 色轮在面板里居中:面板的 Column 默认左对齐,而色轮是圆形控件,
                // 左对齐会显得歪。这里显式给一个整宽居中的容器。
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ColorWheel(
                        hue = hue,
                        onHueChange = {
                            hue = it
                            scope.launch { settings.setSeedHue(it.toInt()) }
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "拖动色轮选择主色,选好后自动关闭跟随壁纸",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                // 预设配色:一键套用调好的颜色(点击即生效,自动关闭跟随壁纸)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    // 预设色相改为 HCT 色相(配色表按 HCT 生成),数值由官方库换算而来,
                    // 保证点"谷歌蓝"得到的确实是蓝,而不是偏青
                    listOf(
                        "谷歌蓝" to 258,
                        "樱粉" to 5,
                        "薄荷绿" to 168,
                        "青紫" to 310,
                        "珊瑚橙" to 43,
                        "柠檬黄" to 105,
                    ).forEach { (name, presetHue) ->
                        val selected = !uiSettings.dynamicColor && uiSettings.seedHue == presetHue
                        // 预设圆点颜色直接从调色板取(与点下去后应用的实际配色一致),
                        // 而不是用 HSV 公式画,避免圆点和实际效果有色差
                        val presetColor = m3RoleColor(
                            presetHue.toFloat(),
                            "primary",
                            isSystemInDarkTheme(),
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .pressScale()
                                .clickable {
                                    hue = presetHue.toFloat()
                                    scope.launch { settings.setSeedHue(presetHue) }
                                },
                        ) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .background(presetColor, CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        shape = CircleShape,
                                    ),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                name,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("跟随壁纸自动取色", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "安卓 12+ 生效,主题色随壁纸变化",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.dynamicColor,
                        onCheckedChange = { scope.launch { settings.setDynamicColor(it) } },
                    )
                }
            }
            GroupGap()
            GroupedSection(title = "深色模式") {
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
                                    ThemeMode.SYSTEM -> "跟随系统"
                                    ThemeMode.LIGHT -> "浅色"
                                    ThemeMode.DARK -> "深色"
                                }
                            )
                        }
                    }
                }
            }
            GroupGap()
            GroupedSection(title = "外观") {
                // ============================================================
                // 液态玻璃（用户要求：设置页做开关）
                // ============================================================
                //
                // 玻璃是实时 GPU 效果（RuntimeShader 做边缘折射），
                // 中低端机上能感知到耗电和掉帧。所以：
                // 1. 默认关闭，升级后外观不变
                // 2. 给一个总开关 + 一个"是否到处都用"的分档
                //
                // 为什么分两档而不是一个开关：
                // 导航栏是主要视觉锚点，换成玻璃收益最大；而设置页有
                // 几十个开关，全部玻璃化会明显增加 GPU 负载。
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("液态玻璃", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "底部导航栏换成磨砂玻璃材质,切换时选中块会弹性滑动。" +
                                "低端机若感觉耗电变快可以关掉",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.glassEnabled,
                        onCheckedChange = { scope.launch { settings.setGlassEnabled(it) } },
                    )
                }
                // 用户要求：删掉「开关也用玻璃」这个子选项。
                // 原因（推测是实际体验）：设置页几十个开关全部玻璃化，
                // 每个开关都要单独 drawBackdrop（一次 RuntimeShader），
                // 滚动时 GPU 压力明显，而且开关这种小控件上玻璃效果几乎看不出来。
                // 玻璃只保留在导航栏 —— 那是主要视觉锚点，收益最大。
                Spacer(Modifier.height(12.dp))
                // ============================================================
                // 平板模式（用户要求：在设置里用按钮开）
                // ============================================================
                //
                // 为什么给一个手动开关，而不是自动按屏幕宽判断：
                // 1. 折叠屏/分屏会在 600dp 阈值附近**反复切换**布局，
                //    用户正操作时界面跳变比不适配还难受
                // 2. 10 寸平板竖屏 ≈ 800dp、横屏 ≈ 1280dp，都该用平板布局；
                //    而 7 寸小平板竖屏只有 ≈ 600dp，恰好卡在阈值上，
                //    自动判断会随旋转改动界面
                // 3. 有人在平板上也更喜欢底部导航，给它留个选择
                //
                // 默认关闭 = 升级后外观完全不变。
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("平板模式", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "底部导航改为左侧导航栏,内容区更宽。折叠屏分屏时也建议手动开",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.tabletMode,
                        onCheckedChange = { scope.launch { settings.setTabletMode(it) } },
                    )
                }
                // 双栏是平板模式的子选项，只有开了平板模式才有意义
                if (uiSettings.tabletMode) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("列表与详情并排", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "宽屏时左侧列表、右侧详情,点作品不用跳页。屏幕窄于 840dp 时自动退回单栏",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uiSettings.tabletTwoPane,
                            onCheckedChange = { scope.launch { settings.setTabletTwoPane(it) } },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("界面动画", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "关闭后页面切换、按压缩放等动画全部停止,更省电",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.animationsEnabled,
                        onCheckedChange = { scope.launch { settings.setAnimationsEnabled(it) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("显示日文原名", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "开启后列表与详情的主标题显示日文原名,中文名作为小字",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.showJapaneseNames,
                        onCheckedChange = { scope.launch { settings.setShowJapaneseNames(it) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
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
                    "列表样式",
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
                                    ListStyle.ROW -> "紧凑行"
                                    ListStyle.GRID -> "海报网格"
                                }
                            )
                        }
                    }
                }
            }
            GroupGap()
            GroupedSection(title = "内容与剧透") {
                // 剧透闸门:三档。这是本应用最核心的"防剧透"开关,
                // 作用在详情页简介与攻略条目上,不是简单隐藏,而是按级别截断
                Text(
                    "剧透闸门",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.Start),
                )
                Text(
                    SpoilerGate.entries.firstOrNull { it == uiSettings.spoilerGate }?.description.orEmpty(),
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
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("列表显示题材标签", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "在列表行里显示内容雷达识别出的标签(只显示前 2 个)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.showRadarInList,
                        onCheckedChange = { scope.launch { settings.setShowRadarInList(it) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("列表显示我的进度", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "显示已记录时长与我的评分;关闭后行内更紧凑",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.showLibraryMeta,
                        onCheckedChange = { scope.launch { settings.setShowLibraryMeta(it) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("显示限制级内容", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            // ★ 文案改了。旧文案是「关闭后,列表与搜索里会隐藏 18+ 作品」——
                            // 只描述了关闭的效果，没有说明**开启需要什么条件**。
                            // 现在如实写清两件事：需要年龄确认、作品会带 R18 标记。
                            if (nsfwAgeOk) {
                                "已通过年龄确认。限制级作品会带 R18 标记显示，可随时关回"
                            } else {
                                "开启前需确认已满 18 周岁；默认关闭"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        // ★ checked 读的是 uiSettings.nsfwAllowed（合并判据），不是裸的 showNsfw。
                        checked = uiSettings.nsfwAllowed,
                        onCheckedChange = ::onToggleNsfw,
                    )
                }

                // 否决标签:勾上的标签会把对应游戏从「发现」与推荐里永久排除。
                // 这是纯爱党/雷点敏感用户最需要的硬过滤 —— 只要设一次,以后都不会再遇到
                Spacer(Modifier.height(20.dp))
                Text(
                    "一票否决标签",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.Start),
                )
                Text(
                    "勾选的标签会把带该标签的作品从「发现」「今日推荐」「猜你喜欢」中永久排除。" +
                        "标签由简介关键词推断,可能误判 —— 详情页里可以逐个纠正。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Start),
                )
                Spacer(Modifier.height(8.dp))
                val vetoed by com.galstruo.app.data.library.VetoStore.tags.collectAsStateWithLifecycle()
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    com.galstruo.app.data.tags.ContentTag.entries
                        .filter { it.group == com.galstruo.app.data.tags.TagGroup.WARNING }
                        .forEach { tag ->
                            val on = vetoed.contains(tag.label)
                            FilterChip(
                                label = tag.label,
                                selected = on,
                                onClick = { com.galstruo.app.data.library.VetoStore.toggle(tag.label) },
                            )
                        }
                }
            }
            GroupGap()
            GroupedSection(title = "网络代理") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("使用 HTTP 代理", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "搜索、详情、下载全部走代理,修改立即生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = proxyOn,
                        onCheckedChange = {
                            proxyOn = it
                            applyProxy()
                        },
                    )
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
            GroupGap()

            // ============================================================
            // 网盘账号
            // ============================================================
            //
            // ## 为什么这个必须放在设置里
            // 用户原话：
            // > 设置里面需要这几个网盘的登录方式，
            // > 在设置登录了在查找资源那里就不用重新登录了
            //
            // 所以登录态是全局的、持久的、加密存的。
            // 用户在设置里登录一次，之后资源搜索、详情页、下载全都复用它。
            GroupedSection(title = "网盘账号") {
                Text(
                    "夸克 / UC / 天翼 / 百度 / 迅雷 把下载链接放在登录之后，所以要登录一次。" +
                        "123 / 阿里 / 蓝奏 不需要登录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))

                // 登录状态变化时重组 —— 从资源区登录完回来，这里会立刻变"已登录"
                val loginVersion by com.galstruo.app.data.netdisk.NetdiskLogin.version
                    .collectAsStateWithLifecycle()

                com.galstruo.app.data.netdisk.NetdiskLogin.Pan.entries.forEach { pan ->
                    val logged = remember(loginVersion) {
                        com.galstruo.app.data.netdisk.NetdiskLogin.isLoggedIn(pan)
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    pan.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (logged) {
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            "已登录",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                            if (!logged) {
                                Text(
                                    pan.why,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (logged) {
                            TextButton(
                                onClick = {
                                    com.galstruo.app.data.netdisk.NetdiskLogin.logout(pan)
                                },
                            ) { Text("退出", maxLines = 1, softWrap = false) }
                        }
                        TextButton(
                            onClick = { onOpenNetdiskLogin(pan.panKey) },
                        ) { Text(if (logged) "重新登录" else "登录", maxLines = 1, softWrap = false) }
                        // ★ 说明：这一行已登录时是「退出 + 重新登录」两个 TextButton 并排
                        // （约 62 + 86 = 148dp）。左侧 Column(weight(1f)) 拿剩余宽度，
                        // 网盘名（"夸克"/"百度"…）都很短，不会挤爆 —— 这一处是安全的。
                        // 未登录时只有一个「登录」，更宽松。
                        // 唯一需要注意的：`pan.why` 那行说明文字在未登录时可能较长，
                        // 但它有自己的 Column 换行，且 maxLines 未限制 ——
                        // 文字换行会让整行变高，而按钮是 CenterVertically 居中，
                        // 不会因此被裁。所以这里只补 softWrap 防按钮文字被压。
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    "登录页是各家官网，账号密码只在官网页面输入。" +
                        "我们只保存登录后的 Cookie，用 Android Keystore 加密存在本机，不上传任何服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            GroupGap()

            // ============================================================
            // 外部服务（网盘解析 + NextMoe 密钥）
            // ============================================================
            GroupedSection(title = "外部服务") {
                // ---- 网盘解析服务 ----
                Text("网盘解析服务（可选）", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "大多数情况下不需要填。123 云盘、阿里云盘、蓝奏云的链接" +
                        "在本机就能直接解析下载，不用连任何服务器。\n\n" +
                        "只有夸克、UC、百度、天翼这些「必须登录才能取直链」的网盘才需要服务端 —— " +
                        "即使填了，它们也要求你自己的网盘账号在上述服务里登着。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = netdiskHost,
                    onValueChange = { netdiskHost = it },
                    label = { Text("自建解析服务地址（一般不用填）") },
                    placeholder = { Text("http://192.168.1.10:6400") },
                    supportingText = {
                        Text(
                            when {
                                netdiskHost.isBlank() ->
                                    "未填。本地解析已覆盖 123 / 阿里 / 蓝奏"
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
                // ============================================================
                // ★ 修：这一行最多有 3 个 TextButton 挤在 Arrangement.End
                // ============================================================
                //
                // 「恢复默认」+「测试连接」+「保存」= 86 + 86 + 62 = 234dp。
                // 设置页内容宽 = 360 − 左右 gutter 16×2 = 328dp。
                // 234dp 塞得下，但：
                // - 字体放大档 = LARGE 时文字宽 ×1.15 → 268dp，逼近边界
                // - 加上 M3 TextButton 左右各 8dp 的 minimumInteractiveComponentSize
                //   外扩（视觉不外扩但**占位外扩**），实际占用约 282dp
                // → 已经贴到右边；再叠一层系统无障碍字号放大就**溢出屏幕**，
                //   「保存」会被裁掉（而它是这一块唯一的提交动作）。
                //
                // 改成 `horizontalScroll` + 左对齐：
                // 窄的时候可以横滑看到全部三个；宽的时候因为用 Start 对齐，
                // 按钮组贴左而不是悬在右半边，读起来也是「设置项 → 动作」的自然顺序。
                // 为什么从 End 改成 Start：End 对齐在横滑容器里会失去意义
                // （容器宽度就是内容宽度，End 和 Start 看起来一样），
                // 但对齐语义要显式写清楚，避免以后有人以为是 bug。
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (netdiskHost.isNotBlank()) {
                        TextButton(
                            onClick = {
                                netdiskHost = ""
                                probeResult = null
                                scope.launch { settings.setNetdiskHost("") }
                            },
                        ) { Text("恢复默认", maxLines = 1, softWrap = false) }
                    }
                    // 测试连接：填完能立刻知道通不通，不用等真正下载才发现
                    TextButton(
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
                    TextButton(
                        onClick = {
                            scope.launch {
                                settings.setNetdiskHost(netdiskHost)
                                Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("保存", maxLines = 1, softWrap = false) }
                }

                Spacer(Modifier.height(14.dp))

                // ---- NextMoe 密钥 ----
                Text("NextMoe 应用密钥", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "不填也能用（匿名每分钟 30 次）。填入 nmk_ 开头的密钥可提到每分钟 60 次、" +
                        "每天 5 万次，首页频道能加载更多。密钥只存本机，不会上传。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = nextMoeKey,
                    onValueChange = { nextMoeKey = it },
                    label = { Text("应用密钥") },
                    placeholder = { Text("nmk_live_...") },
                    supportingText = {
                        Text(
                            if (nextMoeKey.isBlank()) "匿名模式（30 次/分）"
                            else "已配置（点保存生效，60 次/分）",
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
                        TextButton(
                            onClick = {
                                nextMoeKey = ""
                                scope.launch { settings.setNextMoeKey("") }
                            },
                        ) { Text("清除") }
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                settings.setNextMoeKey(nextMoeKey)
                                Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text("保存") }
                }
            }
            GroupGap()
            GroupedSection(title = "内容") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("显示限制级(NSFW)内容", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (nsfwAgeOk) {
                                "已通过年龄确认，限制级作品会带 R18 标记显示。可随时关回"
                            } else {
                                "默认关闭。开启前需确认已满 18 周岁，并了解所在地区的相关规定"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        // ★ checked 读的是 NsfwPolicy 的合并判据（uiSettings.nsfwAllowed），
                        // 不是裸的 showNsfw。
                        //
                        // 为什么：showNsfw 可能是从别人的备份里带过来的 true，
                        // 而本机从没确认过成年。此时若 checked 直接读 showNsfw，
                        // 开关会显示"开"，但内容实际被 canShowNsfw 判为不可显示 ——
                        // 用户看到开关是开的、内容却不出来，会以为应用坏了。
                        // 读合并判据则开关状态与实际行为始终一致。
                        checked = uiSettings.nsfwAllowed,
                        onCheckedChange = ::onToggleNsfw,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "首页显示区块",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.align(Alignment.Start),
                )
                Spacer(Modifier.height(4.dp))
                HomeSectionSwitch("近期发售", uiSettings.showHomeDaily) {
                    scope.launch { settings.setShowHomeDaily(it) }
                }
                // 以下三项同样使用**客观描述**而不是主观推荐语。
                //
                // 原因见 HomeScreen.kt 里「近期发售」那段注释：
                // 「热门」「猜你喜欢」这类词会让应用从"中立检索工具"
                // 变成"主动引导用户去取内容"，在法律判断上不利。
                // 而「社区关注」「随机看看」描述的是数据来源或展示方式，
                // 是客观事实，不构成应用对内容的推荐。
                HomeSectionSwitch("评分较高的经典", uiSettings.showHomeHot) {
                    scope.launch { settings.setShowHomeHot(it) }
                }
                HomeSectionSwitch("随机看看", uiSettings.showHomeForYou) {
                    scope.launch { settings.setShowHomeForYou(it) }
                }
                HomeSectionSwitch("最新发行", uiSettings.showHomeLatest) {
                    scope.launch { settings.setShowHomeLatest(it) }
                }
                HomeSectionSwitch("最近浏览", uiSettings.showHomeRecent) {
                    scope.launch { settings.setShowHomeRecent(it) }
                }
            }
            GroupGap()
            GroupedSection(title = "Galgame 模拟器") {
                // ============================================================
                // 「所有文件访问」权限（Android 11+ 必需）
                // ============================================================
                //
                // ## 为什么必须在这里给入口
                // 引擎是原生代码，只认真实文件路径。而 Android 11+ 的分区存储
                // 让 app 默认读不到 /storage/emulated/0/ 下的任意目录。
                //
                // 没有这个权限，会导致：
                // - KRKR 无法解压到 /storage/emulated/0/Kirikiroid2
                // - ONS 无法解压到 /storage/emulated/0/ONS
                // - 引擎无法读 SD 卡上的游戏
                // - 用户看到的现象是「能启动但黑屏」或「游戏不在列表里」
                //
                // ## 之前的问题
                // SmartArchive 里有 `Environment.isExternalStorageManager()`
                // **检查**，但从没有任何地方**请求**它 ——
                // 用户永远拿不到这个权限，KRKR/ONS 归档必然降级。
                //
                // ## 为什么用 ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                // 这是唯一能直接跳到「本应用」那一页的 Intent。
                // 用 ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION 会跳到应用列表，
                // 用户还得自己找我们。
                val hasAllFiles = remember { mutableStateOf(
                    android.os.Build.VERSION.SDK_INT < 30 ||
                        android.os.Environment.isExternalStorageManager()
                ) }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "所有文件访问",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            if (hasAllFiles.value) {
                                "已授权 · 引擎可以读写手机存储"
                            } else {
                                "未授权 · KRKR/ONS 游戏无法解压到模拟器目录，" +
                                    "引擎也读不到 SD 卡上的游戏。" +
                                    "点右边按钮去系统设置里打开"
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
                    if (android.os.Build.VERSION.SDK_INT >= 30) {
                        TextButton(
                            onClick = {
                                try {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.provider.Settings
                                                .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            android.net.Uri.parse("package:${context.packageName}"),
                                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: Exception) {
                                    // 部分 ROM 没有这个页面，退到总列表
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.provider.Settings
                                                    .ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
                                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            },
                        ) {
                            Text(if (hasAllFiles.value) "已开启" else "去授权")
                        }
                    }
                }
                // ============================================================
                // 从系统设置返回时刷新授权状态
                // ============================================================
                //
                // ## 为什么不能只用 LaunchedEffect(Unit)
                // 那个只在**首次组合**时跑一次。用户点「去授权」跳到系统设置，
                // 打开开关再返回 —— 这里已经不是首次组合了，状态不会更新，
                // 用户会看到「去授权」按钮还在，以为没生效。
                //
                // ## 为什么用 LifecycleEventObserver 而不是 ON_RESUME
                // Compose 1.5 之后 LifecycleResumeEffect 才是首选，
                // 但为了不引入新 import，这里用最稳定的
                // DisposableEffect + LifecycleEventObserver 组合 ——
                // 它在任何 Compose 版本上都成立。
                //
                // 监听 ON_RESUME 而不是 ON_START：用户从设置页回来时
                // Activity 走的是 onResume，ON_START 在部分机型上会漏。
                // 用 LifecycleResumeEffect：它专门为"从别的界面返回时刷新"设计，
                // 比手动 addObserver/removeObserver 安全（自动处理生命周期）。
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                    hasAllFiles.value =
                        android.os.Build.VERSION.SDK_INT < 30 ||
                        android.os.Environment.isExternalStorageManager()
                    onPauseOrDispose { }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(12.dp))

                EmulatorRepository.list.forEach { emulator ->
                    val busy = emulatorBusy == emulator.name
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    emulator.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                if (installedEmulators[emulator.name] == true) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "已安装",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                "${emulator.desc}\n${emulator.version} · ${emulator.source}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (busy) {
                                LinearProgressIndicator(
                                    progress = { emulatorProgress / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp),
                                )
                                Text(
                                    "正在下载 $emulatorProgress%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        if (busy) {
                            TextButton(onClick = {}, enabled = false) { Text("下载中") }
                        } else if (emulator.apkUrl != null) {
                            TextButton(onClick = { installEmulator(emulator) }) { Text("下载安装") }
                        } else {
                            // 没有直链的模拟器:打开第三方下载页(浏览器)
                            TextButton(onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(emulator.pageUrl)),
                                )
                            }) { Text("打开下载页") }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            GroupGap()
            GroupedSection(title = "数据与存储") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("已收藏游戏", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${favorites.size} 部",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("完成下载", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "$doneCount 个",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("图片缓存", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            cacheSizeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = ::clearCache) { Text("清除") }
                }
                Spacer(Modifier.height(12.dp))
                // ============================================================
                // ★ 修：这一行是「超长路径 + 最多两个 TextButton」
                // ============================================================
                //
                // `dirLabel` 的取值来自 `DownloadDir.label` —— 如果是用户自选的
                // SAF 目录，它是类似
                // `content://com.android.externalstorage.documents/tree/primary%3AGames`
                // 这种长串（60~80 字符）。而这里原来是
                // ```
                // Column(weight(1f)) { Text("下载目录"); Text("当前:$it") }   // ← 没有 maxLines
                // if (dirLabel.isNotBlank()) TextButton("恢复默认")
                // TextButton("选择文件夹")
                // ```
                // 没有 `maxLines` → 长 URI 会折成 4~5 行，整行被撑高，
                // 两个按钮垂直居中浮在中间。更糟的是折行后的 URI 会把
                // 右侧按钮挤到几乎贴边（Row 压缩非 weight 子项）。
                //
                // 修：给路径 `maxLines = 2 + Ellipsis`（路径结尾才是关键，
                // 但 Ellipsis 截尾比折 5 行可读性高得多），
                // 并把两个按钮放进 FlowRow 让窄屏自动换行。
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("下载目录", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            dirLabel.takeIf { it.isNotBlank() }?.let { "当前:$it" }
                                ?: "未选择(默认系统下载文件夹)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                        // ============================================================
                        // 目录状态提示
                        // ============================================================
                        //
                        // ## 为什么需要显示状态
                        // 用户选完目录后，可能发生两件他不知道的事：
                        // 1. 系统撤销了授权 / 文件夹被删了 → 下载静默失败
                        // 2. 选的是第三方文件管理器（MT 等）的目录 →
                        //    引擎解不出真实路径，游戏不会解压到这里
                        //
                        // 两种情况用户都不会收到任何提示，只会觉得
                        // 「功能坏了」。所以把状态直接显示出来。
                        if (dirLabel.isNotBlank()) {
                            val usable = remember(dirLabel) {
                                runCatching { DownloadDir.isUsable(context) }.getOrDefault(false)
                            }
                            val engineReadable = remember(dirLabel) {
                                runCatching { DownloadDir.engineReadable }.getOrDefault(false)
                            }
                            Text(
                                when {
                                    !usable ->
                                        "⚠ 这个文件夹已不可访问（被删除或授权失效），" +
                                            "下载会改存到系统下载目录。请重新选择"
                                    !engineReadable ->
                                        "⚠ 这个文件夹拿不到真实路径，" +
                                            "解压出的游戏会存到应用私有目录（仍可在游戏库启动）"
                                    else -> "✓ 可用 · 下载和解压都会保存到这里"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (usable && engineReadable) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (dirLabel.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    DownloadDir.update(null)
                                    dirLabel = ""
                                    scope.launch { settings.setDownloadUri("") }
                                },
                            ) { Text("恢复默认", maxLines = 1, softWrap = false) }
                        }
                        TextButton(onClick = { dirLauncher.launch(null) }) {
                            Text("选择文件夹", maxLines = 1, softWrap = false)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("检查更新", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "当前 ${BuildConfig.VERSION_NAME} · 从 GitHub Releases 更新",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = ::checkUpdate, enabled = !checkingUpdate) {
                        Text(if (checkingUpdate) "检查中…" else "检查更新")
                    }
                }
            }
            GroupGap()
            GroupedSection(title = "云同步") {
                // GitHub:设备码登录,数据存私有 Gist
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("GitHub 同步", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (uiSettings.githubUser.isNotBlank()) {
                                "已登录:${uiSettings.githubUser} · 备份在私有 Gist"
                            } else {
                                "登录 GitHub,数据自动备份到私有 Gist"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (uiSettings.githubUser.isNotBlank()) {
                        TextButton(onClick = { showGitLogout = true }) { Text("退出登录") }
                    } else {
                        TextButton(onClick = { showGitLogin = true }) { Text("登录") }
                    }
                }
                if (uiSettings.githubUser.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("自动同步 GitHub", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "数据变化后自动上传到云端",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = uiSettings.githubSyncEnabled,
                            onCheckedChange = { scope.launch { settings.setGithubSyncEnabled(it) } },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                // WebDAV:通用网盘协议(坚果云等),备份存到自己的网盘
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("WebDAV 同步", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "通用网盘协议(坚果云等),备份存到自己的网盘",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = uiSettings.webdavEnabled,
                        onCheckedChange = {
                            scope.launch {
                                settings.setWebdav(it, webdavUrl.trim(), webdavUser.trim(), webdavPassword)
                            }
                        },
                    )
                }
                if (uiSettings.webdavEnabled) {
                    OutlinedTextField(
                        value = webdavUrl,
                        onValueChange = { webdavUrl = it; saveWebdavFields() },
                        label = { Text("服务器地址") },
                        placeholder = { Text("https://dav.jianguoyun.com/dav/") },
                        supportingText = { Text("坚果云填这个地址;其他网盘填它的 WebDAV 入口") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = webdavUser,
                        onValueChange = { webdavUser = it; saveWebdavFields() },
                        label = { Text("账号") },
                        placeholder = { Text("坚果云注册邮箱") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = webdavPassword,
                        onValueChange = { webdavPassword = it; saveWebdavFields() },
                        label = { Text("密码") },
                        placeholder = { Text("坚果云「应用密码」,不是登录密码") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = {
                                if (webdavTesting) return@TextButton
                                webdavTesting = true
                                scope.launch {
                                    saveWebdavFields()
                                    val result = WebDavSync.test(
                                        webdavUrl.trim(), webdavUser.trim(), webdavPassword,
                                    )
                                    Toast.makeText(context, result, Toast.LENGTH_LONG).show()
                                    webdavTesting = false
                                }
                            },
                            enabled = webdavUrl.isNotBlank() && webdavUser.isNotBlank() && !webdavTesting,
                        ) { Text(if (webdavTesting) "测试中…" else "测试连接") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // 手动同步与状态
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("同步状态", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            syncStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    // ============================================================
                    // ★ 修：这里两个 TextButton 并排且都没有 weight
                    // ============================================================
                    //
                    // 「立即同步」（4 字，约 86dp）+「从云端恢复」（5 字，约 100dp）
                    // = 186dp。而 `syncStatusText` 在同步过的机器上会变成
                    // 「上次同步 14:32 · 成功推送 12 项 / 拉取 3 项」这种长句 ——
                    // 它是 `Column(weight(1f))` 的子项，会被压到 328−186 = 142dp，
                    // 而当时没有 maxLines，于是折成 3~4 行，
                    // 整行高度被拉高，两个按钮居中后看起来"漂"在中间。
                    // 字体放大档下更糟：按钮总宽涨到 ~220dp，左侧只剩 ~108dp，
                    // 状态说明变成一行两个字，完全读不了。
                    //
                    // 修法：给状态说明 `maxLines = 2 + Ellipsis`（它在等信息，不需要全文），
                    // 并给两个按钮 `softWrap = false` 保证按钮文字不被压成竖排。
                    // 这一处不能改成 FlowRow —— 设置页这一行是"状态 + 动作"，
                    // 换行后按钮会掉到左边状态文字下面，视觉关系会乱。
                    TextButton(
                        onClick = {
                            scope.launch {
                                Toast.makeText(context, SyncManager.syncNow(), Toast.LENGTH_LONG).show()
                            }
                        },
                        enabled = !syncStatus.syncing,
                    ) { Text(if (syncStatus.syncing) "同步中…" else "立即同步", maxLines = 1, softWrap = false) }
                    TextButton(
                        onClick = { pullConfirm = true },
                        enabled = !syncStatus.syncing,
                    ) { Text("从云端恢复", maxLines = 1, softWrap = false) }
                }
            }
            GroupGap()
            GroupedSection(title = "关于") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("隐私政策", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "不注册账号、不收集个人信息,点击查看全文",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showPrivacy = true }) { Text("查看") }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("法律与许可", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "免责声明 · 用户协议 · 隐私政策 · 开源许可 · 字体授权",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    TextButton(
                        onClick = {
                            // 有导航路由就去二级页面（完整文本）；
                            // 没有就退回老的 Dialog（详情页复用时的兼容路径）
                            if (onOpenLegal != null) onOpenLegal() else showLicense = true
                        },
                    ) { Text("查看") }
                }
                if (onOpenDeveloper != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("开发者", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "NZNMC · KurumiEstrella",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onOpenDeveloper) { Text("查看") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("免责声明", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "版权与合规说明,点击查看全文",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showDisclaimer = true }) { Text("查看") }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("开发信息", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "版本 · 包名 · 构建与数据来源等",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showDevInfo = true }) { Text("查看") }
                }
            }
            GroupGap()
        }
        // 悬浮顶栏:与其他页面同一个组件,保证返回键位置与视觉一致。
        // 放在滚动 Column 之后,所以内容会从它底下滚过去。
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
                            .verticalScroll(rememberScrollState())
                            .heightIn(max = 260.dp),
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
                                val apk = UpdateChecker.downloadApk(info.apkUrl) { updateProgress = it }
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
                    // 兜底:用浏览器直接打开下载链接
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)))
                    updateInfo = null
                }) { Text("浏览器下载") }
            },
        )
    }
    // 隐私政策弹窗
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("隐私政策") },
            text = { Text(PRIVACY_TEXT) },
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
            text = { Text(LICENSE_TEXT) },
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
            text = { Text(DISCLAIMER_TEXT) },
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
                        append("开源协议:GNU GPL-2.0(含 Tyranor-Next 引擎,不可改为其他协议)\n")
                        append("系统要求:安卓 8.0 及以上 · arm64-v8a(minSdk 26 / targetSdk 37)\n")
                        append("构建环境:Kotlin 2.4.21 · Jetpack Compose · AGP 9.3.3\n")
                        append("\n数据来源:\n")
                        append("· 月幕Galgame(ymgal.games)— 游戏资料\n")
                        append("· 真红小站(shinnku.com)— 下载资源\n")
                        append("· 鲲galgame(kungal.com)— 网盘资源\n")
                        append("· SearchGal — 多资源站聚合\n")
                    },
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
                Column {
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
    // 从云端恢复的二次确认
    if (pullConfirm) {
        AlertDialog(
            onDismissRequest = { pullConfirm = false },
            title = { Text("用云端数据恢复本机?") },
            text = {
                Text(
                    "云端的收藏、历史、游戏库(状态/评分/时长/备注)、附属资源与设置会合并回本机。\n\n" +
                        "合并规则:同一条记录以更新的一方为准,本机独有的条目会保留,时长取较大值。" +
                        "但**设置项(主题、字号、剧透闸门、首页区块等)会被云端值覆盖**。\n\n" +
                        "建议先点「立即同步」把本机数据推上去,再做恢复。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pullConfirm = false
                    scope.launch {
                        Toast.makeText(context, SyncManager.pullNow(), Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text("确认恢复", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pullConfirm = false }) { Text("取消") }
            },
        )
    }
    // GitHub 设备码登录弹窗
    if (showGitLogin) {
        GitHubLoginDialog(
            onDismiss = { showGitLogin = false },
            settings = settings,
        )
    }
    // 退出 GitHub 登录确认
    if (showGitLogout) {
        AlertDialog(
            onDismissRequest = { showGitLogout = false },
            title = { Text("退出 GitHub 登录") },
            text = { Text("退出后不再自动同步到 GitHub,云端备份保留,重新登录即可找回。") },
            confirmButton = {
                TextButton(onClick = {
                    showGitLogout = false
                    scope.launch {
                        settings.clearGithubAuth()
                        Toast.makeText(context, "已退出 GitHub 登录", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { showGitLogout = false }) { Text("取消") }
            },
        )
    }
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

/** 首页区块开关行:一行一个区块,Switch 控制显示/隐藏 */
@Composable
private fun HomeSectionSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * GitHub 设备码登录弹窗:向 GitHub 申请配对码 → 用户在浏览器输入配对码授权
 * → 应用轮询拿到令牌后自动登录,并立即与云端同步一次。
 */
@Composable
private fun GitHubLoginDialog(onDismiss: () -> Unit, settings: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var flow by remember { mutableStateOf<GitHubSync.DeviceFlow?>(null) }
    var error by remember { mutableStateOf("") }

    // 第一步:申请设备码
    LaunchedEffect(Unit) {
        try {
            flow = GitHubSync.requestDeviceCode()
        } catch (e: Exception) {
            error = "申请配对码失败:${e.message}"
        }
    }
    // 第二步:轮询等待授权;拿到令牌后保存、登录成功
    LaunchedEffect(flow) {
        val f = flow ?: return@LaunchedEffect
        if (error.isNotBlank()) return@LaunchedEffect
        try {
            val token = GitHubSync.pollAccessToken(f)
            val user = GitHubSync.getUser(token)
            settings.setGithubAuth(token, user.login, user.avatarUrl)
            Toast.makeText(context, "GitHub 登录成功:${user.login}", Toast.LENGTH_SHORT).show()
            scope.launch {
                // 登录后立刻同步一次:老设备会创建云端备份,新设备会直接恢复数据
                Toast.makeText(context, SyncManager.refreshAfterLogin(), Toast.LENGTH_LONG).show()
            }
            onDismiss()
        } catch (e: Exception) {
            error = e.message ?: "登录失败"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登录 GitHub") },
        text = {
            val f = flow
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    error.isNotBlank() -> {
                        Text(error, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = {
                            error = ""
                            scope.launch {
                                try {
                                    flow = GitHubSync.requestDeviceCode()
                                } catch (e: Exception) {
                                    error = "申请配对码失败:${e.message}"
                                }
                            }
                        }) { Text("重试") }
                    }

                    f == null -> {
                        PlayLoadingIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("正在向 GitHub 申请配对码…")
                    }

                    else -> {
                        Text(
                            "在浏览器打开下面的网址,输入配对码并同意授权:",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            f.userCode,
                            // 设备码是用户要照着抄的:用 statNumber(等宽数字 + Medium),
                            // 不用 Bold —— 本 App 的字体族没有真 Bold,会被映射成 Medium
                            style = com.galstruo.app.ui.theme.AppText.statNumber,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(16.dp))
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(f.verificationUri)),
                            )
                        }) { Text("打开 GitHub 授权网页") }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "完成后回到本应用,会自动完成登录。\n配对码 ${f.expiresInSec / 60} 分钟内有效。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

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
        "为什么是 GPL-2.0 而不是 MIT：\n" +
        "本应用移植了 Tyranor-Next 的引擎模块（GPL-2.0）。GPL 的传染性\n" +
        "要求：凡是把 GPL 代码编译进同一程序的，整个程序都必须以 GPL 发布。\n" +
        "因此本应用不能声明为 MIT。你可以自由使用、修改、再分发，\n" +
        "但再分发时必须同样采用 GPL-2.0 并提供完整源码。\n\n" +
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
