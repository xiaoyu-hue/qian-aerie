// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.core.storage.StoredEnvelope
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID

class MessageUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val outbox: Outbox,
    private val mediaStore: MediaStore,
) {
    /** 已解密明文缓存：发送与刷新每次都重算 cached()，历史消息不必再做 HPKE 解密。 */
    private val plainCache = PlainCache()

    /** 退出登录、重新配对或撤回后清空明文缓存，避免旧明文驻留内存。 */
    fun clearCache() = plainCache.clear()

    /** 失败气泡点按重试：重置该条发件箱条目的退避与永久失败标记。 */
    fun retry(clientMsgId: String) = outbox.reset(clientMsgId)

    fun cached(): List<ChatMessage> {
        val identity = vault.loadOrCreate()
        val me = prefs.accountId
        val result = mutableListOf<ChatMessage>()
        val recalled = mutableSetOf<String>()
        val readUpTo = mutableSetOf<String>()
        store.load().forEach { item ->
            val encrypted = if (item.senderId == me) item.selfCiphertextB64 else item.ciphertextB64
            val plain = decryptCached(encrypted, identity, item.aad) ?: return@forEach
            val key = messageKey(item.senderId, item.clientMsgId)
            when (item.kind) {
                "text" -> result.add(
                    ChatMessage(
                        key, plain, item.senderId == me,
                        item.createdAt * 1000, clientMsgId = item.clientMsgId,
                    )
                )
                "media" -> {
                    val payload = runCatching { JSONObject(plain) }.getOrNull() ?: return@forEach
                    val mediaId = payload.optString("media_id")
                    if (mediaId.isEmpty()) return@forEach
                    result.add(
                        ChatMessage(
                            key, "", item.senderId == me,
                            item.createdAt * 1000, kind = "media", mediaId = mediaId,
                            width = payload.optInt("width", 0),
                            height = payload.optInt("height", 0),
                            clientMsgId = item.clientMsgId,
                        )
                    )
                }
                "recall" -> runCatching { JSONObject(plain).getString("target_msg_id") }
                    .getOrNull()?.let { recallKey(item.senderId, it) }?.let(recalled::add)
                "read" -> runCatching { JSONObject(plain).getString("up_to_id") }
                    .getOrNull()?.let { receiptKey(item.senderId, me, it) }?.let(readUpTo::add)
                else -> Unit
            }
        }
        appendOutbox(outbox, me, identity, result) { encoded, aad ->
            decryptCached(encoded, identity, aad)
        }
        // 已撤回图片：删除本机明文缓存，避免撤回后照片仍留在磁盘上
        result.filter { it.key in recalled && it.kind == "media" && it.mediaId.isNotEmpty() }
            .forEach { mediaStore.delete(it.mediaId) }
        return applyReceipts(result, recalled, readUpTo).sortedBy { it.time }
    }

    suspend fun send(text: String): List<ChatMessage> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_TEXT_BYTES) { "消息过长，请缩短后再发送" }
        enqueue("text", bytes)
        return cached()
    }

    suspend fun sendRecall(targetMsgId: String): List<ChatMessage> {
        val payload = JSONObject().put("target_msg_id", targetMsgId).toString()
        enqueue("recall", payload.toByteArray(Charsets.UTF_8))
        return cached()
    }

    suspend fun sendRead(upToMsgId: String) {
        if (upToMsgId.isEmpty()) return
        val payload = JSONObject().put("up_to_id", upToMsgId).toString()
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
        // 严格按队列原序发送；永久失败的条目跳过，避免 4xx 卡死后续消息
        var sent = 0
        while (sent < 200) {
            val item = outbox.all().firstOrNull { !it.permanent } ?: return@withLock true
            val outcome = if (item.kind == "media_upload") {
                runCatching { uploadPendingMedia(item) }.fold(
                    onSuccess = { SendOutcome.SENT },
                    onFailure = { if (it is PermanentFailure) SendOutcome.PERMANENT else SendOutcome.RETRY },
                )
            } else {
                submitEnvelope(item)
            }
            when (outcome) {
                SendOutcome.SENT -> sent++
                SendOutcome.RETRY -> {
                    outbox.markFailure(item.clientMsgId)
                    return@withLock false
                }
                SendOutcome.PERMANENT -> {
                    outbox.markPermanentFailure(item.clientMsgId)
                    sent++
                }
            }
        }
        false
    }

    private suspend fun submitEnvelope(item: OutboxItem): SendOutcome {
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
        }.getOrNull() ?: return SendOutcome.RETRY
        if (!response.isSuccessful) {
            return if (isPermanentHttp(response.code())) SendOutcome.PERMANENT else SendOutcome.RETRY
        }
        val id = runCatching { Json.objectOf(response.body().orEmpty()).getLong("id") }
            .getOrNull() ?: return SendOutcome.RETRY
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
        return SendOutcome.SENT
    }

    /** 上传一张待传图片的密文，生成 media 信封并替换发件箱里的 media_upload 条目。 */
    private suspend fun uploadPendingMedia(item: OutboxItem) {
        val cipher = mediaStore.getRaw("c" + item.clientMsgId)
            ?: throw PermanentFailure()
        val upload = client.api().uploadMedia(
            item.clientMsgId,
            cipher.toRequestBody("application/octet-stream".toMediaType()),
        )
        if (!upload.isSuccessful) {
            if (isPermanentHttp(upload.code())) throw PermanentFailure()
            throw IllegalStateException(Json.errorMessage(upload.errorBody()?.string().orEmpty()))
        }
        val mediaId = Json.objectOf(upload.body().orEmpty()).getString("id")
        // 上传成功：把本地明文从临时 msgId 改名为服务端 mediaId，不保留两份副本
        mediaStore.rename(item.clientMsgId, mediaId)
        val metadata = JSONObject().apply {
            put("media_id", mediaId)
            put("mime", "image/jpeg")
            put("width", item.width)
            put("height", item.height)
            put("key", item.fileKeyB64)
            put("iv", item.fileIvB64)
            put("has_location", item.hasLocation)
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
        encoded: String,
        identity: IdentityKeyPair,
        aad: String,
    ): String? {
        val cacheKey = plainCacheKey(aad, encoded)
        plainCache.get(cacheKey)?.let { return it }
        val plain = decryptOrNull(encoded, identity, aad) ?: return null
        plainCache.put(cacheKey, plain)
        return plain
    }

    private fun decryptOrNull(
        encoded: String,
        identity: IdentityKeyPair,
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

    private fun parseEnvelope(o: JSONObject) = StoredEnvelope(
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
