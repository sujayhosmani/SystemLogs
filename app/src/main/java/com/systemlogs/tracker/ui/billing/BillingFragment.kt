package com.systemlogs.tracker.ui.billing

import android.content.Intent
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
import com.systemlogs.tracker.data.model.InvoiceListItem
import com.systemlogs.tracker.databinding.FragmentBillingBinding
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class BillingFragment : Fragment() {

    private var _binding: FragmentBillingBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: InvoiceAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentBillingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = InvoiceAdapter { invoice -> openInvoiceDetail(invoice) }
        binding.recyclerInvoices.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerInvoices.adapter = adapter
        binding.swipeRefresh.setOnRefreshListener { loadInvoices() }
        loadInvoices()
    }

    private fun loadInvoices() {
        val slug = AuthManager.getSelectedClinicSlug()
        if (slug.isBlank()) return

        binding.swipeRefresh.isRefreshing = true
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = ApiClient.invoiceApi().list(slug, take = 50)
                if (response.isSuccessful) {
                    val result = response.body()
                    val items = result?.items ?: emptyList()
                    adapter.submitList(items)
                    binding.tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
                    updateSummary(items)
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun updateSummary(invoices: List<InvoiceListItem>) {
        val fmt = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        val totalRevenue = invoices.sumOf { it.grandTotal }
        val totalPaid = invoices.sumOf { it.totalPaid }
        val totalDue = invoices.sumOf { it.balanceDue }

        binding.tvTotalRevenue.text = fmt.format(totalRevenue)
        binding.tvTotalPaid.text = fmt.format(totalPaid)
        binding.tvTotalDue.text = fmt.format(totalDue)
    }

    private fun openInvoiceDetail(invoice: InvoiceListItem) {
        val intent = Intent(requireContext(), InvoiceDetailActivity::class.java).apply {
            putExtra("invoiceId", invoice.id)
        }
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) loadInvoices()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
