// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class WidgetDataTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    // 2027-01-01 12:00 +08:00
    private val now = java.time.ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun `配对当天是第1天`() {
        val since = java.time.ZonedDateTime.of(2027, 1, 1, 8, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(1, daysTogether(since, now, zone))
    }

    @Test
    fun `次日是第2天`() {
        val since = java.time.ZonedDateTime.of(2026, 12, 31, 23, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(2, daysTogether(since, now, zone))
    }

    @Test
    fun `一个月后按自然日计数`() {
        val since = java.time.ZonedDateTime.of(2026, 12, 2, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(31, daysTogether(since, now, zone))
    }

    @Test
    fun `未配对时天数为0`() {
        assertEquals(0, daysTogether(0L, now, zone))
    }

    private fun meta(senderId: String, kind: String, createdAt: Long) = EnvelopeMeta(senderId, kind, createdAt)

    @Test
    fun `今日往来条数只统计今天零点之后`() {
        val me = "me"
        val todayMorning = java.time.ZonedDateTime.of(2027, 1, 1, 1, 0, 0, 0, zone).toInstant().toEpochMilli()
        val yesterday = java.time.ZonedDateTime.of(2026, 12, 31, 22, 0, 0, 0, zone).toInstant().toEpochMilli()
        val items = listOf(
            meta("peer", "text", todayMorning),
            meta(me, "text", todayMorning),
            meta("peer", "text", yesterday),
            meta("peer", "read", todayMorning), // read 不计入
        )
        val status = summarizePeerStatus(items, me, now, zone)
        assertEquals(2, status.todayCount)
        assertEquals(todayMorning, status.lastContactAt)
    }

    @Test
    fun `无往来时状态为空`() {
        val status = summarizePeerStatus(emptyList(), "me", now, zone)
        assertEquals(0, status.todayCount)
        assertEquals(null, status.lastContactAt)
    }

    @Test
    fun `相对时间分档`() {
        fun at(minAgo: Long) = now - minAgo * 60000
        assertEquals("刚刚", relativeContactTime(at(0), now, zone))
        assertEquals("5分钟前", relativeContactTime(at(5), now, zone))
        assertEquals("3小时前", relativeContactTime(at(180), now, zone))
    }

    @Test
    fun `昨天与更早的分档`() {
        val yesterday = java.time.ZonedDateTime.of(2026, 12, 31, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("昨天", relativeContactTime(yesterday, now, zone))
        val threeDaysAgo = java.time.ZonedDateTime.of(2026, 12, 29, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("3天前", relativeContactTime(threeDaysAgo, now, zone))
        val twoWeeksAgo = java.time.ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("2周前", relativeContactTime(twoWeeksAgo, now, zone))
    }

    @Test
    fun `无最近往来时返回null`() {
        assertEquals(null, relativeContactTime(null, now, zone))
        assertEquals(null, relativeContactTime(0L, now, zone))
    }

    @Test
    fun `预设文案非空且数量为2`() {
        assertEquals(2, QuickHeartPresets.size)
        QuickHeartPresets.forEach { assert(it.isNotBlank()) }
    }
}
