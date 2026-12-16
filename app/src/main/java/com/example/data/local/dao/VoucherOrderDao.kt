package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.VoucherOrderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoucherOrderDao {
    @Query("SELECT * FROM voucher_orders WHERE resellerId = :resellerId ORDER BY createdAt DESC")
    fun observeOrdersForReseller(resellerId: Long): Flow<List<VoucherOrderEntity>>

    @Query("SELECT * FROM voucher_orders ORDER BY CASE WHEN status = 'PENDING' THEN 0 ELSE 1 END, createdAt DESC")
    fun observeAllOrders(): Flow<List<VoucherOrderEntity>>

    @Query("SELECT * FROM voucher_orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: Long): VoucherOrderEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: VoucherOrderEntity): Long

    @Query(
        """
        UPDATE voucher_orders
        SET status = :newStatus,
            generatedCodes = :generatedCodes,
            mikrotikComment = :mikrotikComment,
            hotspotHeaderName = :hotspotHeaderName,
            approvedAt = :approvedAt
        WHERE id = :orderId AND status = 'PENDING'
        """
    )
    suspend fun approveOrderIfPending(
        orderId: Long,
        newStatus: String,
        generatedCodes: String,
        mikrotikComment: String,
        hotspotHeaderName: String,
        approvedAt: Long
    ): Int
}
