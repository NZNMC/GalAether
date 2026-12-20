package com.galstruo.app.ui.detail

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.download.DownloadTask
import com.galstruo.app.data.kungal.KungalApi
import com.galstruo.app.data.kungal.KungalResource
import com.galstruo.app.data.netdisk.NetdiskResolver
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.data.search.SearchKeywords
import com.galstruo.app.data.searchgal.SearchGalApi
import com.galstruo.app.data.searchgal.SearchGalItem
import com.galstruo.app.data.searchgal.SearchGalPlatform
import com.galstruo.app.data.searchgal.ResourcePageExtractor
import com.galstruo.app.data.shinnku.ShinnkuApi
import com.galstruo.app.data.shinnku.ShinnkuFile
import com.galstruo.app.data.shinnku.VersionType
import kotlinx.coroutines.launch

/**
 * NextMoe 详情页的资源宿主 —— 让「直链 / 网盘 / 更多站」三个 tab 在没有月幕 gid 的页面上跑起来。
 *
 * ============================================================
 * 一、这个类为什么存在（问题 9 的核心）
 * ============================================================
 *
 * 用户原话：
 * > nextmoe的资源页面没有月幕资源页那种资源下载，而且还显示月幕还没收录
 * > 这件作品，所以暂时没有下载。我需要直链 网盘 更多站这三种下载方式
 * > 和月幕资源页一样的排版（照搬）出现在 nextmoe 资源页面
 *
 * 之前 NextMoe 页只有 [NextMoeResourceSection]：一个只查鲲galgame 的列表，
 * 没有「查找资源」按钮、没有直链、没有更多站、没有引擎标注、没有一键解析下载。
 *
 * 根因不是"忘了写"，而是 [ResourceSection] 硬依赖 `GameDetailViewModel`，
 * 而那个 ViewModel 的构造需要 `gid: Long` —— NextMoe 作品没有月幕 gid。
 * 所以**物理上无法复用**。
 *
 * 解法分两步（这是第一步）：
 * 1. 抽出 [ResourceSourceState] 接口，让 [ResourceSection] 不再要具体 VM
 * 2. 本类实现那个接口，用**作品名**（而不是 gid）驱动三个数据源
 *
 * ============================================================
 * 二、为什么三个数据源不需要 gid（技术依据）
 * ============================================================
 *
 * 我把三个 API 的入参逐个查过：
 *
 * | 数据源 | 入口 | 入参 |
 * |---|---|---|
 * | 真红小站 | `ShinnkuApi.searchFiles(kw)` | 关键词 |
 * | 鲲galgame | `KungalApi.searchResources(kw)` | 关键词 |
 * | SearchGal | `SearchGalApi.searchGal(kw)` | 关键词 |
 * | 鲲galgame 取链接 | `KungalApi.resourceLinks(resourceId)` | **kungal 自己的 id** |
 *
 * 全部与月幕 gid 无关。所以「NextMoe 页拿不到资源」从来不是技术限制，
 * 只是当时把资源区绑在了一个带 gid 的 ViewModel 上。
 *
 * ============================================================
 * 三、与 [GameDetailViewModel] 的差异（诚实说明）
 * ============================================================
 *
 * 能完全一致的：三个来源的搜索、别名策略、结果去重、相关性词、
 * 网盘解析（含登录引导）、直链下载、SearchGal 详情页 WebView 提取。
 *
 * **做不到的**（不做假的）：
 * - 「我的记录 / 我的评分 / 本地游戏 / 补丁存档攻略」——
 *   它们的主键是 `LibraryEntry.gid` / `AttachmentStore.forGame(gid)`。
 *   NextMoe 作品的 id 是字符串，而 `LibraryStore` 的主键是 `Long`。
 *   我没有把它硬映射成 `w.id.hashCode()` —— 那只有 32 位还取了绝对值，
 *   **不同作品会撞同一个 gid 而互相覆盖用户的记录**。
 *   这些功能需要先做一层真实的身份表（见 `NextMoeIdentity` 的未来工作），
 *   在那之前宁可让它们缺席，也不给用户一个会丢数据的入口。
 * - 「数据分析（内容雷达 / 长短篇 / 汉化状态）」——
 *   用户要求「用 NextMoe 字段重算」，那是独立的一块工作（问题 9 的第二半）。
 *   NextMoe 有 `contentRating` / `medium` / `tags` / `ratings`，
 *   `ChineseStatusEngine` 与 `LengthBucket` 目前只吃 `GameDetail`，
 *   要做就得为 NextMoe 写一套判据 —— 不能拿月幕的字段来充数。
 *
 * ============================================================
 * 四、为什么放在 ui/detail 而不是 data
 * ============================================================
 * 它持有 Compose 可变状态（`mutableStateOf`）供 UI 直接读，
 * 与 `GameDetailViewModel` 同一层职责。放 data 层会让 data 依赖 compose-runtime，
 * 那是不该有的方向。
 */
