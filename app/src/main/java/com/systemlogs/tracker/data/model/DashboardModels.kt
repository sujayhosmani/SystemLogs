package com.systemlogs.tracker.data.model

data class PercentChange(
    val current: Double,
    val previous: Double,
    val changePercent: Double
)

data class ClinicDashboardSummary(
    val totalRevenue: PercentChange?,
    val collectedAmount: PercentChange?,
    val outstandingBalance: Double,
    val appointmentsThisMonth: PercentChange?,
    val newPatientsThisMonth: PercentChange?,
    val totalPatients: Int,
    val totalAppointments: Int,
    val todayAppointments: Int,
    val todayCompleted: Int,
    val todayPending: Int,
    val todayNoShows: Int,
    val todayNewPatients: Int,
    val todayNewLeads: Int,
    val todayRevenue: Double
)
