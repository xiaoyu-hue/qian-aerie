// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.util.Bytes
import com.google.crypto.tink.util.SecretBytes

object HpkeCipher {
    private val Params = HpkeParameters.builder()
        .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
        .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
        .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
        .setVariant(HpkeParameters.Variant.NO_PREFIX)
        .build()

    init {
        HybridConfig.register()
    }

    fun encrypt(plaintext: ByteArray, peerPublicKey: ByteArray, aad: String): ByteArray {
        val key = HpkePublicKey.create(Params, Bytes.copyFrom(peerPublicKey), null)
        val handle = KeysetHandle.Builder()
            .addEntry(KeysetHandle.importKey(key).withFixedId(1).makePrimary())
            .build()
        return handle.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
            .encrypt(plaintext, aad.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(
        ciphertext: ByteArray,
        myPrivateKey: ByteArray,
        myPublicKey: ByteArray,
        aad: String,
    ): ByteArray {
        val public = HpkePublicKey.create(Params, Bytes.copyFrom(myPublicKey), null)
        val access = InsecureSecretKeyAccess.get()
        val private = HpkePrivateKey.create(
            public,
            SecretBytes.copyFrom(myPrivateKey, access),
        )
        val handle = KeysetHandle.Builder()
            .addEntry(KeysetHandle.importKey(private).withFixedId(1).makePrimary())
            .build()
        return handle.getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
            .decrypt(ciphertext, aad.toByteArray(Charsets.UTF_8))
    }

    fun aad(pairId: String, senderId: String, kind: String, clientMsgId: String): String =
        "v1|$pairId|$senderId|$kind|$clientMsgId"
}
