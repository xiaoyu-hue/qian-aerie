// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.widgets

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import org.json.JSONArray
import java.io.File
import java.time.ZoneId

/** 「对方状态」小组件：只读取信封元数据（时间与方向），不接触密文内容。 */
class PeerStatusWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val prefs = context.getSharedPreferences("aerie", Context.MODE_PRIVATE)
        val accountId = prefs.getString("account_id", "").orEmpty()
        val metas = loadEnvelopeMeta(context)
        provideContent {
            GlanceTheme {
                val zone = ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val status = summarizePeerStatus(metas, accountId, now, zone)
                val whenText = relativeContactTime(status.lastContactAt, now, zone) ?: "还没有消息"
                WidgetCard {
                    Text(
                        "对方状态",
                        style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.secondary),
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        whenText,
                        style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                    )
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text("今天往来 ${status.todayCount} 条", style = widgetCaption())
                }
            }
        }
    }
}

class PeerStatusReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PeerStatusWidget()
}

/** 读取本机信封缓存中的元数据；文件不存在或损坏时按空数据处理。 */
internal fun loadEnvelopeMeta(context: Context): List<EnvelopeMeta> {
    val file = File(context.filesDir, "envelopes.json")
    if (!file.exists()) return emptyList()
    return try {
        val array = JSONArray(file.readText(Charsets.UTF_8))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            EnvelopeMeta(
                senderId = o.optString("senderId"),
                kind = o.optString("kind"),
                createdAt = o.optLong("createdAt"),
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}
