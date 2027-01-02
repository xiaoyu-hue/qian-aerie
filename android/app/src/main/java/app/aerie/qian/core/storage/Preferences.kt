// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import app.aerie.qian.core.crypto.KeyStoreVault
import java.util.UUID

class Preferences(context: Context, private val vault: KeyStoreVault) {
    private val prefs = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString("server_url", "").orEmpty().trimEnd('/')
        set(value) = prefs.edit { putString("server_url", value.trimEnd('/')) }

    /** 会话令牌经 AndroidKeyStore AES-GCM 封装后再落盘；旧版明文令牌首次读取时自动迁移。 */
    var token: String
        get() {
            val sealed = prefs.getString("token_sealed", "").orEmpty()
            if (sealed.isNotEmpty()) {
                val value = runCatching {
                    String(vault.openBytes(Base64.decode(sealed, Base64.NO_WRAP)), Charsets.UTF_8)
                }.getOrNull()
                if (value != null) return value
            }
            val legacy = prefs.getString("token", "").orEmpty()
            if (legacy.isNotEmpty()) {
                runCatching {
                    val encoded = Base64.encodeToString(
                        vault.sealBytes(legacy.toByteArray(Charsets.UTF_8)),
                        Base64.NO_WRAP,
                    )
                    prefs.edit { putString("token_sealed", encoded); remove("token") }
                }
            }
            return legacy
        }
        set(value) {
            if (value.isEmpty()) {
                prefs.edit { remove("token"); remove("token_sealed") }
            } else {
                val encoded = Base64.encodeToString(
                    vault.sealBytes(value.toByteArray(Charsets.UTF_8)),
                    Base64.NO_WRAP,
                )
                prefs.edit { putString("token_sealed", encoded); remove("token") }
            }
        }

    val deviceId: String
        get() = prefs.getString("device_id", "").orEmpty().ifBlank {
            UUID.randomUUID().toString().also { prefs.edit { putString("device_id", it) } }
        }

    var accountId: String
        get() = prefs.getString("account_id", "").orEmpty()
        set(value) = prefs.edit { putString("account_id", value) }

    var email: String
        get() = prefs.getString("email", "").orEmpty()
        set(value) = prefs.edit { putString("email", value) }

    var pairId: String
        get() = prefs.getString("pair_id", "").orEmpty()
        set(value) = prefs.edit { putString("pair_id", value) }

    var publicKeyB64: String
        get() = prefs.getString("public_key", "").orEmpty()
        set(value) = prefs.edit { putString("public_key", value) }

    var peerPublicKeyB64: String
        get() = prefs.getString("peer_public_key", "").orEmpty()
        set(value) = prefs.edit { putString("peer_public_key", value) }

    var recoveryBackedUp: Boolean
        get() = prefs.getBoolean("recovery_backed_up", false)
        set(value) = prefs.edit { putBoolean("recovery_backed_up", value) }

    /** 未发送草稿可能含私密正文，与令牌一样经 KeyStore 封装后落盘。 */
    var chatDraft: String
        get() = readSealed("chat_draft_sealed", "chat_draft", "")
        set(value) = writeSealed("chat_draft_sealed", "chat_draft", value)

    var readReceipts: Boolean
        get() = prefs.getBoolean("read_receipts", true)
        set(value) = prefs.edit { putBoolean("read_receipts", value) }

    var lastReadMsgId: String
        get() = prefs.getString("last_read_msg_id", "").orEmpty()
        set(value) = prefs.edit { putString("last_read_msg_id", value) }

    var pairedSince: Long
        get() = prefs.getLong("paired_since", 0L)
        set(value) = prefs.edit { putLong("paired_since", value) }

    var theme: String
        get() = prefs.getString("theme", "system").orEmpty()
        set(value) = prefs.edit { putString("theme", value) }

    /** 应用锁：PIN 经 AndroidKeyStore AES-GCM 封装后落盘，不存明文。 */
    var appLockEnabled: Boolean
        get() = prefs.getBoolean("app_lock_enabled", false)
        set(value) = prefs.edit { putBoolean("app_lock_enabled", value) }

    var recentTasksMask: Boolean
        get() = prefs.getBoolean("recent_tasks_mask", false)
        set(value) = prefs.edit { putBoolean("recent_tasks_mask", value) }

