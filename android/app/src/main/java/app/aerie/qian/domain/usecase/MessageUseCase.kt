// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.core.storage.StoredEnvelope
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.sync.withLock
import java.util.UUID

data class ChatMessage(
    val key: String,
    val text: String,
    val outgoing: Boolean,
    val time: Long,
    val status: String = "sent",
    val kind: String = "text",
    val mediaId: String = "",
    val recalled: Boolean = false,
    val read: Boolean = false,
)

class MessageUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val outbox: Outbox,
    private val mediaStore: MediaStore,
) {
    /** 已解密明文缓存：发送与刷新每次都重算 cached()，历史消息不必再做 HPKE 解密。 */
    private val plainCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun cached(): List<ChatMessage> {
        val identity = vault.loadOrCreate()
        val result = mutableListOf<ChatMessage>()
        val recalled = mutableSetOf<String>()
        val readUpTo = mutableSetOf<String>()
        store.load().forEach { item ->
            val encrypted = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
            val plain = decryptCached(item.clientMsgId, encrypted, identity, item.aad) ?: return@forEach
            when (item.kind) {
                "text" -> result.add(
                    ChatMessage(
                        item.clientMsgId, plain, item.senderId == prefs.accountId,
                        item.createdAt * 1000,
                    )
                )
                "media" -> {
                    val mediaId = runCatching { org.json.JSONObject(plain).getString("media_id") }.getOrNull()
                        ?: return@forEach
                    result.add(
                        ChatMessage(
                            item.clientMsgId, "", item.senderId == prefs.accountId,
                            item.createdAt * 1000, kind = "media", mediaId = mediaId,
                        )
                    )
                }
                "recall" -> {
                    val target = runCatching { org.json.JSONObject(plain).getString("target_msg_id") }.getOrNull()
                    if (target != null) recalled.add(target)
                }
                "read" -> {
                    val upTo = runCatching { org.json.JSONObject(plain).getString("up_to_id") }.getOrNull()
                    if (upTo != null) readUpTo.add(upTo)
                }
                else -> Unit
            }
        }
        val now = System.currentTimeMillis()
        outbox.all().forEach { item ->
            // 待上传图片：密钥元数据还没生成，用 clientMsgId 作为本地展示键
            if (item.kind == "media_upload") {
                val status = if (item.attempts > 0 && item.nextRetryAt > now) "failed" else "sending"
                result.add(
                    ChatMessage(item.clientMsgId, "", true, now, status, "media", item.clientMsgId)
                )
                return@forEach
            }
            // 已读/撤回回执在发件箱里排队时不是聊天气泡，不能按正文渲染
            if (item.kind != "text" && item.kind != "media") return@forEach
            val plain = decryptCached(item.clientMsgId, item.selfCiphertextB64, identity, item.aad) ?: return@forEach
            if (result.any { it.key == item.clientMsgId }) return@forEach
            val text = if (item.kind == "media") "" else plain
            val mediaId = if (item.kind == "media") {
                runCatching { org.json.JSONObject(plain).getString("media_id") }.getOrDefault("")
            } else ""
            val status = if (item.attempts > 0 && item.nextRetryAt > now) "failed" else "sending"
            result.add(
                ChatMessage(
                    item.clientMsgId, text, true, now,
                    status, item.kind, mediaId,
                )
            )
        }
        return result.map { msg ->
            val marked = if (msg.key in recalled) msg.copy(text = "", recalled = true) else msg
            if (marked.outgoing && marked.key in readUpTo) marked.copy(read = true) else marked
        }.sortedBy { it.time }
    }

    suspend fun send(text: String): List<ChatMessage> {
        enqueue("text", text.toByteArray(Charsets.UTF_8))
        return cached()
    }

    suspend fun sendRecall(targetMsgId: String): List<ChatMessage> {
        val payload = org.json.JSONObject().put("target_msg_id", targetMsgId).toString()
        enqueue("recall", payload.toByteArray(Charsets.UTF_8))
        return cached()
    }

    suspend fun sendRead(upToMsgId: String) {
        if (upToMsgId.isEmpty()) return
        val payload = org.json.JSONObject().put("up_to_id", upToMsgId).toString()
        enqueue("read", payload.toByteArray(Charsets.UTF_8))
    }

    private fun enqueue(kind: String, plain: ByteArray): String {
        require(prefs.pairId.isNotEmpty()) { "尚未配对" }
        val msgId = UUID.randomUUID().toString()
        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, kind, msgId)
        val identity = vault.loadOrCreate()
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        outbox.add(
            OutboxItem(
                clientMsgId = msgId,
                aad = aad,
                ciphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, peer, aad)),
                selfCiphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, identity.publicKey, aad)),
                attempts = 0,
                nextRetryAt = 0L,
                kind = kind,
            )
        )
        return msgId
    }

    /** 补发与拉取共用一把锁：避免并发 pull/merge 基于旧快照互相覆盖信封（丢消息）。 */
    private val networkMutex = kotlinx.coroutines.sync.Mutex()

    /** 单飞：聊天发送、SSE 定时刷新可能并发触发补发，串行化避免重复转换与写坏队列。 */
    suspend fun flushOutbox(): Boolean = networkMutex.withLock {
        if (prefs.pairId.isEmpty()) return@withLock false
        // 严格按队列原序、每次只取队首发送：跳过退避中条目或遇错继续都会让后面的消息抢跑
        var sent = 0
        while (sent < 200) {
            val item = outbox.all().firstOrNull() ?: return@withLock true
            val ok = if (item.kind == "media_upload") {
                runCatching { uploadPendingMedia(item) }.isSuccess
            } else {
                submitEnvelope(item)
            }
            if (!ok) {
                outbox.markFailure(item.clientMsgId)
                return@withLock false
            }
            sent++
        }
        false
    }

    private suspend fun submitEnvelope(item: OutboxItem): Boolean {
        val response = runCatching {
            client.api().submitEnvelope(
                Json.body(
                    "client_msg_id" to item.clientMsgId,
                    "kind" to item.kind,
                    "schema_version" to 1,
                    "ciphertext" to item.ciphertextB64,
                    "self_ciphertext" to item.selfCiphertextB64,
                    "aad" to item.aad,
                ),
            )
        }.getOrNull() ?: return false
        if (!response.isSuccessful) return false
        val id = Json.objectOf(response.body().orEmpty()).getLong("id")
        store.merge(
            listOf(
                StoredEnvelope(
                    id = id,
                    clientMsgId = item.clientMsgId,
                    senderId = prefs.accountId,
                    kind = item.kind,
                    ciphertextB64 = item.ciphertextB64,
                    aad = item.aad,
                    createdAt = System.currentTimeMillis() / 1000,
                    selfCiphertextB64 = item.selfCiphertextB64,
                )
            ),
        )
        outbox.remove(item.clientMsgId, item.kind)
        return true
    }

    /** 上传一张待传图片的密文，生成 media 信封并替换发件箱里的 media_upload 条目。 */
    private suspend fun uploadPendingMedia(item: OutboxItem) {
        val cipher = mediaStore.getRaw("c" + item.clientMsgId)
            ?: throw IllegalStateException("待上传密文缺失")
        val upload = client.api().uploadMedia(
            item.clientMsgId,
            cipher.toRequestBody("application/octet-stream".toMediaType()),
        )
        if (!upload.isSuccessful) {
            throw IllegalStateException(Json.errorMessage(upload.errorBody()?.string().orEmpty()))
        }
        val mediaId = Json.objectOf(upload.body().orEmpty()).getString("id")
        mediaStore.get(item.clientMsgId)?.let { mediaStore.put(mediaId, it) }
        val metadata = org.json.JSONObject().apply {
            put("media_id", mediaId)
            put("mime", "image/jpeg")
            put("width", item.width)
            put("height", item.height)
            put("key", item.fileKeyB64)
            put("iv", item.fileIvB64)
        }.toString()
        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, "media", item.clientMsgId)
        val identity = vault.loadOrCreate()
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        val plain = metadata.toByteArray(Charsets.UTF_8)
        // 先落队列、再按 kind 精确移除 media_upload，最后清暂存密文；顺序颠倒会丢失信封
        outbox.add(
            OutboxItem(
                clientMsgId = item.clientMsgId,
                aad = aad,
                ciphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, peer, aad)),
                selfCiphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, identity.publicKey, aad)),
                attempts = 0,
                nextRetryAt = 0L,
                kind = "media",
                mediaId = mediaId,
            )
        )
        outbox.remove(item.clientMsgId, "media_upload")
        mediaStore.deleteRaw("c" + item.clientMsgId)
    }

    suspend fun pull(): List<ChatMessage> = networkMutex.withLock {
        val response = client.api().pullEnvelopes(store.lastCursor())
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val array = Json.arrayOf(Json.objectOf(body).getString("envelopes"))
        val incoming = (0 until array.length()).map { i -> parseEnvelope(array.getJSONObject(i)) }
        store.merge(incoming)
        cached()
    }

    private fun decryptCached(
        key: String,
        encoded: String,
        identity: app.aerie.qian.core.crypto.IdentityKeyPair,
        aad: String,
    ): String? {
        plainCache[key]?.let { return it }
        val plain = decryptOrNull(encoded, identity, aad) ?: return null
        plainCache[key] = plain
        return plain
    }

    private fun decryptOrNull(
        encoded: String,
        identity: app.aerie.qian.core.crypto.IdentityKeyPair,
        aad: String,
    ): String? {
        if (encoded.isEmpty()) return null
        return runCatching {
            String(
                HpkeCipher.decrypt(
                    IdentityKey.fromBase64(encoded),
                    identity.privateKey,
                    identity.publicKey,
                    aad,
                ),
                Charsets.UTF_8,
            )
        }.getOrNull()
    }

    private fun parseEnvelope(o: org.json.JSONObject) = StoredEnvelope(
        id = o.getLong("id"),
        clientMsgId = o.getString("client_msg_id"),
        senderId = o.getString("sender_id"),
        kind = o.getString("kind"),
        ciphertextB64 = o.getString("ciphertext"),
        aad = o.getString("aad"),
        createdAt = o.getLong("created_at"),
        selfCiphertextB64 = o.optString("self_ciphertext", ""),
    )
}
