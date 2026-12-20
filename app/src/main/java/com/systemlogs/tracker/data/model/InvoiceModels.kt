package com.systemlogs.tracker.data.model

data class InvoiceListItem(
    val id: String,
    val invoiceNumber: String,
    val patientName: String,
    val doctorName: String,
    val subTotal: Double,
    val discountAmount: Double,
    val taxAmount: Double,
    val grandTotal: Double,
    val totalPaid: Double,
    val balanceDue: Double,
    val status: String,
    val issueDate: String
)

data class InvoiceDetail(
    val id: String,
    val invoiceNumber: String,
    val patientId: String,
    val patientName: String,
    val doctorId: String,
    val doctorName: String,
    val appointmentId: String?,
    val shareToken: String?,
    val status: String,
    val issueDate: String,
    val dueDate: String?,
    val notes: String?,
    val discountType: String,
    val discountValue: Double,
    val taxName: String?,
    val taxPercentage: Double,
    val subTotal: Double,
    val discountAmount: Double,
    val taxAmount: Double,
    val grandTotal: Double,
    val totalPaid: Double,
    val balanceDue: Double,
    val items: List<InvoiceItem>,
    val payments: List<Payment>
)

data class InvoiceItem(
    val id: String,
    val treatmentName: String,
    val materialName: String?,
    val description: String?,
    val doctorName: String?,
    val quantity: Int,
    val unitPrice: Double,
    val total: Double
)

data class Payment(
    val id: String,
    val amount: Double,
    val method: String,
    val paidAt: String,
    val note: String?
)

data class PaymentCreateRequest(
    val amount: Double,
    val method: String,
    val note: String?
)
