package com.example.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "voucher_codes",
    indices = [
        Index(value = ["orderId", "code"], unique = true),
        Index(value = ["status", "used_at"]),
        Index(value = ["barangayId", "status"]),
        Index(value = ["resellerId", "status"])
    ]
)
data class VoucherCodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val resellerId: Long,
    val resellerMobileNumber: String = "",
    val barangayId: Long? = null,
    val originBarangay: String = "",
    val code: String,
    val unitPrice: Double = 0.0,
    val promoTitle: String = "",
    val mikrotikProfile: String = "",
    val hotspotHeaderName: String = AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER,
    val mikrotikComment: String = "",
    val uptimeSeconds: Long = 0L,
    val uptimeRaw: String = "0s",
    val status: String = STATUS_UNSOLD,
    val usageReason: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "used_at") val usedAt: Long? = null
) {
    fun daysRemainingBeforePurge(nowMillis: Long = System.currentTimeMillis()): Int? {
        if (status != STATUS_SOLD_USED) return null
        val used = usedAt ?: return null
        val remainingMs = (used + RETENTION_MILLIS) - nowMillis
        if (remainingMs <= 0L) return 0
        return ((remainingMs + DAY_MILLIS - 1L) / DAY_MILLIS).toInt()
    }

    companion object {
        const val STATUS_UNSOLD = "UNSOLD"
        const val STATUS_SOLD_USED = "SOLD_USED"

        const val REASON_UPTIME = "USED_UPTIME"
        const val REASON_EXPIRED_REMOVED = "EXPIRED_OR_REMOVED"

        const val DAY_MILLIS = 24L * 60L * 60L * 1000L
        const val RETENTION_DAYS = 60L
        const val RETENTION_MILLIS = RETENTION_DAYS * DAY_MILLIS
    }
}
