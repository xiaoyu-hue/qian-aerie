// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.PairingVerifier
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.Preferences

class PairUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
) {
    fun identity(): IdentityKeyPair = vault.loadOrCreate()

    suspend fun createCode(): String {
        val response = client.api().createCode(
            Json.body("device_id" to prefs.deviceId, "public_key" to prefs.publicKeyB64),
        )
        return parseBody(response.body(), response.errorBody()?.string().orEmpty())
            .getString("code")
    }

    suspend fun join(code: String): List<String> {
        val response = client.api().joinCode(
            Json.body(
                "code" to code,
                "device_id" to prefs.deviceId,
                "public_key" to prefs.publicKeyB64,
            ),
        )
        parseBody(response.body(), response.errorBody()?.string().orEmpty())
        return emojisFromPeer()
    }

    suspend fun emojisFromPeer(): List<String> {
        val response = client.api().peerKey()
        val obj = parseBody(response.body(), response.errorBody()?.string().orEmpty())
        val peerB64 = obj.getString("public_key")
        prefs.peerPublicKeyB64 = peerB64
        val peer = IdentityKey.fromBase64(peerB64)
        return PairingVerifier.derive(identity().privateKey, peer)
    }

    suspend fun confirm(match: Boolean): Boolean {
        if (!match) {
            runCatching { client.api().confirm(Json.body("confirmed" to false)) }
            throw IllegalStateException("表情不一致，配对已取消")
        }
        val response = runCatching { client.api().confirm(Json.body("confirmed" to true)) }.getOrNull()
            ?: return restorePairedState()
        val body = response.body()
        if (!response.isSuccessful || body == null) {
            // 服务端已经配对成功并删除配对码时，重试会返回 no_pending_pair：
            // 先拉一次状态，已 active 视为成功，避免先确认的一方永久卡住。
            return restorePairedState()
        }
        val obj = Json.objectOf(body)
        if (!obj.optBoolean("paired", false)) return false
        prefs.pairId = obj.getString("pair_id")
        return true
    }

    suspend fun awaitPair(timeoutMs: Long = 60_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (restorePairedState()) return true
            kotlinx.coroutines.delay(1000)
        }
        return false
    }

    /** 取消当前待确认的配对码（创建方或已加入的申请方都可以取消）。 */
    suspend fun cancelPending() {
        runCatching { client.api().confirm(Json.body("confirmed" to false)) }
    }

    suspend fun restorePairedState(): Boolean {
        val response = runCatching { client.api().pairState() }.getOrNull() ?: return false
        val body = response.body()
        if (!response.isSuccessful || body == null) return false
        val obj = Json.objectOf(body)
        if (obj.optString("status") != "active") return false
        prefs.pairId = obj.getString("pair_id")
        val peer = obj.optString("peer_public_key")
        if (peer.isNotEmpty()) prefs.peerPublicKeyB64 = peer
        return prefs.peerPublicKeyB64.isNotEmpty()
    }

    private fun parseBody(body: String?, error: String) =
        Json.objectOf(body ?: throw IllegalStateException(Json.errorMessage(error)))
}
