package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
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

    @Query("SELECT * FROM resellers ORDER BY fullName ASC")
    fun observeAllResellers(): Flow<List<ResellerEntity>>

    @Query("SELECT * FROM resellers WHERE barangayId = :barangayId ORDER BY fullName ASC")
    fun observeResellersForBarangay(barangayId: Long): Flow<List<ResellerEntity>>

    @Query("SELECT COUNT(*) FROM resellers")
    fun observeResellerCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM resellers")
    suspend fun getCount(): Int

    @Query("UPDATE resellers SET commissionRate = :commissionRate WHERE id = :resellerId")
    suspend fun updateCommissionRate(resellerId: Long, commissionRate: Double): Int

    @Query("UPDATE resellers SET barangayId = :barangayId, originBarangay = :originBarangay WHERE id = :resellerId")
    suspend fun updateBarangayAssignment(resellerId: Long, barangayId: Long, originBarangay: String): Int

    @Query(
        """
        UPDATE resellers
        SET fullName = :fullName,
            mobileNumber = :mobileNumber
        WHERE id = :resellerId
        """
    )
    suspend fun updateResellerInfo(
        resellerId: Long,
        fullName: String,
        mobileNumber: String
    ): Int

    @Query("UPDATE resellers SET passwordHash = :passwordHash WHERE id = :resellerId")
    suspend fun updatePasswordHash(resellerId: Long, passwordHash: String): Int

    @Query("DELETE FROM resellers WHERE id = :resellerId")
    suspend fun deleteResellerById(resellerId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReseller(reseller: ResellerEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(resellers: List<ResellerEntity>): List<Long>

    @Query("SELECT * FROM resellers ORDER BY fullName ASC")
    suspend fun getAllResellers(): List<ResellerEntity>

    @Update
    suspend fun updateReseller(reseller: ResellerEntity): Int
}
