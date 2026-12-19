package com.galstruo.app.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.galstruo.app.data.local.SearchHistoryStore
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import com.galstruo.app.data.search.SearchKeywords
import kotlinx.coroutines.launch

class SearchViewModel : ViewModel() {

    /** 排序方式(月幕接口不支持服务端排序,全部在本地处理) */
    enum class SortOption { DEFAULT, NEWEST, OLDEST, TOP_RATED }

    var keyword by mutableStateOf("")
        private set
    /** 筛选排序后的最终结果(界面显示这份) */
    var results by mutableStateOf<List<GameItem>>(emptyList())
        private set
    /** 未筛选的原始结果(翻页累积),用于切换筛选/排序时重新计算 */
    var allResults by mutableStateOf<List<GameItem>>(emptyList())
        private set
    var onlyChinese by mutableStateOf(false)
        private set
    var sort by mutableStateOf(SortOption.DEFAULT)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var hasNext by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var searchJob: Job? = null
    private var moreJob: Job? = null
    private var activeQuery = ""
    private var pageNumber = 1

    fun onKeywordChange(text: String) {
        if (keyword == text) return
        keyword = text
        activeQuery = ""
        localOnly = false
        searchJob?.cancel()
        alternate = emptyList()
        moreJob?.cancel()
        loading = false
        loadingMore = false
        hasNext = false
        allResults = emptyList()
        results = emptyList()
        error = null
    }
    var alternate by mutableStateOf<List<com.galstruo.app.data.nextmoe.NextMoeWork>>(emptyList())
        private set
    var localOnly by mutableStateOf(false)
        private set

    fun search(catalog: List<GameItem> = emptyList(), allowAdult: Boolean = false) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        searchJob?.cancel()
        moreJob?.cancel()
        activeQuery = ""
        loadingMore = false
        hasNext = false
        localOnly = false
        alternate = emptyList()
        val cached by lazy { catalogMatches(kw, catalog) }
        searchJob = viewModelScope.launch {
            loading = true
            error = null
            try {
                try {
                    val candidates = (listOf(kw) + SearchKeywords.from(listOf(kw))).distinct().take(3)
                    var hits = emptyList<GameItem>()
                    var failure: Exception? = null
                    for (candidate in candidates) {
                        val page = try {
                            YmgalRepository.search(candidate, 1)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure = e
                            if (e is java.net.UnknownHostException) break
                            continue
                        }
                        ensureActive()
                        if (!page.result.isNullOrEmpty()) {
                            activeQuery = candidate
                            pageNumber = 1
                            hits = page.result.orEmpty()
                            hasNext = page.hasNext
                            break
                        }
                    }
                    if (hits.isEmpty()) {
                        hits = YmgalRepository.searchExact(kw)
                        if (hits.isEmpty()) failure?.let { throw it }
                    }
                    ensureActive()
                    localOnly = hits.isEmpty() && cached.isNotEmpty()
                    allResults = (hits + cached).distinctBy { it.gameId }
                    applyFilterSort()
                    if (allResults.isEmpty()) error = "没有找到相关游戏，试试原名或主标题"
                    else SearchHistoryStore.add(kw)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ensureActive()
                    if (cached.isNotEmpty()) {
                        localOnly = true
                        allResults = cached
                        applyFilterSort()
                        SearchHistoryStore.add(kw)
                        return@launch
                    }
                    allResults = emptyList()
                    results = emptyList()
                    error = when (e) {
                        is java.net.UnknownHostException -> "连接不到搜索服务，请检查网络或代理后重试"
                        is java.net.SocketTimeoutException -> "连接超时，请稍后重试"
                        else -> "搜索服务未能返回结果，请稍后重试"
                    }
                }
                if (isActive && allResults.isEmpty()) {
                    try {
                        val works = com.galstruo.app.data.nextmoe.NextMoeRepository
                            .search(kw, nsfw = allowAdult).items
                        ensureActive()
                        alternate = works.filter { allowAdult || !it.isAdult }.distinctBy { it.id }
                        if (alternate.isNotEmpty()) {
                            error = null
                            SearchHistoryStore.add(kw)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (isActive) error = "部分搜索服务未响应，请稍后重试或换个名称"
                    }
                }
            } finally {
                if (isActive) loading = false
            }
        }
    }

    fun loadMore() {
        if (activeQuery.isEmpty() || loading || loadingMore || !hasNext) return
        moreJob = viewModelScope.launch {
            error = null
            loadingMore = true
            try {
                val page = YmgalRepository.search(activeQuery, pageNumber + 1)
                ensureActive()
                pageNumber++
                allResults = (allResults + page.result.orEmpty()).distinctBy { it.gameId }
                applyFilterSort()
                hasNext = page.hasNext && !page.result.isNullOrEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "加载更多失败：${e.message ?: "网络异常"}"
            } finally {
                if (isActive) loadingMore = false
            }
        }
    }

    fun toggleOnlyChinese() {
        onlyChinese = !onlyChinese
        applyFilterSort()
    }

    fun selectSort(option: SortOption) {
        if (sort == option) return
        sort = option
        applyFilterSort()
    }

    /** 按当前筛选与排序条件重新计算显示列表 */
    private fun applyFilterSort() {
        var list = allResults
        if (onlyChinese) list = list.filter { it.haveChinese }
        list = when (sort) {
            SortOption.DEFAULT -> list
            SortOption.NEWEST -> list.sortedWith(compareByDescending(nullsLast<String>()) { it.releaseDate })
            SortOption.OLDEST -> list.sortedWith(compareBy(nullsLast<String>()) { it.releaseDate })
            SortOption.TOP_RATED -> list.sortedByDescending { it.score?.toFloatOrNull() ?: -1f }
        }
        results = list
    }
}

internal fun catalogMatches(query: String, catalog: List<GameItem>): List<GameItem> {
    fun String.key() = java.text.Normalizer.normalize(this, java.text.Normalizer.Form.NFKC)
        .lowercase().filter { it.isLetterOrDigit() }
    val term = query.key()
    if (term.isEmpty()) return emptyList()
    val words = query.trim().split(Regex("\\s+")).map { it.key() }.filter { it.isNotEmpty() }
    return catalog.mapNotNull { game ->
        val names = listOfNotNull(game.name, game.chineseName, game.mainName).map { it.key() }
        val company = game.orgName.orEmpty().key()
        val rank = when {
            term in names -> 0
            names.any { it.startsWith(term) } -> 1
            names.any { term in it } -> 2
            term in company -> 3
            words.size > 1 && words.all { word ->
                names.any { word in it } || word in company || word == game.releaseYear
            } -> 4
            else -> return@mapNotNull null
        }
        rank to game
    }.sortedBy { it.first }.distinctBy { it.second.gameId }.take(50).map { it.second }
}
