package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.PagedResult
import retrofit2.Response
import retrofit2.http.*

data class StaffMember(
    val id: String,
    val fullName: String,
    val role: String?,
    val specialization: String?,
    val phone: String?
)

interface StaffApi {

    @GET("api/v1/clinics/{clinicSlug}/staff")
    suspend fun list(
        @Path("clinicSlug") clinicSlug: String,
        @Query("skip") skip: Int = 0,
        @Query("take") take: Int = 200
    ): Response<PagedResult<StaffMember>>
}
