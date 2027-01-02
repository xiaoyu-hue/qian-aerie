// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.core.database.sqlite.transaction
import app.aerie.qian.core.crypto.KeyStoreVault
import org.json.JSONArray
import java.io.File

/** 指数退避：第 n 次失败后等待 2^n 秒，最长 60 秒。纯函数便于单测。 */
internal fun retryDelayMs(attempts: Int): Long =
    (1_000L shl minOf(attempts, 6)).coerceAtMost(60_000L)

data class OutboxItem(
    val clientMsgId: String,
    val aad: String,
    val ciphertextB64: String,
    val selfCiphertextB64: String,
    val attempts: Int,
    val nextRetryAt: Long,
    val kind: String = "text",
    val mediaId: String = "",
    /** 仅 media_upload 使用：待上传图片的宽高与一次性文件密钥（base64）。 */
    val width: Int = 0,
    val height: Int = 0,
    val fileKeyB64: String = "",
    val fileIvB64: String = "",
    /** 4xx 等不可重试失败：保留展示但不再阻塞后续队列，等待用户手动重试。 */
    val permanent: Boolean = false,
    /** 仅 media_upload 使用：拍照时是否附带本机粗化位置标记。 */
    val hasLocation: Boolean = false,
)

/**
 * 断网待发队列（SQLite 表 outbox，按 id 保持入队顺序）：文字只存密文与幂等键；
 * 待上传图片另存一次性文件密钥与宽高，文件密钥与 IV 经 AndroidKeyStore AES-GCM 封装后落盘，
 * 正文不出现在数据库里。旧版 outbox.json 在首次打开时一次性迁入并改名 .migrated。
 */
