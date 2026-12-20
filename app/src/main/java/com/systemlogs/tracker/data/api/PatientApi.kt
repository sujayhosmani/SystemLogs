package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface PatientApi {

    @GET("api/v1/clinics/{clinicSlug}/patients")
    suspend fun list(
        @Path("clinicSlug") clinicSlug: String,
        @Query("search") search: String? = null,
        @Query("skip") skip: Int = 0,
        @Query("take") take: Int = 50
    ): Response<PagedResult<Patient>>

    @GET("api/v1/clinics/{clinicSlug}/patients/{id}")
    suspend fun get(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String
    ): Response<Patient>
}
