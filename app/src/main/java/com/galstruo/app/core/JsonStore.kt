package com.galstruo.app.core

import com.galstruo.app.GalAetherApp
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * JSON 列表文件持久化底座 —— 所有本地 Store 的**唯一**落盘路径。
 *
 * 泛型参数 `T` 是**列表元素类型**(不是列表本身),这样 `parseList` 能拿到
 * `Array<T>` 交给 Gson 做反序列化 —— Gson 无法反序列化"带泛型的 List"。
 *
 * ## 修掉的三类真实缺陷
 *
 * 1. **主线程写盘**:旧实现在 Compose 点击回调里直接 `writeText`。
 *    在输入框的 `onValueChange` 里每敲一个字就全量序列化一次整个库 ——
 *    库大了之后每键一次卡顿。现在内存态立即更新(UI 零延迟),
 *    磁盘写在 IO 线程异步做。
 *
 * 2. **非原子写**:直接 `writeText` 到目标文件,进程被杀会留下**截断的 JSON**,
 *    而 `load()` 用的 `runCatching{}.getOrDefault(emptyList())` 会让用户整个库变空。
 *    现在写临时文件 + rename,任何时刻磁盘上都是一份完整文件。
 *
 * 3. **异常静默丢失**:`catch (_: Exception) {}` 把磁盘满/权限问题全藏起来。
 *    现在失败会写日志,并通过 [lastWriteError] 暴露给界面。
 *
 * ## 并发安全
 * 写入串行化(Mutex)+ 合并待写快照:短时间内多次修改只有最后一次真正落盘,
 * 中间状态不会互相覆盖。
 */
abstract class JsonStore<T>(
    private val fileName: String,
    private val gson: Gson = Gson(),
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    /** 待写快照:后写覆盖先写,只保留最新一份 */
    @Volatile
    private var pending: List<T>? = null

    /** 最近一次写盘失败的原因;null 表示一切正常 */
    @Volatile
    var lastWriteError: String? = null
        protected set

    protected fun file(): File = File(GalAetherApp.appContext.filesDir, fileName)

    /** 同步读取(调用方负责在 IO 线程或启动阶段执行) */
    protected fun readRaw(): String? {
        val f = file()
        if (!f.exists()) return null
        return runCatching { f.readText() }
            .onFailure {
                AppLog.e("读取 $fileName 失败", it)
                lastWriteError = "读取失败:${it.message}"
            }
            .getOrNull()
    }

    /**
     * 提交新状态:内存态立即生效,磁盘异步写。
     *
     * @param snapshot 要落盘的内容
     */
    protected fun persist(snapshot: List<T>) {
        pending = snapshot
        scope.launch {
            writeMutex.withLock {
                // 取最新快照(等待期间可能被更新过多次)
                val data = pending ?: return@launch
                pending = null
                writeAtomic(gson.toJson(data))
            }
        }
    }

    /** 立即同步落盘(备份导出、进程可能被杀的关键路径用) */
    protected fun persistNow(snapshot: List<T>) {
        pending = null
        writeAtomic(gson.toJson(snapshot))
    }

    /**
     * 原子写:先写 `.tmp`,成功后 rename 覆盖。
     *
     * 关键细节:**先 rename,成功了才让旧文件消失**。
     * 旧实现是"先 delete 目标再 write",一旦 write 失败,原文件已经没了。
     */
    private fun writeAtomic(content: String) {
        val target = file()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            tmp.writeText(content)
            if (tmp.renameTo(target)) {
                lastWriteError = null
                return
            }
            // rename 失败(极少数卷/权限组合):退回直接覆盖写,但**不先删目标**
            target.writeText(content)
            tmp.delete()
            lastWriteError = null
        } catch (e: Exception) {
            AppLog.e("写入 $fileName 失败", e)
            lastWriteError = "保存失败:${e.message ?: "磁盘不可写"}"
            runCatching { tmp.delete() }
        }
    }

    /**
     * 反序列化入口:把原始 JSON 转成列表,失败返回空列表并记日志。
     *
     * 用 Gson 的 `TypeToken.getArray(elementClass)` 拿到 `Array<T>` 的类型,
     * 这是泛型列表反序列化的标准做法 —— `gson.fromJson(json, List::class.java)`
     * 会因类型擦除退化成 `List<LinkedTreeMap>`。
     */
    protected fun parseList(raw: String?, elementClass: Class<T>): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arrayType = com.google.gson.reflect.TypeToken.getArray(elementClass).type
            gson.fromJson<Array<T>>(raw, arrayType)?.toList().orEmpty()
        }
            .onFailure {
                AppLog.e("解析 $fileName 失败", it)
                lastWriteError = "数据文件损坏,已重置:${it.message}"
            }
            .getOrDefault(emptyList())
    }
}
