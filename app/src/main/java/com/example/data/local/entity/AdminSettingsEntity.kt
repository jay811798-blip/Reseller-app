package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "admin_settings")
data class AdminSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val gcashAccountName: String = "",
    val gcashNumber: String = "",
    val gcashQrImagePath: String? = null,
    val defaultPromosSeeded: Boolean = false,
    val sampleBarangaysSeeded: Boolean = false,
    val mikrotikIp: String = DEFAULT_MIKROTIK_IP,
    val mikrotikUsername: String = DEFAULT_MIKROTIK_USERNAME,
    val mikrotikPassword: String = "",
    val hotspotHeaderName: String = DEFAULT_HOTSPOT_HEADER,
    val hotspotServer: String = DEFAULT_HOTSPOT_SERVER,
    val voucherCodeLength: Int = DEFAULT_CODE_LENGTH,
    val voucherCodeCharset: String = CHARSET_UPPER_ALPHANUMERIC,
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val DEFAULT_MIKROTIK_IP = "192.168.88.1"
        const val DEFAULT_MIKROTIK_USERNAME = "admin"
        const val DEFAULT_HOTSPOT_HEADER = "SanRamon"
        const val DEFAULT_HOTSPOT_SERVER = "all"
        const val DEFAULT_CODE_LENGTH = 6

        const val CHARSET_UPPER_ALPHANUMERIC = "UPPER_ALPHANUMERIC"
        const val CHARSET_UPPER_ALPHA = "UPPER_ALPHA"
        const val CHARSET_NUMERIC = "NUMERIC"
        const val CHARSET_LOWER_ALPHANUMERIC = "LOWER_ALPHANUMERIC"
    }
}
