// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.domain.usecase.ChatMessage
import java.io.File

@Composable
fun MessageBubble(
    msg: ChatMessage,
    mediaFile: File?,
    onLongClick: (ChatMessage) -> Unit = {},
    onRetry: (ChatMessage) -> Unit = {},
) {
    val align = if (msg.outgoing) Alignment.End else Alignment.Start
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = align) {
        val clickable = Modifier.combinedClickable(
            onClick = { if (msg.status == "failed") onRetry(msg) },
            onLongClick = { onLongClick(msg) },
        )
        when {
            msg.recalled -> Text(
                if (msg.outgoing) "你撤回了一条消息" else "对方撤回了一条消息",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
            msg.kind == "media" -> MediaBubble(mediaFile, msg.outgoing, clickable)
            else -> Text(
                if (msg.status == "sending") "${msg.text}  ·  发送中" else msg.text,
                color = if (msg.outgoing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.bodyLarge,
                modifier = clickable
                    .widthIn(max = 280.dp)
                    .background(
                        if (msg.outgoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        RoundedCornerShape(16.dp, 16.dp, if (msg.outgoing) 4.dp else 16.dp, if (msg.outgoing) 16.dp else 4.dp),
                    )
                    .padding(horizontal = 13.dp, vertical = 10.dp),
            )
        }
        when {
            msg.status == "failed" -> Text(
                "发送失败，点击重试", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End,
            )
            msg.outgoing && msg.read -> Text(
                "已读", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun MediaBubble(file: File?, outgoing: Boolean, modifier: Modifier) {
    val bitmap = remember(file?.absolutePath) { file?.let { BitmapFactory.decodeFile(it.path) } }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "共享照片",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .widthIn(max = 220.dp)
                .background(
                    MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(16.dp, 16.dp, if (outgoing) 4.dp else 16.dp, if (outgoing) 16.dp else 4.dp),
                ),
        )
    } else {
        Text(
            "图片加载中…",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.padding(12.dp),
        )
    }
}
