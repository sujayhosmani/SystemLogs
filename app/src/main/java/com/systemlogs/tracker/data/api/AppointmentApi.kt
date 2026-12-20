package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface AppointmentApi {

    @GET("api/v1/clinics/{clinicSlug}/appointments")
    suspend fun list(
        @Path("clinicSlug") clinicSlug: String,
        @Query("status") status: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("skip") skip: Int = 0,
        @Query("take") take: Int = 50
    ): Response<PagedResult<Appointment>>

    @GET("api/v1/clinics/{clinicSlug}/appointments/{id}")
    suspend fun get(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String
    ): Response<Appointment>

    @POST("api/v1/clinics/{clinicSlug}/appointments")
    suspend fun create(
        @Path("clinicSlug") clinicSlug: String,
        @Body request: AppointmentCreateRequest
    ): Response<Appointment>

    @PUT("api/v1/clinics/{clinicSlug}/appointments/{id}")
    suspend fun update(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String,
        @Body request: AppointmentUpdateRequest
    ): Response<Appointment>

    @PATCH("api/v1/clinics/{clinicSlug}/appointments/{id}/status")
    suspend fun updateStatus(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String,
        @Body request: StatusUpdateRequest
    ): Response<Unit>
}
