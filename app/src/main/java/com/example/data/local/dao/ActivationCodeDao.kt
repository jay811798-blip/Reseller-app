package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.ActivationCodeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivationCodeDao {
    @Query("SELECT * FROM activation_codes ORDER BY isUsed ASC, createdAt DESC")
    fun observeAllCodes(): Flow<List<ActivationCodeEntity>>

    @Query("SELECT * FROM activation_codes WHERE barangayId = :barangayId ORDER BY isUsed ASC, createdAt DESC")
    fun observeCodesForBarangay(barangayId: Long): Flow<List<ActivationCodeEntity>>

    @Query("SELECT * FROM activation_codes WHERE code = :code LIMIT 1")
    suspend fun findByCode(code: String): ActivationCodeEntity?

    @Query("SELECT COUNT(*) FROM activation_codes")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(codes: List<ActivationCodeEntity>)

    @Query(
        """
        UPDATE activation_codes
        SET isUsed = 1,
            usedByResellerId = :resellerId,
            usedByResellerName = :resellerName,
            usedByMobileNumber = :mobileNumber,
            usedAt = :usedAt
        WHERE id = :codeId AND isUsed = 0
        """
    )
    suspend fun markAsUsedIfUnused(
        codeId: Long,
        resellerId: Long,
        resellerName: String,
        mobileNumber: String,
        usedAt: Long
    ): Int

    @Query("SELECT * FROM activation_codes ORDER BY isUsed ASC, createdAt DESC")
    suspend fun getAllCodes(): List<ActivationCodeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(codes: List<ActivationCodeEntity>)

    @Update
    suspend fun updateCode(code: ActivationCodeEntity): Int
}
