// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.storage

import android.content.Context
import java.util.UUID

class Preferences(context: Context) {
    private val prefs = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = prefs.getString("server_url", "").orEmpty().trimEnd('/')
        set(value) = prefs.edit().putString("server_url", value.trimEnd('/')).apply()

    var token: String
        get() = prefs.getString("token", "").orEmpty()
        set(value) = prefs.edit().putString("token", value).apply()

    val deviceId: String
        get() = prefs.getString("device_id", "").orEmpty().ifBlank {
            UUID.randomUUID().toString().also { prefs.edit().putString("device_id", it).apply() }
        }

    var accountId: String
        get() = prefs.getString("account_id", "").orEmpty()
        set(value) = prefs.edit().putString("account_id", value).apply()

    var email: String
        get() = prefs.getString("email", "").orEmpty()
        set(value) = prefs.edit().putString("email", value).apply()

    var pairId: String
        get() = prefs.getString("pair_id", "").orEmpty()
        set(value) = prefs.edit().putString("pair_id", value).apply()

    var publicKeyB64: String
        get() = prefs.getString("public_key", "").orEmpty()
        set(value) = prefs.edit().putString("public_key", value).apply()

    var peerPublicKeyB64: String
        get() = prefs.getString("peer_public_key", "").orEmpty()
        set(value) = prefs.edit().putString("peer_public_key", value).apply()

    var recoveryBackedUp: Boolean
        get() = prefs.getBoolean("recovery_backed_up", false)
        set(value) = prefs.edit().putBoolean("recovery_backed_up", value).apply()

    var chatDraft: String
        get() = prefs.getString("chat_draft", "").orEmpty()
        set(value) = prefs.edit().putString("chat_draft", value).apply()

    var readReceipts: Boolean
        get() = prefs.getBoolean("read_receipts", true)
        set(value) = prefs.edit().putBoolean("read_receipts", value).apply()

    var lastReadMsgId: String
        get() = prefs.getString("last_read_msg_id", "").orEmpty()
        set(value) = prefs.edit().putString("last_read_msg_id", value).apply()

    var pairedSince: Long
        get() = prefs.getLong("paired_since", 0L)
        set(value) = prefs.edit().putLong("paired_since", value).apply()

    var theme: String
        get() = prefs.getString("theme", "system").orEmpty()
        set(value) = prefs.edit().putString("theme", value).apply()

    fun clearSession() {
        prefs.edit().remove("token").remove("pair_id").apply()
    }
}
