package com.galstruo.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.galstruo.app.ui.components.ActionPill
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.sync.GitHubSync
import com.galstruo.app.data.sync.SyncManager
import com.galstruo.app.ui.components.GroupedSection
import com.galstruo.app.ui.components.PlayLoadingIndicator
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.contentWidthLimit
import com.galstruo.app.ui.kit.responsiveHorizontalPadding
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * GitHub 云同步 —— **独立页面**。
 *
 * ## 为什么有这一页
 * 用户原话：
 * > 我的页面点击分类账号与用户的任意一个按钮就直接跳设置里了，
 * > 不能一个按钮做一个独立页面吗
 *
 * 原来「我的 › 账号与同步 › GitHub」点下去是 `onOpenThemeSettings()`，
 * 落进 2200 行的设置页，然后还要自己往下滚到「云同步」——
 * 三个不同的按钮（GitHub / WebDAV / 网盘）落到同一个地方，这就是「乱」。
 *
 * 现在：一个按钮 → 一个页面，页面里只有这一件事。
 *
 * ## 与设置页的关系（重要）
 * 设置页的「云同步」区块**没有删掉**。它和这一页渲染的是
 * [GithubSyncBlock] / [SyncStatusBlock] **同一份实现** ——
 * 两处只有布局外壳不同，内容不漂移。
 */
@Composable
fun GithubSyncScreen(
    settings: SettingsStore,
    uiSettings: UiSettings,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hPad = responsiveHorizontalPadding()

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
            // 平板/大屏限宽 + 居中：手机上 contentWidthLimit() 无操作。
            modifier = Modifier
                .fillMaxSize()
                .contentWidthLimit()
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(
                top = scrollTitleTopPadding(),
                bottom = contentBottomInset(),
            ),
        ) {
            item(key = "title") {
                ScrollTitle(title = "GitHub 同步", onBack = onBack)
            }
            item(key = "github") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                ) {
                    GroupedSection(title = "GitHub 账号") {
                        GithubSyncBlock(
                            settings = settings,
                            uiSettings = uiSettings,
                            scope = scope,
                        )
                    }
                }
            }
            item(key = "status") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                        .padding(top = Sp.section)
                ) {
                    GroupedSection(title = "同步") {
                        SyncStatusBlock(scope = scope)
                    }
                }
            }
            item(key = "note") {
                Text(
                    "数据备份到你自己的 GitHub 私有 Gist，不经过任何第三方服务器。" +
                        "访问令牌只保存在本机，不写入任何备份文件。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad + Sp.base)
                        .padding(top = Sp.section),
                )
            }
        }
    }
}

/**
 * GitHub 登录态 + 自动同步开关（**设置页与独立页共用的唯一实现**）。
 *
 * ## 状态归这个块自己拥有
 * `showLogin` / `showLogout` 两个对话框开关放在这里，而不是让调用方
 * 用回调往上提。理由：一旦提到调用方，设置页和独立页就要各存一份
 * 「我要不要显示登录框」的状态、各写一遍两个对话框 —— 那正是
 * 「两套会漂移的实现」。状态跟着内容走，调用方只负责摆放位置。
 *
 * @param scope 协程作用域（由调用方提供，两个调用点各自持有自己的 composition 作用域）
 */
