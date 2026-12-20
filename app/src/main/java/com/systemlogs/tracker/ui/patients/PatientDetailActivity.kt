package com.systemlogs.tracker.ui.patients

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.Patient
import com.systemlogs.tracker.databinding.ActivityPatientDetailBinding
import kotlinx.coroutines.launch

class PatientDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPatientDetailBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPatientDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        val patientId = intent.getStringExtra("patientId") ?: return
        loadPatient(patientId)
    }

    private fun loadPatient(id: String) {
        val slug = AuthManager.getSelectedClinicSlug()
        lifecycleScope.launch {
            try {
                val response = ApiClient.patientApi().get(slug, id)
                if (response.isSuccessful) {
                    response.body()?.let { bindPatient(it) }
                }
            } catch (e: Exception) {
                Toast.makeText(this@PatientDetailActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun bindPatient(p: Patient) {
        val initials = p.fullName.split(" ").take(2).joinToString("") { it.firstOrNull()?.uppercase() ?: "" }
        binding.tvInitials.text = initials
        binding.tvName.text = p.fullName
        binding.tvGender.text = p.gender ?: "—"

        binding.tvPhone.text = p.phone ?: "—"
        binding.tvEmail.text = p.email ?: "—"
        binding.tvDob.text = p.dateOfBirth ?: "—"
        binding.tvBloodGroup.text = p.bloodGroup ?: "—"
        binding.tvAddress.text = p.addressLine ?: "—"
        binding.tvAllergies.text = p.allergies ?: "None"

        binding.contentLayout.visibility = View.VISIBLE
    }
}
