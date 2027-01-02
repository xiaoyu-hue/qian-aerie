// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.aerie.qian.core.crypto.KeyStoreVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 私密偏好经 KeyStore 封装落盘，旧明文只读迁移一次并清理。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreferencesSealedTest {
    private lateinit var context: Context
    private lateinit var vault: KeyStoreVault

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("aerie", Context.MODE_PRIVATE).edit().clear().commit()
        vault = KeyStoreVault(context)
    }

    private fun rawPrefs() = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)

    @Test
    fun draft_and_places_are_sealed_not_plaintext() {
        val prefs = Preferences(context, vault)
        prefs.chatDraft = "今晚 31.2304,121.4737 见"
        prefs.placesJson = """[{"name":"家","lat":31.2304,"lon":121.4737,"radius_m":300}]"""
        val all = rawPrefs().all
        assertFalse(all.containsKey("chat_draft"))
        assertFalse(all.containsKey("places_json"))
        assertTrue(all.containsKey("chat_draft_sealed"))
        assertTrue(all.containsKey("places_sealed"))
        assertFalse(rawPrefs().all.values.any { it is String && it.contains("31.2304") })
        assertEquals("今晚 31.2304,121.4737 见", prefs.chatDraft)
        assertEquals("""[{"name":"家","lat":31.2304,"lon":121.4737,"radius_m":300}]""", prefs.placesJson)
    }

    @Test
    fun legacy_plaintext_is_migrated_and_removed() {
        rawPrefs().edit()
            .putString("chat_draft", "旧草稿")
            .putString("places_json", """[{"name":"旧地点","lat":1.0,"lon":2.0,"radius_m":300}]""")
            .commit()
        val prefs = Preferences(context, vault)
        assertEquals("旧草稿", prefs.chatDraft)
        assertEquals("""[{"name":"旧地点","lat":1.0,"lon":2.0,"radius_m":300}]""", prefs.placesJson)
        assertFalse(rawPrefs().contains("chat_draft"))
        assertFalse(rawPrefs().contains("places_json"))
        assertTrue(rawPrefs().contains("chat_draft_sealed"))
        assertTrue(rawPrefs().contains("places_sealed"))
        prefs.clearSession()
        assertEquals("", prefs.chatDraft)
        assertEquals("[]", prefs.placesJson)
        assertFalse(rawPrefs().contains("chat_draft_sealed"))
        assertFalse(rawPrefs().contains("places_sealed"))
    }
}
