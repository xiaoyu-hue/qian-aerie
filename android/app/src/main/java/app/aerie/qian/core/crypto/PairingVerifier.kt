// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519

object PairingVerifier {
    private val Emojis = listOf("🌿", "🏡", "☕", "🌙", "🕊", "🍃", "🫖", "✨", "🌾", "🪴")
    private const val Info = "aerie-pair-v1"
    const val COUNT = 6

    fun derive(myPrivateKey: ByteArray, peerPublicKey: ByteArray): List<String> {
        val shared = X25519.computeSharedSecret(myPrivateKey, peerPublicKey)
        val bytes = Hkdf.computeHkdf(
            "HMACSHA256",
            shared,
            ByteArray(0),
            Info.toByteArray(Charsets.UTF_8),
            32,
        )
        // 拒绝采样去除模偏差：0..249 均匀映射到 10 个表情，250..255 丢弃
        val result = mutableListOf<String>()
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            if (value >= 250) continue
            result.add(Emojis[value % Emojis.size])
            if (result.size == COUNT) break
        }
        return result
    }

    fun format(emojis: List<String>): String = emojis.joinToString(" ")
}
