// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.ui

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziComposeOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.fontScale
import app.aerie.qian.AppContainer
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.feature.auth.AuthScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment

/** 认证页视觉基线：亮色、暗色与 200% 字号，改动界面后重跑 recordRoborazziDebug 更新基线。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SnapshotAuthTest {
    private val dir = "src/test/roborazzi-baseline"

    @Composable
    private fun content() = AerieTheme {
        AuthScreen(AppContainer(RuntimeEnvironment.getApplication()), onAuthenticated = {})
    }

    @Test
    fun authLogin() {
        captureRoboImage("$dir/auth-login.png") { content() }
    }

    @Test
    fun authLoginDark() {
        captureRoboImage("$dir/auth-login-dark.png") {
            AerieTheme(darkTheme = true) {
                AuthScreen(AppContainer(RuntimeEnvironment.getApplication()), onAuthenticated = {})
            }
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun authLoginFont200() {
        captureRoboImage(
            filePath = "$dir/auth-login-font200.png",
            roborazziComposeOptions = RoborazziComposeOptions { fontScale(2f) },
        ) { content() }
    }
}
