// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import android.content.Context
import android.net.Uri
import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.MediaCipher
import app.aerie.qian.core.media.ImageCompressor
import app.aerie.qian.core.media.MediaMetadata
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import app.aerie.qian.core.storage.Preferences
import org.json.JSONObject
import java.util.UUID

/** 图片加密收发：文件用一次性密钥加密，密钥与元数据由 HPKE 信封保护。 */
class MediaMessageUseCase(
    private val context: Context,
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val outbox: Outbox,
    private val mediaStore: MediaStore,
) {
    /**
     * 发图先本地加密落盘并进发件箱，不依赖当前网络；
     * 密文上传与 media 信封提交由 flushOutbox 完成（服务端按 client_msg_id 幂等）。
     */
    suspend fun sendImage(uri: Uri, hasLocation: Boolean = false): ChatMessage {
        require(prefs.pairId.isNotEmpty()) { "尚未配对" }
        val compressed = ImageCompressor.compress(context, uri)
        val key = MediaCipher.generateKey()
        val iv = MediaCipher.generateIv()
        val cipherBytes = MediaCipher.encrypt(compressed.bytes, key, iv)
        val msgId = UUID.randomUUID().toString()
        mediaStore.put(msgId, compressed.bytes)
        mediaStore.putRaw("c$msgId", cipherBytes)

        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, "media", msgId)
        outbox.add(
            OutboxItem(
                clientMsgId = msgId,
                aad = aad,
                ciphertextB64 = "",
                selfCiphertextB64 = "",
                attempts = 0,
                nextRetryAt = 0L,
                kind = "media_upload",
                width = compressed.width,
                height = compressed.height,
                fileKeyB64 = IdentityKey.toBase64(key),
                fileIvB64 = IdentityKey.toBase64(iv),
                hasLocation = hasLocation,
            )
        )
        return ChatMessage(
            key = msgId,
            text = "",
            outgoing = true,
            time = System.currentTimeMillis(),
            status = "sending",
            kind = "media",
            mediaId = msgId,
        )
    }

    /** 若本地没有该图片明文缓存，从服务端取密文并用信封里的密钥解密。 */
    suspend fun ensureMedia(mediaId: String) {
        if (mediaId.isEmpty() || !mediaStore.isValidId(mediaId) || mediaStore.has(mediaId)) return
        val now = System.currentTimeMillis()
        if ((retryAfter[mediaId] ?: 0L) > now) throw IllegalStateException("图片暂时无法加载，请稍后重试")
        try {
            downloadAndStore(mediaId)
            retryAfter.remove(mediaId)
        } catch (exc: Exception) {
            retryAfter[mediaId] = now + FAILURE_COOLDOWN_MS
            throw exc
        }
    }

    private suspend fun downloadAndStore(mediaId: String) {
        val metadata = metadataOf(mediaId)
            ?: throw IllegalStateException("找不到图片密钥元数据")
        val response = client.api().downloadMedia(mediaId)
        if (!response.isSuccessful) {
            throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        }
        val cipherBytes = response.body()?.bytes()
            ?: throw IllegalStateException("密文文件为空")
        val plain = MediaCipher.decrypt(
            cipherBytes,
            IdentityKey.fromBase64(metadata.getString("key")),
            IdentityKey.fromBase64(metadata.getString("iv")),
        )
        mediaStore.put(mediaId, plain)
    }

    /** media_id -> 元数据索引：按信封游标缓存，避免每张缺图都全量 HPKE 扫描（O(n²)）。 */
    private fun metadataIndex(): Map<String, JSONObject> {
        val cursor = store.lastCursor()
        metadataCache?.let { (cachedCursor, map) -> if (cachedCursor == cursor) return map }
        val identity = vault.loadOrCreate()
        val map = mutableMapOf<String, JSONObject>()
        for (item in store.load().filter { it.kind == "media" }) {
            val encoded = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
            val plain = MediaMetadata.decrypt(encoded, item.aad, identity) ?: continue
            val obj = runCatching { JSONObject(plain) }.getOrNull() ?: continue
            val id = obj.optString("media_id")
            if (id.isNotEmpty()) map[id] = obj
        }
        metadataCache = cursor to map
        return map
    }

    private fun metadataOf(mediaId: String): JSONObject? = metadataIndex()[mediaId]

    fun cachedFile(mediaId: String) =
        if (!mediaStore.isValidId(mediaId)) null else mediaStore.file(mediaId).takeIf { it.isFile }

    @Volatile
    private var metadataCache: Pair<Long, Map<String, JSONObject>>? = null

    /** 下载失败后的短暂冷却，避免每次轮询对同一张不可用图片反复请求。 */
    private val retryAfter = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private companion object {
        const val FAILURE_COOLDOWN_MS = 60_000L
    }
}
