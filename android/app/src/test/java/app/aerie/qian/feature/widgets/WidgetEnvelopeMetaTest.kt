// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import app.aerie.qian.core.storage.StoredEnvelope
import app.aerie.qian.core.storage.parseEnvelope
import app.aerie.qian.core.storage.serializeEnvelope
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 小组件读取信封元数据的口径：落盘秒 → 展示毫秒，字段映射与摘要计算一致。 */
class WidgetEnvelopeMetaTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = 1_767_225_600_000L // 2026-01-01 00:00:00 +08:00 之后的时间基准

    private fun envelope(
        id: Long,
        senderId: String,
        kind: String,
        createdAt: Long,
    ) = StoredEnvelope(
        id = id,
        clientMsgId = "m$id",
        senderId = senderId,
        kind = kind,
        ciphertextB64 = "cipher-$id",
        aad = "v1|pair|$senderId|$kind|m$id",
        createdAt = createdAt,
        selfCiphertextB64 = "self-$id",
    )

    @Test
    fun parse_roundtrip_preserves_all_fields() {
        val original = envelope(1, "peer", "text", 1_767_225_600L)
        assertEquals(original, parseEnvelope(serializeEnvelope(original)))
    }

    @Test
    fun meta_maps_fields_and_converts_seconds_to_millis() {
        val metas = listOf(
            envelope(1, "peer", "text", now / 1000 - 60),
            envelope(2, "me", "media", now / 1000 - 30),
            envelope(3, "peer", "read", now / 1000),
        ).map(::envelopeMetaOf)
        assertEquals(3, metas.size)
        assertEquals("peer", metas[0].senderId)
        assertEquals("text", metas[0].kind)
        assertEquals((now / 1000 - 60) * 1000, metas[0].createdAt)
        assertTrue(metas.all { it.senderId.isNotEmpty() && it.createdAt > 0 })
    }

    @Test
    fun meta_drives_peer_status_summary() {
        val metas = listOf(
            envelope(1, "peer", "text", now / 1000 - 60),
            envelope(2, "me", "text", now / 1000 - 30),
        ).map(::envelopeMetaOf)
        val status = summarizePeerStatus(metas, "me", now, zone)
        assertEquals(2, status.todayCount)
        assertEquals((now / 1000 - 30) * 1000, status.lastContactAt)
    }

    @Test
    fun parse_envelope_rejects_missing_fields() {
        assertTrue(runCatching { parseEnvelope(JSONObject()) }.isFailure)
        assertTrue(runCatching { parseEnvelope(JSONObject("{\"kind\":\"text\"}")) }.isFailure)
    }
}
