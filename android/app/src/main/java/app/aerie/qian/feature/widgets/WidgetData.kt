// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** 桌面小组件的纯数据逻辑：不依赖 Android 类，可在 JVM 单元测试中直接验证。 */

/** 信封元数据的精简视图：小组件只看时间与方向，不接触密文与内容。 */
data class EnvelopeMeta(val senderId: String, val kind: String, val createdAt: Long)

data class PeerStatus(val lastContactAt: Long?, val todayCount: Int)

/** 快捷心意预设；v1 固定两条，后续版本提供设置页编辑。 */
val QuickHeartPresets = listOf("想你了", "今天也辛苦啦")

/** 配对当日记为「第 1 天」，之后按当地日期自然日递增。 */
fun daysTogether(pairedSinceMs: Long, nowMs: Long, zone: ZoneId): Int {
    if (pairedSinceMs <= 0) return 0
    val start = Instant.ofEpochMilli(pairedSinceMs).atZone(zone).toLocalDate()
    val now = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(start, now).toInt() + 1
}

/** 从信封元数据汇总对方状态：最近一次往来时间与今日往来条数（收发都算）。 */
fun summarizePeerStatus(items: List<EnvelopeMeta>, myAccountId: String, nowMs: Long, zone: ZoneId): PeerStatus {
    val valid = items.filter { it.kind == "text" }
    val todayStart = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
    val todayCount = valid.count { it.createdAt >= todayStart }
    val last = valid.maxOfOrNull { it.createdAt }
    return PeerStatus(last, todayCount)
}

/** 最近往来时间的口语化描述；无往来返回 null。 */
fun relativeContactTime(lastContactAtMs: Long?, nowMs: Long, zone: ZoneId): String? {
    if (lastContactAtMs == null || lastContactAtMs <= 0) return null
    val diffMin = (nowMs - lastContactAtMs) / 60000
    return when {
        diffMin < 1 -> "刚刚"
        diffMin < 60 -> "${diffMin}分钟前"
        diffMin < 24 * 60 -> "${diffMin / 60}小时前"
        else -> {
            val day = ChronoUnit.DAYS.between(
                Instant.ofEpochMilli(lastContactAtMs).atZone(zone).toLocalDate(),
                Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate(),
            )
            when (day) {
                1L -> "昨天"
                in 2..7 -> "${day}天前"
                else -> "${day / 7}周前"
            }
        }
    }
}
