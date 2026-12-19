package com.galstruo.app.data.searchgal

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.galstruo.app.data.archive.ArchiveNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * 通用资源站详情页提取器 —— 用**隐藏 WebView** 渲染 SPA，再从渲染后的 DOM 里捞下载链接。
 *
 * ## 为什么必须是这个方案（问题 5 的真实结论）
 *
 * 用户的需求：
 * > 我说的网盘应用内解析指的是 searchgal 的那二十多个盘（各种自建站）
 * > 我需要让这些盘全能在应用内解析
 *
 * 我原本以为是"给夸克/百度那些主流网盘加登录页"，用户澄清之后重新排查，
 * 实测（2026-12，对 SearchGal 聚合结果里出现的**全部 16 个 host** 逐个抓静态 HTML）：
 *
 * ```
 * catcat.cloud        → 直链文件（目录列表形态）
 * www.nullcloud.top   → 直链文件（目录列表形态）
 * www.shinnku.com     → 直链文件（目录列表形态）
 * ─────────────────────────────────────────────
 * nysoure.com         → 403（要 UA/Referer）
 * www.fufugal.com     → TLS 握手失败（要特定 TLS 指纹）
 * game.sakugal.one    → SPA，静态 HTML 里 0 个下载链接
 * www.galzy.moe       → SPA，只有"下载"按钮文字
 * playzip.com         → SPA，0 个 API 引用（全在 bundle 里）
 * inarigal.com        → Nuxt SPA，61 个 api.*.js 引用
 * gallibrary.pw       → SPA
 * www.nyantaku.com    → SPA
 * www.ttloli.com      → 258 字节壳页
 * xxacg.net           → SPA（有 ld+json，但没有下载链接）
 * www.chgal.com       → SPA，0 个外链
 * www.sayafx.vip      → SPA（有 .7z 字样但不在 href 里）
 * www.kungal.com      → 已有专用解析器（KungalApi）
 * ```
 *
 * 结论：**13 个站全部拿不到静态链接**。它们各自是独立的 SPA，
 * 下载链接由 JS 在运行时注入，有的还要过广告倒计时、点"展开"、过验证码。
 *
 * ## 为什么不能逐站写解析器
 * 1. **站点数量 × 改版频率**：13 个站，每个都是不同技术栈（Nuxt / 自研 / WordPress）。
 *    每个站要逆向它的 API 或 DOM 结构，写完 13 个之后，任何一个站改版就静默失效。
 * 2. **失效是无感的**：解析器返回空列表时用户只看到"没有资源"，
 *    他不知道是站点改了还是这部作品真的没有。13 个站的失效会变成
 *    "这个功能时好时坏"，比一直坏更让人困惑。
 * 3. **已经有现成的执行环境**：WebView 就是一个完整浏览器。
 *    与其猜站点怎么渲染，不如**让它自己渲染**，然后从结果里读。
 *
 * ## 这个方案怎么工作
 * ```
 * 隐藏 WebView.loadUrl(详情页)
 *   → 等 onPageFinished
 *   → 再等一段 settleMs（SPA 首屏渲染 + 懒加载链接）
 *   → evaluateJavascript 注入提取脚本
 *   → 脚本返回 JSON 数组：[{url, label, kind}]
 *   → destroy() 回收 WebView（必须，否则泄漏 Chromium 渲染进程）
 * ```
 *
 * ## 提取脚本的策略（三级，从准到宽）
 * 1. **已知网盘域名**：`pan.baidu.com` / `pan.quark.cn` / `alipan.com` /
 *    `123pan.com` / `lanzou*.com` / `guangyapan.com` / `cloud.189.cn` /
 *    `pan.xunlei.com` / `drive.uc.cn` / `mega.nz` / `1drv.ms` / `drive.google.com`
 *    —— 命中这些的直接认，它们一定是要的。
 * 2. **磁力 / ed2k**：`magnet:?xt=urn:btih:` / `ed2k://|file|`
 *    —— P2P 链接，同样可以直接交给下载器。
 * 3. **文件直链**：href 里以 `.7z` `.zip` `.rar` `.tar.gz` `.iso` 结尾的。
 *
 * 不按"按钮文字含下载"去猜 —— 那会命中导航栏、广告位、其它游戏的链接。
 *
 * ## 为什么要拦截资源加载
 * 详情页常带几十张图 + 广告 iframe。全放行的话：
 * - 慢（图片加载会拖到超时之后）
 * - 费流量
 * - 广告 iframe 可能劫持
 * 所以 [blockHeavyResources] 里把图片/字体/媒体**在请求阶段直接拒掉**，
 * 只放行文档、脚本、XHR。下载链接在 DOM 里，不依赖图片。
 */
