package com.galstruo.app.data.download

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.galstruo.app.GalAetherApp
import java.io.File
import java.io.FileInputStream

/**
 * 自选下载目录(通过系统文件夹选择器 SAF 选定)。
 * 未选择时归档复制走系统"下载"公共目录;选择后复制进所选文件夹。
 * 选择的文件夹需要持久授权(takePersistableUriPermission),重启后仍可用。
 */
object DownloadDir {

    var treeUri: Uri? = null
        private set

    fun update(uri: Uri?) {
        treeUri = uri
    }

    fun isSet(): Boolean = treeUri != null

    /**
     * 所选文件夹的**真实文件系统路径**（拿不到返回 null）。
     *
     * ## 为什么需要它
     * 用户点「打开下载目录」时，用 SAF 的 tree URI 去 `ACTION_VIEW`
     * 在绝大多数文件管理器（包括 MT 管理器）上**不生效** ——
     * 那些管理器只认 `file://` 路径，不认 `content://` 的 tree 授权。
     *
     * 所以这里把 tree URI 反解成 `/storage/emulated/0/xxx` 这种真实路径，
     * 让它能用标准的 `ACTION_VIEW` + `resource/folder` 打开。
     *
     * ## 解析规则
     * `DocumentFile` 的 tree URI 形态固定是：
     * ```
     * content://com.android.externalstorage.documents/tree/primary%3ADownload
     * content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AGames
     * ```
     * 即 `tree/` 后面是 `<卷ID>%3A<相对路径>`（%3A 是冒号的 URL 编码）。
     *
     * - `primary` → `/storage/emulated/0`
     * - 其他卷 ID（如 `1A2B-3C4D`）→ `/storage/<卷ID>`（SD 卡）
     *
     * 第三方文件管理器（如某些国产 ROM 自带的）造的 URI 不符合这个格式，
     * 解析失败返回 null，调用方降级。
     */
    val realPath: String?
        get() {
            val uri = treeUri ?: return null
            return try {
                val docId = uri.path?.substringAfterLast("/tree/", "")?.takeIf { it.isNotBlank() }
                    ?: return null
                val decoded = Uri.decode(docId)
                val colon = decoded.indexOf(':')
                if (colon <= 0) return null
                val volume = decoded.substring(0, colon)
                val relative = decoded.substring(colon + 1)
                val base = if (volume.equals("primary", ignoreCase = true)) {
                    "/storage/emulated/0"
                } else {
                    "/storage/$volume"
                }
                val full = if (relative.isBlank()) File(base) else File(base, relative)
                if (full.isDirectory) full.absolutePath else null
            } catch (_: Exception) {
                null
            }
        }

    /** 所选文件夹的名字(用于界面展示,拿不到就返回空串) */
    val label: String
        get() {
            val uri = treeUri ?: return ""
            return try {
                DocumentFile.fromTreeUri(GalAetherApp.appContext, uri)?.name ?: ""
            } catch (_: Exception) {
                ""
            }
        }

    /**
     * 把源文件复制进所选文件夹,返回目标文件名。
     * 文件夹被删/授权失效等情况返回 null,调用方应回退到系统下载目录。
     */
    fun copyInto(context: Context, src: File): String? {
        val uri = treeUri ?: return null
        return try {
            val tree = DocumentFile.fromTreeUri(context, uri) ?: return null
            val out = tree.createFile("application/octet-stream", src.name) ?: return null
            context.contentResolver.openOutputStream(out.uri)?.use { os ->
                FileInputStream(src).use { it.copyTo(os) }
            } ?: return null
            src.name
        } catch (_: Exception) {
            null
        }
    }
}
