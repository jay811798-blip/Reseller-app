package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ticket_promos")
data class TicketPromoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barangayId: Long? = null,
    val title: String,
    val price: Double,
    val mikrotikProfile: String,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
