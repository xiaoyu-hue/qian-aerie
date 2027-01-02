// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.aerie.qian.MainActivity
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieFontSizes
import app.aerie.qian.core.designsystem.AerieSpacing

/** 「快捷心意」小组件：点击预设按钮跳进应用聊天页并预填文字，用户确认后才发送。 */
class QuickHeartWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val presets = context.resources.getStringArray(R.array.quick_heart_presets)
        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier.padding(AerieSpacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        context.getString(R.string.widget_quick_heart_title),
                        style = TextStyle(fontSize = AerieFontSizes.Caption, color = GlanceTheme.colors.secondary),
                    )
                    Spacer(modifier = GlanceModifier.height(AerieSpacing.sm))
                    presets.forEachIndexed { index, preset ->
                        PresetButton(index, preset)
                        if (index < presets.lastIndex) {
                            Spacer(modifier = GlanceModifier.height(AerieSpacing.sm))
                        }
                    }
                }
            }
        }
    }
}

private val PresetIndexKey = ActionParameters.Key<Int>("preset_index")

@Composable
private fun PresetButton(index: Int, label: String) {
    val params = actionParametersOf(PresetIndexKey to index)
    Box(
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(40.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .cornerRadius(20.dp)
            .padding(horizontal = AerieSpacing.md)
            .clickable(actionRunCallback<SendPresetAction>(params)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = TextStyle(fontSize = AerieFontSizes.Body, fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSecondaryContainer),
        )
    }
}

/** 点击预设：追加到聊天草稿末尾（不覆盖用户已输入内容），再打开应用进入聊天页。 */
class SendPresetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val presets = context.resources.getStringArray(R.array.quick_heart_presets)
        val index = parameters[PresetIndexKey] ?: 0
        val preset = presets.getOrElse(index) { presets.first() }
        val prefs = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)
        val existing = prefs.getString("chat_draft", "").orEmpty()
        val next = when {
            existing.isBlank() -> preset
            existing == preset -> existing
            else -> "$existing\n$preset"
        }
        prefs.edit { putString("chat_draft", next) }
        context.startActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

class QuickHeartReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickHeartWidget()
}
