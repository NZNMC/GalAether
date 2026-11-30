package com.galstruo.app.data.archive

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * 多格式解压器。
 *
 * ## 为什么需要它
 * galgame 资源包的实际后缀远不止 `.zip`：
 * ```
 * .rar  .7z  .tar  .tar.gz  .tgz  .gz  .bz2  .xz  .lzma  .zip
 * ```
 * 之前 `SmartArchive` 只认 `.zip`，其余全部走「复制到下载目录，
 * 用户自己解压」—— 等于把最麻烦的一步丢回给用户。
 *
 * ## 设计原则
 *
 * ### 1. 按**文件头**判断，不只看后缀
 * 后缀会骗人：`.zip` 改成 `.rar` 很常见（网盘防和谐），
 * 分卷包解出来的第一个文件甚至没有后缀。
 *
 * 所以先嗅探 magic bytes：
 * ```
 * PK\x03\x04        → ZIP
 * Rar!\x1A\x07\x00  → RAR4
 * Rar!\x1A\x07\x01\x00 → RAR5（不支持，单独报错）
 * 7z\xBC\xAF\x27\x1C → 7Z
 * \x1F\x8B          → GZIP
 * BZh              → BZIP2
 * \xFD7zXZ\x00     → XZ
 * ustar（偏移 257）→ TAR
 * ```
 *
 * ### 2. 目录穿越防护
 * 压缩包里可能含 `../../etc/passwd` 这种路径。
 * 每个 entry 名都要检查：拒绝绝对路径、拒绝含 `..` 的路径。
 * 并且最终要校验 `dest.canonicalPath` 仍在目标目录内 ——
 * 只检查字符串不够（`a/../../b` 这种变形）。
 *
 * ### 3. 不支持的格式给**人话**
 * RAR5 是明确不支持的（junrar 只到 RAR4）。与其抛
 * `UnsupportedRarV5Exception` 让用户一脸懵，不如直接告诉他
 * 「这是 RAR 5.x 新格式，用 MT 管理器解压」。
 */

/** 解压结果 */
sealed interface ExtractResult {
    /** 成功。files 是解出的文件数 */
    data class Ok(val files: Int, val bytes: Long) : ExtractResult

    /** 格式识别出来了但我们不支持（如 RAR5） */
    data class Unsupported(val format: String, val hint: String) : ExtractResult

    /** 完全不认识的格式 */
    data object UnknownFormat : ExtractResult

    /** 解压过程出错 */
    data class Failed(val message: String) : ExtractResult
}

/** 支持归档格式清单（用于 UI 展示和文档） */
val SUPPORTED_ARCHIVE_EXTENSIONS: List<String> = listOf(
    "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "lzma", "tar.gz",
)

/**
 * 这个文件名的后缀是不是我们能解的压缩包。
 *
 * 注意 `.tar.gz` 这种双后缀要整体匹配 —— `substringAfterLast('.')`
 * 只会得到 `gz`，虽然也能处理（gzip 解出 tar），
 * 但显式列出来更清楚。
 */
fun looksLikeArchive(fileName: String): Boolean {
    val lower = fileName.lowercase()
    return SUPPORTED_ARCHIVE_EXTENSIONS.any { lower.endsWith(".$it") }
}

/**
 * 解压一个压缩包到目标目录。
 *
 * @param src 压缩包
 * @param destDir 解压目标根目录（会被创建）
 * @return 结构化结果，不会抛异常
 */
fun extractArchive(src: File, destDir: File): ExtractResult {
    if (!src.isFile) return ExtractResult.Failed("压缩包不存在：${src.name}")

    val format = detectFormat(src) ?: return ExtractResult.UnknownFormat

    if (!destDir.exists() && !destDir.mkdirs()) {
        return ExtractResult.Failed("无法创建目录：${destDir.absolutePath}")
    }

    return try {
        when (format) {
            Format.ZIP -> extractZip(src, destDir)
            Format.SEVEN_Z -> extract7z(src, destDir)
            Format.RAR4 -> extractRar(src, destDir)
            Format.RAR5 -> ExtractResult.Unsupported(
                format = "RAR 5.x",
                hint = "这是 RAR 5.0 之后的新格式，当前解压库只支持到 RAR 4.x。" +
                    "请用 MT 管理器 / ZArchiver 手动解压到 " +
                    "${destDir.absolutePath}",
            )
            Format.TAR -> extractTar(src, destDir, compressed = false)
            Format.GZIP -> extractGzipOrTarGz(src, destDir)
            Format.BZIP2 -> extractBzip2(src, destDir)
            Format.XZ -> extractXz(src, destDir)
            Format.LZMA -> extractLzma(src, destDir)
        }
    } catch (e: Exception) {
        ExtractResult.Failed("${e::class.java.simpleName}: ${e.message}")
    }
}

// ============================================================
// 格式嗅探
// ============================================================

private enum class Format { ZIP, RAR4, RAR5, SEVEN_Z, TAR, GZIP, BZIP2, XZ, LZMA }

