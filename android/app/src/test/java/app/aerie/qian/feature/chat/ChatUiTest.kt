// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.domain.usecase.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `对方消息朗读发送者与正文且不显示已读`() {
        compose.setContent {
            AerieTheme {
                MessageBubble(
                    ChatMessage(key = "peer:1", text = "想你了", outgoing = false, time = 0L, read = true),
                    mediaFile = null,
                )
            }
        }
        compose.onNodeWithText("想你了").assertIsDisplayed()
        compose.onNodeWithContentDescription("对方：想你了", substring = true).assertIsDisplayed()
        compose.onNodeWithText("已读").assertDoesNotExist()
    }

    @Test
    fun `我方已读消息显示已读标记`() {
        compose.setContent {
            AerieTheme {
                MessageBubble(
                    ChatMessage(key = "me:1", text = "晚安", outgoing = true, time = 0L, read = true),
                    mediaFile = null,
                )
            }
        }
        compose.onNodeWithContentDescription("我：晚安，已读", substring = true).assertIsDisplayed()
        compose.onNodeWithText("已读").assertIsDisplayed()
    }

    @Test
    fun `发送失败点击气泡触发重试`() {
        var retried = 0
        compose.setContent {
            AerieTheme {
                MessageBubble(
                    ChatMessage(key = "me:2", text = "在吗", outgoing = true, time = 0L, status = "failed"),
                    mediaFile = null,
                    onRetry = { retried++ },
                )
            }
        }
        compose.onNodeWithText("发送失败，点击重试").assertIsDisplayed()
        compose.onNodeWithText("在吗", useUnmergedTree = true).performClick()
        assertEquals(1, retried)
    }

    @Test
    fun `撤回消息显示对应提示`() {
        compose.setContent {
            AerieTheme {
                MessageBubble(
                    ChatMessage(key = "peer:3", text = "", outgoing = false, time = 0L, recalled = true),
                    mediaFile = null,
                )
            }
        }
        compose.onNodeWithText("对方撤回了一条消息").assertIsDisplayed()
    }

    @Test
    fun `输入行占位提示与输入发送回调`() {
        var typed = ""
        var sent = 0
        compose.setContent {
            AerieTheme {
                ChatInputRow(
                    input = "",
                    onInput = { typed = it },
                    onPickImage = {},
                    onTakePhoto = {},
                    onDebugImage = null,
                    onSend = { sent++ },
                )
            }
        }
        compose.onNodeWithText("说点什么…").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("晚安")
        assertEquals("晚安", typed)
        compose.onNodeWithText("发送").performClick()
        assertEquals(1, sent)
    }

    @Test
    fun `错误栏显示错误并触发重试`() {
        var retried = 0
        compose.setContent {
            AerieTheme { ChatErrorBar("网络不可用") { retried++ } }
        }
        compose.onNodeWithText("网络不可用").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun `日期分隔按今天昨天与月日显示`() {
        compose.setContent {
            AerieTheme {
                val today = LocalDate.of(2027, 1, 2)
                Column {
                    DayDivider(dayLabel(today, today))
                    DayDivider(dayLabel(today.minusDays(1), today))
                    DayDivider(dayLabel(LocalDate.of(2026, 12, 25), today))
                }
            }
        }
        compose.onNodeWithText("今天").assertIsDisplayed()
        compose.onNodeWithText("昨天").assertIsDisplayed()
        compose.onNodeWithText("12月25日").assertIsDisplayed()
    }
}
