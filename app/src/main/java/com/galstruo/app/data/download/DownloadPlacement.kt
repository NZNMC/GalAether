package com.galstruo.app.data.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import com.galstruo.app.core.AppLog
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * 下载完成后，把文件放到「最终位置」（1.7.2）。
 *
 * ## 用户报的问题
 * 「选了下载目录，游戏文件还是下载到原本的目录」。
 * 旧逻辑里压缩包会**跳过**用户选的文件夹（当时打算自动解压），
 * 结果用户在自己选的地方根本找不到下载的游戏。
 *
 * 1.7.2 起不再自动解压（用户自己点「解压」按钮决定），
 * 所以**所有非 APK 文件（压缩包也算）都要放进用户选的文件夹**。
 *
 * ## 依次尝试三条路
 * 1. **直接写真实路径**：所选文件夹能解出 /storage/... 路径，并且有
 *    存储写权限（targetSdk 28，各安卓版本通用；安卓 11+ 的「所有文件访问」也算）。
 *    这条路最好：写进去之后引擎和解压器都能直接读。
 * 2. **系统文件夹接口（SAF）**：没有上面的权限时走这条。
 *    文件确实进了用户选的文件夹，但应用可能没法按路径读它，
 *    解压时要临时复制一份回来（调用方负责提示用户）。
 * 3. **系统「下载」文件夹**：用户没选目录，或者所选目录写不进去
 *    （被删 / 改名 / 授权失效 / 空间不够）。这时会把**原因**带给调用方，
 *    由调用方发通知告诉用户，绝不静默。
 *
 * 三条都失败：文件**留在应用私有目录不删**，下载页仍能看到它。
 *
 * ## 安全规则
 * - 只有在**确认复制完整（字节数一致）之后**才删除原件
 * - 先写「文件名.part」，校验通过才改成正式名字，中途失败不会留下截断的文件，
 *   也不会先把用户文件夹里旧的同名文件删掉
 * - APK 不走这里（安装器要从应用私有目录读，调用方自己跳过）
 *
 * 本类只负责放文件，不改下载记录；记录由调用方根据返回结果更新。
 */
object DownloadPlacement {

    /** 放置结果 */
    sealed class Result {
        /**
         * 放好了，应用私有目录里的原件已删除。
         *
         * @param path  应用能按路径直接读到的真实文件路径；SAF 落点读不到时为 null
         * @param uri   通过系统接口写入时得到的 content:// 地址；直接写文件时为 null
         * @param where 给用户看的位置名，例如「「Galgame」文件夹」
         * @param note  需要额外告诉用户的话（例如为什么改存到系统下载文件夹），没有为 null
         */
        data class Placed(
            val path: String?,
            val uri: String?,
            val where: String,
            val note: String?,
        ) : Result() {
            /** 引擎 / 解压器能不能按路径直接读这个文件 */
            val engineReadable: Boolean get() = path != null
        }

        /** 哪儿都没放成，文件仍在应用私有目录（没有删） */
        data class KeptPrivate(val reason: String) : Result()
    }

    /** 带给用户看的失败原因 */
    class PlacementException(val userMessage: String, cause: Throwable? = null) :
        Exception(userMessage, cause)

    /** 复制前额外预留的空间：16 MB，避免把手机存储写到 0 */
    private const val SPACE_MARGIN = 16L * 1024 * 1024

    private const val BUFFER_SIZE = 1024 * 1024

    /**
     * 把下载好的文件放到最终位置。会做磁盘 IO，**必须在后台线程调用**。
     */
    fun place(context: Context, src: File): Result {
        if (!src.isFile) return Result.KeptPrivate("下载的文件找不到了")
        val notes = mutableListOf<String>()

        if (DownloadDir.isSet()) {
            val label = DownloadDir.label.ifBlank { "所选" }
            val where = "「" + label + "」文件夹"

            // ---- 第 1 条路：直接写真实路径 ----
            val real = DownloadDir.realPath
            if (real != null && canWriteDirect(context)) {
                try {
                    val dest = copyVerified(src, File(real))
                    deleteSource(src)
                    return Result.Placed(dest.absolutePath, null, where, null)
                } catch (e: PlacementException) {
                    AppLog.w("直接写入所选目录失败：" + src.name, e)
                    notes += "写入" + where + "失败：" + e.userMessage
                }
            }

            // ---- 第 2 条路：系统文件夹接口 ----
            val name = DownloadDir.copyInto(context, src)
            if (name != null) {
                val uri = findTreeChildUri(context, name)
                // 有些手机即使走 SAF 写入，应用也能按路径读到；能读到就记路径
                val path = real?.let { File(it, name) }
                    ?.takeIf { runCatching { it.canRead() && it.length() == src.length() }.getOrDefault(false) }
                    ?.absolutePath
                deleteSource(src)
                return Result.Placed(path, uri, where, null)
            }
            notes += "无法写入" + where + "（可能已被删除、改名或授权失效），" +
                "已改存到系统「下载」文件夹。请到设置里重新选择下载目录。"
        }

        // ---- 第 3 条路：系统「下载」文件夹 ----
        return try {
            val (path, uri) = saveToPublicDownloads(context, src)
            deleteSource(src)
            Result.Placed(path, uri, "系统「下载」文件夹", notes.joinToString("\n").ifBlank { null })
        } catch (e: PlacementException) {
            AppLog.w("保存到系统下载目录失败：" + src.name, e)
            notes += "保存到系统「下载」文件夹也失败了：" + e.userMessage
            Result.KeptPrivate(notes.joinToString("\n"))
        } catch (e: Exception) {
            AppLog.w("保存到系统下载目录失败：" + src.name, e)
            notes += "保存到系统「下载」文件夹也失败了：" + describeError(e)
            Result.KeptPrivate(notes.joinToString("\n"))
        }
    }

