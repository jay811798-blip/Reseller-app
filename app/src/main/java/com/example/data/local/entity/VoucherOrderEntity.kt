package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "voucher_orders")
data class VoucherOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val resellerId: Long,
    val resellerName: String,
    val resellerMobileNumber: String,
    val promoId: Long,
    val promoTitle: String,
    val mikrotikProfile: String,
    val unitPrice: Double,
    val quantity: Int,
    val totalPrice: Double,
    val commissionPercent: Double,
    val discountAmount: Double,
    val netAmountToPay: Double,
    val gcashRefNumber: String,
    val receiptImagePath: String? = null,
    val status: String = STATUS_PENDING,
    val generatedCodes: String = "",
    val mikrotikComment: String = "",
    val hotspotHeaderName: String = AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER,
    val createdAt: Long = System.currentTimeMillis(),
    val approvedAt: Long? = null
) {
    fun codesList(): List<String> =
        generatedCodes.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_APPROVED = "APPROVED"
    }
}
