package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.core.storage.StoredEnvelope
import java.util.UUID

data class ChatMessage(val key: String, val text: String, val outgoing: Boolean, val time: Long)

class MessageUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
    private val store: EnvelopeStore,
) {
    private val cache = LinkedHashMap<String, ChatMessage>()

    fun cached(): List<ChatMessage> = cache.values.toList()

    suspend fun send(text: String) {
        require(prefs.pairId.isNotEmpty()) { "尚未配对" }
        val msgId = UUID.randomUUID().toString()
        val aad = HpkeCipher.aad(prefs.pairId, prefs.accountId, "text", msgId)
        val identity = vault.loadOrCreate()
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        val cipher = HpkeCipher.encrypt(text.toByteArray(Charsets.UTF_8), peer, aad)
        val response = client.api().submitEnvelope(
            Json.body(
                "client_msg_id" to msgId,
                "kind" to "text",
                "schema_version" to 1,
                "ciphertext" to IdentityKey.toBase64(cipher),
                "aad" to aad,
            ),
        )
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val id = Json.objectOf(body).getLong("id")
        cache[msgId] = ChatMessage(msgId, text, true, System.currentTimeMillis())
        // 仅保存密文信封用于同步游标；己方明文暂留内存，阶段 2 改为双份本地密文存储
        store.merge(
            listOf(
                StoredEnvelope(
                    id, msgId, prefs.accountId, "text", IdentityKey.toBase64(cipher),
                    aad, System.currentTimeMillis() / 1000,
                ),
            ),
        )
    }

    suspend fun pull(): List<ChatMessage> {
        val response = client.api().pullEnvelopes(store.lastCursor())
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val array = Json.arrayOf(Json.objectOf(body).getString("envelopes"))
        val incoming = (0 until array.length()).map { i -> parseEnvelope(array.getJSONObject(i)) }
        store.merge(incoming)
        val identity = vault.loadOrCreate()
        incoming.filter { it.kind == "text" && it.senderId != prefs.accountId }
            .forEach { item ->
                val raw = HpkeCipher.decrypt(
                    IdentityKey.fromBase64(item.ciphertextB64),
                    identity.privateKey,
                    identity.publicKey,
                    item.aad,
                )
                cache[item.clientMsgId] = ChatMessage(
                    item.clientMsgId,
                    String(raw, Charsets.UTF_8),
                    false,
                    item.createdAt * 1000,
                )
            }
        return cached()
    }

    private fun parseEnvelope(o: org.json.JSONObject) = StoredEnvelope(
        id = o.getLong("id"),
        clientMsgId = o.getString("client_msg_id"),
        senderId = o.getString("sender_id"),
        kind = o.getString("kind"),
        ciphertextB64 = o.getString("ciphertext"),
        aad = o.getString("aad"),
        createdAt = o.getLong("created_at"),
    )
}
