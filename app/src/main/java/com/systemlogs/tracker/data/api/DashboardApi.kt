package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.ClinicDashboardSummary
import retrofit2.Response
import retrofit2.http.*

interface DashboardApi {

    @GET("api/v1/clinics/{clinicSlug}/dashboard/summary")
    suspend fun getSummary(@Path("clinicSlug") clinicSlug: String): Response<ClinicDashboardSummary>
}
