package com.galstruo.app.data.home

import com.galstruo.app.data.ymgal.GameItem
import com.galstruo.app.data.ymgal.YmgalRepository
import java.time.YearMonth

/** 从首页已获取的最早月份开始回溯，重叠的首月按 gameId 去重，避免漏掉月初。 */
object ChannelPoolLoader {
    fun firstMonth(seed: List<GameItem>): YearMonth = seed.mapNotNull {
        runCatching { YearMonth.parse(it.releaseDate?.take(7)) }.getOrNull()
    }.filter { it.year >= 1900 }.minOrNull()?.coerceAtMost(YearMonth.now()) ?: YearMonth.now()

    suspend fun loadQuarter(
        end: YearMonth,
        load: suspend (YearMonth) -> List<GameItem> = YmgalRepository::month,
    ): List<GameItem> = buildList {
        repeat(3) { offset -> addAll(load(end.minusMonths(offset.toLong()))) }
    }.distinctBy { it.gameId }
}
