// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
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

/**
 * 消息信封存储（SQLite 表 envelopes）。首次打开时把旧版 envelopes.json 一次性迁入，
 * 成功后旧文件改名 envelopes.json.migrated；损坏文件改名 .bad 后按空数据处理。
 */
class EnvelopeStore(
    context: Context,
    private val db: AerieDatabase = AerieDatabase(context),
) {
    private val filesDir = context.applicationContext.filesDir
    private val legacyFile = File(filesDir, "envelopes.json")
    private val lock = Any()

    init {
        migrateLegacy()
    }

    fun load(): List<StoredEnvelope> = synchronized(lock) {
        val result = mutableListOf<StoredEnvelope>()
        db.readableDatabase.rawQuery(
            "SELECT id, client_msg_id, sender_id, kind, ciphertext, aad, created_at, " +
                "self_ciphertext FROM envelopes ORDER BY id ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    StoredEnvelope(
                        id = c.getLong(0),
                        clientMsgId = c.getString(1),
                        senderId = c.getString(2),
                        kind = c.getString(3),
                        ciphertextB64 = c.getString(4),
                        aad = c.getString(5),
                        createdAt = c.getLong(6),
                        selfCiphertextB64 = c.getString(7),
                    ),
                )
            }
        }
        result
    }

    fun merge(incoming: List<StoredEnvelope>) = synchronized(lock) {
        if (incoming.isEmpty()) return@synchronized
        translate {
            incoming.forEach { insert(it) }
        }
    }

    /** 导入备份时仅补入本机缺失的信封，按 client_msg_id 去重并避免主键冲突。 */
    fun mergeMissing(incoming: List<StoredEnvelope>): Int = synchronized(lock) {
        if (incoming.isEmpty()) return@synchronized 0
        var added = 0
        translate {
            val existing = mutableSetOf<String>()
            db.writableDatabase.rawQuery("SELECT client_msg_id FROM envelopes", null).use { c ->
                while (c.moveToNext()) existing.add(c.getString(0))
            }
            var nextId = db.writableDatabase.rawQuery("SELECT COALESCE(MAX(id), 0) FROM envelopes", null)
                .use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
            incoming.forEach { e ->
                if (existing.add(e.clientMsgId)) {
                    val id = if (e.id > nextId) e.id else ++nextId
                    nextId = maxOf(nextId, id)
                    insert(e.copy(id = id))
                    added++
                }
            }
        }
        added
    }

    /** 仅保留满足条件的信封；用于清理调试注入的数据。 */
    fun retain(keep: (StoredEnvelope) -> Boolean) = synchronized(lock) {
        val kept = load().filter(keep)
        translate {
            db.writableDatabase.delete("envelopes", null, null)
            kept.forEach { insert(it) }
        }
    }

    fun lastCursor(): Long = synchronized(lock) {
        db.readableDatabase.rawQuery("SELECT COALESCE(MAX(id), 0) FROM envelopes", null).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    fun clear() = synchronized(lock) {
        db.writableDatabase.delete("envelopes", null, null)
        listOf("", ".tmp", ".bad", ".migrated").forEach { suffix ->
            File(filesDir, "envelopes.json$suffix").delete()
        }
    }

    private fun translate(block: () -> Unit) {
        db.writableDatabase.transaction { block() }
    }

    private fun insert(e: StoredEnvelope) {
        db.writableDatabase.insertWithOnConflict(
            "envelopes",
            null,
            valuesOf(e),
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun valuesOf(e: StoredEnvelope) = ContentValues().apply {
        put("id", e.id)
        put("client_msg_id", e.clientMsgId)
        put("sender_id", e.senderId)
        put("kind", e.kind)
        put("ciphertext", e.ciphertextB64)
        put("aad", e.aad)
        put("created_at", e.createdAt)
        put("self_ciphertext", e.selfCiphertextB64)
    }

    private fun migrateLegacy() = synchronized(lock) {
        if (!legacyFile.exists()) return@synchronized
        val array = runCatching { JSONArray(legacyFile.readText(Charsets.UTF_8)) }.getOrNull()
        if (array == null) {
            legacyFile.renameTo(File(filesDir, "envelopes.json.bad"))
            return@synchronized
        }
        val items = (0 until array.length()).mapNotNull { i ->
            runCatching { parseEnvelope(array.getJSONObject(i)) }.getOrNull()
        }
        translate { items.forEach { insert(it) } }
        legacyFile.renameTo(File(filesDir, "envelopes.json.migrated"))
    }
}

/** 信封落盘字段的唯一来源：旧文件迁移与测试共用，避免两套键名漂移。 */
internal fun serializeEnvelope(e: StoredEnvelope) = JSONObject().apply {
    put("id", e.id)
    put("client_msg_id", e.clientMsgId)
    put("sender_id", e.senderId)
    put("kind", e.kind)
    put("ciphertext", e.ciphertextB64)
    put("aad", e.aad)
    put("created_at", e.createdAt)
    put("self_ciphertext", e.selfCiphertextB64)
}

internal fun parseEnvelope(o: JSONObject) = StoredEnvelope(
    id = o.getLong("id"),
    clientMsgId = o.getString("client_msg_id"),
    senderId = o.getString("sender_id"),
    kind = o.getString("kind"),
    ciphertextB64 = o.getString("ciphertext"),
    aad = o.getString("aad"),
    createdAt = o.getLong("created_at"),
    selfCiphertextB64 = o.optString("self_ciphertext", ""),
)
