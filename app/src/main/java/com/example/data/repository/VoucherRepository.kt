package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.OrderLineItem
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherCodeEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.remote.MikrotikBatchVoucherResult
import com.example.data.remote.MikrotikClient
import com.example.data.remote.MikrotikResult
import com.example.data.remote.MikrotikSystemInfo
import com.example.data.remote.OkHttpMikrotikClient
import com.example.security.PasswordHasher
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class MonthYearKey(
    val year: Int,
    val monthZeroBased: Int
) {
    fun label(): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.US).format(cal.time)
    }

    fun matches(timestampMillis: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        return cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == monthZeroBased
    }

    fun previous(): MonthYearKey {
        return if (monthZeroBased == 0) {
            MonthYearKey(year - 1, 11)
        } else {
            MonthYearKey(year, monthZeroBased - 1)
        }
    }

    fun next(): MonthYearKey {
        return if (monthZeroBased == 11) {
            MonthYearKey(year + 1, 0)
        } else {
            MonthYearKey(year, monthZeroBased + 1)
        }
    }

    companion object {
        fun current(): MonthYearKey {
            val cal = Calendar.getInstance()
            return MonthYearKey(
                year = cal.get(Calendar.YEAR),
                monthZeroBased = cal.get(Calendar.MONTH)
            )
        }
    }
}

data class PromoMonthlyBreakdown(
    val promoTitle: String,
    val unitPrice: Double,
    val batchCount: Int,
    val ticketsCount: Int,
    val redeemedCount: Int,
    val grossSales: Double,
    val resellerCommission: Double,
    val netAdminShare: Double
)

data class MonthlySummaryStats(
    val ticketsBought: Int,
    val ticketsRedeemed: Int,
    val ticketsRemaining: Int,
    val grossSales: Double,
    val resellerCommission: Double,
    val netAdminShare: Double,
    val approvedOrderCount: Int,
    val promoBreakdown: List<PromoMonthlyBreakdown> = emptyList()
)

data class TicketSyncSummary(
    val barangaysChecked: Int = 0,
    val barangaysOnline: Int = 0,
    val barangaysFailed: Int = 0,
    val movedToSoldCount: Int = 0,
    val newlyPurgedCount: Int = 0,
    val errorMessage: String? = null
)

data class PromoDraft(
    val title: String,
    val price: Double,
    val mikrotikProfile: String,
    val isActive: Boolean = true
)