@Composable
fun GithubSyncBlock(
    settings: SettingsStore,
    uiSettings: UiSettings,
    scope: CoroutineScope,
) = com.galstruo.app.ui.SizedPart("同步设置") {
    val context = LocalContext.current
    var showLogin by remember { mutableStateOf(false) }
    var showLogout by remember { mutableStateOf(false) }
    val loggedIn = uiSettings.githubUser.isNotBlank()

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "GitHub 同步",
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Sp.micro))
                Text(
                    if (loggedIn) {
                        "已登录：${uiSettings.githubUser} · 备份在私有 Gist"
                    } else {
                        "登录 GitHub，数据自动备份到私有 Gist"
                    },
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Sp.base))
            if (loggedIn) {
                ActionPill(onClick = { showLogout = true }) {
                    Text("退出登录", style = AppText.chip, maxLines = 1, softWrap = false)
                }
            } else {
                ActionPill(onClick = { showLogin = true }) {
                    Text("登录", style = AppText.chip, maxLines = 1, softWrap = false)
                }
            }
        }

        if (loggedIn) {
            Spacer(Modifier.height(Sp.item))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "自动同步 GitHub",
                        style = AppText.rowTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(Sp.micro))
                    Text(
                        "数据变化后自动上传到云端",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(Sp.base))
                Switch(
                    checked = uiSettings.githubSyncEnabled,
                    onCheckedChange = { scope.launch { settings.setGithubSyncEnabled(it) } },
                )
            }
        }
    }

    if (showLogin) {
        GithubLoginDialog(
            onDismiss = { showLogin = false },
            settings = settings,
        )
    }
    if (showLogout) {
        AlertDialog(
            onDismissRequest = { showLogout = false },
            title = { Text("退出 GitHub 登录") },
            text = { Text("退出后不再自动同步到 GitHub，云端备份保留，重新登录即可找回。") },
            confirmButton = {
                TextButton(onClick = {
                    showLogout = false
                    scope.launch {
                        settings.clearGithubAuth()
                        Toast.makeText(context, "已退出 GitHub 登录", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("退出", style = AppText.chip) }
            },
            dismissButton = {
                TextButton(onClick = { showLogout = false }) { Text("取消", style = AppText.chip) }
            },
        )
    }
}

/**
 * 同步状态 + 手动同步动作（设置页与独立页共用）。
 *
 * 两条动作分开摆：
 * - 「立即同步」推本机数据上去
 * - 「从云端恢复」是**破坏性**动作（会覆盖本机设置项），所以带二次确认
 *
 * 状态文字 `maxLines = 2 + Ellipsis`：它最长的形态是
 * 「上次同步 14:32 · 成功推送 12 项 / 拉取 3 项」，不封顶会在窄屏折成三四行，
 * 把两个按钮挤成漂在中间（设置页当年踩过这个坑）。
 */
@Composable
fun SyncStatusBlock(scope: CoroutineScope) {
    val context = LocalContext.current
    val syncStatus by SyncManager.status.collectAsStateWithLifecycle()
    var pullConfirm by remember { mutableStateOf(false) }

    val syncStatusText = when {
        syncStatus.syncing -> "正在与云端同步…"
        syncStatus.lastMessage.isNotBlank() -> {
            val t = SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(Date(syncStatus.lastSyncAt))
            "上次同步 $t · ${syncStatus.lastMessage}"
        }
        else -> "登录 GitHub 或配置 WebDAV 后自动同步"
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "同步状态",
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Sp.micro))
                Text(
                    syncStatusText,
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Sp.base))
            ActionPill(
                onClick = {
                    scope.launch {
                        Toast.makeText(context, SyncManager.syncNow(), Toast.LENGTH_LONG).show()
                    }
                },
                enabled = !syncStatus.syncing,
            ) {
                Text(
                    if (syncStatus.syncing) "同步中…" else "立即同步",
                    style = AppText.chip,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Spacer(Modifier.height(Sp.tight))
        // 「从云端恢复」单独一行：它是破坏性动作，不该和「立即同步」
        // 挤在同一排让人误点，也避免两个按钮在窄屏上被压成竖排。
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionPill(
                onClick = { pullConfirm = true },
                enabled = !syncStatus.syncing,
            ) {
                Text("从云端恢复", style = AppText.chip, maxLines = 1, softWrap = false)
            }
        }
    }

    if (pullConfirm) {
        AlertDialog(
            onDismissRequest = { pullConfirm = false },
            title = { Text("用云端数据恢复本机？") },
            text = {
                Text(
                    "云端的收藏、历史、游戏库（状态/评分/时长/备注）、附属资源与设置会合并回本机。\n\n" +
                        "合并规则：同一条记录以更新的一方为准，本机独有的条目会保留，时长取较大值。" +
                        "但**设置项（主题、字号、剧透闸门、首页区块等）会被云端值覆盖**。\n\n" +
                        "建议先点「立即同步」把本机数据推上去，再做恢复。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pullConfirm = false
                    scope.launch {
                        Toast.makeText(context, SyncManager.pullNow(), Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text("确认恢复", style = AppText.chip, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pullConfirm = false }) {
                    Text("取消", style = AppText.chip)
                }
            },
        )
    }
}

/**
 * GitHub 设备码登录弹窗。
 *
 * 流程：向 GitHub 申请配对码 → 用户在浏览器输入配对码授权 →
 * 应用轮询拿到令牌后自动登录，并立即与云端同步一次。
 *
 * 从设置页搬到本文件（两处共用），逻辑一字未改。
 */
@Composable
private fun GithubLoginDialog(onDismiss: () -> Unit, settings: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var flow by remember { mutableStateOf<GitHubSync.DeviceFlow?>(null) }
    var error by remember { mutableStateOf("") }

    // 第一步：申请设备码
    LaunchedEffect(Unit) {
        try {
            flow = GitHubSync.requestDeviceCode()
        } catch (e: Exception) {
            error = "申请配对码失败：${e.message}"
        }
    }
    // 第二步：轮询等待授权；拿到令牌后保存、登录成功
    LaunchedEffect(flow) {
        val f = flow ?: return@LaunchedEffect
        if (error.isNotBlank()) return@LaunchedEffect
        try {
            val token = GitHubSync.pollAccessToken(f)
            val user = GitHubSync.getUser(token)
            settings.setGithubAuth(token, user.login, user.avatarUrl)
            Toast.makeText(context, "GitHub 登录成功：${user.login}", Toast.LENGTH_SHORT).show()
            scope.launch {
                // 登录后立刻同步一次：老设备会创建云端备份，新设备会直接恢复数据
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
                        Text(error, style = AppText.body, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(Sp.item))
                        TextButton(onClick = {
                            error = ""
                            scope.launch {
                                try {
                                    flow = GitHubSync.requestDeviceCode()
                                } catch (e: Exception) {
                                    error = "申请配对码失败：${e.message}"
                                }
                            }
                        }) { Text("重试", style = AppText.chip) }
                    }

                    f == null -> {
                        PlayLoadingIndicator()
                        Spacer(Modifier.height(Sp.item))
                        Text("正在向 GitHub 申请配对码…", style = AppText.body)
                    }

                    else -> {
                        Text(
                            "在浏览器打开下面的网址，输入配对码并同意授权：",
                            style = AppText.body,
                        )
                        Spacer(Modifier.height(Sp.gutter))
                        Text(
                            f.userCode,
                            // 设备码是用户要照着抄的：用 statNumber（等宽数字 + Medium），
                            // 不用 Bold —— 本 App 的字体族没有真 Bold，会被映射成 Medium
                            style = AppText.statNumber,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(Sp.gutter))
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(f.verificationUri)),
                            )
                        }) { Text("打开 GitHub 授权网页", style = AppText.chip) }
                        Spacer(Modifier.height(Sp.base))
                        Text(
                            "完成后回到本应用，会自动完成登录。\n配对码 ${f.expiresInSec / 60} 分钟内有效。",
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", style = AppText.chip) }
        },
    )
}
