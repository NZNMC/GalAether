package com.galstruo.app.ui.screens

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import com.galstruo.app.ui.components.ActionPill
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.UiSettings
import com.galstruo.app.data.sync.WebDavSync
import com.galstruo.app.ui.components.GroupedSection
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

/**
 * WebDAV 同步 —— **独立页面**。
 *
 * ## 为什么有这一页
 * 原来「我的 › 账号与同步 › WebDAV」点下去是 `onOpenThemeSettings()`，
 * 落进设置页再自己往下滚。现在一个入口 = 一个页面。
 *
 * ## 和设置页的关系
 * 页面里的字段与开关由 [WebdavSyncBlock] 渲染，设置页的「云同步」区块
 * 调用的是**同一个函数** —— 输入框状态（地址/账号/密码/测试中）都在
 * 那个块内部，两处各自独立持有自己的一份编辑态，但**校验、保存、
 * 测试连接的逻辑只有一份**，所以不会出现「设置页能存、独立页存不上」。
 */
@Composable
fun WebdavSyncScreen(
    settings: SettingsStore,
    uiSettings: UiSettings,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val hPad = responsiveHorizontalPadding()

    Box(Modifier.fillMaxSize().background(pageBackground)) {
        LazyColumn(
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
                ScrollTitle(title = "WebDAV 同步", onBack = onBack)
            }
            item(key = "webdav") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                ) {
                    GroupedSection(title = "服务器与账号") {
                        WebdavSyncBlock(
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
                    "密码只存本机，不上云、不写进备份文件。坚果云请用「应用密码」而不是登录密码 —— " +
                        "登录密码走 WebDAV 会被拒。",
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
 * WebDAV 开关 + 服务器地址 / 账号 / 密码 + 测试连接。
 *
 * ## 为什么输入框用 rememberSaveable 而不是 `remember(uiSettings.x)`
 * 设置页当年踩过这个坑并留下了注释：`remember(uiSettings.proxyHost)` 的 key
 * 是 DataStore 里的值，而输入框 `onValueChange` 又立刻写 DataStore →
 * 写回 → key 变化 → **用新值重新初始化**，形成「打字 → 外部变化 → 重置编辑态」
 * 的回路。慢设备上表现为光标跳动、输入丢字。
 *
 * 这里沿用设置页的做法：本地状态主导，边输边存。
 *
 * @param scope 协程作用域，由调用方提供
 */
@Composable
fun WebdavSyncBlock(
    settings: SettingsStore,
    uiSettings: UiSettings,
    scope: CoroutineScope,
) = com.galstruo.app.ui.SizedPart("同步设置") {
    val context = LocalContext.current
    var webdavUrl by rememberSaveable { mutableStateOf(uiSettings.webdavUrl) }
    var webdavUser by rememberSaveable { mutableStateOf(uiSettings.webdavUser) }
    var webdavPassword by rememberSaveable { mutableStateOf(uiSettings.webdavPassword) }
    var testing by remember { mutableStateOf(false) }

    fun saveFields() {
        scope.launch {
            settings.setWebdav(
                uiSettings.webdavEnabled,
                webdavUrl.trim(),
                webdavUser.trim(),
                webdavPassword,
            )
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "WebDAV 同步",
                    style = AppText.rowTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Sp.micro))
                Text(
                    "通用网盘协议（坚果云等），备份存到自己的网盘",
                    style = AppText.meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Sp.base))
            Switch(
                checked = uiSettings.webdavEnabled,
                onCheckedChange = {
                    scope.launch {
                        settings.setWebdav(
                            it,
                            webdavUrl.trim(),
                            webdavUser.trim(),
                            webdavPassword,
                        )
                    }
                },
            )
        }

        if (uiSettings.webdavEnabled) {
            Spacer(Modifier.height(Sp.item))
            OutlinedTextField(
                value = webdavUrl,
                onValueChange = { webdavUrl = it; saveFields() },
                label = { Text("服务器地址") },
                placeholder = { Text("https://dav.jianguoyun.com/dav/") },
                supportingText = {
                    Text(
                        "坚果云填这个地址；其他网盘填它的 WebDAV 入口",
                        style = AppText.metaTiny,
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Sp.base))
            OutlinedTextField(
                value = webdavUser,
                onValueChange = { webdavUser = it; saveFields() },
                label = { Text("账号") },
                placeholder = { Text("坚果云注册邮箱") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Sp.base))
            OutlinedTextField(
                value = webdavPassword,
                onValueChange = { webdavPassword = it; saveFields() },
                label = { Text("密码") },
                placeholder = { Text("坚果云「应用密码」，不是登录密码") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Sp.tight))
            // 按钮右对齐会随字体放大档溢出窄屏（设置页的注释记过这笔账），
            // 这里用左对齐 + 横滑兜底，语义仍然是「设置项 → 动作」。
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Sp.tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionPill(
                    onClick = {
                        if (testing) return@ActionPill
                        testing = true
                        scope.launch {
                            saveFields()
                            val result = WebDavSync.test(
                                webdavUrl.trim(), webdavUser.trim(), webdavPassword,
                            )
                            Toast.makeText(context, result, Toast.LENGTH_LONG).show()
                            testing = false
                        }
                    },
                    enabled = webdavUrl.isNotBlank() && webdavUser.isNotBlank() && !testing,
                ) {
                    Text(
                        if (testing) "测试中…" else "测试连接",
                        style = AppText.chip,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        } else {
            Spacer(Modifier.height(Sp.tight))
            Text(
                "开启后填三样：服务器地址、账号、应用密码。保存是边输边存的，不用按「保存」。",
                style = AppText.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
