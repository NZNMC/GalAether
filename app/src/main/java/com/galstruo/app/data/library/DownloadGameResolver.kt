package com.galstruo.app.data.library

import com.galstruo.app.data.download.DownloadTask
import com.galstruo.app.data.library.GameNameMatch.Verdict
import com.galstruo.app.data.ymgal.GameDetail
import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 下载完成后，这个文件最终算进游戏库的哪一个条目。
 *
 * - [Source.PAGE]：就按发起下载的那个详情页算（以前的行为）
 * - [Source.LOOKUP]：文件名明显是另一部游戏，月幕上精确查到了它，改按查到的那部算
 * - [Source.LOCAL_ONLY]：文件名明显是另一部游戏，但月幕上查不到 →
 *   单独建一个「未识别」条目（编号是负数，没有详情页，用户可以长按改成正确的游戏）
 */
data class ResolvedGame(
    val gid: Long,
    val name: String,
    val coverUrl: String?,
    val releaseDate: String? = null,
    val orgName: String? = null,
    val verdict: Verdict,
    val source: Source,
) {
    enum class Source { PAGE, LOOKUP, LOCAL_ONLY }

    val isLocalOnly: Boolean get() = GameNameMatch.isLocalOnly(gid)

    /** 游戏库里还没有这个条目时，用来新建的种子（状态一律「未开始」） */
    fun toEntry(): LibraryEntry = LibraryEntry(
        gid = gid,
        name = name,
        coverUrl = coverUrl,
        releaseDate = releaseDate,
        orgName = orgName,
        status = PlayStatus.NONE,
    )
}

/**
 * 用户报：「我在命运石之门的资源页下了个别的游戏的资源，下载好之后游戏库显示的却是命运石之门」。
 *
 * ## 规则（拿不准时一律偏向「按页面算」）
 * | 文件名判断 | 怎么办 |
 * |---|---|
 * | 同一部 / 拿不准（data.zip、网盘乱码名、文字种类对不上） | 按页面算，和以前一样 |
 * | 沾边（命运石之门0 vs 命运石之门） | 用文件名去月幕精确查；查到**另一部**就换过去，否则按页面算 |
 * | 明显是另一部（女装山脉 vs 命运石之门） | 月幕查；查到就换过去，查不到就建「未识别」条目 |
 *
 * 两个依赖（页面游戏的所有名字、月幕查询）做成参数传进来，测试时换成假的，不用联网。
 * 任何一步出错（没网、缓存坏了）都当作「没查到」，绝不让下载流程失败。
 */
