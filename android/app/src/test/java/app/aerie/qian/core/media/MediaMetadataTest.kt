// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class MediaMetadataTest {
    private val identity: IdentityKeyPair = IdentityKey.generate()
    private val peer: IdentityKeyPair = IdentityKey.generate()

    private fun sealed(metadata: String, aad: String, sender: IdentityKeyPair = peer): String =
        Base64.getEncoder().encodeToString(
            HpkeCipher.encrypt(metadata.toByteArray(), identity.publicKey, aad),
        )

    @Test
    fun `decrypt roundtrip returns original metadata`() {
        val aad = "v1|pair|a|image|msg1"
        val cipherB64 = sealed("""{"media_id":"m-1","width":10,"height":20}""", aad)
        val json = MediaMetadata.decrypt(cipherB64, aad, identity)
        assertEquals("m-1", MediaMetadata.mediaIdOf(json ?: ""))
    }

    @Test
    fun `wrong aad returns null not exception`() {
        val cipherB64 = sealed("{}", "v1|pair|a|image|msg1")
        assertNull(MediaMetadata.decrypt(cipherB64, "v1|pair|a|image|OTHER", identity))
    }

    @Test
    fun `wrong recipient returns null not exception`() {
        val aad = "v1|pair|a|image|msg1"
        val cipherB64 = sealed("{}", aad)
        assertNull(MediaMetadata.decrypt(cipherB64, aad, peer))
    }

    @Test
    fun `malformed cipher returns null not exception`() {
        val aad = "v1|pair|a|image|msg1"
        assertNull(MediaMetadata.decrypt("!!!not-base64!!!", aad, identity))
        assertNull(MediaMetadata.decrypt("", aad, identity))
        assertNull(MediaMetadata.decrypt(Base64.getEncoder().encodeToString(ByteArray(3)), aad, identity))
    }

    @Test
    fun `mediaIdOf extracts field and tolerates malformed input`() {
        assertEquals("abc", MediaMetadata.mediaIdOf("""{"media_id":"abc"}"""))
        assertNull(MediaMetadata.mediaIdOf("""{"other":"abc"}"""))
        assertNull(MediaMetadata.mediaIdOf("not json"))
        assertNull(MediaMetadata.mediaIdOf(""))
        assertNull(MediaMetadata.mediaIdOf("""{"media_id":123}"""))  // 类型不符
    }
}
