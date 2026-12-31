// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.aerie.qian.AppContainer
import app.aerie.qian.core.displayMessage
import app.aerie.qian.core.designsystem.component.AerieEmptyState
import app.aerie.qian.core.designsystem.component.AeriePill
import app.aerie.qian.core.designsystem.component.AerieSectionTitle
import app.aerie.qian.data.OutboxWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

@Composable
fun HomeScreen(
    container: AppContainer,
    onOpenChat: () -> Unit,
    onOpenAlbum: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var captureUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var message by remember { mutableStateOf("") }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) captureUri?.let { uri ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        container.media.sendImage(uri)
                        val delivered = container.message.flushOutbox()
                        if (!delivered) OutboxWorker.schedule(context)
                    }
                }.onSuccess { onOpenChat() }.onFailure { message = it.displayMessage() }
            }
        }
    }
    fun launchCamera() {
        val dir = File(context.filesDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            context.packageName + ".files",
            file,
        )
        captureUri = uri
        takePicture.launch(uri)
    }

    val days = if (container.prefs.pairedSince > 0) {
        (TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - container.prefs.pairedSince) + 1)
            .coerceAtLeast(1)
    } else 1L

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("栖安", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            AeriePill("🔒 仅我们可见")
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    "在一起的第 $days 天",
                    style = MaterialTheme.typography.headlineMedium
                        .copy(fontFeatureSettings = app.aerie.qian.core.designsystem.TNUM),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "只属于两个人的私密空间",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onOpenChat, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text("发消息")
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { launchCamera() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text("拍一张")
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = onOpenAlbum, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                Text("看时刻")
            }
        }
        if (message.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
        }
        AerieSectionTitle("即将到来的纪念日")
        AerieEmptyState("还没有纪念日", "纪念日与桌面小组件将在后续版本补齐")
    }
}