object ResourcePageExtractor {

    /**
     * 一条从页面里提取出的下载线索。
     *
     * @param url 链接（网盘分享页 / 磁力 / 文件直链）
     * @param label 页面上这段链接旁边的文字，给用户看的
     * @param kind 分类，见 [Kind]
     */
    /**
     * 判断一个 SearchGal URL 本身是否已经是可下载文件直链。
     * UI 和下载动作必须共用这一判定；否则会出现“显示下载按钮，点击后
     * 却把 .7z 文件当成详情页再抓一次”的假成功。
     */
    fun isDirectUrl(url: String): Boolean {
        val last = runCatching { Uri.decode(Uri.parse(url).lastPathSegment.orEmpty()) }
            .getOrDefault(url.substringBefore('?').substringBefore('#'))
            .trim()
            .lowercase()
        return ArchiveNames.isArchive(last) ||
            listOf(".iso", ".exe", ".apk", ".xapk", ".msi").any(last::endsWith)
    }

    data class ExtractedLink(
        val url: String,
        val label: String,
        val kind: Kind,
    ) {
        enum class Kind(val display: String) {
            /** 主流网盘分享页 —— 交给 NetdiskResolver 解析 */
            NETDISK("网盘"),
            /** 磁力 / ed2k —— 交给下载器 */
            P2P("磁力"),
            /** .7z/.zip/.rar 等直链 —— 直接下载 */
            DIRECT("直链"),
            /** 其它外链（可能还要进下一页） */
            OTHER("链接"),
        }
    }

    /**
     * 已知网盘域名 → [ExtractedLink.Kind.NETDISK]
     *
     * 这些与 [com.galstruo.app.data.netdisk.NetdiskResolver.Pan.domains] 是
     * **两套不同的东西**，不要合并：
     * - `Pan.domains` 决定"我们有没有本地解析器"
     * - 这张表只决定"这条链接是不是网盘分享页"（用来分类和显示）
     *
     * 合并会让"没有本地解析器的网盘"被误标成"不能下载"，
     * 而实际上它可能可以交给用户手动处理。
     */
    /**
     * 已知网盘域名 —— 用来把页面里的链接分类成 [ExtractedLink.Kind.NETDISK]。
     *
     * ## ★ 唯一真相源：直接从 `NetdiskResolver.Pan` 派生，不手抄
     *
     * 上一版这里是**手写的一张字符串表**，只有 30 来个域名。
     * 我写了个测试去遍历 `NetdiskResolver.Pan.entries`（那是解析器认哪些网盘的
     * 唯一真相源），结果漏了 **27 个**：
     *
     * ```
     * 蓝奏云：lanzouy/b/e/f/g/j/o/v/c/d/h/k/l/m/n/q/r/s/t/u/a.com、lanzoui.cn、
     *         lanzn.com、lanzn.cn          ← 光蓝奏一家就 22 个变体
     * 123云盘：123912.com、123952.com
     * UC：uc.cn
     * NekoGal：nekogal.top
     * ```
     *
     * 蓝奏为什么这么多：它的域名被封得太频繁，运营方一直在换。
     * 而 `Pan.domains` 里**已经全收录了**（那是当初做解析器时逐个试出来的）。
     * 手抄一份就必然落后 —— 而且漏掉的表现是"页面里明明有一条我们完全能解析的
     * 蓝奏链接，却被归进 OTHER 排在候选末尾，或者根本没进候选"。
     *
     * ## 所以现在不抄了
     * 直接从枚举派生。加新网盘时只改 `NetdiskResolver.Pan` 一处，
     * 这里自动跟上 —— 和 `canResolve` 用的是同一个机制。
     *
     * 测试 `ResourcePageExtractorTest.Pan 枚举里每一个有域名的网盘提取器都认得`
     * 守着这条不变量：`Pan.entries` 里每一个有域名的枚举项，都必须能被这里识别。
     */
    private val NETDISK_HOSTS: List<String> = buildList {
        com.galstruo.app.data.netdisk.NetdiskResolver.Pan.entries.forEach { pan ->
            if (pan == com.galstruo.app.data.netdisk.NetdiskResolver.Pan.OTHER) return@forEach
            addAll(pan.domains)
        }
        // ---- 解析器**没有**登记、但页面里确实会出现的网盘 ----
        //
        // 这些加进来是为了"至少能显示成网盘"，让用户知道该去哪下载。
        // 它们没有本地解析器，所以 NetdiskResolver.resolve() 会失败 ——
        // 但那比"提取器认不出它、连候选都进不了"要好得多：
        // 前者用户能复制链接去浏览器，后者用户根本看不到这条。
        addAll(
            listOf(
                "115.com", "115cdn.com",
                "weiyun.com",
                "jianguoyun.com",
                "dropbox.com",
                "mega.co.nz",          // Pan 里只有 mega.nz
                "545c.com",            // 城通的镜像域
            )
        )
    }.distinct()

