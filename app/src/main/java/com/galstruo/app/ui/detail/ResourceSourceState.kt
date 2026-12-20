package com.galstruo.app.ui.detail

import com.galstruo.app.data.kungal.KungalResource
import com.galstruo.app.data.netdisk.NetdiskLogin
import com.galstruo.app.data.searchgal.SearchGalPlatform
import com.galstruo.app.data.searchgal.ResourcePageExtractor.ExtractedLink
import kotlinx.coroutines.ensureActive
import com.galstruo.app.data.shinnku.ShinnkuFile

class ResourceLinkChoice(
    val options: List<ExtractedLink>,
) {
    val answer = kotlinx.coroutines.CompletableDeferred<ExtractedLink?>()
}

/**
 * 资源区的**数据契约** —— 把 [ResourceSection] 与 [GameDetailViewModel] 解耦。
 *
 * ## 为什么需要这一层（问题 9 的根因）
 *
 * 用户原话：
 * > nextmoe的资源页面没有月幕资源页那种资源下载，而且还显示月幕还没收录
 * > 这件作品，所以暂时没有下载。我需要直链 网盘 更多站这三种下载方式
 * > 和月幕资源页一样的排版（照搬）出现在 nextmoe 资源页面
 *
 * 现状是两个详情页各有一套资源区：
 *
 * | | 月幕页 | NextMoe 页 |
 * |---|---|---|
 * | 实现 | `ResourceSection`（三 tab：直链/网盘/更多站） | `NextMoeResourceSection`（只有鲲galgame） |
 * | 搜索按钮 | 有「查找资源」一次搜三个源 | 无 |
 * | 引擎标注 | 有（`EngineTagParser`） | 无 |
 * | 一键解析下载 | 有（`NetdiskResolver` 全链路） | 只有「复制链接」 |
 *
 * 根因不是"忘了写"，而是 `ResourceSection(vm: GameDetailViewModel, ...)`
 * 硬依赖那个 ViewModel —— 而它的构造需要 `gid: Long`。
 * NextMoe 页没有月幕 gid，所以**物理上无法复用**。
 *
 * ## 这一层抽取的依据
 *
 * 我把 `ResourceSection.kt` 里三个 tab 对 `vm` 的引用全列了一遍
 * （`grep -o 'vm\.[a-zA-Z]*'`），一共 24 处，其中**真正需要 gid 的一个都没有**：
 * 三个数据源（真红小站 / 鲲galgame / SearchGal）都是**纯关键词搜索**，
 * 键是作品名，不是 gid。
 *
 * 用到 gid 的只有资源区**之后**的「补丁/存档/攻略」（`AttachmentStore.forGame(gid)`），
 * 那部分留在原位，不进这个接口。
 *
 * 所以这个接口只描述「三个来源的搜索状态 + 动作」，任何宿主都能实现：
 * - 月幕页 → [GameDetailViewModel]（已有 gid，行为完全不变）
 * - NextMoe 页 → [NextMoeResourceHost]（只有名字，没有 gid）
 *
 * ## 为什么用接口而不是 data class 传参
 *
 * 传一个 `data class ResourceState(...)` 快照也能渲染，但三个 tab 里有点击动作
 * （重试、下载、解析），动作需要写回状态。用快照就要把状态提到调用方，
 * 而调用方是 Composable —— 那等于把 ViewModel 的职责塞进 UI，重组时状态会丢。
 *
 * 接口让 ViewModel 继续持有可变状态，UI 只读 + 发动作，与改造前完全一致。
 *
 * ## 属性全部是 `val`
 *
 * 状态由实现方（ViewModel）改，UI 只读。写成 `var` 会让 UI 有机会直接改状态，
 * 那会把「谁负责状态」这件事搞乱 —— 而这个代码库里所有状态变更都已经
 * 收在 ViewModel 的 `private set` 后面了，接口没理由放松它。
 */
interface ResourceSourceState {
    var linkChoice: ResourceLinkChoice?

    suspend fun chooseLink(links: List<ExtractedLink>):
        ExtractedLink? {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val options = links.distinctBy { it.url }
        if (options.size <= 1) return options.firstOrNull()
        val prompt = ResourceLinkChoice(options)
        linkChoice = prompt
        return try { prompt.answer.await() } finally {
            if (linkChoice === prompt) linkChoice = null
        }
    }

