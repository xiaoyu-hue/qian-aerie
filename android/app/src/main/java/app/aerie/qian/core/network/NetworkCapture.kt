// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import android.util.Base64
import okhttp3.Interceptor
import okhttp3.Response
import okio.Buffer
import org.json.JSONObject
import java.io.File

/**
 * Debug 构建专用：把 OkHttp 实际收发的 HTTP 报文写入应用私有文件，供自动验收检索。
 * 认证接口的请求与响应在落盘前会脱敏（密码与令牌替换为 ***）。
 * Release 构建不会创建该拦截器（见 AppContainer）。
 */
class NetworkCapture(private val file: File) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val requestBody = runCatching {
            request.body?.let { body -> Buffer().also { body.writeTo(it) }.readUtf8() }
        }.getOrNull().orEmpty()
        val response = chain.proceed(request)
        val contentType = response.header("Content-Type").orEmpty()
        val responseBody = runCatching {
            when {
                contentType.contains("text/event-stream") -> ""
                contentType.contains("json") || contentType.contains("text") ->
                    response.peekBody(MAX_BODY).string()
                // 二进制响应（如加密图片密文）按 Base64 记录，避免 UTF-8 解码破坏字节特征
                else -> Base64.encodeToString(response.peekBody(MAX_BODY).bytes(), Base64.NO_WRAP)
            }
        }.getOrDefault("")
        val authCall = request.url.encodedPath.startsWith("/v1/auth/")
        val loggedRequest = if (authCall) redactSensitive(requestBody) else requestBody
        val loggedResponse = if (authCall) redactSensitive(responseBody) else responseBody
        runCatching {
            val entry = JSONObject()
                .put("method", request.method)
                .put("url", request.url.toString())
                .put("code", response.code)
                .put("type", contentType)
                .put("request", loggedRequest.take(MAX_CHARS))
                .put("response", loggedResponse.take(MAX_CHARS))
            synchronized(this) {
                file.appendText(entry.toString() + "\n", Charsets.UTF_8)
            }
        }
        return response
    }

    private companion object {
        const val MAX_BODY = 4L * 1024 * 1024
        const val MAX_CHARS = 4 * 1024 * 1024
    }
}
