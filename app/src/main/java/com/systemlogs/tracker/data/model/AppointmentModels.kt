package com.systemlogs.tracker.data.model

data class Appointment(
    val id: String,
    val patientId: String,
    val patientName: String,
    val patientPhone: String,
    val doctorId: String,
    val doctorName: String,
    val startTime: String,
    val endTime: String,
    val status: String,
    val treatmentType: String?,
    val notes: String?,
    val cancellationReason: String?,
    val createdAt: String
)

data class AppointmentCreateRequest(
    val patientId: String,
    val doctorId: String,
    val startTime: String,
    val endTime: String,
    val treatmentType: String?,
    val notes: String?
)

data class AppointmentUpdateRequest(
    val patientId: String?,
    val doctorId: String?,
    val startTime: String?,
    val endTime: String?,
    val status: String?,
    val treatmentType: String?,
    val notes: String?,
    val cancellationReason: String?
)

data class StatusUpdateRequest(
    val status: String,
    val cancellationReason: String? = null
)

data class PagedResult<T>(
    val items: List<T>,
    val total: Int
)

object AppointmentStatus {
    const val REQUESTED = "Requested"
    const val SCHEDULED = "Scheduled"
    const val CONFIRMED = "Confirmed"
    const val CHECKED_IN = "CheckedIn"
    const val IN_PROGRESS = "InProgress"
    const val COMPLETED = "Completed"
    const val CANCELLED = "Cancelled"
    const val NO_SHOW = "NoShow"

    val ALL = listOf(REQUESTED, SCHEDULED, CONFIRMED, CHECKED_IN, IN_PROGRESS, COMPLETED, CANCELLED, NO_SHOW)
}
