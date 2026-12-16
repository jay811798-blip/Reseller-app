package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

data class OrderLineItem(
    val promoId: Long,
    val promoTitle: String,
    val promoDuration: String,
    val mikrotikProfile: String,
    val unitPrice: Double,
    val quantity: Int,
    val lineTotal: Double,
    val discountAmount: Double,
    val netAmountToPay: Double,
    val generatedCodes: List<String> = emptyList(),
    val redeemedCount: Int = 0
)

data class VoucherStubEntry(
    val code: String,
    val unitPrice: Double,
    val promoTitle: String,
    val mikrotikProfile: String
)

@Entity(tableName = "voucher_orders")
data class VoucherOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val resellerId: Long,
    val resellerName: String,
    val resellerMobileNumber: String,
    val barangayId: Long? = null,
    val originBarangay: String = "",
    val promoId: Long,
    val promoTitle: String,
    val mikrotikProfile: String,
    val unitPrice: Double,
    val quantity: Int,
    val redeemedCount: Int = 0,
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
    val rejectionReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val approvedAt: Long? = null,
    val rejectedAt: Long? = null,
    val batchItemsJson: String = ""
) {
    fun codesList(): List<String> =
        generatedCodes.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    val safeRedeemedCount: Int
        get() = redeemedCount.coerceIn(0, quantity)

    val remainingCount: Int
        get() = (quantity - safeRedeemedCount).coerceAtLeast(0)

    fun lineItems(): List<OrderLineItem> {
        val parsed = decodeLineItems(batchItemsJson)
        if (parsed.isNotEmpty()) {
            return parsed
        }
        return listOf(
            OrderLineItem(
                promoId = promoId,
                promoTitle = promoTitle,
                promoDuration = extractDurationLabel(promoTitle),
                mikrotikProfile = mikrotikProfile,
                unitPrice = unitPrice,
                quantity = quantity,
                lineTotal = totalPrice,
                discountAmount = discountAmount,
                netAmountToPay = netAmountToPay,
                generatedCodes = codesList(),
                redeemedCount = safeRedeemedCount
            )
        )
    }

    fun isMultiItemBatch(): Boolean = lineItems().size > 1

    fun itemizedSummaryText(): String {
        val items = lineItems()
        val parts = items.joinToString(" + ") { item ->
            val priceText = if (item.unitPrice % 1.0 == 0.0) {
                "₱${item.unitPrice.toInt()}"
            } else {
                "₱${"%.2f".format(Locale.US, item.unitPrice)}"
            }
            val duration = item.promoDuration.ifBlank { extractDurationLabel(item.promoTitle) }
            "${item.quantity}x $priceText ($duration)"
        }
        return "$parts • Total: $quantity pcs"
    }

    fun stubEntries(): List<VoucherStubEntry> {
        val items = lineItems()
        val perItemEntries = items.flatMap { item ->
            item.generatedCodes.map { code ->
                VoucherStubEntry(
                    code = code,
                    unitPrice = item.unitPrice,
                    promoTitle = item.promoTitle,
                    mikrotikProfile = item.mikrotikProfile
                )
            }
        }
        if (perItemEntries.isNotEmpty()) {
            return perItemEntries
        }
        return codesList().map { code ->
            VoucherStubEntry(
                code = code,
                unitPrice = unitPrice,
                promoTitle = promoTitle,
                mikrotikProfile = mikrotikProfile
            )
        }
    }

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_REJECTED = "REJECTED"

        fun extractDurationLabel(formattedPromoTitle: String): String {
            val idx = formattedPromoTitle.indexOf(" - ")
            return if (idx >= 0 && idx + 3 < formattedPromoTitle.length) {
                formattedPromoTitle.substring(idx + 3).trim()
            } else {
                formattedPromoTitle.trim()
            }
        }

        fun encodeLineItems(items: List<OrderLineItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                val codesArray = JSONArray()
                item.generatedCodes.forEach { codesArray.put(it) }
                val obj = JSONObject().apply {
                    put("promoId", item.promoId)
                    put("promoTitle", item.promoTitle)
                    put("promoDuration", item.promoDuration)
                    put("mikrotikProfile", item.mikrotikProfile)
                    put("unitPrice", item.unitPrice)
                    put("quantity", item.quantity)
                    put("lineTotal", item.lineTotal)
                    put("discountAmount", item.discountAmount)
                    put("netAmountToPay", item.netAmountToPay)
                    put("redeemedCount", item.redeemedCount)
                    put("generatedCodes", codesArray)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeLineItems(json: String): List<OrderLineItem> {
            val trimmed = json.trim()
            if (trimmed.isEmpty()) return emptyList()
            return runCatching {
                val array = JSONArray(trimmed)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        val codesArr = obj.optJSONArray("generatedCodes")
                        val codes = buildList {
                            if (codesArr != null) {
                                for (j in 0 until codesArr.length()) {
                                    val c = codesArr.optString(j).trim()
                                    if (c.isNotEmpty()) add(c)
                                }
                            }
                        }
                        add(
                            OrderLineItem(
                                promoId = obj.optLong("promoId", 0L),
                                promoTitle = obj.optString("promoTitle", ""),
                                promoDuration = obj.optString("promoDuration", ""),
                                mikrotikProfile = obj.optString("mikrotikProfile", ""),
                                unitPrice = obj.optDouble("unitPrice", 0.0),
                                quantity = obj.optInt("quantity", 0),
                                lineTotal = obj.optDouble("lineTotal", 0.0),
                                discountAmount = obj.optDouble("discountAmount", 0.0),
                                netAmountToPay = obj.optDouble("netAmountToPay", 0.0),
                                generatedCodes = codes,
                                redeemedCount = obj.optInt("redeemedCount", 0)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
