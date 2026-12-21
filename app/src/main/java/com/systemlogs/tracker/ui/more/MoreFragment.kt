package com.systemlogs.tracker.ui.more

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.work.WorkManager
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.auth.LoginActivity
import com.systemlogs.tracker.databinding.FragmentMoreBinding
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.util.PreferenceManager

class MoreFragment : Fragment() {

    private var _binding: FragmentMoreBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvClinicName.text = AuthManager.getSelectedClinicName()
        binding.tvUserName.text = AuthManager.getDisplayName()

        binding.btnLogout.setOnClickListener {
            val ctx = requireContext()

            // Stop foreground location service
            ctx.stopService(Intent(ctx, LocationTrackingService::class.java))

            // Cancel all periodic sync workers
            WorkManager.getInstance(ctx).cancelUniqueWork("location_sync_work")
            WorkManager.getInstance(ctx).cancelUniqueWork("sms_sync_work")

            // Reset tracking preferences
            val prefs = PreferenceManager(ctx)
            prefs.isTrackingEnabled = false
            prefs.isDeviceRegistered = false
            prefs.isSmsImported = false

            // Clear auth tokens
            AuthManager.logout()

            val intent = Intent(ctx, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
