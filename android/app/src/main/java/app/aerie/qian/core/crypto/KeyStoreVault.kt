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

    fun hasIdentity(): Boolean = file.exists()

    fun loadOrCreate(): IdentityKeyPair {
        val key = ensureKey()
        if (file.exists()) {
            val private = open(file.readBytes(), key)
            return IdentityKeyPair(IdentityKey.publicFromPrivate(private), private)
        }
        val pair = IdentityKey.generate()
        file.writeBytes(seal(pair.privateKey, key))
        return pair
    }

    fun importPrivateKey(privateKey: ByteArray): IdentityKeyPair {
        require(privateKey.size == 32) { "私钥格式不正确" }
        val public = IdentityKey.publicFromPrivate(privateKey)
        file.writeBytes(seal(privateKey, ensureKey()))
        return IdentityKeyPair(public, privateKey)
    }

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

    private fun seal(plain: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(12).also { SecureRandomHolder.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        return iv + cipher.doFinal(plain)
    }

    private fun open(sealed: ByteArray, key: SecretKey): ByteArray {
        val iv = sealed.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        }
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    private object SecureRandomHolder : java.security.SecureRandom()
}
