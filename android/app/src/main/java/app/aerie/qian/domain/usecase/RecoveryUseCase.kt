// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.RecoveryCipher
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.Preferences

class RecoveryUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
) {
    suspend fun backup(phrase: String) {
        val pair = vault.loadOrCreate()
        val wrapped = RecoveryCipher.wrapPrivateKey(pair.privateKey, phrase)
        val response = client.api().saveRecoveryBackup(
            Json.body(
                "public_key" to IdentityKey.toBase64(pair.publicKey),
                "wrapped_private_key" to wrapped,
                "kdf_params" to "bip39-pbkdf2-hmac-sha512-2048",
                "schema_version" to 1,
            ),
        )
        if (!response.isSuccessful) {
            throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        }
        prefs.recoveryBackedUp = true
    }

    suspend fun restore(phrase: String): IdentityKeyPair {
        val response = client.api().loadRecoveryBackup()
        val body = response.body()
            ?: throw IllegalStateException(Json.errorMessage(response.errorBody()?.string().orEmpty()))
        val obj = Json.objectOf(body)
        val expectedPublic = obj.getString("public_key")
        val private = runCatching {
            RecoveryCipher.unwrapPrivateKey(obj.getString("wrapped_private_key"), phrase)
        }.getOrElse { throw IllegalStateException("恢复密钥与云端身份不匹配，请核对 24 个词") }
        // 先校验公钥一致，确认无误后才覆盖本机私钥（安全文档 7.2 的顺序）
        require(matchesExpectedPublic(private, expectedPublic)) {
            "恢复密钥与云端身份不匹配，请核对 24 个词"
        }
        val pair = vault.importPrivateKey(private)
        prefs.publicKeyB64 = expectedPublic
        prefs.recoveryBackedUp = true
        return pair
    }

    companion object {
        /** 纯函数：恢复出的私钥导出公钥后是否与云端记录一致。 */
        fun matchesExpectedPublic(privateKey: ByteArray, expectedPublicB64: String): Boolean =
            runCatching {
                IdentityKey.toBase64(IdentityKey.publicFromPrivate(privateKey)) == expectedPublicB64
            }.getOrDefault(false)
    }
}
