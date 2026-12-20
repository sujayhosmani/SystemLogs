package com.systemlogs.tracker.data.api

import com.systemlogs.tracker.data.model.DeviceRegistrationRequest
import com.systemlogs.tracker.data.model.DeviceRegistrationResponse
import com.systemlogs.tracker.data.model.LocationBatchRequest
import com.systemlogs.tracker.data.model.SyncResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface LocationTrackingApi {

    @POST("api/v1/location-tracking/register")
    suspend fun register(@Body req: DeviceRegistrationRequest): Response<DeviceRegistrationResponse>

    @POST("api/v1/location-tracking/sync")
    suspend fun syncLocations(@Body req: LocationBatchRequest): Response<SyncResponse>
}
