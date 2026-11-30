package com.galstruo.app.data.download

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.galstruo.app.GalAetherApp
import com.galstruo.app.core.AppLog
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
     *
     * ## 旧实现的三个问题
     * 1. **异常全吞**：`catch (_: Exception) { null }` —— 磁盘满、权限失效、
     *    SAF 目标被删，全都变成同一个 null，调用方无从区分，用户也拿不到原因。
     * 2. **createFile 重名冲突**：SAF 的 `createFile` 遇到同名会自己加 ` (1)`，
     *    但我们**返回的是 `src.name`** —— 于是返回的名字和磁盘上的实际名字不一致，
     *    调用方按返回名去找文件会找不到。
     * 3. **写完不校验**：复制中途失败（空间不足）会留下一个**截断的文件**，
     *    而这里已经返回了名字，上层当成成功。
     *
     * 现在：记录真实创建出来的文件名、复制后校验长度、失败时删掉半成品并记日志。
     */
    fun copyInto(context: Context, src: File): String? {
        val uri = treeUri ?: return null
        var created: DocumentFile? = null
        return try {
            val tree = DocumentFile.fromTreeUri(context, uri) ?: run {
                AppLog.w("下载目录授权已失效，无法复制 ${src.name}")
                return null
            }
            created = tree.createFile("application/octet-stream", src.name)
            if (created == null) {
                AppLog.w("在所选目录里创建文件失败：${src.name}")
                return null
            }
            context.contentResolver.openOutputStream(created.uri)?.use { os ->
                FileInputStream(src).use { it.copyTo(os) }
            } ?: run {
                AppLog.w("打不开目标文件的输出流：${created.name}")
                runCatching { created.delete() }
                return null
            }

            // 复制后校验：截断/空间不足必须当成失败
            val expected = src.length()
            val actual = created.length()
            if (expected > 0 && actual != expected) {
                AppLog.w("复制不完整（$actual/$expected 字节）：${src.name}，已删除残file")
                runCatching { created.delete() }
                return null
            }

            // 返回**真实**文件名（SAF 可能给重名文件加了后缀）
            created.name ?: src.name
        } catch (e: Exception) {
            AppLog.w("复制到所选目录失败：${src.name}", e)
            runCatching { created?.delete() }
            null
        }
    }
}
