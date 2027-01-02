// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.location

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 常用地点（仅本机保存，不上传名称与半径；命中后名称写入加密位置信封）。 */
data class Place(
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusM: Int = 300,
)

/** 本机采样结果，坐标单位为度，时间单位为毫秒。 */
data class LocationSample(
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val batteryPct: Int,
    val recordedAt: Long,
)

/** 通过加密信封传输的位置状态；坐标仅在 sharing 状态出现。 */
data class PresencePayload(
    val state: String,
    val label: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracyM: Int = 0,
    val batteryPct: Int = -1,
    val recordedAt: Long = 0L,
    val precise: Boolean = false,
) {
    companion object {
        const val SHARING = "sharing"
        const val PAUSED = "paused"
        const val PERMISSION_OFF = "permission_off"

        fun paused() = PresencePayload(PAUSED, "已暂停共享")
        fun permissionOff() = PresencePayload(PERMISSION_OFF, "定位权限已关闭")
    }
}

/** 位置信封装解码与粗化规则：纯函数，便于 JVM 单测验证。 */
object LocationCodec {
    private const val GRID_METERS = 500.0
    private const val METERS_PER_DEGREE = 111_320.0
    private val STATES = setOf(
        PresencePayload.SHARING, PresencePayload.PAUSED, PresencePayload.PERMISSION_OFF,
    )

    fun encode(payload: PresencePayload): String = JSONObject().apply {
        put("state", payload.state)
        put("label", payload.label)
        put("battery", payload.batteryPct)
        put("at", payload.recordedAt)
        put("precise", payload.precise)
        if (payload.lat != null && payload.lon != null) {
            put("lat", payload.lat)
            put("lon", payload.lon)
            put("acc", payload.accuracyM)
        }
    }.toString()

    fun decode(json: String): PresencePayload? = runCatching {
        val o = JSONObject(json)
        val state = o.getString("state")
        if (state !in STATES) return null
        val lat = if (o.has("lat")) o.getDouble("lat") else null
        val lon = if (o.has("lon")) o.getDouble("lon") else null
        if (lat != null && lon != null && !validCoord(lat, lon)) return null
        PresencePayload(
            state = state,
            label = o.optString("label", ""),
            lat = lat,
            lon = lon,
            accuracyM = o.optInt("acc", 0),
            batteryPct = o.optInt("battery", -1),
            recordedAt = o.optLong("at", 0L),
            precise = o.optBoolean("precise", false),
        )
    }.getOrNull()

    fun validCoord(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    /** 粗化到约 500 米网格中心，避免默认共享精确坐标。 */
    fun coarsen(lat: Double, lon: Double, gridMeters: Double = GRID_METERS): Pair<Double, Double> {
        val step = gridMeters / METERS_PER_DEGREE
        val cosLat = cos(Math.toRadians(lat.coerceIn(-85.0, 85.0))).coerceAtLeast(0.01)
        val lonStep = step / cosLat
        val cLat = (floor(lat / step) + 0.5) * step
        val cLon = (floor(lon / lonStep) + 0.5) * lonStep
        return (kotlin.math.round(cLat * 10000.0) / 10000.0) to
            (kotlin.math.round(cLon * 10000.0) / 10000.0)
    }

    /** 瓦片服务模板：只允许 https、必须含 {z}/{x}/{y}，不接受本地回环地址。 */
    fun validTileTemplate(template: String): Boolean {
        val value = template.trim()
        if (!value.startsWith("https://")) return false
        if (!value.contains("{z}") || !value.contains("{x}") || !value.contains("{y}")) return false
        val uri = runCatching { java.net.URI(value.replace("{z}", "1").replace("{x}", "1").replace("{y}", "1")) }
            .getOrNull() ?: return false
        val host = uri.host.orEmpty().lowercase(java.util.Locale.ROOT)
        if (host.isEmpty() || uri.port != -1 && uri.port !in listOf(80, 443)) return false
        // 拒绝回环、私有网段、链路本地与云元数据地址（含 IPv6 与整数 IP 形式）
        val blocked = listOf(
            "localhost", "127.0.0.1", "0.0.0.0", "::1", "[::1]",
            "169.254.169.254", "metadata.google.internal", "2130706433",
        )
        if (blocked.any { host == it || host.startsWith("$it.") || host.endsWith(".$it") }) return false
        if (host.endsWith(".local") || host.endsWith(".localhost")) return false
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") ||
            host.startsWith("169.254.") || host.startsWith("0.") ||
            host.matches(Regex("172\\.(1[6-9]|2\\d|3[01])\\..*")) ||
            host.matches(Regex("f[cd][0-9a-f]{2}:.*")) || host.startsWith("fe80:")
        ) return false
        return true
    }

    fun tileUrl(template: String, z: Int, x: Int, y: Int): String =
        template.trim().replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString())
}

/** 常用地点匹配与脱敏文字摘要。 */
object PlaceMatcher {
    fun distanceMeters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2).pow(2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    fun labelFor(sample: LocationSample, places: List<Place>): String {
        val hit = places.mapNotNull { place ->
            val d = distanceMeters(sample.lat, sample.lon, place.lat, place.lon)
            if (d <= place.radiusM) place.name to d else null
        }.minByOrNull { it.second }
        if (hit != null) return hit.first
        val (lat, lon) = LocationCodec.coarsen(sample.lat, sample.lon)
        return String.format(java.util.Locale.CHINA, "%.2f°N, %.2f°E 附近", lat, lon)
    }
}

/** 免打扰时段（本地时间，支持跨午夜，例如 23:00–07:00）。 */
object QuietHours {
    fun isQuiet(
        nowMs: Long,
        enabled: Boolean,
        startMinute: Int,
        endMinute: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!enabled) return false
        val minute = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone).let {
            it.hour * 60 + it.minute
        }
        return if (startMinute <= endMinute) {
            minute in startMinute until endMinute
        } else {
            minute >= startMinute || minute < endMinute
        }
    }

    fun format(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
}
