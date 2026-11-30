package com.galstruo.app.data.library

import com.galstruo.app.core.JsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/**
 * 附属资源清单:补丁 / 存档 / 攻略与本体放在一起。
 *
 * 这是对「补丁、存档、攻略是三个站的三件事,而且版本永远对不上」这个痛点的答案。
 * 我们**不做自动下载、不搬运文件**,只做三件事:
 * 1. 把同一部游戏的所有附加物聚到一张清单里(带类型与版本);
 * 2. 记下「这个补丁标注适用于哪个本体版本」,让人一眼看出对不对得上;
 * 3. 攻略类强制标剧透级别(0/1/2),配合全局剧透闸门。
 *
 * ## 持久化已并入 [JsonStore](修掉的真实缺陷)
 *
 * 旧实现自己 new 了一个 Gson,写盘是:
 * ```
 * runCatching { File(filesDir, FILE).writeText(gson.toJson(list)) }
 * ```
 * 三个问题叠在一起,而且都没人发现:
 *
 * 1. **非原子写** —— 直接覆盖目标文件。进程在 writeText 中途被杀
 *    (用户切走 App、系统回收、电量耗尽),磁盘上留下的是**截断的 JSON**。
 *    下次 `load()` 用 `runCatching{}.getOrDefault(emptyList())` 解析失败,
 *    整个附属资源清单**静默变空** —— 用户加的补丁/存档/攻略全没了,
 *    而且没有任何提示。
 * 2. **异常静默丢失** —— `runCatching{}` 不接 `.onFailure`,磁盘满 / 权限
 *    问题全部无声跳过。界面显示"已添加",重启后消失。
 * 3. **主线程写盘** —— 在 Compose 点击回调里同步 IO。清单大了会掉帧。
 *
 * 换成 [JsonStore] 后:写 `.tmp` 再 rename(任何时刻磁盘上都是完整文件)、
 * 走 `Dispatchers.IO`、失败写日志并暴露 [lastWriteError]。
 */
object AttachmentStore : JsonStore<Attachment>("attachments.json") {

    private val _all = MutableStateFlow<List<Attachment>>(emptyList())
    val all: StateFlow<List<Attachment>> = _all

    fun load() {
        _all.value = parseList(readRaw(), Attachment::class.java)
    }

    /**
     * 内存态立即生效,磁盘异步原子写。
     *
     * 注意方法名不能叫 `persist` —— 会遮住 [JsonStore.persist],
     * 变成自己调自己(无限递归)。这里叫 `commit`,与 LibraryStore /
     * FavoriteStore 的命名保持一致。
     */
    private fun commit(list: List<Attachment>) {
        _all.value = list
        persist(list)
    }

    fun forGame(gid: Long): List<Attachment> =
        _all.value.filter { it.gid == gid }
            .sortedWith(compareBy({ AttachmentKind.fromName(it.kind).ordinal }, { it.addedAt }))

    fun add(a: Attachment): Attachment {
        val withId = if (a.id.isBlank()) a.copy(id = UUID.randomUUID().toString()) else a
        commit(_all.value + withId)
        return withId
    }

    fun update(a: Attachment) {
        commit(_all.value.map { if (it.id == a.id) a else it })
    }

    fun remove(id: String) {
        commit(_all.value.filterNot { it.id == id })
    }

    fun replaceAll(list: List<Attachment>) {
        commit(list)
    }

    /** 备份导出前把异步写落定,保证导出时磁盘与内存一致 */
    fun flush() {
        persistNow(_all.value)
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
 *
 * ## 持久化已并入 [JsonStore](与 [AttachmentStore] 同因)
 *
 * 另外修掉一个**内存与磁盘不一致**的缺陷:
 * 旧 `replaceAll` 把内存写成 `list.toSet()`(自动去重),
 * 却把磁盘写成 `gson.toJson(list)`(**原样带重复**)。于是同一份数据
 * 在内存里是 3 项、在磁盘上是 5 项(含 2 个重复)。
 * 导出的备份里会带重复标签,再导入时分裂成更多副本。
 *
 * 现在两边都走同一个 `Set`,写盘用 `toList()` 归一化。
 */
object VetoStore : JsonStore<String>("veto.json") {

    private val _tags = MutableStateFlow<Set<String>>(emptySet())
    val tags: StateFlow<Set<String>> = _tags

    fun load() {
        _tags.value = parseList(readRaw(), String::class.java).toSet()
    }

    private fun commit(next: Set<String>) {
        _tags.value = next
        // 写盘与内存用同一份集合,顺序稳定(Set 迭代序 = 插入序)且已去重
        persist(next.toList())
    }

    fun toggle(label: String) {
        commit(if (_tags.value.contains(label)) _tags.value - label else _tags.value + label)
    }

    fun replaceAll(list: List<String>) {
        commit(list.toSet())
    }

    /** 备份导出前把异步写落定 */
    fun flush() {
        persistNow(_tags.value.toList())
    }

    fun isVetoed(label: String): Boolean = _tags.value.contains(label)
}
