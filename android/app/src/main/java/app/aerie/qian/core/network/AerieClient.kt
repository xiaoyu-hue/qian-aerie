package app.aerie.qian.core.network

import app.aerie.qian.core.storage.Preferences
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class AerieClient(private val prefs: Preferences) {
    fun api(): AerieApi {
        val base = prefs.serverUrl
        require(base.startsWith("https://")) { "服务器地址必须以 https:// 开头" }
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                val token = prefs.token
                if (token.isNotEmpty()) builder.header("Authorization", "Bearer $token")
                chain.proceed(builder.build())
            }
            .build()
        return Retrofit.Builder()
            .baseUrl("$base/")
            .client(client)
            .build()
            .create(AerieApi::class.java)
    }
}
