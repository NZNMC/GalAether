package com.galstruo.app.data.local

import com.galstruo.app.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 收藏状态:0=未分类 1=想玩 2=在玩 3=已通关 */
object FavoriteStatus {
    const val NONE = 0
    const val WANT = 1
    const val PLAYING = 2
    const val DONE = 3

    fun label(status: Int): String = when (status) {
        WANT -> "想玩"
        PLAYING -> "在玩"
        DONE -> "已通关"
        else -> "未分类"
    }
}

/** 收藏的一部游戏(存名称/封面快照,收藏页离线也能显示;状态与备注可自行整理) */
data class FavoriteGame(
    val gid: Long,
    val name: String,
    val coverUrl: String? = null,
    val releaseDate: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val status: Int = FavoriteStatus.NONE,
    val note: String = "",
)

/**
 * 收藏夹:纯本地保存,最新收藏排最前。
 *
 * 持久化走 [JsonStore]:内存态立即更新、磁盘写异步且原子(写 .tmp 再 rename),
 * 失败会记日志而不是静默吞掉。早期版本用 `saveList()` 直接 `writeText`,
 * 进程被杀会留下截断的 JSON,而读取失败又被当成"空列表" —— 用户的收藏凭空消失。
 */
object FavoriteStore : JsonStore<FavoriteGame>("favorites.json") {

    private val _favorites = MutableStateFlow<List<FavoriteGame>>(emptyList())
    val favorites: StateFlow<List<FavoriteGame>> = _favorites

    /** 应用启动时从本地文件恢复 */
    fun load() {
        _favorites.value = parseList(readRaw(), FavoriteGame::class.java)
    }

    private fun commit(list: List<FavoriteGame>) {
        _favorites.value = list
        persist(list)
    }

    fun isFavorite(gid: Long): Boolean = _favorites.value.any { it.gid == gid }

    /** 收藏/取消收藏,返回操作后是否处于收藏状态 */
    fun toggle(game: FavoriteGame): Boolean {
        val exists = _favorites.value.any { it.gid == game.gid }
        val next = if (exists) {
            _favorites.value.filterNot { it.gid == game.gid }
        } else {
            listOf(game) + _favorites.value
        }
        commit(next)
        return !exists
    }

    fun remove(gid: Long) {
        commit(_favorites.value.filterNot { it.gid == gid })
    }

    /** 更新一部收藏的状态/备注 */
    fun update(gid: Long, status: Int, note: String) {
        commit(
            _favorites.value.map {
                if (it.gid == gid) it.copy(status = status, note = note) else it
            }
        )
    }

    /** 整体替换(导入备份时用) */
    fun replaceAll(list: List<FavoriteGame>) {
        commit(list)
    }

    /** 备份导出前确保已落盘 */
    fun flush() {
        persistNow(_favorites.value)
    }
}
