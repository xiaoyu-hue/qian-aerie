// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.io.File

/** 验证自留密文与 24 词恢复链路：换机后能还原自己发过的历史消息。 */
class RecoveryTimelineTest {
    @Before
    fun setUp() {
        val words = File("src/main/assets/bip39_english.txt").readLines().filter { it.isNotBlank() }
        Bip39Words.loadForTest(words)
    }

    @Test
    fun outgoing_history_survives_device_recovery() {
        val alice = IdentityKey.generate()
        val bob = IdentityKey.generate()
        val aad = HpkeCipher.aad("pair-1", "alice-id", "text", "msg-0001")
        val plain = "今晚吃面".toByteArray(Charsets.UTF_8)

        val forPeer = HpkeCipher.encrypt(plain, bob.publicKey, aad)
        val forSelf = HpkeCipher.encrypt(plain, alice.publicKey, aad)
        assertFalse(forPeer.contentEquals(plain))
        assertFalse(forSelf.contentEquals(forPeer))

        assertEquals(
            "今晚吃面",
            String(HpkeCipher.decrypt(forPeer, bob.privateKey, bob.publicKey, aad), Charsets.UTF_8),
        )

        val phrase = RecoveryPhrase.generate(Bip39Words.words)
        val wrapped = RecoveryCipher.wrapPrivateKey(alice.privateKey, phrase)
        val recoveredPrivate = RecoveryCipher.unwrapPrivateKey(wrapped, phrase)
        val recoveredPublic = IdentityKey.publicFromPrivate(recoveredPrivate)
        assertArrayEquals(alice.publicKey, recoveredPublic)

        assertEquals(
            "今晚吃面",
            String(
                HpkeCipher.decrypt(forSelf, recoveredPrivate, recoveredPublic, aad),
                Charsets.UTF_8,
            ),
        )
    }

    @Test
    fun wrong_phrase_cannot_recover_identity() {
        val pair = IdentityKey.generate()
        val phrase = RecoveryPhrase.generate(Bip39Words.words)
        val wrapped = RecoveryCipher.wrapPrivateKey(pair.privateKey, phrase)
        val words = phrase.split(" ")
        val wrong = words.toMutableList().also {
            it[0] = if (it[0] == "abandon") "ability" else "abandon"
        }.joinToString(" ")
        var failed = false
        try {
            RecoveryCipher.unwrapPrivateKey(wrapped, wrong)
        } catch (_: Exception) {
            failed = true
        }
        assertEquals(true, failed)
    }
}