class Outbox(
    context: Context,
    private val vault: KeyStoreVault,
    private val db: AerieDatabase = AerieDatabase(context),
) {
    private val filesDir = context.applicationContext.filesDir
    private val legacyFile = File(filesDir, "outbox.json")
    private val lock = Any()

    init {
        migrateLegacy()
    }

    fun all(): List<OutboxItem> = synchronized(lock) {
        val result = mutableListOf<OutboxItem>()
        db.readableDatabase.rawQuery(
            "SELECT client_msg_id, aad, ciphertext, self_ciphertext, attempts, next_retry_at, " +
                "kind, media_id, width, height, file_key_sealed, file_iv_sealed, file_key, file_iv, " +
                "permanent, has_location FROM outbox ORDER BY id ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    OutboxItem(
                        clientMsgId = c.getString(0),
                        aad = c.getString(1),
                        ciphertextB64 = c.getString(2),
                        selfCiphertextB64 = c.getString(3),
                        attempts = c.getInt(4),
                        nextRetryAt = c.getLong(5),
                        kind = c.getString(6),
                        mediaId = c.getString(7),
                        width = c.getInt(8),
                        height = c.getInt(9),
                        fileKeyB64 = readSecret(c.getString(10), c.getString(12)),
                        fileIvB64 = readSecret(c.getString(11), c.getString(13)),
                        permanent = c.getInt(14) != 0,
                        hasLocation = c.getInt(15) != 0,
                    ),
                )
            }
        }
        result
    }

    fun add(item: OutboxItem) = synchronized(lock) {
        val values = ContentValues().apply {
            put("client_msg_id", item.clientMsgId)
            put("aad", item.aad)
            put("ciphertext", item.ciphertextB64)
            put("self_ciphertext", item.selfCiphertextB64)
            put("attempts", item.attempts)
            put("next_retry_at", item.nextRetryAt)
            put("kind", item.kind)
            put("media_id", item.mediaId)
            put("width", item.width)
            put("height", item.height)
            put("file_key_sealed", sealSecret(item.fileKeyB64))
            put("file_iv_sealed", sealSecret(item.fileIvB64))
            put("file_key", "")
            put("file_iv", "")
            put("permanent", if (item.permanent) 1 else 0)
            put("has_location", if (item.hasLocation) 1 else 0)
        }
        db.writableDatabase.insertOrThrow("outbox", null, values)
    }

    /** 按 clientMsgId（可选限定 kind）删除；media_upload 与其转换出的 media 信封共用同一 id，必须按 kind 区分。 */
    fun remove(clientMsgId: String, kind: String? = null) = synchronized(lock) {
        val where = if (kind == null) "client_msg_id=?" else "client_msg_id=? AND kind=?"
        val args = if (kind == null) arrayOf(clientMsgId) else arrayOf(clientMsgId, kind)
        db.writableDatabase.delete("outbox", where, args)
    }

    fun reset(clientMsgId: String) = synchronized(lock) {
        val values = ContentValues().apply {
            put("attempts", 0)
            put("next_retry_at", 0L)
            put("permanent", 0)
        }
        db.writableDatabase.update("outbox", values, "client_msg_id=?", arrayOf(clientMsgId))
    }

    fun markFailure(clientMsgId: String) = synchronized(lock) {
        val writable = db.writableDatabase
        val rows = mutableListOf<Pair<Long, Int>>()
        writable.rawQuery(
            "SELECT id, attempts FROM outbox WHERE client_msg_id=? ORDER BY id ASC",
            arrayOf(clientMsgId),
        ).use { c ->
            while (c.moveToNext()) rows.add(c.getLong(0) to c.getInt(1))
        }
        rows.forEach { (id, attempts) ->
            val values = ContentValues().apply {
                put("attempts", attempts + 1)
                put("next_retry_at", System.currentTimeMillis() + retryDelayMs(attempts + 1))
            }
            writable.update("outbox", values, "id=?", arrayOf(id.toString()))
        }
    }

    fun markPermanentFailure(clientMsgId: String) = synchronized(lock) {
        db.writableDatabase.execSQL(
            "UPDATE outbox SET attempts = attempts + 1, next_retry_at = 0, permanent = 1 " +
                "WHERE client_msg_id = ?",
            arrayOf(clientMsgId),
        )
    }

    fun clear() = synchronized(lock) {
        db.writableDatabase.delete("outbox", null, null)
        listOf("", ".tmp", ".bad", ".migrated").forEach { suffix ->
            File(filesDir, "outbox.json$suffix").delete()
        }
    }

    private fun migrateLegacy() = synchronized(lock) {
        if (!legacyFile.exists()) return@synchronized
        val array = runCatching { JSONArray(legacyFile.readText(Charsets.UTF_8)) }.getOrNull()
        if (array == null) {
            legacyFile.renameTo(File(filesDir, "outbox.json.bad"))
            return@synchronized
        }
        // 表里已有新数据（迁移完成后又产生了队列）时只改名旧文件，避免重复入队
        val alreadyMigrated = db.readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox", null).use {
            it.moveToFirst() && it.getInt(0) > 0
        }
        if (!alreadyMigrated) {
            db.writableDatabase.transaction {
                (0 until array.length()).forEach { i ->
                    val o = runCatching { array.getJSONObject(i) }.getOrNull() ?: return@forEach
                    val values = ContentValues().apply {
                        put("client_msg_id", o.getString("client_msg_id"))
                        put("kind", o.optString("kind", "text"))
                        put("aad", o.getString("aad"))
                        put("ciphertext", o.getString("ciphertext"))
                        put("self_ciphertext", o.getString("self_ciphertext"))
                        put("attempts", o.optInt("attempts", 0))
                        put("next_retry_at", o.optLong("next_retry_at", 0L))
                        put("media_id", o.optString("media_id", ""))
                        put("width", o.optInt("width", 0))
                        put("height", o.optInt("height", 0))
                        put("file_key_sealed", o.optString("file_key_sealed", ""))
                        put("file_iv_sealed", o.optString("file_iv_sealed", ""))
                        put("file_key", o.optString("file_key", ""))
                        put("file_iv", o.optString("file_iv", ""))
                        put("permanent", if (o.optBoolean("permanent", false)) 1 else 0)
                        put("has_location", if (o.optBoolean("has_location", false)) 1 else 0)
                    }
                    insertOrThrow("outbox", null, values)
                }
            }
        }
        legacyFile.renameTo(File(filesDir, "outbox.json.migrated"))
    }

    private fun sealSecret(value: String): String {
        if (value.isEmpty()) return ""
        return runCatching {
            Base64.encodeToString(
                vault.sealBytes(Base64.decode(value, Base64.NO_WRAP)),
                Base64.NO_WRAP,
            )
        }.getOrDefault("")
    }

    private fun readSecret(sealed: String, legacy: String): String {
        if (sealed.isNotEmpty()) {
            val opened = runCatching {
                Base64.encodeToString(
                    vault.openBytes(Base64.decode(sealed, Base64.NO_WRAP)),
                    Base64.NO_WRAP,
                )
            }.getOrNull()
            if (!opened.isNullOrEmpty()) return opened
        }
        return legacy
    }
}
