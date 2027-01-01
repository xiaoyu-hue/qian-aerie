// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Call
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader

/** SSE 订阅：只接收「有新信封」的通知，断线按 1s→30s 指数退避重连。 */
class EventStream(
    private val client: AerieClient,
    private val onData: (String) -> Unit,
    private val onConnected: (Boolean) -> Unit = {},
) {
    @Volatile
    private var running = false
    @Volatile
    private var activeCall: Call? = null
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (running) return
        running = true
        job = scope.launch(Dispatchers.IO) { loop() }
    }

    /** 立即取消进行中的阻塞读并结束协程，不再等下一行数据或服务端 keepalive。 */
    fun stop() {
        running = false
        activeCall?.cancel()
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
            activeCall = call
            var connected = false
            try {
                call.execute().use { response ->
                    val body = response.body
                    if (response.isSuccessful && body != null) {
                        backoffMs = 1_000L
                        connected = true
                        onConnected(true)
                        val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
                        while (running && currentCoroutineContext().isActive) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("data: ")) onData(line.removePrefix("data: "))
                        }
                    }
                }
            } catch (_: IOException) {
                // 网络抖动、服务端重启或 stop() 取消连接，进入退避/退出判断
            } finally {
                call.cancel()
                if (activeCall === call) activeCall = null
                if (connected) onConnected(false)
            }
            if (!running || !currentCoroutineContext().isActive) break
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }
}