/**
 * 按 magic bytes 判断格式。读不到足够字节时退回按后缀猜。
 */
private fun detectFormat(file: File): Format? {
    val head = ByteArray(8)
    val read = try {
        file.inputStream().use { it.read(head) }
    } catch (_: Exception) {
        -1
    }

    if (read >= 4) {
        // PK\x03\x04 / PK\x05\x06（空归档）/ PK\x07\x08
        if (head[0] == 0x50.toByte() && head[1] == 0x4B.toByte()) {
            return Format.ZIP
        }
        // Rar!\x1A\x07
        if (head[0] == 0x52.toByte() && head[1] == 0x61.toByte() &&
            head[2] == 0x72.toByte() && head[3] == 0x21.toByte()
        ) {
            // RAR5 的第 5-8 字节是 \x01\x00，RAR4 是 \x00
            if (read >= 8 &&
                head[4] == 0x1A.toByte() && head[5] == 0x07.toByte() &&
                head[6] == 0x01.toByte()
            ) {
                return Format.RAR5
            }
            return Format.RAR4
        }
        // 7z\xBC\xAF\x27\x1C
        if (head[0] == 0x37.toByte() && head[1] == 0x7A.toByte() &&
            head[2] == 0xBC.toByte() && head[3] == 0xAF.toByte()
        ) {
            return Format.SEVEN_Z
        }
        // \x1F\x8B → gzip
        if (head[0] == 0x1F.toByte() && head[1] == 0x8B.toByte()) {
            return Format.GZIP
        }
        // BZh
        if (head[0] == 0x42.toByte() && head[1] == 0x5A.toByte() &&
            head[2] == 0x68.toByte()
        ) {
            return Format.BZIP2
        }
        // \xFD7zXZ\x00
        if (head[0] == 0xFD.toByte() && head[1] == 0x37.toByte() &&
            head[2] == 0x7A.toByte() && head[3] == 0x58.toByte()
        ) {
            return Format.XZ
        }
    }

    // TAR: 偏移 257 处有 "ustar"
    try {
        file.inputStream().use { input ->
            val buf = ByteArray(265)
            var total = 0
            while (total < 265) {
                val n = input.read(buf, total, 265 - total)
                if (n <= 0) break
                total += n
            }
            if (total >= 265) {
                val magic = String(buf, 257, 5, Charsets.US_ASCII)
                if (magic == "ustar") return Format.TAR
            }
        }
    } catch (_: Exception) {
        // 忽略
    }

    // 后缀兜底（有些 .lzma 没有固定 magic）
    val lower = file.name.lowercase()
    return when {
        lower.endsWith(".tar") -> Format.TAR
        lower.endsWith(".tgz") || lower.endsWith(".tar.gz") -> Format.GZIP
        lower.endsWith(".gz") -> Format.GZIP
        lower.endsWith(".bz2") -> Format.BZIP2
        lower.endsWith(".xz") -> Format.XZ
        lower.endsWith(".lzma") -> Format.LZMA
        lower.endsWith(".7z") -> Format.SEVEN_Z
        lower.endsWith(".rar") -> Format.RAR4
        lower.endsWith(".zip") -> Format.ZIP
        else -> null
    }
}

// ============================================================
// 安全路径
// ============================================================

/**
 * 把 entry 名映射到目标目录下的安全文件。
 *
 * 返回 null 表示这个 entry 应该被跳过（路径穿越/绝对路径）。
 *
 * ## 两道防线
 * 1. 名字层面：拒绝 `..` 段和绝对路径
 * 2. 最终 canonicalPath 必须仍在 root 内 ——
 *    只查字符串不够，`a/../../b` 这种能绕过第 1 道
 */
private fun safeTarget(root: File, entryName: String): File? {
    val cleaned = entryName.replace('\\', '/').trimStart('/')
    if (cleaned.isBlank()) return null

    // 第 1 道：逐段检查
    val segments = cleaned.split('/')
    if (segments.any { it == ".." }) return null
    // 拒绝 Windows 盘符和 NUL
    if (cleaned.contains(":") || cleaned.contains('\u0000')) return null

    val target = File(root, cleaned)

    // 第 2 道：canonical 校验
    val rootPath = try {
        root.canonicalPath
    } catch (_: Exception) {
        return null
    }
    val targetPath = try {
        target.canonicalPath
    } catch (_: Exception) {
        return null
    }
    if (!targetPath.startsWith(rootPath + File.separator) && targetPath != rootPath) {
        return null
    }
    return target
}

/** 解压时的统计 */
private class Counter {
    var files = 0
    var bytes = 0L
}

/** 把输入流写到目标文件，同时累计字节数 */
private fun writeTo(src: InputStream, dest: File, counter: Counter) {
    dest.parentFile?.mkdirs()
    FileOutputStream(dest).use { out ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = src.read(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
            counter.bytes += n
        }
    }
    counter.files++
}

// ============================================================
// 各格式实现
// ============================================================

