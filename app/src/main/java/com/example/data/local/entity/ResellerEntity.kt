package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "resellers",
    indices = [Index(value = ["mobileNumber"], unique = true)]
)
data class ResellerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val mobileNumber: String,
    val passwordHash: String,
    val commissionRate: Double = 0.0,
    val barangayId: Long? = null,
    val originBarangay: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
