package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.*
import retrofit2.Response
import retrofit2.http.*

interface InvoiceApi {

    @GET("api/v1/clinics/{clinicSlug}/invoices")
    suspend fun list(
        @Path("clinicSlug") clinicSlug: String,
        @Query("status") status: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("skip") skip: Int = 0,
        @Query("take") take: Int = 50
    ): Response<PagedResult<InvoiceListItem>>

    @GET("api/v1/clinics/{clinicSlug}/invoices/{id}")
    suspend fun get(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String
    ): Response<InvoiceDetail>

    @POST("api/v1/clinics/{clinicSlug}/invoices/{id}/payments")
    suspend fun addPayment(
        @Path("clinicSlug") clinicSlug: String,
        @Path("id") id: String,
        @Body request: PaymentCreateRequest
    ): Response<Payment>
}
