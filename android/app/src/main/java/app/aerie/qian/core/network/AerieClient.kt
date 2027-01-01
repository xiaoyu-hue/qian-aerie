// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import app.aerie.qian.core.storage.Preferences
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit

class AerieClient(private val prefs: Preferences, private val extraInterceptor: Interceptor? = null) {
    private val httpsBase: String
        get() = prefs.serverUrl.also {
            require(it.startsWith("https://")) { "服务器地址必须以 https:// 开头" }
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

    /** 共享连接池与线程池的基础客户端：API 与 SSE 都从它派生，避免每次请求新建客户端。 */
    private val authBase: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .authenticator(tokenAuthenticator())
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                val token = prefs.token
                if (token.isNotEmpty()) request.header("Authorization", "Bearer $token")
                chain.proceed(request.build())
            }
        extraInterceptor?.let(builder::addInterceptor)
        builder.build()
    }

    private val apiHttp: OkHttpClient by lazy {
        authBase.newBuilder()
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val sseHttp: OkHttpClient by lazy {
        authBase.newBuilder().readTimeout(0, TimeUnit.SECONDS).build()
    }

    private val refreshHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedApi: Pair<String, AerieApi>? = null

    /** 调刷新接口换新令牌；任何失败返回 null，由决策器决定放弃。 */
    private fun refreshOverHttp(oldToken: String): String? = try {
        val body = JSONObject().put("device_id", prefs.deviceId).toString()
        val request = Request.Builder()
            .url("$httpsBase/v1/auth/refresh")
            .header("Authorization", "Bearer $oldToken")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        refreshHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else extractToken(response.body?.string().orEmpty())
        }
    } catch (_: Exception) {
        null
    }

    fun api(): AerieApi {
        val base = "$httpsBase/"
        cachedApi?.let { (url, api) -> if (url == base) return api }
        val api = Retrofit.Builder()
            .baseUrl(base)
            .client(apiHttp)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build()
            .create(AerieApi::class.java)
        cachedApi = base to api
        return api
    }

    fun sseCall(): Call {
        val request = Request.Builder()
            .url("$httpsBase/v1/events")
            .header("Accept", "text/event-stream")
            .get()
            .build()
        return sseHttp.newCall(request)
    }
}