class DownloadGameResolver(
    /** 页面游戏的其它名字（日文名、中文名、别名），一般读月幕离线缓存 */
    private val pageNames: suspend (Long) -> List<String?>,
    /** 用文件里的游戏名去月幕精确查；查不到或拿不准返回 null */
    private val lookup: suspend (String) -> GameItem?,
) {

    /**
     * @param fileName 下载下来的文件名
     * @param pageGid 发起下载的详情页 gid；null / 0 = 来源未知，返回 null（不进游戏库，和以前一样）
     * @param pageName 详情页上显示的游戏名
     * @param pageCover 详情页的封面
     */
    suspend fun resolve(
        fileName: String,
        pageGid: Long?,
        pageName: String?,
        pageCover: String?,
    ): ResolvedGame? = resolveWith(fileName, pageGid, pageName, pageCover, lookup)

    private suspend fun resolveWith(
        fileName: String,
        pageGid: Long?,
        pageName: String?,
        pageCover: String?,
        lookupFn: suspend (String) -> GameItem?,
    ): ResolvedGame? {
        val gid = pageGid ?: return null
        if (gid == 0L) return null
        val shownName = pageName?.takeIf { it.isNotBlank() } ?: GameNameMatch.fileTitle(fileName)
        val cover = pageCover?.takeIf { it.isNotBlank() }

        // 负数 = 之前已经判成「未识别」并存进下载记录了（比如解压时再算一次），原样用
        if (gid < 0) {
            return ResolvedGame(gid, shownName, cover, verdict = Verdict.DIFFERENT, source = ResolvedGame.Source.LOCAL_ONLY)
        }

        fun page(v: Verdict) = ResolvedGame(gid, shownName, cover, verdict = v, source = ResolvedGame.Source.PAGE)

        val names = ArrayList<String?>()
        names.add(pageName)
        names.addAll(safely { pageNames(gid) }.orEmpty())
        val verdict = GameNameMatch.decide(fileName, names)
        if (verdict == Verdict.SAME || verdict == Verdict.UNSURE) return page(verdict)

        val title = GameNameMatch.fileTitle(fileName)
        val hit = safely { lookupFn(title) }
        val hitGid = hit?.let { LibraryScanner.gidOf(it) } ?: 0L
        if (hit != null && hitGid > 0 && hitGid != gid) return fromItem(hit, hitGid, title, verdict)

        // 沾边但没查到别的 / 查回来的就是页面这部 → 按页面算
        if (verdict == Verdict.PARTIAL || hitGid == gid) return page(verdict)

        return ResolvedGame(
            gid = GameNameMatch.localOnlyGid(title),
            name = title,
            coverUrl = null,
            verdict = verdict,
            source = ResolvedGame.Source.LOCAL_ONLY,
        )
    }

    /**
     * 给下载完成 / 解压完成这种后台线程用的阻塞版本。
     *
     * 月幕查询最多等 [timeoutMs]；超时就不查了，只按文件名判断
     * （明显是另一部 → 「未识别」条目，其余按页面算），保证下载流程不会卡住。
     */
    fun resolveBlocking(task: DownloadTask, timeoutMs: Long = LOOKUP_TIMEOUT_MS): ResolvedGame? =
        resolveBlocking(task.fileName, task.gid, task.gameName, task.coverUrl, timeoutMs)

    fun resolveBlocking(
        fileName: String,
        pageGid: Long?,
        pageName: String?,
        pageCover: String?,
        timeoutMs: Long = LOOKUP_TIMEOUT_MS,
    ): ResolvedGame? {
        val gid = pageGid ?: return null
        if (gid == 0L) return null
        return runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(timeoutMs) {
                    resolveWith(fileName, gid, pageName, pageCover, lookup)
                } ?: withTimeoutOrNull(OFFLINE_TIMEOUT_MS) {
                    resolveWith(fileName, gid, pageName, pageCover) { null }
                } ?: pageOnly(fileName, gid, pageName, pageCover)
            }
        }.getOrElse { pageOnly(fileName, gid, pageName, pageCover) }
    }

    private fun pageOnly(fileName: String, gid: Long, pageName: String?, pageCover: String?): ResolvedGame =
        ResolvedGame(
            gid = gid,
            name = pageName?.takeIf { it.isNotBlank() } ?: GameNameMatch.fileTitle(fileName),
            coverUrl = pageCover?.takeIf { it.isNotBlank() },
            verdict = Verdict.UNSURE,
            source = if (gid < 0) ResolvedGame.Source.LOCAL_ONLY else ResolvedGame.Source.PAGE,
        )

    private fun fromItem(item: GameItem, gid: Long, fallback: String, verdict: Verdict): ResolvedGame =
        ResolvedGame(
            gid = gid,
            // 和扫描游戏库时建条目的取名顺序一致
            name = listOf(item.mainName, item.chineseName, item.name)
                .firstOrNull { !it.isNullOrBlank() } ?: fallback,
            coverUrl = item.mainImg?.takeIf { it.isNotBlank() },
            releaseDate = item.releaseDate?.takeIf { it.isNotBlank() },
            orgName = item.orgName?.takeIf { it.isNotBlank() },
            verdict = verdict,
            source = ResolvedGame.Source.LOOKUP,
        )

    private suspend fun <T> safely(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

    companion object {
        const val LOOKUP_TIMEOUT_MS = 12_000L
        private const val OFFLINE_TIMEOUT_MS = 3_000L

        /** 页面游戏在月幕详情里的所有名字 */
        internal fun namesOf(d: GameDetail?): List<String?> {
            if (d == null) return emptyList()
            val out = ArrayList<String?>()
            out.add(d.name)
            out.add(d.chineseName)
            d.extensionName?.forEach { out.add(it.name) }
            return out
        }

        /** 真正联网 / 读缓存的版本 */
        val Live: DownloadGameResolver by lazy {
            DownloadGameResolver(
                pageNames = { gid -> namesOf(YmgalCache.readDetail(gid, maxAgeMs = null)) },
                lookup = { keyword -> LibraryScanner.ymgalLookup(keyword) },
            )
        }
    }
}