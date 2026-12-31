// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class StoredEnvelope(
    val id: Long,
    val clientMsgId: String,
    val senderId: String,
    val kind: String,
    val ciphertextB64: String,
    val aad: String,
    val createdAt: Long,
    val selfCiphertextB64: String = "",
)

class EnvelopeStore(context: Context) {
    private val file = File(context.filesDir, "envelopes.json")
    private val lock = Any()

    fun load(): List<StoredEnvelope> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        (0 until array.length()).map { i -> parse(array.getJSONObject(i)) }
    }

    fun merge(incoming: List<StoredEnvelope>) = synchronized(lock) {
        val existing = load().associateBy { it.id }.toMutableMap()
        incoming.forEach { existing[it.id] = it }
        writeAll(existing.values.sortedBy { it.id })
    }

    /** 仅保留满足条件的信封；用于清理调试注入的数据。 */
    fun retain(keep: (StoredEnvelope) -> Boolean) = synchronized(lock) {
        writeAll(load().filter(keep))
    }

    private fun writeAll(all: List<StoredEnvelope>) {
        val array = JSONArray()
        all.forEach { array.put(serialize(it)) }
        // 先写临时文件再原子替换，避免并发写导致 JSON 损坏
        val tmp = File(file.parentFile, "envelopes.json.tmp")
        tmp.writeText(array.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(array.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun lastCursor(): Long = load().maxOfOrNull { it.id } ?: 0L

    fun clear() = synchronized(lock) {
        file.delete()
        File(file.parentFile, "envelopes.json.tmp").delete()
    }

    private fun parse(o: JSONObject) = StoredEnvelope(
        id = o.getLong("id"),
        clientMsgId = o.getString("client_msg_id"),
        senderId = o.getString("sender_id"),
        kind = o.getString("kind"),
        ciphertextB64 = o.getString("ciphertext"),
        aad = o.getString("aad"),
        createdAt = o.getLong("created_at"),
        selfCiphertextB64 = o.optString("self_ciphertext", ""),
    )

    private fun serialize(e: StoredEnvelope) = JSONObject().apply {
        put("id", e.id)
        put("client_msg_id", e.clientMsgId)
        put("sender_id", e.senderId)
        put("kind", e.kind)
        put("ciphertext", e.ciphertextB64)
        put("aad", e.aad)
        put("created_at", e.createdAt)
        put("self_ciphertext", e.selfCiphertextB64)
    }
}
