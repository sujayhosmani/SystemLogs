package com.systemlogs.tracker.ui.billing

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.systemlogs.tracker.auth.AuthManager
import com.systemlogs.tracker.data.api.ApiClient
import com.systemlogs.tracker.data.model.InvoiceDetail
import com.systemlogs.tracker.data.model.PaymentCreateRequest
import com.systemlogs.tracker.databinding.ActivityInvoiceDetailBinding
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class InvoiceDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityInvoiceDetailBinding
    private val fmt = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
    private var invoice: InvoiceDetail? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityInvoiceDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnAddPayment.setOnClickListener { showPaymentDialog() }
        binding.btnShare.setOnClickListener { shareInvoice() }

        loadInvoice()
    }

    private fun loadInvoice() {
        val invoiceId = intent.getStringExtra("invoiceId") ?: return
        val slug = AuthManager.getSelectedClinicSlug()

        lifecycleScope.launch {
            try {
                val response = ApiClient.invoiceApi().get(slug, invoiceId)
                if (response.isSuccessful) {
                    response.body()?.let { bindInvoice(it) }
                }
            } catch (e: Exception) {
                Toast.makeText(this@InvoiceDetailActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun bindInvoice(data: InvoiceDetail) {
        invoice = data
        binding.tvInvoiceNumber.text = data.invoiceNumber
        binding.tvPatientName.text = data.patientName
        binding.tvDoctorName.text = data.doctorName
        binding.tvDate.text = data.issueDate
        binding.tvStatus.text = data.status

        binding.tvSubTotal.text = fmt.format(data.subTotal)
        binding.tvDiscount.text = "-${fmt.format(data.discountAmount)}"
        binding.tvTax.text = fmt.format(data.taxAmount)
        binding.tvGrandTotal.text = fmt.format(data.grandTotal)
        binding.tvTotalPaid.text = fmt.format(data.totalPaid)
        binding.tvBalanceDue.text = fmt.format(data.balanceDue)

        // Items
        val itemsText = data.items.joinToString("\n") { item ->
            "${item.treatmentName} x${item.quantity} = ${fmt.format(item.total)}"
        }
        binding.tvItems.text = itemsText.ifBlank { "No items" }

        // Payments
        val paymentsText = data.payments.joinToString("\n") { p ->
            "${fmt.format(p.amount)} via ${p.method}"
        }
        binding.tvPayments.text = paymentsText.ifBlank { "No payments yet" }

        binding.btnAddPayment.visibility = if (data.balanceDue > 0) View.VISIBLE else View.GONE
    }

    private fun showPaymentDialog() {
        val inv = invoice ?: return
        val dialogView = layoutInflater.inflate(
            com.systemlogs.tracker.R.layout.dialog_add_payment, null
        )
        val editAmount = dialogView.findViewById<com.google.android.material.textfield.TextInputEditText>(
            com.systemlogs.tracker.R.id.editPaymentAmount
        )
        val spinnerMethod = dialogView.findViewById<android.widget.Spinner>(
            com.systemlogs.tracker.R.id.spinnerPaymentMethod
        )

        editAmount.setText(inv.balanceDue.toString())
        val methods = listOf("Cash", "Card", "UPI", "BankTransfer", "Cheque")
        spinnerMethod.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, methods)

        AlertDialog.Builder(this)
            .setTitle("Add Payment")
            .setView(dialogView)
            .setPositiveButton("Save") { _, _ ->
                val amount = editAmount.text.toString().toDoubleOrNull() ?: return@setPositiveButton
                val method = spinnerMethod.selectedItem.toString()
                addPayment(amount, method)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addPayment(amount: Double, method: String) {
        val inv = invoice ?: return
        val slug = AuthManager.getSelectedClinicSlug()

        lifecycleScope.launch {
            try {
                val response = ApiClient.invoiceApi().addPayment(
                    slug, inv.id, PaymentCreateRequest(amount, method, null)
                )
                if (response.isSuccessful) {
                    Toast.makeText(this@InvoiceDetailActivity, "Payment recorded", Toast.LENGTH_SHORT).show()
                    loadInvoice()
                } else {
                    Toast.makeText(this@InvoiceDetailActivity, "Failed: ${response.code()}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@InvoiceDetailActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun shareInvoice() {
        val inv = invoice ?: return
        val baseUrl = AuthManager.getApiBaseUrl()
        val shareUrl = if (inv.shareToken != null) {
            "$baseUrl/invoice/${inv.shareToken}"
        } else {
            "Invoice ${inv.invoiceNumber}: ${fmt.format(inv.grandTotal)}"
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Invoice from Mathru Dental\n${inv.invoiceNumber}\nAmount: ${fmt.format(inv.grandTotal)}\n$shareUrl")
        }
        startActivity(Intent.createChooser(intent, "Share Invoice"))
    }
}
