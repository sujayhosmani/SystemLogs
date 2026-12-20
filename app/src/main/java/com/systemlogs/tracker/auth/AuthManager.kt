package com.systemlogs.tracker.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.systemlogs.tracker.data.model.MeClinic
import com.systemlogs.tracker.data.model.MeResponse
import com.systemlogs.tracker.util.PreferenceManager

object AuthManager {

    private const val PREFS_NAME = "mathru_dental_auth"
    private const val KEY_TOKEN = "jwt_token"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_EMAIL = "email"
    private const val KEY_DISPLAY_NAME = "display_name"
    private const val KEY_ROLES = "roles"
    private const val KEY_SELECTED_CLINIC_SLUG = "selected_clinic_slug"
    private const val KEY_SELECTED_CLINIC_NAME = "selected_clinic_name"
    private const val KEY_CLINICS_JSON = "clinics_json"
    private const val KEY_API_BASE_URL = "api_base_url"

    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun edit() = prefs!!.edit()

    fun saveTokens(token: String, refreshToken: String?) {
        edit().putString(KEY_TOKEN, token)
            .putString(KEY_REFRESH_TOKEN, refreshToken ?: "")
            .apply()
    }

    fun getToken(): String = prefs?.getString(KEY_TOKEN, "") ?: ""
    fun getRefreshToken(): String = prefs?.getString(KEY_REFRESH_TOKEN, "") ?: ""

    fun saveUser(me: MeResponse) {
        val clinicsJson = com.google.gson.Gson().toJson(me.clinics)
        edit().putString(KEY_USER_ID, me.id)
            .putString(KEY_EMAIL, me.email)
            .putString(KEY_DISPLAY_NAME, me.displayName ?: "")
            .putString(KEY_ROLES, me.roles.joinToString(","))
            .putString(KEY_CLINICS_JSON, clinicsJson)
            .apply()

        if (getSelectedClinicSlug().isBlank() && me.clinics.isNotEmpty()) {
            selectClinic(me.clinics.first())
        }
    }

    fun selectClinic(clinic: MeClinic) {
        edit().putString(KEY_SELECTED_CLINIC_SLUG, clinic.slug)
            .putString(KEY_SELECTED_CLINIC_NAME, clinic.name)
            .apply()
    }

    fun getSelectedClinicSlug(): String = prefs?.getString(KEY_SELECTED_CLINIC_SLUG, "") ?: ""
    fun getSelectedClinicName(): String = prefs?.getString(KEY_SELECTED_CLINIC_NAME, "") ?: ""
    fun getDisplayName(): String = prefs?.getString(KEY_DISPLAY_NAME, "") ?: ""
    fun getEmail(): String = prefs?.getString(KEY_EMAIL, "") ?: ""
    fun getRoles(): List<String> = (prefs?.getString(KEY_ROLES, "") ?: "").split(",").filter { it.isNotBlank() }

    fun getClinics(): List<MeClinic> {
        val json = prefs?.getString(KEY_CLINICS_JSON, "[]") ?: "[]"
        return try {
            com.google.gson.Gson().fromJson(json, Array<MeClinic>::class.java).toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun isLoggedIn(): Boolean = getToken().isNotBlank()

    fun getApiBaseUrl(): String {
        val saved = prefs?.getString(KEY_API_BASE_URL, "") ?: ""
        return if (saved.isNotBlank()) saved else PreferenceManager.DEFAULT_BASE_URL
    }

    fun saveApiBaseUrl(url: String) {
        edit().putString(KEY_API_BASE_URL, url).apply()
    }

    fun logout() {
        edit().clear().apply()
    }
}
