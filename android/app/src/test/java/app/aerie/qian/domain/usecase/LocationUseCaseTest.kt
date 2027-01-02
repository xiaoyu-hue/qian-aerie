// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.location.LocationCodec
import app.aerie.qian.core.location.LocationSample
import app.aerie.qian.core.location.Place
import app.aerie.qian.core.location.PlaceMatcher
import app.aerie.qian.core.location.PresencePayload
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.storage.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.TimeZone

/** 位置共享用例：加密构造、粗化授权、常用地点与采集条件。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationUseCaseTest {
    private lateinit var prefs: Preferences
    private lateinit var vault: KeyStoreVault
    private lateinit var useCase: LocationUseCase
    private lateinit var peer: app.aerie.qian.core.crypto.IdentityKeyPair
    private lateinit var originalZone: TimeZone

    @Before
    fun setUp() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val context = RuntimeEnvironment.getApplication()
        vault = KeyStoreVault(context)
        prefs = Preferences(context, vault)
        prefs.clearSession()
        prefs.serverUrl = "https://aerie.invalid"
        prefs.pairId = "pair-test"
        prefs.accountId = "me"
        peer = IdentityKey.generate()
        prefs.peerPublicKeyB64 = IdentityKey.toBase64(peer.publicKey)
        useCase = LocationUseCase(prefs, AerieClient(prefs), vault)
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalZone)
    }

    @Test
    fun build_encrypted_hides_plaintext_and_binds_aad() {
        val payload = PresencePayload(
            state = PresencePayload.SHARING,
            label = "在家",
            lat = 31.2304,
            lon = 121.4737,
            batteryPct = 76,
            recordedAt = 1_700_000_000_000L,
        )
        val (cipherB64, aad) = useCase.buildEncrypted(payload)
        val raw = IdentityKey.fromBase64(cipherB64)
        val plain = String(raw, Charsets.UTF_8)
        assertFalse(plain.contains("在家"))
        assertTrue(aad.contains("pair-test"))
        assertTrue(aad.contains("presence"))
        val decrypted = String(
            HpkeCipher.decrypt(raw, peer.privateKey, peer.publicKey, aad),
            Charsets.UTF_8,
        )
        assertEquals(payload, LocationCodec.decode(decrypted))
    }

    @Test
    fun build_payload_coarsens_by_default_and_uses_places_label() {
        useCase.savePlaces(listOf(Place("在家", 31.2304, 121.4737, 300)))
        val sample = LocationSample(31.2306, 121.4739, 18f, 82, 1_700_000_000_000L)
        val coarse = useCase.buildPayload(sample)
        assertEquals("在家", coarse.label)
        assertFalse(coarse.precise)
        assertNotNull(coarse.lat)
        assertTrue(PlaceMatcher.distanceMeters(coarse.lat!!, coarse.lon!!, sample.lat, sample.lon) <= 500.0)

        useCase.preciseAllowed = true
        val precise = useCase.buildPayload(sample)
        assertTrue(precise.precise)
        assertEquals(sample.lat, precise.lat!!, 0.00001)
        assertEquals(sample.lon, precise.lon!!, 0.00001)
    }

    @Test
    fun should_run_requires_pair_enabled_not_paused_permission_and_not_quiet() {
        useCase.enabled = true
        val now = Instant.parse("2023-11-14T01:00:00Z").toEpochMilli()
        assertTrue(useCase.shouldRun(true, now))
        assertFalse(useCase.shouldRun(false, now))
        useCase.paused = true
        assertFalse(useCase.shouldRun(true, now))
        useCase.paused = false
        useCase.quietEnabled = true
        useCase.quietStartMinute = 23 * 60
        useCase.quietEndMinute = 7 * 60
        assertTrue(useCase.inQuietHours(now))
        prefs.pairId = ""
        assertFalse(useCase.shouldRun(true, now))
    }

    @Test
    fun places_roundtrip_filters_invalid_and_caps_at_twelve() {
        useCase.savePlaces(
            (0 until 15).map { Place("地点$it", 20.0 + it, 110.0 + it) } +
                Place("非法", 999.0, 0.0),
        )
        assertEquals(12, useCase.places().size)
        assertEquals("地点0", useCase.places().first().name)
        assertEquals("地点11", useCase.places().last().name)
    }

    @Test
    fun tile_template_validation_rejects_insecure_input() {
        useCase.tileTemplate = "https://tiles.example.com/{z}/{x}/{y}.png"
        assertEquals("https://tiles.example.com/{z}/{x}/{y}.png", useCase.tileTemplate)
        var rejected = false
        runCatching { useCase.tileTemplate = "http://tiles.example.com/{z}/{x}/{y}" }
            .onFailure { rejected = true }
        assertTrue(rejected)
        assertEquals("https://tiles.example.com/{z}/{x}/{y}.png", useCase.tileTemplate)
    }
}
