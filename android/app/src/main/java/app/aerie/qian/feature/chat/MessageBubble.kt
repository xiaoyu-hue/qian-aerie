// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aerie.qian.domain.usecase.ChatMessage
import coil.compose.AsyncImage
import java.io.File

@Composable
fun MessageBubble(
    msg: ChatMessage,
    mediaFile: File?,
    onLongClick: (ChatMessage) -> Unit = {},
    onRetry: (ChatMessage) -> Unit = {},
) {
    val align = if (msg.outgoing) Alignment.End else Alignment.Start
    val senderLabel = if (msg.outgoing) "我" else "对方"
    val bodyLabel = when {
        msg.recalled -> "撤回了一条消息"
        msg.kind == "media" -> "图片"
        else -> msg.text
    }
    val statusLabel = when {
        msg.status == "failed" -> "，发送失败，点击重试"
        msg.status == "sending" -> "，发送中"
        msg.outgoing && msg.read -> "，已读"
        else -> ""
    }
    val description = "$senderLabel：$bodyLabel$statusLabel，${DateFormat.format("HH:mm", msg.time)}"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = align,
    ) {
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
            msg.kind == "media" -> MediaBubble(mediaFile, msg.outgoing, clickable, msg.width, msg.height)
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
        Text(
            DateFormat.format("HH:mm", msg.time).toString(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun MediaBubble(file: File?, outgoing: Boolean, modifier: Modifier, width: Int, height: Int) {
    val shape = RoundedCornerShape(
        16.dp, 16.dp,
        if (outgoing) 4.dp else 16.dp,
        if (outgoing) 16.dp else 4.dp,
    )
    if (file != null) {
        val ratio = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.5f, 2.0f)
        } else {
            4f / 3f
        }
        // Coil 在后台线程解码并带内存/磁盘缓存，避免主线程 BitmapFactory.decodeFile 卡顿
        AsyncImage(
            model = file,
            contentDescription = "共享照片",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .widthIn(max = 220.dp)
                .aspectRatio(ratio)
                .background(MaterialTheme.colorScheme.surface, shape),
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
