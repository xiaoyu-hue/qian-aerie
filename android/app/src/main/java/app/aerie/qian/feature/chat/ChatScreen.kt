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
import androidx.compose.ui.platform.LocalContext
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

@Composable
fun ChatScreen(container: AppContainer) {
    val context = LocalContext.current
    val messages = remember { mutableStateListOf<ChatMessage>().apply { addAll(container.message.cached()) } }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var mediaVersion by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val signal = remember { Channel<Unit>(Channel.CONFLATED) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            runCatching {
                container.media.sendImage(uri)
                container.message.flushOutbox()
                container.message.cached()
            }.onSuccess { list ->
                messages.clear()
                messages.addAll(list)
                mediaVersion++
                error = ""
            }.onFailure { error = it.message.orEmpty() }
        }
    }

    fun sync() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                container.message.flushOutbox()
                container.message.pull()
                container.message.cached()
            }.onSuccess { list ->
                messages.clear()
                messages.addAll(list)
                list.filter { it.kind == "media" && it.mediaId.isNotEmpty() && !container.mediaStore.has(it.mediaId) }
                    .forEach { item ->
                        try {
                            container.media.ensureMedia(item.mediaId)
                        } catch (_: Exception) {
                            Unit
                        }
                    }
                mediaVersion++
                error = ""
            }.onFailure { error = it.message.orEmpty() }
        }
    }

    LaunchedEffect(Unit) {
        val stream = EventStream(container.client) { signal.trySend(Unit) }
        stream.start(this)
        signal.send(Unit)
        launch {
            while (isActive) {
                signal.receive()
                runCatching {
                    container.message.flushOutbox()
                    container.message.pull()
                    container.message.cached()
                }.onSuccess { list ->
                    messages.clear()
                    messages.addAll(list)
                    list.filter { it.kind == "media" && it.mediaId.isNotEmpty() && !container.mediaStore.has(it.mediaId) }
                        .forEach { item ->
                        try {
                            container.media.ensureMedia(item.mediaId)
                        } catch (_: Exception) {
                            Unit
                        }
                    }
                    mediaVersion++
                    error = ""
                }.onFailure { error = it.message.orEmpty() }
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
            TextButton(onClick = { sync() }) { Text("刷新") }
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
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.key }) { msg ->
                    val mediaFile = remember(msg.mediaId, mediaVersion) {
                        if (msg.mediaId.isEmpty()) null else container.media.cachedFile(msg.mediaId)
                    }
                    MessageBubble(msg, mediaFile)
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
            Spacer(Modifier.width(4.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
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
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            messages.clear()
                            messages.addAll(container.message.send(text))
                            val delivered = container.message.flushOutbox()
                            if (!delivered) OutboxWorker.schedule(context)
                            messages.clear()
                            messages.addAll(container.message.cached())
                            error = ""
                        }.onFailure {
                            error = it.message.orEmpty()
                            input = text
                        }
                    }
                },
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(999.dp),
            ) { Text("发送") }
        }
    }
}
