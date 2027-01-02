// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import app.aerie.qian.AppContainer
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.domain.usecase.AnniversaryUseCase
import app.aerie.qian.domain.usecase.ChatMessage
import app.aerie.qian.feature.chat.ChatErrorBar
import app.aerie.qian.feature.chat.ChatInputRow
import app.aerie.qian.feature.chat.MessageBubble
import app.aerie.qian.feature.home.AnniversarySection
import app.aerie.qian.feature.location.LocationDetailScreen
import app.aerie.qian.feature.settings.DataAndRelationshipSection
import app.aerie.qian.feature.settings.LocationSection
import app.aerie.qian.feature.security.LockScreen
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.TimeZone
import org.robolectric.annotation.GraphicsMode

/** 各页面视觉基线：聊天、纪念日、设置与数据分组，改动界面后重跑 recordRoborazziDebug 更新基线。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class SnapshotScreensTest {
    @Before
    fun fixTimeEnvironment() {
        // 基线渲染依赖时间与Locale：固定为 UTC + 中文，保证本地与 CI 像素一致
        Locale.setDefault(Locale.CHINA)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }
    private val dir = "src/test/roborazzi-baseline"

    @Test
    fun chatBubbles() {
        captureRoboImage("$dir/chat-bubbles.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(12.dp)) {
                        MessageBubble(
                            ChatMessage(key = "peer:1", text = "今天到山上取材，路上慢一点", outgoing = false, time = 0L, read = true),
                            mediaFile = null,
                        )
                        MessageBubble(
                            ChatMessage(key = "me:1", text = "好，你也是，记得带伞", outgoing = true, time = 0L, read = true),
                            mediaFile = null,
                        )
                        MessageBubble(
                            ChatMessage(key = "me:2", text = "在吗", outgoing = true, time = 0L, status = "failed"),
                            mediaFile = null,
                            onRetry = {},
                        )
                        MessageBubble(
                            ChatMessage(key = "peer:3", text = "", outgoing = false, time = 0L, recalled = true),
                            mediaFile = null,
                        )
                        ChatErrorBar("网络不可用") {}
                    }
                }
            }
        }
    }

    @Test
    fun chatInputRow() {
        captureRoboImage("$dir/chat-input-row.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ChatInputRow(
                        input = "",
                        onInput = {},
                        onPickImage = {},
                        onTakePhoto = {},
                        onDebugImage = null,
                        onSend = {},
                    )
                }
            }
        }
    }

    @Test
    fun anniversarySection() {
        val store = AnniversaryStore(RuntimeEnvironment.getApplication())
        captureRoboImage("$dir/anniversary-section.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AnniversarySection(AnniversaryUseCase(store))
                }
            }
        }
    }

    @Test
    fun settingsDataSection() {
        val container = AppContainer(RuntimeEnvironment.getApplication())
        captureRoboImage("$dir/settings-data.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        DataAndRelationshipSection(container, onUnpaired = {}, onWiped = {})
                    }
                }
            }
        }
    }

    @Test
    fun settingsLocationSection() {
        val container = AppContainer(RuntimeEnvironment.getApplication())
        container.prefs.clearSession()
        captureRoboImage("$dir/settings-location.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        LocationSection(container)
                    }
                }
            }
        }
    }

    @Test
    fun locationDetailEmpty() {
        val container = AppContainer(RuntimeEnvironment.getApplication())
        container.prefs.clearSession()
        captureRoboImage("$dir/location-detail.png") {
            AerieTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    LocationDetailScreen(container, onBack = {})
                }
            }
        }
    }

    @Test
    fun lockScreen() {
        val context = RuntimeEnvironment.getApplication()
        val vault = app.aerie.qian.core.crypto.KeyStoreVault(context)
        val prefs = app.aerie.qian.core.storage.Preferences(context, vault)
        val appLock = app.aerie.qian.core.security.AppLock(prefs, vault)
        appLock.enabled = true
        appLock.setPin("2468")
        appLock.onBackgrounded()
        captureRoboImage("$dir/lock-screen.png") {
            AerieTheme { LockScreen(appLock) }
        }
    }

}
