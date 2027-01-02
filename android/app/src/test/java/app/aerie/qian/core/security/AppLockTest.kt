// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.storage.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLockTest {
    private lateinit var appLock: AppLock
    private lateinit var prefs: Preferences

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        val vault = KeyStoreVault(context)
        prefs = Preferences(context, vault)
        appLock = AppLock(prefs, vault)
    }

    @Test
    fun `pin 只接受 4 到 6 位数字`() {
        assertFalse(appLock.setPin("123"))
        assertFalse(appLock.setPin("1234567"))
        assertFalse(appLock.setPin("12ab"))
        assertFalse(appLock.setPin(""))
        assertTrue(appLock.setPin("1234"))
        assertTrue(appLock.hasPin())
    }

    @Test
    fun `pin 落盘为密封值不含明文`() {
        appLock.setPin("135790")
        val stored = prefs.pinSealed
        assertTrue(stored.isNotEmpty())
        assertFalse(stored.contains("135790"))
        assertTrue(appLock.verifyPin("135790"))
    }

    @Test
    fun `错误 pin 校验失败且计数递增`() {
        appLock.setPin("2468")
        repeat(4) { i ->
            assertFalse(appLock.verifyPin("0000"))
            assertEquals(i + 1, appLock.attempts.value)
        }
        assertFalse(appLock.inCooldown())
        assertFalse(appLock.verifyPin("0000"))
        assertTrue(appLock.inCooldown())
        assertTrue(appLock.remainingCooldownMs() > 0L)
        // 冷却期内即使 PIN 正确也拒绝
        assertFalse(appLock.verifyPin("2468"))
        assertEquals(5, appLock.attempts.value)
    }

    @Test
    fun `正确 pin 解锁并清除计数与冷却`() {
        appLock.setPin("2468")
        repeat(4) { assertFalse(appLock.verifyPin("1111")) }
        assertTrue(appLock.verifyPin("2468"))
        assertEquals(0, appLock.attempts.value)
        assertFalse(appLock.inCooldown())
    }

    @Test
    fun `unlock 清除计数并解除锁定`() {
        appLock.enabled = true
        appLock.onBackgrounded()
        assertTrue(appLock.locked.value)
        appLock.unlock()
        assertFalse(appLock.locked.value)
        assertEquals(0, appLock.attempts.value)
    }

    @Test
    fun `后台仅在启用时进入锁定`() {
        appLock.onBackgrounded()
        assertFalse(appLock.locked.value)
        appLock.enabled = true
        appLock.onBackgrounded()
        assertTrue(appLock.locked.value)
    }

    @Test
    fun `关闭应用锁清除 pin 与锁定状态`() {
        appLock.enabled = true
        appLock.setPin("4321")
        appLock.onBackgrounded()
        assertTrue(appLock.locked.value)
        appLock.enabled = false
        assertFalse(appLock.hasPin())
        assertFalse(appLock.locked.value)
    }
}
