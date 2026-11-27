package com.galstruo.app.data.local

import com.galstruo.app.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 搜索历史:搜索成功时记录关键词,最多 10 条,最新在前。
 *
 * 持久化走 [JsonStore](原子写 + IO 线程 + 失败上报)。
 * 这里存的是 String 列表,`parseList` 用 `String::class.java` 取到 `Array<String>` 类型。
 */
object SearchHistoryStore : JsonStore<String>("search_history.json") {

    private const val MAX = 10

    private val _keywords = MutableStateFlow<List<String>>(emptyList())
    val keywords: StateFlow<List<String>> = _keywords

    /** 应用启动时从本地文件恢复 */
    fun load() {
        _keywords.value = parseList(readRaw(), String::class.java)
    }

    private fun commit(list: List<String>) {
        val capped = list.take(MAX)
        _keywords.value = capped
        persist(capped)
    }

    /** 记录一次搜索关键词(去重、最新在前) */
    fun add(keyword: String) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return
        commit(listOf(kw) + _keywords.value.filterNot { it == kw })
    }

    fun remove(keyword: String) {
        commit(_keywords.value.filterNot { it == keyword })
    }

    fun clear() {
        commit(emptyList())
    }

    /** 整体替换(导入备份时用) */
    fun replaceAll(list: List<String>) {
        commit(list)
    }

    /** 备份导出前确保已落盘 */
    fun flush() {
        persistNow(_keywords.value)
    }
}
