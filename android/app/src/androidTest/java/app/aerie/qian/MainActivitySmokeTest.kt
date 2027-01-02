// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/** 模拟器冒烟：真实 Android 运行时启动登录页、切换注册页，并导出登录页截图（CI 取回为产物）。 */
@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun loginScreenShowsAndSwitchesToRegister() {
        compose.onNodeWithText("栖安").assertIsDisplayed()
        compose.onNodeWithText("登录").assertIsDisplayed()
        compose.onNodeWithText("第一次使用？注册账号").assertIsDisplayed()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(context.filesDir, "login.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNodeWithText("第一次使用？注册账号").performClick()
        compose.onNodeWithText("注册并进入").assertIsDisplayed()
        compose.onNodeWithText("已有账号？去登录").assertIsDisplayed()
    }
}
