// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.Bip39Words
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.crypto.RecoveryPhrase
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.AerieDatabase
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.StoredEnvelope
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import java.io.File

/** 加密备份导入：完整往返、幂等合并、错误口令、身份不匹配与篡改检测。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportUseCaseTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var vault: KeyStoreVault
    private lateinit var store: EnvelopeStore
    private lateinit var albumStore: AlbumStore
    private lateinit var anniversaryStore: AnniversaryStore
    private lateinit var mediaStore: MediaStore
    private lateinit var exporter: ExportUseCase
    private lateinit var importer: ImportUseCase
    private lateinit var phrase: String

    @Before
    fun setUp() {
        Bip39Words.load(context)
        context.deleteDatabase(AerieDatabase.NAME)
        File(context.filesDir, "media").deleteRecursively()
        File(context.filesDir, "anniversaries.json").delete()
        vault = KeyStoreVault(context)
        vault.importPrivateKey(IdentityKey.generate().privateKey)
        store = EnvelopeStore(context)
        albumStore = AlbumStore(context)
        anniversaryStore = AnniversaryStore(context)
        mediaStore = MediaStore(context)
        exporter = ExportUseCase(store, albumStore, anniversaryStore, mediaStore, vault, "1.5.0")
        importer = ImportUseCase(store, albumStore, anniversaryStore, mediaStore, vault)
        phrase = RecoveryPhrase.generate(Bip39Words.words)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(AerieDatabase.NAME)
        File(context.filesDir, "media").deleteRecursively()
        File(context.filesDir, "anniversaries.json").delete()
    }

    private fun seed() {
        store.merge(
            listOf(
                StoredEnvelope(1, "c1", "peer", "text", "cipher1", "aad1", 100L),
                StoredEnvelope(2, "c2", "me", "media", "cipher2", "aad2", 200L),
            ),
        )
        mediaStore.put("m1", byteArrayOf(1, 2, 3))
        albumStore.toggleFavorite("m1")
        albumStore.toggleHidden("m1")
        anniversaryStore.add("纪念日", 2024, 5, 20)
    }

    private fun backup(): ByteArray {
        val out = ByteArrayOutputStream()
        runBlocking { exporter.export(out, phrase) }
        return out.toByteArray()
    }

    private fun clearDevice() {
        store.clear()
        albumStore.clear()
        anniversaryStore.clear()
        mediaStore.clearAll()
    }

    @Test
    fun roundtrip_restores_all_sections_and_is_idempotent() = runBlocking {
        seed()
        val bytes = backup()
        clearDevice()

        val first = importer.import(ByteArrayInputStream(bytes), phrase)
        assertEquals(2, first.envelopes)
        assertEquals(1, first.media)
        assertEquals(1, first.favorites)
        assertEquals(1, first.hidden)
        assertEquals(1, first.anniversaries)
        assertEquals(2, store.load().size)
        assertEquals(byteArrayOf(1, 2, 3).toList(), mediaStore.get("m1")?.toList())
        assertEquals(setOf("m1"), albumStore.favorites())
        assertEquals(setOf("m1"), albumStore.hidden())
        assertEquals(1, anniversaryStore.load().size)

        val second = importer.import(ByteArrayInputStream(bytes), phrase)
        assertEquals(0, second.envelopes)
        assertEquals(0, second.media)
        assertEquals(0, second.favorites)
        assertEquals(0, second.anniversaries)
        assertEquals(2, store.load().size)
    }

    @Test
    fun wrong_phrase_or_tampered_backup_leaves_device_untouched() = runBlocking {
        seed()
        val bytes = backup()
        clearDevice()
        val other = RecoveryPhrase.generate(Bip39Words.words)

        assertTrue(runCatching {
            importer.import(ByteArrayInputStream(bytes), other)
        }.isFailure)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0x01).toByte()
        assertTrue(runCatching {
            importer.import(ByteArrayInputStream(bytes), phrase)
        }.isFailure)
        assertTrue(store.load().isEmpty())
        assertTrue(mediaStore.cachedFiles().isEmpty())
        assertTrue(File(context.filesDir, "media").listFiles().isNullOrEmpty())
    }

    @Test
    fun backup_from_different_identity_is_rejected() = runBlocking {
        val bytes = backup()
        vault.importPrivateKey(IdentityKey.generate().privateKey)
        assertTrue(runCatching {
            importer.import(ByteArrayInputStream(bytes), phrase)
        }.isFailure)
        assertTrue(store.load().isEmpty())
    }
}
