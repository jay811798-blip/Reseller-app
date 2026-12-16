package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "barangays")
data class BarangayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val originLabel: String,
    val remoteHostPort: String,
    val apiMode: String = API_MODE_ROUTEROS_8728,
    val apiUsername: String = DEFAULT_USERNAME,
    val apiPassword: String = "",
    val hotspotServer: String = DEFAULT_HOTSPOT_SERVER,
    val hotspotHeaderName: String = DEFAULT_HEADER_NAME,
    val voucherCodeLength: Int = DEFAULT_CODE_LENGTH,
    val voucherCodeCharset: String = AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC,
    val connectionStatus: String = STATUS_UNTESTED,
    val lastConnectionMessage: String = "",
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val API_MODE_ROUTEROS_8728 = "ROUTEROS_8728"
        const val API_MODE_REST = "REST_API"

        const val STATUS_ONLINE = "ONLINE"
        const val STATUS_OFFLINE = "OFFLINE"
        const val STATUS_UNTESTED = "UNTESTED"

        const val DEFAULT_USERNAME = "voucher_hex"
        const val DEFAULT_HOTSPOT_SERVER = "all"
        const val DEFAULT_HEADER_NAME = "R_WIFI"
        const val DEFAULT_CODE_LENGTH = 6
    }
}
