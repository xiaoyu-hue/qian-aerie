// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
)

/**
 * 断网待发队列：文字只存密文与幂等键；待上传图片另存一次性文件密钥与宽高，
 * 密文字节本身放在 MediaStore 的暂存位，恢复密钥与消息正文不出现在此文件。
 */
class Outbox(context: Context) {
    private val file = File(context.filesDir, "outbox.json")
    private val lock = Any()

    fun all(): List<OutboxItem> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        val array = runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrElse {
            // 队列文件损坏时改名保留现场并返回空队列，避免应用启动即崩溃
            file.renameTo(File(file.parentFile, "outbox.json.bad"))
            return@synchronized emptyList()
        }
        (0 until array.length()).map { i -> parse(array.getJSONObject(i)) }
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
            if (item.clientMsgId == clientMsgId) item.copy(attempts = 0, nextRetryAt = 0L) else item
        })
    }

    fun markFailure(clientMsgId: String) = synchronized(lock) {
        val updated = allMutable().map { item ->
            if (item.clientMsgId == clientMsgId) {
                val attempts = item.attempts + 1
                val delayMs = (1_000L shl minOf(attempts, 6)).coerceAtMost(60_000L)
                item.copy(attempts = attempts, nextRetryAt = System.currentTimeMillis() + delayMs)
            } else item
        }
        write(updated)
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
        fileKeyB64 = o.optString("file_key", ""),
        fileIvB64 = o.optString("file_iv", ""),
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
        put("file_key", item.fileKeyB64)
        put("file_iv", item.fileIvB64)
    }
}
