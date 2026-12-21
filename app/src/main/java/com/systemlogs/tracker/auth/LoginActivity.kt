package com.systemlogs.tracker.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.DeviceRegistrationRequest
import com.systemlogs.tracker.data.model.LoginRequest
import com.systemlogs.tracker.databinding.ActivityLoginBinding
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.ui.home.HomeActivity
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.worker.LocationSyncWorker
import com.systemlogs.tracker.util.SmsImporter
import com.systemlogs.tracker.worker.SmsSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    companion object {
        private const val RC_FOREGROUND_PERMISSIONS = 2001
        private const val RC_BACKGROUND_LOCATION = 2002
        private const val RC_BATTERY_OPTIMIZATION = 2003
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AuthManager.init(this)

        if (AuthManager.isLoggedIn() && AuthManager.getApiBaseUrl().isNotBlank()) {
            ApiClient.init(AuthManager.getApiBaseUrl())
            requestAllPermissions()
            return
        }

        binding.btnLogin.setOnClickListener { attemptLogin() }
    }

    private fun attemptLogin() {
        val serverUrl = AuthManager.getApiBaseUrl()
        val identifier = binding.editIdentifier.text.toString().trim()
        val password = binding.editPassword.text.toString()

        if (identifier.isBlank()) {
            binding.layoutIdentifier.error = "Email or phone required"
            return
        }
        if (password.isBlank()) {
            binding.layoutPassword.error = "Password required"
            return
        }

        binding.layoutIdentifier.error = null
        binding.layoutPassword.error = null

        setLoading(true)

        AuthManager.saveApiBaseUrl(serverUrl)
        ApiClient.reinitialize(serverUrl)

        lifecycleScope.launch {
            try {
                val loginResponse = ApiClient.authApi.login(LoginRequest(identifier, password))
                if (!loginResponse.isSuccessful) {
                    setLoading(false)
                    Toast.makeText(this@LoginActivity, "Login failed: ${loginResponse.code()}", Toast.LENGTH_LONG).show()
                    return@launch
                }

                val auth = loginResponse.body()!!
                AuthManager.saveTokens(auth.token, auth.refreshToken)

                val meResponse = ApiClient.authApi.me()
                if (meResponse.isSuccessful) {
                    AuthManager.saveUser(meResponse.body()!!)
                }

                registerDevice()
                setLoading(false)
                requestAllPermissions()
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(this@LoginActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun registerDevice() {
        val prefs = PreferenceManager(this)
        prefs.syncBaseUrl = AuthManager.getApiBaseUrl()
        prefs.isTrackingEnabled = true

        if (!prefs.isDeviceRegistered) {
            lifecycleScope.launch {
                try {
                    val resp = withContext(Dispatchers.IO) {
                        ApiClient.locationTrackingApi()
                            .register(DeviceRegistrationRequest(prefs.deviceId))
                    }
                    if (resp.isSuccessful) {
                        prefs.isDeviceRegistered = true
                        Log.d("LoginActivity", "Device registered")
                    }
                } catch (e: Exception) {
                    Log.e("LoginActivity", "Device registration error", e)
                }
            }
        }
    }

    private fun requestAllPermissions() {
        val needed = mutableListOf<String>()

        // Location
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
        }

        // SMS
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_SMS)
            needed.add(Manifest.permission.RECEIVE_SMS)
        }

        // Notifications (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), RC_FOREGROUND_PERMISSIONS)
        } else {
            onForegroundPermissionsReady()
        }
    }

    private fun onForegroundPermissionsReady() {
        // Background location must be requested separately after foreground location is granted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                RC_BACKGROUND_LOCATION
            )
            return
        }

        onAllPermissionsHandled()
    }

    private fun onAllPermissionsHandled() {
        requestBatteryOptimizationExemption()
        startServices()
        navigateToHome()
    }

    private fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                try {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivityForResult(intent, RC_BATTERY_OPTIMIZATION)
                } catch (e: Exception) {
                    Log.e("LoginActivity", "Battery optimization request failed", e)
                }
            }
        }
    }

    private fun startServices() {
        val prefs = PreferenceManager(this)
        prefs.isTrackingEnabled = true

        // Start location tracking if permission granted
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val intent = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            LocationSyncWorker.schedule(this)
        }

        // Import SMS and schedule sync if permission granted
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            if (!prefs.isSmsImported) {
                lifecycleScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        SmsImporter.importAll(this@LoginActivity)
                    }
                    Log.d("LoginActivity", "Imported ${result.imported} existing SMS")
                    prefs.isSmsImported = true
                    SmsSyncWorker.schedule(this@LoginActivity)
                }
            } else {
                SmsSyncWorker.schedule(this)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            RC_FOREGROUND_PERMISSIONS -> {
                onForegroundPermissionsReady()
            }
            RC_BACKGROUND_LOCATION -> {
                onAllPermissionsHandled()
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !loading
    }

    private fun navigateToHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
