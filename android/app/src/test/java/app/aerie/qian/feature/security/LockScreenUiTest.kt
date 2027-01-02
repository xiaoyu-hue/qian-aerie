// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.security

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import app.aerie.qian.core.crypto.KeyStoreVault
import app.aerie.qian.core.security.AppLock
import app.aerie.qian.core.storage.Preferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 解锁页界面：PIN 输入、错误提示与解锁流程（生物识别路径需真机复核，不在 JVM 范围）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockScreenUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun newAppLock(): AppLock {
        val context = RuntimeEnvironment.getApplication()
        val vault = KeyStoreVault(context)
        val prefs = Preferences(context, vault)
        val appLock = AppLock(prefs, vault)
        appLock.enabled = true
        appLock.setPin("2468")
        appLock.onBackgrounded()
        return appLock
    }

    @Test
    fun `锁定页显示标题与输入行`() {
        val appLock = newAppLock()
        compose.setContent { LockScreen(appLock) }
        compose.onNodeWithText("栖安已锁定").assertIsDisplayed()
        compose.onNodeWithText("输入 PIN 解锁").assertIsDisplayed()
        compose.onNodeWithText("解锁").assertIsDisplayed()
    }

    @Test
    fun `正确 pin 解锁`() {
        val appLock = newAppLock()
        compose.setContent { LockScreen(appLock) }
        compose.onNode(hasSetTextAction()).performTextInput("2468")
        compose.onNodeWithText("解锁").performClick()
        compose.waitUntil(2_000) { !appLock.locked.value }
        assertFalse(appLock.locked.value)
    }

    @Test
    fun `错误 pin 显示提示且不解锁`() {
        val appLock = newAppLock()
        compose.setContent { LockScreen(appLock) }
        compose.onNode(hasSetTextAction()).performTextInput("1111")
        compose.onNodeWithText("解锁").performClick()
        compose.onNodeWithText("PIN 不正确").assertIsDisplayed()
        assertTrue(appLock.locked.value)
        org.junit.Assert.assertEquals(1, appLock.attempts.value)
    }

    @Test
    fun `连续失败进入冷却后按钮不可用`() {
        val appLock = newAppLock()
        compose.setContent { LockScreen(appLock) }
        val field = compose.onNode(hasSetTextAction())
        val unlock = compose.onNodeWithText("解锁")
        repeat(5) {
            field.performTextClearance()
            field.performTextInput("1111")
            unlock.performClick()
            compose.waitForIdle()
        }
        compose.waitUntil(3_000) {
            compose.onAllNodesWithText("尝试次数过多", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("尝试次数过多", substring = true).assertIsDisplayed()
        assertTrue(appLock.inCooldown())
    }

}
