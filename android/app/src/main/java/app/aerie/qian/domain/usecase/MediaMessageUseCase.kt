package app.aerie.qian.domain.usecase

import android.content.Context
import android.net.Uri
import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.MediaCipher
import app.aerie.qian.core.media.ImageCompressor
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import app.aerie.qian.core.storage.Preferences
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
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
    suspend fun sendImage(uri: Uri): ChatMessage {
        require(prefs.pairId.isNotEmpty()) { "尚未配对" }
        val compressed = ImageCompressor.compress(context, uri)
        val key = MediaCipher.generateKey()
        val iv = MediaCipher.generateIv()
        val cipherBytes = MediaCipher.encrypt(compressed.bytes, key, iv)
        val msgId = UUID.randomUUID().toString()

        val upload = client.api().uploadMedia(
            msgId,
            cipherBytes.toRequestBody("application/octet-stream".toMediaType()),
        )
        if (!upload.isSuccessful) {
            throw IllegalStateException(Json.errorMessage(upload.errorBody()?.string().orEmpty()))
        }
        val mediaId = Json.objectOf(upload.body().orEmpty()).getString("id")
        mediaStore.put(mediaId, compressed.bytes)

        val metadata = JSONObject().apply {
            put("media_id", mediaId)
            put("mime", "image/jpeg")
            put("width", compressed.width)
            put("height", compressed.height)
            put("key", IdentityKey.toBase64(key))
            put("iv", IdentityKey.toBase64(iv))
        }.toString()
        return enqueueMetadata(msgId, mediaId, metadata)
    }

    private fun enqueueMetadata(msgId: String, mediaId: String, metadata: String): ChatMessage {
        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, "media", msgId)
        val identity = vault.loadOrCreate()
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        val plain = metadata.toByteArray(Charsets.UTF_8)
        outbox.add(
            OutboxItem(
                clientMsgId = msgId,
                aad = aad,
                ciphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, peer, aad)),
                selfCiphertextB64 = IdentityKey.toBase64(HpkeCipher.encrypt(plain, identity.publicKey, aad)),
                attempts = 0,
                nextRetryAt = 0L,
                kind = "media",
                mediaId = mediaId,
            )
        )
        return ChatMessage(
            key = msgId,
            text = "",
            outgoing = true,
            time = System.currentTimeMillis(),
            status = "sending",
            kind = "media",
            mediaId = mediaId,
        )
    }

    /** 若本地没有该图片明文缓存，从服务端取密文并用信封里的密钥解密。 */
    suspend fun ensureMedia(mediaId: String) {
        if (mediaId.isEmpty() || mediaStore.has(mediaId)) return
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

    private fun metadataOf(mediaId: String): JSONObject? {
        val identity = vault.loadOrCreate()
        for (item in store.load().filter { it.kind == "media" }) {
            val encoded = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
            val plain = decrypt(encoded, identity, item.aad) ?: continue
            val obj = runCatching { JSONObject(plain) }.getOrNull() ?: continue
            if (obj.optString("media_id") == mediaId) return obj
        }
        return null
    }

    private fun decrypt(
        encoded: String,
        identity: IdentityKeyPair,
        aad: String,
    ): String? = runCatching {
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

    fun cachedFile(mediaId: String) = mediaStore.file(mediaId).takeIf { it.isFile }
}
