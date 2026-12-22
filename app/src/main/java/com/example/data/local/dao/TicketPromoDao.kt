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

    @Query("SELECT * FROM ticket_promos ORDER BY price ASC, createdAt ASC")
    suspend fun getAllPromos(): List<TicketPromoEntity>

    @Query("SELECT * FROM ticket_promos WHERE isActive = 1 AND barangayId IS NULL ORDER BY price ASC, createdAt ASC")
    fun observeActivePromos(): Flow<List<TicketPromoEntity>>

    @Query("SELECT * FROM ticket_promos WHERE barangayId = :barangayId ORDER BY price ASC, createdAt ASC")
    fun observePromosForBarangay(barangayId: Long): Flow<List<TicketPromoEntity>>

    @Query("SELECT * FROM ticket_promos WHERE isActive = 1 AND barangayId = :barangayId ORDER BY price ASC, createdAt ASC")
    fun observeActivePromosForBarangay(barangayId: Long): Flow<List<TicketPromoEntity>>

    @Query("SELECT * FROM ticket_promos WHERE barangayId = :barangayId ORDER BY price ASC, createdAt ASC")
    suspend fun getPromosForBarangay(barangayId: Long): List<TicketPromoEntity>

    @Query("SELECT * FROM ticket_promos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TicketPromoEntity?

    @Query("SELECT COUNT(*) FROM ticket_promos")
    suspend fun getCount(): Int

    @Query("SELECT COUNT(*) FROM ticket_promos WHERE barangayId IS NULL")
    suspend fun getGlobalFallbackCount(): Int

    @Query("SELECT COUNT(*) FROM ticket_promos WHERE barangayId = :barangayId")
    suspend fun getCountForBarangay(barangayId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPromo(promo: TicketPromoEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(promos: List<TicketPromoEntity>)

    @Update
    suspend fun updatePromo(promo: TicketPromoEntity)

    @Query("DELETE FROM ticket_promos WHERE id = :id")
    suspend fun deletePromoById(id: Long)

    @Query("DELETE FROM ticket_promos WHERE barangayId = :barangayId")
    suspend fun deletePromosForBarangay(barangayId: Long)

    @Query(
        """
        UPDATE ticket_promos
        SET title = REPLACE(REPLACE(title, 'â‚±', '₱'), 'â,±', '₱')
        WHERE title LIKE '%â‚±%' OR title LIKE '%â,±%'
        """
    )
    suspend fun repairPromoMojibake(): Int
}
