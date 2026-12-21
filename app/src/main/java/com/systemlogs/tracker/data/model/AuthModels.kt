package com.systemlogs.tracker.data.model

data class LoginRequest(
    val identifier: String,
    val password: String
)

data class RefreshTokenRequest(
    val refreshToken: String
)

data class AuthResponse(
    val token: String,
    val refreshToken: String?,
    val email: String,
    val displayName: String?,
    val roles: List<String>
)

data class MeResponse(
    val id: String,
    val email: String,
    val displayName: String?,
    val roles: List<String>,
    val organization: MeOrganization?,
    val clinics: List<MeClinic>
)

data class MeOrganization(
    val id: String,
    val name: String,
    val slug: String,
    val hasActiveSubscription: Boolean,
    val subscriptionExpiresAt: String?
)

data class MeClinic(
    val id: String,
    val slug: String,
    val name: String,
    val logoUrl: String?,
    val role: String,
    val permissions: List<String>,
    val clinicType: String? = "general"
)
