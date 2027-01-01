// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import app.aerie.qian.core.storage.StoredEnvelope
import app.aerie.qian.core.storage.parseEnvelope
import app.aerie.qian.core.storage.serializeEnvelope
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 用小窗口件真实读取路径验证信封落盘字段名一致，防止两套键名再次漂移。 */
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
    fun widget_meta_parses_snake_case_json_written_by_envelope_store() {
        val json = JSONArray()
            .put(serializeEnvelope(envelope(1, "peer", "text", now / 1000 - 60)))
            .put(serializeEnvelope(envelope(2, "me", "media", now / 1000 - 30)))
            .put(serializeEnvelope(envelope(3, "peer", "read", now / 1000)))
            .toString()
        val metas = parseEnvelopeMeta(json)
        assertEquals(3, metas.size)
        assertEquals("peer", metas[0].senderId)
        assertEquals("text", metas[0].kind)
        assertEquals((now / 1000 - 60) * 1000, metas[0].createdAt)
        assertTrue(metas.all { it.senderId.isNotEmpty() && it.createdAt > 0 })
    }

    @Test
    fun parsed_meta_drives_peer_status_summary() {
        val json = JSONArray()
            .put(serializeEnvelope(envelope(1, "peer", "text", now / 1000 - 60)))
            .put(serializeEnvelope(envelope(2, "me", "text", now / 1000 - 30)))
            .toString()
        val status = summarizePeerStatus(parseEnvelopeMeta(json), "me", now, zone)
        assertEquals(2, status.todayCount)
        assertEquals((now / 1000 - 30) * 1000, status.lastContactAt)
    }

    @Test
    fun malformed_json_returns_empty_list() {
        assertTrue(parseEnvelopeMeta("not json").isEmpty())
        assertTrue(parseEnvelopeMeta("").isEmpty())
        assertTrue(parseEnvelopeMeta("[{\"kind\":\"text\"}]").all { it.senderId.isEmpty() })
    }
}
