// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aerie.qian.core.designsystem.AerieTheme
import app.aerie.qian.core.storage.AnniversaryStore
import app.aerie.qian.domain.usecase.AnniversaryUseCase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnniversarySectionUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `空态显示提示与添加入口`() {
        val store = AnniversaryStore(RuntimeEnvironment.getApplication())
        store.clear()
        compose.setContent { AerieTheme { AnniversarySection(AnniversaryUseCase(store)) } }
        compose.onNodeWithText("还没有纪念日").assertIsDisplayed()
        compose.onNodeWithText("在一起的日子、生日都值得纪念").assertIsDisplayed()
        compose.onNodeWithText("添加一个").performClick()
        compose.onNodeWithText("添加纪念日").assertIsDisplayed()
    }

    @Test
    fun `已有纪念日显示日期与今天是哪天`() {
        val store = AnniversaryStore(RuntimeEnvironment.getApplication())
        store.clear()
        val today = LocalDate.now()
        store.add("在一起", today.year - 1, today.monthValue, today.dayOfMonth)
        compose.setContent { AerieTheme { AnniversarySection(AnniversaryUseCase(store)) } }
        compose.onNodeWithText("在一起").assertIsDisplayed()
        compose.onNodeWithText("就是今天").assertIsDisplayed()
        compose.onNodeWithText("再添加一个").assertIsDisplayed()
    }
}
