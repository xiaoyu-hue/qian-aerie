// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.storage.AerieDatabase
import app.aerie.qian.core.storage.AlbumStore
import app.aerie.qian.core.storage.EnvelopeStore
import app.aerie.qian.core.storage.MediaStore
import app.aerie.qian.core.storage.Preferences
import app.aerie.qian.core.storage.StoredEnvelope
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 相册「有定位」筛选：依据加密 media 信封中的 has_location 标记，不落明文坐标。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlbumLocationFilterTest {
    private lateinit var vault: KeyStoreVault
    private lateinit var prefs: Preferences
    private lateinit var store: EnvelopeStore
    private lateinit var mediaStore: MediaStore
    private lateinit var albumStore: AlbumStore
    private lateinit var useCase: AlbumUseCase

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(AerieDatabase.NAME)
        vault = KeyStoreVault(context)
        prefs = Preferences(context, vault)
        prefs.clearSession()
        prefs.pairId = "pair-album"
        prefs.accountId = "me"
        store = EnvelopeStore(context)
        mediaStore = MediaStore(context)
        albumStore = AlbumStore(context)
        useCase = AlbumUseCase(prefs, vault, store, mediaStore, albumStore)
    }

    @After
    fun tearDown() {
        RuntimeEnvironment.getApplication().deleteDatabase(AerieDatabase.NAME)
    }

    private fun addMedia(id: String, located: Boolean, createdAt: Long) {
        mediaStore.put(id, byteArrayOf(0x01, 0x02))
        val identity = vault.loadOrCreate()
        val plain = JSONObject().apply {
            put("media_id", id)
            put("mime", "image/jpeg")
            put("width", 800)
            put("height", 600)
            put("key", "k")
            put("iv", "i")
            put("has_location", located)
        }.toString().toByteArray(Charsets.UTF_8)
        val aad = HpkeCipher.aad(prefs.pairId, "peer", "media", id)
        val cipher = IdentityKey.toBase64(HpkeCipher.encrypt(plain, identity.publicKey, aad))
        store.merge(
            listOf(
                StoredEnvelope(
                    id = createdAt,
                    clientMsgId = id,
                    senderId = "peer",
                    kind = "media",
                    ciphertextB64 = cipher,
                    aad = aad,
                    createdAt = createdAt,
                ),
            ),
        )
    }

    @Test
    fun location_filter_only_returns_tagged_photos() {
        addMedia("m-located", located = true, createdAt = 1_700_000_010L)
        addMedia("m-plain", located = false, createdAt = 1_700_000_020L)
        assertEquals(2, useCase.items(AlbumFilter.ALL).size)
        val located = useCase.items(AlbumFilter.LOCATION)
        assertEquals(1, located.size)
        assertEquals("m-located", located.first().mediaId)
        assertTrue(located.first().hasLocation)
    }
}
