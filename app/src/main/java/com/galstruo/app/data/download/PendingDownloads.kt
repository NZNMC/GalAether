package com.galstruo.app.data.download

import android.util.AtomicFile
import com.galstruo.app.GalAetherApp
import com.galstruo.app.core.AppLog
import com.galstruo.app.data.netdisk.NetdiskCookieVault
import com.google.gson.Gson
import java.io.File

/** 仅保留活跃任务。请求头和临时链接使用独立的设备密钥，不写进备份或下载历史的请求头字段。 */
internal object PendingDownloads {
    private const val KEY = "galstruo_pending_downloads"
    private val gson = Gson()
    private val directory get() = File(GalAetherApp.appContext.noBackupFilesDir, "pending-downloads")
    private fun file(id: String) = AtomicFile(File(directory, "$id.task"))

    fun ids(): List<String> = directory.list().orEmpty().mapNotNull { name ->
        val id = name.removeSuffix(".bak").removeSuffix(".task")
        id.takeIf { it.toIntOrNull() != null && name.removeSuffix(".bak") == "$it.task" }
    }.distinct()

    fun save(task: DownloadTask, active: () -> Boolean) {
        runCatching {
            val bytes = NetdiskCookieVault.encrypt(gson.toJson(task), KEY).toByteArray()
            synchronized(this) {
                if (!active()) return
                directory.mkdirs()
                val target = file(task.id)
                val out = target.startWrite()
                try {
                    out.write(bytes)
                    target.finishWrite(out)
                } catch (e: Exception) {
                    target.failWrite(out)
                    throw e
                }
            }
        }.onFailure { AppLog.w("未能保存断点任务，本次下载仍将继续", it) }
    }

    fun load(id: String): DownloadTask? = runCatching {
        val encrypted = synchronized(this) { file(id).readFully().decodeToString() }
        val task = gson.fromJson(NetdiskCookieVault.decrypt(encrypted, KEY), DownloadTask::class.java)
        require(task.id == id && task.url.hashCode().toString() == id)
        task
    }.onFailure { AppLog.w("恢复下载任务失败", it) }.getOrNull()

    @Synchronized fun remove(id: String) {
        if (id.toIntOrNull() != null) file(id).delete()
    }
}
