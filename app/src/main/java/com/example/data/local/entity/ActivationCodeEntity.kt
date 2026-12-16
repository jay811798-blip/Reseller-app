package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "activation_codes",
    indices = [Index(value = ["code"], unique = true)]
)
data class ActivationCodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val isUsed: Boolean = false,
    val presetCommissionRate: Double = 0.0,
    val barangayId: Long? = null,
    val originBarangay: String = "",
    val createdBy: String = "Admin",
    val createdAt: Long = System.currentTimeMillis(),
    val usedByResellerId: Long? = null,
    val usedByResellerName: String? = null,
    val usedByMobileNumber: String? = null,
    val usedAt: Long? = null
)
