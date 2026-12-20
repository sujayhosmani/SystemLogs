package com.systemlogs.tracker.ui.appointments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.Appointment
import com.systemlogs.tracker.data.model.StatusUpdateRequest
import com.systemlogs.tracker.databinding.FragmentAppointmentsBinding
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class AppointmentsFragment : Fragment() {

    private var _binding: FragmentAppointmentsBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: AppointmentAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAppointmentsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = AppointmentAdapter(
            onStatusChange = { appointment, newStatus -> updateStatus(appointment, newStatus) }
        )
        binding.recyclerAppointments.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerAppointments.adapter = adapter
        binding.swipeRefresh.setOnRefreshListener { loadAppointments() }

        binding.chipToday.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) loadAppointments()
        }
        binding.chipAll.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) loadAppointments(allDates = true)
        }

        loadAppointments()
    }

    private fun loadAppointments(allDates: Boolean = false) {
        val slug = AuthManager.getSelectedClinicSlug()
        if (slug.isBlank()) return

        binding.swipeRefresh.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                val from = if (allDates) null else "${today}T00:00:00Z"
                val to = if (allDates) null else "${today}T23:59:59Z"

                val response = ApiClient.appointmentApi().list(slug, from = from, to = to, take = 100)
                if (response.isSuccessful) {
                    val result = response.body()
                    adapter.submitList(result?.items ?: emptyList())
                    binding.tvEmpty.visibility = if (result?.items.isNullOrEmpty()) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun updateStatus(appointment: Appointment, newStatus: String) {
        val slug = AuthManager.getSelectedClinicSlug()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.appointmentApi().updateStatus(
                    slug, appointment.id, StatusUpdateRequest(newStatus)
                )
                if (response.isSuccessful) {
                    Toast.makeText(requireContext(), "Status updated", Toast.LENGTH_SHORT).show()
                    loadAppointments(allDates = binding.chipAll.isChecked)
                } else {
                    Toast.makeText(requireContext(), "Failed to update", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
