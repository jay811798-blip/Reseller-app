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
    val batchItemsJson: String = "",
    val remoteId: String = "",
    val purgedCodesCount: Int = 0
) {
    fun codesList(): List<String> = runCatching {
        generatedCodes.split("\n").map { it.trim() }.filter(::isValidCode).distinct()
    }.getOrDefault(emptyList())

    val safeRedeemedCount: Int
        get() = redeemedCount.coerceIn(0, quantity.coerceAtLeast(0))

    val remainingCount: Int
        get() = (quantity.coerceAtLeast(0) - safeRedeemedCount).coerceAtLeast(0)

    fun isPendingOrProcessing(): Boolean =
        status == STATUS_PENDING || status == STATUS_PROCESSING

    fun generatedCount(): Int = runCatching {
        val parsed = decodeLineItems(batchItemsJson)
        if (parsed.isNotEmpty()) {
            parsed.sumOf { item ->
                item.generatedCodes.map { it.trim() }.filter { it.isNotEmpty() }.distinct().size
            }
        } else {
            codesList().distinct().size
        }
    }.getOrDefault(0)

    fun lineItems(): List<OrderLineItem> = runCatching {
        val parsed = decodeLineItems(batchItemsJson)
        if (parsed.isNotEmpty()) {
            return@runCatching parsed
        }
        val safeQty = quantity.coerceAtLeast(0)
        val safeTitle = normalizePesoText(promoTitle).ifBlank { "Ticket Promo" }
        listOf(
            OrderLineItem(
                promoId = promoId,
                promoTitle = safeTitle,
                promoDuration = extractDurationLabel(safeTitle),
                mikrotikProfile = mikrotikProfile.ifBlank { "default" },
                unitPrice = safeDouble(unitPrice),
                quantity = safeQty,
                lineTotal = safeDouble(totalPrice),
                discountAmount = safeDouble(discountAmount),
                netAmountToPay = safeDouble(netAmountToPay),
                generatedCodes = codesList(),
                redeemedCount = safeRedeemedCount
            )
        )
    }.getOrDefault(emptyList())

    fun isMultiItemBatch(): Boolean = lineItems().size > 1

    fun itemizedSummaryText(): String = runCatching {
        val items = lineItems()
        if (items.isEmpty()) return@runCatching "Total: ${quantity.coerceAtLeast(0)} pcs"
        val parts = items.joinToString(" + ") { item ->
            val price = safeDouble(item.unitPrice)
            val priceText = if (price % 1.0 == 0.0) {
                "₱${price.toInt()}"
            } else {
                "₱${"%.2f".format(Locale.US, price)}"
            }
            val duration = normalizePesoText(item.promoDuration.ifBlank { extractDurationLabel(item.promoTitle) })
            "${item.quantity.coerceAtLeast(0)}x $priceText ($duration)"
        }
        "$parts • Total: ${quantity.coerceAtLeast(0)} pcs"
    }.getOrDefault("${normalizePesoText(promoTitle).ifBlank { "Ticket Order" }} • Total: ${quantity.coerceAtLeast(0)} pcs")

    fun stubEntries(): List<VoucherStubEntry> = runCatching {
        val items = lineItems()
        val seen = mutableSetOf<String>()
        val perItemEntries = items.flatMap { item ->
            item.generatedCodes.mapNotNull { code ->
                val clean = code.trim()
                if (!isValidCode(clean) || !seen.add(clean)) null
                else VoucherStubEntry(
                    code = clean,
                    unitPrice = safeDouble(item.unitPrice),
                    promoTitle = normalizePesoText(item.promoTitle).ifBlank { normalizePesoText(promoTitle).ifBlank { "Ticket Promo" } },
                    mikrotikProfile = item.mikrotikProfile.ifBlank { mikrotikProfile.ifBlank { "default" } }
                )
            }
        }
        if (perItemEntries.isNotEmpty()) {
            return@runCatching perItemEntries
        }
        codesList().mapNotNull { code ->
            val clean = code.trim()
            if (!isValidCode(clean) || !seen.add(clean)) null
            else VoucherStubEntry(
                code = clean,
                unitPrice = safeDouble(unitPrice),
                promoTitle = normalizePesoText(promoTitle).ifBlank { "Ticket Promo" },
                mikrotikProfile = mikrotikProfile.ifBlank { "default" }
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_PROCESSING = "PROCESSING"
        const val STATUS_APPROVED = "APPROVED"
        const val STATUS_REJECTED = "REJECTED"

        private fun safeDouble(value: Double): Double =
            if (value.isNaN() || value.isInfinite() || value < 0.0) 0.0 else value

        fun normalizePesoText(raw: String): String =
            raw.replace("â‚±", "₱").replace("â,±", "₱")

        fun extractDurationLabel(formattedPromoTitle: String): String {
            val clean = normalizePesoText(formattedPromoTitle)
            val idx = clean.indexOf(" - ")
            return if (idx >= 0 && idx + 3 < clean.length) {
                clean.substring(idx + 3).trim()
            } else {
                clean.trim()
            }
        }

        private fun isValidCode(raw: String): Boolean {
            val clean = raw.trim()
            if (clean.isEmpty()) return false
            val lower = clean.lowercase(Locale.US)
            return lower != "undefined" && lower != "null" && lower != "nan"
        }

        fun encodeLineItems(items: List<OrderLineItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                val codesArray = JSONArray()
                item.generatedCodes.map { it.trim() }.filter(::isValidCode).distinct().forEach { codesArray.put(it) }
                val obj = JSONObject().apply {
                    put("promoId", item.promoId)
                    put("promoTitle", item.promoTitle)
                    put("promoDuration", item.promoDuration)
                    put("mikrotikProfile", item.mikrotikProfile)
                    put("unitPrice", safeDouble(item.unitPrice))
                    put("quantity", item.quantity.coerceAtLeast(0))
                    put("lineTotal", safeDouble(item.lineTotal))
                    put("discountAmount", safeDouble(item.discountAmount))
                    put("netAmountToPay", safeDouble(item.netAmountToPay))
                    put("redeemedCount", item.redeemedCount.coerceAtLeast(0))
                    put("generatedCodes", codesArray)
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun decodeLineItems(json: String?): List<OrderLineItem> {
            val trimmed = json?.trim().orEmpty()
            if (trimmed.isEmpty()) return emptyList()
            return runCatching {
                val array = JSONArray(trimmed)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val codesArr = obj.optJSONArray("generatedCodes")
                        val codes = buildList {
                            if (codesArr != null) {
                                for (j in 0 until codesArr.length()) {
                                    val c = codesArr.optString(j, "").trim()
                                    if (c.isNotEmpty()) add(c)
                                }
                            }
                        }
                        add(
                            OrderLineItem(
                                promoId = obj.optLong("promoId", 0L),
                                promoTitle = normalizePesoText(obj.optString("promoTitle", "")),
                                promoDuration = normalizePesoText(obj.optString("promoDuration", "")),
                                mikrotikProfile = obj.optString("mikrotikProfile", ""),
                                unitPrice = safeDouble(obj.optDouble("unitPrice", 0.0)),
                                quantity = obj.optInt("quantity", 0).coerceAtLeast(0),
                                lineTotal = safeDouble(obj.optDouble("lineTotal", 0.0)),
                                discountAmount = safeDouble(obj.optDouble("discountAmount", 0.0)),
                                netAmountToPay = safeDouble(obj.optDouble("netAmountToPay", 0.0)),
                                generatedCodes = codes,
                                redeemedCount = obj.optInt("redeemedCount", 0).coerceAtLeast(0)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
