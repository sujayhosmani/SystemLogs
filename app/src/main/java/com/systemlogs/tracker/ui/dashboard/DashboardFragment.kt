package com.systemlogs.tracker.ui.dashboard

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.ClinicDashboardSummary
import com.systemlogs.tracker.databinding.FragmentDashboardBinding
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class DashboardFragment : Fragment() {

    private var _binding: FragmentDashboardBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.tvClinicName.text = AuthManager.getSelectedClinicName()
        binding.tvGreeting.text = "Hello, ${AuthManager.getDisplayName().ifBlank { "Doctor" }}"
        binding.swipeRefresh.setOnRefreshListener { loadDashboard() }
        loadDashboard()
    }

    private fun loadDashboard() {
        val slug = AuthManager.getSelectedClinicSlug()
        if (slug.isBlank()) {
            binding.swipeRefresh.isRefreshing = false
            return
        }

        binding.swipeRefresh.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.dashboardApi().getSummary(slug)
                if (response.isSuccessful) {
                    response.body()?.let { bindData(it) }
                } else {
                    Toast.makeText(requireContext(), "Failed to load dashboard", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun bindData(data: ClinicDashboardSummary) {
        val fmt = NumberFormat.getCurrencyInstance(Locale("en", "IN"))

        binding.tvTodayAppointments.text = "${data.todayAppointments}"
        binding.tvTodayCompleted.text = "${data.todayCompleted}"
        binding.tvTodayPending.text = "${data.todayPending}"
        binding.tvTodayNoShows.text = "${data.todayNoShows}"

        binding.tvTodayRevenue.text = fmt.format(data.todayRevenue)
        binding.tvTotalRevenue.text = fmt.format(data.totalRevenue?.current ?: 0.0)
        binding.tvOutstanding.text = fmt.format(data.outstandingBalance)

        binding.tvTotalPatients.text = "${data.totalPatients}"
        binding.tvNewPatientsToday.text = "${data.todayNewPatients}"
        binding.tvTotalAppointments.text = "${data.totalAppointments}"

        val revenueChange = data.totalRevenue?.changePercent ?: 0.0
        binding.tvRevenueChange.text = "${if (revenueChange >= 0) "+" else ""}${"%.1f".format(revenueChange)}%"

        val apptChange = data.appointmentsThisMonth?.changePercent ?: 0.0
        binding.tvAppointmentChange.text = "${if (apptChange >= 0) "+" else ""}${"%.1f".format(apptChange)}%"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
