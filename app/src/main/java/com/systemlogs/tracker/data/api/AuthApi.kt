package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface AuthApi {

    @POST("api/v1/auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    @POST("api/v1/auth/refresh")
    suspend fun refresh(@Body request: RefreshTokenRequest): Response<AuthResponse>

    @GET("api/v1/me")
    suspend fun me(): Response<MeResponse>
}
