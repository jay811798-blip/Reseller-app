package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.ResellerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResellerDao {
    @Query("SELECT * FROM resellers WHERE mobileNumber = :mobileNumber LIMIT 1")
    suspend fun findByMobileNumber(mobileNumber: String): ResellerEntity?

    @Query("SELECT * FROM resellers WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<ResellerEntity?>

    @Query("SELECT * FROM resellers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ResellerEntity?

    @Query("SELECT * FROM resellers ORDER BY createdAt DESC")
    fun observeAllResellers(): Flow<List<ResellerEntity>>

    @Query("SELECT COUNT(*) FROM resellers")
    fun observeResellerCount(): Flow<Int>

    @Query("UPDATE resellers SET commissionRate = :commissionRate WHERE id = :resellerId")
    suspend fun updateCommissionRate(resellerId: Long, commissionRate: Double): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReseller(reseller: ResellerEntity): Long
}