    var pinSealed: String
        get() = prefs.getString("pin_sealed", "").orEmpty()
        set(value) {
            if (value.isEmpty()) {
                prefs.edit { remove("pin_sealed") }
            } else {
                prefs.edit { putString("pin_sealed", value) }
            }
        }

    /** 1.4.0 位置共享：所有坐标与地点名称均属本机配置，坐标只经加密信封传输。 */
    var locationSharingEnabled: Boolean
        get() = prefs.getBoolean("location_sharing_enabled", false)
        set(value) = prefs.edit { putBoolean("location_sharing_enabled", value) }

    var locationPaused: Boolean
        get() = prefs.getBoolean("location_paused", false)
        set(value) = prefs.edit { putBoolean("location_paused", value) }

    var locationPreciseAllowed: Boolean
        get() = prefs.getBoolean("location_precise_allowed", false)
        set(value) = prefs.edit { putBoolean("location_precise_allowed", value) }

    var locationTagPhotos: Boolean
        get() = prefs.getBoolean("location_tag_photos", false)
        set(value) = prefs.edit { putBoolean("location_tag_photos", value) }

    var quietHoursEnabled: Boolean
        get() = prefs.getBoolean("quiet_hours_enabled", false)
        set(value) = prefs.edit { putBoolean("quiet_hours_enabled", value) }

    var quietStartMinute: Int
        get() = prefs.getInt("quiet_start_minute", 23 * 60)
        set(value) = prefs.edit { putInt("quiet_start_minute", value) }

    var quietEndMinute: Int
        get() = prefs.getInt("quiet_end_minute", 7 * 60)
        set(value) = prefs.edit { putInt("quiet_end_minute", value) }

    var tileTemplate: String
        get() = prefs.getString("tile_template", "").orEmpty()
        set(value) = prefs.edit { putString("tile_template", value.trim()) }

    /** 常用地点含家庭/单位精确坐标，经 KeyStore 封装后落盘，不存明文。 */
    var placesJson: String
        get() = readSealed("places_sealed", "places_json", "[]")
        set(value) = writeSealed("places_sealed", "places_json", value)

    /** 解除配对：清掉配对关系与对话现场（草稿、已读游标），保留会话与历史密文。 */
    fun clearPairing() {
        prefs.edit {
            remove("pair_id")
            remove("peer_public_key")
            remove("paired_since")
            remove("chat_draft")
            remove("chat_draft_sealed")
            remove("last_read_msg_id")
            remove("location_paused")
        }
    }

    /** 退出登录时清空当前账号在本机的会话与状态；保留服务器地址、设备号、主题与身份密钥。 */
    fun clearSession() {
        prefs.edit {
            remove("token")
            remove("token_sealed")
            remove("pair_id")
            remove("account_id")
            remove("email")
            remove("peer_public_key")
            remove("paired_since")
            remove("recovery_backed_up")
            remove("chat_draft")
            remove("last_read_msg_id")
            remove("location_sharing_enabled")
            remove("location_paused")
            remove("location_precise_allowed")
            remove("location_tag_photos")
            remove("quiet_hours_enabled")
            remove("quiet_start_minute")
            remove("quiet_end_minute")
            remove("tile_template")
            remove("places_json")
            remove("chat_draft_sealed")
            remove("places_sealed")
        }
    }

    private fun readSealed(sealedKey: String, legacyKey: String, fallback: String): String {
        val sealed = prefs.getString(sealedKey, "").orEmpty()
        if (sealed.isNotEmpty()) {
            val value = runCatching {
                String(vault.openBytes(Base64.decode(sealed, Base64.NO_WRAP)), Charsets.UTF_8)
            }.getOrNull()
            if (value != null) return value
        }
        val legacy = prefs.getString(legacyKey, "").orEmpty()
        if (legacy.isNotEmpty()) {
            writeSealed(sealedKey, legacyKey, legacy)
        }
        return legacy.ifEmpty { fallback }
    }

    private fun writeSealed(sealedKey: String, legacyKey: String, value: String) {
        if (value.isEmpty()) {
            prefs.edit { remove(legacyKey); remove(sealedKey) }
        } else {
            val encoded = Base64.encodeToString(
                vault.sealBytes(value.toByteArray(Charsets.UTF_8)),
                Base64.NO_WRAP,
            )
            prefs.edit { putString(sealedKey, encoded); remove(legacyKey) }
        }
    }
}
