package com.systemlogs.tracker.ui.patients

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.systemlogs.tracker.data.model.Patient
import com.systemlogs.tracker.databinding.ItemPatientBinding

class PatientAdapter(
    private val items: List<Patient>,
    private val onClick: (Patient) -> Unit
) : RecyclerView.Adapter<PatientAdapter.VH>() {

    inner class VH(val b: ItemPatientBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemPatientBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = items[position]
        holder.b.tvName.text = p.fullName
        holder.b.tvPhone.text = p.phone ?: ""
        holder.b.tvGender.text = p.gender ?: ""

        val initials = p.fullName.split(" ").take(2).joinToString("") { it.firstOrNull()?.uppercase() ?: "" }
        holder.b.tvInitials.text = initials

        holder.b.root.setOnClickListener { onClick(p) }
    }

    override fun getItemCount() = items.size
}
