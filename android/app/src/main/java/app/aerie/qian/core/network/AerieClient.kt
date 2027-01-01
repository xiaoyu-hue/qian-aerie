// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import app.aerie.qian.core.storage.Preferences
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit

class AerieClient(private val prefs: Preferences, private val extraInterceptor: Interceptor? = null) {
    private val httpsBase: String
        get() = prefs.serverUrl.also {
            require(it.startsWith("https://")) { "服务器地址必须以 https:// 开头" }
        }

    private fun authInterceptor() = OkHttpClient.Builder()
        .apply { extraInterceptor?.let(::addInterceptor) }
        .authenticator(tokenAuthenticator())
        .addInterceptor { chain ->
        val builder = chain.request().newBuilder()
        val token = prefs.token
        if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
        chain.proceed(builder.build())
    }

    /** 令牌自动刷新决策器：401 时换新令牌并重试一次。 */
    private val refresher = TokenRefreshCoordinator(
        currentToken = { prefs.token },
        updateToken = { prefs.token = it },
        refreshCall = ::refreshOverHttp,
    )

    private fun tokenAuthenticator() = okhttp3.Authenticator { _, response ->
        if (!refresher.shouldRetry(response.code, responseCount(response))) return@Authenticator null
        val failed = response.request.header("Authorization")?.removePrefix("Bearer ")
        val token = refresher.newTokenFor(failed) ?: return@Authenticator null
        response.request.newBuilder().header("Authorization", "Bearer $token").build()
    }

    private fun responseCount(response: okhttp3.Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    /** 调刷新接口换新令牌；任何失败返回 null，由决策器决定放弃。 */
    private fun refreshOverHttp(oldToken: String): String? = try {
        val body = org.json.JSONObject().put("device_id", prefs.deviceId).toString()
        val request = Request.Builder()
            .url("$httpsBase/v1/auth/refresh")
            .header("Authorization", "Bearer $oldToken")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
            .newCall(request)
            .execute()
            .use { response ->
                if (!response.isSuccessful) null else extractToken(response.body?.string().orEmpty())
            }
    } catch (_: Exception) {
        null
    }

    fun api(): AerieApi {
        val client = authInterceptor()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        return Retrofit.Builder()
            .baseUrl("$httpsBase/")
            .client(client)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build()
            .create(AerieApi::class.java)
    }

    fun sseCall(): Call {
        val client = authInterceptor()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url("$httpsBase/v1/events")
            .header("Accept", "text/event-stream")
            .get()
            .build()
        return client.newCall(request)
    }
}
