// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** 一次性文件密钥加密图片字节；密钥本身由 HPKE 信封加密后随消息传递。 */
object MediaCipher {
    private const val Algorithm = "AES/GCM/NoPadding"
    private const val KeyBytes = 32
    private const val IvBytes = 12
    private const val TagBits = 128
    private val random = SecureRandom()

    fun generateKey(): ByteArray = ByteArray(KeyBytes).also { random.nextBytes(it) }

    fun generateIv(): ByteArray = ByteArray(IvBytes).also { random.nextBytes(it) }

    fun encrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size == KeyBytes) { "文件密钥长度不正确" }
        require(iv.size == IvBytes) { "IV 长度不正确" }
        val cipher = Cipher.getInstance(Algorithm).apply {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TagBits, iv))
        }
        return cipher.doFinal(plain)
    }

    fun decrypt(cipherText: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size == KeyBytes) { "文件密钥长度不正确" }
        require(iv.size == IvBytes) { "IV 长度不正确" }
        val cipher = Cipher.getInstance(Algorithm).apply {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TagBits, iv))
        }
        return cipher.doFinal(cipherText)
    }
}
