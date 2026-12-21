package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.model.AuthResponse
import com.systemlogs.tracker.data.model.RefreshTokenRequest
import com.google.gson.Gson
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private var retrofit: Retrofit? = null
    private var currentBaseUrl: String = ""
    @Volatile
    private var isRefreshing = false
    private val refreshLock = Any()

    fun init(baseUrl: String) {
        if (baseUrl == currentBaseUrl && retrofit != null) return
        currentBaseUrl = baseUrl.trimEnd('/')
        retrofit = buildRetrofit(currentBaseUrl)
    }

    private fun buildRetrofit(baseUrl: String): Retrofit {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val token = AuthManager.getToken()
            val request = if (token.isNotBlank()) {
                original.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            } else {
                original
            }
            val response = chain.proceed(request)

            if (response.code == 401 && token.isNotBlank()) {
                response.close()
                val newToken = refreshTokenSync(baseUrl)
                if (newToken != null) {
                    val retryRequest = original.newBuilder()
                        .header("Authorization", "Bearer $newToken")
                        .build()
                    return@Interceptor chain.proceed(retryRequest)
                }
            }

            response
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl("$baseUrl/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    private fun refreshTokenSync(baseUrl: String): String? {
        synchronized(refreshLock) {
            if (isRefreshing) return AuthManager.getToken().ifBlank { null }
            isRefreshing = true
        }
        try {
            val rt = AuthManager.getRefreshToken()
            if (rt.isBlank()) return null

            val refreshClient = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()

            val json = Gson().toJson(RefreshTokenRequest(rt))
            val request = Request.Builder()
                .url("$baseUrl/api/v1/auth/refresh")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()

            val response = refreshClient.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: return null
                val auth = Gson().fromJson(body, AuthResponse::class.java)
                AuthManager.saveTokens(auth.token, auth.refreshToken)
                return auth.token
            }
            return null
        } catch (_: Exception) {
            return null
        } finally {
            synchronized(refreshLock) {
                isRefreshing = false
            }
        }
    }

    private fun getRetrofit(): Retrofit {
        return retrofit ?: throw IllegalStateException("ApiClient not initialized. Call init(baseUrl) first.")
    }

    val authApi: AuthApi by lazy(LazyThreadSafetyMode.NONE) { getRetrofit().create(AuthApi::class.java) }

    fun dashboardApi(): DashboardApi = getRetrofit().create(DashboardApi::class.java)
    fun appointmentApi(): AppointmentApi = getRetrofit().create(AppointmentApi::class.java)
    fun invoiceApi(): InvoiceApi = getRetrofit().create(InvoiceApi::class.java)
    fun patientApi(): PatientApi = getRetrofit().create(PatientApi::class.java)
    fun staffApi(): StaffApi = getRetrofit().create(StaffApi::class.java)
    fun locationTrackingApi(): LocationTrackingApi = getRetrofit().create(LocationTrackingApi::class.java)

    fun reinitialize(baseUrl: String) {
        currentBaseUrl = ""
        retrofit = null
        init(baseUrl)
    }
}
