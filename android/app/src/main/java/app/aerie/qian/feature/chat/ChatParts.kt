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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSizes
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.domain.usecase.ChatMessage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 消息所属的当地日期，作为日期分组的稳定键（与显示语言无关）。 */
fun dayKey(time: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

/** 日期分隔文案：今天 / 昨天 / M月d日，文案取自字符串资源。 */
@Composable
fun dayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> stringResource(R.string.chat_day_today)
    today.minusDays(1) -> stringResource(R.string.chat_day_yesterday)
    else -> stringResource(R.string.chat_day_month_day, date.monthValue, date.dayOfMonth)
}

@Composable
fun ChatHeader(onRefresh: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.lg, vertical = AerieSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.chat_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.chat_encrypted_badge), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(AerieSpacing.sm))
        TextButton(onClick = onRefresh) { Text(stringResource(R.string.action_refresh)) }
    }
}

@Composable
fun ChatErrorBar(error: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
fun DayDivider(label: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = AerieSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider()
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = app.aerie.qian.core.designsystem.TNUM),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = AerieSpacing.sm),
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
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.lg, vertical = AerieSpacing.sm)) {
            if (!msg.recalled && msg.text.isNotEmpty()) {
                TextButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_copy), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            if (!msg.recalled && onFavorite != null) {
                TextButton(onClick = onFavorite, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.chat_action_favorite_to_album), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            if (canRecall) {
                TextButton(onClick = onRecall, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_recall), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_cancel), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = AerieSpacing.md, vertical = AerieSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onPickImage) { Text(stringResource(R.string.chat_action_image)) }
        TextButton(onClick = onTakePhoto) { Text(stringResource(R.string.chat_action_photo)) }
        if (onDebugImage != null) {
            TextButton(onClick = onDebugImage) { Text(stringResource(R.string.chat_action_debug_image)) }
        }
        Spacer(Modifier.width(AerieSpacing.xs))
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            placeholder = { Text(stringResource(R.string.chat_input_placeholder)) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(20.dp),
            singleLine = false,
            minLines = 1,
            maxLines = 4,
        )
        Spacer(Modifier.width(AerieSpacing.sm))
        Button(
            onClick = onSend,
            modifier = Modifier.height(AerieSizes.TouchTarget),
            shape = RoundedCornerShape(999.dp),
        ) { Text(stringResource(R.string.action_send)) }
    }
}
