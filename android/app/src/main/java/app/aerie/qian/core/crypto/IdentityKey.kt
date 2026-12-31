// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import com.google.crypto.tink.subtle.X25519
import java.util.Base64

data class IdentityKeyPair(val publicKey: ByteArray, val privateKey: ByteArray)

object IdentityKey {
    fun generate(): IdentityKeyPair {
        val private = X25519.generatePrivateKey()
        return IdentityKeyPair(X25519.publicFromPrivate(private), private)
    }

    fun publicFromPrivate(privateKey: ByteArray): ByteArray =
        X25519.publicFromPrivate(privateKey)

    fun toBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun fromBase64(value: String): ByteArray = Base64.getDecoder().decode(value)
}
