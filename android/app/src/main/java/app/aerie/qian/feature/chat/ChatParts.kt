// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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

/** 底部输入行：图片/拍照入口、（仅 Debug 的）测试图片入口、草稿输入与发送。 */
@Composable
fun ChatInputRow(
    input: String,
    onInput: (String) -> Unit,
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onDebugImage: (() -> Unit)?,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onPickImage) { Text("图片") }
        TextButton(onClick = onTakePhoto) { Text("拍照") }
        if (onDebugImage != null) {
            TextButton(onClick = onDebugImage) { Text("测试图片") }
        }
        Spacer(Modifier.width(4.dp))
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            placeholder = { Text("说点什么…") },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(999.dp),
            singleLine = true,
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onSend,
            modifier = Modifier.height(48.dp),
            shape = RoundedCornerShape(999.dp),
        ) { Text("发送") }
    }
}
