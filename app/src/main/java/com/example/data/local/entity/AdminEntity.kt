package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "admin_account")
data class AdminEntity(
    @PrimaryKey val id: Int = 1,
    val mobileNumber: String,
    val passwordHash: String,
    val isDefaultPassword: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)