    suspend fun chooseShare(links: List<String>): String? {
        val link = ExtractedLink.Kind.NETDISK
        return chooseLink(links.map {
            ExtractedLink(it,
                runCatching { java.net.URI(it).host }.getOrNull().orEmpty(), link)
        })?.url
    }


    // ============================================================
    // 来源 1：真红小站（直链）
    // ============================================================

    val resources: List<ShinnkuFile>
    val resourcesLoading: Boolean
    val resourcesError: String?
    val resourcesSearched: Boolean

    // ============================================================
    // 来源 2：鲲galgame（网盘）
    // ============================================================

    val kungalResources: List<KungalResource>
    val kungalLoading: Boolean
    val kungalError: String?
    val kungalSearched: Boolean

    /** 网盘资源是否来自官方接口（登录后才有提取码/解压密码） */
    val kungalOfficial: Boolean

    // ============================================================
    // 来源 3：SearchGal（更多站，27+ 个）
    // ============================================================

    val sgPlatforms: List<SearchGalPlatform>
    val sgLoading: Boolean
    val sgError: String?
    val sgSearched: Boolean

    /** 搜索进度（已完成平台数, 总平台数） */
    val sgProgress: Pair<Int, Int>?

    // ============================================================
    // 网盘解析的共用反馈
    // ============================================================
    //
    // 这三个 + pendingLoginPan 是「点下载之后发生了什么」的**唯一出口**。
    // 上一轮发现 SearchGal 页完全没渲染它们，导致点下载后屏幕一片安静 ——
    // 所以它们必须在契约里，任何实现方都绕不过去。

    /** 正在解析哪条资源（显示 loading 用）。null = 没有在解析 */
    val netdiskResolving: String?
    val netdiskError: String?
    val netdiskMessage: String?

    /** 需要登录的网盘。非 null 时 UI 显示登录引导卡 */
    val pendingLoginPan: NetdiskLogin.Pan?

    /**
     * 用来判断 SearchGal 结果相关性的词（小写、已去重）。
     *
     * ## 为什么这也在契约里
     * SearchGal 会把「名字里含任意词」的结果全返回 —— 一次能带回几百条。
     * 没有相关性判定，用户看到的就是一屏噪音（这是上一轮修过的问题）。
     *
     * 判定需要作品名。月幕页从 `GameDetail`（`name` + `chineseName`）取，
     * NextMoe 页从 `NextMoeWork`（`displayName` + `localizedName`）取。
     * 两边都能提供，所以放进契约。
     */
    val relevanceWords: List<String>

    // ============================================================
    // 动作
    // ============================================================

    /** 一次搜三个来源（对应「查找资源」按钮） */
    fun searchAll(keyword: String = "")

    fun clearPendingLogin()

    fun clearNetdiskMessage()

    /**
     * 下载一条鲲galgame 网盘资源：拉链接 → 解析 → 交给下载器。
     *
     * ## 为什么这个动作在接口里而不是留在 UI
     * `ResourceSection` 的「下载」按钮原本直接调 `vm.downloadKungalResource(res)`。
     * 那条链路（拉 `resourceLinks` → `NetdiskResolver.resolve` → `NetdiskFeedbackBlock`
     * 的状态回写）是**二十多步**的逻辑，包含登录引导、提取码、请求头传递。
     * 把它复制进 NextMoe 页等于复制一份必然漂移的实现。
     */
    fun downloadKungalResource(res: KungalResource)

    /**
     * 解析一条 SearchGal 结果并下载。
     *
     * ## 为什么在契约里
     * 这是「更多站」那一 tab 的下载按钮。它背后是完整的一套链路：
     * 判断是网盘还是详情页 → 详情页要走 WebView 提取 → 直链直接下 →
     * 网盘走 `NetdiskResolver` → 失败时区分「要登录」和「真失败」。
     * 逻辑在 `GameDetailViewModel.resolveAndDownload` 里，二十多步。
     *
     * 不放进契约的话，NextMoe 页的「更多站」tab 就只能有一个不响应的按钮 ——
     * 而用户要的正是「三种下载方式都能用」。
     */
    fun resolveAndDownload(item: com.galstruo.app.data.searchgal.SearchGalItem)

    /** 下载一条真红小站直链资源 */
    fun startShinnkuDownload(file: ShinnkuFile)

    /** 下载完成后的动作（APK 要安装，其它要归档/关联本地游戏） */
    fun onDownloadDone(file: ShinnkuFile, task: com.galstruo.app.data.download.DownloadTask)
}