private fun extractZip(src: File, destDir: File): ExtractResult {
    val c = Counter()
    java.util.zip.ZipInputStream(FileInputStream(src).buffered(64 * 1024)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val dest = safeTarget(destDir, entry.name)
            if (dest == null) {
                zip.closeEntry()
                continue
            }
            if (entry.isDirectory) {
                dest.mkdirs()
            } else {
                writeTo(zip, dest, c)
            }
            zip.closeEntry()
        }
    }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extract7z(src: File, destDir: File): ExtractResult {
    val c = Counter()
    org.apache.commons.compress.archivers.sevenz.SevenZFile(src).use { sz ->
        while (true) {
            val entry = sz.nextEntry ?: break
            val dest = safeTarget(destDir, entry.name) ?: continue
            if (entry.isDirectory) {
                dest.mkdirs()
            } else {
                // SevenZFile 的 getInputStream 需要 entry 参数 ——
                // 它返回的是"当前 entry 的解压流"，不是整个归档的流
                sz.getInputStream(entry).use { input -> writeTo(input, dest, c) }
            }
        }
    }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extractRar(src: File, destDir: File): ExtractResult {
    val c = Counter()
    // junrar 7.5.5 的公开 API 是 extract(File, File) -> List<File>
    // （没有 ArchiveCallback 回调式重载）
    val extracted: List<File> = com.github.junrar.Junrar.extract(src, destDir)
    extracted.forEach {
        if (it.isFile) {
            c.files++
            c.bytes += it.length()
        }
    }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extractTar(src: File, destDir: File, compressed: Boolean): ExtractResult {
    val c = Counter()
    val input: InputStream = if (compressed) GZIPInputStream(FileInputStream(src)) else FileInputStream(src)
    input.buffered(64 * 1024).use { buffered ->
        org.apache.commons.compress.archivers.tar.TarArchiveInputStream(buffered).use { tar ->
            while (true) {
                // TarArchiveInputStream 没有 closeEntry() ——
                // 调 getNextEntry() 时它会自动跳过当前 entry 的剩余字节
                val entry = tar.nextEntry ?: break
                val dest = safeTarget(destDir, entry.name)
                if (dest == null) continue
                if (entry.isDirectory) {
                    dest.mkdirs()
                } else {
                    writeTo(tar, dest, c)
                }
            }
        }
    }
    return ExtractResult.Ok(c.files, c.bytes)
}

/**
 * gzip 有两种可能：
 * 1. 里面是 tar（`.tar.gz` / `.tgz`）→ 递归按 tar 解
 * 2. 里面是单个文件（`.gz`）→ 解出一个同名文件
 *
 * 判断方式：解压流的前 265 字节偏移 257 处是否有 `ustar`。
 */
private fun extractGzipOrTarGz(src: File, destDir: File): ExtractResult {
    // 先嗅探内层
    val isTar = try {
        GZIPInputStream(FileInputStream(src)).use { gz ->
            val buf = ByteArray(265)
            var total = 0
            while (total < 265) {
                val n = gz.read(buf, total, 265 - total)
                if (n <= 0) break
                total += n
            }
            total >= 265 && String(buf, 257, 5, Charsets.US_ASCII) == "ustar"
        }
    } catch (_: Exception) {
        false
    }

    if (isTar) return extractTar(src, destDir, compressed = true)

    // 单文件：去掉 .gz 后缀作为文件名
    val c = Counter()
    val outName = src.name.removeSuffix(".gz").removeSuffix(".GZ")
        .ifBlank { "extracted.bin" }
    val dest = safeTarget(destDir, outName) ?: return ExtractResult.Failed("文件名非法")
    GZIPInputStream(FileInputStream(src)).use { writeTo(it, dest, c) }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extractBzip2(src: File, destDir: File): ExtractResult {
    val c = Counter()
    val outName = src.name.removeSuffix(".bz2").removeSuffix(".BZ2")
        .ifBlank { "extracted.bin" }
    val dest = safeTarget(destDir, outName) ?: return ExtractResult.Failed("文件名非法")
    org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(
        FileInputStream(src)
    ).use { writeTo(it, dest, c) }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extractXz(src: File, destDir: File): ExtractResult {
    val c = Counter()
    val outName = src.name.removeSuffix(".xz").removeSuffix(".XZ")
        .ifBlank { "extracted.bin" }
    val dest = safeTarget(destDir, outName) ?: return ExtractResult.Failed("文件名非法")
    org.tukaani.xz.XZInputStream(FileInputStream(src)).use { writeTo(it, dest, c) }
    return ExtractResult.Ok(c.files, c.bytes)
}

private fun extractLzma(src: File, destDir: File): ExtractResult {
    val c = Counter()
    val outName = src.name.removeSuffix(".lzma").removeSuffix(".LZMA")
        .ifBlank { "extracted.bin" }
    val dest = safeTarget(destDir, outName) ?: return ExtractResult.Failed("文件名非法")
    org.tukaani.xz.LZMAInputStream(FileInputStream(src)).use { writeTo(it, dest, c) }
    return ExtractResult.Ok(c.files, c.bytes)
}