    /** 文件直链的扩展名（小写比较） */
    private val FILE_EXTS = listOf(
        ".7z", ".zip", ".rar", ".tar.gz", ".tgz", ".tar", ".iso", ".mdf",
        ".exe", ".apk", ".xp3", ".arc", ".pak",
    )

    /**
     * 从一个详情页里提取下载链接。
     *
     * @param context 用来创建 WebView。调用方应保证在主线程之外调用
     *   （内部会切主线程创建 WebView）
     * @param pageUrl 详情页 URL
     * @param timeoutMs 总超时。默认 22 秒 —— 实测 SPA 首屏 3~8 秒，
     *   慢站（inarigal 那种拉 61 个 chunk 的）要 12 秒以上。
     *   再长用户会觉得"点了没反应"，所以到点就返回已提取到的部分。
     * @param settleMs 页面加载完成后再等多久让 JS 把链接渲染出来。
     *   实测 1200ms 能覆盖绝大多数；纯静态的站 300ms 就够，
     *   但统一 1200 更省心（一次操作，用户体验优先）。
     * @return 提取到的链接（可能为空，不会抛异常 —— 解析失败不该让整页崩）
     */
    suspend fun extract(
        context: Context,
        pageUrl: String,
        timeoutMs: Long = 22_000L,
        settleMs: Long = 1_200L,
    ): List<ExtractedLink> = withContext(Dispatchers.Main) {
        if (pageUrl.isBlank()) return@withContext emptyList()

        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                // ---- 防重复 resume ----
                //
                // 三个触发点都可能到达：onPageFinished、超时、onReceivedError。
                // 没有这个标志时第二次 resume 会抛 IllegalStateException，
                // 而那会把整个解析流程炸掉（用户看到"解析失败"，
                // 但其实他已经拿到可用结果了）。
                val done = AtomicBoolean(false)

                var webView: WebView? = null

                fun finish(links: List<ExtractedLink>) {
                    if (!done.compareAndSet(false, true)) return
                    // WebView 必须显式 destroy + 从父容器移除，
                    // 否则底层 Chromium 渲染进程会一直活着（每个约 30~60MB）
                    runCatching {
                        webView?.let { wv ->
                            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
                            wv.stopLoading()
                            wv.loadUrl("about:blank")
                            wv.destroy()
                        }
                    }
                    webView = null
                    if (cont.isActive) cont.resume(links)
                }

                @SuppressLint("SetJavaScriptEnabled")
                fun build(): WebView {
                    val wv = WebView(context)
                    wv.settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true          // SPA 普遍依赖 localStorage
                        databaseEnabled = true
                        // 不加载图片：链接在 DOM 里，不需要图片。
                        // 这一条把首屏时间从 8~20s 压到 2~5s。
                        blockNetworkImage = true
                        loadsImagesAutomatically = false
                        // 桌面 UA：很多资源站对移动 UA 给"请下载 App"引流页
                        userAgentString =
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                "Chrome/122.0.0.0 Safari/537.36"
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        // 页面是隐藏的，不需要任何视觉相关能力
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        mediaPlaybackRequiresUserGesture = true
                    }
                    // 隐藏但必须 attach 到窗口体系，否则某些 ROM 上 JS 不执行。
                    // 用 0 尺寸而不是 INVISIBLE 或 GONE —— 后两者在部分机型上
                    // 会跳过渲染管线，导致 onPageFinished 永不触发。
                    wv.layoutParams = android.view.ViewGroup.LayoutParams(0, 0)

                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView,
                            request: WebResourceRequest,
                        ): WebResourceResponse? {
                            // 图片/字体/媒体直接拒 —— 见 KDoc 的性能说明
                            val dest = request.requestHeaders["Accept"].orEmpty()
                            val url = request.url.toString().lowercase()
                            val heavy = url.endsWith(".png") || url.endsWith(".jpg") ||
                                url.endsWith(".jpeg") || url.endsWith(".webp") ||
                                url.endsWith(".gif") || url.endsWith(".svg") ||
                                url.endsWith(".woff") || url.endsWith(".woff2") ||
                                url.endsWith(".ttf") || url.endsWith(".mp4") ||
                                url.endsWith(".webm") || dest.startsWith("image/")
                            if (heavy) {
                                return WebResourceResponse("text/plain", "utf-8", null)
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            // 加载完成后再等一会 —— SPA 的数据请求在这之后才回来
                            view.postDelayed({
                                runJavascript(view) { links -> finish(links) }
                            }, settleMs)
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: android.webkit.WebResourceError,
                        ) {
                            // 只处理主文档的错误。子资源（图片/脚本）失败很常见，
                            // 那不该中断整个提取 —— 主文档成功就够了。
                            if (request.isForMainFrame) {
                                finish(emptyList())
                            }
                        }
                    }
                    return wv
                }

                try {
                    webView = build()
                    webView?.loadUrl(pageUrl)
                } catch (e: Throwable) {
                    // WebView 初始化失败（极少数 ROM 上 WebView 被禁用）
                    finish(emptyList())
                }

                cont.invokeOnCancellation {
                    // 协程取消（用户离开页面）时也要回收
                    runCatching {
                        webView?.stopLoading()
                        webView?.destroy()
                    }
                    webView = null
                }
            }
        }
        result ?: emptyList()
    }

    /**
     * 注入提取脚本，把结果解析成 [ExtractedLink] 列表。
     *
     * 脚本是自包含的（不依赖任何页面全局变量），只读 DOM、不改页面、不发请求。
     */
    private fun runJavascript(view: WebView, onDone: (List<ExtractedLink>) -> Unit) {
        val js = buildExtractScript()
        runCatching {
            view.evaluateJavascript(js) { raw ->
                onDone(parseJsResult(raw))
            }
        }.onFailure { onDone(emptyList()) }
    }

    /**
     * 提取脚本。
     *
     * ## 为什么返回 JSON 字符串而不是直接操作
     * `evaluateJavascript` 的回调只能拿字符串（Android 的限制），
     * 所以脚本必须自己 `JSON.stringify`。返回的字符串还带一层 JSON 转义
     * （外层引号 + `\"`），[parseJsResult] 负责剥掉。
     *
     * ## 为什么同时扫 href 和 textContent
     * 有些站把链接放在 `<a>` 的 `data-clipboard-text` / `onclick` 里，
     * 也有的把纯文本链接（不可点击）放在 `<code>` / `<pre>` 里。
     * 两种都扫，覆盖面最广。
     */
    private fun buildExtractScript(): String {
        val netdiskJson = NETDISK_HOSTS.joinToString(",") { "\"$it\"" }
        val extJson = FILE_EXTS.joinToString(",") { "\"$it\"" }
        return """
            (function(){
              try {
                var NETDISK = [$netdiskJson];
                var EXTS = [$extJson];
                var out = [];
                var seen = {};

                function hostOf(u){
                  try { return new URL(u, location.href).hostname.toLowerCase(); }
                  catch(e){ return ''; }
                }
                function abs(u){
                  try { return new URL(u, location.href).href; } catch(e){ return u; }
                }
                function kindOf(u){
                  var lu = u.toLowerCase();
                  if (lu.indexOf('magnet:?') === 0) return 'P2P';
                  if (lu.indexOf('ed2k://') === 0) return 'P2P';
                  var h = hostOf(u);
                  for (var i=0;i<NETDISK.length;i++){
                    if (h === NETDISK[i] || h.endsWith('.'+NETDISK[i])) return 'NETDISK';
                  }
                  // 去掉 query 再判扩展名（下载站普遍带 ?v=1 这类参数）
                  var path = lu.split('?')[0].split('#')[0];
                  for (var j=0;j<EXTS.length;j++){
                    if (path.endsWith(EXTS[j])) return 'DIRECT';
                  }
                  return '';
                }
                function push(u, label, kind){
                  if (!u) return;
                  u = u.trim();
                  if (!u || u.indexOf('javascript:') === 0) return;
                  if (u.indexOf('#') === 0) return;
                  u = abs(u);
                  if (seen[u]) return;
                  seen[u] = 1;
                  out.push({ url: u, label: (label||'').trim().substring(0,80), kind: kind });
                }

                // ---- 1. 所有 <a href> ----
                var as = document.querySelectorAll('a[href]');
                for (var i=0;i<as.length;i++){
                  var a = as[i];
                  var href = a.getAttribute('href') || '';
                  var k = kindOf(href);
                  if (k) push(href, a.textContent || a.title || '', k);
                  // data-clipboard-text / data-url 里也常是链接
                  var dc = a.getAttribute('data-clipboard-text') || a.getAttribute('data-url');
                  if (dc) { var k2 = kindOf(dc); if (k2) push(dc, a.textContent || '', k2); }
                }

                // ---- 2. 纯文本里的链接（不可点击的）----
                var bodyText = document.body ? document.body.innerText : '';
                if (bodyText) {
                  var reNet = /https?:\/\/[^\s"'<>]*?(?:pan\.baidu\.com|pan\.quark\.cn|alipan\.com|aliyundrive\.com|123pan\.com|123684\.com|123865\.com|lanzou[a-z]*\.com|guangyapan\.com|cloud\.189\.cn|pan\.xunlei\.com|drive\.uc\.cn|mega\.nz|1drv\.ms|drive\.google\.com|caiyun\.139\.com|115\.com|ctfile\.com)[^\s"'<>]*/gi;
                  var m;
                  while ((m = reNet.exec(bodyText)) !== null) {
                    push(m[0], '页面文本中的链接', 'NETDISK');
                  }
                  var reMag = /magnet:\?xt=urn:btih:[a-zA-Z0-9]+[^\s"'<>]*/gi;
                  while ((m = reMag.exec(bodyText)) !== null) {
                    push(m[0], '磁力链接', 'P2P');
                  }
                  var reEd = /ed2k:\/\/\|file\|[^\s"'<>|]+\|\d+\|[a-fA-F0-9]{32}\|/gi;
                  while ((m = reEd.exec(bodyText)) !== null) {
                    push(m[0], 'ed2k 链接', 'P2P');
                  }
                }

                // ---- 3. iframe / embed（有些站把下载区嵌在 iframe 里）----
                var fr = document.querySelectorAll('iframe[src], embed[src]');
                for (var f=0; f<fr.length; f++){
                  var src = fr[f].getAttribute('src') || '';
                  var kf = kindOf(src);
                  if (kf) push(src, 'iframe 中的链接', kf);
                }

                // 只回前 60 条：再多用户也看不完，而且响应体过大会拖慢回调
                return JSON.stringify(out.slice(0, 60));
              } catch(e) {
                return JSON.stringify([]);
              }
            })();
        """.trimIndent()
    }

    /**
     * 解析 `evaluateJavascript` 的回调字符串。
     *
     * ## 为什么要剥两层
     * `evaluateJavascript` 返回的是 **JSON 编码后的 JS 返回值**。
     * 我们的脚本 `return JSON.stringify([...])`，所以回调拿到的是：
     * ```
     * "[{\"url\":\"https://...\",\"label\":\"...\",\"kind\":\"NETDISK\"}]"
     * ```
     * 外层是字符串字面量（带引号、内层已转义），要：
     * 1. 用 `JSONArray` 解出那一层字符串
     * 2. 再用 `JSONArray` 解真正的数组
     *
     * 只解一层会得到 `[]`（因为第一层解出来是个 String 不是 Array），
     * 那就是"脚本明明有效但提取结果永远为空" —— 这类 bug 极难看出来。
     */
    private fun parseJsResult(raw: String?): List<ExtractedLink> {
        if (raw.isNullOrBlank() || raw == "null") return emptyList()
        return runCatching {
            // 第一层：外层字符串
            val unescaped = if (raw.startsWith("\"")) {
                val outer = JSONArray("[$raw]")
                outer.getString(0)
            } else {
                raw
            }
            // 第二层：真正的数组
            val arr = JSONArray(unescaped)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url").orEmpty()
                if (url.isBlank()) return@mapNotNull null
                val kindName = o.optString("kind").orEmpty()
                val kind = runCatching {
                    ExtractedLink.Kind.valueOf(kindName)
                }.getOrDefault(ExtractedLink.Kind.OTHER)
                ExtractedLink(
                    url = url,
                    label = o.optString("label").orEmpty(),
                    kind = kind,
                )
            }
        }.getOrDefault(emptyList())
    }
}
