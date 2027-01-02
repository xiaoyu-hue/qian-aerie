// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class LocationCodecTest {
    @Test
    fun encode_decode_roundtrip_preserves_fields() {
        val payload = PresencePayload(
            state = PresencePayload.SHARING,
            label = "在家",
            lat = 31.2345,
            lon = 121.4567,
            accuracyM = 35,
            batteryPct = 88,
            recordedAt = 1_700_000_000_000L,
            precise = true,
        )
        val decoded = LocationCodec.decode(LocationCodec.encode(payload))
        assertNotNull(decoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun decode_rejects_unknown_state_and_invalid_coordinates() {
        assertNull(LocationCodec.decode("""{"state":"unknown","label":"x"}"""))
        assertNull(LocationCodec.decode("""{"state":"sharing","label":"x","lat":91.0,"lon":0.0}"""))
        assertNull(LocationCodec.decode("""{"state":"sharing","label":"x","lat":0.0,"lon":181.0}"""))
        assertNull(LocationCodec.decode("not json"))
        assertEquals(PresencePayload.paused(), LocationCodec.decode(LocationCodec.encode(PresencePayload.paused())))
    }

    @Test
    fun coarsen_maps_nearby_points_to_same_grid_within_500m() {
        val a = LocationCodec.coarsen(31.2304, 121.4737)
        val b = LocationCodec.coarsen(31.23041, 121.47371)
        assertEquals(a, b)
        assertTrue(PlaceMatcher.distanceMeters(31.2304, 121.4737, a.first, a.second) <= 500.0)
        assertTrue(PlaceMatcher.distanceMeters(31.2310, 121.4743, LocationCodec.coarsen(31.2310, 121.4743).first,
            LocationCodec.coarsen(31.2310, 121.4743).second) <= 500.0)
    }

    @Test
    fun place_matcher_prefers_named_place_and_falls_back_to_grid_label() {
        val places = listOf(Place("在家", 31.2304, 121.4737, 300), Place("公司", 31.2400, 121.5000, 200))
        val home = LocationSample(31.2310, 121.4740, 20f, 90, 1L)
        assertEquals("在家", PlaceMatcher.labelFor(home, places))
        val far = LocationSample(39.9042, 116.4074, 20f, 90, 1L)
        val label = PlaceMatcher.labelFor(far, places)
        assertTrue(label.contains("附近"))
        assertFalse(label.contains("在家"))
    }

    @Test
    fun quiet_hours_handles_cross_midnight_and_disabled() {
        // 23:00 与 06:59 在免打扰内，07:00 与 22:59 不在
        val base = 1_700_000_000_000L
        val day = java.time.Instant.ofEpochMilli(base).atZone(ZoneOffset.UTC).toLocalDate()
        fun at(hour: Int, minute: Int = 0) =
            day.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertTrue(QuietHours.isQuiet(at(23), true, 23 * 60, 7 * 60, ZoneOffset.UTC))
        assertTrue(QuietHours.isQuiet(at(6, 59), true, 23 * 60, 7 * 60, ZoneOffset.UTC))
        assertFalse(QuietHours.isQuiet(at(7), true, 23 * 60, 7 * 60, ZoneOffset.UTC))
        assertFalse(QuietHours.isQuiet(at(22, 59), true, 23 * 60, 7 * 60, ZoneOffset.UTC))
        assertFalse(QuietHours.isQuiet(at(1), false, 23 * 60, 7 * 60, ZoneOffset.UTC))
        assertEquals("23:00", QuietHours.format(23 * 60))
    }

    @Test
    fun tile_template_rejects_insecure_or_local_addresses() {
        assertTrue(LocationCodec.validTileTemplate("https://tiles.example.com/{z}/{x}/{y}.png"))
        assertFalse(LocationCodec.validTileTemplate("http://tiles.example.com/{z}/{x}/{y}.png"))
        assertFalse(LocationCodec.validTileTemplate("https://tiles.example.com/{z}/{x}"))
        assertFalse(LocationCodec.validTileTemplate("https://localhost/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://127.0.0.1/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://192.168.1.9/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://172.16.0.5/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://169.254.169.254/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://[::1]/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://2130706433/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://tiles.example.com:8443/{z}/{x}/{y}"))
        assertFalse(LocationCodec.validTileTemplate("https://tiles.example.local/{z}/{x}/{y}"))
        assertEquals(
            "https://tiles.example.com/12/3400/1700.png",
            LocationCodec.tileUrl("https://tiles.example.com/{z}/{x}/{y}.png", 12, 3400, 1700),
        )
    }

    @Test
    fun mercator_and_visible_tiles_bounded_to_world() {
        val center = TileMath.mercator(0.0, 0.0, 2)
        assertEquals(2.0, center.first, 0.0001)
        assertEquals(2.0, center.second, 0.0001)
        val tiles = TileMath.visibleTiles(2.0, 2.0, 1024, 512, 2, 4)
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.all { it.z == 2 && it.x in 0 until 4 && it.y in 0 until 4 })
        assertEquals("2/2/2", tiles.first { it.x == 2 && it.y == 2 }.cacheKey)
    }
}
