// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.domain.usecase.ChatMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dayFormatter = SimpleDateFormat("M月d日", Locale.CHINA)

fun dayLabel(time: Long): String {
    val today = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date())
    val yesterday = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(time - 86_400_000L))
    val target = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(time))
    return when (target) {
        today -> "今天"
        yesterday -> "昨天"
        else -> dayFormatter.format(Date(time))
    }
}

@Composable
fun ChatHeader(onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("消息", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text("🔒 端到端加密", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onRefresh) { Text("刷新") }
    }
}

@Composable
fun ChatErrorBar(error: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("重试") }
    }
}

@Composable
fun DayDivider(label: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider()
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = app.aerie.qian.core.designsystem.TNUM),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(
    msg: ChatMessage?,
    canRecall: Boolean,
    onCopy: () -> Unit,
    onRecall: () -> Unit,
    onFavorite: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    if (msg == null) return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            if (!msg.recalled && msg.text.isNotEmpty()) {
                TextButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
                    Text("复制", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            if (!msg.recalled && onFavorite != null) {
                TextButton(onClick = onFavorite, modifier = Modifier.fillMaxWidth()) {
                    Text("收藏到时刻", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            if (canRecall) {
                TextButton(onClick = onRecall, modifier = Modifier.fillMaxWidth()) {
                    Text("撤回", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("取消", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
            }
        }
    }
}

/** Debug 专用：使用内置测试图走真实压缩加密链路，Release 构建不渲染此入口。 */
@Composable
fun DebugTestImageButton(context: android.content.Context, onPick: (android.net.Uri) -> Unit) {
    if (!app.aerie.qian.BuildConfig.DEBUG) return
    TextButton(onClick = {
        val file = java.io.File(context.filesDir, "e2e_test.jpg")
        if (!file.exists()) {
            context.assets.open("e2e_test.jpg").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }
        onPick(android.net.Uri.fromFile(file))
    }) { Text("测试图片") }
}
