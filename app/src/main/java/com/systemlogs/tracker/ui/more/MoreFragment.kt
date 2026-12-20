package com.systemlogs.tracker.ui.more

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.fragment.app.Fragment
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.auth.LoginActivity
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.DeviceRegistrationRequest
import com.systemlogs.tracker.databinding.FragmentMoreBinding
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.util.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MoreFragment : Fragment() {

    private var _binding: FragmentMoreBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val prefs = PreferenceManager(requireContext())

        if (prefs.isTrackingEnabled) {
            binding.cardTracking.visibility = View.GONE
        } else {
            binding.switchTracking.isChecked = false
            binding.switchTracking.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    if (hasLocationPermission()) {
                        startTracking(prefs)
                    } else {
                        requestLocationPermission()
                        binding.switchTracking.isChecked = false
                    }
                }
            }
        }

        val clinicName = AuthManager.getSelectedClinicName()
        val userName = AuthManager.getDisplayName()
        binding.tvClinicName.text = clinicName
        binding.tvUserName.text = userName

        binding.btnLogout.setOnClickListener {
            AuthManager.logout()
            val intent = Intent(requireContext(), LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
    }

    private fun startTracking(prefs: PreferenceManager) {
        prefs.isTrackingEnabled = true
        registerDeviceIfNeeded(prefs)
        val intent = Intent(requireContext(), LocationTrackingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            requireContext().startForegroundService(intent)
        } else {
            requireContext().startService(intent)
        }
        binding.cardTracking.visibility = View.GONE
        Toast.makeText(requireContext(), "Location tracking started", Toast.LENGTH_SHORT).show()
    }

    private fun registerDeviceIfNeeded(prefs: PreferenceManager) {
        if (prefs.isDeviceRegistered) return
        val baseUrl = AuthManager.getApiBaseUrl()
        if (baseUrl.isBlank()) return
        prefs.syncBaseUrl = baseUrl
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val response = ApiClient.locationTrackingApi()
                    .register(DeviceRegistrationRequest(prefs.deviceId))
                if (response.isSuccessful) {
                    prefs.isDeviceRegistered = true
                    Log.d("MoreFragment", "Device registered successfully")
                } else {
                    Log.e("MoreFragment", "Device registration failed: ${response.code()}")
                }
            } catch (e: Exception) {
                Log.e("MoreFragment", "Device registration error", e)
            }
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestLocationPermission() {
        requestPermissions(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ), 1001)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            binding.switchTracking.isChecked = true
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
