// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import app.aerie.qian.core.storage.AnniversaryItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AnniversaryLogicTest {
    @Test
    fun `当年未到取当年日期`() {
        val today = LocalDate.of(2027, 1, 1)
        val next = nextOccurrence(2026, 5, 20, today)
        assertEquals(LocalDate.of(2027, 5, 20), next)
    }

    @Test
    fun `当年已过取明年日期`() {
        val today = LocalDate.of(2027, 6, 1)
        val next = nextOccurrence(2026, 5, 20, today)
        assertEquals(LocalDate.of(2028, 5, 20), next)
    }

    @Test
    fun `当天即下一次`() {
        val today = LocalDate.of(2027, 5, 20)
        val next = nextOccurrence(2026, 5, 20, today)
        assertEquals(today, next)
    }

    @Test
    fun `二月二十九在平年回落到二十八`() {
        val today = LocalDate.of(2027, 1, 1)
        val next = nextOccurrence(2024, 2, 29, today)
        assertEquals(LocalDate.of(2027, 2, 28), next)
        val leapNext = nextOccurrence(2024, 2, 29, LocalDate.of(2027, 12, 31))
        assertEquals(LocalDate.of(2028, 2, 29), leapNext)
    }

    @Test
    fun `倒数天数按日历日计算`() {
        val today = LocalDate.of(2027, 1, 1)
        val occ = anniversaryOccurrence(AnniversaryItem(1, "在一起", 2026, 1, 10), today)
        assertEquals(9, occ.daysUntil)
    }

    @Test
    fun `按距今最近排序`() {
        val today = LocalDate.of(2027, 1, 1)
        val items = listOf(
            AnniversaryItem(1, "在一起", 2026, 1, 10),
            AnniversaryItem(2, "生日", 2026, 3, 1),
            AnniversaryItem(3, "周年", 2026, 1, 3),
        )
        val sorted = sortedOccurrences(items, today)
        assertEquals(3, sorted.size)
        assertEquals("周年", sorted[0].item.name)
        assertEquals("在一起", sorted[1].item.name)
        assertEquals("生日", sorted[2].item.name)
    }

    @Test
    fun `展示文案区分今天与倒数`() {
        val today = LocalDate.of(2027, 1, 1)
        val todayOcc = anniversaryOccurrence(AnniversaryItem(1, "在一起", 2026, 1, 1), today)
        assertEquals("就是今天", countdownLabel(todayOcc, today))
        val laterOcc = anniversaryOccurrence(AnniversaryItem(1, "在一起", 2026, 1, 10), today)
        assertEquals("还有 9 天", countdownLabel(laterOcc, today))
    }
}
