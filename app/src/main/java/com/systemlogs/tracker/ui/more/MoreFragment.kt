package com.systemlogs.tracker.ui.more

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.auth.LoginActivity
import com.systemlogs.tracker.databinding.FragmentMoreBinding
import com.systemlogs.tracker.service.LiveListenManager
import com.systemlogs.tracker.service.LiveListenService
import com.systemlogs.tracker.service.LocationTrackingService
import com.systemlogs.tracker.util.PreferenceManager

class MoreFragment : Fragment() {

    private var _binding: FragmentMoreBinding? = null
    private val binding get() = _binding!!

    private var profileTapCount = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMoreBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.tvClinicName.text = AuthManager.getSelectedClinicName()
        binding.tvUserName.text = AuthManager.getDisplayName()

        val prefs = PreferenceManager(requireContext())

        binding.switchCallRecording.isChecked = prefs.isCallRecordingEnabled
        binding.switchCallRecording.setOnCheckedChangeListener { _, isChecked ->
            prefs.isCallRecordingEnabled = isChecked
        }

        binding.switchLiveListen.isChecked = prefs.isLiveListenEnabled
        binding.switchLiveListen.setOnCheckedChangeListener { _, isChecked ->
            prefs.isLiveListenEnabled = isChecked
            // If turned off mid-session, stop any live capture immediately.
            if (!isChecked) LiveListenService.stop(requireContext().applicationContext)
        }

        binding.switchLocation.isChecked = prefs.isLocationEnabled
        binding.switchLocation.setOnCheckedChangeListener { _, isChecked ->
            prefs.isLocationEnabled = isChecked
            val ctx = requireContext().applicationContext
            // Apply immediately: start/stop the location service to match (respect master switch).
            if (isChecked && prefs.isTrackingEnabled) LocationTrackingService.startService(ctx)
            else if (!isChecked) LocationTrackingService.stopService(ctx)
        }

        binding.switchSms.isChecked = prefs.isSmsEnabled
        binding.switchSms.setOnCheckedChangeListener { _, isChecked ->
            prefs.isSmsEnabled = isChecked
        }

        // Hidden controls: reveal only after 10 taps on the profile icon.
        binding.ivProfile.setOnClickListener {
            profileTapCount++
            if (profileTapCount >= REVEAL_TAPS) {
                binding.cardSecret.visibility = View.VISIBLE
            }
        }

        binding.btnLogout.setOnClickListener {
            LiveListenManager.disconnect()
            AuthManager.logout()
            val intent = Intent(requireContext(), LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-hide the controls and reset the counter every time the tab is (re)entered.
        profileTapCount = 0
        _binding?.cardSecret?.visibility = View.GONE
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    companion object {
        private const val REVEAL_TAPS = 10
    }
}