data class CartItemRequest(
    val promoId: Long,
    val quantity: Int
)
private fun resolveVoucherConfig(
    profile: String,
    editedTimeLimit: String?,
    hotspotServer: String?
): Pair<String, String?> {
    val server = hotspotServer?.trim().takeUnless { it.isNullOrBlank() } ?: "Vendo-Hotspot"
    val explicitLimit = editedTimeLimit
        ?.trim()
        ?.lowercase()
        ?.takeIf { it.matches(Regex("""\d+[wdhm]""")) }

    val derivedLimit = Regex("""(?i)(\d+\s*[wdhm])""")
        .find(profile.trim())
        ?.value
        ?.replace(" ", "")
        ?.lowercase()

    return server to (explicitLimit ?: derivedLimit)
}
class VoucherRepository(
    private val database: AppDatabase,
    private val mikrotikClient: MikrotikClient = OkHttpMikrotikClient(),
    relayBaseUrlOverride: String = ""
) {
    private val adminSettingsDao = database.adminSettingsDao()
    private val ticketPromoDao = database.ticketPromoDao()
    private val resellerDao = database.resellerDao()
    private val voucherOrderDao = database.voucherOrderDao()
    private val voucherCodeDao = database.voucherCodeDao()
    private val barangayDao = database.barangayDao()
    private val activationCodeDao = database.activationCodeDao()
    private val relaySync = RelaySyncRepository(database, relayBaseUrlOverride)
    private val seedMutex = Mutex()
    private val usageSyncMutex = Mutex()
    private val secureRandom = SecureRandom()
    private val approvingOrderIds = ConcurrentHashMap.newKeySet<Long>()

    suspend fun hydrateForAdmin(): RelaySyncSummary {
        val summary = relaySync.hydrateForAdmin()
        syncVoucherCodeRecordsFromOrders()
        purgeExpiredSoldVoucherCodes()
        return summary
    }

    suspend fun hydrateBarangaysOnly(): Triple<Int, Int, Boolean> = relaySync.hydrateBarangaysAndPromos()

    suspend fun hydrateResellersOnly(): Pair<Int, Boolean> = relaySync.hydrateResellers()

    suspend fun hydrateGcashOnly(): Boolean = relaySync.hydrateGcashFromServer()

    suspend fun hydrateActivationCodesOnly(): Pair<Int, Boolean> = relaySync.hydrateActivationCodes()

    suspend fun hydrateForReseller(reseller: ResellerEntity): Pair<ResellerEntity, RelaySyncSummary> {
        val result = relaySync.hydrateForReseller(reseller)
        syncVoucherCodeRecordsFromOrders()
        purgeExpiredSoldVoucherCodes()
        return result
    }

    suspend fun fetchLatestResellerProfiles(reseller: ResellerEntity): ResellerProfilesFetchResult =
        relaySync.fetchLatestResellerProfiles(reseller)

    suspend fun fetchResellerMonthlyReport(
        reseller: ResellerEntity,
        month: MonthYearKey
    ): ResellerMonthlyReportResult = relaySync.fetchResellerMonthlyReport(reseller, month)

    val adminSettingsFlow: Flow<AdminSettingsEntity?> = adminSettingsDao.observeSettings()
    val allPromosFlow: Flow<List<TicketPromoEntity>> = ticketPromoDao.observeAllPromos()
    val activePromosFlow: Flow<List<TicketPromoEntity>> = ticketPromoDao.observeActivePromos()
    val allResellersFlow: Flow<List<ResellerEntity>> = resellerDao.observeAllResellers()
    val allOrdersFlow: Flow<List<VoucherOrderEntity>> = voucherOrderDao.observeAllOrders()
    val allVoucherCodesFlow: Flow<List<VoucherCodeEntity>> = voucherCodeDao.observeAllCodes()
    val allBarangaysFlow: Flow<List<BarangayEntity>> = barangayDao.observeAllBarangays()

    fun observeBarangay(barangayId: Long): Flow<BarangayEntity?> =
        barangayDao.observeBarangayById(barangayId)

    fun observePromosForBarangay(barangayId: Long): Flow<List<TicketPromoEntity>> =
        ticketPromoDao.observePromosForBarangay(barangayId)

    fun observeActivePromosForBarangay(barangayId: Long): Flow<List<TicketPromoEntity>> =
        ticketPromoDao.observeActivePromosForBarangay(barangayId)

    fun observeResellersForBarangay(barangayId: Long): Flow<List<ResellerEntity>> =
        resellerDao.observeResellersForBarangay(barangayId)

    fun observeOrdersForBarangay(barangayId: Long): Flow<List<VoucherOrderEntity>> =
        voucherOrderDao.observeOrdersForBarangay(barangayId)

    fun observeOrdersForReseller(resellerId: Long): Flow<List<VoucherOrderEntity>> =
        voucherOrderDao.observeOrdersForReseller(resellerId)

    fun observeVoucherCodesForReseller(resellerId: Long): Flow<List<VoucherCodeEntity>> =
        voucherCodeDao.observeCodesForReseller(resellerId)

    fun observeVoucherCodesForBarangay(barangayId: Long): Flow<List<VoucherCodeEntity>> =
        voucherCodeDao.observeCodesForBarangay(barangayId)

    fun observeReseller(resellerId: Long): Flow<ResellerEntity?> =
        resellerDao.observeById(resellerId)

    suspend fun ensureDefaultsSeeded() {
        withContext(Dispatchers.IO) {
            seedMutex.withLock {
                var settings = adminSettingsDao.getSettings()
                if (settings == null) {
                    settings = AdminSettingsEntity(
                        id = 1,
                        gcashAccountName = "",
                        gcashNumber = "",
                        gcashQrImagePath = null,
                        defaultPromosSeeded = true,
                        sampleBarangaysSeeded = false,
                        updatedAt = System.currentTimeMillis()
                    )
                    adminSettingsDao.upsertSettings(settings)
                } else {
                    if (!settings.defaultPromosSeeded) {
                        settings = settings.copy(
                            defaultPromosSeeded = true,
                            updatedAt = System.currentTimeMillis()
                        )
                        adminSettingsDao.upsertSettings(settings)
                    }
                }
                // Always pull latest GCash details, barangays/profiles, and resellers from VPS relay on startup (cache-busted).
                // Never seed or resurrect hardcoded defaults after Clear Data / fresh install / relogin.
                runCatching { relaySync.hydrateGcashFromServer() }
                val (_, _, reached) = relaySync.hydrateBarangaysAndPromos()
                runCatching { relaySync.hydrateResellers() }
                if (reached && !settings.sampleBarangaysSeeded) {
                    adminSettingsDao.upsertSettings(
                        settings.copy(
                            sampleBarangaysSeeded = true,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
                // Repair any existing mojibake peso symbols (â‚± / â,± -> ₱) in place without resetting data
                ticketPromoDao.repairPromoMojibake()
                voucherOrderDao.repairPromoMojibake()
                // Backfill individual voucher code lifecycle records and enforce 60-day Sold/Used retention cleanup
                runCatching { syncVoucherCodeRecordsFromOrders() }
                runCatching { purgeExpiredSoldVoucherCodes() }
            }
        }
    }

    suspend fun syncVoucherCodeRecordsFromOrders(): Int = withContext(Dispatchers.IO) {
        val approvedOrders = voucherOrderDao.getAllOrders()
            .filter { it.status == VoucherOrderEntity.STATUS_APPROVED }
        if (approvedOrders.isEmpty()) return@withContext 0
        val barangays = barangayDao.getAllBarangays()
        var insertedTotal = 0
        for (order in approvedOrders) {
            val entries = order.stubEntries()
            if (entries.isEmpty()) continue
            val resolvedBarangayId = order.barangayId ?: barangays.firstOrNull { b ->
                order.originBarangay.isNotBlank() && (
                    b.name.equals(order.originBarangay, ignoreCase = true) ||
                        b.originLabel.equals(order.originBarangay, ignoreCase = true)
                    )
            }?.id
            if (resolvedBarangayId != null) {
                voucherCodeDao.linkOrderCodesToBarangay(order.id, resolvedBarangayId)
            }
            val now = order.approvedAt ?: order.createdAt
            val entities = entries.map { entry ->
                VoucherCodeEntity(
                    orderId = order.id,
                    resellerId = order.resellerId,
                    resellerMobileNumber = order.resellerMobileNumber,
                    barangayId = resolvedBarangayId,
                    originBarangay = order.originBarangay,
                    code = entry.code.trim(),
                    unitPrice = if (entry.unitPrice > 0.0) entry.unitPrice else order.unitPrice,
                    promoTitle = entry.promoTitle.ifBlank { order.promoTitle },
                    mikrotikProfile = entry.mikrotikProfile.ifBlank { order.mikrotikProfile },
                    hotspotHeaderName = order.hotspotHeaderName,
                    mikrotikComment = order.mikrotikComment,
                    uptimeSeconds = 0L,
                    uptimeRaw = "0s",
                    status = VoucherCodeEntity.STATUS_UNSOLD,
                    usageReason = null,
                    createdAt = now,
                    usedAt = null
                )
            }
            val insertedIds = voucherCodeDao.insertIgnoreAll(entities)
            insertedTotal += insertedIds.count { it > 0L }
        }
        insertedTotal
    }

    suspend fun syncVoucherUsageFromMikrotik(
        barangayIdFilter: Long? = null,
        resellerIdFilter: Long? = null
    ): AuthResult<TicketSyncSummary> = withContext(Dispatchers.IO) {
        usageSyncMutex.withLock {
            syncVoucherCodeRecordsFromOrders()

            val allBarangays = barangayDao.getAllBarangays()
            val targetBarangays = if (barangayIdFilter != null) {
                allBarangays.filter { it.id == barangayIdFilter }
            } else {
                allBarangays
            }
            if (targetBarangays.isEmpty()) {
                val purged = purgeExpiredSoldVoucherCodes()
                return@withLock AuthResult.Success(
                    TicketSyncSummary(newlyPurgedCount = purged)
                )
            }

            var barangaysChecked = 0
            var barangaysOnline = 0
            var barangaysFailed = 0
            var movedToSoldCount = 0
            var lastError: String? = null
            val affectedOrderIds = linkedSetOf<Long>()
            val now = System.currentTimeMillis()

            for (barangay in targetBarangays) {
                val unlinkedMatches = listOf(barangay.name, barangay.originLabel)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .flatMap { voucherCodeDao.getUnlinkedUnsoldCodesByOrigin(it) }
                val rawUnsold = (voucherCodeDao.getUnsoldCodesForBarangay(barangay.id) + unlinkedMatches)
                    .distinctBy { it.id }
                val unsoldCodes = if (resellerIdFilter != null) {
                    rawUnsold.filter { it.resellerId == resellerIdFilter }
                } else {
                    rawUnsold
                }
                if (unsoldCodes.isEmpty()) continue

                if (barangay.remoteHostPort.isBlank() || barangay.apiUsername.isBlank()) {
                    barangaysFailed++
                    lastError = "Router host or API username missing for ${barangay.name}."
                    continue
                }

                barangaysChecked++
                val fetchResult = mikrotikClient.fetchHotspotUsersWithMode(
                    routerHostPort = barangay.remoteHostPort,
                    username = barangay.apiUsername,
                    password = barangay.apiPassword,
                    apiMode = barangay.apiMode
                )

                when (fetchResult) {
                    is MikrotikResult.Error -> {
                        // CRITICAL: Never move or delete any ticket when MikroTik API sync times out or is offline.
                        barangaysFailed++
                        lastError = "${barangay.name}: ${fetchResult.message}"
                    }
                    is MikrotikResult.Success -> {
                        barangaysOnline++
                        val routerUsersByName = fetchResult.data.associateBy {
                            it.name.trim().lowercase(Locale.US)
                        }
                        for (ticket in unsoldCodes) {
                            val codeKey = ticket.code.trim().lowercase(Locale.US)
                            val routerUser = routerUsersByName[codeKey]
                            when {
                                routerUser == null -> {
                                    // Expired or removed from router -> move to Sold / Used with used_at timestamp
                                    val updated = voucherCodeDao.markCodeSoldUsed(
                                        id = ticket.id,
                                        status = VoucherCodeEntity.STATUS_SOLD_USED,
                                        uptimeSeconds = ticket.uptimeSeconds,
                                        uptimeRaw = ticket.uptimeRaw,
                                        usageReason = VoucherCodeEntity.REASON_EXPIRED_REMOVED,
                                        usedAt = now
                                    )
                                    if (updated > 0) {
                                        movedToSoldCount++
                                        affectedOrderIds.add(ticket.orderId)
                                        voucherOrderDao.getOrderById(ticket.orderId)
                                            ?.takeIf { it.remoteId.isNotBlank() }
                                            ?.let { order ->
                                                runCatching {
                                                    mikrotikClient.markVoucherUsedOnServer(order.remoteId, ticket.code)
                                                }
                                            }
                                    }
                                }
                                routerUser.uptimeSeconds > 0L -> {
                                    // Active/used voucher (uptime > 0s) -> move to Sold / Used with used_at timestamp
                                    val updated = voucherCodeDao.markCodeSoldUsed(
                                        id = ticket.id,
                                        status = VoucherCodeEntity.STATUS_SOLD_USED,
                                        uptimeSeconds = routerUser.uptimeSeconds,
                                        uptimeRaw = routerUser.uptime,
                                        usageReason = VoucherCodeEntity.REASON_UPTIME,
                                        usedAt = now
                                    )
                                    if (updated > 0) {
                                        movedToSoldCount++
                                        affectedOrderIds.add(ticket.orderId)
                                        voucherOrderDao.getOrderById(ticket.orderId)
                                            ?.takeIf { it.remoteId.isNotBlank() }
                                            ?.let { order ->
                                                runCatching {
                                                    mikrotikClient.markVoucherUsedOnServer(order.remoteId, ticket.code)
                                                }
                                            }
                                    }
                                }
                                else -> {
                                    // uptime == 0s -> remains in Unsold (Unused)
                                    voucherCodeDao.updateUnsoldUptime(
                                        id = ticket.id,
                                        uptimeSeconds = 0L,
                                        uptimeRaw = routerUser.uptime.ifBlank { "0s" }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recompute redeemedCount on affected orders (preserving all financial totals permanently)
            for (orderId in affectedOrderIds) {
                val order = voucherOrderDao.getOrderById(orderId) ?: continue
                val soldInDb = voucherCodeDao.countSoldUsedForOrder(orderId)
                val totalSold = maxOf(order.redeemedCount, soldInDb + order.purgedCodesCount)
                    .coerceIn(0, order.quantity.coerceAtLeast(0))
                val updatedBatchJson = if (order.batchItemsJson.isNotBlank()) {
                    val soldCodeSet = voucherCodeDao.getCodesForOrder(orderId)
                        .filter { it.status == VoucherCodeEntity.STATUS_SOLD_USED }
                        .map { it.code.trim().lowercase(Locale.US) }
                        .toSet()
                    val updatedItems = order.lineItems().map { item ->
                        val itemSold = item.generatedCodes.count {
                            it.trim().lowercase(Locale.US) in soldCodeSet
                        }
                        item.copy(redeemedCount = maxOf(item.redeemedCount, itemSold).coerceIn(0, item.quantity))
                    }
                    VoucherOrderEntity.encodeLineItems(updatedItems)
                } else {
                    order.batchItemsJson
                }
                voucherOrderDao.updateOrder(
                    order.copy(
                        redeemedCount = totalSold,
                        batchItemsJson = updatedBatchJson
                    )
                )
            }

            // Enforce 60-day retention auto-cleanup ONLY on Sold/Used codes past used_at + 60 days
            val purgedCount = purgeExpiredSoldVoucherCodes(now)

            AuthResult.Success(
                TicketSyncSummary(
                    barangaysChecked = barangaysChecked,
                    barangaysOnline = barangaysOnline,
                    barangaysFailed = barangaysFailed,
                    movedToSoldCount = movedToSoldCount,
                    newlyPurgedCount = purgedCount,
                    errorMessage = lastError
                )
            )
        }
    }

    suspend fun purgeExpiredSoldVoucherCodes(
        nowMillis: Long = System.currentTimeMillis()
    ): Int = withContext(Dispatchers.IO) {
        val cutoffMillis = nowMillis - VoucherCodeEntity.RETENTION_MILLIS
        val expiredCodes = voucherCodeDao.getExpiredSoldCodes(cutoffMillis)
        if (expiredCodes.isEmpty()) return@withContext 0

        database.withTransaction {
            val byOrder = expiredCodes.groupBy { it.orderId }
            for ((orderId, orderExpired) in byOrder) {
                val order = voucherOrderDao.getOrderById(orderId) ?: continue
                val expiredSet = orderExpired.map { it.code.trim().lowercase(Locale.US) }.toSet()
                val keptCodes = order.codesList().filter {
                    it.trim().lowercase(Locale.US) !in expiredSet
                }
                val newBatchJson = if (order.batchItemsJson.isNotBlank()) {
                    // Strip ONLY individual purged codes; keep quantity, lineTotal, discountAmount, netAmountToPay & redeemedCount permanently!
                    val updatedItems = order.lineItems().map { item ->
                        item.copy(
                            generatedCodes = item.generatedCodes.filter {
                                it.trim().lowercase(Locale.US) !in expiredSet
                            }
                        )
                    }
                    VoucherOrderEntity.encodeLineItems(updatedItems)
                } else {
                    ""
                }
                val newPurgedCount = order.purgedCodesCount + expiredSet.size
                val preservedRedeemed = maxOf(order.redeemedCount, newPurgedCount)
                    .coerceIn(0, order.quantity.coerceAtLeast(0))
                voucherOrderDao.updateOrder(
                    order.copy(
                        generatedCodes = keptCodes.joinToString("\n"),
                        batchItemsJson = newBatchJson,
                        purgedCodesCount = newPurgedCount,
                        redeemedCount = preservedRedeemed
                    )
                )
            }
            voucherCodeDao.purgeExpiredSoldCodes(cutoffMillis)
        }
    }
    private val relayBaseUrl = "http://207.148.65.231:3001"

    suspend fun pullBarangaysFromRelay(forceMerge: Boolean = false): Int =
        withContext(Dispatchers.IO) {
            val existing = barangayDao.getAllBarangays()
            if (!forceMerge && existing.isNotEmpty()) return@withContext existing.size

            var conn: HttpURLConnection? = null
            try {
                conn = (URL("$relayBaseUrl/api/barangays").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 8000
                }

                if (conn.responseCode !in 200..299) return@withContext existing.size

                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                val root = JSONObject(body)
                if (!root.optBoolean("ok", false)) return@withContext existing.size

                val arr = root.optJSONArray("barangays") ?: return@withContext existing.size
                val existingByName = existing.associateBy { it.name.trim().lowercase() }
                var restored = 0

                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val name = item.optString("name").trim()
                    if (name.isEmpty()) continue

                    val local = existingByName[name.lowercase()]
                    val remotePass = item.optString("apiPassword", "")
                    val finalPass = if (remotePass.isNotBlank()) remotePass else (local?.apiPassword ?: "")

                        val entity = BarangayEntity(
    id = local?.id ?: 0L,
    name = name,
    remoteHostPort = item.optString("remoteHostPort", local?.remoteHostPort ?: ""),
    apiMode = item.optString("apiMode", local?.apiMode ?: BarangayEntity.API_MODE_ROUTEROS_8728),
    apiUsername = item.optString("apiUsername", local?.apiUsername ?: ""),
    apiPassword = finalPass,
    hotspotServer = item.optString("hotspotServer").ifBlank {
        local?.hotspotServer ?: "Vendo-Hotspot"
    },
    hotspotHeaderName = item.optString("hotspotHeaderName").ifBlank {
        local?.hotspotHeaderName ?: "R_WIFI"
    },
    voucherCodeLength = item.optInt(
        "voucherCodeLength",
        local?.voucherCodeLength ?: 6
    ),
    originLabel = local?.originLabel ?: "relay"
)
    if (local != null) {
    barangayDao.updateBarangay(entity.copy(id = local.id))
} else {
    barangayDao.insertBarangay(entity.copy(id = 0L))
    }
      restored++
     } 
            restored
                
        } catch (_: Exception) {
            existing.size
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun syncBarangayToRelay(cfg: BarangayEntity): Boolean =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val payload = JSONObject().apply {
                    put("id", cfg.name.trim().lowercase())
                    put("name", cfg.name.trim())
                    put("remoteHostPort", cfg.remoteHostPort)
                    put("apiMode", cfg.apiMode)
                    put("apiUsername", cfg.apiUsername)
                    if (cfg.apiPassword.isNotBlank()) {
                        put("apiPassword", cfg.apiPassword)
                    }
                    put("hotspotServer", cfg.hotspotServer.ifBlank { "Vendo-Hotspot" })
                    put("hotspotHeaderName", cfg.hotspotHeaderName.ifBlank { "R_WIFI" })
                    put("voucherCodeLength", cfg.voucherCodeLength)
                }

                conn = (URL("$relayBaseUrl/api/barangays").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                conn.responseCode in 200..299
            } catch (_: Exception) {
                false
            } finally {
                conn?.disconnect()
            }
        }

    private suspend fun seedSampleBarangayEcosystem() {
        val now = System.currentTimeMillis()
        if (ticketPromoDao.getGlobalFallbackCount() == 0) {
            ticketPromoDao.insertAll(defaultPromos())
        }

        val barangaySpecs = listOf(
            SampleBarangaySpec(
                name = "Brgy. Mapesay",
                remoteHostPort = "tunnel2.mozitechsvc.com:53760",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "voucher_hex",
                hotspotServer = "all",
                hotspotHeaderName = "R_WIFI",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik hEX (RouterOS 7.15.3)",
                resellers = listOf(
                    Triple("Mahin Reyes", "09178001001", 20.0),
                    Triple("Carlo Mendoza", "09178001002", 15.0),
                    Triple("Liza Dizon", "09178001003", 20.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. San Ramon",
                remoteHostPort = "tunnel1.mozitechsvc.com:53710",
                apiMode = BarangayEntity.API_MODE_REST,
                apiUsername = "admin",
                hotspotServer = "hotspot1",
                hotspotHeaderName = "SanRamon",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik hEX S (RouterOS 7.14.2)",
                resellers = listOf(
                    Triple("Elena Bautista", "09178001004", 20.0),
                    Triple("Mark Villanueva", "09178001005", 15.0),
                    Triple("Grace Navarro", "09178001006", 25.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Poblacion",
                remoteHostPort = "10.10.10.1:8728",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "voucher_hex",
                hotspotServer = "all",
                hotspotHeaderName = "POBLACION_NET",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected via WireGuard VPN (RouterOS 7.16)",
                resellers = listOf(
                    Triple("Rico Fernandez", "09178001007", 20.0),
                    Triple("Joy Castro", "09178001008", 18.0),
                    Triple("Dennis Ramos", "09178001009", 15.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Mabini",
                remoteHostPort = "tunnel3.mozitechsvc.com:53802",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "voucher_hex",
                hotspotServer = "hotspot1",
                hotspotHeaderName = "MABINI_WIFI",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik RB750Gr3 (RouterOS 7.13)",
                resellers = listOf(
                    Triple("Paolo Aquino", "09178001010", 20.0),
                    Triple("Nica Torres", "09178001011", 15.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Rizal",
                remoteHostPort = "10.10.20.1:8728",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "api_rizal",
                hotspotServer = "all",
                hotspotHeaderName = "RIZAL_HOTSPOT",
                status = BarangayEntity.STATUS_OFFLINE,
                statusMessage = "Timeout reaching 10.10.20.1:8728 (power outage reported)",
                resellers = listOf(
                    Triple("Tessa Morales", "09178001012", 20.0),
                    Triple("Kevin Ocampo", "09178001013", 15.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Del Pilar",
                remoteHostPort = "tunnel4.mozitechsvc.com:53844",
                apiMode = BarangayEntity.API_MODE_REST,
                apiUsername = "voucher_hex",
                hotspotServer = "all",
                hotspotHeaderName = "DELPILAR_WIFI",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik hEX (RouterOS 7.15.1)",
                resellers = listOf(
                    Triple("Noel Soriano", "09178001014", 20.0),
                    Triple("Bea Pangilinan", "09178001015", 20.0),
                    Triple("Jeric Flores", "09178001016", 15.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Bonifacio",
                remoteHostPort = "192.168.88.1:8728",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "admin",
                hotspotServer = "hotspot1",
                hotspotHeaderName = "BONI_NET",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected on local LAN (RouterOS 7.14)",
                resellers = listOf(
                    Triple("Cherry Lim", "09178001017", 25.0),
                    Triple("Aldrin Sy", "09178001018", 20.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Bagong Silang",
                remoteHostPort = "tunnel5.mozitechsvc.com:53915",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "voucher_hex",
                hotspotServer = "all",
                hotspotHeaderName = "BSILANG_WIFI",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik hEX (RouterOS 7.15.3)",
                resellers = listOf(
                    Triple("Danilo Perez", "09178001019", 20.0),
                    Triple("Hazel Garcia", "09178001020", 15.0),
                    Triple("Ruel Mercado", "09178001021", 20.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Santa Cruz",
                remoteHostPort = "10.10.30.1:8728",
                apiMode = BarangayEntity.API_MODE_REST,
                apiUsername = "voucher_hex",
                hotspotServer = "hotspot1",
                hotspotHeaderName = "STACRUZ_NET",
                status = BarangayEntity.STATUS_OFFLINE,
                statusMessage = "Tunnel endpoint unreachable (last seen 2h ago)",
                resellers = listOf(
                    Triple("Mina Velasco", "09178001022", 18.0),
                    Triple("Bryan Tan", "09178001023", 15.0)
                )
            ),
            SampleBarangaySpec(
                name = "Brgy. Maligaya",
                remoteHostPort = "tunnel6.mozitechsvc.com:53988",
                apiMode = BarangayEntity.API_MODE_ROUTEROS_8728,
                apiUsername = "voucher_hex",
                hotspotServer = "all",
                hotspotHeaderName = "MALIGAYA_WIFI",
                status = BarangayEntity.STATUS_ONLINE,
                statusMessage = "Connected to MikroTik hEX (RouterOS 7.16)",
                resellers = listOf(
                    Triple("Arnel Domingo", "09178001024", 20.0),
                    Triple("Sheila Pascual", "09178001025", 20.0),
                    Triple("Vince Salazar", "09178001026", 15.0)
                )
            )
        )

        val sharedSamplePasswordHash = PasswordHasher.hash("demo1234")
        val dayMillis = 24L * 60L * 60L * 1000L
        val prevMonthTimestamp = Calendar.getInstance().apply {
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, 14)
        }.timeInMillis

        val sampleCodesToInsert = mutableListOf<ActivationCodeEntity>()
        val sampleOrdersToInsert = mutableListOf<VoucherOrderEntity>()
        var orderSeq = 290L

        barangaySpecs.forEachIndexed { bIndex, spec ->
            val barangayId = barangayDao.insertBarangay(
                BarangayEntity(
                    name = spec.name,
                    originLabel = spec.name,
                    remoteHostPort = spec.remoteHostPort,
                    apiMode = spec.apiMode,
                    apiUsername = spec.apiUsername,
                    apiPassword = "",
                    hotspotServer = spec.hotspotServer,
                    hotspotHeaderName = spec.hotspotHeaderName,
                    voucherCodeLength = 6,
                    voucherCodeCharset = AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC,
                    connectionStatus = spec.status,
                    lastConnectionMessage = spec.statusMessage,
                    lastTestedAt = now - (bIndex + 1) * 900_000L,
                    createdAt = now - 35L * dayMillis
                )
            )

            // Seed per-barangay ticket prices & MikroTik profiles for this barangay
            ticketPromoDao.insertAll(samplePromosForBarangay(barangayId, bIndex))
            val barangayPromos = ticketPromoDao.getPromosForBarangay(barangayId)
            val promo10 = barangayPromos.firstOrNull { it.price in 8.0..15.0 } ?: barangayPromos.first()
            val promo20 = barangayPromos.firstOrNull { it.price in 16.0..35.0 } ?: barangayPromos.first()
            val promo50 = barangayPromos.firstOrNull { it.price > 35.0 } ?: barangayPromos.last()

            // 1 unused + 1 used activation code per barangay for origin logging
            val unusedCode = "RES-${spec.name.filter { it.isLetter() }.takeLast(2).uppercase()}${10 + bIndex}"
            sampleCodesToInsert.add(
                ActivationCodeEntity(
                    code = unusedCode,
                    isUsed = false,
                    presetCommissionRate = 20.0,
                    barangayId = barangayId,
                    originBarangay = spec.name,
                    createdBy = "Admin",
                    createdAt = now - (bIndex + 1) * 3_600_000L
                )
            )

            spec.resellers.forEachIndexed { rIndex, (resellerName, mobile, commission) ->
                val resellerId = resellerDao.insertReseller(
                    ResellerEntity(
                        fullName = resellerName,
                        mobileNumber = mobile,
                        passwordHash = sharedSamplePasswordHash,
                        commissionRate = commission,
                        barangayId = barangayId,
                        originBarangay = spec.name,
                        createdAt = now - 30L * dayMillis
                    )
                )

                if (rIndex == 0) {
                    val usedCode = "RES-${spec.name.filter { it.isLetter() }.take(2).uppercase()}${50 + bIndex}"
                    sampleCodesToInsert.add(
                        ActivationCodeEntity(
                            code = usedCode,
                            isUsed = true,
                            presetCommissionRate = commission,
                            barangayId = barangayId,
                            originBarangay = spec.name,
                            createdBy = "Admin",
                            createdAt = now - 25L * dayMillis,
                            usedByResellerId = resellerId,
                            usedByResellerName = resellerName,
                            usedByMobileNumber = mobile,
                            usedAt = now - 24L * dayMillis
                        )
                    )
                }

                // Current month approved batch
                val curPromo = when ((bIndex + rIndex) % 3) {
                    0 -> promo10
                    1 -> promo20
                    else -> promo50
                }
                val curQty = if (rIndex == 0) 30 else 20
                val curRedeemed = (curQty * 0.72).toInt().coerceAtLeast(1)
                val curPricing = calculatePricing(curPromo.price, curQty, commission)
                val curCreatedAt = now - ((rIndex + 1) * dayMillis)
                val curSeq = ++orderSeq
                val curCodes = (1..curQty).map { idx ->
                    buildSampleCode(bIndex, rIndex, idx)
                }.joinToString("\n")
                sampleOrdersToInsert.add(
                    VoucherOrderEntity(
                        resellerId = resellerId,
                        resellerName = resellerName,
                        resellerMobileNumber = mobile,
                        barangayId = barangayId,
                        originBarangay = spec.name,
                        promoId = curPromo.id,
                        promoTitle = formatPromoLabel(curPromo.price, curPromo.title),
                        mikrotikProfile = curPromo.mikrotikProfile,
                        unitPrice = curPromo.price,
                        quantity = curQty,
                        redeemedCount = curRedeemed,
                        totalPrice = curPricing.totalPrice,
                        commissionPercent = commission,
                        discountAmount = curPricing.discountAmount,
                        netAmountToPay = curPricing.netAmountToPay,
                        gcashRefNumber = "901288${1000 + curSeq}",
                        status = VoucherOrderEntity.STATUS_APPROVED,
                        generatedCodes = curCodes,
                        mikrotikComment = formatMikhmonComment(curSeq, resellerName, curCreatedAt),
                        hotspotHeaderName = spec.hotspotHeaderName,
                        createdAt = curCreatedAt,
                        approvedAt = curCreatedAt + 600_000L
                    )
                )

                // Previous month approved batch for first reseller in each barangay (so month switch works cleanly)
                if (rIndex == 0) {
                    val prevQty = 25
                    val prevPricing = calculatePricing(promo20.price, prevQty, commission)
                    val prevSeq = ++orderSeq
                    sampleOrdersToInsert.add(
                        VoucherOrderEntity(
                            resellerId = resellerId,
                            resellerName = resellerName,
                            resellerMobileNumber = mobile,
                            barangayId = barangayId,
                            originBarangay = spec.name,
                            promoId = promo20.id,
                            promoTitle = formatPromoLabel(promo20.price, promo20.title),
                            mikrotikProfile = promo20.mikrotikProfile,
                            unitPrice = promo20.price,
                            quantity = prevQty,
                            redeemedCount = prevQty,
                            totalPrice = prevPricing.totalPrice,
                            commissionPercent = commission,
                            discountAmount = prevPricing.discountAmount,
                            netAmountToPay = prevPricing.netAmountToPay,
                            gcashRefNumber = "880199${1000 + prevSeq}",
                            status = VoucherOrderEntity.STATUS_APPROVED,
                            generatedCodes = (1..prevQty).map { idx ->
                                buildSampleCode(bIndex + 11, rIndex + 4, idx)
                            }.joinToString("\n"),
                            mikrotikComment = formatMikhmonComment(prevSeq, resellerName, prevMonthTimestamp),
                            hotspotHeaderName = spec.hotspotHeaderName,
                            createdAt = prevMonthTimestamp,
                            approvedAt = prevMonthTimestamp + 900_000L
                        )
                    )
                }

                // 5 pending orders in Remote Approval Queue across first 5 online barangays
                if (rIndex == 0 && bIndex in listOf(0, 1, 2, 3, 5)) {
                    val pendingPromo = if (bIndex % 2 == 0) promo20 else promo10
                    val pendingQty = 15 + (bIndex * 5)
                    val pendingPricing = calculatePricing(pendingPromo.price, pendingQty, commission)
                    sampleOrdersToInsert.add(
                        VoucherOrderEntity(
                            resellerId = resellerId,
                            resellerName = resellerName,
                            resellerMobileNumber = mobile,
                            barangayId = barangayId,
                            originBarangay = spec.name,
                            promoId = pendingPromo.id,
                            promoTitle = formatPromoLabel(pendingPromo.price, pendingPromo.title),
                            mikrotikProfile = pendingPromo.mikrotikProfile,
                            unitPrice = pendingPromo.price,
                            quantity = pendingQty,
                            redeemedCount = 0,
                            totalPrice = pendingPricing.totalPrice,
                            commissionPercent = commission,
                            discountAmount = pendingPricing.discountAmount,
                            netAmountToPay = pendingPricing.netAmountToPay,
                            gcashRefNumber = "905577${200 + bIndex}",
                            status = VoucherOrderEntity.STATUS_PENDING,
                            generatedCodes = "",
                            mikrotikComment = "",
                            hotspotHeaderName = spec.hotspotHeaderName,
                            createdAt = now - ((bIndex + 1) * 1_800_000L)
                        )
                    )
                }
            }
        }

        if (sampleCodesToInsert.isNotEmpty() && activationCodeDao.getCount() == 0) {
            activationCodeDao.insertAll(sampleCodesToInsert)
        }
        if (sampleOrdersToInsert.isNotEmpty() && voucherOrderDao.getCount() == 0) {
            voucherOrderDao.insertAll(sampleOrdersToInsert)
        }
    }

    private fun buildSampleCode(bIndex: Int, rIndex: Int, idx: Int): String {
        val alpha = ALPHABET_UPPER_ALPHANUMERIC
        val c1 = alpha[(bIndex * 7 + idx) % alpha.length]
        val c2 = alpha[(rIndex * 11 + idx * 3) % alpha.length]
        val c3 = alpha[(idx * 5 + bIndex) % alpha.length]
        val c4 = alpha[(bIndex + rIndex + idx * 7) % alpha.length]
        val c5 = alpha[(idx * 13 + 3) % alpha.length]
        val c6 = alpha[(bIndex * 3 + rIndex + idx) % alpha.length]
        return "$c1$c2$c3$c4$c5$c6"
    }

    private data class SampleBarangaySpec(
        val name: String,
        val remoteHostPort: String,
        val apiMode: String,
        val apiUsername: String,
        val hotspotServer: String,
        val hotspotHeaderName: String,
        val status: String,
        val statusMessage: String,
        val resellers: List<Triple<String, String, Double>>
    )
private fun syncBarangayToRelay(
    barangay: BarangayEntity,
    promos: List<TicketPromoEntity> = emptyList()
) {
    try {
        val url = URL("http://207.148.65.231:3001/api/config/sync")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 5000
            readTimeout = 5000
            doOutput = true
        }

        val promosArray = JSONArray()
        promos.forEach { p ->
            promosArray.put(
                JSONObject().apply {
                    put("title", p.title)
                    put("price", p.price)
                    put("mikrotikProfile", p.mikrotikProfile)
                    put("isActive", p.isActive)
                }
            )
        }

        val payload = JSONObject().apply {
            put("id", barangay.id)
            put("name", barangay.name)
            put("remoteHostPort", barangay.remoteHostPort)
            put("apiMode", barangay.apiMode)
            put("apiUsername", barangay.apiUsername)
            put("apiPassword", barangay.apiPassword)
            put("hotspotServer", barangay.hotspotServer)
            put("hotspotHeaderName", barangay.hotspotHeaderName)
            put("voucherCodeLength", barangay.voucherCodeLength)
            put("voucherCodeCharset", barangay.voucherCodeCharset)
            put("promos", promosArray)
        }

        OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
        conn.responseCode
        conn.disconnect()
    } catch (_: Exception) {
        // Best-effort sync; local Room save still succeeds if offline
    }
}

    suspend fun addBarangay(
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int = BarangayEntity.DEFAULT_CODE_LENGTH,
        initialPromos: List<PromoDraft>? = null
    ): AuthResult<BarangayEntity> = withContext(Dispatchers.IO) {
        val trimmedName = name.trim()
        val trimmedHost = remoteHostPort.trim()
        val trimmedUser = apiUsername.trim()
        val trimmedHeader = hotspotHeaderName.trim().ifBlank { BarangayEntity.DEFAULT_HEADER_NAME }
        val trimmedServer = hotspotServer.trim().ifBlank { BarangayEntity.DEFAULT_HOTSPOT_SERVER }

        if (trimmedName.length < 2) {
            return@withContext AuthResult.Error("Please enter a Barangay name (e.g., Brgy. Mapesay).")
        }
        if (!isValidHostPortForMode(trimmedHost, apiMode)) {
            return@withContext AuthResult.Error("Enter a valid Remote Host / IP:Port (e.g., tunnel2.mozitechsvc.com:53760 or 10.10.10.1).")
        }
        if (trimmedUser.isEmpty()) {
            return@withContext AuthResult.Error("Please enter the RouterOS API username.")
        }

        val normalizedPromos = initialPromos?.map { draft ->
            val t = draft.title.trim()
            val p = draft.mikrotikProfile.trim()
            if (t.isEmpty()) {
                return@withContext AuthResult.Error("Each ticket promo must have a duration/name.")
            }
            if (draft.price <= 0.0) {
                return@withContext AuthResult.Error("Ticket promo \"$t\" price must be greater than zero.")
            }
            if (p.isEmpty()) {
                return@withContext AuthResult.Error("Ticket promo \"$t\" must specify a MikroTik profile.")
            }
            draft.copy(title = t, price = roundCurrency(draft.price), mikrotikProfile = p)
        }

        val originLabel = if (trimmedName.startsWith("Brgy", ignoreCase = true)) {
            trimmedName
        } else {
            "Brgy. $trimmedName"
        }

        val entity = BarangayEntity(
            name = trimmedName,
            originLabel = originLabel,
            remoteHostPort = trimmedHost,
            apiMode = apiMode,
            apiUsername = trimmedUser,
            apiPassword = apiPassword,
            hotspotServer = trimmedServer,
            hotspotHeaderName = trimmedHeader,
            voucherCodeLength = voucherCodeLength.coerceIn(4, 12),
            connectionStatus = BarangayEntity.STATUS_UNTESTED,
            createdAt = System.currentTimeMillis()
        )
        val created = database.withTransaction {
            val id = barangayDao.insertBarangay(entity)
            val promosToInsert = if (normalizedPromos != null) {
                normalizedPromos.map { draft ->
                    TicketPromoEntity(
                        barangayId = id,
                        title = draft.title,
                        price = draft.price,
                        mikrotikProfile = draft.mikrotikProfile,
                        isActive = draft.isActive
                    )
                }
            } else {
                defaultPromoDrafts().map { draft ->
                    TicketPromoEntity(
                        barangayId = id,
                        title = draft.title,
                        price = draft.price,
                        mikrotikProfile = draft.mikrotikProfile,
                        isActive = draft.isActive
                    )
                }
            }
                    val savedPromos = if (promosToInsert.isNotEmpty()) {
            ticketPromoDao.insertAll(promosToInsert)
            promosToInsert
        } else {
            emptyList()
        }
        entity.copy(id = id) to savedPromos
    }
    runCatching {
        relaySync.pushBarangayAndPromosToServer(
            barangay = created.first,
            promos = created.second,
            hasCustomPromos = initialPromos != null
        )
    }
    AuthResult.Success(created.first)

    }

    suspend fun updateBarangayRouterSettings(
        barangayId: Long,
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ): AuthResult<BarangayEntity> = withContext(Dispatchers.IO) {
        val existing = barangayDao.getBarangayById(barangayId)
            ?: return@withContext AuthResult.Error("Barangay not found.")

        val trimmedName = name.trim()
        val trimmedHost = remoteHostPort.trim()
        val trimmedUser = apiUsername.trim()
        val trimmedHeader = hotspotHeaderName.trim()
        val trimmedServer = hotspotServer.trim().ifBlank { BarangayEntity.DEFAULT_HOTSPOT_SERVER }

        if (trimmedName.length < 2) {
            return@withContext AuthResult.Error("Barangay name cannot be empty.")
        }
        if (!isValidHostPortForMode(trimmedHost, apiMode)) {
            return@withContext AuthResult.Error("Enter a valid Remote Host / IP:Port (e.g., tunnel2.mozitechsvc.com:53760 or 10.10.10.1).")
        }
        if (trimmedUser.isEmpty()) {
            return@withContext AuthResult.Error("RouterOS API username is required.")
        }
        if (trimmedHeader.isEmpty()) {
            return@withContext AuthResult.Error("Hotspot / Vendo Header Name is required.")
        }
        if (voucherCodeLength !in 4..12) {
            return@withContext AuthResult.Error("Voucher code length must be between 4 and 12.")
        }

        val updated = existing.copy(
            name = trimmedName,
            originLabel = trimmedName,
            remoteHostPort = trimmedHost,
            apiMode = apiMode,
            apiUsername = trimmedUser,
            apiPassword = apiPassword,
            hotspotServer = trimmedServer,
            hotspotHeaderName = trimmedHeader,
            voucherCodeLength = voucherCodeLength,
            voucherCodeCharset = voucherCodeCharset
        )
        barangayDao.updateBarangay(updated)
        runCatching {
            val promos = ticketPromoDao.getPromosForBarangay(updated.id)
            relaySync.pushBarangayAndPromosToServer(
                barangay = updated,
                promos = promos,
                hasCustomPromos = promos.isNotEmpty()
            )
        }
       AuthResult.Success(updated)
    }

    suspend fun testBarangayConnection(
        barangayId: Long,
        remoteHostPort: String,
        apiMode: String,
        username: String,
        password: String
    ): AuthResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val testedAt = System.currentTimeMillis()
        when (val result = mikrotikClient.testConnectionWithMode(remoteHostPort, username, password, apiMode)) {
            is MikrotikResult.Success -> {
                val msg = "Connected to ${result.data.boardName} (${result.data.version})"
                barangayDao.updateConnectionStatus(
                    barangayId = barangayId,
                    status = BarangayEntity.STATUS_ONLINE,
                    message = msg,
                    testedAt = testedAt
                )
                AuthResult.Success(result.data)
            }
            is MikrotikResult.Error -> {
                barangayDao.updateConnectionStatus(
                    barangayId = barangayId,
                    status = BarangayEntity.STATUS_OFFLINE,
                    message = result.message,
                    testedAt = testedAt
                )
                AuthResult.Error(result.message)
            }
        }
    }

    private fun isValidHostPortForMode(hostPort: String, apiMode: String): Boolean {
        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            OkHttpMikrotikClient.parseHostAndPort(hostPort) != null
        } else {
            OkHttpMikrotikClient.normalizeBaseUrl(hostPort) != null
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
        val candidate = existing.copy(
            id = 1,
            gcashAccountName = trimmedName,
            gcashNumber = trimmedNumber,
            gcashQrImagePath = qrImagePath ?: existing.gcashQrImagePath,
            defaultPromosSeeded = true,
            updatedAt = System.currentTimeMillis()
        )
        val result = relaySync.pushGcashSettingsToServer(candidate)
        if (!result.ok || result.settings == null) {
            return@withContext AuthResult.Error(
                result.errorMessage ?: "Failed to save GCash details on server."
            )
        }
        AuthResult.Success(result.settings)
    }

    suspend fun saveGcashQrOnly(qrImagePath: String): AuthResult<AdminSettingsEntity> =
        withContext(Dispatchers.IO) {
            ensureDefaultsSeeded()
            val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
            val candidate = existing.copy(
                id = 1,
                gcashQrImagePath = qrImagePath,
                defaultPromosSeeded = true,
                updatedAt = System.currentTimeMillis()
            )
            val result = relaySync.pushGcashSettingsToServer(candidate)
            if (!result.ok || result.settings == null) {
                return@withContext AuthResult.Error(
                    result.errorMessage ?: "Failed to upload GCash QR code to server."
                )
            }
            AuthResult.Success(result.settings)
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
        isActive: Boolean = true,
        barangayId: Long? = null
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

        val existing = if (promoId != null && promoId > 0L) ticketPromoDao.getById(promoId) else null
        val entity = TicketPromoEntity(
            id = promoId ?: 0L,
            barangayId = existing?.barangayId ?: barangayId,
            title = trimmedTitle,
            price = roundCurrency(price),
            mikrotikProfile = trimmedProfile,
            isActive = isActive,
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        val savedId = if (promoId == null || promoId == 0L) {
            ticketPromoDao.insertPromo(entity)
        } else {
            ticketPromoDao.updatePromo(entity)
            promoId
        }
        val saved = entity.copy(id = savedId)
        saved.barangayId?.let { bId ->
            runCatching {
                val br = barangayDao.getBarangayById(bId) ?: return@runCatching
                relaySync.pushBarangayAndPromosToServer(br, ticketPromoDao.getPromosForBarangay(bId))
            }
        }
        AuthResult.Success(saved)
    }

    suspend fun deletePromo(promoId: Long): AuthResult<Unit> = withContext(Dispatchers.IO) {
        val existing = ticketPromoDao.getById(promoId)
        ticketPromoDao.deletePromoById(promoId)
        existing?.barangayId?.let { bId ->
            runCatching {
                val br = barangayDao.getBarangayById(bId) ?: return@runCatching
                relaySync.pushBarangayAndPromosToServer(br, ticketPromoDao.getPromosForBarangay(bId))
            }
        }
        AuthResult.Success(Unit)
    }

    suspend fun updateResellerCommission(
        resellerId: Long,
        commissionRate: Double
    ): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
        if (commissionRate < 0.0 || commissionRate > 100.0) {
            return@withContext AuthResult.Error("Commission rate must be between 0% and 100%.")
        }
        val rounded = roundCurrency(commissionRate)
        val existing = resellerDao.getById(resellerId)
            ?: return@withContext AuthResult.Error("Reseller account not found.")
        val result = relaySync.updateResellerCommissionOnServer(existing.mobileNumber, rounded)
        if (!result.ok || result.reseller == null) {
            return@withContext AuthResult.Error(
                result.errorMessage ?: "Failed to save commission on relay server."
            )
        }
        AuthResult.Success(result.reseller)
    }

    suspend fun deleteReseller(resellerId: Long): AuthResult<ResellerEntity> =
        withContext(Dispatchers.IO) {
            val result = database.withTransaction {
                val reseller = resellerDao.getById(resellerId)
                    ?: return@withTransaction AuthResult.Error("Reseller account not found.")
                voucherOrderDao.deletePendingOrdersForReseller(resellerId)
                val deleted = resellerDao.deleteResellerById(resellerId)
                if (deleted == 0) {
                    return@withTransaction AuthResult.Error("Failed to remove reseller account.")
                }
                AuthResult.Success(reseller)
            }
            if (result is AuthResult.Success) {
                runCatching { relaySync.deleteResellerFromServer(result.data.mobileNumber) }
            }
            result
        }

    fun getRemoteBarangayKey(barangay: BarangayEntity): String =
        relaySync.getRemoteBarangayKey(barangay)

    suspend fun deleteBarangay(barangayId: Long): AuthResult<BarangayEntity> =
        withContext(Dispatchers.IO) {
            val barangay = barangayDao.getBarangayById(barangayId)
                ?: return@withContext AuthResult.Error("Barangay not found.")
            val remoteKey = relaySync.getRemoteBarangayKey(barangay)
            val (activeResellersCount, resellersReached) = relaySync.countActiveResellersForBarangay(barangay, remoteKey)
            if (!resellersReached) {
                return@withContext AuthResult.Error(
                    "Could not verify active resellers on the relay server. Check your connection and try again."
                )
            }
            if (activeResellersCount > 0) {
                runCatching { relaySync.hydrateResellers() }
                val noun = if (activeResellersCount == 1) "reseller is" else "resellers are"
                return@withContext AuthResult.Error(
                    "Cannot delete barangay while $activeResellersCount active $noun assigned. Reassign or deactivate them first."
                )
            }
            val deleteResult = relaySync.deleteBarangayFromServer(remoteKey)
            if (!deleteResult.ok) {
                if (deleteResult.isConflict) {
                    runCatching { relaySync.hydrateResellers() }
                }
                return@withContext AuthResult.Error(
                    deleteResult.errorMessage ?: "Failed to delete ${barangay.name} on the relay server."
                )
            }
            val (_, _, reached) = relaySync.hydrateBarangaysAndPromos()
            if (!reached) {
                return@withContext AuthResult.Error(
                    "Deleted ${barangay.name} on server, but failed to refresh the latest barangay list. Check your connection and try again."
                )
            }
            AuthResult.Success(barangay)
        }

    suspend fun submitOrder(
        resellerId: Long,
        promoId: Long,
        quantity: Int,
        gcashRefNumber: String = "",
        receiptImagePath: String?
    ): AuthResult<VoucherOrderEntity> = submitBatchOrder(
        resellerId = resellerId,
        items = listOf(CartItemRequest(promoId = promoId, quantity = quantity)),
        gcashRefNumber = gcashRefNumber,
        receiptImagePath = receiptImagePath
    )

    suspend fun submitBatchOrder(
        resellerId: Long,
        items: List<CartItemRequest>,
        gcashRefNumber: String = "",
        receiptImagePath: String?
    ): AuthResult<VoucherOrderEntity> = withContext(Dispatchers.IO) {
        val trimmedRef = gcashRefNumber.trim()
        val trimmedReceiptPath = receiptImagePath?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext AuthResult.Error("Please attach your GCash receipt screenshot before submitting.")

        val mergedItems = items
            .filter { it.quantity > 0 }
            .groupBy { it.promoId }
            .map { (promoId, group) ->
                CartItemRequest(promoId = promoId, quantity = group.sumOf { it.quantity })
            }

        if (mergedItems.isEmpty()) {
            return@withContext AuthResult.Error("Select at least 1 ticket before submitting.")
        }

        val totalQuantity = mergedItems.sumOf { it.quantity }
        if (totalQuantity !in 1..MAX_TOTAL_TICKETS) {
            return@withContext AuthResult.Error("Total ticket quantity must be between 1 and $MAX_TOTAL_TICKETS.")
        }

        ensureDefaultsSeeded()
        val settingsHeader = adminSettingsDao.getSettings()?.hotspotHeaderName
            ?.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
            ?: AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER

        val uploadedProofUrl = runCatching { relaySync.uploadImageIfLocal(trimmedReceiptPath) }
            .getOrDefault(trimmedReceiptPath)
            ?: trimmedReceiptPath

        val createdOrder = database.withTransaction {
            val reseller = resellerDao.getById(resellerId)
                ?: return@withTransaction AuthResult.Error("Reseller account not found.")

            val resolvedLines = mutableListOf<OrderLineItem>()
            for (itemReq in mergedItems) {
                val promo = ticketPromoDao.getById(itemReq.promoId)
                    ?: return@withTransaction AuthResult.Error("One of the selected ticket promos is no longer available.")
                if (!promo.isActive) {
                    return@withTransaction AuthResult.Error("${promo.title} is currently inactive.")
                }
                if (promo.barangayId != null && reseller.barangayId != null && promo.barangayId != reseller.barangayId) {
                    return@withTransaction AuthResult.Error("${promo.title} belongs to a different barangay.")
                }
                val linePricing = calculatePricing(
                    unitPrice = promo.price,
                    quantity = itemReq.quantity,
                    commissionPercent = reseller.commissionRate
                )
                resolvedLines.add(
                    OrderLineItem(
                        promoId = promo.id,
                        promoTitle = formatPromoLabel(promo.price, promo.title),
                        promoDuration = promo.title.trim(),
                        mikrotikProfile = promo.mikrotikProfile,
                        unitPrice = promo.price,
                        quantity = itemReq.quantity,
                        lineTotal = linePricing.totalPrice,
                        discountAmount = linePricing.discountAmount,
                        netAmountToPay = linePricing.netAmountToPay
                    )
                )
            }

            val barangay = reseller.barangayId?.let { barangayDao.getBarangayById(it) }
            val originBarangay = barangay?.originLabel ?: reseller.originBarangay
            val headerName = barangay?.hotspotHeaderName?.ifBlank { settingsHeader } ?: settingsHeader

            val combinedPricing = calculateBatchPricing(
                items = resolvedLines.map { it.unitPrice to it.quantity },
                commissionPercent = reseller.commissionRate
            )

            val primaryLine = resolvedLines.first()
            val summaryTitle = if (resolvedLines.size == 1) {
                primaryLine.promoTitle
            } else {
                "Combined Batch (${resolvedLines.size} promos)"
            }
            val summaryProfile = if (resolvedLines.size == 1) {
                primaryLine.mikrotikProfile
            } else {
                resolvedLines.joinToString(", ") { it.mikrotikProfile }
            }

            val order = VoucherOrderEntity(
                resellerId = reseller.id,
                resellerName = reseller.fullName,
                resellerMobileNumber = reseller.mobileNumber,
                barangayId = barangay?.id ?: reseller.barangayId,
                originBarangay = originBarangay,
                promoId = primaryLine.promoId,
                promoTitle = summaryTitle,
                mikrotikProfile = summaryProfile,
                unitPrice = if (resolvedLines.size == 1) primaryLine.unitPrice else 0.0,
                quantity = totalQuantity,
                redeemedCount = 0,
                totalPrice = combinedPricing.totalPrice,
                commissionPercent = reseller.commissionRate,
                discountAmount = combinedPricing.discountAmount,
                netAmountToPay = combinedPricing.netAmountToPay,
                gcashRefNumber = trimmedRef,
                receiptImagePath = uploadedProofUrl,
                status = VoucherOrderEntity.STATUS_PENDING,
                generatedCodes = "",
                mikrotikComment = "",
                hotspotHeaderName = headerName,
                createdAt = System.currentTimeMillis(),
                batchItemsJson = VoucherOrderEntity.encodeLineItems(resolvedLines)
            )
            val id = voucherOrderDao.insertOrder(order)
            AuthResult.Success(order.copy(id = id))
        }
        if (createdOrder is AuthResult.Success) {
            val synced = runCatching { relaySync.pushOrderToServer(createdOrder.data) }
                .getOrDefault(createdOrder.data)
            AuthResult.Success(synced)
        } else {
            createdOrder
        }
    }

    suspend fun approveOrderAndGenerateTickets(
        orderId: Long,
        chunkSize: Int = DEFAULT_GENERATION_CHUNK_SIZE
    ): AuthResult<VoucherOrderEntity> =
        withContext(Dispatchers.IO) {
            if (!approvingOrderIds.add(orderId)) {
                return@withContext AuthResult.Error("Order #$orderId is already processing.")
            }
            val effectiveChunkSize = chunkSize.coerceIn(1, MAX_TOTAL_TICKETS)

            var lockedInDb = false
            var trackedItems: MutableList<OrderLineItem> = mutableListOf()
            var trackedAllCodes: MutableList<String> = mutableListOf()
            var shouldEncodeBatch = false

            try {
                // Skip ensureDefaultsSeeded() here so approval never blocks on unrelated HTTP GETs or full-DB backfills.
                val order = voucherOrderDao.getOrderById(orderId)
                    ?: return@withContext AuthResult.Error("Order not found.")
                if (order.status != VoucherOrderEntity.STATUS_PENDING &&
                    order.status != VoucherOrderEntity.STATUS_PROCESSING
                ) {
                    return@withContext AuthResult.Error("Order is no longer pending.")
                }

                val barangay = order.barangayId?.let { barangayDao.getBarangayById(it) }
                val settings = adminSettingsDao.getSettings() ?: AdminSettingsEntity()

                val targetHost = barangay?.remoteHostPort ?: settings.mikrotikIp
                val targetUser = barangay?.apiUsername ?: settings.mikrotikUsername
                val targetPass = barangay?.apiPassword ?: settings.mikrotikPassword
                val targetMode = barangay?.apiMode ?: BarangayEntity.API_MODE_REST
                val codeLength = (barangay?.voucherCodeLength ?: settings.voucherCodeLength).coerceIn(4, 12)
                val codeCharset = barangay?.voucherCodeCharset ?: settings.voucherCodeCharset
                val headerSnapshot = (barangay?.hotspotHeaderName ?: settings.hotspotHeaderName)
                    .ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
                val server = (barangay?.hotspotServer ?: settings.hotspotServer)
                    .ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_SERVER }

                if (targetHost.isBlank() || targetUser.isBlank()) {
                    return@withContext AuthResult.Error(
                        "Configure Router Host/IP and API Username before approving orders."
                    )
                }

                val approvalTime = System.currentTimeMillis()
                val mikhmonComment = order.mikrotikComment.ifBlank {
                    formatMikhmonComment(
                        orderId = order.id,
                        resellerName = order.resellerName,
                        timestampMillis = approvalTime
                    )
                }

                // Atomically lock the order to PROCESSING before any generation begins
                val lockRows = voucherOrderDao.lockOrderForProcessing(
                    orderId = order.id,
                    mikrotikComment = mikhmonComment,
                    hotspotHeaderName = headerSnapshot
                )
                if (lockRows != 1) {
                    return@withContext AuthResult.Error("Order #${order.id} is already processing or modified.")
                }
                lockedInDb = true

                // Rehydrate & normalize line items strictly by requested total quantity (never shrink to 1 per price item)
                val rawItems = order.lineItems()
                shouldEncodeBatch = order.batchItemsJson.isNotBlank() || rawItems.size > 1
                trackedItems = rawItems.map { item ->
                    item.copy(
                        mikrotikProfile = item.mikrotikProfile.trim().ifBlank { "default" },
                        generatedCodes = item.generatedCodes
                            .map { it.trim() }
                            .filter(::isValidVoucherCode)
                            .distinct()
                    )
                }.toMutableList()

                val totalRequested = maxOf(order.quantity, trackedItems.sumOf { it.quantity.coerceAtLeast(0) })
                    .coerceAtLeast(0)
                if (totalRequested <= 0) {
                    persistGenerationProgress(order.id, emptyList(), trackedItems, shouldEncodeBatch, releaseToPending = true)
                    lockedInDb = false
                    return@withContext AuthResult.Error("Order #${order.id} has an invalid requested quantity (0).")
                }

                // Repair corrupted line-item quantities (e.g. qty=1 from stub voucherDetails on a 100-pc order)
                if (trackedItems.isEmpty()) {
                    trackedItems.add(
                        OrderLineItem(
                            promoId = order.promoId,
                            promoTitle = order.promoTitle,
                            promoDuration = VoucherOrderEntity.extractDurationLabel(order.promoTitle),
                            mikrotikProfile = order.mikrotikProfile.ifBlank { "default" },
                            unitPrice = order.unitPrice,
                            quantity = totalRequested,
                            lineTotal = order.totalPrice,
                            discountAmount = order.discountAmount,
                            netAmountToPay = order.netAmountToPay,
                            generatedCodes = order.codesList()
                                .map { it.trim() }
                                .filter(::isValidVoucherCode)
                                .distinct()
                        )
                    )
                } else {
                    val itemsQtySum = trackedItems.sumOf { it.quantity.coerceAtLeast(0) }
                    if (trackedItems.size == 1 && trackedItems[0].quantity < totalRequested) {
                        val only = trackedItems[0]
                        val lineTotal = if (order.totalPrice > 0.0) order.totalPrice else only.unitPrice * totalRequested
                        val discount = if (order.discountAmount > 0.0) order.discountAmount else lineTotal * (order.commissionPercent / 100.0)
                        trackedItems[0] = only.copy(
                            quantity = totalRequested,
                            lineTotal = lineTotal,
                            discountAmount = discount,
                            netAmountToPay = (lineTotal - discount).coerceAtLeast(0.0)
                        )
                        shouldEncodeBatch = true
                    } else if (itemsQtySum < totalRequested) {
                        val missingQty = totalRequested - itemsQtySum
                        val firstIdx = 0
                        val target = trackedItems[firstIdx]
                        val fixedQty = target.quantity + missingQty
                        val fixedTotal = if (target.unitPrice > 0.0) target.unitPrice * fixedQty else target.lineTotal
                        val fixedDiscount = fixedTotal * (order.commissionPercent / 100.0)
                        trackedItems[firstIdx] = target.copy(
                            quantity = fixedQty,
                            lineTotal = fixedTotal,
                            discountAmount = fixedDiscount,
                            netAmountToPay = (fixedTotal - fixedDiscount).coerceAtLeast(0.0)
                        )
                        shouldEncodeBatch = true
                    }
                }

                // Collect already-assigned valid codes; only attach unassigned flat codes for single-promo orders
                // so multi-promo items are strictly matched by their isolated comment and profile during router recovery.
                val isMultiPromo = trackedItems.size > 1
                val globalCodesSet = linkedSetOf<String>()
                trackedItems.forEach { globalCodesSet.addAll(it.generatedCodes) }
                val assignedCodes = trackedItems.flatMap { it.generatedCodes }.toMutableSet()
                val flatOrderCodes = order.codesList().map { it.trim() }.filter(::isValidVoucherCode).distinct()
                if (!isMultiPromo && trackedItems.size == 1) {
                    val slot = trackedItems[0]
                    val unassignedExisting = flatOrderCodes.filter { it !in assignedCodes }
                    val openSlots = (slot.quantity - slot.generatedCodes.size).coerceAtLeast(0)
                    if (unassignedExisting.isNotEmpty() && openSlots > 0) {
                        val toAttach = unassignedExisting.take(openSlots)
                        trackedItems[0] = slot.copy(generatedCodes = (slot.generatedCodes + toAttach).distinct())
                        toAttach.forEach {
                            assignedCodes.add(it)
                            globalCodesSet.add(it)
                        }
                    }
                }
                trackedAllCodes = globalCodesSet.toMutableList()

                // Persist PROCESSING + base comment immediately on the server so HTTP timeouts never reset to PENDING or 0.
                val initialProcessingOrder = order.copy(
                    status = VoucherOrderEntity.STATUS_PROCESSING,
                    generatedCodes = trackedAllCodes.joinToString("\n"),
                    batchItemsJson = if (shouldEncodeBatch || isMultiPromo) {
                        VoucherOrderEntity.encodeLineItems(trackedItems)
                    } else "",
                    mikrotikComment = mikhmonComment,
                    hotspotHeaderName = headerSnapshot
                )
                runCatching {
                    relaySync.pushOrderProgressToServer(
                        order = initialProcessingOrder,
                        remainingQty = (totalRequested - trackedAllCodes.size).coerceAtLeast(0),
                        deltaCodes = emptyList(),
                        statusOverride = VoucherOrderEntity.STATUS_PROCESSING
                    )
                }

                val excludedCodes = globalCodesSet.toMutableSet()

                // Generate and verify each promo group separately with isolated comment and strict profile guard.
                for (itemIndex in trackedItems.indices) {
                    val item = trackedItems[itemIndex]
                    val expectedProfile = item.mikrotikProfile.trim().ifBlank { "default" }
                    val groupComment = formatPromoGroupComment(
                        baseComment = mikhmonComment,
                        itemIndex = itemIndex,
                        profile = expectedProfile,
                        isMultiPromo = isMultiPromo
                    )
                    val existingForItem = item.generatedCodes
                        .map { it.trim() }
                        .filter(::isValidVoucherCode)
                        .distinct()
                        .toMutableList()

                    // Local helper: filtered ?comment=<groupComment> reconciliation (never dumps all hotspot users).
                    suspend fun reconcileGroupFromRouter(): String? {
                        val existingRouterUsers = mikrotikClient.fetchHotspotUsersWithMode(
                            routerHostPort = targetHost,
                            username = targetUser,
                            password = targetPass,
                            apiMode = targetMode,
                            commentFilter = groupComment,
                            proplist = ".id,name,comment,profile"
                        )
                        return when (existingRouterUsers) {
                            is MikrotikResult.Success -> {
                                val orderCommentPrefix = "vc-${order.id}-"
                                val newlyAttachedForGroup = mutableListOf<String>()
                                for (routerUser in existingRouterUsers.data) {
                                    val code = routerUser.name.trim()
                                    if (!isValidVoucherCode(code)) continue
                                    excludedCodes.add(code)
                                    if (code in globalCodesSet || existingForItem.size >= item.quantity) continue
                                    val userComment = routerUser.comment.trim()
                                    val commentMatches = if (isMultiPromo) {
                                        userComment.equals(groupComment, ignoreCase = true)
                                    } else {
                                        userComment.equals(groupComment, ignoreCase = true) ||
                                            userComment.startsWith(orderCommentPrefix, ignoreCase = true)
                                    }
                                    // Strict profile guard: never attach a mismatched-profile router user to this promo slot.
                                    val profileMatches = routerUser.profile.trim().equals(expectedProfile, ignoreCase = true)
                                    if (commentMatches && profileMatches) {
                                        existingForItem.add(code)
                                        globalCodesSet.add(code)
                                        newlyAttachedForGroup.add(code)
                                    }
                                }
                                if (newlyAttachedForGroup.isNotEmpty()) {
                                    trackedItems[itemIndex] = item.copy(generatedCodes = existingForItem.toList())
                                    trackedAllCodes = globalCodesSet.toMutableList()
                                    persistGenerationProgress(
                                        orderId = order.id,
                                        codesList = trackedAllCodes,
                                        items = trackedItems,
                                        shouldEncodeBatch = shouldEncodeBatch,
                                        releaseToPending = false
                                    )
                                    val progressOrder = order.copy(
                                        status = VoucherOrderEntity.STATUS_PROCESSING,
                                        generatedCodes = trackedAllCodes.joinToString("\n"),
                                        batchItemsJson = if (shouldEncodeBatch || isMultiPromo) {
                                            VoucherOrderEntity.encodeLineItems(trackedItems)
                                        } else "",
                                        mikrotikComment = mikhmonComment,
                                        hotspotHeaderName = headerSnapshot
                                    )
                                    val remainingAfterAttach = (totalRequested - trackedAllCodes.size).coerceAtLeast(0)
                                    runCatching {
                                        relaySync.pushOrderProgressToServer(
                                            order = progressOrder,
                                            remainingQty = remainingAfterAttach,
                                            deltaCodes = newlyAttachedForGroup,
                                            statusOverride = VoucherOrderEntity.STATUS_PROCESSING
                                        )
                                    }
                                }
                                null
                            }
                            is MikrotikResult.Error -> {
                                if (barangay != null) {
                                    barangayDao.updateConnectionStatus(
                                        barangayId = barangay.id,
                                        status = BarangayEntity.STATUS_OFFLINE,
                                        message = existingRouterUsers.message,
                                        testedAt = System.currentTimeMillis()
                                    )
                                }
                                existingRouterUsers.message
                            }
                        }
                    }

                    // Isolated filtered router guard before generating any new vouchers for this promo group.
                    val initialCheckError = reconcileGroupFromRouter()
                    if (initialCheckError != null) {
                        persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                        lockedInDb = false
                        val savedCount = trackedAllCodes.size
                        val leftCount = (totalRequested - savedCount).coerceAtLeast(0)
                        return@withContext AuthResult.Error(
                            "Could not check existing MikroTik users for ${item.promoTitle} ($expectedProfile): $initialCheckError Saved $savedCount/$totalRequested — $leftCount remaining."
                        )
                    }

                    var remainingForItem = (item.quantity - existingForItem.size).coerceAtLeast(0)
                    if (remainingForItem == 0) {
                        trackedItems[itemIndex] = item.copy(generatedCodes = existingForItem.toList())
                        continue
                    }

                    val (resolvedServer, resolvedLimit) = resolveVoucherConfig(
                        profile = expectedProfile,
                        editedTimeLimit = null,
                        hotspotServer = server
                    )

                    var regenRound = 0
                    var partialReconcileRound = 0
                    while (remainingForItem > 0 && regenRound <= MAX_COLLISION_REGEN_ROUNDS) {
                        val newCodesForItem = generateUniqueVoucherCodes(
                            quantity = remainingForItem,
                            codeLength = codeLength,
                            charsetType = codeCharset,
                            excludedCodes = excludedCodes
                        )?.toList() ?: run {
                            persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                            lockedInDb = false
                            return@withContext AuthResult.Error(
                                "Could not generate $remainingForItem remaining unique codes for ${item.promoTitle} (length $codeLength). ${trackedAllCodes.size}/$totalRequested saved."
                            )
                        }

                        val chunks = newCodesForItem.chunked(effectiveChunkSize)
                        var roundCollisionsOrMismatches = 0
                        var roundHadFailure = false
                        var roundConfirmedAny = false
                        var roundFailedMessage = ""

                        for ((chunkIndex, chunk) in chunks.withIndex()) {
                            // Single socket-retry layer lives on the relay; Android sends one request per batch chunk.
                            val finalOutcome = mikrotikClient.generateVouchersBatchWithMode(
                                routerHostPort = targetHost,
                                username = targetUser,
                                password = targetPass,
                                server = resolvedServer,
                                profile = expectedProfile,
                                codes = chunk,
                                comment = groupComment,
                                apiMode = targetMode,
                                ticketId = order.remoteId,
                                orderId = order.id,
                                requestedQty = totalRequested,
                                limitUptime = resolvedLimit.orEmpty(),
                                promoTitle = item.promoTitle,
                                unitPrice = item.unitPrice
                            )

                            when (finalOutcome) {
                                is MikrotikResult.Success -> {
                                    val confirmedDelta = mutableListOf<String>()
                                    finalOutcome.data.confirmedCodes
                                        .map { it.trim() }
                                        .filter(::isValidVoucherCode)
                                        .forEach { code ->
                                            excludedCodes.add(code)
                                            if (code !in existingForItem && existingForItem.size < item.quantity) {
                                                existingForItem.add(code)
                                                if (globalCodesSet.add(code)) confirmedDelta.add(code)
                                            }
                                        }
                                    if (confirmedDelta.isNotEmpty()) {
                                        roundConfirmedAny = true
                                    }
                                    val chunkCollided = finalOutcome.data.collidedCodes
                                        .map { it.trim() }
                                        .filter(::isValidVoucherCode)
                                    val chunkMismatched = finalOutcome.data.mismatchedCodes
                                        .map { it.trim() }
                                        .filter(::isValidVoucherCode)
                                    val chunkFailed = finalOutcome.data.failedCodes
                                        .map { it.trim() }
                                        .filter(::isValidVoucherCode)
                                    chunkCollided.forEach { excludedCodes.add(it) }
                                    chunkMismatched.forEach { excludedCodes.add(it) }

                                    trackedAllCodes = globalCodesSet.toMutableList()
                                    trackedItems[itemIndex] = item.copy(generatedCodes = existingForItem.toList())

                                    // Persist completed/partial chunk locally immediately (including HTTP 502 partial results).
                                    persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = false)
                                    val alreadyPersistedOnRelay = finalOutcome.data.isHttpSuccess &&
                                        finalOutcome.data.persistedToServer &&
                                        finalOutcome.data.serverStatus.equals(VoucherOrderEntity.STATUS_PROCESSING, ignoreCase = true)
                                    if (!alreadyPersistedOnRelay && confirmedDelta.isNotEmpty()) {
                                        val savedNow = trackedAllCodes.size
                                        val leftNow = (totalRequested - savedNow).coerceAtLeast(0)
                                        val progressOrder = order.copy(
                                            status = VoucherOrderEntity.STATUS_PROCESSING,
                                            generatedCodes = trackedAllCodes.joinToString("\n"),
                                            batchItemsJson = if (shouldEncodeBatch || isMultiPromo) {
                                                VoucherOrderEntity.encodeLineItems(trackedItems)
                                            } else "",
                                            mikrotikComment = mikhmonComment,
                                            hotspotHeaderName = headerSnapshot
                                        )
                                        runCatching {
                                            relaySync.pushOrderProgressToServer(
                                                order = progressOrder,
                                                remainingQty = leftNow,
                                                deltaCodes = confirmedDelta,
                                                statusOverride = VoucherOrderEntity.STATUS_PROCESSING
                                            )
                                        }
                                    }

                                    if (chunkFailed.isNotEmpty() || !finalOutcome.data.isHttpSuccess) {
                                        roundHadFailure = true
                                        roundFailedMessage = buildString {
                                            if (!finalOutcome.data.isHttpSuccess) {
                                                append("HTTP ${finalOutcome.data.httpStatusCode}")
                                                if (finalOutcome.data.serverErrorMessage.isNotBlank()) {
                                                    append(" (${finalOutcome.data.serverErrorMessage})")
                                                }
                                            }
                                            if (chunkFailed.isNotEmpty()) {
                                                if (isNotEmpty()) append(", ")
                                                append("${chunkFailed.size} failed")
                                            }
                                            if (chunkCollided.isNotEmpty()) {
                                                if (isNotEmpty()) append(", ")
                                                append("${chunkCollided.size} collided")
                                            }
                                            if (chunkMismatched.isNotEmpty()) {
                                                if (isNotEmpty()) append(", ")
                                                append("${chunkMismatched.size} profile-mismatched")
                                            }
                                        }
                                        break
                                    }
                                    roundCollisionsOrMismatches += chunkCollided.size + chunkMismatched.size
                                }
                                is MikrotikResult.Error -> {
                                    // Release local lock so Retry Remaining is tappable, keeping all saved codes intact.
                                    // Server status stays PROCESSING and is never reset to PENDING or 0.
                                    persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                                    lockedInDb = false
                                    if (barangay != null) {
                                        barangayDao.updateConnectionStatus(
                                            barangayId = barangay.id,
                                            status = BarangayEntity.STATUS_OFFLINE,
                                            message = finalOutcome.message,
                                            testedAt = System.currentTimeMillis()
                                        )
                                    }
                                    val savedCount = trackedAllCodes.size
                                    val leftCount = (totalRequested - savedCount).coerceAtLeast(0)
                                    return@withContext AuthResult.Error(
                                        "Batch generation error on chunk ${chunkIndex + 1}/${chunks.size} (${item.promoTitle}): ${finalOutcome.message} Saved $savedCount/$totalRequested — retry will generate only the remaining $leftCount."
                                    )
                                }
                            }

                            val hasMoreChunks = chunkIndex < chunks.lastIndex || itemIndex < trackedItems.lastIndex
                            if (hasMoreChunks) {
                                delay(GENERATION_CHUNK_PAUSE_MS)
                            }
                        }

                        remainingForItem = (item.quantity - existingForItem.size).coerceAtLeast(0)
                        if (roundHadFailure) {
                            // After partial progress, reconcile existing router vouchers before retrying remaining codes.
                            if (remainingForItem > 0 && roundConfirmedAny && partialReconcileRound < MAX_PARTIAL_RECONCILE_RETRIES) {
                                partialReconcileRound++
                                delay(GENERATION_CHUNK_PAUSE_MS)
                                val reconcileErr = reconcileGroupFromRouter()
                                if (reconcileErr == null) {
                                    remainingForItem = (item.quantity - existingForItem.size).coerceAtLeast(0)
                                    continue
                                }
                            }
                            persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                            lockedInDb = false
                            val savedCount = trackedAllCodes.size
                            val leftCount = (totalRequested - savedCount).coerceAtLeast(0)
                            return@withContext AuthResult.Error(
                                "Partial batch result ($roundFailedMessage for ${item.promoTitle} [$expectedProfile]). Saved $savedCount/$totalRequested — tap Retry Remaining to generate only the remaining $leftCount."
                            )
                        }
                        if (remainingForItem > 0) {
                            if (roundCollisionsOrMismatches > 0 && regenRound < MAX_COLLISION_REGEN_ROUNDS) {
                                regenRound++
                                delay(GENERATION_CHUNK_PAUSE_MS)
                            } else {
                                persistGenerationProgress(order.id, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                                lockedInDb = false
                                val savedCount = trackedAllCodes.size
                                val leftCount = (totalRequested - savedCount).coerceAtLeast(0)
                                val reason = if (roundCollisionsOrMismatches > 0) {
                                    "$roundCollisionsOrMismatches collision/profile mismatch(es) remained after $MAX_COLLISION_REGEN_ROUNDS auto-regen rounds"
                                } else {
                                    "relay returned fewer confirmed codes than requested"
                                }
                                return@withContext AuthResult.Error(
                                    "Stopped ${item.promoTitle} ($expectedProfile): $reason. Saved $savedCount/$totalRequested — $leftCount remaining."
                                )
                            }
                        }
                    }
                }

                // Strict completion verification: only approve when ALL requested quantities match with valid codes.
                val cleanFinalCodes = trackedAllCodes
                    .map { it.trim() }
                    .filter(::isValidVoucherCode)
                    .distinct()
                val allItemsComplete = trackedItems.all { item ->
                    val validItemCodes = item.generatedCodes
                        .map { it.trim() }
                        .filter(::isValidVoucherCode)
                        .distinct()
                    validItemCodes.size == item.quantity
                }
                if (!allItemsComplete || cleanFinalCodes.size != totalRequested) {
                    persistGenerationProgress(order.id, cleanFinalCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                    lockedInDb = false
                    val remaining = (totalRequested - cleanFinalCodes.size).coerceAtLeast(0)
                    return@withContext AuthResult.Error(
                        "Incomplete generation (${cleanFinalCodes.size}/$totalRequested). Retry Order #${order.id} to generate the remaining $remaining tickets."
                    )
                }

                if (barangay != null) {
                    barangayDao.updateConnectionStatus(
                        barangayId = barangay.id,
                        status = BarangayEntity.STATUS_ONLINE,
                        message = "Pushed ${cleanFinalCodes.size} vouchers (${order.itemizedSummaryText()})",
                        testedAt = approvalTime
                    )
                }

                lockedInDb = false
                persistApprovedOrder(
                    order = order,
                    codesList = cleanFinalCodes,
                    updatedLineItems = trackedItems,
                    mikhmonComment = mikhmonComment,
                    headerSnapshot = headerSnapshot,
                    approvalTime = approvalTime,
                    syncToServer = true
                )
            } catch (ce: CancellationException) {
                if (lockedInDb) {
                    runCatching {
                        persistGenerationProgress(orderId, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                    }
                }
                throw ce
            } catch (t: Throwable) {
                if (lockedInDb) {
                    runCatching {
                        persistGenerationProgress(orderId, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                    }
                }
                AuthResult.Error(t.message ?: "Unexpected error during ticket generation. Saved progress can be retried safely.")
            } finally {
                approvingOrderIds.remove(orderId)
            }
        }

    suspend fun approveOrderOfflinePreview(orderId: Long): AuthResult<VoucherOrderEntity> =
        withContext(Dispatchers.IO) {
            if (!approvingOrderIds.add(orderId)) {
                return@withContext AuthResult.Error("Order #$orderId is already processing.")
            }

            var lockedInDb = false
            var trackedItems: MutableList<OrderLineItem> = mutableListOf()
            var trackedAllCodes: MutableList<String> = mutableListOf()
            var shouldEncodeBatch = false

            try {
                ensureDefaultsSeeded()
                val order = voucherOrderDao.getOrderById(orderId)
                    ?: return@withContext AuthResult.Error("Order not found.")
                if (order.status != VoucherOrderEntity.STATUS_PENDING) {
                    return@withContext AuthResult.Error("Order is no longer pending.")
                }

                val barangay = order.barangayId?.let { barangayDao.getBarangayById(it) }
                val settings = adminSettingsDao.getSettings() ?: AdminSettingsEntity()
                val codeLength = (barangay?.voucherCodeLength ?: settings.voucherCodeLength).coerceIn(4, 12)
                val codeCharset = barangay?.voucherCodeCharset ?: settings.voucherCodeCharset
                val headerSnapshot = (barangay?.hotspotHeaderName ?: settings.hotspotHeaderName)
                    .ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }

                val approvalTime = System.currentTimeMillis()
                val mikhmonComment = order.mikrotikComment.ifBlank {
                    formatMikhmonComment(
                        orderId = order.id,
                        resellerName = order.resellerName,
                        timestampMillis = approvalTime
                    )
                }

                val lockRows = voucherOrderDao.lockOrderForProcessing(
                    orderId = order.id,
                    mikrotikComment = mikhmonComment,
                    hotspotHeaderName = headerSnapshot
                )
                if (lockRows != 1) {
                    return@withContext AuthResult.Error("Order #${order.id} is already processing or modified.")
                }
                lockedInDb = true

                val items = order.lineItems()
                shouldEncodeBatch = order.batchItemsJson.isNotBlank() || items.size > 1
                trackedItems = items.map { item ->
                    item.copy(
                        generatedCodes = item.generatedCodes
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                    )
                }.toMutableList()

                val globalCodesSet = linkedSetOf<String>()
                trackedItems.forEach { globalCodesSet.addAll(it.generatedCodes) }
                order.codesList().forEach { globalCodesSet.add(it) }

                for (itemIndex in trackedItems.indices) {
                    val item = trackedItems[itemIndex]
                    val remaining = (item.quantity - item.generatedCodes.size).coerceAtLeast(0)
                    if (remaining == 0) continue
                    val newCodes = generateUniqueVoucherCodes(
                        quantity = remaining,
                        codeLength = codeLength,
                        charsetType = codeCharset,
                        excludedCodes = globalCodesSet
                    )?.toList() ?: run {
                        persistGenerationProgress(order.id, globalCodesSet.toList(), trackedItems, shouldEncodeBatch, releaseToPending = true)
                        lockedInDb = false
                        return@withContext AuthResult.Error("Failed to generate preview voucher codes.")
                    }
                    globalCodesSet.addAll(newCodes)
                    trackedItems[itemIndex] = item.copy(generatedCodes = item.generatedCodes + newCodes)
                }
                trackedAllCodes = globalCodesSet.toMutableList()

                val previewComment = if (mikhmonComment.startsWith("PREVIEW-", ignoreCase = true)) {
                    mikhmonComment
                } else {
                    "PREVIEW-$mikhmonComment"
                }

                lockedInDb = false
                // Offline Preview MUST stay strictly local and never mark the order APPROVED on the VPS relay
                persistApprovedOrder(
                    order = order,
                    codesList = trackedAllCodes.distinct(),
                    updatedLineItems = trackedItems,
                    mikhmonComment = previewComment,
                    headerSnapshot = headerSnapshot,
                    approvalTime = approvalTime,
                    syncToServer = false
                )
            } catch (ce: CancellationException) {
                if (lockedInDb) {
                    runCatching {
                        persistGenerationProgress(orderId, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                    }
                }
                throw ce
            } catch (t: Throwable) {
                if (lockedInDb) {
                    runCatching {
                        persistGenerationProgress(orderId, trackedAllCodes, trackedItems, shouldEncodeBatch, releaseToPending = true)
                    }
                }
                AuthResult.Error(t.message ?: "Failed to generate preview voucher codes.")
            } finally {
                approvingOrderIds.remove(orderId)
            }
        }

    private suspend fun persistGenerationProgress(
        orderId: Long,
        codesList: List<String>,
        items: List<OrderLineItem>,
        shouldEncodeBatch: Boolean,
        releaseToPending: Boolean
    ) {
        val codesJoined = codesList.map { it.trim() }.filter(::isValidVoucherCode).distinct().joinToString("\n")
        val batchJson = if (shouldEncodeBatch || items.size > 1) {
            VoucherOrderEntity.encodeLineItems(items)
        } else {
            ""
        }
        if (releaseToPending) {
            voucherOrderDao.releaseProcessingOrderToPending(
                orderId = orderId,
                generatedCodes = codesJoined,
                batchItemsJson = batchJson
            )
        } else {
            voucherOrderDao.updateOrderGenerationProgress(
                orderId = orderId,
                generatedCodes = codesJoined,
                batchItemsJson = batchJson
            )
        }
    }

    suspend fun rejectOrder(orderId: Long, reason: String? = null): AuthResult<Unit> =
        withContext(Dispatchers.IO) {
            val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() } ?: "Rejected by Admin"
            val now = System.currentTimeMillis()
            val updated = voucherOrderDao.rejectOrderIfPending(
                orderId = orderId,
                newStatus = VoucherOrderEntity.STATUS_REJECTED,
                reason = cleanReason,
                rejectedAt = now
            )
            if (updated == 0) {
                return@withContext AuthResult.Error("Order not found or already processed.")
            }
            voucherOrderDao.getOrderById(orderId)?.let { rejected ->
                runCatching { relaySync.pushOrderRejectionToServer(rejected) }
            }
            AuthResult.Success(Unit)
        }

    private suspend fun persistApprovedOrder(
        order: VoucherOrderEntity,
        codesList: List<String>,
        updatedLineItems: List<OrderLineItem>,
        mikhmonComment: String,
        headerSnapshot: String,
        approvalTime: Long,
        syncToServer: Boolean = true
    ): AuthResult<VoucherOrderEntity> {
        val codesJoined = codesList.map { it.trim() }.filter(::isValidVoucherCode).distinct().joinToString("\n")
        val updatedBatchJson = if (order.batchItemsJson.isNotBlank() || updatedLineItems.size > 1) {
            VoucherOrderEntity.encodeLineItems(updatedLineItems)
        } else {
            ""
        }
        val result = database.withTransaction {
            val updatedRows = voucherOrderDao.approveOrderIfPending(
                orderId = order.id,
                newStatus = VoucherOrderEntity.STATUS_APPROVED,
                generatedCodes = codesJoined,
                batchItemsJson = updatedBatchJson,
                mikrotikComment = mikhmonComment,
                hotspotHeaderName = headerSnapshot,
                approvedAt = approvalTime
            )
            if (updatedRows != 1) {
                return@withTransaction AuthResult.Error("Order was already modified. Please refresh.")
            }

            val approvedOrder = order.copy(
                status = VoucherOrderEntity.STATUS_APPROVED,
                generatedCodes = codesJoined,
                batchItemsJson = updatedBatchJson,
                mikrotikComment = mikhmonComment,
                hotspotHeaderName = headerSnapshot,
                approvedAt = approvalTime
            )
            val newCodeEntities = approvedOrder.stubEntries()
                .filter { isValidVoucherCode(it.code) }
                .map { entry ->
                VoucherCodeEntity(
                    orderId = approvedOrder.id,
                    resellerId = approvedOrder.resellerId,
                    resellerMobileNumber = approvedOrder.resellerMobileNumber,
                    barangayId = approvedOrder.barangayId,
                    originBarangay = approvedOrder.originBarangay,
                    code = entry.code.trim(),
                    unitPrice = if (entry.unitPrice > 0.0) entry.unitPrice else approvedOrder.unitPrice,
                    promoTitle = entry.promoTitle.ifBlank { approvedOrder.promoTitle },
                    mikrotikProfile = entry.mikrotikProfile.ifBlank { approvedOrder.mikrotikProfile },
                    hotspotHeaderName = headerSnapshot,
                    mikrotikComment = mikhmonComment,
                    uptimeSeconds = 0L,
                    uptimeRaw = "0s",
                    status = VoucherCodeEntity.STATUS_UNSOLD,
                    usageReason = null,
                    createdAt = approvalTime,
                    usedAt = null
                )
            }
            if (newCodeEntities.isNotEmpty()) {
                voucherCodeDao.insertIgnoreAll(newCodeEntities)
            }
            AuthResult.Success(approvedOrder)
        }
        if (result is AuthResult.Success && syncToServer) {
            val syncedOk = runCatching { relaySync.pushOrderApprovalToServer(result.data) }
                .getOrDefault(false)
            if (!syncedOk) {
                return AuthResult.Error(
                    "Vouchers generated on MikroTik & saved locally (${codesList.distinct().size} pcs), but relay sync failed. Tap Refresh to retry syncing Order #${result.data.id} to reseller account."
                )
            }
        }
        return result
    }

    private fun generateUniqueVoucherCodes(
        quantity: Int,
        codeLength: Int,
        charsetType: String,
        excludedCodes: Set<String> = emptySet()
    ): LinkedHashSet<String>? {
        val uniqueCodes = LinkedHashSet<String>(quantity)
        var guard = 0
        val maxAttempts = (quantity + excludedCodes.size).coerceAtLeast(1) * 30
        while (uniqueCodes.size < quantity && guard < maxAttempts) {
            guard++
            val candidate = buildVoucherCode(codeLength, charsetType)
            if (candidate !in excludedCodes) {
                uniqueCodes.add(candidate)
            }
        }
        return if (uniqueCodes.size < quantity) null else uniqueCodes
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
        const val MAX_TOTAL_TICKETS = 200
        const val DEFAULT_GENERATION_CHUNK_SIZE = 25
        private const val GENERATION_CHUNK_PAUSE_MS = 400L
        private const val MAX_COLLISION_REGEN_ROUNDS = 2
        private const val MAX_PARTIAL_RECONCILE_RETRIES = 2
        private const val ALPHABET_UPPER_ALPHANUMERIC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private const val ALPHABET_UPPER_ALPHA = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        private const val ALPHABET_NUMERIC = "0123456789"
        private const val ALPHABET_LOWER_ALPHANUMERIC = "abcdefghjkmnpqrstuvwxyz23456789"

        data class PricingBreakdown(
            val totalPrice: Double,
            val discountAmount: Double,
            val netAmountToPay: Double
        )

        fun computeMonthlySummary(
            orders: List<VoucherOrderEntity>,
            month: MonthYearKey
        ): MonthlySummaryStats {
            val approvedInMonth = orders.filter { order ->
                order.status == VoucherOrderEntity.STATUS_APPROVED &&
                    month.matches(order.approvedAt ?: order.createdAt)
            }
            val bought = approvedInMonth.sumOf { it.quantity }
            val redeemed = approvedInMonth.sumOf { it.safeRedeemedCount }
            val remaining = (bought - redeemed).coerceAtLeast(0)
            val gross = roundCurrency(approvedInMonth.sumOf { it.totalPrice })
            val commission = roundCurrency(approvedInMonth.sumOf { it.discountAmount })
            val netAdmin = roundCurrency(approvedInMonth.sumOf { it.netAmountToPay })
            val promoBreakdown = approvedInMonth
                .flatMap { order ->
                    val items = order.lineItems()
                    var remainingOrderRedeemed = order.safeRedeemedCount
                    items.map { item ->
                        val itemRedeemed = if (item.redeemedCount > 0) {
                            item.redeemedCount.coerceAtMost(item.quantity)
                        } else if (remainingOrderRedeemed > 0) {
                            val allocated = remainingOrderRedeemed.coerceAtMost(item.quantity)
                            remainingOrderRedeemed -= allocated
                            allocated
                        } else {
                            0
                        }
                        Triple(order.id, item, itemRedeemed)
                    }
                }
                .groupBy { (_, item, _) -> item.promoTitle }
                .map { (title, entries) ->
                    PromoMonthlyBreakdown(
                        promoTitle = title,
                        unitPrice = entries.firstOrNull()?.second?.unitPrice ?: 0.0,
                        batchCount = entries.map { it.first }.distinct().size,
                        ticketsCount = entries.sumOf { it.second.quantity },
                        redeemedCount = entries.sumOf { it.third },
                        grossSales = roundCurrency(entries.sumOf { it.second.lineTotal }),
                        resellerCommission = roundCurrency(entries.sumOf { it.second.discountAmount }),
                        netAdminShare = roundCurrency(entries.sumOf { it.second.netAmountToPay })
                    )
                }
                .sortedWith(compareBy<PromoMonthlyBreakdown> { it.unitPrice }.thenBy { it.promoTitle })

            return MonthlySummaryStats(
                ticketsBought = bought,
                ticketsRedeemed = redeemed,
                ticketsRemaining = remaining,
                grossSales = gross,
                resellerCommission = commission,
                netAdminShare = netAdmin,
                approvedOrderCount = approvedInMonth.size,
                promoBreakdown = promoBreakdown
            )
        }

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

        private fun isValidVoucherCode(raw: String): Boolean {
            val clean = raw.trim()
            if (clean.isEmpty()) return false
            val lower = clean.lowercase(Locale.US)
            return lower != "undefined" && lower != "null" && lower != "nan"
        }

        private fun formatPromoGroupComment(
            baseComment: String,
            itemIndex: Int,
            profile: String,
            isMultiPromo: Boolean
        ): String {
            if (!isMultiPromo) return baseComment
            val slug = profile.trim()
                .replace(Regex("[^A-Za-z0-9_-]"), "")
                .ifBlank { "item" }
                .take(18)
            return "$baseComment-p${itemIndex + 1}-$slug"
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

        fun calculateBatchPricing(
            items: List<Pair<Double, Int>>,
            commissionPercent: Double
        ): PricingBreakdown {
            val safeCommission = commissionPercent.coerceIn(0.0, 100.0)
            val grossTotal = roundCurrency(items.sumOf { (price, qty) -> price * qty.coerceAtLeast(0) })
            val discount = roundCurrency(grossTotal * (safeCommission / 100.0))
            val net = roundCurrency((grossTotal - discount).coerceAtLeast(0.0))
            return PricingBreakdown(
                totalPrice = grossTotal,
                discountAmount = discount,
                netAmountToPay = net
            )
        }

        fun roundCurrency(value: Double): Double = (value * 100.0).roundToLong() / 100.0

        fun formatPromoLabel(price: Double, title: String): String {
            val priceText = if (price % 1.0 == 0.0) {
                "₱${price.toInt()}"
            } else {
                "₱${"%.2f".format(Locale.US, price)}"
            }
            val cleanTitle = VoucherOrderEntity.normalizePesoText(title).trim()
            return "$priceText - $cleanTitle"
        }

        fun defaultPromoDrafts(): List<PromoDraft> = listOf(
            PromoDraft(
                title = "3 Hours",
                price = 10.0,
                mikrotikProfile = "3hrs-10php",
                isActive = true
            ),
            PromoDraft(
                title = "1 Day",
                price = 20.0,
                mikrotikProfile = "1day-20php",
                isActive = true
            ),
            PromoDraft(
                title = "3 Days",
                price = 50.0,
                mikrotikProfile = "3days-50php",
                isActive = true
            )
        )

        private fun defaultPromos(): List<TicketPromoEntity> = defaultPromoDrafts().map { draft ->
            TicketPromoEntity(
                barangayId = null,
                title = draft.title,
                price = draft.price,
                mikrotikProfile = draft.mikrotikProfile,
                isActive = draft.isActive
            )
        }

        private fun samplePromosForBarangay(
            barangayId: Long,
            barangayIndex: Int
        ): List<TicketPromoEntity> {
            val drafts = when (barangayIndex % 4) {
                0 -> listOf(
                    PromoDraft("1 Hour", 5.0, "1hr-5php"),
                    PromoDraft("3 Hours", 10.0, "3hrs-10php"),
                    PromoDraft("1 Day", 20.0, "1day-20php"),
                    PromoDraft("3 Days", 50.0, "3days-50php")
                )
                1 -> listOf(
                    PromoDraft("3 Hours", 10.0, "3hrs-10php"),
                    PromoDraft("1 Day", 20.0, "1day-20php"),
                    PromoDraft("3 Days", 50.0, "3days-50php"),
                    PromoDraft("7 Days", 100.0, "7days-100php")
                )
                2 -> listOf(
                    PromoDraft("4 Hours", 10.0, "4hrs-10php"),
                    PromoDraft("1 Day", 25.0, "1day-25php"),
                    PromoDraft("3 Days", 60.0, "3days-60php")
                )
                else -> listOf(
                    PromoDraft("2 Hours", 10.0, "2hrs-10php"),
                    PromoDraft("12 Hours", 15.0, "12hrs-15php"),
                    PromoDraft("1 Day", 20.0, "1day-20php"),
                    PromoDraft("3 Days", 50.0, "3days-50php")
                )
            }
            return drafts.map { draft ->
                TicketPromoEntity(
                    barangayId = barangayId,
                    title = draft.title,
                    price = draft.price,
                    mikrotikProfile = draft.mikrotikProfile,
                    isActive = draft.isActive
                )
            }
        }
    }
}
