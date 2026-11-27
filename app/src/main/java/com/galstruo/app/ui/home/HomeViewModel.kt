package com.galstruo.app.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.local.FavoriteStore
import com.galstruo.app.data.local.HistoryStore
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 首页状态机。
 *
 * 三件事必须在这里做掉(不能留给界面层):
 * 1. **一票否决过滤** —— 任何列表入口都过一遍,否则总有页面会漏;
 * 2. **NSFW 过滤** —— 随机接口不返回 restricted 字段,只能逐个查详情(拿缓存兜底);
 * 3. **猜你喜欢的会社反查** —— 基于收藏/历史,失败静默。
 */
class HomeViewModel : ViewModel() {

    var latest by mutableStateOf<List<GameItem>>(emptyList())
        private set

    /** 今日推荐(随机接口数据;关闭 NSFW 时已逐个查详情过滤) */
    var daily by mutableStateOf<List<GameItem>>(emptyList())
        private set

    /** 猜你喜欢(按收藏/历史的制作会社推荐) */
    var forYou by mutableStateOf<List<GameItem>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set
    var dailyLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var dailyJob: Job? = null
    private var lastShowNsfw: Boolean? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                latest = YmgalRepository.latest(30)
                    .filterNot { isVetoed(it) }
            } catch (e: Exception) {
                error = e.message ?: "网络异常"
            } finally {
                loading = false
            }
            loadForYou()
        }
    }

    /** 今日推荐:首次进入/NSFW 开关变化时换一批(已加载则不重复请求) */
    fun rollDaily(showNsfw: Boolean) {
        if (daily.isNotEmpty() && lastShowNsfw == showNsfw) return
        doRoll(showNsfw)
    }

    /** 「换一批」按钮:强制重新随机 */
    fun rerollDaily(showNsfw: Boolean) = doRoll(showNsfw)

    private fun doRoll(showNsfw: Boolean) {
        lastShowNsfw = showNsfw
        dailyJob?.cancel()
        dailyJob = viewModelScope.launch {
            dailyLoading = true
            try {
                daily = collectDaily(showNsfw)
            } catch (e: Exception) {
                daily = emptyList()
            } finally {
                dailyLoading = false
            }
        }
    }

    /**
     * 今日推荐:目标凑满 8 部,三级来源保证不空:
     * 1. 随机池最多抽 4 轮(关 NSFW 时逐个查详情过滤 —— 池子里限制级多,查完常所剩无几);
     * 2. 还不够 → 用最近发行的补齐(发行区间接口自带 restricted 标记,不用查详情,稳定有结果);
     * 3. 仍不够 → 有多少给多少,界面会显示提示而不是空白。
     */
    private suspend fun collectDaily(showNsfw: Boolean): List<GameItem> {
        val picked = mutableListOf<GameItem>()
        val seen = mutableSetOf<Long>()
        var rounds = 0
        while (picked.size < 8 && rounds < 4) {
            rounds++
            val batch = runCatching { YmgalRepository.random(8) }.getOrDefault(emptyList())
                .filter { seen.add(it.gameId) }
                .filterNot { isVetoed(it) }
            picked += if (showNsfw) batch else filterSafe(batch)
        }
        if (picked.size < 8) {
            runCatching {
                val fill = YmgalRepository.latest(45)
                    .filter { seen.add(it.gameId) }
                    .filterNot { isVetoed(it) }
                    .let { if (showNsfw) it else it.filterNot { g -> g.restricted } }
                    .shuffled()
                    .take(8 - picked.size)
                picked += fill
            }
        }
        return picked
    }

    /**
     * 随机接口不返回限制级标记:关闭 NSFW 时逐个查详情过滤。
     * 查失败的**一并排除** —— 宁可选不满,也不能越界。
     */
    private suspend fun filterSafe(items: List<GameItem>): List<GameItem> = coroutineScope {
        items.map { item ->
            async { item to runCatching { YmgalRepository.detail(item.gameId) } }
        }.awaitAll()
            .filter { (_, r) -> r.getOrNull()?.restricted == false }
            .map { (item, _) -> item }
    }

    /**
     * 猜你喜欢:取收藏/最近浏览/游戏库里的游戏,反查制作会社,推荐同会社其他作品。
     * 三路都用 gid → 会社名,失败静默(这是加分项,不该阻塞首页)。
     */
    private suspend fun loadForYou() {
        forYou = try {
            val seeds = (
                LibraryStore.entries.value.take(2).map { it.gid } +
                    FavoriteStore.favorites.value.take(2).map { it.gid } +
                    HistoryStore.history.value.take(2).map { it.gid }
                ).distinct()
            val seen = (
                LibraryStore.entries.value.map { it.gid } +
                    FavoriteStore.favorites.value.map { it.gid } +
                    HistoryStore.history.value.map { it.gid }
                ).toSet()
            val orgs = seeds.take(4).mapNotNull { orgOf(it) }.distinct().take(2)
            orgs.flatMap { org -> runCatching { YmgalRepository.search(org, 1) }.getOrNull()?.result.orEmpty() }
                .distinctBy { it.gameId }
                .filter { it.gameId !in seen }
                .filterNot { isVetoed(it) }
                .take(10)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 用游戏名搜索该游戏条目,拿到制作会社(没有/是"默认机构"时返回 null) */
    private suspend fun orgOf(gid: Long): String? = try {
        val name = LibraryStore.find(gid)?.name
            ?: FavoriteStore.favorites.value.find { it.gid == gid }?.name
            ?: HistoryStore.history.value.find { it.gid == gid }?.name
            ?: return null
        YmgalRepository.search(name, 1).result.orEmpty()
            .firstOrNull { it.gameId == gid }?.orgName
            ?.takeUnless { it == "默认机构" }
    } catch (e: Exception) {
        null
    }

    /** 一票否决:命中任一被否决标签就排除(纯爱党的硬过滤) */
    private fun isVetoed(item: GameItem): Boolean {
        val vetoed: Set<String> = VetoStore.tags.value
        if (vetoed.isEmpty()) return false
        return RadarEngine.fromItem(item).effective.any { it.label in vetoed }
    }
}

/** 供界面层复用:从 GameItem 取雷达标签(纯函数,无 IO) */
fun radarTagsOf(item: GameItem): List<ContentTag> = RadarEngine.fromItem(item).effective.toList()
