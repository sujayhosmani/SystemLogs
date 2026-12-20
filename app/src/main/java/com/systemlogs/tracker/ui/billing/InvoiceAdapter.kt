package com.systemlogs.tracker.ui.billing

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.systemlogs.tracker.R
import com.systemlogs.tracker.data.model.InvoiceListItem
import com.systemlogs.tracker.databinding.ItemInvoiceBinding
import java.text.NumberFormat
import java.util.Locale

class InvoiceAdapter(
    private val onClick: (InvoiceListItem) -> Unit
) : ListAdapter<InvoiceListItem, InvoiceAdapter.ViewHolder>(DiffCallback) {

    private val fmt = NumberFormat.getCurrencyInstance(Locale("en", "IN"))

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemInvoiceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemInvoiceBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(invoice: InvoiceListItem) {
            binding.tvInvoiceNumber.text = invoice.invoiceNumber
            binding.tvPatientName.text = invoice.patientName
            binding.tvAmount.text = fmt.format(invoice.grandTotal)
            binding.tvDate.text = invoice.issueDate
            binding.tvStatus.text = invoice.status

            val statusColor = when (invoice.status) {
                "Paid" -> R.color.synced
                "PartiallyPaid" -> R.color.unsynced
                "Overdue" -> R.color.tracking_inactive
                else -> R.color.text_secondary
            }
            binding.tvStatus.setTextColor(binding.root.context.getColor(statusColor))

            if (invoice.balanceDue > 0) {
                binding.tvBalance.text = "Due: ${fmt.format(invoice.balanceDue)}"
                binding.tvBalance.setTextColor(binding.root.context.getColor(R.color.unsynced))
            } else {
                binding.tvBalance.text = "Paid"
                binding.tvBalance.setTextColor(binding.root.context.getColor(R.color.synced))
            }

            binding.root.setOnClickListener { onClick(invoice) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<InvoiceListItem>() {
        override fun areItemsTheSame(a: InvoiceListItem, b: InvoiceListItem) = a.id == b.id
        override fun areContentsTheSame(a: InvoiceListItem, b: InvoiceListItem) = a == b
    }
}
