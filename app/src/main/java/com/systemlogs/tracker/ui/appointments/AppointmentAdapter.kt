package com.systemlogs.tracker.ui.appointments

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.PopupMenu
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.systemlogs.tracker.R
import com.systemlogs.tracker.data.model.Appointment
import com.systemlogs.tracker.data.model.AppointmentStatus
import com.systemlogs.tracker.databinding.ItemAppointmentBinding
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

class AppointmentAdapter(
    private val onStatusChange: (Appointment, String) -> Unit
) : ListAdapter<Appointment, AppointmentAdapter.ViewHolder>(DiffCallback) {

    private val timeFormatter = DateTimeFormatter.ofPattern("hh:mm a")
    private val dateFormatter = DateTimeFormatter.ofPattern("dd MMM")

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAppointmentBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemAppointmentBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(appointment: Appointment) {
            binding.tvPatientName.text = appointment.patientName
            binding.tvDoctorName.text = appointment.doctorName
            binding.tvTreatment.text = appointment.treatmentType ?: "General"

            try {
                val start = OffsetDateTime.parse(appointment.startTime)
                val end = OffsetDateTime.parse(appointment.endTime)
                binding.tvTime.text = "${start.format(timeFormatter)} - ${end.format(timeFormatter)}"
                binding.tvDate.text = start.format(dateFormatter)
            } catch (_: Exception) {
                binding.tvTime.text = "--"
                binding.tvDate.text = ""
            }

            binding.chipStatus.text = appointment.status
            binding.chipStatus.setChipBackgroundColorResource(statusColor(appointment.status))

            binding.chipStatus.setOnClickListener { view ->
                val popup = PopupMenu(view.context, view)
                AppointmentStatus.ALL.forEach { status ->
                    popup.menu.add(status)
                }
                popup.setOnMenuItemClickListener { item ->
                    onStatusChange(appointment, item.title.toString())
                    true
                }
                popup.show()
            }
        }

        private fun statusColor(status: String): Int {
            return when (status) {
                "Completed" -> R.color.synced
                "Cancelled", "NoShow" -> R.color.tracking_inactive
                "InProgress", "CheckedIn" -> R.color.primary
                "Confirmed" -> R.color.accent
                else -> R.color.unsynced
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Appointment>() {
        override fun areItemsTheSame(a: Appointment, b: Appointment) = a.id == b.id
        override fun areContentsTheSame(a: Appointment, b: Appointment) = a == b
    }
}
