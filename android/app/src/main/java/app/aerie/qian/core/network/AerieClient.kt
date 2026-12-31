// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import app.aerie.qian.core.storage.Preferences
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

class AerieClient(private val prefs: Preferences, private val captureFile: File? = null) {
    private val httpsBase: String
        get() = prefs.serverUrl.also {
            require(it.startsWith("https://")) { "服务器地址必须以 https:// 开头" }
        }

    private fun authInterceptor() = OkHttpClient.Builder()
        .apply { if (captureFile != null) addInterceptor(NetworkCapture(captureFile)) }
        .addInterceptor { chain ->
        val builder = chain.request().newBuilder()
        val token = prefs.token
        if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
        chain.proceed(builder.build())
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
