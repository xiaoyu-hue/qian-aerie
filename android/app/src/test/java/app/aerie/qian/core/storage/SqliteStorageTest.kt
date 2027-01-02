// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.aerie.qian.core.crypto.KeyStoreVault
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** SQLite 存储与旧版 JSON 一次性迁移的回归测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SqliteStorageTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase(AerieDatabase.NAME)
        listOf(
            "envelopes.json", "envelopes.json.migrated", "envelopes.json.bad",
            "outbox.json", "outbox.json.migrated", "outbox.json.bad",
            "favorites.json", "favorites.json.migrated", "favorites.json.bad",
            "hidden.json", "hidden.json.migrated", "hidden.json.bad",
        ).forEach { File(context.filesDir, it).delete() }
    }

    @After
    fun tearDown() {
        context.deleteDatabase(AerieDatabase.NAME)
    }

    private fun envelope(id: Long, sender: String = "peer", kind: String = "text") =
        StoredEnvelope(
            id = id, clientMsgId = "m$id", senderId = sender, kind = kind,
            ciphertextB64 = "cipher-$id", aad = "aad-$id", createdAt = 100L * id,
            selfCiphertextB64 = "self-$id",
        )

    @Test
    fun legacy_envelopes_migrated_once_and_file_renamed() {
        val raw = File(context.filesDir, "envelopes.json")
        raw.writeText(
            JSONArray().put(serializeEnvelope(envelope(2))).put(serializeEnvelope(envelope(1))).toString(),
        )
        val store = EnvelopeStore(context)
        assertEquals(listOf(1L, 2L), store.load().map { it.id })
        assertFalse(raw.exists())
        assertTrue(File(context.filesDir, "envelopes.json.migrated").exists())
        val reopened = EnvelopeStore(context)
        assertEquals(2, reopened.load().size)
    }

    @Test
    fun corrupt_legacy_envelopes_is_quarantined() {
        File(context.filesDir, "envelopes.json").writeText("not-json")
        val store = EnvelopeStore(context)
        assertTrue(store.load().isEmpty())
        assertTrue(File(context.filesDir, "envelopes.json.bad").exists())
    }

    @Test
    fun envelope_merge_retain_cursor_and_clear() {
        val store = EnvelopeStore(context)
        store.merge(listOf(envelope(2), envelope(3)))
        store.merge(listOf(envelope(2, kind = "media")))
        assertEquals(listOf(2L, 3L), store.load().map { it.id })
        assertEquals("media", store.load().first { it.id == 2L }.kind)
        assertEquals(3L, store.lastCursor())
        store.retain { it.id > 2L }
        assertEquals(listOf(3L), store.load().map { it.id })
        store.clear()
        assertTrue(store.load().isEmpty())
        assertEquals(0L, store.lastCursor())
        assertFalse(File(context.filesDir, "envelopes.json.migrated").exists())
    }

    @Test
    fun legacy_album_flags_migrated_and_toggled() {
        File(context.filesDir, "favorites.json").writeText("[\"m1\",\"m2\"]")
        File(context.filesDir, "hidden.json").writeText("[\"m3\"]")
        val album = AlbumStore(context)
        assertEquals(setOf("m1", "m2"), album.favorites())
        assertEquals(setOf("m3"), album.hidden())
        assertTrue(File(context.filesDir, "favorites.json.migrated").exists())
        assertTrue(File(context.filesDir, "hidden.json.migrated").exists())
        assertEquals(setOf("m2"), album.toggleFavorite("m1"))
        assertEquals(setOf("m1", "m2"), album.toggleFavorite("m1"))
        assertEquals(emptySet<String>(), album.toggleHidden("m3"))
        album.clear()
        assertTrue(album.favorites().isEmpty())
        assertTrue(album.hidden().isEmpty())
        assertFalse(File(context.filesDir, "favorites.json.migrated").exists())
    }

    @Test
    fun legacy_outbox_migrated_preserving_order_and_legacy_secrets() {
        val raw = File(context.filesDir, "outbox.json")
        raw.writeText(
            JSONArray()
                .put(
                    JSONObject()
                        .put("client_msg_id", "msg-1").put("aad", "aad-1")
                        .put("ciphertext", "c1").put("self_ciphertext", "s1")
                        .put("attempts", 2).put("next_retry_at", 123L)
                        .put("kind", "media_upload").put("width", 640).put("height", 480)
                        .put("file_key", "a2V5").put("file_iv", "aXY="),
                )
                .put(
                    JSONObject()
                        .put("client_msg_id", "msg-2").put("aad", "aad-2")
                        .put("ciphertext", "c2").put("self_ciphertext", "s2"),
                )
                .toString(),
        )
        val outbox = Outbox(context, KeyStoreVault(context))
        val items = outbox.all()
        assertEquals(listOf("msg-1", "msg-2"), items.map { it.clientMsgId })
        assertEquals("media_upload", items[0].kind)
        assertEquals(2, items[0].attempts)
        assertEquals("a2V5", items[0].fileKeyB64)
        assertEquals("aXY=", items[0].fileIvB64)
        assertEquals("text", items[1].kind)
        assertTrue(File(context.filesDir, "outbox.json.migrated").exists())
        outbox.remove("msg-1", "media_upload")
        assertEquals(listOf("msg-2"), outbox.all().map { it.clientMsgId })
        outbox.clear()
        assertTrue(outbox.all().isEmpty())
    }

    @Test
    fun outbox_retry_markers_and_reset() {
        File(context.filesDir, "outbox.json").writeText(
            JSONArray().put(
                JSONObject()
                    .put("client_msg_id", "msg-r").put("aad", "a").put("ciphertext", "c")
                    .put("self_ciphertext", "s").put("attempts", 0).put("next_retry_at", 0L),
            ).toString(),
        )
        val outbox = Outbox(context, KeyStoreVault(context))
        outbox.markFailure("msg-r")
        val failed = outbox.all().single()
        assertEquals(1, failed.attempts)
        assertTrue(failed.nextRetryAt > System.currentTimeMillis())
        outbox.markPermanentFailure("msg-r")
        val permanent = outbox.all().single()
        assertEquals(2, permanent.attempts)
        assertTrue(permanent.permanent)
        assertEquals(0L, permanent.nextRetryAt)
        outbox.reset("msg-r")
        val reset = outbox.all().single()
        assertEquals(0, reset.attempts)
        assertFalse(reset.permanent)
        assertEquals(0L, reset.nextRetryAt)
    }

    @Test
    fun outbox_upgrade_from_v1_adds_has_location_and_roundtrips() {
        val legacy = object : SQLiteOpenHelper(context, AerieDatabase.NAME, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE outbox (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                        "client_msg_id TEXT NOT NULL, kind TEXT NOT NULL, aad TEXT NOT NULL, " +
                        "ciphertext TEXT NOT NULL, self_ciphertext TEXT NOT NULL, " +
                        "attempts INTEGER NOT NULL DEFAULT 0, next_retry_at INTEGER NOT NULL DEFAULT 0, " +
                        "media_id TEXT NOT NULL DEFAULT '', width INTEGER NOT NULL DEFAULT 0, " +
                        "height INTEGER NOT NULL DEFAULT 0, file_key_sealed TEXT NOT NULL DEFAULT '', " +
                        "file_iv_sealed TEXT NOT NULL DEFAULT '', file_key TEXT NOT NULL DEFAULT '', " +
                        "file_iv TEXT NOT NULL DEFAULT '', permanent INTEGER NOT NULL DEFAULT 0)",
                )
            }
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        legacy.writableDatabase.close()
        val db = AerieDatabase(context)
        assertEquals(2, AerieDatabase.VERSION)
        val outbox = Outbox(context, KeyStoreVault(context), db)
        outbox.add(
            OutboxItem("loc-1", "aad", "c", "s", 0, 0L, "media_upload",
                width = 100, height = 80, hasLocation = true),
        )
        val item = outbox.all().single()
        assertTrue(item.hasLocation)
        assertEquals(100, item.width)
        outbox.clear()
    }

    @Test
    fun corrupt_legacy_outbox_is_quarantined() {
        File(context.filesDir, "outbox.json").writeText("{broken")
        val outbox = Outbox(context, KeyStoreVault(context))
        assertTrue(outbox.all().isEmpty())
        assertTrue(File(context.filesDir, "outbox.json.bad").exists())
    }
}
