// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import android.util.Base64
import app.aerie.qian.core.crypto.KeyStoreVault
import org.json.JSONArray
import org.json.JSONObject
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
)

/**
 * 断网待发队列：文字只存密文与幂等键；待上传图片另存一次性文件密钥与宽高，
 * 文件密钥与 IV 经 AndroidKeyStore AES-GCM 封装后落盘，正文不出现在此文件。
 */
class Outbox(context: Context, private val vault: KeyStoreVault) {
    private val file = File(context.filesDir, "outbox.json")
    private val lock = Any()

    fun all(): List<OutboxItem> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        val array = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrElse {
            // 队列文件损坏时改名保留现场并返回空队列，避免应用启动即崩溃
            file.renameTo(File(file.parentFile, "outbox.json.bad"))
            return@synchronized emptyList()
        }
        (0 until array.length()).mapNotNull { i ->
            runCatching { parse(array.getJSONObject(i)) }.getOrNull()
        }
    }

    fun add(item: OutboxItem) = synchronized(lock) {
        val items = allMutable() + item
        write(items)
    }

    /** 按 clientMsgId（可选限定 kind）删除；media_upload 与其转换出的 media 信封共用同一 id，必须按 kind 区分。 */
    fun remove(clientMsgId: String, kind: String? = null) = synchronized(lock) {
        write(allMutable().filterNot { it.clientMsgId == clientMsgId && (kind == null || it.kind == kind) })
    }

    fun reset(clientMsgId: String) = synchronized(lock) {
        write(allMutable().map { item ->
            if (item.clientMsgId == clientMsgId) {
                item.copy(attempts = 0, nextRetryAt = 0L, permanent = false)
            } else item
        })
    }

    fun markFailure(clientMsgId: String) = synchronized(lock) {
        val updated = allMutable().map { item ->
            if (item.clientMsgId == clientMsgId) {
                item.copy(
                    attempts = item.attempts + 1,
                    nextRetryAt = System.currentTimeMillis() + retryDelayMs(item.attempts + 1),
                )
            } else item
        }
        write(updated)
    }

    fun markPermanentFailure(clientMsgId: String) = synchronized(lock) {
        val updated = allMutable().map { item ->
            if (item.clientMsgId == clientMsgId) {
                item.copy(attempts = item.attempts + 1, nextRetryAt = 0L, permanent = true)
            } else item
        }
        write(updated)
    }

    fun clear() = synchronized(lock) {
        file.delete()
        File(file.parentFile, "outbox.json.bad").delete()
    }

    private fun allMutable(): MutableList<OutboxItem> = all().toMutableList()

    private fun write(items: List<OutboxItem>) {
        val array = JSONArray()
        items.forEach { array.put(serialize(it)) }
        // 先写临时文件再原子替换，避免并发写导致 JSON 损坏
        val tmp = File(file.parentFile, "outbox.json.tmp")
        tmp.writeText(array.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(array.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun parse(o: JSONObject) = OutboxItem(
        clientMsgId = o.getString("client_msg_id"),
        aad = o.getString("aad"),
        ciphertextB64 = o.getString("ciphertext"),
        selfCiphertextB64 = o.getString("self_ciphertext"),
        attempts = o.optInt("attempts", 0),
        nextRetryAt = o.optLong("next_retry_at", 0L),
        kind = o.optString("kind", "text"),
        mediaId = o.optString("media_id", ""),
        width = o.optInt("width", 0),
        height = o.optInt("height", 0),
        fileKeyB64 = readSecret(o, "file_key_sealed", "file_key"),
        fileIvB64 = readSecret(o, "file_iv_sealed", "file_iv"),
        permanent = o.optBoolean("permanent", false),
    )

    private fun serialize(item: OutboxItem) = JSONObject().apply {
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
        put("permanent", item.permanent)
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

    private fun readSecret(o: JSONObject, sealedKey: String, legacyKey: String): String {
        val sealed = o.optString(sealedKey, "")
        if (sealed.isNotEmpty()) {
            val opened = runCatching {
                Base64.encodeToString(
                    vault.openBytes(Base64.decode(sealed, Base64.NO_WRAP)),
                    Base64.NO_WRAP,
                )
            }.getOrNull()
            if (!opened.isNullOrEmpty()) return opened
        }
        return o.optString(legacyKey, "")
    }
}
