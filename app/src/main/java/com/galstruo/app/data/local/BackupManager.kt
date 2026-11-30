package com.galstruo.app.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.galstruo.app.core.AppLog
import com.galstruo.app.data.SettingsStore
import com.galstruo.app.data.library.AttachmentStore
import com.galstruo.app.data.library.LibraryStore
import com.galstruo.app.data.library.VetoStore
import com.galstruo.app.data.series.SeriesStore
import com.galstruo.app.data.sync.SyncData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据备份:
 * - **导出** → 系统下载目录的一个 JSON 文件,换手机/清数据后可恢复;
 * - **导入** → 选文件后按 gid 合并回本机(不是清空覆盖);
 * - **凭据与本机通道配置不进备份**(见 `UiSettings.forBackup()` 白名单)。
 *
 * 备份文件名带时间戳,所以多次导出不会互相覆盖,也不会误删用户的历史备份。
 */
object BackupManager {

    private fun fileName(): String =
        "GalAether备份-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())}.json"

    /** 导出到系统下载目录,返回提示文字 */
    suspend fun export(context: Context): String = withContext(Dispatchers.IO) {
        try {
            // 先把各 Store 的内存态刷到磁盘,确保备份与磁盘一致
            // (JsonStore 的普通写是异步的,导出前必须等一次同步落盘)
            LibraryStore.flush()
            FavoriteStore.flush()
            HistoryStore.flush()
            SearchHistoryStore.flush()
            // 附属资源 / 否决标签 / 系列 同样走 JsonStore 的异步写,导出前必须一起落定
            AttachmentStore.flush()
            VetoStore.flush()
            SeriesStore.flush()
            val settings = SettingsStore(context)
            val data = SyncData.build(settings.uiSettings.first())
            val json = SyncData.toJson(data)
            val name = fileName()
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
                ) ?: throw IllegalStateException("无法写入下载目录")
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    ?: throw IllegalStateException("无法打开输出流")
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                )
                File(dir, name).writeText(json)
            }
            "备份成功:已保存「$name」到下载目录" +
                "(收藏 ${data.favorites.size} 部 · 游戏库 ${data.library.size} 部 · 历史 ${data.history.size} 条)"
        } catch (e: Exception) {
            AppLog.e("导出备份失败", e)
            "备份失败:${e.message ?: "无法写入下载目录"}"
        }
    }

    /** 从选中的文件导入,返回提示文字 */
    suspend fun import(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() }
                ?: return@withContext "读取文件失败"
            val data = SyncData.fromJson(text)
                ?: return@withContext "不是有效的 GalAether 备份文件"
            // 版本检查:来自更新版本的备份不强行解析,否则会用旧代码解读新结构然后丢数据
            SyncData.checkVersion(data)?.let { return@withContext it }
            val settings = SettingsStore(context)
            SyncData.apply(data, settings.uiSettings.first(), settings)
            val added = buildString {
                append("导入成功:收藏 ${data.favorites.size} 部")
                if (data.library.isNotEmpty()) append(" · 游戏库 ${data.library.size} 部")
                append(" · 历史 ${data.history.size} 条")
                append("(已与本机数据合并,不会删除本机独有的记录)")
            }
            added
        } catch (e: Exception) {
            AppLog.e("导入备份失败", e)
            "导入失败:${e.message ?: "文件无法读取"}"
        }
    }
}