class NextMoeResourceHost(
    /** 中文名优先（NextMoe 的 `localizedName`），搜资源站命中率最高 */
    private val primaryName: String,
    /** 原名兜底（`displayName`） */
    private val fallbackName: String? = null,
    /**
     * 用于本地归档/下载关联的稳定 id。
     *
     * ## 为什么不直接用 `NextMoeWork.id.hashCode()`
     * 实测 NextMoe 的 id 全是纯数字（4 ~ 21606），月幕 gid 也是这个量级 ——
     * 两者会撞。而 `hashCode()` 只有 32 位还取了绝对值，撞了就是
     * 「两部不同作品共享一份下载记录/库记录」。
     *
     * ## 现在的取值
     * 调用方传一个**明确不会与月幕 gid 冲突**的负数：
     * NextMoe 的真实 id 恒为正，所以负数段安全。
     * 这只是给下载记录一个不冲突的标签，**不参与** `LibraryStore` 的键 ——
     * 见类注释第三节「做不到的」。
     */
    private val archiveGid: Long,
    private val gameName: String,
    private val gameCover: String? = null,
) : ViewModel(), ResourceSourceState {

    private val appContext: android.content.Context
        get() = com.galstruo.app.GalAetherApp.appContext

    // ============================================================
    // 来源 1：真红小站
    // ============================================================

    override var resources by mutableStateOf<List<ShinnkuFile>>(emptyList())
        private set
    override var resourcesLoading by mutableStateOf(false)
        private set
    override var resourcesError by mutableStateOf<String?>(null)
        private set
    override var resourcesSearched by mutableStateOf(false)
        private set

    // ============================================================
    // 来源 2：鲲galgame
    // ============================================================

    override var kungalResources by mutableStateOf<List<KungalResource>>(emptyList())
        private set
    override var kungalLoading by mutableStateOf(false)
        private set
    override var kungalError by mutableStateOf<String?>(null)
        private set
    override var kungalSearched by mutableStateOf(false)
        private set
    override var kungalOfficial by mutableStateOf(false)
        private set

    // ============================================================
    // 来源 3：SearchGal
    // ============================================================

    override var linkChoice by mutableStateOf<ResourceLinkChoice?>(null)
    override var sgPlatforms by mutableStateOf<List<SearchGalPlatform>>(emptyList())
        private set
    override var sgLoading by mutableStateOf(false)
        private set
    override var sgError by mutableStateOf<String?>(null)
        private set
    override var sgSearched by mutableStateOf(false)
        private set
    override var sgProgress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    // ============================================================
    // 网盘解析反馈
    // ============================================================

    override var netdiskResolving by mutableStateOf<String?>(null)
        private set
    override var netdiskError by mutableStateOf<String?>(null)
        private set
    override var netdiskMessage by mutableStateOf<String?>(null)
    override var pendingLoginPan by mutableStateOf<NetdiskLogin.Pan?>(null)

    /**
     * 相关性判定词 —— 与月幕页同一套算法（[relevanceWordsOf]）。
     *
     * NextMoe 给的是 `localizedName`（中文）+ `displayName`（原名），
     * 正好对应月幕的 `chineseName` + `name`，所以判定质量一致。
     */
    override val relevanceWords: List<String>
        get() = relevanceWordsOf(keywords())

    // ============================================================
    // 搜索
    // ============================================================

    /**
     * 生成搜索关键词。
     *
     * ## 为什么用 `SearchKeywords.from(names)` 而不是 `from(GameDetail)`
     * 后者是给月幕详情写的（会读 `extensionName` 别名表）。
     * NextMoe 没有那张表，能给的只有中文名 + 原名。
     * `SearchKeywords` 里本来就有 `from(names: List<String?>)` 这个重载，
     * 它的 KDoc 写着「NextMoe 页用，那边没有 GameDetail」——
     * 也就是说这条路径早就预留了，只是一直没人接上。
     */
    private fun keywords(): List<String> =
        if (manualQuery.isBlank()) SearchKeywords.from(listOf(primaryName, fallbackName, gameName)) else SearchKeywords.manual(manualQuery)

    private var directJob: kotlinx.coroutines.Job? = null
    private var diskJob: kotlinx.coroutines.Job? = null
    private var sitesJob: kotlinx.coroutines.Job? = null
    private var resolutionJob: kotlinx.coroutines.Job? = null
    private var manualQuery by mutableStateOf("")

    override fun searchAll(keyword: String) {
        resolutionJob?.cancel()
        linkChoice?.answer?.complete(null)
        netdiskResolving = null
        netdiskMessage = null
        netdiskError = null
        pendingLoginPan = null
        manualQuery = keyword.trim()
        searchShinnku()
        searchKungal()
        searchMoreSites()
    }

    /**
     * 真红小站：按别名逐个试、累加、去重。
     *
     * 与 `GameDetailViewModel.searchShinnku` 同一套策略：
     * 不同名字可能命中**不同**资源（中文名搜到汉化版、日文名搜到生肉版），
     * 所以不是"非空就停"，而是累加到够数或别名用尽。
     */
    fun searchShinnku() {
        directJob?.cancel()
        directJob = viewModelScope.launch {
            resources = emptyList()
            resourcesSearched = false
            resourcesLoading = true
            resourcesError = null
            try {
                val kws = keywords()
                val found = mutableListOf<ShinnkuFile>()
                val words = relevanceWordsOf(kws)
                var failed = 0
                for (kw in kws) {
                    if (resources.count { relevanceOf(it.fileName, words) == 3 } >= TARGET_HITS) break
                    val hits = runCatching { ShinnkuApi.searchFiles(kw) }.getOrElse {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        failed++
                        emptyList()
                    }
                    ensureActive()
                    if (hits.isNotEmpty()) {
                        found += hits
                        resources = found.distinctBy { it.filePath }.sortedByDescending { relevanceOf(it.fileName, words) }
                    }
                }
                resources = found.distinctBy { it.filePath }.sortedByDescending { relevanceOf(it.fileName, words) }
                if (resources.isEmpty()) {
                    resourcesError = if (failed > 0) "部分直链站请求未成功，请稍后重试或换个名称。" else buildString {
                        append("真红小站没有找到这部作品的直链资源。")
                        if (kws.isNotEmpty()) {
                            append("\n已尝试：")
                            append(kws.joinToString("、"))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                resourcesError = e.message ?: "网络异常"
            } finally {
                if (isActive) {
                    resourcesLoading = false
                    resourcesSearched = true
                }
            }
        }
    }

    /** 鲲galgame：同策略 */
    fun searchKungal() {
        diskJob?.cancel()
        diskJob = viewModelScope.launch {
            kungalResources = emptyList()
            kungalSearched = false
            kungalLoading = true
            kungalError = null
            kungalOfficial = false
            try {
                val kws = keywords()
                val found = mutableListOf<KungalResource>()
                val words = relevanceWordsOf(kws)
                var failed = 0
                for (kw in kws) {
                    if (kungalResources.count { relevanceOf(it.title, words) == 3 } >= TARGET_HITS) break
                    val hits = runCatching { KungalApi.searchResources(kw) }.getOrElse {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        failed++
                        emptyList()
                    }
                    ensureActive()
                    if (hits.isNotEmpty()) {
                        found += hits
                        kungalResources = found.distinctBy { it.id }.sortedByDescending { relevanceOf(it.title, words) }
                    }
                }
                kungalResources = found.distinctBy { it.id }.sortedByDescending { relevanceOf(it.title, words) }
                if (kungalResources.isEmpty()) {
                    kungalError = if (failed > 0) "部分网盘站请求未成功，请稍后重试或换个名称。" else buildString {
                        append("鲲 galgame 没有找到这部作品的网盘资源。")
                        if (kws.isNotEmpty()) {
                            append("\n已尝试：")
                            append(kws.joinToString("、"))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                kungalError = e.message ?: "网络异常"
            } finally {
                if (isActive) {
                    kungalLoading = false
                    kungalSearched = true
                }
            }
        }
    }

    /**
     * SearchGal：一次横扫 27+ 站，结果流式累加。
     *
     * `mergePlatform` 的合并逻辑与月幕页完全一致（按 `url` 去重），
     * 所以同一平台在不同别名下的结果不会互相覆盖。
     */
    fun searchMoreSites() {
        sitesJob?.cancel()
        sitesJob = viewModelScope.launch {
            sgPlatforms = emptyList()
            sgSearched = false
            sgLoading = true
            sgError = null
            sgProgress = null
            try {
                // 更多站一次会请求 27+ 个站。最多尝试前三个关键词，且只有
                // 收集到足够的相关结果才提前停止，避免“有结果但全不相关”。
                val kws = keywords()
                val relevanceWords = relevanceWordsOf(kws)
                val byName = LinkedHashMap<String, SearchGalPlatform>()
                var totalRelevant = 0

                var failed = 0
                for (kw in kws) {
                    if (totalRelevant >= TARGET_HITS || failed >= 2) break
                    val platforms = runCatching {
                        SearchGalApi.searchGal(
                            kw,
                            onProgress = { c, t -> if (isActive) sgProgress = c to t },
                            onPlatform = { p ->
                                ensureActive()
                                mergePlatform(byName, p)
                                totalRelevant = byName.values.sumOf { platform ->
                                    platform.items.count { relevanceOf(it.name, relevanceWords) == 3 }
                                }
                                sgPlatforms = byName.values.toList()
                            },
                        )
                    }.getOrElse {
                        if (it is kotlinx.coroutines.CancellationException) throw it
                        failed++
                        emptyList()
                    }

                    ensureActive()
                    platforms.forEach { mergePlatform(byName, it) }
                    totalRelevant = byName.values.sumOf { platform ->
                        platform.items.count { relevanceOf(it.name, relevanceWords) == 3 }
                    }
                    sgPlatforms = byName.values.toList()
                }

                sgPlatforms = byName.values.toList()
                if (sgPlatforms.isNotEmpty() && failed > 0) {
                    sgError = "部分搜索未完成，已保留找到的资源。可以重新搜索。"
                } else if (sgPlatforms.isEmpty()) {
                    sgError = if (failed > 0) "部分聚合站请求未成功，请稍后重试或换个名称。" else buildString {
                        append("27+ 个资源站都没有找到这部作品。")
                        if (kws.isNotEmpty()) {
                            append("\n已尝试：")
                            append(kws.joinToString("、"))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                sgError = e.message ?: "网络异常"
            } finally {
                if (isActive) {
                    sgLoading = false
                    sgSearched = true
                }
            }
        }
    }

    private fun mergePlatform(
        into: LinkedHashMap<String, SearchGalPlatform>,
        p: SearchGalPlatform,
    ) {
        val old = into[p.name]
        into[p.name] = if (old == null) {
            p
        } else {
            old.copy(items = (old.items + p.items).distinctBy { it.url })
        }
    }

    // ============================================================
    // 下载
    // ============================================================

    override fun downloadKungalResource(item: KungalResource) {
        if (netdiskResolving != null) return
        resolutionJob = viewModelScope.launch {
            netdiskResolving = item.title
            netdiskError = null
            pendingLoginPan = null
            try {
                val links = if (item.links.isNotEmpty()) {
                    item.links
                } else {
                    runCatching { KungalApi.resourceLinks(item.id) }.getOrElse { e ->
                        ensureActive()
                        netdiskError = e.message ?: "拿不到这条资源的下载链接"
                        return@launch
                    }
                }
                ensureActive()
                if (links.isEmpty()) {
                    netdiskError = "这条资源没有可用的下载链接（可能已被删除）"
                    return@launch
                }

                val usable = links.filter { NetdiskResolver.canResolve(it) }
                val target = chooseShare(usable.ifEmpty { links }) ?: return@launch

                if (!NetdiskResolver.canResolve(target)) {
                    netdiskError = "这个网盘的链接 App 内取不到直链。" +
                        "请点这条资源右边的「链接」，复制后在浏览器/网盘 App 里打开。"
                    return@launch
                }

                val pwd = item.code.takeIf { it.isNotBlank() }
                val result = NetdiskResolver.resolve(target, pwd)
                ensureActive()
                result.fold(
                    onSuccess = { link ->
                        val name = link.fileName
                            .takeIf { it.isNotBlank() && it != "未命名文件" }
                            ?: item.title
                        netdiskMessage = "开始下载 $name"
                        runCatching {
                            DownloadManager.startDirect(
                                url = link.directUrl,
                                fileName = name,
                                typeLabel = "网盘",
                                headers = buildMap {
                                    link.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
                                    link.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
                                    link.cookie?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                                },
                                gid = archiveGid,
                                gameName = gameName,
                                gameCover = gameCover,
                            )
                        }.onFailure { netdiskError = "下载启动失败：${it.message}" }
                    },
                    onFailure = { e ->
                        netdiskError = e.message ?: "解析失败"
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                netdiskError = e.message ?: "解析异常"
            } finally {
                if (isActive) netdiskResolving = null
            }
        }
    }

    /**
     * SearchGal 结果下载。
     *
     * 与 `GameDetailViewModel.resolveAndDownload` 同一套三段分支：
     * 1. 已经是网盘分享页 → 直接解析
     * 2. 不是 → WebView 渲染详情页提取链接
     * 3. 提取到直链/P2P → 直接交给下载器
     *
     * 差异：月幕页能用 `extractPassword` + KungalApi 的 `code` 字段，
     * 这里只有 URL 里能抽到的提取码（NextMoe 不提供提取码字段）。
     */
    override fun resolveAndDownload(item: SearchGalItem) {
        if (netdiskResolving != null) return
        resolutionJob = viewModelScope.launch {
            netdiskResolving = item.name
            netdiskError = null
            pendingLoginPan = null
            try {
                // SearchGal 直接返回文件直链时跳过 WebView，直接开始下载。
                if (com.galstruo.app.data.searchgal.ResourcePageExtractor.isDirectUrl(item.url)) {
                    startExtractedDownload(
                        com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink(
                            item.url, item.name,
                            com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink.Kind.DIRECT,
                        ),
                        item.name,
                    )
                    return@launch
                }

                val panOf = NetdiskResolver.Pan.of(item.url)
                val isNetdiskShare = panOf != NetdiskResolver.Pan.OTHER
                var shareUrl = item.url

                if (!isNetdiskShare) {
                    netdiskMessage = "正在打开资源页提取下载链接…"
                    val extracted = ResourcePageExtractor.extract(
                        context = appContext,
                        pageUrl = item.url,
                    )
                    ensureActive()
                    netdiskMessage = null

                    if (extracted.isEmpty()) {
                        netdiskError = "这个资源页里没有找到下载链接。" +
                            "可能站点要登录才能看到、需要在页面上点「展开」或「下载」按钮、" +
                            "或者这部作品在这个站只有介绍没有资源。可以点右边的「打开」用浏览器看看。"
                        return@launch
                    }

                    val chosen = chooseLink(extracted) ?: return@launch
                    if (chosen.kind != ResourcePageExtractor.ExtractedLink.Kind.NETDISK) {
                        startExtractedDownload(chosen, item.name)
                        return@launch
                    }
                    shareUrl = chosen.url
                    netdiskMessage = "提取到 ${extracted.size} 条链接，正在解析…"
                }

                val result = NetdiskResolver.resolve(shareUrl, null)
                ensureActive()
                result.fold(
                    onSuccess = { link ->
                        val name = link.fileName
                            .takeIf { it.isNotBlank() && it != "未命名文件" }
                            ?: item.name
                        netdiskMessage = "开始下载 $name"
                        runCatching {
                            DownloadManager.startDirect(
                                url = link.directUrl,
                                fileName = name,
                                typeLabel = "资源站",
                                headers = buildMap {
                                    link.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
                                    link.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
                                    link.cookie?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                                },
                                gid = archiveGid,
                                gameName = gameName,
                                gameCover = gameCover,
                            )
                        }.onFailure { netdiskError = "下载启动失败：${it.message}" }
                    },
                    onFailure = { e ->
                        netdiskError = e.message ?: "解析失败"
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                netdiskError = e.message ?: "解析异常"
            } finally {
                if (isActive) netdiskResolving = null
            }
        }
    }

    private suspend fun startExtractedDownload(
        link: ResourcePageExtractor.ExtractedLink,
        fallback: String,
    ) {
        when (link.kind) {
            ResourcePageExtractor.ExtractedLink.Kind.P2P -> {
                val opened = runCatching {
                    appContext.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(link.url),
                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.isSuccess
                if (opened) {
                    netdiskMessage = "已交给系统里的 BT 客户端打开。应用内不支持 BT 下载。"
                } else {
                    val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("magnet", link.url))
                    netdiskMessage = "应用内不支持 BT 下载，链接已复制，可以粘到 BT 客户端里。"
                }
            }

            else -> {
                val fromUrl = runCatching {
                    android.net.Uri.decode(
                        android.net.Uri.parse(link.url).lastPathSegment.orEmpty()
                    )
                }.getOrDefault("")
                val name = fromUrl.takeIf { it.isNotBlank() && it.contains('.') }
                    ?: (link.label.takeIf { it.isNotBlank() } ?: fallback)
                val referer = runCatching {
                    val u = java.net.URI(link.url)
                    "${u.scheme}://${u.host}/"
                }.getOrNull()

                netdiskMessage = "开始下载 $name"
                runCatching {
                    DownloadManager.startDirect(
                        url = link.url,
                        fileName = name,
                        typeLabel = "资源站",
                        headers = buildMap {
                            referer?.let { put("Referer", it) }
                            put(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                    "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                    "Chrome/122.0.0.0 Safari/537.36",
                            )
                        },
                        gid = archiveGid,
                        gameName = gameName,
                        gameCover = gameCover,
                    )
                }.onFailure { netdiskError = "下载启动失败：${it.message}" }
            }
        }
    }

    override fun startShinnkuDownload(file: ShinnkuFile) {
        runCatching {
            DownloadManager.start(
                file,
                gid = archiveGid,
                gameName = gameName,
                gameCover = gameCover,
            )
        }.onFailure { netdiskError = "下载启动失败：${it.message}" }
    }

    override fun onDownloadDone(file: ShinnkuFile, task: DownloadTask) {
        if (file.type == VersionType.APK) {
            com.galstruo.app.data.archive.SmartArchive.installApk(
                appContext, DownloadManager.fileOf(task)
            )
        } else {
            android.widget.Toast.makeText(
                appContext,
                "${file.fileName} 已下载完成,可在「下载」页处理",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    override fun clearPendingLogin() {
        pendingLoginPan = null
    }

    override fun clearNetdiskMessage() {
        netdiskError = null
        netdiskMessage = null
    }

    companion object {
        /** 命中多少条就停止尝试下一个别名（与 GameDetailViewModel 同一阈值） */
        private const val TARGET_HITS = 30
    }
}
