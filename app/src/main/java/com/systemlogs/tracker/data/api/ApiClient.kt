package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.auth.AuthManager
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private var retrofit: Retrofit? = null
    private var currentBaseUrl: String = ""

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
            chain.proceed(request)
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
