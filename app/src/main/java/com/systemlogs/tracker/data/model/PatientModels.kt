package com.systemlogs.tracker.data.model

data class Patient(
    val id: String,
    val fullName: String,
    val phone: String,
    val whatsApp: String?,
    val email: String?,
    val dateOfBirth: String?,
    val gender: String?,
    val addressLine: String?,
    val city: String?,
    val state: String?,
    val pincode: String?,
    val bloodGroup: String?,
    val allergies: String?,
    val conditions: String?,
    val notes: String?,
    val createdAt: String
)
