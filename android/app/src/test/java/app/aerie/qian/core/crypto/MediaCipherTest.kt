// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.nio.charset.StandardCharsets

class MediaCipherTest {
    @Test
    fun roundTripAndTamperDetection() {
        val plain = "一张私密照片的字节".toByteArray(StandardCharsets.UTF_8)
        val key = MediaCipher.generateKey()
        val iv = MediaCipher.generateIv()
        val cipher = MediaCipher.encrypt(plain, key, iv)
        assertArrayEquals(plain, MediaCipher.decrypt(cipher, key, iv))
        assertNotEquals(plain.toList(), cipher.toList())
        val tampered = cipher.copyOf()
        tampered[0] = (tampered[0].toInt() xor 1).toByte()
        var rejected = false
        try {
            MediaCipher.decrypt(tampered, key, iv)
        } catch (_: Exception) {
            rejected = true
        }
        assert(rejected) { "密文被篡改后必须解密失败" }
    }
}
