// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519

object PairingVerifier {
    private val Emojis = listOf("🌿", "🏡", "☕", "🌙", "🕊", "🍃", "🫖", "✨", "🌾", "🪴")
    private const val Info = "aerie-pair-v1"

    fun derive(myPrivateKey: ByteArray, peerPublicKey: ByteArray): List<String> {
        val shared = X25519.computeSharedSecret(myPrivateKey, peerPublicKey)
        val bytes = Hkdf.computeHkdf(
            "HMACSHA256",
            shared,
            ByteArray(0),
            Info.toByteArray(Charsets.UTF_8),
            5,
        )
        return bytes.map { Emojis[(it.toInt() and 0xFF) % Emojis.size] }
    }

    fun format(emojis: List<String>): String = emojis.joinToString(" ")
}
