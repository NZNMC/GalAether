package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import com.galstruo.app.ui.components.pageBackground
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.galstruo.app.BuildConfig
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.local.BackupManager
import com.galstruo.app.ui.components.HistoryIcon
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.OverlayTopBar
import com.galstruo.app.ui.components.RowDivider
import com.galstruo.app.ui.components.SectionHeader
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.components.overlayTopBarHeight
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.launch

/**
 * 「我的」页。
 *
 * 保持紧凑行节奏:每项 68dp,左 32dp 圆形图标 + 主标题 + 一行说明,右侧可带操作。
 * 不用 M3 的 ListItem —— 它默认 72~88dp 且自带 padding,与本 App 的 68dp 节拍冲突。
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
    uiSettings: UiSettings,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user by KungalAuth.user.collectAsStateWithLifecycle()
    val library by LibraryStore.entries.collectAsStateWithLifecycle()
    val favorites by com.galstruo.app.data.local.FavoriteStore.favorites
        .collectAsStateWithLifecycle()
    val favCount = favorites.size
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
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = contentBottomInset(),
            ),
        ) {
                item(key = "title") {
                    ScrollTitle(title = "我的", subtitle = null)
                }
            // ---- 账号区 ----
            item {
                if (user == null) {
                    ProfileRow(
                        icon = Icons.Rounded.AccountCircle,
                        title = "鲲galgame 账号",
                        subtitle = "登录后网盘资源更全,含提取码/解压密码",
                        onClick = onOpenKungalLogin,
                    )
                } else {
                    ProfileRow(
                        icon = Icons.Rounded.AccountCircle,
                        title = user?.name.orEmpty(),
                        subtitle = "萌汁 ${user?.moemoepoint ?: 0} · ${
                            if (user?.isCheckIn == true) "今日已签到" else "今日未签到"
                        }",
                        avatarUrl = user?.avatar,
                        onClick = onOpenKungalLogin,
                        trailing = {
                            TextButton(onClick = { showLogoutConfirm = true }) {
                                Text("退出", style = AppText.chip)
                            }
                        },
                    )
                }
            }
            if (uiSettings.githubUser.isNotBlank()) {
                item {
                    Box {
                        ProfileRow(
                            icon = Icons.Rounded.AccountCircle,
                            title = uiSettings.githubUser,
                            subtitle = "已登录 GitHub · 数据自动备份到云端",
                            avatarUrl = uiSettings.githubAvatar.ifBlank { null },
                            onClick = { ghMenuOpen = true },
                        )
                        DropdownMenu(
                            expanded = ghMenuOpen,
                            onDismissRequest = { ghMenuOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("打开同步设置", style = AppText.body) },
                                onClick = {
                                    ghMenuOpen = false
                                    onOpenThemeSettings()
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
            }
            item { RowDivider() }

            // ---- 数据 ----
            item { Spacer(Modifier.height(Sp.base)) }
            item { SectionHeader("我的数据") }
            item {
                ProfileRow(
                    icon = Icons.Rounded.Star,
                    title = "游戏库",
                    subtitle = "${library.size} 部在库 · 管理进度与评分",
                    onClick = onOpenLibrary,
                )
            }
            item {
                ProfileRow(
                    icon = Icons.Rounded.FavoriteBorder,
                    title = "收藏夹",
                    subtitle = "$favCount 部想玩的 · 还没开始的先存这里",
                    onClick = onOpenFavorites,
                )
            }
            item {
                ProfileRow(
                    icon = Icons.Rounded.Insights,
                    title = "数据统计",
                    subtitle = "总时长 · 状态分布 · 评分分布 · 月度完成",
                    onClick = onOpenStats,
                )
            }
            item {
                ProfileRow(
                    icon = HistoryIcon,
                    title = "浏览历史",
                    subtitle = "打开过的游戏自动记录",
                    onClick = onOpenHistory,
                )
            }
            item {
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
            item { RowDivider() }

            // ---- 设置 ----
            item { Spacer(Modifier.height(Sp.base)) }
            item { SectionHeader("设置") }
            item {
                ProfileRow(
                    icon = Icons.Rounded.Settings,
                    title = "设置",
                    subtitle = "主题 · 剧透闸门 · 内容雷达 · 否决标签 · 网络代理 · 云同步",
                    onClick = onOpenThemeSettings,
                )
            }
            item { RowDivider() }

            // ---- 关于 ----
            item { Spacer(Modifier.height(Sp.base)) }
            item {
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

            // ============================================================
            // 底部留白：屏高的 2/8
            // ============================================================
            //
            // ## 为什么要这么多
            // 这是一屏"设置类"页面，最后一项是「关于」，本身信息密度就低。
            // 如果内容正好铺到屏幕底部，视觉上会有一种"还有东西被切掉了"的错觉 ——
            // 用户会下意识地再滑一下，发现到底了，体验上是个小挫败。
            //
            // 留 2/8 屏高（约 190dp）之后，页面明确地"收尾"了：
            // 你能看到最后一项下面还有干净的空间，就知道到头了。
            //
            // 用屏幕高度而不是固定 dp：小屏上 190dp 会显得空太多，
            // 大屏上又不够，按比例才在各种设备上观感一致。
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
            // ★ 修：Title 只有 maxLines=1 没有 overflow。
            // 没有 overflow 时 Compose 的默认是 TextOverflow.Clip ——
            // 超出的字被**硬切**在半空中（"ネコぱら Vol.4" 显示成 "ネコぱら Vol."），
            // 看起来像渲染错误而不是省略。加 Ellipsis 变成 "…" 才是正常观感。
            // 这两个字段来源：title 是用户名/游戏名，subtitle 里有
            // 「萌汁 12345 · 今日已签到」这类拼接串，都会超长。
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
 * 「我的」页面底部的留白高度 = 屏幕高度的 2/8。
 *
 * ## 为什么用比例而不是固定 dp
 * 这是个"内容很少"的设置页。固定 190dp 在小屏（5.5 寸）上会空掉近三分之一，
 * 看着像个 bug；在大屏（6.8 寸）上又不足以形成"结束感"。
 *
 * 按屏幕高度取比例，在任何设备上都是"大约五分之一屏"的观感 —— 一致。
 *
 * ## 为什么是 2/8 而不是 1/8
 * 1/8 约 95dp，只够让最后一项离屏幕底边远一点，
 * 但仍然会让人觉得"页面没结束"。2/8 才能真正形成收尾。
 */
@Composable
private fun profileBottomBlank(): androidx.compose.ui.unit.Dp {
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    return (screenHeight.dp * 0.25f).coerceIn(120.dp, 260.dp)
}