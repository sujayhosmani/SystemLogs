package com.systemlogs.tracker.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import com.systemlogs.tracker.util.SmsImporter
import com.systemlogs.tracker.worker.CallLogSyncWorker
import com.systemlogs.tracker.worker.CallRecordingSyncWorker
import com.systemlogs.tracker.worker.LocationSyncWorker
import com.systemlogs.tracker.worker.SmsSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AuthManager.init(this)

        if (AuthManager.isLoggedIn() && AuthManager.getApiBaseUrl().isNotBlank()) {
            ApiClient.init(AuthManager.getApiBaseUrl())
            ensureTrackingRunning()
            navigateToHome()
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

                startTrackingOnFirstLogin()

                setLoading(false)
                navigateToHome()
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(this@LoginActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !loading
    }

    private fun startTrackingOnFirstLogin() {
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

        ensureTrackingRunning()
    }

    private fun ensureTrackingRunning() {
        val prefs = PreferenceManager(this)
        if (!prefs.isTrackingEnabled) return

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ), 2001)
            return
        }

        val intent = Intent(this, LocationTrackingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        LocationSyncWorker.schedule(this)

        requestSmsPermissionAndSchedule()
    }

    private fun requestSmsPermissionAndSchedule() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_SMS
            ), 2002)
        } else {
            onSmsPermissionGranted()
        }
    }

    private fun onSmsPermissionGranted() {
        val prefs = PreferenceManager(this)
        if (!prefs.isSmsImported) {
            lifecycleScope.launch {
                val count = withContext(Dispatchers.IO) {
                    SmsImporter.importAll(this@LoginActivity)
                }
                Log.d("LoginActivity", "Imported $count existing SMS")
                prefs.isSmsImported = true
                SmsSyncWorker.schedule(this@LoginActivity)
            }
        } else {
            SmsSyncWorker.schedule(this)
        }

        requestCallPermissionsAndSchedule()
    }

    private fun requestCallPermissionsAndSchedule() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_CALL_LOG)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_PHONE_STATE)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 2003)
        } else {
            onCallPermissionsGranted()
        }
    }

    private fun onCallPermissionsGranted() {
        CallLogSyncWorker.schedule(this)
        CallRecordingSyncWorker.schedule(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            ensureTrackingRunning()
        }
        if (requestCode == 2002 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            onSmsPermissionGranted()
        }
        if (requestCode == 2003 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            onCallPermissionsGranted()
        }
    }

    private fun navigateToHome() {
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }
}
