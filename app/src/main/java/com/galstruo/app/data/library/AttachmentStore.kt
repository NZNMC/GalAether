package com.galstruo.app.data.library

import com.galstruo.app.GalAetherApp
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.UUID

/**
 * 附属资源清单:补丁 / 存档 / 攻略与本体放在一起。
 *
 * 这是对「补丁、存档、攻略是三个站的三件事,而且版本永远对不上」这个痛点的答案。
 * 我们**不做自动下载、不搬运文件**,只做三件事:
 * 1. 把同一部游戏的所有附加物聚到一张清单里(带类型与版本);
 * 2. 记下「这个补丁标注适用于哪个本体版本」,让人一眼看出对不对得上;
 * 3. 攻略类强制标剧透级别(0/1/2),配合全局剧透闸门。
 */
object AttachmentStore {

    private const val FILE = "attachments.json"
    private val gson = Gson()

    private val _all = MutableStateFlow<List<Attachment>>(emptyList())
    val all: StateFlow<List<Attachment>> = _all

    fun load() {
        val f = File(GalAetherApp.appContext.filesDir, FILE)
        if (!f.exists()) return
        _all.value = runCatching {
            gson.fromJson(f.readText(), Array<Attachment>::class.java)?.toList().orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<Attachment>) {
        _all.value = list
        runCatching {
            File(GalAetherApp.appContext.filesDir, FILE).writeText(gson.toJson(list))
        }
    }

    fun forGame(gid: Long): List<Attachment> =
        _all.value.filter { it.gid == gid }
            .sortedWith(compareBy({ AttachmentKind.fromName(it.kind).ordinal }, { it.addedAt }))

    fun add(a: Attachment): Attachment {
        val withId = if (a.id.isBlank()) a.copy(id = UUID.randomUUID().toString()) else a
        persist(_all.value + withId)
        return withId
    }

    fun update(a: Attachment) {
        persist(_all.value.map { if (it.id == a.id) a else it })
    }

    fun remove(id: String) {
        persist(_all.value.filterNot { it.id == id })
    }

    fun replaceAll(list: List<Attachment>) {
        persist(list)
    }

    /** 按剧透闸门过滤攻略类条目(0=只看安全的 1=含轻微 2=全开) */
    fun visibleFor(gid: Long, spoilerGate: Int): List<Attachment> =
        forGame(gid).filter { it.kindEnum != AttachmentKind.GUIDE || it.spoilerLevel <= spoilerGate }
}

/**
 * 一票否决(Veto)—— 纯爱党留存的决定性功能。
 *
 * 设置里勾选「永不想看 NTR / 猎奇 / 致郁」后,列表、搜索、推荐、随机**全部硬过滤**,
 * 并单独显示「已隐藏 N 部」。这不是"降低权重",是不出现 ——
 * 因为踩一次雷的成本远大于多刷十部的收益。
 */
object VetoStore {

    private const val FILE = "veto.json"
    private val gson = Gson()

    private val _tags = MutableStateFlow<Set<String>>(emptySet())
    val tags: StateFlow<Set<String>> = _tags

    fun load() {
        val f = File(GalAetherApp.appContext.filesDir, FILE)
        if (!f.exists()) return
        _tags.value = runCatching {
            gson.fromJson(f.readText(), Array<String>::class.java)?.toSet().orEmpty()
        }.getOrDefault(emptySet())
    }

    fun toggle(label: String) {
        val next = if (_tags.value.contains(label)) _tags.value - label else _tags.value + label
        _tags.value = next
        runCatching {
            File(GalAetherApp.appContext.filesDir, FILE).writeText(gson.toJson(next.toList()))
        }
    }

    fun replaceAll(list: List<String>) {
        _tags.value = list.toSet()
        runCatching {
            File(GalAetherApp.appContext.filesDir, FILE).writeText(gson.toJson(list))
        }
    }

    fun isVetoed(label: String): Boolean = _tags.value.contains(label)
}
