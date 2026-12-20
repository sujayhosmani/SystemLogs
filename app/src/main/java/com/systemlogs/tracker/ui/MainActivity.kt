package com.systemlogs.tracker.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.systemlogs.tracker.R
import com.systemlogs.tracker.data.db.AppDatabase
import com.systemlogs.tracker.data.repository.LocationRepository
import com.systemlogs.tracker.databinding.ActivityMainBinding
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.util.NetworkUtil
import com.systemlogs.tracker.util.PreferenceManager
import com.systemlogs.tracker.worker.LocationSyncWorker
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var preferenceManager: PreferenceManager
    private lateinit var repository: LocationRepository
    private lateinit var locationAdapter: LocationAdapter

    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val fineGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true

        if (fineGranted || coarseGranted) {
            requestBackgroundLocationPermission()
        } else {
            Toast.makeText(this, "Location permission required for tracking", Toast.LENGTH_LONG).show()
        }
    }

    private val backgroundLocationRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            requestNotificationPermission()
        } else {
            showBackgroundLocationRationale()
        }
    }

    private val notificationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startTrackingIfEnabled()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        preferenceManager = PreferenceManager(this)
        val dao = AppDatabase.getInstance(this).locationDao()
        repository = LocationRepository(dao)

        setupUI()
        checkPermissions()
        observeLocations()
    }

    private fun setupUI() {
        locationAdapter = LocationAdapter()
        binding.recyclerLocations.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = locationAdapter
        }

        binding.switchTracking.isChecked = preferenceManager.isTrackingEnabled
        binding.switchTracking.setOnCheckedChangeListener { _, isChecked ->
            preferenceManager.isTrackingEnabled = isChecked
            if (isChecked) {
                LocationTrackingService.startService(this)
            } else {
                LocationTrackingService.stopService(this)
            }
            updateStatusUI()
        }

        binding.editServerUrl.setText(preferenceManager.serverUrl)
        binding.btnSaveConfig.setOnClickListener {
            preferenceManager.serverUrl = binding.editServerUrl.text.toString().trim()
            Toast.makeText(this, "Configuration saved", Toast.LENGTH_SHORT).show()
        }

        binding.btnSyncNow.setOnClickListener {
            if (NetworkUtil.isNetworkAvailable(this)) {
                LocationSyncWorker.triggerImmediateSync(this)
                Toast.makeText(this, "Sync triggered", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "No network available", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnBatteryOptimization.setOnClickListener {
            requestBatteryOptimizationExemption()
        }
    }

    private fun observeLocations() {
        lifecycleScope.launch {
            repository.allLocations.collectLatest { locations ->
                locationAdapter.submitList(locations.take(50))

                val total = repository.getTotalCount()
                val unsynced = repository.getUnsyncedCount()
                binding.tvTotalLocations.text = "Total: $total"
                binding.tvUnsyncedLocations.text = "Pending sync: $unsynced"

                val latest = locations.firstOrNull()
                if (latest != null) {
                    val dateFormat = SimpleDateFormat("HH:mm:ss dd/MM/yyyy", Locale.getDefault())
                    binding.tvLastLocation.text = "Last: ${"%.4f".format(latest.latitude)}, ${"%.4f".format(latest.longitude)}"
                    binding.tvLastTime.text = "At: ${dateFormat.format(Date(latest.timestamp))}"
                }
            }
        }
    }

    private fun updateStatusUI() {
        binding.tvTrackingStatus.text = if (preferenceManager.isTrackingEnabled) {
            "Status: TRACKING"
        } else {
            "Status: STOPPED"
        }
        binding.tvTrackingStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (preferenceManager.isTrackingEnabled) R.color.tracking_active else R.color.tracking_inactive
            )
        )
    }

    private fun checkPermissions() {
        when {
            hasLocationPermission() && hasBackgroundLocationPermission() -> {
                requestNotificationPermission()
            }
            hasLocationPermission() -> {
                requestBackgroundLocationPermission()
            }
            else -> {
                locationPermissionRequest.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBackgroundLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBackgroundLocationPermission() {
        if (!hasBackgroundLocationPermission()) {
            AlertDialog.Builder(this)
                .setTitle("Background Location Required")
                .setMessage("This app needs 'Allow all the time' location permission to track your location in the background, even when the app is closed.")
                .setPositiveButton("Grant") { _, _ ->
                    backgroundLocationRequest.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            requestNotificationPermission()
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startTrackingIfEnabled()
    }

    private fun startTrackingIfEnabled() {
        updateStatusUI()
        if (preferenceManager.isTrackingEnabled) {
            LocationTrackingService.startService(this)
        }
        requestBatteryOptimizationExemption()
    }

    private fun requestBatteryOptimizationExemption() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }
    }

    private fun showBackgroundLocationRationale() {
        AlertDialog.Builder(this)
            .setTitle("Background Location Needed")
            .setMessage("Without background location permission, tracking will stop when the app is closed. Please go to Settings and enable 'Allow all the time' for location.")
            .setPositiveButton("Open Settings") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        updateStatusUI()
    }
}
