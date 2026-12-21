package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.BarangayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BarangayDao {
    @Query("SELECT * FROM barangays ORDER BY name ASC")
    fun observeAllBarangays(): Flow<List<BarangayEntity>>

    @Query("SELECT * FROM barangays WHERE id = :id LIMIT 1")
    fun observeBarangayById(id: Long): Flow<BarangayEntity?>

    @Query("SELECT * FROM barangays WHERE id = :id LIMIT 1")
    suspend fun getBarangayById(id: Long): BarangayEntity?

    @Query("SELECT * FROM barangays ORDER BY name ASC")
    suspend fun getAllBarangays(): List<BarangayEntity>

    @Query("SELECT * FROM barangays WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findByName(name: String): BarangayEntity?

    @Query("SELECT COUNT(*) FROM barangays")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBarangay(barangay: BarangayEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(barangays: List<BarangayEntity>): List<Long>

    @Update
    suspend fun updateBarangay(barangay: BarangayEntity): Int

    @Query(
        """
        UPDATE barangays
        SET connectionStatus = :status,
            lastConnectionMessage = :message,
            lastTestedAt = :testedAt
        WHERE id = :barangayId
        """
    )
    suspend fun updateConnectionStatus(
        barangayId: Long,
        status: String,
        message: String,
        testedAt: Long
    ): Int

    @Query("DELETE FROM barangays WHERE id = :barangayId")
    suspend fun deleteBarangayById(barangayId: Long): Int
}
