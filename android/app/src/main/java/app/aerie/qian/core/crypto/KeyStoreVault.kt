// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeyStoreVault(context: Context) {
    private val alias = "aerie_identity_v1"
    private val file = File(context.filesDir, "identity.sealed")
    // 进程内缓存身份密钥对：Keystore 解封一次即可，后续发送不必反复过 Keystore
    private var cached: IdentityKeyPair? = null

    fun hasIdentity(): Boolean = file.exists()

    fun loadOrCreate(): IdentityKeyPair {
        cached?.let { return it }
        val key = ensureKey()
        if (file.exists()) {
            val private = open(file.readBytes(), key)
            return IdentityKeyPair(IdentityKey.publicFromPrivate(private), private)
                .also { cached = it }
        }
        val pair = IdentityKey.generate()
        writeAtomically(seal(pair.privateKey, key))
        return pair.also { cached = it }
    }

    fun importPrivateKey(privateKey: ByteArray): IdentityKeyPair {
        require(privateKey.size == 32) { "私钥格式不正确" }
        val public = IdentityKey.publicFromPrivate(privateKey)
        writeAtomically(seal(privateKey, ensureKey()))
        return IdentityKeyPair(public, privateKey).also { cached = it }
    }

    /** 供本地偏好与发件箱文件密钥复用同一 AndroidKeyStore AES 密钥封装。 */
    fun sealBytes(plain: ByteArray): ByteArray = seal(plain, ensureKey())

    fun openBytes(sealed: ByteArray): ByteArray = open(sealed, ensureKey())

    private fun ensureKey(): SecretKey = ensureAesKey(alias)

    private fun ensureAesKey(alias: String): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(spec)
        return generator.generateKey()
    }

    private fun writeAtomically(bytes: ByteArray) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
    }

    private fun seal(plain: ByteArray, key: SecretKey): ByteArray {
        // AndroidKeyStore 的 GCM 密钥禁止调用方提供 IV，必须由系统生成并读出随密文保存
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key)
        }
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun open(sealed: ByteArray, key: SecretKey): ByteArray {
        require(sealed.size > IV_BYTES + TAG_BYTES) { "本地身份文件已损坏，请用 24 词恢复密钥恢复" }
        val iv = sealed.copyOfRange(0, IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        }
        return cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
    }

    private companion object {
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
        const val TAG_BITS = 128
    }
}
