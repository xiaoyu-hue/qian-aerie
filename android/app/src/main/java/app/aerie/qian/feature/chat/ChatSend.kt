// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.chat

import android.content.Context
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.aerie.qian.AppContainer
import app.aerie.qian.core.displayMessage
import app.aerie.qian.data.OutboxWorker
import app.aerie.qian.domain.usecase.ChatMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 乐观发送文字：先本地加密入队并立即上屏（logcat 打点 optimistic_insert），
 * 网络补发放到后台协程；慢网或断网时上屏不被请求往返拖住。
 * onError 传空字符串表示清除错误提示。
 */
fun launchOptimisticSend(
    scope: CoroutineScope,
    context: Context,
    container: AppContainer,
    text: String,
    messages: SnapshotStateList<ChatMessage>,
    onError: (String) -> Unit,
    onInputRestore: (String) -> Unit,
) {
    val clickAt = System.currentTimeMillis()
    scope.launch {
        val enqueued = runCatching {
            withContext(Dispatchers.IO) { container.message.send(text) }
        }
        enqueued.onSuccess { list ->
            messages.clear()
            messages.addAll(list)
            android.util.Log.i("AerieList", "optimistic size=${list.size}")
            android.util.Log.i(
                "AeriePerf",
                "optimistic_insert=${System.currentTimeMillis() - clickAt}ms",
            )
        }.onFailure {
            onError(it.displayMessage())
            onInputRestore(text)
            return@launch
        }
        val delivered = runCatching {
            withContext(Dispatchers.IO) {
                val ok = container.message.flushOutbox()
                if (!ok) OutboxWorker.schedule(context)
                container.message.cached()
            }
        }
        delivered.onSuccess { list ->
            messages.clear()
            messages.addAll(list)
            onError("")
        }.onFailure { onError(it.displayMessage()) }
    }
}
