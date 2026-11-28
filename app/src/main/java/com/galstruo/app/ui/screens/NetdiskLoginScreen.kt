package com.galstruo.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.ui.components.pageBackground
import com.galstruo.app.ui.kit.ScrollTitle
import com.galstruo.app.ui.kit.scrollTitleTopPadding
import com.galstruo.app.ui.kit.springClickable
import com.galstruo.app.ui.theme.AppText
import com.galstruo.app.ui.theme.Sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 网盘登录页。
 *
 * ## 为什么用 WebView 而不是账号密码表单
 *
 * 接口文档 §0 说得很直接：
 * > **登录态只能两种来源**：用户自己登录（WebView 抓 Cookie），或后台养账号池。
 *
 * 这个 App 是个人自用、无服务端，所以只有第一种。
 *
 * 而且要"用鲲galgame那种方式" —— 鲲galgame 的登录就是这样：
 * App 内嵌浏览器打开官网，用户像平时一样登录，登录成功后从
 * `CookieManager` 读出会话 Cookie 存起来。**不接触密码**。
 *
 * 这样做好处很实在：
 * - 不用处理各家五花八门的登录流程（扫码、短信、第三方）
 * - 用户看到的就是他熟悉的官方登录页，不会怀疑
 * - 密码永远不进我们的代码，只在官方页面的输入框里
 *
 * ## 一个必须说清楚的边界
 * 我们只保存 Cookie，**不上传任何地方**。文档 §7.5 明确要求
 * "不要上传 Cookie 到任何服务器（否则就是 H 方案的风险）"。
 * 这里存进 Android Keystore 加密的本地存储，连 App 自己重启后
 * 都要通过 Keystore 才能解密。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NetdiskLoginScreen(
    panKey: String,
    onBack: () -> Unit,
) {
    val pan = remember(panKey) {
        NetdiskLogin.Pan.entries.firstOrNull { it.panKey == panKey }
            ?: NetdiskLogin.Pan.QUARK
    }

    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loggedIn by remember { mutableStateOf(NetdiskLogin.isLoggedIn(pan)) }
    var hint by remember { mutableStateOf("在下面登录，登录成功后会自动保存") }

    /**
     * 抓 Cookie 并判断是否已登录。
     *
     * 为什么要反复试：用户登录是个多步过程（输账号 → 密码 → 可能还要
     * 短信/扫码），中间每一次页面跳转都可能"Cookie 里已经有东西了
     * 但还不完整"。所以每次页面加载完都试一次，直到必需 Cookie 出现。
     */
    fun tryCapture(wv: WebView) {
        val raw = runCatching {
            CookieManager.getInstance().getCookie(pan.cookieDomain)
        }.getOrNull().orEmpty()

        if (raw.isBlank()) return

        val ok = NetdiskLogin.saveFromWebView(pan, raw)
        if (ok && !loggedIn) {
            loggedIn = true
            hint = "已登录，可以返回了"
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageBackground)
    ) {
        Column(Modifier.fillMaxSize()) {
            // ---- 标题 ----
            ScrollTitle(
                title = "登录${pan.label}",
                subtitle = if (loggedIn) "已登录" else pan.why,
                onBack = onBack,
                actions = {
                    // 重新加载：登录页卡住时能用
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .springClickable(pressScale = 0.88f) {
                                webView?.reload()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "重新加载",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
                modifier = Modifier.padding(top = scrollTitleTopPadding()),
            )

            // ---- 状态条 ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Sp.wide, vertical = Sp.snug),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Sp.snug),
            ) {
                if (loggedIn) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                } else if (loading) {
                    CircularProgressIndicator(
                        Modifier.size(14.dp),
                        strokeWidth = 1.8.dp,
                    )
                }
                Text(
                    hint,
                    style = AppText.metaTiny,
                    color = if (loggedIn) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ---- WebView ----
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webView = this
                        // 登录页需要 JS
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        // 用正常浏览器 UA：有些网盘会拦"非官方客户端"，
                        // 伪装成普通 Chrome 最安全
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

                        // 允许多窗口（有些登录会弹新窗口）
                        settings.setSupportMultipleWindows(false)
                        settings.javaScriptCanOpenWindowsAutomatically = true

                        CookieManager.getInstance().apply {
                            setAcceptCookie(true)
                        }
                        // 第三方登录（QQ / 微信 / 支付宝）需要这个。
                        // 不能写在 CookieManager 的 apply 里 —— 它的接收者是
                        // CookieManager，不是 WebView，`this` 会是错的。
                        CookieManager.getInstance()
                            .setAcceptThirdPartyCookies(this, true)

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(
                                v: WebView?,
                                url: String?,
                                favicon: Bitmap?,
                            ) {
                                loading = true
                            }

                            override fun onPageFinished(v: WebView?, url: String?) {
                                loading = false
                                if (v != null) {
                                    // 页面加载完就试抓一次
                                    tryCapture(v)
                                    // Cookie 可能是异步写入的，稍等再试一次
                                    v.postDelayed({
                                        runCatching { tryCapture(v) }
                                    }, 900)
                                }
                            }
                        }

                        loadUrl(pan.loginUrl)
                    }
                },
                update = { /* WebView 状态自己管，不需要重组更新 */ },
            )

            // ---- 底部确认栏（登录成功后出现）----
            if (loggedIn) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Sp.wide, vertical = Sp.item)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .springClickable(pressScale = 0.95f, onClick = onBack)
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "完成",
                        style = AppText.button,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }

    // WebView 必须显式销毁 —— 只靠 GC 会泄漏底层 Chromium 渲染进程
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView?.apply {
                    stopLoading()
                    loadUrl("about:blank")
                    destroy()
                }
                CookieManager.getInstance().flush()
            }
            webView = null
        }
    }

    // 兜底轮询：有些网盘的登录完成不发生页面跳转（比如弹窗里点一下），
    // 只靠 onPageFinished 抓不到。每 1.5 秒试一次，直到成功或页面离开。
    LaunchedEffect(pan, loggedIn) {
        if (loggedIn) return@LaunchedEffect
        repeat(120) {   // 最多轮询 3 分钟
            delay(1500)
            val wv = webView ?: return@LaunchedEffect
            if (NetdiskLogin.isLoggedIn(pan)) {
                loggedIn = true
                hint = "已登录，可以返回了"
                return@LaunchedEffect
            }
            tryCapture(wv)
        }
    }
}
