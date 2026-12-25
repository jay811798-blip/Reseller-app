package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.VoucherCodeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoucherCodeDao {
    @Query("SELECT * FROM voucher_codes ORDER BY COALESCE(used_at, createdAt) DESC, id DESC")
    fun observeAllCodes(): Flow<List<VoucherCodeEntity>>

    @Query("SELECT * FROM voucher_codes WHERE resellerId = :resellerId ORDER BY COALESCE(used_at, createdAt) DESC, id DESC")
    fun observeCodesForReseller(resellerId: Long): Flow<List<VoucherCodeEntity>>

    @Query("SELECT * FROM voucher_codes WHERE barangayId = :barangayId ORDER BY COALESCE(used_at, createdAt) DESC, id DESC")
    fun observeCodesForBarangay(barangayId: Long): Flow<List<VoucherCodeEntity>>

    @Query("SELECT * FROM voucher_codes WHERE status = 'UNSOLD'")
    suspend fun getAllUnsoldCodes(): List<VoucherCodeEntity>

    @Query("SELECT * FROM voucher_codes WHERE status = 'UNSOLD' AND barangayId = :barangayId")
    suspend fun getUnsoldCodesForBarangay(barangayId: Long): List<VoucherCodeEntity>

    @Query("SELECT * FROM voucher_codes WHERE status = 'UNSOLD' AND barangayId IS NULL AND LOWER(TRIM(originBarangay)) = LOWER(TRIM(:originBarangay))")
    suspend fun getUnlinkedUnsoldCodesByOrigin(originBarangay: String): List<VoucherCodeEntity>

    @Query("SELECT * FROM voucher_codes WHERE orderId = :orderId")
    suspend fun getCodesForOrder(orderId: Long): List<VoucherCodeEntity>

    @Query(
        """
        SELECT * FROM voucher_codes
        WHERE status = 'SOLD_USED'
          AND used_at IS NOT NULL
          AND used_at <= :cutoffMillis
        """
    )
    suspend fun getExpiredSoldCodes(cutoffMillis: Long): List<VoucherCodeEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(codes: List<VoucherCodeEntity>): List<Long>

    @Query(
        """
        UPDATE voucher_codes
        SET status = :status,
            uptimeSeconds = :uptimeSeconds,
            uptimeRaw = :uptimeRaw,
            usageReason = :usageReason,
            used_at = COALESCE(used_at, :usedAt)
        WHERE id = :id
        """
    )
    suspend fun markCodeSoldUsed(
        id: Long,
        status: String,
        uptimeSeconds: Long,
        uptimeRaw: String,
        usageReason: String,
        usedAt: Long
    ): Int

    @Query(
        """
        UPDATE voucher_codes
        SET uptimeSeconds = :uptimeSeconds,
            uptimeRaw = :uptimeRaw
        WHERE id = :id AND status = 'UNSOLD'
        """
    )
    suspend fun updateUnsoldUptime(
        id: Long,
        uptimeSeconds: Long,
        uptimeRaw: String
    ): Int

    @Query(
        """
        UPDATE voucher_codes
        SET barangayId = :barangayId
        WHERE orderId = :orderId AND barangayId IS NULL
        """
    )
    suspend fun linkOrderCodesToBarangay(orderId: Long, barangayId: Long): Int

    @Query("SELECT COUNT(*) FROM voucher_codes WHERE orderId = :orderId AND status = 'SOLD_USED'")
    suspend fun countSoldUsedForOrder(orderId: Long): Int

    @Query("SELECT COUNT(*) FROM voucher_codes WHERE orderId = :orderId AND status = 'UNSOLD'")
    suspend fun countUnsoldForOrder(orderId: Long): Int

    @Query(
        """
        DELETE FROM voucher_codes
        WHERE status = 'SOLD_USED'
          AND used_at IS NOT NULL
          AND used_at <= :cutoffMillis
        """
    )
    suspend fun purgeExpiredSoldCodes(cutoffMillis: Long): Int
}
