// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.network.EventStream
import app.aerie.qian.data.OutboxWorker
import app.aerie.qian.domain.usecase.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ChatScreen(container: AppContainer) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val messages = remember { mutableStateListOf<ChatMessage>().apply { addAll(container.message.cached()) } }
    var input by remember { mutableStateOf(container.prefs.chatDraft) }
    var error by remember { mutableStateOf("") }
    var offline by remember { mutableStateOf(false) }
    var mediaVersion by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    rememberChatBottomStick(listState)
    fun replaceMessages(list: List<ChatMessage>) { messages.clear(); messages.addAll(list); mediaVersion++; offline = false; error = "" }
    val signal = remember { Channel<Unit>(Channel.CONFLATED) }
    fun handleImageUri(uri: android.net.Uri) {
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    container.media.sendImage(uri)
                    container.message.flushOutbox()
                    container.message.cached()
                }
            }
            result.onSuccess { replaceMessages(it) }.onFailure {
                offline = true
                error = it.message.orEmpty()
            }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handleImageUri(uri)
    }
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { handleImageUri(it) }
    }
    fun launchCamera() {
        val dir = java.io.File(context.filesDir, "captures").apply { mkdirs() }
        val file = java.io.File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            context.packageName + ".files",
            file,
        )
        captureUri = uri
        takePicture.launch(uri)
    }

    suspend fun refreshMessages() {
        val result = runCatching {
            withContext(Dispatchers.IO) {
                container.message.flushOutbox()
                container.message.pull()
                val list = container.message.cached()
                list.filter { it.kind == "media" && it.mediaId.isNotEmpty() && !container.mediaStore.has(it.mediaId) }
                    .forEach { item ->
                        try {
                            container.media.ensureMedia(item.mediaId)
                        } catch (_: Exception) {
                            android.util.Log.w("Aerie", "media load failed: ${item.mediaId}")
                        }
                    }
                val lastIncoming = list.lastOrNull { !it.outgoing && !it.recalled && it.kind == "text" }
                if (container.prefs.readReceipts && lastIncoming != null &&
                    lastIncoming.key != container.prefs.lastReadMsgId
                ) {
                    container.message.sendRead(lastIncoming.key)
                    container.message.flushOutbox()
                    container.prefs.lastReadMsgId = lastIncoming.key
                }
                list
            }
        }
        result.onSuccess { list ->
            val stick = listState.isAtBottom()
            replaceMessages(list)
            // 原地刷新后 LazyColumn 锚点可能停在上一条，底部用户继续保持贴底
            if (stick) scrollToLatest(scope, listState, list)
            android.util.Log.i("AerieList", "refresh size=${list.size}")
        }.onFailure {
            offline = true
            error = it.message.orEmpty()
        }
    }

    LaunchedEffect(Unit) {
        val stream = EventStream(container.client) { signal.trySend(Unit) }
        stream.start(this)
        signal.send(Unit)
        launch {
            while (isActive) {
                signal.receive()
                refreshMessages()
            }
        }
        launch {
            while (isActive) {
                delay(30_000)
                signal.trySend(Unit)
            }
        }
        try {
            awaitCancellation()
        } finally {
            stream.stop()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("消息", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text("🔒 端到端加密", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { scope.launch { refreshMessages() } }) { Text("刷新") }
        }

        if (offline) {
            Text("离线，消息会在联网后自动发送", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp))
        }

        if (messages.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("还没有消息", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("发第一句，只有你们两个人能读懂", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                messages.groupBy { dayLabel(it.time) }.forEach { (label, dayMessages) ->
                    items(listOf(label), key = { "day-$it" }) { DayDivider(it) }
                    items(dayMessages, key = { it.key }) { msg ->
                        val mediaFile = remember(msg.mediaId, mediaVersion) {
                            if (msg.mediaId.isEmpty()) null else container.media.cachedFile(msg.mediaId)
                        }
                        MessageBubble(
                            msg,
                            mediaFile,
                            onLongClick = { selected = it },
                            onRetry = { retry ->
                                scope.launch {
                                    container.outbox.reset(retry.key)
                                    refreshMessages()
                                }
                            },
                        )
                    }
                }
            }
        }

        if (error.isNotEmpty()) {
            Text(error, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { pickImage.launch("image/*") }) { Text("图片") }
            TextButton(onClick = { launchCamera() }) { Text("拍照") }
            DebugTestImageButton(context) { handleImageUri(it) }
            Spacer(Modifier.width(4.dp))
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    container.prefs.chatDraft = it
                },
                placeholder = { Text("说点什么…") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                singleLine = true,
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val text = input.trim()
                    if (text.isEmpty()) return@Button
                    input = ""
                    container.prefs.chatDraft = ""
                    launchOptimisticSend(
                        scope,
                        context,
                        container,
                        text,
                        messages = messages,
                        onError = { error = it },
                        onInputRestore = { restored ->
                            input = restored
                            container.prefs.chatDraft = restored
                        },
                    )
                },
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(999.dp),
            ) { Text("发送") }
        }
    }

    val target = selected
    MessageActionsSheet(
        msg = target,
        canRecall = target?.outgoing == true && !target.recalled &&
            System.currentTimeMillis() - target.time <= 120_000L,
        onCopy = {
            target?.let { clipboard.setText(AnnotatedString(it.text)) }
            selected = null
        },
        onFavorite = if (target?.kind == "media" && target.mediaId.isNotEmpty()) {
            {
                container.album.toggleFavorite(target.mediaId)
                selected = null
            }
        } else null,
        onRecall = {
            selected = null
            if (target != null) scope.launch {
                withContext(Dispatchers.IO) {
                    container.message.sendRecall(target.key)
                    container.message.flushOutbox()
                }
                refreshMessages()
            }
        },
        onDismiss = { selected = null },
    )
}
