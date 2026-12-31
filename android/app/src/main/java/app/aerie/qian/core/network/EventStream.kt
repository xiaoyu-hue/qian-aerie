// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

/** SSE 订阅：只接收「有新信封」的通知，断线按 1s→30s 指数退避重连。 */
class EventStream(
    private val client: AerieClient,
    private val onData: (String) -> Unit,
) {
    @Volatile
    private var running = false
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (running) return
        running = true
        job = scope.launch(Dispatchers.IO) { loop() }
    }

    fun stop() {
        running = false
        job?.cancel()
        job = null
    }

    private suspend fun loop() {
        var backoffMs = 1_000L
        while (running && currentCoroutineContext().isActive) {
            val call = try {
                client.sseCall()
            } catch (_: IllegalArgumentException) {
                running = false
                return
            }
            try {
                call.execute().use { response ->
                    if (response.isSuccessful) {
                        backoffMs = 1_000L
                        val body = response.body
                        val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                        while (running && currentCoroutineContext().isActive) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("data: ")) onData(line.removePrefix("data: "))
                        }
                    }
                }
            } catch (_: IOException) {
                // 网络抖动或服务端重启，进入退避重连
            } finally {
                call.cancel()
            }
            if (!running || !currentCoroutineContext().isActive) break
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }
}
