// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import android.content.Context
import java.security.MessageDigest
import android.util.Base64
import androidx.biometric.BiometricManager
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.storage.Preferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 应用锁：退到后台再回到前台时要求解锁。
 *
 * PIN 为兜底方式（4–6 位数字），经 AndroidKeyStore AES-GCM 封装后落盘；生物识别只是快捷方式，
 * 设备支持时优先弹出生物识别，失败或不可用仍回到 PIN。失败次数达到上限后进入冷却，防止穷举。
 */
class AppLock(private val prefs: Preferences, private val vault: KeyStoreVault) {

    private val _locked = MutableStateFlow(prefs.appLockEnabled)
    val locked: StateFlow<Boolean> = _locked

    private val _attempts = MutableStateFlow(0)
    val attempts: StateFlow<Int> = _attempts

    /** 连续失败达到该次数后进入冷却。 */
    val maxAttempts: Int get() = 5

    /** 冷却时长，毫秒。 */
    val cooldownMs: Long get() = 30_000L

    private var cooldownStartMs: Long = 0L

    var enabled: Boolean
        get() = prefs.appLockEnabled
        set(value) {
            prefs.appLockEnabled = value
            if (!value) {
                prefs.pinSealed = ""
                _attempts.value = 0
                cooldownStartMs = 0L
                _locked.value = false
            }
        }

    var recentTasksMask: Boolean
        get() = prefs.recentTasksMask
        set(value) {
            prefs.recentTasksMask = value
        }

    fun hasPin(): Boolean = prefs.pinSealed.isNotEmpty()

    /** 设置或修改 PIN；只接受 4–6 位数字。 */
    fun setPin(pin: String): Boolean {
        if (!pin.matches(Regex("\\d{4,6}"))) return false
        val sealed = Base64.encodeToString(vault.sealBytes(pin.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        prefs.pinSealed = sealed
        return true
    }

    /** 校验 PIN；冷却期内直接拒绝并返回 false。 */
    fun verifyPin(pin: String): Boolean {
        if (inCooldown()) return false
        val sealed = prefs.pinSealed
        if (sealed.isEmpty()) return false
        val stored = runCatching {
            String(vault.openBytes(Base64.decode(sealed, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrNull()
        return if (stored != null && MessageDigest.isEqual(stored.toByteArray(Charsets.UTF_8), pin.toByteArray(Charsets.UTF_8))) {
            _attempts.value = 0
            cooldownStartMs = 0L
            true
        } else {
            _attempts.value += 1
            if (_attempts.value >= maxAttempts) cooldownStartMs = System.currentTimeMillis()
            false
        }
    }

    fun inCooldown(): Boolean = cooldownStartMs > 0L &&
        System.currentTimeMillis() - cooldownStartMs < cooldownMs

    /** 冷却剩余毫秒数；不在冷却期返回 0。 */
    fun remainingCooldownMs(): Long = if (inCooldown()) {
        cooldownMs - (System.currentTimeMillis() - cooldownStartMs)
    } else {
        0L
    }

    /** 解锁成功：清除失败计数并解除锁定。 */
    fun unlock() {
        _attempts.value = 0
        cooldownStartMs = 0L
        _locked.value = false
    }

    /** 退到后台：若已启用应用锁则进入锁定状态。 */
    fun onBackgrounded() {
        if (prefs.appLockEnabled) _locked.value = true
    }

    /** 设备是否支持生物识别（弱强度及以上，即指纹/面容可用）。 */
    fun biometricAvailable(context: Context): Boolean =
        BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
}
