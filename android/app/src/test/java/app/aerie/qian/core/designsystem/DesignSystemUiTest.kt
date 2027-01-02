// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.designsystem

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aerie.qian.core.designsystem.component.AerieEmptyState
import app.aerie.qian.core.designsystem.component.AeriePill
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DesignSystemUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `胶囊标签显示文本`() {
        compose.setContent { AerieTheme { AeriePill("仅我们可见") } }
        compose.onNodeWithText("仅我们可见").assertIsDisplayed()
    }

    @Test
    fun `空态显示标题副标题与操作按钮`() {
        var clicked = 0
        compose.setContent {
            AerieTheme {
                AerieEmptyState(
                    title = "还没有共同照片",
                    subtitle = "拍第一张留念",
                    actionLabel = "拍一张",
                    onAction = { clicked++ },
                )
            }
        }
        compose.onNodeWithText("还没有共同照片").assertIsDisplayed()
        compose.onNodeWithText("拍第一张留念").assertIsDisplayed()
        compose.onNodeWithText("拍一张").performClick()
        assertEquals(1, clicked)
    }
}
