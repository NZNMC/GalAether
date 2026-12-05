package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.galstruo.app.BuildConfig
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.local.BackupManager
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.ui.components.HistoryIcon
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.contentWidthLimit
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch

/**
 * 「我的」页。
 *
 * ## 这一页要回答的问题（用户原话）
 * > 进我的页能快速找到要点
 *
 * 所以首屏必须一次答完三件事，滚动之前就能看见：
 * 1. **我登录了吗** —— 身份卡（头像 + 昵称 + 登录状态一行说清）
 * 2. **我有多少游戏、玩了多久** —— 四格统计（在玩 / 已通关 / 收藏 / 总时长）
 * 3. **我要去的地方在哪** —— 四宫格快捷入口（游戏库 / 收藏 / 历史 / 统计）
 *
 * 这三块之下才是"账号与同步"和"其他"。它们重要但不常点，
 * 沉到第二屏是正确的信息层级，而不是把它们和入口平铺成一长串。
 *
 * ## 为什么把"账号与同步"从设置页搬到这里
 * 账号登录态是**身份**，不是**配置**。用户想知道「我现在是谁、
 * 云端开没开」时不会先去设置页翻。设置页只留真正的配置项
 * （主题 / 字体 / 代理 / 下载目录 / 权限），一处只回答一个问题。
 *
 * ## 排版规则
 * - 行节奏仍走 `Sp.rowHeight`(68dp) —— 与全 App 列表一致，不引入新的节拍。
 * - 圆角、间距、字号全部走 `Sp.*` / `AppText.*` / `Radius.*`，没有裸 dp。
 * - 平板由 `contentWidthLimit()` 限宽居中（配 TopCenter 语义，见 kit/Responsive.kt）。
 */
