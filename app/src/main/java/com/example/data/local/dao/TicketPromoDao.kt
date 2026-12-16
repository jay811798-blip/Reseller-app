package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.TicketPromoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TicketPromoDao {
    @Query("SELECT * FROM ticket_promos ORDER BY price ASC, createdAt ASC")
    fun observeAllPromos(): Flow<List<TicketPromoEntity>>

    @Query("SELECT * FROM ticket_promos WHERE isActive = 1 ORDER BY price ASC, createdAt ASC")
    fun observeActivePromos(): Flow<List<TicketPromoEntity>>

    @Query("SELECT * FROM ticket_promos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TicketPromoEntity?

    @Query("SELECT COUNT(*) FROM ticket_promos")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPromo(promo: TicketPromoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(promos: List<TicketPromoEntity>)

    @Update
    suspend fun updatePromo(promo: TicketPromoEntity)

    @Query("DELETE FROM ticket_promos WHERE id = :id")
    suspend fun deletePromoById(id: Long)
}
