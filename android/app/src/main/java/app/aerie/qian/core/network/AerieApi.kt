// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface AerieApi {
    @POST("v1/auth/register")
    suspend fun register(@Body body: RequestBody): Response<String>

    @POST("v1/auth/login")
    suspend fun login(@Body body: RequestBody): Response<String>

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body body: RequestBody): Response<String>

    @POST("v1/auth/logout")
    suspend fun logout(): Response<String>

    @GET("v1/auth/challenge")
    suspend fun powChallenge(): Response<String>

    @POST("v1/pair/code")
    suspend fun createCode(@Body body: RequestBody): Response<String>

    @POST("v1/pair/join")
    suspend fun joinCode(@Body body: RequestBody): Response<String>

    @GET("v1/pair/peer-key")
    suspend fun peerKey(): Response<String>

    @POST("v1/pair/confirm")
    suspend fun confirm(@Body body: RequestBody): Response<String>

    @GET("v1/pair/state")
    suspend fun pairState(): Response<String>

    @POST("v1/envelopes")
    suspend fun submitEnvelope(@Body body: RequestBody): Response<String>

    @GET("v1/envelopes")
    suspend fun pullEnvelopes(@Query("since") since: Long): Response<String>

    @PUT("v1/keys/backup")
    suspend fun saveRecoveryBackup(@Body body: RequestBody): Response<String>

    @GET("v1/keys/backup")
    suspend fun loadRecoveryBackup(): Response<String>

    @POST("v1/media")
    suspend fun uploadMedia(
        @Header("X-Client-Msg-Id") clientMsgId: String,
        @Body body: RequestBody,
    ): Response<String>

    @GET("v1/media/{mediaId}")
    suspend fun downloadMedia(@Path("mediaId") mediaId: String): Response<ResponseBody>

    @DELETE("v1/pair")
    suspend fun dissolvePair(): Response<String>

    @DELETE("v1/account/data")
    suspend fun wipeAccountData(): Response<String>

    @PUT("v1/presence")
    suspend fun putPresence(@Body body: RequestBody): Response<String>

    @GET("v1/presence")
    suspend fun getPresence(): Response<String>
}
