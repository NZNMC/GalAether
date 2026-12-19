package com.galstruo.app.data.local

import com.galstruo.app.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 浏览历史的一条记录 */
data class HistoryEntry(
    val gid: Long,
    val name: String,
    val coverUrl: String? = null,
    val viewedAt: Long = System.currentTimeMillis(),
    val restricted: Boolean? = null,
)

/**
 * 浏览历史:打开游戏详情自动记录,同一部游戏只留最新一条,最多 50 条。
 *
 * 持久化走 [JsonStore](原子写 + IO 线程 + 失败上报)。
 */
object HistoryStore : JsonStore<HistoryEntry>("history.json") {

    private const val MAX = 50

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history

    /** 应用启动时从本地文件恢复 */
    fun load() {
        _history.value = parseList(readRaw(), HistoryEntry::class.java)
    }

    private fun commit(list: List<HistoryEntry>) {
        val capped = list.take(MAX)
        _history.value = capped
        persist(capped)
    }

    /** 记录一次浏览(去重、最新在前) */
    fun record(gid: Long, name: String, coverUrl: String?, restricted: Boolean? = null) {
        if (gid == 0L) return
        commit(
            listOf(HistoryEntry(gid, name, coverUrl, restricted = restricted)) +
                _history.value.filterNot { it.gid == gid }
        )
    }

    fun clear() {
        commit(emptyList())
    }

    /**
     * 整体替换(导入备份 / 云端恢复时用)。
     *
     * 必须走 `take(MAX)` —— 浏览历史的上限 50 条是这个 Store 的不变式,
     * 任何绕过它的写入口都会让文件无限增长(恢复一份大备份之后尤其明显)。
     * 现在这个约束集中在 [commit] 里,所有写入口都绕不过去。
     */
    fun replaceAll(list: List<HistoryEntry>) {
        commit(list)
    }

    /** 备份导出前确保已落盘 */
    fun flush() {
        persistNow(_history.value)
    }
}