@Composable
fun ProfileScreen(
    settings: SettingsStore,
    onOpenThemeSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenKungalLogin: () -> Unit,
    /** 打开 GitHub 同步独立页面（用户要求：一个按钮一个页面，不要都跳设置） */
    onOpenGithubSync: () -> Unit,
    /** 打开 WebDAV 同步独立页面 */
    onOpenWebdavSync: () -> Unit,
    /** 打开网盘账号独立页面 */
    onOpenNetdiskAccount: () -> Unit,
    uiSettings: UiSettings,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user by KungalAuth.user.collectAsStateWithLifecycle()
    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val favorites by com.galstruo.app.data.local.FavoriteStore.favorites
        .collectAsStateWithLifecycle()
    val netdiskVersion by NetdiskLogin.version.collectAsStateWithLifecycle()

    val favCount = favorites.size
    val playingCount = library.count { it.status == PlayStatus.PLAYING }
    val doneCount = library.count { it.status == PlayStatus.DONE }
    val totalMinutes = library.sumOf { it.playtimeMinutes }
    val netdiskLogged = remember(netdiskVersion) { NetdiskLogin.loggedInPans().size }
    val netdiskTotal = NetdiskLogin.Pan.entries.size

    var showLogoutConfirm by remember { mutableStateOf(false) }
    var ghMenuOpen by remember { mutableStateOf(false) }
    var showGhLogout by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !backupBusy) {
            scope.launch {
                backupBusy = true
                Toast.makeText(context, BackupManager.import(context, uri), Toast.LENGTH_LONG).show()
                backupBusy = false
            }
        }
    }

    LaunchedEffect(Unit) { KungalAuth.refresh() }

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .contentWidthLimit(),
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = contentBottomInset(),
            ),
        ) {
            item(key = "title") {
                ScrollTitle(title = "我的", subtitle = null)
            }

            // ============================================================
            // 1. 身份卡 —— 首屏第一眼：我是谁、登录了没
            // ============================================================
            item(key = "identity") {
                IdentityCard(
                    name = user?.name,
                    avatarUrl = user?.avatar,
                    statusLine = when {
                        user == null -> "未登录 · 点此登录鲲galgame"
                        else -> buildString {
                            append("萌汁 ${user?.moemoepoint ?: 0}")
                            append(" · ")
                            append(if (user?.isCheckIn == true) "今日已签到" else "今日未签到")
                            append(" · 已登录")
                        }
                    },
                    loggedIn = user != null,
                    onClick = onOpenKungalLogin,
                    onLogout = if (user != null) {
                        { showLogoutConfirm = true }
                    } else {
                        null
                    },
                )
            }

            // ============================================================
            // 2. 四格统计 —— 首屏第二眼：我有多少、玩了多久
            // ============================================================
            item(key = "stats") {
                Spacer(Modifier.height(Sp.base))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Sp.base),
                ) {
                    StatTile(
                        value = "$playingCount",
                        label = "在玩",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenStats,
                    )
                    StatTile(
                        value = "$doneCount",
                        label = "已通关",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenStats,
                    )
                    StatTile(
                        value = "$favCount",
                        label = "收藏",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenFavorites,
                    )
                    StatTile(
                        value = formatPlaytime(totalMinutes),
                        label = "总时长",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenStats,
                    )
                }
            }

            // ============================================================
            // 3. 四宫格快捷入口 —— 首屏第三眼：我要去的地方
            // ============================================================
            item(key = "quick_gap") { Spacer(Modifier.height(Sp.base)) }
            item(key = "quick") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.gutter),
                    horizontalArrangement = Arrangement.spacedBy(Sp.base),
                ) {
                    QuickTile(
                        icon = Icons.Rounded.Star,
                        label = "游戏库",
                        badge = if (library.isNotEmpty()) "${library.size}" else null,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenLibrary,
                    )
                    QuickTile(
                        icon = Icons.Rounded.FavoriteBorder,
                        label = "收藏夹",
                        badge = if (favCount > 0) "$favCount" else null,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenFavorites,
                    )
                    QuickTile(
                        icon = HistoryIcon,
                        label = "历史",
                        badge = null,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenHistory,
                    )
                    QuickTile(
                        icon = Icons.Rounded.Insights,
                        label = "统计",
                        badge = null,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenStats,
                    )
                }
            }

            // ============================================================
            // 4. 账号与同步 —— 身份与云端（原本散在设置页）
            // ============================================================
            item(key = "account_gap") { Spacer(Modifier.height(Sp.section)) }
            item(key = "account_header") { SectionHeader("账号与同步") }

            // 鲲galgame 已在上方身份卡里，这里起 GitHub / WebDAV / 网盘
            item(key = "github") {
                Box {
                    ProfileRow(
                        icon = Icons.Rounded.Cloud,
                        title = if (uiSettings.githubUser.isNotBlank()) {
                            "GitHub · ${uiSettings.githubUser}"
                        } else {
                            "GitHub 云备份"
                        },
                        subtitle = if (uiSettings.githubUser.isNotBlank()) {
                            if (uiSettings.githubSyncEnabled) "已登录 · 自动同步已开启" else "已登录 · 自动同步已关闭"
                        } else {
                            "未登录 · 登录后数据自动备份到私有 Gist"
                        },
                        avatarUrl = uiSettings.githubAvatar.ifBlank { null },
                        onClick = {
                            if (uiSettings.githubUser.isNotBlank()) {
                                ghMenuOpen = true
                            } else {
                                onOpenGithubSync()
                            }
                        },
                        trailing = {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sp.wide),
                            )
                        },
                    )
                    DropdownMenu(
                        expanded = ghMenuOpen,
                        onDismissRequest = { ghMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("打开同步设置", style = AppText.body) },
                            onClick = {
                                ghMenuOpen = false
                                onOpenGithubSync()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("退出登录", style = AppText.body) },
                            onClick = {
                                ghMenuOpen = false
                                showGhLogout = true
                            },
                        )
                    }
                }
            }
            item(key = "webdav") {
                ProfileRow(
                    icon = Icons.Rounded.Cloud,
                    title = "WebDAV 同步",
                    subtitle = if (uiSettings.webdavEnabled) {
                        "已开启 · 配置在设置 › 云同步"
                    } else {
                        "未开启 · 用坚果云等自己的网盘存备份"
                    },
                    onClick = onOpenWebdavSync,
                )
            }
            item(key = "netdisk") {
                ProfileRow(
                    icon = Icons.Rounded.Lock,
                    title = "网盘账号",
                    subtitle = if (netdiskLogged > 0) {
                        "已登录 $netdiskLogged / $netdiskTotal 家 · 夸克 / 百度 等"
                    } else {
                        "未登录 · 登录一次后全局复用"
                    },
                    onClick = onOpenNetdiskAccount,
                )
            }

            // ============================================================
            // 5. 数据 —— 备份是动作，不是配置
            // ============================================================
            item(key = "data_gap") { Spacer(Modifier.height(Sp.section)) }
            item(key = "data_header") { SectionHeader("数据") }
            item(key = "backup") {
                ProfileRow(
                    icon = Icons.Rounded.Share,
                    title = "数据备份",
                    subtitle = if (backupBusy) "正在处理…" else "导出到下载目录 / 从备份文件恢复",
                    onClick = {
                        if (backupBusy) return@ProfileRow
                        scope.launch {
                            backupBusy = true
                            Toast.makeText(
                                context,
                                BackupManager.export(context),
                                Toast.LENGTH_LONG,
                            ).show()
                            backupBusy = false
                        }
                    },
                    trailing = {
                        TextButton(
                            enabled = !backupBusy,
                            onClick = {
                                importLauncher.launch(
                                    arrayOf("application/json", "text/*", "*/*")
                                )
                            },
                        ) { Text("导入", style = AppText.chip) }
                    },
                )
            }

            // ============================================================
            // 6. 其他 —— 设置 / 关于
            // ============================================================
            item(key = "other_gap") { Spacer(Modifier.height(Sp.section)) }
            item(key = "other_header") { SectionHeader("其他") }
            item(key = "settings") {
                ProfileRow(
                    icon = Icons.Rounded.Settings,
                    title = "设置",
                    subtitle = "主题 · 字体 · 剧透闸门 · 代理 · 下载目录 · 权限",
                    onClick = onOpenThemeSettings,
                )
            }
            item(key = "about") {
                ProfileRow(
                    icon = Icons.Rounded.Info,
                    title = "关于 GalAether",
                    subtitle = "版本 ${BuildConfig.VERSION_NAME} · 包名 ${BuildConfig.APPLICATION_ID}",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/NZNMC/GalAether"),
                                )
                            )
                        }.onFailure {
                            Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
            item(key = "other_divider") { RowDivider() }

            item(key = "bottom_blank") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(profileBottomBlank())
                )
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("退出登录") },
            text = { Text("确定退出鲲galgame 账号吗?退出后网盘资源将回到网页解析方式。") },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirm = false
                    scope.launch { KungalAuth.logout() }
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showGhLogout) {
        AlertDialog(
            onDismissRequest = { showGhLogout = false },
            title = { Text("退出 GitHub 登录") },
            text = { Text("退出后不再自动同步到 GitHub。云端备份会保留,重新登录即可找回。") },
            confirmButton = {
                TextButton(onClick = {
                    showGhLogout = false
                    scope.launch {
                        settings.clearGithubAuth()
                        Toast.makeText(context, "已退出 GitHub 登录", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("退出") }
            },
            dismissButton = {
                TextButton(onClick = { showGhLogout = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 身份卡：首屏第一块。
 *
 * 与 [ProfileRow] 的区别是它**不是一行**。登录态是本页的第一问题，
 * 用一行 68dp 的行去承载"未登录/已登录 + 昵称 + 萌汁 + 签到"四个信息，
 * 只能把它们压进一行小字里 —— 那正是原来"乱"的来源之一。
 *
 * 这里给它 88dp 的呼吸空间：左边 56dp 圆头像，右边两行（昵称 / 状态），
 * 未登录时头像位显示图标、状态行变成行动号召（点整卡去登录）。
 */
@Composable
private fun IdentityCard(
    name: String?,
    avatarUrl: String?,
    statusLine: String,
    loggedIn: Boolean,
    onClick: () -> Unit,
    onLogout: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Sp.gutter, vertical = Sp.base)
            .clip(Radius.continuous(Radius.poster))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.item, vertical = Sp.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            } else {
                Icon(
                    Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            Text(
                name ?: "未登录",
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                statusLine,
                style = AppText.meta,
                color = if (loggedIn) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onLogout != null) {
            Spacer(Modifier.width(Sp.base))
            TextButton(onClick = onLogout) {
                Text("退出", style = AppText.chip)
            }
        }
    }
}

/**
 * 统计格：数字 + 标签，整格可点（跳到统计页或收藏页）。
 *
 * 为什么自己画不用 M3 Card：M3 Card 自带 12~16dp 内边距和 88dp 最小高度，
 * 四格并排时总宽会超出 360dp 的窄屏。这里内边距自己定（Sp.base），
 * 数字用 `AppText.statNumber` 与统计页保持同一套字形。
 */
@Composable
private fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(Radius.continuous(Radius.thumb))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(vertical = Sp.item, horizontal = Sp.base),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            value,
            style = AppText.statNumber,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Sp.tight))
        Text(
            label,
            style = AppText.statLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * 快捷入口格：图标在上、文字在下，右上角可带一个数量徽章。
 *
 * 与 [StatTile] 的视觉差别只在"有没有数字当主角"——
 * 统计格是"我的数据是多少"，入口格是"我要去哪"，两者不该长得一样。
 */
@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    badge: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(Radius.continuous(Radius.thumb))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(vertical = Sp.item),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sp.section),
        )
        Spacer(Modifier.height(Sp.base))
        Text(
            if (badge.isNullOrBlank()) label else "$label $badge",
            style = AppText.meta,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 「我的」页的一行:左 32dp 图标位 + 标题 + 说明 + 右侧操作,高 68dp */
@Composable
private fun ProfileRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(Sp.rowHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = Sp.gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            } else {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(Sp.item))
        Column(Modifier.weight(1f)) {
            // Title 必须给 overflow = Ellipsis。
            // 默认是 TextOverflow.Clip —— 超出的字被**硬切**在半空中
            // （"ネコぱら Vol.4" 显示成 "ネコぱら Vol."），看起来像渲染错误。
            // 这两个字段来源：title 是用户名/游戏名，subtitle 里是拼接串，都会超长。
            Text(
                title,
                style = AppText.rowTitle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Sp.tight))
            Text(
                subtitle,
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(Sp.base))
            trailing()
        }
    }
}

/**
 * 总时长的人类可读形式。
 *
 * 与 `LibraryEntry.playtimeLabel` 保持同一套进位规则（<1h 用分钟，
 * 之后小时为准、小数只在非零时出现），避免"我的"页写 `12.5h`
 * 而游戏库列表写 `12h` 这种同量不同写法的割裂。
 */
private fun formatPlaytime(minutes: Int): String = when {
    minutes <= 0 -> "0"
    minutes < 60 -> "${minutes}m"
    else -> {
        val h = minutes / 60
        val tenths = (minutes % 60) * 10 / 60
        if (tenths == 0) "${h}h" else "$h.${tenths}h"
    }
}

/**
 * 「我的」页面底部的留白高度 = 屏幕高度的 1/4。
 *
 * ## 为什么用比例而不是固定 dp
 * 这是个"内容很少"的页面。固定 190dp 在小屏（5.5 寸）上会空掉近三分之一，
 * 看着像个 bug；在大屏（6.8 寸）上又不足以形成"结束感"。
 * 按屏幕高度取比例，在任何设备上都是"大约四分之一屏"的观感 —— 一致。
 */
@Composable
private fun profileBottomBlank(): androidx.compose.ui.unit.Dp {
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    return (screenHeight.dp * 0.25f).coerceIn(120.dp, 260.dp)
}
