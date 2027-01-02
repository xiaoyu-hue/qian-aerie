// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.backup

import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.RecoveryPhrase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** 加密备份包格式的往返、口令错误与篡改检测。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupFormatTest {
    private lateinit var phrase: String

    @Before
    fun setUp() {
        Bip39Words.load(RuntimeEnvironment.getApplication())
        phrase = RecoveryPhrase.generate(Bip39Words.words)
    }

    private fun manifest(media: Int = 1) = BackupFormat.Manifest(
        createdAt = 1_700_000_000_000L,
        appVersion = "1.2.0",
        publicKeyB64 = "cHVibGljLWtleQ==",
        envelopes = 2,
        media = media,
        favorites = 1,
        hidden = 0,
        anniversaries = 1,
    )

    private fun entries(): List<BackupFormat.Entry> = listOf(
        BackupFormat.Entry("envelopes.json", 2L) { it.write("[]".toByteArray()) },
        BackupFormat.Entry("media/m1.jpg", 3L) { it.write(byteArrayOf(1, 2, 3)) },
    )

    private fun write(manifest: BackupFormat.Manifest = manifest()): ByteArray {
        val out = ByteArrayOutputStream()
        BackupFormat.write(out, phrase, manifest, entries())
        return out.toByteArray()
    }

    @Test
    fun roundtrip_write_and_verify() {
        val back = BackupFormat.verify(ByteArrayInputStream(write()), phrase)
        assertEquals(manifest(), back)
    }

    @Test
    fun wrong_phrase_fails_verify() {
        val other = RecoveryPhrase.generate(Bip39Words.words)
        assertTrue(runCatching {
            BackupFormat.verify(ByteArrayInputStream(write()), other)
        }.isFailure)
    }

    @Test
    fun tampered_tail_fails_verify() {
        val bytes = write()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        assertTrue(runCatching {
            BackupFormat.verify(ByteArrayInputStream(bytes), phrase)
        }.isFailure)
    }

    @Test
    fun bad_magic_and_media_count_mismatch_fail() {
        val bytes = write()
        bytes[0] = 'X'.code.toByte()
        assertTrue(runCatching {
            BackupFormat.verify(ByteArrayInputStream(bytes), phrase)
        }.isFailure)
        assertTrue(runCatching {
            BackupFormat.verify(ByteArrayInputStream(write(manifest(media = 2))), phrase)
        }.isFailure)
    }

    @Test
    fun reader_streams_entries_in_order_and_verifies_tag() {
        val reader = BackupReader(ByteArrayInputStream(write()), phrase)
        val first = reader.next()!!
        assertEquals("envelopes.json", first.name)
        assertEquals("[]", String(first.bytes(), Charsets.UTF_8))
        val second = reader.next()!!
        assertEquals("media/m1.jpg", second.name)
        val out = ByteArrayOutputStream()
        second.copyTo(out)
        assertEquals(byteArrayOf(1, 2, 3).toList(), out.toByteArray().toList())
        val manifest = BackupFormat.manifestFromJson(String(reader.next()!!.bytes(), Charsets.UTF_8))
        assertEquals(null, reader.next())
        assertEquals(manifest(), reader.finish(manifest, 1))
    }

    @Test
    fun reader_rejects_unconsumed_entry_and_tampered_tag() {
        val reader = BackupReader(ByteArrayInputStream(write()), phrase)
        assertEquals("envelopes.json", reader.next()!!.name)
        assertTrue(runCatching { reader.next() }.isFailure)

        val bytes = write()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        assertTrue(runCatching {
            val bad = BackupReader(ByteArrayInputStream(bytes), phrase)
            var entry = bad.next()
            while (entry != null) {
                entry.discard()
                entry = bad.next()
            }
            bad.finish(manifest(), 1)
        }.isFailure)
    }

    @Test
    fun invalid_phrase_is_rejected() {
        val out = ByteArrayOutputStream()
        assertTrue(runCatching {
            BackupFormat.write(out, "not a valid phrase", manifest(), entries())
        }.isFailure)
        assertTrue(runCatching {
            BackupFormat.verify(ByteArrayInputStream(write()), "not a valid phrase")
        }.isFailure)
    }
}
