package com.galstruo.app.ui.discover

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.tags.ContentTag
import com.galstruo.app.data.tags.RadarEngine
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 发现页状态机。
 *
 * 关键设计:**一票否决(Veto)在 ViewModel 层就生效**,不在界面层 ——
 * 否则任何新页面都会漏掉过滤,纯爱党迟早踩一次雷。
 * 同理,「已在我的库里」的条目不会出现在抽卡结果里(否则抽出来都是玩过的)。
 */
class DiscoverViewModel : ViewModel() {

    var monthGames by mutableStateOf<List<GameItem>>(emptyList())
        private set
    var monthLoading by mutableStateOf(false)
        private set
    var monthError by mutableStateOf<String?>(null)
        private set

    var drawn by mutableStateOf<List<GameItem>>(emptyList())
        private set
    var drawLoading by mutableStateOf(false)
        private set

    /** 心情筛:null = 不限 */
    var mood by mutableStateOf<ContentTag?>(null)
        private set

    private var monthJob: Job? = null
    private var drawJob: Job? = null
    private var lastShowNsfw: Boolean? = null

    fun load(showNsfw: Boolean) {
        if (lastShowNsfw == showNsfw && monthGames.isNotEmpty()) return
        lastShowNsfw = showNsfw
        reloadMonth(showNsfw)
        draw(showNsfw)
    }

    /** 切换心情筛(重名会与 Kotlin 的 setMood setter 冲突,所以叫 selectMood) */
    fun selectMood(tag: ContentTag?) {
        mood = tag
    }

    /** 本月新作:取当前自然月,接口窗口 ≤50 天 */
    fun reloadMonth(showNsfw: Boolean) {
        monthJob?.cancel()
        monthJob = viewModelScope.launch {
            monthLoading = true
            monthError = null
            try {
                val ym = java.time.YearMonth.now()
                val all = runCatching { YmgalRepository.month(ym) }.getOrDefault(emptyList())
                monthGames = all
                    .filter { showNsfw || !it.restricted }
                    .filterNot { isVetoed(it) }
                    .sortedByDescending { it.releaseDate.orEmpty() }
                    .take(20)
                if (monthGames.isEmpty()) monthError = "本月没有可显示的作品"
            } catch (e: Exception) {
                monthError = e.message ?: "网络异常"
            } finally {
                monthLoading = false
            }
        }
    }

    /**
     * 抽卡:从随机接口拿 10 部,过滤掉已玩/被否决/心情不符的,取 3 部。
     * 最多抽 3 轮(随机池里 NSFW 很多,关掉后剩得少,一轮经常凑不满)。
     */
    fun draw(showNsfw: Boolean) {
        drawJob?.cancel()
        drawJob = viewModelScope.launch {
            drawLoading = true
            try {
                val inLib = LibraryStore.entries.value.map { it.gid }.toSet()
                val picked = mutableListOf<GameItem>()
                val seen = mutableSetOf<Long>()
                var rounds = 0
                while (picked.size < 3 && rounds < 4) {
                    rounds++
                    val batch = runCatching { YmgalRepository.random(10) }.getOrDefault(emptyList())
                        .filter { seen.add(it.gameId) }
                        .filter { showNsfw || !it.restricted }
                        .filter { it.gameId !in inLib }
                        .filterNot { isVetoed(it) }
                        .filter { matchesMood(it) }
                    picked += batch.take(3 - picked.size)
                }
                drawn = picked
            } catch (e: Exception) {
                drawn = emptyList()
            } finally {
                drawLoading = false
            }
        }
    }

    /** 心情筛:用内容雷达的**列表级粗判**(名字里抓关键词),不准但是免费的 */
    private fun matchesMood(item: GameItem): Boolean {
        val want = mood ?: return true
        return RadarEngine.fromItem(item).effective.contains(want)
    }

    /** 一票否决:命中任一被否决的标签就直接排除 */
    private fun isVetoed(item: GameItem): Boolean {
        val vetoed = VetoStore.tags.value
        if (vetoed.isEmpty()) return false
        val tags = RadarEngine.fromItem(item).effective.map { it.label }
        return tags.any { it in vetoed }
    }
}
