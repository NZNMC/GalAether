package com.galstruo.app.data.ymgal

import com.galstruo.app.GalAetherApp
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 详情页元数据的磁盘缓存 —— **离线优先的地基**。
 *
 * 为什么必须有:月幕令牌 1 小时过期,而且首页/推荐/系列都靠详情接口。
 * 没有缓存的话,断网时整个 App 是空的;有了缓存,断网还能看已看过的游戏,
 * 而且列表滚动时不会反复打同一个接口(官方有速率限制)。
 *
 * 策略:
 * - 一个 gid 一个文件,放在 `filesDir/ymgal_detail_cache/`;
 * - 命中且未超过 [TTL_MS] → 直接用,不发请求(网络失败时**过期也用**,总比空屏好);
 * - 写入用临时文件 + 原子 rename,避免写一半被杀导致文件损坏。
 */
object YmgalCache {

    private val gson = Gson()

    /** 详情缓存有效期:7 天。元数据几乎不变,不需要频繁刷 */
    private const val TTL_MS = 7L * 24 * 3600 * 1000

    /** 列表缓存有效期:6 小时(发行日期/评分会变) */
    private const val LIST_TTL_MS = 6L * 3600 * 1000

    /** 缓存总预算:32MB。超过就按最后修改时间从旧到新淘汰 */
    private const val MAX_BYTES = 32L * 1024 * 1024

    private fun dir(): File =
        File(GalAetherApp.appContext.filesDir, "ymgal_cache").apply { if (!exists()) mkdirs() }

    private fun detailFile(gid: Long) = File(dir(), "detail_$gid.json")

    /**
     * 列表缓存文件名用 **SHA-256 前 24 位**而不是 `key.hashCode()`。
     *
     * `hashCode()` 只有 32 位,`"month_2024-05"` 与别的 key 撞同一个值的概率虽然低,
     * 但一旦撞上,表现是"某个月的新作列表显示成另一个月的" —— 这种 bug 极难排查。
     */
    private fun listFile(key: String): File {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(dir(), "list_$digest.json")
    }

    /** 读详情缓存;[maxAgeMs] 为 null 时不限年龄(网络已失败时的兜底) */
    suspend fun readDetail(gid: Long, maxAgeMs: Long? = TTL_MS): GameDetail? =
        withContext(Dispatchers.IO) {
            val f = detailFile(gid)
            if (!f.exists()) return@withContext null
            if (maxAgeMs != null && System.currentTimeMillis() - f.lastModified() > maxAgeMs) {
                return@withContext null
            }
            runCatching { gson.fromJson(f.readText(), GameDetail::class.java) }.getOrNull()
        }

    suspend fun writeDetail(detail: GameDetail) = withContext(Dispatchers.IO) {
        if (detail.gid == 0L) return@withContext
        writeAtomic(detailFile(detail.gid), gson.toJson(detail))
    }

    /** 读列表缓存(发行区间/随机结果) */
    suspend fun readList(key: String, maxAgeMs: Long = LIST_TTL_MS): List<GameItem>? =
        withContext(Dispatchers.IO) {
            val f = listFile(key)
            if (!f.exists()) return@withContext null
            if (System.currentTimeMillis() - f.lastModified() > maxAgeMs) return@withContext null
            runCatching {
                gson.fromJson(f.readText(), Array<GameItem>::class.java)?.toList()
            }.getOrNull()
        }

    suspend fun writeList(key: String, items: List<GameItem>) = withContext(Dispatchers.IO) {
        writeAtomic(listFile(key), gson.toJson(items))
    }

    /**
     * 原子写:先写 `.tmp`,成功后 rename 覆盖。
     *
     * 旧实现先 `target.delete()` 再 `renameTo`,一旦 rename 失败(跨卷等),
     * 原缓存已经没了,回退的 `writeText` 若再失败就是彻底丢数据。
     * 现在 rename 成功才让旧文件消失;失败则直接覆盖写,**从不提前删除**。
     */
    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        runCatching {
            tmp.writeText(content)
            if (tmp.renameTo(target)) {
                trimIfNeeded()
                return
            }
            target.writeText(content)
            tmp.delete()
            trimIfNeeded()
        }.onFailure { e ->
            com.galstruo.app.core.AppLog.w("缓存写入失败 ${target.name}", e)
            runCatching { tmp.delete() }
        }
    }

    /**
     * 容量控制:超过 [MAX_BYTES] 就按最后修改时间从旧到新删。
     * 缓存必须有预算 —— 否则用户每看一部游戏就多一个文件,一年后 `filesDir` 会膨胀到几百 MB。
     */
    private fun trimIfNeeded() {
        val files = dir().listFiles()?.filter { it.isFile } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= MAX_BYTES) return
            val len = f.length()
            if (f.delete()) total -= len
        }
        com.galstruo.app.core.AppLog.d("缓存已清理至 ${total / 1024}KB")
    }

    /** 缓存占用(字节),设置页显示用 */
    fun sizeBytes(): Long = dir().listFiles()?.sumOf { it.length() } ?: 0L

    /** 清缓存 */
    fun clear() {
        dir().listFiles()?.forEach { it.delete() }
    }
}
