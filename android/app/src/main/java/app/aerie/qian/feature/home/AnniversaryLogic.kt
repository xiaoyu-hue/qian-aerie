// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import app.aerie.qian.core.storage.AnniversaryItem
import java.time.LocalDate

/** 纪念日纯逻辑：按年循环取下一次日期，可供 JVM 单元测试直接验证。 */

data class AnniversaryOccurrence(val item: AnniversaryItem, val nextDate: LocalDate, val daysUntil: Long)

/** 下一次周年：当年未到则用当年，已过则用明年；2 月 29 在平年回落到 2 月 28。 */
fun nextOccurrence(year: Int, month: Int, day: Int, today: LocalDate): LocalDate {
    fun safeDate(y: Int): LocalDate {
        val d = if (month == 2 && day == 29 && !java.time.Year.isLeap(y.toLong())) 28 else day
        return LocalDate.of(y, month, d)
    }
    val thisYear = safeDate(today.year)
    return if (!thisYear.isBefore(today)) thisYear else safeDate(today.year + 1)
}

fun anniversaryOccurrence(item: AnniversaryItem, today: LocalDate): AnniversaryOccurrence {
    val next = nextOccurrence(item.year, item.month, item.day, today)
    return AnniversaryOccurrence(item, next, java.time.temporal.ChronoUnit.DAYS.between(today, next))
}

/** 全部纪念日按「距今最近」排序。 */
fun sortedOccurrences(items: List<AnniversaryItem>, today: LocalDate): List<AnniversaryOccurrence> =
    items.map { anniversaryOccurrence(it, today) }.sortedBy { it.daysUntil }

/** 首页展示文案：今天 → 「就是今天」；否则还有 N 天（N=0 不会出现，被上面覆盖）。 */
fun countdownLabel(occ: AnniversaryOccurrence, today: LocalDate): String = when {
    occ.nextDate == today -> "就是今天"
    else -> "还有 ${occ.daysUntil} 天"
}
