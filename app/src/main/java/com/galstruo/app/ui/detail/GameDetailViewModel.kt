package com.galstruo.app.ui.detail

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.kungal.KungalApi
import com.galstruo.app.data.kungal.KungalAuth
import com.galstruo.app.data.kungal.KungalResource
import com.galstruo.app.data.download.DownloadManager
import com.galstruo.app.data.netdisk.NetdiskResolver
import com.galstruo.app.data.library.Attachment
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.library.ChineseStatus
import com.galstruo.app.data.library.ChineseStatusEngine
import com.galstruo.app.data.library.HealthEngine
import com.galstruo.app.data.library.HealthReport
import com.galstruo.app.data.library.LengthBucket
import com.galstruo.app.data.library.LibraryEntry
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.PlayStatus
import com.galstruo.app.data.library.RunOnAndroid
import com.galstruo.app.data.library.RunnerEngine
import com.galstruo.app.data.searchgal.SearchGalApi
import com.galstruo.app.data.searchgal.SearchGalPlatform
import com.galstruo.app.data.series.SeriesEngine
import com.galstruo.app.data.series.SeriesGroup
import com.galstruo.app.data.series.SeriesStore
import com.galstruo.app.data.search.SearchKeywords
import com.galstruo.app.data.shinnku.ShinnkuApi
import com.galstruo.app.data.shinnku.ShinnkuFile
import com.galstruo.app.data.tags.ContentRadar
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.launch

/**
 * 详情页状态机 —— 本应用最重的 ViewModel。
 *
 * 职责分成五块,每块都能独立失败而不影响其余:
 * 1. 元数据(月幕详情,缓存优先)
 * 2. 资源三来源(真红小站 / 鲲网盘 / SearchGal 聚合)
 * 3. 内容雷达 + 汉化态 + 健康度 + 可运行性(纯本地算)
 * 4. 我的记录(库状态/评分/时长/备注/标签)
 * 5. 系列识别 + 附属资源清单
 *
 * 为什么都塞一个 VM:它们在界面上是同一屏,拆开会让状态同步变成噩梦
 * (改了库状态要刷新健康度、加了标签要重算雷达)。**但每个字段都有独立的 loading/error**,
 * 一个接口挂了不会让整页空白。
 */
