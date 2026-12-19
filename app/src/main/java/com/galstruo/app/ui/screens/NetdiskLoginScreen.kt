package com.galstruo.app.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

    // 浏览器退路需要 startActivity
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loggedIn by remember { mutableStateOf(NetdiskLogin.isLoggedIn(pan)) }
    var hint by remember { mutableStateOf("在下面登录，登录成功后会自动保存") }
    // WebView 初始化 / 加载失败的原因。非空时显示说明而不是白屏或闪退。
    var webViewError by remember { mutableStateOf<String?>(null) }

    /**
     * 抓 Cookie 并判断是否已登录。
     *
     * 为什么要反复试：用户登录是个多步过程（输账号 → 密码 → 可能还要
     * 短信/扫码），中间每一次页面跳转都可能"Cookie 里已经有东西了
     * 但还不完整"。所以每次页面加载完都试一次，直到必需 Cookie 出现。
     */
    fun tryCapture(wv: WebView) {
        // ============================================================
        // ★ 光鸭走另一条路：token 在 localStorage，不在 Cookie 里
        // ============================================================
        //
        // 其他网盘（夸克/百度/天翼/迅雷/UC）的登录态是 Cookie，
        // CookieManager.getCookie() 就能读到。
        //
        // 光鸭不是。它把 access_token 存在浏览器的 localStorage：
        //   localStorage["credentials_<userId>"] = '{"access_token":"..."}'
        // localStorage **不参与 HTTP 请求**，CookieManager 读不到。
        //
        // 所以这里注入一段 JS 去捞。注入的脚本只读、不写、不发网络请求，
        // 拿到的 token 交给 GuangyaTokenVault 加密保存。
        if (pan.panKey == "gyp") {
            val js = """
                (function(){
                  try {
                    for (var i = 0; i < localStorage.length; i++) {
                      var k = localStorage.key(i);
                      if (k && k.indexOf('credentials_') === 0) {
                        var raw = localStorage.getItem(k);
                        if (!raw) continue;
                        var o = JSON.parse(raw);
                        if (o && o.access_token) return o.access_token;
                        if (o && o.accessToken) return o.accessToken;
                      }
                    }
                    // 有些版本把 token 放在别的键里，兜一圈
                    var alt = localStorage.getItem('access_token')
                           || localStorage.getItem('token');
                    if (alt) return alt;
                  } catch (e) { return ''; }
                  return '';
                })();
            """.trimIndent()

            wv.evaluateJavascript(js) { result ->
                val token = com.galstruo.app.data.netdisk.GuangyaTokenVault
                    .extractFromLocalStorageDump(result)
                if (!token.isNullOrBlank()) {
                    com.galstruo.app.data.netdisk.GuangyaTokenVault.save(token)
                    if (!loggedIn) {
                        loggedIn = true
                        hint = "已读取光鸭登录信息，可以返回了"
                    }
                }
            }
            return
        }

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
        var hideHeader by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(top = scrollTitleTopPadding())) {
            if (!hideHeader) ScrollTitle(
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
                    // ============================================================
                    // ★ WebView 创建必须包 runCatching（用户报的退出应用问题）
                    // ============================================================
                    //
                    // 用户报：
                    // > 我的页面点击网盘登录依旧会退出应用 不会在应用里完成登录抓取token
                    //
                    // 这个页面和鲲galgame 登录页是同一个毛病：`WebView(ctx)` 裸调用。
                    // WebView 在以下情况会**同步抛异常**，直接崩到 Activity 层，
                    // 用户看到的就是"点了就退出"：
                    //  1. Android System WebView 提供者被停用 / 精简 ROM 缺失
                    //  2. WebView 数据目录损坏（多次强杀后常见）
                    //  3. 系统 WebView 版本过旧，拒绝创建
                    //
                    // 包一层后：失败时把原因写进 webViewError 状态，
                    // 界面显示说明 + 退路，而不是闪退。
                    val created = runCatching {
                        WebView(ctx).apply {
                            setOnScrollChangeListener { _, _, y, _, _ -> hideHeader = y > 64 * resources.displayMetrics.density }
                            webView = this
                            // 登录页需要 JS
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            // ============================================================
                            // ★ UA 按站点选择 + viewport 补全
                            // ============================================================
                            //
                            // 用户报：
                            // > 百度网盘 天翼云盘的登录界面手机访问布局有问题 无法正常登录
                            // > 而且天翼云盘的那个好像不是登录页面
                            //
                            // 上一轮我把 **所有** 网盘的 UA 统一改成桌面版，
                            // 解决了夸克/UC 被跳引流页的问题，但坑了百度/天翼：
                            //
                            // **问题 1：桌面布局在手机上点不准**
                            // 桌面 UA 下百度给的是宽屏三栏网盘页、天翼给的是桌面表单，
                            // 它们靠 `<meta name="viewport">` 声明宽度，
                            // 而天翼那个 `len=132` 的页面**没有 viewport meta**。
                            //
                            // WebView 的 `useWideViewPort = false`（默认）会让
                            // 无 viewport 的页面按 **980px 虚拟宽度**渲染再缩小 ——
                            // 在手机上就是一个"整张桌面页面塞进小屏"，输入框小到点不住。
                            //
                            // **问题 2：天翼"好像不是登录页面"**
                            // `cloud.189.cn/web/login.html` 在桌面 UA 下是桌面表单，
                            // 移动 UA 才给移动版登录界面。
                            //
                            // ## 现在的做法
                            // 1. UA 按 [NetdiskLogin.Pan.preferDesktopUa] 逐站点决定
                            // 2. 补全 viewport 相关设置，让两种 UA 都能正常显示
                            settings.userAgentString = if (pan.preferDesktopUa) {
                                // 夸克 / UC / 迅雷：必须桌面 UA，否则被跳去引流页
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                    "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                    "Chrome/134.0.0.0 Safari/537.36"
                            } else {
                                // 百度 / 天翼：移动 UA 才拿到移动版登录页
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) " +
                                    "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                    "Chrome/134.0.0.0 Mobile Safari/537.36"
                            }

                            // ---- viewport / 缩放 ----
                            //
                            // `useWideViewPort = true` + `loadWithOverviewMode = true`：
                            // 有 viewport meta 的页面按声明的宽度渲染（手机上正常）；
                            // 没有 viewport meta 的页面（如天翼桌面表单）才会退化成
                            // "先按 980px 排，再整体缩到屏幕宽" —— 至少内容完整可见，
                            // 而不是溢出屏幕。
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            // 允许双指缩放：万一某个页面还是挤，用户能自己放大点
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            // 但不要显示那个丑陋的 +/- 缩放按钮浮层
                            settings.displayZoomControls = false
                            // 文本自动换行比例：100 = 不额外放大（避免布局被撑破）
                            settings.textZoom = 100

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

                            // ★ webChromeClient 必须设置。网盘登录页普遍用
                            //   JS 弹窗（"请确认登录"之类），没有 ChromeClient
                            //   这些弹窗会被静默吞掉 → 表现为"点了没反应"。
                            webChromeClient = android.webkit.WebChromeClient()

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

                                override fun onReceivedError(
                                    v: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    error: android.webkit.WebResourceError?,
                                ) {
                                    // 主框架失败要告诉用户，不能白屏干等
                                    if (request?.isForMainFrame == true) {
                                        loading = false
                                        webViewError =
                                            "登录页加载失败：${error?.description ?: "网络异常"}"
                                    }
                                }
                            }

                            loadUrl(pan.loginUrl)
                        }
                    }.getOrElse { e ->
                        webViewError = e.message ?: "WebView 无法初始化"
                        null
                    }
                    // AndroidView 的 factory 返回 null 会崩，给个透明占位
                    created ?: android.view.View(ctx).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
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

    // ============================================================
    // WebView 打不开时的错误界面（不闪退）
    // ============================================================
    //
    // 用户报「我的页面点击网盘登录依旧会退出应用」。WebView 创建失败
    // 已被 runCatching 拦住，走到这里来显示原因 + 退路。
    //
    // 退路：用系统浏览器打开同一个登录页。Cookie 由浏览器持有，
    // 本 App 抓不到 —— 但至少能让用户确认账号可用，也能复制粘贴
    // 自己想要的内容。更重要的是**不闪退**。
    webViewError?.let { err ->
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.padding(horizontal = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "登录页打不开",
                    style = AppText.section,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    err,
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "常见原因：系统的「Android System WebView」被停用或需要更新。\n" +
                        "设置 → 应用 → Android System WebView → 启用/更新后重试。",
                    style = AppText.metaTiny,
                    color = MaterialTheme.colorScheme.outline,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                // 退路：先用系统浏览器把账号登好
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(pan.loginUrl),
                                    )
                                )
                            }
                        }
                        .padding(horizontal = 22.dp, vertical = 11.dp),
                ) {
                    Text(
                        "用浏览器打开",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                Spacer(Modifier.height(Sp.item))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onBack() }
                        .padding(horizontal = 22.dp, vertical = 11.dp),
                ) {
                    Text(
                        "返回",
                        style = AppText.meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
