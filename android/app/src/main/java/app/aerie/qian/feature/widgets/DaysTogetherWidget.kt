// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieFontSizes
import app.aerie.qian.core.designsystem.AerieSpacing

/** 「在一起天数」小组件：显示配对当日起的第 N 天，数据只读本机偏好。 */
class DaysTogetherWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)
        val pairedSince = prefs.getLong("paired_since", 0L)
        provideContent {
            GlanceTheme {
                val days = daysTogether(pairedSince, System.currentTimeMillis(), java.time.ZoneId.systemDefault())
                WidgetCard {
                    Text(
                        context.getString(R.string.widget_days_format, days),
                        style = TextStyle(
                            fontSize = AerieFontSizes.Display,
                            fontWeight = FontWeight.Bold,
                            color = GlanceTheme.colors.onSurface,
                        ),
                    )
                    Text(
                        context.getString(R.string.app_tagline),
                        style = TextStyle(fontSize = AerieFontSizes.Caption, color = GlanceTheme.colors.secondary),
                    )
                }
            }
        }
    }
}

class DaysTogetherReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DaysTogetherWidget()
}

/** 三个小组件共用的卡片容器：圆角由系统主题裁剪，这里只管留白与底色。 */
@Composable
fun WidgetCard(content: @Composable () -> Unit) {
    Box(
        modifier = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).padding(AerieSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

/** 统一的小字样式。 */
@Composable
fun widgetCaption() = TextStyle(fontSize = AerieFontSizes.Label, color = GlanceTheme.colors.secondary)

/** 统一的强调色（用于状态点等小元素）。 */
@Composable
fun widgetAccent() = ColorProvider(Color(0xFF9F5149))
