package com.core.rpgmaker

import java.io.File

/** 扫描和启动共用一个入口，保持打包文件、散文件和子目录的选择顺序一致。 */
class RpgGameEntry private constructor(val contentRoot: File, val asarPath: String? = null) {
    companion object {
        private val folders = listOf("www", "resources", "app.asar", "app", "tyrano", "data", "scenario", "system", "game")

        fun find(root: File): RpgGameEntry? = candidates(root).singleOrNull()

        /** Two roots suffice to distinguish one project from a collection. */
        fun candidates(root: File): List<RpgGameEntry> = try {
            buildList { findIn(root.canonicalFile, 0, this) }
        } catch (_: java.io.IOException) {
            emptyList()
        }

        private fun findIn(dir: File, depth: Int, found: MutableList<RpgGameEntry>) {
            val archives = listOf(dir.resolve("app.asar"), dir.resolve("resources/app.asar"))
            archives.firstOrNull { it.isFile && it.canonicalFile == it }?.let {
                found.add(RpgGameEntry(dir, it.path))
                return
            }
            for (base in archives + dir) {
                val index = base.resolve("index.html")
                if (index.isFile && index.canonicalFile == index) {
                    found.add(RpgGameEntry(base))
                    return
                }
            }
            // 保持原两层搜索范围，只为 resources/app/www 多找一层。
            val children = when {
                depth < 2 -> folders
                depth == 2 && dir.name == "app" && dir.parentFile?.name == "resources" -> listOf("www")
                else -> return
            }
            for (name in children) {
                val sub = dir.resolve(name)
                if (!sub.isDirectory || sub.canonicalFile != sub) continue
                findIn(sub, depth + 1, found)
                if (found.size > 1) return
            }
        }
    }
}