    // ============================================================
    // 直接写文件
    // ============================================================

    /**
     * 把 src 复制进 dir，校验字节数后返回目标文件。不删除 src。
     * 同名文件会被覆盖（和 [DownloadDir.copyInto] 的行为一致），
     * 但只在新文件完整写好之后才覆盖。
     */
    internal fun copyVerified(src: File, dir: File): File {
        if (!dir.isDirectory) throw PlacementException("找不到这个文件夹")
        val need = src.length()
        // usableSpace 拿不到时返回 0，当作「未知」继续尝试
        val free = runCatching { dir.usableSpace }.getOrDefault(0L)
        if (free in 1 until need + SPACE_MARGIN) {
            throw PlacementException("存储空间不够，还差 " + formatBytes(need + SPACE_MARGIN - free))
        }
        val part = try {
            File.createTempFile(".gal-", ".part", dir)
        } catch (e: Exception) {
            throw PlacementException(describeError(e), e)
        }
        try {
            FileInputStream(src).use { input ->
                FileOutputStream(part).use { out ->
                    val copied = copyStream(input, out)
                    out.flush()
                    runCatching { out.fd.sync() }
                    if (copied != need) {
                        throw PlacementException("复制不完整（" + copied + "/" + need + " 字节）")
                    }
                }
            }
            if (part.length() != need) throw PlacementException("复制后的文件大小不对，可能是空间不够")
            var index = 0
            while (true) {
                val suffix = src.extension.takeIf { it.isNotBlank() }?.let { ".$it" }.orEmpty()
                val name = if (index == 0) src.name else "${src.nameWithoutExtension} ($index)$suffix"
                val dest = File(dir, name)
                try {
                    java.nio.file.Files.move(part.toPath(), dest.toPath())
                    return dest
                } catch (_: java.nio.file.FileAlreadyExistsException) {
                    index++
                }
            }
        } catch (e: PlacementException) {
            runCatching { part.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { part.delete() }
            throw PlacementException(describeError(e), e)
        }
    }

    private fun canWriteDirect(context: Context): Boolean {
        // targetSdk 28：旧式存储下有写权限即可直写；安卓 11+ 的「所有文件访问」也算
        val legacyGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        if (legacyGranted) return true
        return Build.VERSION.SDK_INT >= 30 && runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    }

    // ============================================================
    // 系统「下载」文件夹
    // ============================================================

    /** 返回（真实路径或 null，content 地址或 null） */
    private fun saveToPublicDownloads(context: Context, src: File): Pair<String?, String?> {
        if (Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val dest = copyVerified(src, dir)
            return dest.absolutePath to null
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, src.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            // 写完之前对其他应用隐藏，避免别人读到半截文件
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } catch (e: Exception) {
            throw PlacementException(describeError(e), e)
        } ?: throw PlacementException("系统「下载」文件夹拒绝写入")

        try {
            val need = src.length()
            val copied = resolver.openOutputStream(uri, "w")?.use { out ->
                FileInputStream(src).use { copyStream(it, out) }
            } ?: throw PlacementException("打不开系统「下载」文件夹里的新文件")
            if (copied != need) {
                throw PlacementException("复制不完整（" + copied + "/" + need + " 字节）")
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: PlacementException) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw PlacementException(describeError(e), e)
        }

        // 同名时系统会自动改名成「xxx (1).zip」，要查出真实名字
        val shownName = runCatching {
            resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: src.name
        @Suppress("DEPRECATION")
        val path = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), shownName)
            .takeIf { runCatching { it.canRead() && it.length() == src.length() }.getOrDefault(false) }
            ?.absolutePath
        return path to uri.toString()
    }

    // ============================================================
    // 小工具
    // ============================================================

    private fun findTreeChildUri(context: Context, name: String): String? = runCatching {
        val tree = DownloadDir.treeUri ?: return@runCatching null
        DocumentFile.fromTreeUri(context, tree)?.findFile(name)?.uri?.toString()
    }.getOrNull()

    /** 删掉应用私有目录里的原件和续传标记；删不掉只记日志（只是多占空间） */
    private fun deleteSource(src: File) {
        if (!src.delete()) AppLog.w("原件删不掉，会多占一份空间：" + src.name)
        runCatching { File(src.parentFile, src.name + ".etag").delete() }
    }

    private fun copyStream(input: InputStream, out: OutputStream): Long {
        val buf = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
        }
        return total
    }

    /** 把系统异常翻译成用户看得懂的话 */
    internal fun describeError(e: Throwable): String {
        val msg = (e.message ?: "") + " " + (e.cause?.message ?: "")
        return when {
            msg.contains("ENOSPC") || msg.contains("No space", ignoreCase = true) -> "存储空间不够"
            msg.contains("EROFS") || msg.contains("Read-only", ignoreCase = true) -> "这个存储是只读的"
            msg.contains("EACCES") || msg.contains("Permission denied", ignoreCase = true) ||
                e is SecurityException -> "没有写入权限"
            msg.contains("ENOENT") -> "找不到这个文件夹"
            else -> "写入失败（" + (e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName) + "）"
        }
    }

    internal fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L).toDouble()
        return when {
            b >= 1024.0 * 1024 * 1024 -> String.format(java.util.Locale.ROOT, "%.2f GB", b / (1024.0 * 1024 * 1024))
            b >= 1024.0 * 1024 -> String.format(java.util.Locale.ROOT, "%.1f MB", b / (1024.0 * 1024))
            b >= 1024.0 -> String.format(java.util.Locale.ROOT, "%.0f KB", b / 1024.0)
            else -> bytes.coerceAtLeast(0L).toString() + " B"
        }
    }
}
