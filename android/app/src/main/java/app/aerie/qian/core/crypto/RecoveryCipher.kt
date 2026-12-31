// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object RecoveryCipher {
    private const val Algorithm = "AES/GCM/NoPadding"
    private const val IvBytes = 12
    private const val TagBits = 128

    fun wrapPrivateKey(privateKey: ByteArray, phrase: String): String {
        require(RecoveryPhrase.isValid(phrase, Bip39Words.words)) { "恢复密钥不正确" }
        val key = SecretKeySpec(RecoveryPhrase.toSeed(phrase), "AES")
        val iv = ByteArray(IvBytes).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(Algorithm).apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TagBits, iv))
        }
        return IdentityKey.toBase64(iv + cipher.doFinal(privateKey))
    }

    fun unwrapPrivateKey(wrapped: String, phrase: String): ByteArray {
        require(RecoveryPhrase.isValid(phrase, Bip39Words.words)) { "恢复密钥不正确" }
        val raw = IdentityKey.fromBase64(wrapped)
        require(raw.size > IvBytes) { "恢复数据格式不正确" }
        val key = SecretKeySpec(RecoveryPhrase.toSeed(phrase), "AES")
        val cipher = Cipher.getInstance(Algorithm).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TagBits, raw.copyOfRange(0, IvBytes)))
        }
        return cipher.doFinal(raw, IvBytes, raw.size - IvBytes)
    }
}