class GameDetailViewModel(private val gid: Long, private val orgName: String?) :
    ViewModel(), ResourceSourceState {

    /**
     * Application Context —— 给 WebView 提取器用。
     *
     * ## 为什么从 GalAetherApp 的 companion 拿，而不是构造参数
     * 从构造参数注入需要改 `GameDetailViewModel` 的所有创建点
     * （`viewModelFactory` / `NavHost` 里的每个 `composable {}`），
     * 那是一个横跨十来个文件的重构，而收益只是"更规范的依赖注入"。
     *
     * `GalAetherApp.appContext` 是 Application context，**不会泄漏 Activity** ——
     * 它在进程生命周期内一直有效，这正是 WebView 需要的。
     *
     * ## 为什么不是 nullable
     * `appContext` 在 `GalAetherApp.onCreate` 里赋值，而 ViewModel 只可能在
     * Activity 起来之后创建（Compose 的 `viewModel()` 调用点在 `setContent` 内部）。
     * 所以它一定已初始化。用 `by lazy` 避免在构造期就去碰它 ——
     * 构造期碰会让单元测试（没有 Application）直接崩，
     * 而这些逻辑本该能在 JVM 测试里跑。
     */
    private val appContext: android.content.Context
        get() = com.galstruo.app.GalAetherApp.appContext

    // ---- 1. 元数据 ----

    var detail by mutableStateOf<GameDetail?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // ---- 2. 资源 ----

    override var resources by mutableStateOf<List<ShinnkuFile>>(emptyList())
        private set
    override var resourcesLoading by mutableStateOf(false)
        private set
    override var resourcesError by mutableStateOf<String?>(null)
        private set
    override var resourcesSearched by mutableStateOf(false)
        private set

    override var kungalResources by mutableStateOf<List<KungalResource>>(emptyList())
        private set
    override var kungalLoading by mutableStateOf(false)
        private set
    override var kungalError by mutableStateOf<String?>(null)
        private set
    override var kungalSearched by mutableStateOf(false)
        private set

    /** 网盘资源是否来自官方接口(登录后;含提取码/解压密码) */
    override var kungalOfficial by mutableStateOf(false)
        private set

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

    // ---- 3. 本地推断 ----

    /** 内容雷达(引擎结果 + 用户覆盖) */
    var radar by mutableStateOf(ContentRadar())
        private set

    /** 汉化状态:推断值,可被用户的库记录覆盖 */
    var chineseStatus by mutableStateOf(ChineseStatus.NONE)
        private set

    var health by mutableStateOf(HealthReport(0, emptyList()))
        private set

    var runner by mutableStateOf(RunOnAndroid.UNKNOWN to "")
        private set

    var lengthBucket by mutableStateOf(LengthBucket.UNKNOWN)
        private set

    // ---- 4. 我的记录 ----

    var entry by mutableStateOf<LibraryEntry?>(null)
        private set

    // ---- 5. 系列 / 附属资源 ----

    var series by mutableStateOf<SeriesGroup?>(null)
        private set
    var seriesLoading by mutableStateOf(false)
        private set

    var attachments by mutableStateOf<List<Attachment>>(emptyList())
        private set

    /** 同会社其他作品(最多 10 部) */
    var orgGames by mutableStateOf<List<GameItem>>(emptyList())
        private set

    init {
        // 本地数据立即可用(不等网络)
        entry = LibraryStore.find(gid)
        attachments = AttachmentStore.forGame(gid)
        load()
        loadOrgGames()
    }

    // ---- 元数据 + 本地推断 ----

    fun load() {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                val d = YmgalRepository.detail(gid)
                detail = d
                recomputeLocal(d)
                // 系列识别依赖 detail.developerId,所以必须等详情到齐后再跑
                loadSeries()
            } catch (e: Exception) {
                error = e.message ?: "网络异常"
            } finally {
                loading = false
            }
        }
    }

    /** 下拉/重试:强制走网络 */
    fun refresh() {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                val d = YmgalRepository.detailFresh(gid)
                detail = d
                recomputeLocal(d)
            } catch (e: Exception) {
                // 刷新失败保留旧数据,只报错不空屏
                error = e.message ?: "网络异常"
            } finally {
                loading = false
            }
        }
    }

    /**
     * 所有本地推断都在这里一次算完。
     * 顺序有依赖:雷达要给健康度提供"有没有本地标签",库记录要给雷达提供用户覆盖。
     */
    private fun recomputeLocal(d: GameDetail) {
        val e = LibraryStore.find(gid)
        entry = e

        // 内容雷达:引擎结果 + 用户在库里的手动加减
        val base = RadarEngine.fromDetail(d)
        radar = base.copy(
            userAdded = e?.userTags.orEmpty().mapNotNull { ContentTag.fromLabel(it) }.toSet(),
            userRemoved = e?.removedTags.orEmpty().mapNotNull { ContentTag.fromLabel(it) }.toSet(),
        )

        // 汉化态:用户明确记录过的优先,否则用推断
        chineseStatus = ChineseStatusEngine.infer(d)

        health = HealthEngine.evaluate(
            detail = d,
            hasLocalTags = !e?.userTags.isNullOrEmpty(),
            hasSeries = series != null,
            hasAttachment = AttachmentStore.forGame(gid).isNotEmpty(),
        )
        runner = RunnerEngine.judge(d)
        lengthBucket = LengthBucket.estimate(d)
        attachments = AttachmentStore.forGame(gid)
    }

    /** 同会社作品:用进入页面时带的会社名搜索,排除本作;失败静默 */
    private fun loadOrgGames() {
        if (orgName.isNullOrBlank()) return
        viewModelScope.launch {
            orgGames = runCatching {
                YmgalRepository.search(orgName, 1).result.orEmpty()
                    .filter { it.gameId != gid }
                    .take(10)
            }.getOrDefault(emptyList())
        }
    }

    /**
     * 系列识别:先查同机构(最准),查不到再用搜索同根名兜底。
     * 用户在 [SeriesStore] 里手动改过的整组会覆盖引擎结果。
     */
    private fun loadSeries() {
        viewModelScope.launch {
            seriesLoading = true
            try {
                // 用户手动建过的系列已经包含本作 → 直接用
                val manual = SeriesStore.manual.value.values.firstOrNull { g ->
                    g.members.any { it.gid == gid }
                }
                if (manual != null) {
                    series = manual
                    return@launch
                }
                val d = detail ?: run {
                    // 详情还没到,等 load() 完成后由它触发一次
                    seriesLoading = false
                    return@launch
                }
                val byOrg = if (d.developerId > 0L) {
                    val siblings = YmgalRepository.byOrganization(d.developerId)
                    SeriesEngine.detectFor(d, siblings)
                } else null
                series = byOrg ?: run {
                    val results = YmgalRepository.search(d.chineseName ?: d.name.orEmpty(), 1)
                        .result.orEmpty()
                    SeriesEngine.detectFromSearch(d, results)
                }
            } catch (e: Exception) {
                series = null
            } finally {
                seriesLoading = false
            }
        }
    }

    // ---- 我的记录:所有写操作都走这里,保证 recomputeLocal 被调用 ----

    private fun seed(): LibraryEntry {
        val d = detail
        return LibraryEntry(
            gid = gid,
            name = d?.displayName ?: orgName ?: "未知游戏",
            coverUrl = d?.coverUrl,
            releaseDate = d?.releaseDate,
            orgName = orgName,
        )
    }

    // ============================================================
    // 本地游戏目录
    // ============================================================

    /**
     * 把这个游戏关联到一个本地目录。
     *
     * ## 什么时候用
     * 用户下载了游戏、解压到手机里，然后想在游戏库里直接点「开始」。
     * 详情页的「我的记录」里给一个「关联本地文件」按钮，
     * 选完目录后调这里。
     *
     * ## 为什么要扫一遍引擎
     * 关联时扫一次并把结果存进 `localEngine`，游戏库列表就不用
     * 每次重组都去读 `.xp3` / `scene.pck` 那些特征文件了。
     *
     * @param dir 用户选的游戏根目录
     */
    fun attachLocalGame(dir: java.io.File) {
        val scan = com.galstruo.app.engine.GameScanner.scan(dir)
        LibraryStore.setLocalGame(
            gid = gid,
            path = dir.absolutePath,
            engineName = scan.engine.name,
            seed = seed(),
        )
        entry = LibraryStore.find(gid)
    }

    /** 解除关联（游戏文件删了，或选错了目录） */
    fun detachLocalGame() {
        LibraryStore.clearLocalGame(gid)
        entry = LibraryStore.find(gid)
    }
    fun setStatus(status: Int) {
        LibraryStore.setStatus(gid, status, seed())
        entry = LibraryStore.find(gid)
        detail?.let { recomputeLocal(it) }
        // 状态变成「在玩」自动开始计时;离开「在玩」自动结算
        if (status == PlayStatus.PLAYING) {
            LibraryStore.startTimer(gid, seed())
            entry = LibraryStore.find(gid)
        }
    }

    fun setRating(rating: Int) {
        LibraryStore.setRating(gid, rating, seed())
        entry = LibraryStore.find(gid)
        detail?.let { recomputeLocal(it) }
    }

    fun setNote(note: String) {
        LibraryStore.setNote(gid, note, seed())
        entry = LibraryStore.find(gid)
    }

    fun setRoute(route: String) {
        LibraryStore.setRoute(gid, route, seed())
        entry = LibraryStore.find(gid)
    }

    fun addPlaytime(minutes: Int) {
        LibraryStore.addPlaytime(gid, minutes, seed())
        entry = LibraryStore.find(gid)
    }

    /** 停止计时并把这一段落账(界面离开 / 手动停) */
    fun stopTimer() {
        LibraryStore.stopTimer(gid)
        entry = LibraryStore.find(gid)
    }

    fun toggleTag(tag: ContentTag) {
        val current = LibraryStore.find(gid) ?: run {
            LibraryStore.upsert(seed())
            LibraryStore.find(gid)
        } ?: return
        val active = radar.effective.contains(tag)
        if (active) {
            LibraryStore.removeTag(gid, tag.label)
        } else {
            LibraryStore.addTag(gid, tag.label)
        }
        entry = LibraryStore.find(gid)
        detail?.let { recomputeLocal(it) }
    }

    // ---- 附属资源 ----

    fun addAttachment(a: Attachment) {
        AttachmentStore.add(a.copy(gid = gid))
        attachments = AttachmentStore.forGame(gid)
        detail?.let { recomputeLocal(it) }
    }

    fun removeAttachment(id: String) {
        AttachmentStore.remove(id)
        attachments = AttachmentStore.forGame(gid)
        detail?.let { recomputeLocal(it) }
    }

    // ---- 资源搜索(三来源并发) ----

    /**
     * 契约实现：一次搜三个来源（对应「查找资源」按钮）。
     *
     * 保持 [searchResources] 作为原名，这里只是给它挂上接口的 override ——
     * 不改名是因为它已经被 `ResourceSection` 之外的若干处引用，
     * 改名会扩散改动面而收益为零。
     */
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
        searchResources()
    }

    fun searchResources() {
        searchShinnku()
        searchKungal()
        searchMoreSites()
    }

    /**
     * 真红小站：按别名优先级逐个尝试。
     *
     * ## 旧实现的两个致命缺陷
     * ```kotlin
     * val keywords = listOfNotNull(game.chineseName, game.name).distinct()
     * for (kw in keywords.take(2)) {
     *     if (found.isNotEmpty()) break     // ← 缺陷 2
     *     found += ShinnkuApi.searchFiles(kw)
     * }
     * ```
     * 1. **只试 2 个名字** —— `extensionName` 里那张别名表
     *    （中文译名/日文原名/英文名/罗马字）从来没被用过
     * 2. **有结果就 break** —— "有结果" ≠ "有正确结果"。
     *    中文名可能命中一堆同名的不相关作品，而日文原名才搜得到真资源
     *
     * ## 现在的策略
     * 用 [SearchKeywords.from] 生成排序后的候选词，逐个尝试，
     * 但**不是**"非空就停"，而是**累加**并判断命中质量：
     *
     * - 只要某个词有结果，先记下来，继续试下一个词
     * - 直到达到 [TARGET_HITS] 条，或者试完全部候选
     * - 最后按文件路径去重
     *
     * 为什么允许累加而不是命中即停：不同名字可能命中**不同**的资源
     * （中文名搜到汉化版、日文名搜到生肉版），只取第一个会漏掉另一半。
     */
    fun searchShinnku() {
        val game = detail ?: return
        directJob?.cancel()
        directJob = viewModelScope.launch {
            resources = emptyList()
            resourcesSearched = false
            resourcesLoading = true
            resourcesError = null
            try {
                val keywords = (if (manualQuery.isBlank()) SearchKeywords.from(game) else SearchKeywords.manual(manualQuery))
                val found = mutableListOf<ShinnkuFile>()

                val words = relevanceWordsOf(keywords)
                var failed = 0
                for (kw in keywords) {
                    // 已经够多就不再打了 —— 省请求也省用户等待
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
                        append("真红小站没有找到该游戏的资源。")
                        // 把试过的名字列出来 —— 用户能据此判断是别名不够还是真没有
                        if (keywords.isNotEmpty()) {
                            append("\n已尝试：")
                            append(keywords.joinToString("、"))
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

    /**
     * 鲲网盘：登录后升级为官方接口（含提取码/解压密码）。
     *
     * ## ★ 已停用 officialResourcesFor（用户报的 API Key 报错）
     *
     * 用户报：
     * > 鲲galgame 的网盘资源点击下载一些会爆之前那个报错
     * > （HTTP 500: 未提供API Key，请在请求头 X-API-Key 或 URL 参数 token 中提供）
     *
     * 根因：`officialResourcesFor` 会去请求
     * ```
     * GET /api/galgame/{id}/resource/all?galgameId={id}
     * ```
     * 实测这个接口**已经下线/改成需要 API Key**：
     * ```
     * 不带 Cookie → {"code":205,"message":"用户登录失效"}
     * 带 Cookie   → {"code":205,"message":"用户登录失效"}
     * ```
     * 部分时段它返回 500 + "未提供API Key"。
     *
     * 这个接口的响应体原文会被 `fetchWithCookies` 抛成 IOException，
     * 然后经 catch 变成 `kungalError` 显示给用户 —— 就是用户看到的那段 JSON。
     *
     * ## 为什么直接停用而不是"加个 API Key"
     * 1. 鲲galgame 没有公开的 API Key 申请渠道（那是内部/商业授权）
     * 2. 网页抓取路径（`/galgame/resource?keywords=`）**一直可用**，
     *    它已经能拿到标题、链接、提取码
     * 3. 官方接口唯一的增量是"解压密码"和"更多字段"，
     *    为这个增量去依赖一个随时变的服务不值得
     *
     * 所以现在只走网页抓取。登录状态仍然有用 —— 它让网页返回更完整的结果。
     */
    fun searchKungal() {
        val game = detail ?: return
        diskJob?.cancel()
        diskJob = viewModelScope.launch {
            kungalResources = emptyList()
            kungalSearched = false
            kungalLoading = true
            kungalError = null
            kungalOfficial = false
            try {
                // 别名优先级列表 —— 见 SearchKeywords 的类注释。
                // 旧实现只试 chineseName/name 两个且"非空就 break"，
                // 这是用户报"搜不到资源"的直接原因。
                val keywords = (if (manualQuery.isBlank()) SearchKeywords.from(game) else SearchKeywords.manual(manualQuery))
                val found = mutableListOf<KungalResource>()

                val words = relevanceWordsOf(keywords)
                var failed = 0
                for (kw in keywords) {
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
                        append("鲲 galgame 没有找到该游戏的网盘资源。")
                        if (keywords.isNotEmpty()) {
                            append("\n已尝试：")
                            append(keywords.joinToString("、"))
                        }
                    }
                }
                // 官方接口已下线，不再尝试升级。
                // kungalOfficial 保持 false，界面会提示"登录可拿到更全数据"
                // 这句文案现在也要改 —— 见 ResourceSection。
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

    private suspend fun officialResourcesFor(
        ssr: List<KungalResource>,
        cookies: String,
    ): List<KungalResource>? = try {
        val id = KungalApi.galgameIdOf(ssr.first().id) ?: return null
        KungalApi.officialResources(id, cookies)
    } catch (e: Exception) {
        null
    }

    /** SearchGal:一次 27+ 站,结果按平台流式返回 */
    fun searchMoreSites() {
        val game = detail ?: return
        sitesJob?.cancel()
        sitesJob = viewModelScope.launch {
            sgPlatforms = emptyList()
            sgSearched = false
            sgLoading = true
            sgError = null
            sgProgress = null
            try {
                // 与另外两处搜索同一套别名策略（见 SearchKeywords 类注释）。
                //
                // ## SearchGal 的特殊之处
                // 它一次请求就横扫 27+ 个站，所以"每个别名一轮"的代价
                // 比另两个 API 高得多（一轮 = 27 个站同时打）。
                //
                // 但正因为横扫 27 站，**换了别名往往能捞到全新的平台**
                // —— 不同站点的命名习惯差异极大（日文站用原名、
                // 汉化站用中文名、英文站用罗马字）。
                //
                // SearchGal 一次请求就横扫 27+ 个站。不能因为第一轮有一条
                // 不相关结果就停止，也不能把全部别名无限串行请求；最多尝试前三个
                // 高优先级关键词，并在已经收集到足够的相关结果时提前结束。
                val keywords = (if (manualQuery.isBlank()) SearchKeywords.from(game) else SearchKeywords.manual(manualQuery))
                val relevanceWords = relevanceWordsOf(keywords)
                val byName = LinkedHashMap<String, SearchGalPlatform>()
                var totalRelevant = 0

                var failed = 0
                for (kw in keywords) {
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
                        append("27+ 个资源站都没有找到该游戏。")
                        if (keywords.isNotEmpty()) {
                            append("\n已尝试：")
                            append(keywords.joinToString("、"))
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

    /**
     * 把一次搜索得到的平台结果并入累加表。
     *
     * ## 为什么按 items 去重而不是整平台替换
     * 别名 A 可能搜到某平台第 1 页，别名 B 搜到第 1 页的另一批。
     * 整体替换会让后一个别名把前一个的结果冲掉 —— 用户只看到最后一次的结果。
     *
     * 去重键用 `url`（发布页链接），它比 `name` 更唯一：
     * 同一个资源在不同别名下可能显示不同标题，但 URL 是同一个。
     */
    private fun mergePlatform(
        into: LinkedHashMap<String, SearchGalPlatform>,
        p: com.galstruo.app.data.searchgal.SearchGalPlatform,
    ) {
        val old = into[p.name]
        into[p.name] = if (old == null) {
            p
        } else {
            old.copy(
                items = (old.items + p.items).distinctBy { it.url },
            )
        }
    }

    // ---- 直链下载:把权限申请与智能归档的编排留在 VM,界面只负责显示 ----

    /**
     * 解析一条资源站结果里的网盘链接，解析成功后直接开始下载。
     *
     * ## 为什么放在 VM
     * 解析是网络操作 + 要更新界面状态（解析中 / 失败原因），
     * 塞在 Composable 里会让重组时重复触发。
     *
     * ## 流程
     * 1. 从 URL 里尝试提取提取码（很多链接形如 `...?pwd=abcd` 或 `.../xxx?password=abcd`）
     * 2. 调 [NetdiskResolver] 解析成直链
     * 3. 用直链构造一个 [ShinnkuFile] 交给现有的 [DownloadManager]
     *
     * ## 为什么复用 ShinnkuFile
     * 下载管理器只认这个类型，而它的字段（fileName / url / type）正好够用。
     * 为网盘再引入一个类型会让 DownloadManager、下载页、归档逻辑全部要改一遍，
     * 收益为零。
     */
    override fun resolveAndDownload(item: com.galstruo.app.data.searchgal.SearchGalItem) {
        if (netdiskResolving != null) return   // 已经在解析别的了

        resolutionJob = viewModelScope.launch {
            netdiskResolving = item.name
            netdiskError = null
            pendingLoginPan = null
            try {
                // SearchGal 有时直接返回 .7z/.zip 分卷文件。它不是详情页，
                // 必须直接交给下载器，不能再让 WebView 抓一次。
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

                // ============================================================
                // ★ 第 0 步：这条链接是「网盘分享页」还是「资源站详情页」
                // ============================================================
                //
                // ## 用户的需求（问题 5 的真实范围）
                // > 我说的网盘应用内解析指的是 searchgal 的那二十多个盘
                // > （各种自建站） 我需要让这些盘全能在应用内解析
                //
                // 实测（2026-12，把 SearchGal 返回的全部 16 个 host 逐个抓一遍）：
                // 只有 3 个是直链文件站（catcat.cloud / nullcloud.top / shinnku.com，
                // 后者已有专用通道），**13 个是各自的 SPA 详情页**：
                // ```
                // game.sakugal.one   静态 HTML 里 0 个下载链接
                // www.galzy.moe      只有"下载"按钮文字，链接在 JS 里
                // playzip.com        0 个可见 API（全在 bundle 里）
                // inarigal.com       Nuxt，61 个 chunk 要执行
                // nysoure.com        403（要特定 UA/Referer）
                // ```
                // 这些页面**没有静态链接可抓**，任何"写死正则"的方案都必然失效。
                //
                // 所以分两条路：
                // - 已经是网盘分享页（Pan.of 认得）→ 直接解析
                // - 不是 → 用隐藏 WebView 渲染它，从渲染后的 DOM 里提取下载链接
                //   （口径与理由见 ResourcePageExtractor）
                //
                // ## 为什么用 Pan.of 而不是 canResolve
                // 两者回答不同问题：
                // - `canResolve` = 「我们有本地解析器吗」
                // - `Pan.of != OTHER` = 「这条 URL 是不是网盘分享页」
                // 这里要的是后者。MEGA / GDrive 链接是网盘分享页（该去提取），
                // 但我们没有它们的本地解析器 —— 用 canResolve 会把它误判成"详情页"。
                val panOfItem = NetdiskResolver.Pan.of(item.url)
                val isNetdiskShare = panOfItem != NetdiskResolver.Pan.OTHER

                var shareUrl = item.url

                if (!isNetdiskShare) {
                    // ---- 详情页：先渲染再提取 ----
                    netdiskMessage = "正在打开资源页提取下载链接…"
                    val extracted = com.galstruo.app.data.searchgal.ResourcePageExtractor.extract(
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
                    if (chosen.kind !=
                        com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink.Kind.NETDISK
                    ) {
                        startExtractedDownload(chosen, item.name)
                        return@launch
                    }

                    shareUrl = chosen.url
                    netdiskMessage = "提取到 ${extracted.size} 条链接，正在解析…"
                }

                val pwd = extractPassword(shareUrl)
                val result = NetdiskResolver.resolve(shareUrl, pwd)

                ensureActive()
                result.fold(
                    onSuccess = { link ->
                        val name = link.fileName
                            .takeIf { it.isNotBlank() && it != "未命名文件" }
                            ?: item.name

                        // ============================================================
                        // 把解析出的请求头一起交给下载器
                        // ============================================================
                        //
                        // 网盘直链不是裸 URL 就能下：
                        // - 蓝奏云不带 Referer 会返回 HTML 而不是文件
                        // - 百度不用 netdisk 前缀的 UA 直接 403
                        //
                        // 所以这里必须把 referer / userAgent / cookie 全部传下去。
                        // 少传一个，下载下来的可能是 4KB 的网页 —— 而且用户会以为成功了。
                        val headers = buildMap {
                            link.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
                            link.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
                            link.cookie?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                        }

                        netdiskMessage = "开始下载 $name"
                        runCatching {
                            DownloadManager.startDirect(
                                url = link.directUrl,
                                fileName = name,
                                typeLabel = "网盘",
                                headers = headers,
                                // 把"从哪个游戏下载的"一起带进去 ——
                                // 下载页要靠这个跳回详情，游戏库要靠这个关联条目
                                gid = gid,
                                gameName = seed().name,
                                gameCover = seed().coverUrl,
                            )
                        }.onFailure { netdiskError = "下载启动失败：${it.message}" }
                    },
                    onFailure = { e ->
                        // ============================================================
                        // 需要登录：不是"失败"，是"用户能做点什么"
                        // ============================================================
                        //
                        // 这两类错误的处理必须分开：
                        // - 链接失效 / 提取码错 → 用户只能放弃或改提取码
                        // - 需要登录 → 点一下登录就好了
                        //
                        // 混在一起会让用户以为资源坏了。所以 NeedLogin 单独拎出来，
                        // 写进 pendingLoginPan 让 UI 弹出带圆角的登录引导框。
                        val need = findNeedLogin(e)
                        if (need != null) {
                            pendingLoginPan = need.pan
                            netdiskError = null
                        } else {
                            netdiskError = e.message ?: "解析失败"
                        }
                    },
                )
            } catch (e: Exception) {
                ensureActive()
                val need = findNeedLogin(e)
                if (need != null) {
                    pendingLoginPan = need.pan
                    netdiskError = null
                } else {
                    netdiskError = e.message ?: "解析异常"
                }
            } finally {
                if (isActive) netdiskResolving = null
            }
        }
    }

    /**
     * 把从资源站详情页里提取到的**直链 / 磁力**直接交给下载器。
     *
     * ## 为什么不走 NetdiskResolver
     * `NetdiskResolver` 的职责是「网盘分享页 → 直链」。
     * 这里拿到的已经是直链（`.7z` 文件 URL）或磁力链接，
     * 再丢给 `resolve()` 会被判成 `Pan.OTHER` 然后失败 —— 那是白跑一趟。
     *
     * ## 磁力链接为什么要单独说清楚
     * 本项目的 [DownloadManager] 是 HTTP 下载器，**不支持 BT**。
     * 所以磁力链接只能交给系统（如果有 BT 客户端）或提示用户复制。
     * 假装能下才是真的坑 —— 用户等半天发现什么都没发生。
     *
     * ## 为什么直链要带 Referer
     * 资源站的直链普遍有防盗链：不带 Referer 会返回 403 或一个 HTML 页面。
     * 用户看到的会是"下载完成了但文件是 4KB"，而且他不会知道原因。
     * 所以把来源页 URL 作为 Referer 传下去。
     */
    private suspend fun startExtractedDownload(
        link: com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink,
        fallbackName: String,
    ) {
        when (link.kind) {
            com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink.Kind.P2P -> {
                // BT / ed2k 交给系统或用户手动处理。
                // 检出哪个能接就跳过去；都不行就复制到剪贴板并说清楚。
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
                // 直链：文件名优先从 URL 末段取，取不到用作品名
                val fromUrl = runCatching {
                    android.net.Uri.decode(
                        android.net.Uri.parse(link.url).lastPathSegment.orEmpty()
                    )
                }.getOrDefault("")
                val name = fromUrl.takeIf { it.isNotBlank() && it.contains('.') }
                    ?: (link.label.takeIf { it.isNotBlank() } ?: fallbackName)

                netdiskMessage = "开始下载 $name"
                // Referer 用链接自身所属的站——防盗链校验的是"从哪来"
                val referer = runCatching {
                    val u = java.net.URI(link.url)
                    "${u.scheme}://${u.host}/"
                }.getOrNull()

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
                        gid = gid,
                        gameName = seed().name,
                        gameCover = seed().coverUrl,
                    )
                }.onFailure { netdiskError = "下载启动失败：${it.message}" }
            }
        }
    }

    /**
     * 从异常链里找 NeedLogin。
     *
     * 为什么要递归找：解析器内部可能把 NeedLogin 包在别的异常里
     * （比如 `Result.failure` 再被 `runCatching` 套一层），
     * 只看最外层会漏掉。
     */
    private fun findNeedLogin(e: Throwable?): com.galstruo.app.data.netdisk.NeedLogin? {
        var cur = e
        var guard = 0
        while (cur != null && guard < 8) {
            if (cur is com.galstruo.app.data.netdisk.NeedLogin) return cur

            // ============================================================
            // 光鸭：它抛的是 NetdiskResolver.NeedLoginException（带 panKey），
            // 不是老的 NeedLogin 数据类。这里做一次适配，
            // 这样 UI 的登录引导框对光鸭同样生效。
            // ============================================================
            if (cur is com.galstruo.app.data.netdisk.NetdiskResolver.NeedLoginException) {
                val pan = com.galstruo.app.data.netdisk.NetdiskLogin.Pan.entries
                    .firstOrNull { it.panKey == cur.panKey }
                if (pan != null) {
                    // NeedLogin 期望的是一个 pan + 原因，按它的构造签名填
                    return com.galstruo.app.data.netdisk.NeedLogin(pan)
                }
            }

            cur = cur.cause
            guard++
        }
        return null
    }

    /**
     * 下载一条鲲galgame 的网盘资源。
     *
     * ## 为什么需要单独一个入口
     * `KungalResource.links` 在列表接口里**是空的** —— 链接要另外调
     * `GET /galgame/resource/{id}` 抓 HTML 才拿得到。
     *
     * 所以「点下载」实际是两步：
     * 1. 拉这条资源的详情页，从 HTML 里提取网盘链接（含提取码）
     * 2. 拿第一个链接去 `NetdiskResolver.resolve()` 换直链，交给下载器
     *
     * 任一步失败都要给**具体原因**，不能"点了没反应"。
     */
    override fun downloadKungalResource(item: com.galstruo.app.data.kungal.KungalResource) {
        if (netdiskResolving != null) return   // 已经在解析别的了

        resolutionJob = viewModelScope.launch {
            netdiskResolving = item.title
            netdiskError = null
            pendingLoginPan = null
            try {
                // ---- 第 1 步：拿链接 ----
                val links = if (item.links.isNotEmpty()) {
                    item.links
                } else {
                    runCatching {
                        com.galstruo.app.data.kungal.KungalApi.resourceLinks(item.id)
                    }.getOrElse { e ->
                        // 直接用 KungalApi 抛出的可读原因（它已经把
                        // "需要登录"/"资源打不开"/"服务端异常" 分开了）。
                        // 不再套一层"拿不到链接：" —— 那会把具体原因埋掉。
                        ensureActive()
                        netdiskError = e.message ?: "拿不到这条资源的下载链接"
                        return@launch
                    }
                }

                ensureActive()
                if (links.isEmpty()) {
                    netdiskError = "这条资源没有可用的下载链接（可能已被删除或需要鲲galgame 登录）"
                    return@launch
                }

                // 优先选能识别的网盘链接（有些是纯说明页，解析不了）
                val usable = links.filter {
                    com.galstruo.app.data.netdisk.NetdiskResolver.canResolve(it)
                }
                val target = chooseShare(usable.ifEmpty { links }) ?: return@launch

                // ---- 第 1.5 步：这个网盘能不能自动解析出直链 ----
                //
                // ## 用户报的 bug：「光鸭盘下载还是报错，显示其他网盘不能自动下载」
                //
                // 根因：GUANGYA 被写在 `-> false` 这一支里 ——
                // 于是光鸭盘**永远**被判成「不能自动下载」，直接走错误分支，
                // 连试都不试。而实际上 GuangyaResolver 早就实现了
                // share_code → access_token → 文件列表 → 下载直链 的完整链路。
                //
                // 这是当初接入光鸭时漏删的一行。现在改正：判定交给
                // NetdiskResolver.canResolve(target) —— 它按 URL 宿主域名
                // 判断有没有对应 resolver，而不是在这里硬编码一份名单
                // （两份名单必然会不同步，这个 bug 就是证明）。
                //
                // ## 仍然不能自动下载的
                // - NEKOGAL：只提供分享页，没有公开的直链 API
                // - OTHER：未知网盘
                // - 那几个登记了 `Pan` 但**没有解析器**的盘（飞集/彩云/移动/
                //   联通/OneDrive/GDrive/城通/MEGA）—— `canResolve` 现在对它们
                //   返回 false，不再骗用户说有下载能力。
                val pan = com.galstruo.app.data.netdisk.NetdiskResolver.Pan.of(target)
                val autoResolvable = com.galstruo.app.data.netdisk.NetdiskResolver.canResolve(target)
                if (!autoResolvable) {
                    // 文案要**说清下一步该做什么**，不能只说"不能下载"。
                    // 不同网盘的原因不同，处理方式也不同。
                    netdiskError = when (pan) {
                        com.galstruo.app.data.netdisk.NetdiskResolver.Pan.NEKOGAL ->
                            "NekoGal 分享站只提供分享页，没有公开的直链接口，App 内取不到文件。" +
                                "请点这条资源右边的「链接」，在浏览器里打开后手动下载。"

                        com.galstruo.app.data.netdisk.NetdiskResolver.Pan.OTHER ->
                            "认不出这个链接是哪个网盘。它可能不是分享链接，或者是还没支持的网盘。" +
                                "请点这条资源右边的「链接」，在浏览器里打开后手动保存。"

                        else ->
                            "${pan.label}还没有内置解析器，App 内取不到直链。" +
                                "请点这条资源右边的「链接」，在浏览器里打开后手动保存。" +
                                "（如果你自建了 netdisk-fast-download 解析服务，" +
                                "可以在设置页填上地址再回来试）"
                    }
                    return@launch
                }

                // ---- 第 2 步：解析 + 下载 ----
                // 提取码从资源自带的 code 字段取（比从 URL 猜更准）
                val pwd = item.code.takeIf { it.isNotBlank() }
                    ?: extractPassword(target)

                val result = com.galstruo.app.data.netdisk.NetdiskResolver.resolve(target, pwd)

                ensureActive()
                result.fold(
                    onSuccess = { link ->
                        val name = link.fileName
                            .takeIf { it.isNotBlank() && it != "未命名文件" }
                            ?: item.title

                        val headers = buildMap {
                            link.referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
                            link.userAgent?.takeIf { it.isNotBlank() }?.let { put("User-Agent", it) }
                            link.cookie?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                        }

                        netdiskMessage = "开始下载 $name"
                        runCatching {
                            DownloadManager.startDirect(
                                url = link.directUrl,
                                fileName = name,
                                typeLabel = "网盘",
                                headers = headers,
                                // 把"从哪个游戏下载的"一起带进去 ——
                                // 下载页要靠这个跳回详情，游戏库要靠这个关联条目
                                gid = gid,
                                gameName = seed().name,
                                gameCover = seed().coverUrl,
                            )
                        }.onFailure { netdiskError = "下载启动失败：${it.message}" }
                    },
                    onFailure = { e ->
                        val need = findNeedLogin(e)
                        if (need != null) {
                            pendingLoginPan = need.pan
                        } else {
                            netdiskError = e.message ?: "解析失败"
                        }
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                // 协程取消不是错误 —— 原样抛出去，别写成 netdiskError
                throw e
            } catch (e: Exception) {
                ensureActive()
                // 这里也要过一遍 findNeedLogin：`resolve()` 之外的地方
                // 也可能抛 NeedLoginException（例如 GuangyaResolver 直接抛），
                // 漏掉这一步用户只会看到一句"下载失败"而不知道该去登录。
                val need = findNeedLogin(e)
                if (need != null) {
                    pendingLoginPan = need.pan
                } else {
                    netdiskError = e.message ?: "下载失败"
                }
            } finally {
                if (isActive) netdiskResolving = null
            }
        }
    }

    /**
     * 从分享链接里抽提取码。
     *
     * 常见形式：
     * - `https://pan.quark.cn/s/xxxx?pwd=1234`
     * - `https://pan.baidu.com/s/xxx?pwd=abcd`
     * - `https://wwi.lanzoup.com/xxxx`  （蓝奏云密码在页面里，URL 没有）
     * - 有些站把提取码写在标题里，形如 `[abcd]`
     *
     * 抽不到就返回 null —— 传空串会被解析器当成"有密码但为空"，反而失败。
     */
    private fun extractPassword(url: String): String? {
        val patterns = listOf(
            Regex("""[?&](?:pwd|password|code|passcode|extract)=([A-Za-z0-9]{2,12})"""),
            Regex("""提取码[:：\s]*([A-Za-z0-9]{4,8})"""),
            Regex("""\[([A-Za-z0-9]{4,8})]"""),
        )
        for (p in patterns) {
            val m = p.find(url)
            if (m != null) return m.groupValues[1]
        }
        return null
    }

    /** 正在解析的条目标题，null 表示空闲 */
    override var netdiskResolving by mutableStateOf<String?>(null)
        private set

    /** 解析失败的提示 */
    override var netdiskError by mutableStateOf<String?>(null)
        private set

    /** 解析成功 / 已开始的提示 */
    override var netdiskMessage by mutableStateOf<String?>(null)

    /**
     * 解析时发现需要登录的网盘 —— UI 据此弹出圆角登录引导框。
     *
     * 单独一个状态而不是塞进 netdiskError：这两件事的**用户动作完全不同**。
     * 错误 = 换个链接；需要登录 = 点一下登录。混着显示用户会以为是资源坏了。
     */
    override var pendingLoginPan by mutableStateOf<com.galstruo.app.data.netdisk.NetdiskLogin.Pan?>(null)

    /**
     * 契约实现：SearchGal 结果的相关性判定词。
     *
     * 取月幕的 `name` + `chineseName` —— 与改造前 `SearchGalSection.relevanceWords`
     * 的取法完全一致（那个私有函数已经删掉，逻辑搬到这里）。
     *
     * 用 `derivedStateOf` 的语义手写 `get()`：`detail` 是 Compose state，
     * 读它会自动建立依赖，`detail` 变化时用到这个属性的 Composable 会重组。
     * 不需要额外的 memo —— 名字列表最长 2 项，重算成本可以忽略。
     */
    override val relevanceWords: List<String>
        get() {
            val d = detail ?: return emptyList()
            // 相关性过滤必须和实际搜索使用同一套别名；否则用英文/日文别名
            // 搜到的正确资源会被 UI 当成“不相关”隐藏。
            return relevanceWordsOf(if (manualQuery.isBlank()) SearchKeywords.from(d) else SearchKeywords.manual(manualQuery))
        }

    override fun clearPendingLogin() {
        pendingLoginPan = null
    }

    override fun clearNetdiskMessage() {
        netdiskError = null
        netdiskMessage = null
    }

    /**
     * 开始下载前先要通知权限(安卓 13+)与存储权限(安卓 9 及以下)。
     * 权限被拒绝也不阻塞下载 —— 只是看不到进度通知而已,
     * 所以这里**不等待授权结果**,把「要不要弹权限框」交给界面(界面持有 Activity)。
     */
    fun startShinnkuDownload(file: ShinnkuFile, context: android.content.Context) {
        val needsNotif = android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (needsNotif) {
            // 权限申请由界面的 launcher 处理;这里直接下载,只是没有通知
            runCatching { DownloadManager.start(file, gid = gid, gameName = seed().name, gameCover = seed().coverUrl) }
        } else {
            DownloadManager.start(file, gid = gid, gameName = seed().name, gameCover = seed().coverUrl)
        }
    }

    /**
     * 契约实现：不接收 Context 的版本。
     *
     * ## 为什么接口里不传 Context
     * 接口是给两个宿主共用的（月幕页 / NextMoe 页）。传 Context 会让
     * NextMoe 侧的实现也不得不去 `LocalContext.current` 再转手递进来 ——
     * 而 Context 本来就能从 `GalAetherApp.appContext` 拿到，
     * 且下载动作只会用到 Application context（不涉及 UI）。
     *
     * 保留带 Context 的重载是为了不破坏既有调用点：
     * 那个参数本来只用于检查 `POST_NOTIFICATIONS` 权限，
     * 而权限检查的结果只影响"有没有通知"，不影响下载本身。
     */
    override fun startShinnkuDownload(file: ShinnkuFile) {
        startShinnkuDownload(file, appContext)
    }

    /** 下载完成后的动作:APK 直接装,其它交给智能归档(复制/解压) */
    fun onDownloadDone(
        file: ShinnkuFile,
        task: com.galstruo.app.data.download.DownloadTask,
        context: android.content.Context,
    ) {
        if (file.type == com.galstruo.app.data.shinnku.VersionType.APK) {
            com.galstruo.app.data.archive.SmartArchive.installApk(
                context, DownloadManager.fileOf(task)
            )
        } else {
            android.widget.Toast.makeText(
                context,
                "${file.fileName} 已下载完成,可在「下载」页处理",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    /** 契约实现：Context 走 Application */
    override fun onDownloadDone(
        file: ShinnkuFile,
        task: com.galstruo.app.data.download.DownloadTask,
    ) {
        onDownloadDone(file, task, appContext)
    }

    companion object {
        /**
         * 搜索命中多少条就停止尝试下一个别名。
         *
         * ## 为什么是 20
         * - 太少（如 5）：一个别名搜到 5 条就停，会漏掉别的别名里的资源
         * - 太多（如 50）：会把整个别名列表跑完，请求数翻几倍，用户等不起
         *
         * 20 条约等于"够用户挑了"的量，同时把最坏情况控制在
         * 6 个别名 × 每个 1 次请求 = 6 次（命中即提前结束）。
         */
        private const val TARGET_HITS = 20
    }
}
