// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.RecoveryPhrase
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.security.PowSolver
import app.aerie.qian.core.storage.Preferences

class AuthUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
) {
    suspend fun register(serverUrl: String, email: String, password: String, inviteCode: String? = null) {
        prefs.serverUrl = validatedServer(serverUrl)
        val fields = authFields(email, password)
        solvePow()?.let { fields.add("altcha" to it) }
        if (!inviteCode.isNullOrBlank()) fields.add("invite_code" to inviteCode.trim())
        val response = client.api().register(Json.body(*fields.toTypedArray()))
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val obj = Json.objectOf(body)
        prefs.token = obj.getString("token")
        prefs.accountId = obj.getJSONObject("account").getString("id")
        prefs.email = email
        ensureIdentity()
    }

    suspend fun login(serverUrl: String, email: String, password: String) {
        prefs.serverUrl = validatedServer(serverUrl)
        val fields = authFields(email, password)
        solvePow()?.let { fields.add("altcha" to it) }
        val response = client.api().login(Json.body(*fields.toTypedArray()))
        val body = response.body() ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val obj = Json.objectOf(body)
        prefs.token = obj.getString("token")
        prefs.accountId = obj.getJSONObject("account").getString("id")
        prefs.email = email
        ensureIdentity()
    }

    /** 服务端开启人机验证（PoW）时先求解；未开启（404/老服务端）则不携带 altcha 字段。 */
    private suspend fun solvePow(): String? {
        val response = runCatching { client.api().powChallenge() }.getOrNull() ?: return null
        if (!response.isSuccessful) return null
        return PowSolver.solve(response.body().orEmpty())
    }

    private fun authFields(email: String, password: String): MutableList<Pair<String, Any?>> =
        mutableListOf("email" to email, "password" to password, "device_id" to prefs.deviceId)

    fun ensureIdentity(): IdentityKeyPair {
        val pair = vault.loadOrCreate()
        prefs.publicKeyB64 = app.aerie.qian.core.crypto.IdentityKey.toBase64(pair.publicKey)
        return pair
    }

    fun createRecoveryPhrase(): String = RecoveryPhrase.generate(Bip39Words.words)

    private fun validatedServer(serverUrl: String): String {
        val trimmed = serverUrl.trim().trimEnd('/')
        require(trimmed.startsWith("https://")) { "服务器地址必须以 https:// 开头" }
        return trimmed
    }
}
