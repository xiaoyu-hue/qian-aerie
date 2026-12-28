package app.aerie.qian.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class CryptoTest {
    @Before
    fun setUp() {
        val words = File("src/main/assets/bip39_english.txt").readLines().filter { it.isNotBlank() }
        Bip39Words.loadForTest(words)
    }

    @Test
    fun identity_generates_consistent_keypair() {
        val pair = IdentityKey.generate()
        assertEquals(32, pair.publicKey.size)
        assertEquals(32, pair.privateKey.size)
        assertArrayEquals(pair.publicKey, IdentityKey.publicFromPrivate(pair.privateKey))
    }

    @Test
    fun hpke_roundtrip_and_aad_binding() {
        val a = IdentityKey.generate()
        val b = IdentityKey.generate()
        val aad = HpkeCipher.aad("pair-1", "sender-a", "text", "msg-0001")
        val plain = "今晚一起吃饭".toByteArray(Charsets.UTF_8)
        val cipher = HpkeCipher.encrypt(plain, b.publicKey, aad)

        assertFalse(cipher.contentEquals(plain))
        assertArrayEquals(
            plain,
            HpkeCipher.decrypt(cipher, b.privateKey, b.publicKey, aad),
        )

        val tampered = cipher.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 1).toByte()
        assertFails { HpkeCipher.decrypt(tampered, b.privateKey, b.publicKey, aad) }
        assertFails { HpkeCipher.decrypt(cipher, b.privateKey, b.publicKey, aad + "x") }
        assertFails { HpkeCipher.decrypt(cipher, a.privateKey, a.publicKey, aad) }
    }

    @Test
    fun pairing_verifier_is_symmetric_and_detects_key_substitution() {
        val a = IdentityKey.generate()
        val b = IdentityKey.generate()
        val evil = IdentityKey.generate()
        val fromA = PairingVerifier.derive(a.privateKey, b.publicKey)
        val fromB = PairingVerifier.derive(b.privateKey, a.publicKey)
        val fromEvil = PairingVerifier.derive(a.privateKey, evil.publicKey)
        assertEquals(5, fromA.size)
        assertEquals(fromA, fromB)
        assertNotEquals(fromA, fromEvil)
    }

    @Test
    fun recovery_phrase_and_private_key_wrap() {
        val pair = IdentityKey.generate()
        val phrase = RecoveryPhrase.generate(Bip39Words.words)
        val words = phrase.split(" ")
        assertEquals(24, words.size)
        assertTrue(RecoveryPhrase.isValid(phrase, Bip39Words.words))
        assertEquals(32, RecoveryPhrase.toSeed(phrase).size)

        val wrong = words.toMutableList().also { it[0] = if (it[0] == "abandon") "ability" else "abandon" }
        assertFalse(RecoveryPhrase.isValid(wrong.joinToString(" "), Bip39Words.words))

        val wrapped = RecoveryCipher.wrapPrivateKey(pair.privateKey, phrase)
        assertArrayEquals(pair.privateKey, RecoveryCipher.unwrapPrivateKey(wrapped, phrase))
        assertFails { RecoveryCipher.unwrapPrivateKey(wrapped, wrong.joinToString(" ")) }
    }

    private fun assertFails(block: () -> Unit) {
        var failed = false
        try {
            block()
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("预期操作应该失败", failed)
    }
}
