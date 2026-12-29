package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.Outbox
import app.aerie.qian.core.storage.OutboxItem
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.core.storage.StoredEnvelope
import java.util.UUID

data class ChatMessage(
    val key: String,
    val text: String,
    val outgoing: Boolean,
    val time: Long,
    val status: String = "sent",
)

class MessageUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
    private val outbox: Outbox,
) {
    fun cached(): List<ChatMessage> {
        val identity = vault.loadOrCreate()
        val result = mutableListOf<ChatMessage>()
        store.load()
            .filter { it.kind == "text" }
            .forEach { item ->
                val encrypted = if (item.senderId == prefs.accountId) item.selfCiphertextB64 else item.ciphertextB64
                val plain = decryptOrNull(encrypted, identity, item.aad) ?: return@forEach
                result.add(
                    ChatMessage(
                        item.clientMsgId,
                        plain,
                        item.senderId == prefs.accountId,
                        item.createdAt * 1000,
                    )
                )
            }
        outbox.all().forEach { item ->
            val plain = decryptOrNull(item.selfCiphertextB64, identity, item.aad) ?: return@forEach
            if (result.any { it.key == item.clientMsgId }) return@forEach
            result.add(ChatMessage(item.clientMsgId, plain, true, System.currentTimeMillis(), "sending"))
        }
        return result.sortedBy { it.time }
    }

    suspend fun send(text: String): List<ChatMessage> {
        require(prefs.pairId.isNotEmpty()) { "尚未配对" }
        val msgId = UUID.randomUUID().toString()
        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, "text", msgId)
        val identity = vault.loadOrCreate()
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        val plain = text.toByteArray(Charsets.UTF_8)
        val forPeer = HpkeCipher.encrypt(plain, peer, aad)
        val forSelf = HpkeCipher.encrypt(plain, identity.publicKey, aad)
        outbox.add(
            OutboxItem(
                clientMsgId = msgId,
                aad = aad,
                ciphertextB64 = IdentityKey.toBase64(forPeer),
                selfCiphertextB64 = IdentityKey.toBase64(forSelf),
                attempts = 0,
                nextRetryAt = 0L,
            )
        )
        return cached()
    }

    suspend fun flushOutbox(): Boolean {
        if (prefs.pairId.isEmpty()) return false
        var allDelivered = true
        val now = System.currentTimeMillis()
        for (item in outbox.all()) {
            if (item.nextRetryAt > now) {
                allDelivered = false
                continue
            }
            val response = runCatching {
                client.api().submitEnvelope(
                    Json.body(
                        "client_msg_id" to item.clientMsgId,
                        "kind" to "text",
                        "schema_version" to 1,
                        "ciphertext" to item.ciphertextB64,
                        "self_ciphertext" to item.selfCiphertextB64,
                        "aad" to item.aad,
                    ),
                )
            }.getOrNull()
            if (response?.isSuccessful == true) {
                val id = Json.objectOf(response.body().orEmpty()).getLong("id")
                store.merge(
                    listOf(
                        StoredEnvelope(
                            id = id,
                            clientMsgId = item.clientMsgId,
                            senderId = prefs.accountId,
                            kind = "text",
                            ciphertextB64 = item.ciphertextB64,
                            aad = item.aad,
                            createdAt = System.currentTimeMillis() / 1000,
                            selfCiphertextB64 = item.selfCiphertextB64,
                        )
                    ),
                )
                outbox.remove(item.clientMsgId)
            } else {
                outbox.markFailure(item.clientMsgId)
                allDelivered = false
            }
        }
        return allDelivered
    }

    suspend fun pull(): List<ChatMessage> {
        val response = client.api().pullEnvelopes(store.lastCursor())
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val array = Json.arrayOf(Json.objectOf(body).getString("envelopes"))
        val incoming = (0 until array.length()).map { i -> parseEnvelope(array.getJSONObject(i)) }
        store.merge(incoming)
        return cached()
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
