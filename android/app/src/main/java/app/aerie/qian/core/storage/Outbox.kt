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
)

/** 断网待发队列：只存密文与幂等键，不含明文。 */
class Outbox(context: Context) {
    private val file = File(context.filesDir, "outbox.json")
    private val lock = Any()

    fun all(): List<OutboxItem> = synchronized(lock) {
        if (!file.exists()) return@synchronized emptyList()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        (0 until array.length()).map { i -> parse(array.getJSONObject(i)) }
    }

    fun add(item: OutboxItem) = synchronized(lock) {
        val items = allMutable() + item
        write(items)
    }

    fun remove(clientMsgId: String) = synchronized(lock) {
        write(allMutable().filterNot { it.clientMsgId == clientMsgId })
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
        file.writeText(array.toString(), Charsets.UTF_8)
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
    }
}
