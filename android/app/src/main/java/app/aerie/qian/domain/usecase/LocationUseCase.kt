// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.location.LocationCodec
import app.aerie.qian.core.location.LocationSample
import app.aerie.qian.core.location.Place
import app.aerie.qian.core.location.PlaceMatcher
import app.aerie.qian.core.location.PresencePayload
import app.aerie.qian.core.location.QuietHours
import app.aerie.qian.core.network.AerieClient
import app.aerie.qian.core.network.Json
import app.aerie.qian.core.storage.Preferences
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** 位置共享用例：只上传加密后的最新状态，服务端不保存轨迹，也不进消息信封与备份。 */
class LocationUseCase(
    private val prefs: Preferences,
    private val client: AerieClient,
    private val vault: KeyStoreVault,
) {
    var enabled: Boolean
        get() = prefs.locationSharingEnabled
        set(value) { prefs.locationSharingEnabled = value }

    var paused: Boolean
        get() = prefs.locationPaused
        set(value) { prefs.locationPaused = value }

    var preciseAllowed: Boolean
        get() = prefs.locationPreciseAllowed
        set(value) { prefs.locationPreciseAllowed = value }

    var tagPhotos: Boolean
        get() = prefs.locationTagPhotos
        set(value) { prefs.locationTagPhotos = value }

    var quietEnabled: Boolean
        get() = prefs.quietHoursEnabled
        set(value) { prefs.quietHoursEnabled = value }

    var quietStartMinute: Int
        get() = prefs.quietStartMinute
        set(value) { prefs.quietStartMinute = value.coerceIn(0, 1439) }

    var quietEndMinute: Int
        get() = prefs.quietEndMinute
        set(value) { prefs.quietEndMinute = value.coerceIn(0, 1439) }

    var tileTemplate: String
        get() = prefs.tileTemplate
        set(value) {
            require(value.isBlank() || LocationCodec.validTileTemplate(value)) { "瓦片模板需为 https:// 且含 {z}/{x}/{y}" }
            prefs.tileTemplate = value
        }

    fun shouldRun(permissionGranted: Boolean, now: Long = System.currentTimeMillis()): Boolean =
        prefs.pairId.isNotEmpty() && enabled && !paused && permissionGranted &&
            !QuietHours.isQuiet(now, quietEnabled, quietStartMinute, quietEndMinute)

    fun inQuietHours(now: Long = System.currentTimeMillis()): Boolean =
        QuietHours.isQuiet(now, quietEnabled, quietStartMinute, quietEndMinute)

    fun places(): List<Place> = runCatching {
        val array = JSONArray(prefs.placesJson)
        (0 until array.length()).mapNotNull { i ->
            val o = runCatching { array.getJSONObject(i) }.getOrNull() ?: return@mapNotNull null
            val name = o.optString("name", "")
            val lat = o.optDouble("lat", Double.NaN)
            val lon = o.optDouble("lon", Double.NaN)
            if (name.isBlank() || !LocationCodec.validCoord(lat, lon)) return@mapNotNull null
            Place(name, lat, lon, o.optInt("radius_m", 300).coerceIn(50, 5000))
        }
    }.getOrDefault(emptyList())

    fun savePlaces(places: List<Place>) {
        val array = JSONArray()
        places.take(12).forEach { place ->
            array.put(
                JSONObject().put("name", place.name).put("lat", place.lat)
                    .put("lon", place.lon).put("radius_m", place.radiusM),
            )
        }
        prefs.placesJson = array.toString()
    }

    /** 由采样构造状态：未授权精确位置时坐标先粗化到约 500 米网格中心。 */
    fun buildPayload(sample: LocationSample, now: Long = System.currentTimeMillis()): PresencePayload {
        val label = PlaceMatcher.labelFor(sample, places())
        val (lat, lon) = if (preciseAllowed) {
            sample.lat to sample.lon
        } else {
            LocationCodec.coarsen(sample.lat, sample.lon)
        }
        return PresencePayload(
            state = PresencePayload.SHARING,
            label = label,
            lat = lat,
            lon = lon,
            accuracyM = sample.accuracyM.coerceAtLeast(0f).toInt(),
            batteryPct = sample.batteryPct,
            recordedAt = if (sample.recordedAt > 0L) sample.recordedAt else now,
            precise = preciseAllowed,
        )
    }

    private fun aad(): String = HpkeCipher.aad(prefs.pairId, prefs.accountId, "presence", "current")

    /** 构造待提交的位置密文与 AAD；供单测验证端到端加密，不依赖网络。 */
    fun buildEncrypted(payload: PresencePayload): Pair<String, String> {
        val plain = LocationCodec.encode(payload).toByteArray(Charsets.UTF_8)
        val peer = IdentityKey.fromBase64(prefs.peerPublicKeyB64)
        return IdentityKey.toBase64(HpkeCipher.encrypt(plain, peer, aad())) to aad()
    }

    private suspend fun submit(payload: PresencePayload): Boolean {
        if (prefs.pairId.isEmpty()) return false
        val (encoded, aad) = buildEncrypted(payload)
        val body = JSONObject().put("ciphertext", encoded).put("aad", aad).toString()
        val response = client.api().putPresence(body.toRequestBody("application/json".toMediaType()))
        return response.isSuccessful
    }

    /** 上报一条状态；不在允许条件内时直接跳过，不产生网络请求。 */
    suspend fun report(sample: LocationSample, permissionGranted: Boolean): PresencePayload? {
        if (!shouldRun(permissionGranted)) return null
        val payload = buildPayload(sample)
        return if (submit(payload)) payload else null
    }

    suspend fun sendState(state: String): Boolean = submit(
        when (state) {
            PresencePayload.PAUSED -> PresencePayload.paused()
            PresencePayload.PERMISSION_OFF -> PresencePayload.permissionOff()
            else -> return false
        },
    )

    /** 拉取对方最新一条状态密文并解密；无记录或解密失败返回 null。 */
    suspend fun peerPresence(): PresencePayload? {
        if (prefs.pairId.isEmpty()) return null
        val response = client.api().getPresence()
        val body = response.body() ?: return null
        val obj = Json.objectOf(body)
        val cipher = obj.optString("ciphertext", "")
        if (cipher.isEmpty()) return null
        val identity: IdentityKeyPair = vault.loadOrCreate()
        val plain = runCatching {
            String(
                HpkeCipher.decrypt(
                    IdentityKey.fromBase64(cipher),
                    identity.privateKey,
                    identity.publicKey,
                    obj.optString("aad", aad()),
                ),
                Charsets.UTF_8,
            )
        }.getOrNull() ?: return null
        return LocationCodec.decode(plain)
    }
}
