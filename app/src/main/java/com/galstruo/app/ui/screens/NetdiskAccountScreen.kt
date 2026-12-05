package com.galstruo.app.ui.screens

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.ui.components.GroupedSection
import com.galstruo.app.ui.components.contentBottomInset
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.contentWidthLimit
import com.galstruo.app.ui.kit.responsiveHorizontalPadding
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Radius
import com.galstruo.app.ui.theme.Sp

/**
 * 网盘账号 —— **独立页面**。
 *
 * ## 为什么有这一页
 * 原来「我的 › 账号与同步 › 网盘账号」点下去是 `onOpenThemeSettings()`，
 * 落进设置页的「账号与服务 › 网盘登录」。现在一个入口 = 一个页面。
 *
 * ## 这一页只做两件事
 * 1. 告诉你**谁登了、谁没登**（未登录的还写清为什么需要登）
 * 2. 给每个网盘一个「登录 / 重新登录 / 退出」
 *
 * 不做解析服务地址、NextMoe 密钥那些 —— 那些是**配置**不是**账号**，
 * 留在设置页的「外部服务」里。一页只回答一个问题。
 */
@Composable
fun NetdiskAccountScreen(
    onBack: () -> Unit,
    onOpenNetdiskLogin: (String) -> Unit,
) {
    val hPad = responsiveHorizontalPadding()
    val loginVersion by NetdiskLogin.version.collectAsStateWithLifecycle()
    val loggedCount = remember(loginVersion) { NetdiskLogin.loggedInPans().size }
    val total = NetdiskLogin.Pan.entries.size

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
                ScrollTitle(
                    title = "网盘账号",
                    subtitle = "已登录 $loggedCount / $total 家",
                    onBack = onBack,
                )
            }
            item(key = "pans") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad)
                ) {
                    GroupedSection(title = "登录状态") {
                        NetdiskAccountList(
                            loginVersion = loginVersion,
                            onOpenNetdiskLogin = onOpenNetdiskLogin,
                        )
                    }
                }
            }
            item(key = "note") {
                Text(
                    "夸克 / UC / 天翼 / 百度 / 迅雷 把下载链接放在登录之后，所以要登录一次。" +
                        "123 / 阿里 / 蓝奏 不需要登录。\n\n" +
                        "登录页是各家官网，账号密码只在官网页面输入。" +
                        "我们只保存登录后的 Cookie，用 Android Keystore 加密存在本机，" +
                        "不上传任何服务器。登录一次后全应用复用。",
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
 * 网盘登录状态列表（设置页与独立页共用）。
 *
 * ## 参数为什么是 loginVersion 而不是自己在内部 collect
 * 设置页与独立页各自已经 collect 了一份 `NetdiskLogin.version`
 * （设置页那份还要给别的区块用），这里再收一次会多一层订阅。
 * 把版本号传进来，`remember(loginVersion)` 就能在同一次重组里刷新 —— 简单且够用。
 *
 * ## 按钮布局的边界
 * 已登录时一行有「退出」+「重新登录」两个 TextButton（约 148dp），
 * 左侧 `Column(weight(1f))` 拿剩余宽度；网盘名都很短，不会挤爆。
 * 未登录时只有一个「登录」，更宽松。`pan.why` 未登录时可能较长，
 * 但它在自己 Column 里换行，行高会涨而按钮 CenterVertically 居中，不会被裁 ——
 * 所以这里只补 `softWrap = false` 防按钮文字被压成竖排。
 */
@Composable
fun NetdiskAccountList(
    loginVersion: Int,
    onOpenNetdiskLogin: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        NetdiskLogin.Pan.entries.forEachIndexed { index, pan ->
            val logged = remember(loginVersion) { NetdiskLogin.isLoggedIn(pan) }
            if (index > 0) {
                Spacer(Modifier.height(Sp.base))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(Sp.hairline)
                        .background(
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                )
                Spacer(Modifier.height(Sp.base))
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Sp.snug),
                    ) {
                        Text(
                            pan.label,
                            style = AppText.rowTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (logged) {
                            Box(
                                Modifier
                                    .clip(Radius.continuous(Radius.badge))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = Sp.snug, vertical = Sp.micro),
                            ) {
                                Text(
                                    "已登录",
                                    style = AppText.badge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                    if (!logged) {
                        Spacer(Modifier.height(Sp.micro))
                        Text(
                            pan.why,
                            style = AppText.meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(Sp.base))
                if (logged) {
                    TextButton(onClick = { NetdiskLogin.logout(pan) }) {
                        Text("退出", style = AppText.chip, maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = { onOpenNetdiskLogin(pan.panKey) }) {
                    Text(
                        if (logged) "重新登录" else "登录",
                        style = AppText.chip,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
