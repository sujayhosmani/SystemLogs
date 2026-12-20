package com.systemlogs.tracker.ui.patients

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SearchView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.Patient
import com.systemlogs.tracker.databinding.FragmentPatientsBinding
import kotlinx.coroutines.launch

class PatientsFragment : Fragment() {

    private var _binding: FragmentPatientsBinding? = null
    private val binding get() = _binding!!
    private val patients = mutableListOf<Patient>()
    private lateinit var adapter: PatientAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPatientsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        adapter = PatientAdapter(patients) { patient ->
            val intent = Intent(requireContext(), PatientDetailActivity::class.java)
            intent.putExtra("patientId", patient.id)
            startActivity(intent)
        }
        binding.recyclerPatients.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerPatients.adapter = adapter

        binding.searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                loadPatients(query)
                return true
            }
            override fun onQueryTextChange(newText: String?): Boolean {
                if (newText.isNullOrEmpty()) loadPatients(null)
                return true
            }
        })

        binding.swipeRefresh.setOnRefreshListener { loadPatients(null) }
        loadPatients(null)
    }

    private fun loadPatients(search: String?) {
        val slug = AuthManager.getSelectedClinicSlug()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.patientApi().list(slug, search = search, pageSize = 50)
                if (response.isSuccessful) {
                    val result = response.body()
                    patients.clear()
                    patients.addAll(result?.items ?: emptyList())
                    adapter.notifyDataSetChanged()
                    binding.tvEmpty.visibility = if (patients.isEmpty()) View.VISIBLE else View.GONE
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
