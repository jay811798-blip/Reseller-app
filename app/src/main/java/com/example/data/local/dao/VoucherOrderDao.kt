package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.VoucherOrderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VoucherOrderDao {
    @Query("SELECT * FROM voucher_orders WHERE resellerId = :resellerId ORDER BY createdAt DESC")
    fun observeOrdersForReseller(resellerId: Long): Flow<List<VoucherOrderEntity>>

    @Query("SELECT * FROM voucher_orders WHERE barangayId = :barangayId ORDER BY createdAt DESC")
    fun observeOrdersForBarangay(barangayId: Long): Flow<List<VoucherOrderEntity>>

    @Query("SELECT * FROM voucher_orders ORDER BY CASE WHEN status IN ('PENDING', 'PROCESSING') THEN 0 ELSE 1 END, createdAt DESC")
    fun observeAllOrders(): Flow<List<VoucherOrderEntity>>

    @Query("SELECT * FROM voucher_orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: Long): VoucherOrderEntity?

    @Query("SELECT COUNT(*) FROM voucher_orders")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: VoucherOrderEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(orders: List<VoucherOrderEntity>): List<Long>

    @Query(
        """
        UPDATE voucher_orders
        SET status = 'PROCESSING',
            mikrotikComment = :mikrotikComment,
            hotspotHeaderName = :hotspotHeaderName
        WHERE id = :orderId AND status IN ('PENDING', 'PROCESSING')
        """
    )
    suspend fun lockOrderForProcessing(
        orderId: Long,
        mikrotikComment: String,
        hotspotHeaderName: String
    ): Int

    @Query(
        """
        UPDATE voucher_orders
        SET generatedCodes = :generatedCodes,
            batchItemsJson = :batchItemsJson
        WHERE id = :orderId
        """
    )
    suspend fun updateOrderGenerationProgress(
        orderId: Long,
        generatedCodes: String,
        batchItemsJson: String
    ): Int

    @Query(
        """
        UPDATE voucher_orders
        SET status = 'PENDING',
            generatedCodes = :generatedCodes,
            batchItemsJson = :batchItemsJson
        WHERE id = :orderId AND status = 'PROCESSING'
        """
    )
    suspend fun releaseProcessingOrderToPending(
        orderId: Long,
        generatedCodes: String,
        batchItemsJson: String
    ): Int

    @Query(
        """
        UPDATE voucher_orders
        SET status = :newStatus,
            generatedCodes = :generatedCodes,
            batchItemsJson = :batchItemsJson,
            mikrotikComment = :mikrotikComment,
            hotspotHeaderName = :hotspotHeaderName,
            approvedAt = :approvedAt
        WHERE id = :orderId AND status IN ('PENDING', 'PROCESSING')
        """
    )
    suspend fun approveOrderIfPending(
        orderId: Long,
        newStatus: String,
        generatedCodes: String,
        batchItemsJson: String,
        mikrotikComment: String,
        hotspotHeaderName: String,
        approvedAt: Long
    ): Int

    @Query(
        """
        UPDATE voucher_orders
        SET status = :newStatus,
            rejectionReason = :reason,
            rejectedAt = :rejectedAt
        WHERE id = :orderId AND status = 'PENDING'
        """
    )
    suspend fun rejectOrderIfPending(
        orderId: Long,
        newStatus: String,
        reason: String?,
        rejectedAt: Long
    ): Int

    @Query("UPDATE voucher_orders SET redeemedCount = :redeemedCount WHERE id = :orderId")
    suspend fun updateRedeemedCount(orderId: Long, redeemedCount: Int): Int

    @Query("DELETE FROM voucher_orders WHERE resellerId = :resellerId AND status = 'PENDING'")
    suspend fun deletePendingOrdersForReseller(resellerId: Long): Int

    @Query(
        """
        UPDATE voucher_orders
        SET promoTitle = REPLACE(REPLACE(promoTitle, 'â‚±', '₱'), 'â,±', '₱'),
            batchItemsJson = REPLACE(REPLACE(batchItemsJson, 'â‚±', '₱'), 'â,±', '₱')
        WHERE promoTitle LIKE '%â‚±%'
           OR promoTitle LIKE '%â,±%'
           OR batchItemsJson LIKE '%â‚±%'
           OR batchItemsJson LIKE '%â,±%'
        """
    )
    suspend fun repairPromoMojibake(): Int

    @Query("SELECT * FROM voucher_orders ORDER BY createdAt DESC")
    suspend fun getAllOrders(): List<VoucherOrderEntity>

    @Query("SELECT * FROM voucher_orders WHERE resellerId = :resellerId ORDER BY createdAt DESC")
    suspend fun getOrdersForReseller(resellerId: Long): List<VoucherOrderEntity>

    @Query("SELECT * FROM voucher_orders WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): VoucherOrderEntity?

    @Update
    suspend fun updateOrder(order: VoucherOrderEntity): Int

    @Query("UPDATE voucher_orders SET remoteId = :remoteId, receiptImagePath = :receiptImagePath WHERE id = :orderId")
    suspend fun updateRemoteSync(orderId: Long, remoteId: String, receiptImagePath: String?): Int
}
