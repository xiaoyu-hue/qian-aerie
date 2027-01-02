// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import app.aerie.qian.AppContainer
import app.aerie.qian.R
import app.aerie.qian.core.designsystem.AerieSpacing
import app.aerie.qian.core.displayMessage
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
    val messages = remember { mutableStateListOf<ChatMessage>() }
    var loaded by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(container.prefs.chatDraft) }
    var error by remember { mutableStateOf("") }
    var offline by remember { mutableStateOf(false) }
    var mediaVersion by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<ChatMessage?>(null) }
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    ChatBottomStick(listState)
    var sseOnline by remember { mutableStateOf(false) }
    // 首帧在后台线程解密本地历史，避免主线程一次性解密全部信封
    LaunchedEffect(Unit) {
        val initial = withContext(Dispatchers.IO) {
            runCatching { container.message.cached() }.getOrDefault(emptyList())
        }
        if (messages.isEmpty()) messages.addAll(initial)
        loaded = true
    }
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
            result.onSuccess {
                app.aerie.qian.core.media.Capture.clearTemps(context)
                replaceMessages(it)
            }.onFailure {
                offline = true
                error = it.displayMessage(context)
            }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) handleImageUri(uri)
    }
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { handleImageUri(it) } else app.aerie.qian.core.media.Capture.clearTemps(context)
    }
    fun launchCamera() {
        val uri = app.aerie.qian.core.media.Capture.newUri(context)
        captureUri = uri
        takePicture.launch(uri)
    }

    fun sendCurrent() {
        val text = input.trim()
        if (text.isEmpty()) return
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
                            // 单张图片下载失败不阻断其余消息刷新；冷却由 MediaMessageUseCase 负责
                        }
                    }
                val lastIncoming = list.lastOrNull { !it.outgoing && !it.recalled && it.kind == "text" }
                if (container.prefs.readReceipts && lastIncoming != null &&
                    lastIncoming.clientMsgId != container.prefs.lastReadMsgId
                ) {
                    container.message.sendRead(lastIncoming.clientMsgId)
                    container.message.flushOutbox()
                    container.prefs.lastReadMsgId = lastIncoming.clientMsgId
                }
                list
            }
        }
        result.onSuccess { list ->
            val stick = listState.isAtBottom()
            replaceMessages(list)
            // 原地刷新后 LazyColumn 锚点可能停在上一条，底部用户继续保持贴底
            if (stick) scrollToLatest(scope, listState, list)
            runCatching { app.aerie.qian.feature.widgets.refreshWidgets(context) }
        }.onFailure {
            offline = true
            error = it.displayMessage(context)
        }
    }

    LaunchedEffect(Unit) {
        val stream = EventStream(
            container.client,
            onData = { signal.trySend(Unit) },
            onConnected = { connected -> scope.launch { sseOnline = connected } },
        )
        stream.start(this)
        signal.send(Unit)
        launch {
            while (isActive) {
                signal.receive()
                refreshMessages()
            }
        }
        launch {
            // SSE 在线时降频兜底（5 分钟），断线时才按 30 秒轮询补拉
            while (isActive) {
                delay(if (sseOnline) 300_000L else 30_000L)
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
        ChatHeader(onRefresh = { scope.launch { refreshMessages() } })

        if (offline) {
            Text(stringResource(R.string.chat_offline_banner), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = AerieSpacing.lg))
        }

        if (messages.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().weight(1f),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (loaded) {
                    Text(stringResource(R.string.chat_empty_title), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.chat_empty_subtitle), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(stringResource(R.string.common_loading), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = AerieSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AerieSpacing.sm),
            ) {
                messages.groupBy { dayKey(it.time) }.forEach { (day, dayMessages) ->
                    items(listOf(day), key = { "day-$it" }) { DayDivider(dayLabel(it)) }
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
                                    container.outbox.reset(retry.clientMsgId)
                                    refreshMessages()
                                }
                            },
                        )
                    }
                }
            }
        }

        if (error.isNotEmpty()) {
            ChatErrorBar(error) { scope.launch { refreshMessages() } }
        }
        ChatInputRow(
            input = input,
            onInput = {
                input = it
                container.prefs.chatDraft = it
            },
            onPickImage = { pickImage.launch("image/*") },
            onTakePhoto = { launchCamera() },
            // Debug 死分支在 Release 被 R8 整体剪除；实现位于 debug 源集
            onDebugImage = if (app.aerie.qian.BuildConfig.DEBUG) {
                { container.debugTools.pickDebugImage(context)?.let { handleImageUri(it) } }
            } else null,
            onSend = ::sendCurrent,
        )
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
                    container.message.sendRecall(target.clientMsgId)
                    container.message.flushOutbox()
                }
                refreshMessages()
            }
        },
        onDismiss = { selected = null },
    )
}
