package com.systemlogs.tracker.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.systemlogs.tracker.R
import com.systemlogs.tracker.data.model.LocationEntry
import com.systemlogs.tracker.databinding.ItemLocationBinding
import java.text.SimpleDateFormat
import java.util.*

class LocationAdapter : ListAdapter<LocationEntry, LocationAdapter.ViewHolder>(DiffCallback) {

    private val dateFormat = SimpleDateFormat("HH:mm:ss dd/MM", Locale.getDefault())

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemLocationBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemLocationBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(entry: LocationEntry) {
            binding.tvCoordinates.text = "${"%.5f".format(entry.latitude)}, ${"%.5f".format(entry.longitude)}"
            binding.tvTimestamp.text = dateFormat.format(Date(entry.timestamp))
            binding.tvAccuracy.text = "${"%.1f".format(entry.accuracy)}m"
            binding.tvNetwork.text = entry.networkType
            binding.tvBattery.text = "${entry.batteryLevel}%"

            val syncColor = if (entry.isSynced) R.color.synced else R.color.unsynced
            binding.viewSyncIndicator.setBackgroundColor(
                ContextCompat.getColor(binding.root.context, syncColor)
            )
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<LocationEntry>() {
        override fun areItemsTheSame(a: LocationEntry, b: LocationEntry) = a.id == b.id
        override fun areContentsTheSame(a: LocationEntry, b: LocationEntry) = a == b
    }
}
