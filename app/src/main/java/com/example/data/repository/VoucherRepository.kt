package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.remote.MikrotikClient
import com.example.data.remote.MikrotikResult
import com.example.data.remote.MikrotikSystemInfo
import com.example.data.remote.OkHttpMikrotikClient
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class VoucherRepository(
    private val database: AppDatabase,
    private val mikrotikClient: MikrotikClient = OkHttpMikrotikClient()
) {
    private val adminSettingsDao = database.adminSettingsDao()
    private val ticketPromoDao = database.ticketPromoDao()
    private val resellerDao = database.resellerDao()
    private val voucherOrderDao = database.voucherOrderDao()
    private val seedMutex = Mutex()
    private val secureRandom = SecureRandom()

    val adminSettingsFlow: Flow<AdminSettingsEntity?> = adminSettingsDao.observeSettings()
    val allPromosFlow: Flow<List<TicketPromoEntity>> = ticketPromoDao.observeAllPromos()
    val activePromosFlow: Flow<List<TicketPromoEntity>> = ticketPromoDao.observeActivePromos()
    val allResellersFlow: Flow<List<ResellerEntity>> = resellerDao.observeAllResellers()
    val allOrdersFlow: Flow<List<VoucherOrderEntity>> = voucherOrderDao.observeAllOrders()

    fun observeOrdersForReseller(resellerId: Long): Flow<List<VoucherOrderEntity>> =
        voucherOrderDao.observeOrdersForReseller(resellerId)

    fun observeReseller(resellerId: Long): Flow<ResellerEntity?> =
        resellerDao.observeById(resellerId)

    suspend fun ensureDefaultsSeeded() {
        withContext(Dispatchers.IO) {
            seedMutex.withLock {
                val settings = adminSettingsDao.getSettings()
                if (settings == null) {
                    val hasExistingPromos = ticketPromoDao.getCount() > 0
                    if (!hasExistingPromos) {
                        ticketPromoDao.insertAll(defaultPromos())
                    }
                    adminSettingsDao.upsertSettings(
                        AdminSettingsEntity(
                            id = 1,
                            gcashAccountName = "",
                            gcashNumber = "",
                            gcashQrImagePath = null,
                            defaultPromosSeeded = true,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                } else if (!settings.defaultPromosSeeded) {
                    if (ticketPromoDao.getCount() == 0) {
                        ticketPromoDao.insertAll(defaultPromos())
                    }
                    adminSettingsDao.upsertSettings(
                        settings.copy(
                            defaultPromosSeeded = true,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    suspend fun saveGcashSettings(
        accountName: String,
        accountNumber: String,
        qrImagePath: String?
    ): AuthResult<AdminSettingsEntity> = withContext(Dispatchers.IO) {
        val trimmedName = accountName.trim()
        val trimmedNumber = accountNumber.trim()
        if (trimmedName.isEmpty()) {
            return@withContext AuthResult.Error("Please enter the GCash account name.")
        }
        if (!AuthRepository.isValidMobileNumber(trimmedNumber)) {
            return@withContext AuthResult.Error("Enter a valid GCash mobile number (7 to 15 digits).")
        }

        ensureDefaultsSeeded()
        val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
        val updated = existing.copy(
            id = 1,
            gcashAccountName = trimmedName,
            gcashNumber = trimmedNumber,
            gcashQrImagePath = qrImagePath ?: existing.gcashQrImagePath,
            defaultPromosSeeded = true,
            updatedAt = System.currentTimeMillis()
        )
        adminSettingsDao.upsertSettings(updated)
        AuthResult.Success(updated)
    }

    suspend fun saveGcashQrOnly(qrImagePath: String): AuthResult<AdminSettingsEntity> =
        withContext(Dispatchers.IO) {
            ensureDefaultsSeeded()
            val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
            val updated = existing.copy(
                id = 1,
                gcashQrImagePath = qrImagePath,
                defaultPromosSeeded = true,
                updatedAt = System.currentTimeMillis()
            )
            adminSettingsDao.upsertSettings(updated)
            AuthResult.Success(updated)
        }

    suspend fun saveMikrotikSettings(
        routerIp: String,
        username: String,
        password: String,
        hotspotHeaderName: String,
        hotspotServer: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ): AuthResult<AdminSettingsEntity> = withContext(Dispatchers.IO) {
        val trimmedIp = routerIp.trim()
        val trimmedUser = username.trim()
        val trimmedHeader = hotspotHeaderName.trim()
        val trimmedServer = hotspotServer.trim().ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_SERVER }

        if (OkHttpMikrotikClient.normalizeBaseUrl(trimmedIp) == null) {
            return@withContext AuthResult.Error("Enter a valid Router Local IP Address (e.g., 192.168.88.1).")
        }
        if (trimmedUser.isEmpty()) {
            return@withContext AuthResult.Error("Please enter the RouterOS API username.")
        }
        if (trimmedHeader.isEmpty()) {
            return@withContext AuthResult.Error("Please enter the Hotspot / Vendo Header Name.")
        }
        if (voucherCodeLength !in 4..12) {
            return@withContext AuthResult.Error("Voucher code length must be between 4 and 12 characters.")
        }

        ensureDefaultsSeeded()
        val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
        val updated = existing.copy(
            id = 1,
            mikrotikIp = trimmedIp,
            mikrotikUsername = trimmedUser,
            mikrotikPassword = password,
            hotspotHeaderName = trimmedHeader,
            hotspotServer = trimmedServer,
            voucherCodeLength = voucherCodeLength,
            voucherCodeCharset = voucherCodeCharset,
            defaultPromosSeeded = true,
            updatedAt = System.currentTimeMillis()
        )
        adminSettingsDao.upsertSettings(updated)
        AuthResult.Success(updated)
    }

    suspend fun testMikrotikConnection(
        routerIp: String,
        username: String,
        password: String
    ): AuthResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        when (val result = mikrotikClient.testConnection(routerIp, username, password)) {
            is MikrotikResult.Success -> AuthResult.Success(result.data)
            is MikrotikResult.Error -> AuthResult.Error(result.message)
        }
    }

    suspend fun savePromo(
        promoId: Long?,
        title: String,
        price: Double,
        mikrotikProfile: String,
        isActive: Boolean = true
    ): AuthResult<TicketPromoEntity> = withContext(Dispatchers.IO) {
        val trimmedTitle = title.trim()
        val trimmedProfile = mikrotikProfile.trim()
        if (trimmedTitle.isEmpty()) {
            return@withContext AuthResult.Error("Please enter a promo name (e.g., 3 Hours).")
        }
        if (price <= 0.0) {
            return@withContext AuthResult.Error("Ticket price must be greater than zero.")
        }
        if (trimmedProfile.isEmpty()) {
            return@withContext AuthResult.Error("Please enter the MikroTik hotspot profile name.")
        }

        val entity = TicketPromoEntity(
            id = promoId ?: 0L,
            title = trimmedTitle,
            price = roundCurrency(price),
            mikrotikProfile = trimmedProfile,
            isActive = isActive
        )
        val savedId = if (promoId == null || promoId == 0L) {
            ticketPromoDao.insertPromo(entity)
        } else {
            ticketPromoDao.updatePromo(entity)
            promoId
        }
        AuthResult.Success(entity.copy(id = savedId))
    }

    suspend fun deletePromo(promoId: Long): AuthResult<Unit> = withContext(Dispatchers.IO) {
        ticketPromoDao.deletePromoById(promoId)
        AuthResult.Success(Unit)
    }

    suspend fun updateResellerCommission(
        resellerId: Long,
        commissionRate: Double
    ): AuthResult<Unit> = withContext(Dispatchers.IO) {
        if (commissionRate < 0.0 || commissionRate > 100.0) {
            return@withContext AuthResult.Error("Commission rate must be between 0% and 100%.")
        }
        val updated = resellerDao.updateCommissionRate(resellerId, roundCurrency(commissionRate))
        if (updated == 0) {
            return@withContext AuthResult.Error("Reseller account not found.")
        }
        AuthResult.Success(Unit)
    }

    suspend fun submitOrder(
        resellerId: Long,
        promoId: Long,
        quantity: Int,
        gcashRefNumber: String,
        receiptImagePath: String?
    ): AuthResult<VoucherOrderEntity> = withContext(Dispatchers.IO) {
        val trimmedRef = gcashRefNumber.trim()
        if (quantity !in 1..500) {
            return@withContext AuthResult.Error("Quantity must be between 1 and 500.")
        }
        if (trimmedRef.length < 4) {
            return@withContext AuthResult.Error("Please enter a valid GCash Reference Number.")
        }

        ensureDefaultsSeeded()
        val headerName = adminSettingsDao.getSettings()?.hotspotHeaderName
            ?.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
            ?: AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER

        database.withTransaction {
            val reseller = resellerDao.getById(resellerId)
                ?: return@withTransaction AuthResult.Error("Reseller account not found.")
            val promo = ticketPromoDao.getById(promoId)
                ?: return@withTransaction AuthResult.Error("Selected ticket promo is no longer available.")
            if (!promo.isActive) {
                return@withTransaction AuthResult.Error("Selected ticket promo is currently inactive.")
            }

            val breakdown = calculatePricing(
                unitPrice = promo.price,
                quantity = quantity,
                commissionPercent = reseller.commissionRate
            )

            val order = VoucherOrderEntity(
                resellerId = reseller.id,
                resellerName = reseller.fullName,
                resellerMobileNumber = reseller.mobileNumber,
                promoId = promo.id,
                promoTitle = formatPromoLabel(promo.price, promo.title),
                mikrotikProfile = promo.mikrotikProfile,
                unitPrice = promo.price,
                quantity = quantity,
                totalPrice = breakdown.totalPrice,
                commissionPercent = reseller.commissionRate,
                discountAmount = breakdown.discountAmount,
                netAmountToPay = breakdown.netAmountToPay,
                gcashRefNumber = trimmedRef,
                receiptImagePath = receiptImagePath,
                status = VoucherOrderEntity.STATUS_PENDING,
                generatedCodes = "",
                mikrotikComment = "",
                hotspotHeaderName = headerName,
                createdAt = System.currentTimeMillis()
            )
            val id = voucherOrderDao.insertOrder(order)
            AuthResult.Success(order.copy(id = id))
        }
    }

    suspend fun approveOrderAndGenerateTickets(orderId: Long): AuthResult<VoucherOrderEntity> =
        withContext(Dispatchers.IO) {
            ensureDefaultsSeeded()
            val order = voucherOrderDao.getOrderById(orderId)
                ?: return@withContext AuthResult.Error("Order not found.")
            if (order.status != VoucherOrderEntity.STATUS_PENDING) {
                return@withContext AuthResult.Error("Order has already been approved.")
            }

            val settings = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
            if (settings.mikrotikIp.isBlank() || settings.mikrotikUsername.isBlank()) {
                return@withContext AuthResult.Error(
                    "Configure MikroTik Router IP and API Username in Setup before approving orders."
                )
            }

            val codeLength = settings.voucherCodeLength.coerceIn(4, 12)
            val uniqueCodes = LinkedHashSet<String>(order.quantity)
            var guard = 0
            while (uniqueCodes.size < order.quantity && guard < order.quantity * 30) {
                guard++
                uniqueCodes.add(buildVoucherCode(codeLength, settings.voucherCodeCharset))
            }
            if (uniqueCodes.size < order.quantity) {
                return@withContext AuthResult.Error(
                    "Could not generate ${order.quantity} unique codes with length $codeLength."
                )
            }

            val codesList = uniqueCodes.toList()
            val approvalTime = System.currentTimeMillis()
            val mikhmonComment = formatMikhmonComment(
                orderId = order.id,
                resellerName = order.resellerName,
                timestampMillis = approvalTime
            )
            val headerSnapshot = settings.hotspotHeaderName.ifBlank {
                AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER
            }
            val server = settings.hotspotServer.ifBlank {
                AdminSettingsEntity.DEFAULT_HOTSPOT_SERVER
            }

            // Create every voucher on MikroTik hEX first; keep order PENDING if any ticket fails
            codesList.forEachIndexed { index, code ->
                when (
                    val apiResult = mikrotikClient.createHotspotVoucherUser(
                        routerIp = settings.mikrotikIp,
                        username = settings.mikrotikUsername,
                        password = settings.mikrotikPassword,
                        server = server,
                        profile = order.mikrotikProfile,
                        voucherCode = code,
                        comment = mikhmonComment
                    )
                ) {
                    is MikrotikResult.Success -> Unit
                    is MikrotikResult.Error -> {
                        return@withContext AuthResult.Error(
                            "MikroTik error on ticket ${index + 1}/${codesList.size}: ${apiResult.message} Order #${order.id} remains PENDING."
                        )
                    }
                }
            }

            val codesJoined = codesList.joinToString("\n")
            database.withTransaction {
                val updatedRows = voucherOrderDao.approveOrderIfPending(
                    orderId = orderId,
                    newStatus = VoucherOrderEntity.STATUS_APPROVED,
                    generatedCodes = codesJoined,
                    mikrotikComment = mikhmonComment,
                    hotspotHeaderName = headerSnapshot,
                    approvedAt = approvalTime
                )
                if (updatedRows != 1) {
                    return@withTransaction AuthResult.Error("Order was already modified. Please refresh.")
                }

                AuthResult.Success(
                    order.copy(
                        status = VoucherOrderEntity.STATUS_APPROVED,
                        generatedCodes = codesJoined,
                        mikrotikComment = mikhmonComment,
                        hotspotHeaderName = headerSnapshot,
                        approvedAt = approvalTime
                    )
                )
            }
        }

    private fun buildVoucherCode(length: Int, charsetType: String): String {
        val alphabet = when (charsetType) {
            AdminSettingsEntity.CHARSET_UPPER_ALPHA -> ALPHABET_UPPER_ALPHA
            AdminSettingsEntity.CHARSET_NUMERIC -> ALPHABET_NUMERIC
            AdminSettingsEntity.CHARSET_LOWER_ALPHANUMERIC -> ALPHABET_LOWER_ALPHANUMERIC
            else -> ALPHABET_UPPER_ALPHANUMERIC
        }
        return buildString(length) {
            repeat(length) {
                append(alphabet[secureRandom.nextInt(alphabet.length)])
            }
        }
    }

    companion object {
        private const val ALPHABET_UPPER_ALPHANUMERIC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val ALPHABET_UPPER_ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        private const val ALPHABET_NUMERIC = "0123456789"
        private const val ALPHABET_LOWER_ALPHANUMERIC = "abcdefghjkmnpqrstuvwxyz23456789"

        data class PricingBreakdown(
            val totalPrice: Double,
            val discountAmount: Double,
            val netAmountToPay: Double
        )

        fun formatMikhmonComment(
            orderId: Long,
            resellerName: String,
            timestampMillis: Long
        ): String {
            val dateStr = SimpleDateFormat("MM.dd.yy", Locale.US).format(Date(timestampMillis))
            val firstName = resellerName.trim()
                .split(Regex("\\s+"))
                .firstOrNull()
                ?.replace(Regex("[^A-Za-z0-9_-]"), "")
                ?.ifBlank { "Reseller" }
                ?: "Reseller"
            return "vc-$orderId-$dateStr-$firstName"
        }

        fun calculatePricing(
            unitPrice: Double,
            quantity: Int,
            commissionPercent: Double
        ): PricingBreakdown {
            val safeQty = quantity.coerceAtLeast(0)
            val safeCommission = commissionPercent.coerceIn(0.0, 100.0)
            val total = roundCurrency(unitPrice * safeQty)
            val discount = roundCurrency(total * (safeCommission / 100.0))
            val net = roundCurrency((total - discount).coerceAtLeast(0.0))
            return PricingBreakdown(
                totalPrice = total,
                discountAmount = discount,
                netAmountToPay = net
            )
        }

        fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0

        fun formatPromoLabel(price: Double, title: String): String {
            val priceText = if (price % 1.0 == 0.0) {
                "₱${price.toInt()}"
            } else {
                "₱${"%.2f".format(price)}"
            }
            return "$priceText - $title"
        }

        private fun defaultPromos(): List<TicketPromoEntity> = listOf(
            TicketPromoEntity(
                title = "3 Hours",
                price = 10.0,
                mikrotikProfile = "3hrs-10php",
                isActive = true
            ),
            TicketPromoEntity(
                title = "1 Day",
                price = 20.0,
                mikrotikProfile = "1day-20php",
                isActive = true
            ),
            TicketPromoEntity(
                title = "3 Days",
                price = 50.0,
                mikrotikProfile = "3days-50php",
                isActive = true
            )
        )
    }
}
