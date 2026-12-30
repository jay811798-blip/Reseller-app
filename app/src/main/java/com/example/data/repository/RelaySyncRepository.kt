package com.example.data.repository

import android.util.Base64
import android.webkit.MimeTypeMap
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.OrderLineItem
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.util.CommissionHelper
import com.example.util.ResellerSessionStore
import com.example.util.StorageHelper
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class RelaySyncSummary(
    val barangaysSynced: Int = 0,
    val promosSynced: Int = 0,
    val resellersSynced: Int = 0,
    val ordersSynced: Int = 0,
    val codesSynced: Int = 0,
    val settingsSynced: Boolean = false,
    val reachedServer: Boolean = false
)

data class ResellerProfilesFetchResult(
    val profiles: List<TicketPromoEntity> = emptyList(),
    val matchedBarangay: BarangayEntity? = null,
    val syncedReseller: ResellerEntity? = null,
    val reachedServer: Boolean = false,
    val errorMessage: String? = null
)

data class RemoteAdminState(
    val mobile: String = "",
    val password: String = "",
    val hasPassword: Boolean = false,
    val updatedAt: Long = 0L,
    val reachedServer: Boolean = false
) {
    val hasCustomCredentials: Boolean
        get() = hasPassword || password.isNotEmpty()
}

data class ServerDeleteResult(
    val ok: Boolean,
    val httpCode: Int = 0,
    val errorMessage: String? = null,
    val activeCount: Int? = null
) {
    val isConflict: Boolean get() = httpCode == 409
}

data class ServerCommissionUpdateResult(
    val ok: Boolean,
    val reseller: ResellerEntity? = null,
    val httpCode: Int = 0,
    val errorMessage: String? = null
)

data class ServerGcashResult(
    val ok: Boolean,
    val settings: AdminSettingsEntity? = null,
    val httpCode: Int = 0,
    val errorMessage: String? = null
)

data class ResellerMonthlyReportResult(
    val reachedServer: Boolean = false,
    val summary: MonthlySummaryStats? = null,
    val purgedCodesCount: Int = 0,
    val errorMessage: String? = null
)

class RelaySyncRepository(
    private val database: AppDatabase,
    relayBaseUrl: String = ""
) {
    private val barangayDao = database.barangayDao()
    private val ticketPromoDao = database.ticketPromoDao()
    private val resellerDao = database.resellerDao()
    private val voucherOrderDao = database.voucherOrderDao()
    private val adminSettingsDao = database.adminSettingsDao()
    private val activationCodeDao = database.activationCodeDao()
    private val syncMutex = Mutex()

    private val baseUrl: String = resolveBaseUrl(relayBaseUrl)
    private val apiKey: String = runCatching { BuildConfig.MIKROTIK_RELAY_API_KEY }
        .getOrDefault("")
        .trim()
        .takeUnless { it.startsWith("YOUR_", ignoreCase = true) }
        .orEmpty()

    @Volatile
    var lastRemotePromoBarangayIds: Set<Long> = emptySet()
        private set

    private val remoteBarangayIdsByKey = ConcurrentHashMap<String, String>()

    fun getRemoteBarangayKey(barangay: BarangayEntity): String {
        val normName = normalizeBarangayKey(barangay.name)
        val tracked = remoteBarangayIdsByKey[normName]?.trim()
        if (!tracked.isNullOrEmpty()) return tracked
        return barangay.name.trim()
    }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .cache(null)
        .build()

    suspend fun hydrateForAdmin(): RelaySyncSummary = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            var reached = false
            val settingsOk = hydrateSettings()
            if (settingsOk) reached = true

            val (barangayCount, promoCount, brReached) = hydrateBarangaysAndPromos()
            if (brReached) reached = true

            val (resellerCount, resReached) = hydrateResellers()
            if (resReached) reached = true

            val (codeCount, codeReached) = hydrateActivationCodes()
            if (codeReached) reached = true

            val (orderCount, orderReached) = hydrateAllOrdersForAdmin()
            if (orderReached) reached = true

            ticketPromoDao.repairPromoMojibake()
            voucherOrderDao.repairPromoMojibake()

            RelaySyncSummary(
                barangaysSynced = barangayCount,
                promosSynced = promoCount,
                resellersSynced = resellerCount,
                ordersSynced = orderCount,
                codesSynced = codeCount,
                settingsSynced = settingsOk,
                reachedServer = reached
            )
        }
    }

    suspend fun fetchRemoteAdmin(): RemoteAdminState = withContext(Dispatchers.IO) {
        val resp = httpRequest("GET", "/api/admin") ?: return@withContext RemoteAdminState(reachedServer = false)
        if (resp.first !in 200..299 || resp.second.isBlank()) {
            return@withContext RemoteAdminState(reachedServer = false)
        }
        runCatching {
            val root = JSONObject(resp.second)
            if (!root.optBoolean("ok", true)) {
                return@runCatching RemoteAdminState(reachedServer = false)
            }
            val adminObj = root.optJSONObject("admin")
            val mobile = adminObj?.optString("mobile").orEmpty()
                .ifBlank { root.optString("mobile") }
                .ifBlank { adminObj?.optString("mobileNumber").orEmpty() }
                .trim()
            val password = root.optString("password")
                .ifBlank { adminObj?.optString("password").orEmpty() }
            val hasPassword = (adminObj?.optBoolean("hasPassword", false) == true) ||
                root.optBoolean("hasPassword", false) ||
                password.isNotEmpty()
            val updatedAt = parseTimestamp(
                adminObj?.opt("updatedAt") ?: root.opt("updatedAt"),
                System.currentTimeMillis()
            )
            RemoteAdminState(
                mobile = mobile,
                password = password,
                hasPassword = hasPassword,
                updatedAt = updatedAt,
                reachedServer = true
            )
        }.getOrDefault(RemoteAdminState(reachedServer = false))
    }

    suspend fun hydrateForReseller(reseller: ResellerEntity): Pair<ResellerEntity, RelaySyncSummary> =
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                var reached = false
                val settingsOk = hydrateSettings()
                if (settingsOk) reached = true

                val (barangayCount, promoCount, brReached) = hydrateBarangaysAndPromos()
                if (brReached) reached = true

                val (resellerCount, resReached) = hydrateResellers()
                if (resReached) reached = true

                val matchedReseller = findResellerByMobile(reseller.mobileNumber) ?: reseller
                val protectedCommission = CommissionHelper.mergeCommission(
                    existing = reseller.commissionRate,
                    incoming = matchedReseller.commissionRate
                )
                val refreshed = if (matchedReseller.commissionRate != protectedCommission) {
                    matchedReseller.copy(commissionRate = protectedCommission).also {
                        resellerDao.updateReseller(it)
                    }
                } else {
                    matchedReseller
                }
                val (orderCount, orderReached) = hydrateOrdersForReseller(
                    mobile = refreshed.mobileNumber,
                    localReseller = refreshed,
                    strictResellerScope = true
                )
                if (orderReached) reached = true

                ticketPromoDao.repairPromoMojibake()
                voucherOrderDao.repairPromoMojibake()

                val summary = RelaySyncSummary(
                    barangaysSynced = barangayCount,
                    promosSynced = promoCount,
                    resellersSynced = resellerCount,
                    ordersSynced = orderCount,
                    settingsSynced = settingsOk,
                    reachedServer = reached
                )
                refreshed to summary
            }
        }

    suspend fun fetchLatestResellerProfiles(reseller: ResellerEntity): ResellerProfilesFetchResult =
        withContext(Dispatchers.IO) {
            syncMutex.withLock {
                val (barangayCount, _, brReached) = hydrateBarangaysAndPromos()
                if (!brReached) {
                    return@withLock ResellerProfilesFetchResult(
                        profiles = emptyList(),
                        matchedBarangay = null,
                        syncedReseller = reseller,
                        reachedServer = false,
                        errorMessage = "Unable to load latest ticket prices. Check your connection and tap Retry."
                    )
                }

                // Always merge the matching reseller from GET /api/resellers so commission/barangay stay in sync
                hydrateResellers()
                // Always pull latest Admin GCash payment details and QR code from GET /api/gcash
                hydrateGcashFromServer()
                val fetchedReseller = findResellerByMobile(reseller.mobileNumber) ?: reseller
                val protectedCommission = CommissionHelper.mergeCommission(
                    existing = reseller.commissionRate,
                    incoming = fetchedReseller.commissionRate
                )
                var latestReseller = if (fetchedReseller.commissionRate != protectedCommission) {
                    fetchedReseller.copy(commissionRate = protectedCommission).also {
                        resellerDao.updateReseller(it)
                    }
                } else {
                    fetchedReseller
                }

                val matchedBarangay = resolveBarangayForReseller(latestReseller)
                if (matchedBarangay == null) {
                    val msg = if (barangayCount == 0) {
                        "No barangay ticket profiles found on the server yet."
                    } else if (latestReseller.originBarangay.isNotBlank()) {
                        "Barangay \"${latestReseller.originBarangay}\" was not found on the server."
                    } else {
                        "No barangay is assigned to your account yet."
                    }
                    return@withLock ResellerProfilesFetchResult(
                        profiles = emptyList(),
                        matchedBarangay = null,
                        syncedReseller = latestReseller,
                        reachedServer = true,
                        errorMessage = msg
                    )
                }

                if (latestReseller.barangayId != matchedBarangay.id || latestReseller.originBarangay.isBlank()) {
                    latestReseller = latestReseller.copy(
                        barangayId = matchedBarangay.id,
                        originBarangay = matchedBarangay.originLabel.ifBlank { matchedBarangay.name }
                    )
                    resellerDao.updateReseller(latestReseller)
                }

                // Only emit server-confirmed profiles for this barangay — never hardcoded defaults
                val serverPromos = if (matchedBarangay.id in lastRemotePromoBarangayIds) {
                    ticketPromoDao.getPromosForBarangay(matchedBarangay.id).filter { it.isActive }
                } else {
                    emptyList()
                }

                ResellerProfilesFetchResult(
                    profiles = serverPromos,
                    matchedBarangay = matchedBarangay,
                    syncedReseller = latestReseller,
                    reachedServer = true,
                    errorMessage = null
                )
            }
        }

    private suspend fun resolveBarangayForReseller(reseller: ResellerEntity): BarangayEntity? {
        if (reseller.originBarangay.isNotBlank()) {
            findBarangayLocal("", reseller.originBarangay)?.let { return it }
        }
        val localId = reseller.barangayId
        if (localId != null) {
            barangayDao.getAllBarangays().firstOrNull { it.id == localId }?.let { return it }
        }
        return null
    }

    suspend fun uploadImageIfLocal(pathOrUrl: String?): String? = withContext(Dispatchers.IO) {
        val clean = pathOrUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return@withContext null
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return@withContext clean
        }
        if (clean.startsWith("/uploads/", ignoreCase = true) || clean.startsWith("/proofs/", ignoreCase = true)) {
            return@withContext "$baseUrl$clean"
        }
        val file = StorageHelper.safeExistingFile(clean) ?: return@withContext clean
        val dataUrl = encodeFileToDataUrl(file) ?: return@withContext clean

        val payload = JSONObject().put("dataUrl", dataUrl)
        val resp = httpRequest("POST", "/api/upload-proof", payload, readTimeoutMs = 20_000) ?: return@withContext clean
        if (resp.first !in 200..299 || resp.second.isBlank()) return@withContext clean

        runCatching {
            val json = JSONObject(resp.second)
            if (!json.optBoolean("ok", false)) return@withContext clean
            val url = json.optString("url").ifBlank { json.optString("proofUrl") }
            resolveImageUrl(url, baseUrl) ?: clean
        }.getOrDefault(clean)
    }

    suspend fun pushOrderToServer(order: VoucherOrderEntity): VoucherOrderEntity =
        withContext(Dispatchers.IO) {
            val uploadedProof = uploadImageIfLocal(order.receiptImagePath)
            val effectiveOrder = if (uploadedProof != null && uploadedProof != order.receiptImagePath) {
                order.copy(receiptImagePath = uploadedProof)
            } else {
                order
            }
            val payload = orderToJson(effectiveOrder)
            val resp = httpRequest("POST", "/api/tickets", payload)
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                val remoteId = runCatching {
                    val json = JSONObject(resp.second)
                    val ticket = json.optJSONObject("ticket") ?: json
                    ticket.optString("id")
                        .ifBlank { ticket.optString("remoteId") }
                        .ifBlank { ticket.optString("_id") }
                }.getOrDefault("")
                if (remoteId.isNotBlank() || uploadedProof != order.receiptImagePath) {
                    val finalRemoteId = remoteId.ifBlank { order.remoteId }
                    voucherOrderDao.updateRemoteSync(order.id, finalRemoteId, uploadedProof)
                    return@withContext effectiveOrder.copy(remoteId = finalRemoteId)
                }
            } else if (uploadedProof != order.receiptImagePath) {
                voucherOrderDao.updateRemoteSync(order.id, order.remoteId, uploadedProof)
            }
            effectiveOrder
        }

    suspend fun pushOrderProgressToServer(
        order: VoucherOrderEntity,
        remainingQty: Int,
        deltaCodes: List<String>? = null,
        statusOverride: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val synced = if (order.remoteId.isBlank()) pushOrderToServer(order) else order
        val targetId = synced.remoteId.ifBlank { return@withContext false }
        val summary = buildOrderSummaryFields(synced)
        val cleanDelta = deltaCodes?.map { it.trim() }?.filter { isValidVoucherCode(it) }?.distinct()
        val payload = JSONObject()
            .put("orderId", synced.id)
            .put("generatedCount", synced.codesList().filter { isValidVoucherCode(it) }.distinct().size)
            .put("remainingQty", remainingQty.coerceAtLeast(0))
            .put("qty", summary.qty)
            .put("quantity", summary.qty)
            .put("amount", summary.amount)
            .put("totalPrice", summary.amount)
            .put("unitPrice", summary.unitPrice)
            .put("promoName", summary.promoName)
            .put("promoTitle", summary.promoName)
            .put("profile", summary.profile)
            .put("mikrotikComment", synced.mikrotikComment)
            .put("hotspotHeaderName", synced.hotspotHeaderName)
            .put(
                "status",
                statusOverride ?: if (remainingQty > 0) VoucherOrderEntity.STATUS_PROCESSING else synced.status
            )

        if (cleanDelta != null) {
            // Delta-only payload: send only newly confirmed codes & matching voucherDetails.
            val deltaSet = cleanDelta.toSet()
            val deltaArr = JSONArray().apply { cleanDelta.forEach { put(it) } }
            val deltaDetailsArr = JSONArray()
            val seenDetailCodes = mutableSetOf<String>()
            synced.stubEntries().forEach { entry ->
                val code = entry.code.trim()
                if (code !in deltaSet || !seenDetailCodes.add(code)) return@forEach
                val price = if (entry.unitPrice.isFinite() && entry.unitPrice > 0.0) entry.unitPrice else summary.unitPrice
                val promo = VoucherOrderEntity.normalizePesoText(entry.promoTitle).trim()
                    .takeUnless { it.isBlank() || it.equals("Ticket Promo", ignoreCase = true) }
                    ?: summary.promoName
                val profile = entry.mikrotikProfile.trim()
                    .takeUnless { it.isBlank() || (it == "default" && summary.profile.isNotBlank() && summary.profile != "default") }
                    ?: summary.profile
                deltaDetailsArr.put(
                    JSONObject()
                        .put("code", code)
                        .put("profile", profile)
                        .put("mikrotikProfile", profile)
                        .put("promo", promo)
                        .put("promoTitle", promo)
                        .put("price", price)
                )
            }
            payload
                .put("deltaCodes", deltaArr)
                .put("deltaVoucherDetails", deltaDetailsArr)
        } else {
            val cleanCodes = synced.codesList().filter { isValidVoucherCode(it) }.distinct()
            val arr = JSONArray().apply { cleanCodes.forEach { put(it) } }
            val voucherDetailsArr = buildVoucherDetailsArray(synced, summary, forApproval = true)
            payload
                .put("vouchers", arr)
                .put("voucherDetails", voucherDetailsArr)
                .put("generatedCodes", cleanCodes.joinToString("\n"))
                .put("batchItemsJson", synced.batchItemsJson)
        }

        val encoded = URLEncoder.encode(targetId, "UTF-8")
        val resp = httpRequest("POST", "/api/tickets/$encoded/progress", payload, readTimeoutMs = 25_000)
            ?: return@withContext false
        if (resp.first !in 200..299) return@withContext false
        runCatching {
            val json = JSONObject(resp.second)
            !json.has("ok") || json.optBoolean("ok", true)
        }.getOrDefault(true)
    }

    suspend fun pushOrderApprovalToServer(order: VoucherOrderEntity): Boolean = withContext(Dispatchers.IO) {
        val synced = if (order.remoteId.isBlank()) pushOrderToServer(order) else order
        val targetId = synced.remoteId.ifBlank { return@withContext false }
        val summary = buildOrderSummaryFields(synced)
        val cleanCodes = synced.codesList().filter { isValidVoucherCode(it) }.distinct()
        val voucherDetailsArr = buildVoucherDetailsArray(synced, summary, forApproval = true)
        // Enforce strict completeness: never approve with emptyCodes or mismatched qty.
        if (summary.qty <= 0 || cleanCodes.size != summary.qty || voucherDetailsArr.length() != summary.qty) {
            return@withContext false
        }
        val arr = JSONArray().apply { cleanCodes.forEach { put(it) } }
        val payload = JSONObject()
            .put("vouchers", arr)
            .put("voucherDetails", voucherDetailsArr)
            .put("generatedCodes", cleanCodes.joinToString("\n"))
            .put("generatedCount", cleanCodes.size)
            .put("remainingQty", 0)
            .put("batchItemsJson", synced.batchItemsJson)
            .put("qty", summary.qty)
            .put("quantity", summary.qty)
            .put("amount", summary.amount)
            .put("totalPrice", summary.amount)
            .put("unitPrice", summary.unitPrice)
            .put("promoName", summary.promoName)
            .put("promoTitle", summary.promoName)
            .put("profile", summary.profile)
            .put("mikrotikComment", synced.mikrotikComment)
            .put("hotspotHeaderName", synced.hotspotHeaderName)
            .put("approvedAt", synced.approvedAt ?: System.currentTimeMillis())
            .put("proofUrl", resolveImageUrl(synced.receiptImagePath, baseUrl).orEmpty())
            .put("approvedBy", "admin")
        val encoded = URLEncoder.encode(targetId, "UTF-8")
        val resp = httpRequest("POST", "/api/tickets/$encoded/approve", payload, readTimeoutMs = 25_000)
            ?: return@withContext false
        if (resp.first !in 200..299) return@withContext false
        runCatching {
            val json = JSONObject(resp.second)
            !json.has("ok") || json.optBoolean("ok", true)
        }.getOrDefault(true)
    }

    suspend fun pushOrderRejectionToServer(order: VoucherOrderEntity) = withContext(Dispatchers.IO) {
        val targetId = order.remoteId.ifBlank {
            pushOrderToServer(order).remoteId
        }
        if (targetId.isBlank()) return@withContext
        val payload = JSONObject()
            .put("reason", order.rejectionReason.orEmpty())
            .put("rejectedAt", order.rejectedAt ?: System.currentTimeMillis())
        val encoded = URLEncoder.encode(targetId, "UTF-8")
        httpRequest("POST", "/api/tickets/$encoded/reject", payload)
    }

    suspend fun pushGcashSettingsToServer(settings: AdminSettingsEntity): ServerGcashResult =
        withContext(Dispatchers.IO) {
            val rawQr = settings.gcashQrImagePath?.trim().orEmpty()
            val qrUrl = when {
                rawQr.isEmpty() -> ""
                isDataImageUri(rawQr) -> rawQr
                isRemoteUrl(rawQr) -> rawQr
                rawQr.startsWith("/") && !rawQr.startsWith("/data/") && !rawQr.startsWith("/storage/") ->
                    resolveImageUrl(rawQr, baseUrl).orEmpty()
                else -> {
                    val uploaded = uploadImageIfLocal(rawQr)
                    when {
                        !uploaded.isNullOrBlank() && (isRemoteUrl(uploaded) || isDataImageUri(uploaded)) -> uploaded
                        else -> StorageHelper.safeExistingFile(rawQr)?.let { encodeFileToDataUrl(it) }.orEmpty()
                    }
                }
            }

            val payload = JSONObject()
                .put("accountName", settings.gcashAccountName.trim())
                .put("accountNumber", settings.gcashNumber.trim())
                .put("qrUrl", qrUrl)

            val resp = httpRequest("POST", "/api/gcash", payload, readTimeoutMs = 20_000)
                ?: return@withContext ServerGcashResult(
                    ok = false,
                    errorMessage = "Unable to reach the relay server. Check your connection and try again."
                )
            val httpCode = resp.first
            val rawBody = resp.second
            if (httpCode !in 200..299 || rawBody.isBlank()) {
                val serverError = runCatching {
                    val obj = JSONObject(rawBody)
                    obj.optString("error").ifBlank { obj.optString("message") }.takeIf { it.isNotBlank() }
                }.getOrNull()
                return@withContext ServerGcashResult(
                    ok = false,
                    httpCode = httpCode,
                    errorMessage = serverError ?: "Failed to save GCash details on server (HTTP $httpCode)."
                )
            }

            runCatching {
                val root = JSONObject(rawBody)
                if (!root.optBoolean("ok", true)) {
                    val serverError = root.optString("error")
                        .ifBlank { root.optString("message") }
                        .ifBlank { "Relay server rejected GCash update." }
                    return@runCatching ServerGcashResult(
                        ok = false,
                        httpCode = httpCode,
                        errorMessage = serverError
                    )
                }
                val existing = adminSettingsDao.getSettings() ?: settings
                val saved = parseGcashJsonToSettings(
                    root = root,
                    existing = existing.copy(
                        id = 1,
                        gcashAccountName = settings.gcashAccountName.trim(),
                        gcashNumber = settings.gcashNumber.trim(),
                        gcashQrImagePath = qrUrl.ifBlank { existing.gcashQrImagePath },
                        updatedAt = System.currentTimeMillis()
                    )
                )
                adminSettingsDao.upsertSettings(saved)
                ServerGcashResult(ok = true, settings = saved, httpCode = httpCode)
            }.getOrElse { err ->
                ServerGcashResult(
                    ok = false,
                    httpCode = httpCode,
                    errorMessage = err.message ?: "Failed to parse GCash response from server."
                )
            }
        }

    suspend fun pushBarangayAndPromosToServer(
        barangay: BarangayEntity,
        promos: List<TicketPromoEntity>,
        hasCustomPromos: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val profilesArray = JSONArray()
        promos.forEach { p ->
            val cleanTitle = VoucherOrderEntity.normalizePesoText(p.title).trim()
            val cleanProfile = p.mikrotikProfile.trim()
            profilesArray.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", cleanTitle)
                    .put("price", p.price)
                    .put("mikrotikProfile", cleanProfile)
                    .put("profile", cleanProfile)
                    .put("isActive", p.isActive)
            )
        }
        val payload = JSONObject()
            .put("id", barangay.name.trim().lowercase(Locale.US))
            .put("name", barangay.name.trim())
            .put("originLabel", barangay.originLabel)
            .put("remoteHostPort", barangay.remoteHostPort)
            .put("apiMode", barangay.apiMode)
            .put("apiUsername", barangay.apiUsername)
            .apply { if (barangay.apiPassword.isNotBlank()) put("apiPassword", barangay.apiPassword) }
            .put("hotspotServer", barangay.hotspotServer)
            .put("hotspotHeaderName", barangay.hotspotHeaderName)
            .put("voucherCodeLength", barangay.voucherCodeLength)
            .put("voucherCodeCharset", barangay.voucherCodeCharset)
            .put("profiles", profilesArray)
            .put("promos", profilesArray)
            .apply { if (hasCustomPromos) put("hasCustomPromos", true) }
        val resp = httpRequest("POST", "/api/barangays", payload)
        if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
            runCatching {
                val root = JSONObject(resp.second)
                val returnedBarangay = root.optJSONObject("barangay") ?: root
                val returnedId = returnedBarangay.optString("id").trim()
                val returnedName = returnedBarangay.optString("name").trim().ifBlank { barangay.name.trim() }
                if (returnedId.isNotEmpty() && returnedName.isNotEmpty()) {
                    remoteBarangayIdsByKey[normalizeBarangayKey(returnedName)] = returnedId
                }
                val returnedProfiles = extractPromoArray(returnedBarangay, barangay.id)
                val hasCustomFlag = returnedBarangay.optBoolean("hasCustomPromos", false) ||
                    returnedBarangay.optBoolean("promosSynced", false) ||
                    returnedBarangay.optBoolean("customPromos", false) ||
                    hasCustomPromos
                if (returnedProfiles != null && (returnedProfiles.isNotEmpty() || hasCustomFlag)) {
                    reconcileBarangayPromos(barangay.id, returnedProfiles)
                }
            }
        }
    }

    suspend fun pushResellerToServer(
        reseller: ResellerEntity,
        includeCommission: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("fullName", reseller.fullName)
            .put("name", reseller.fullName)
            .put("mobile", reseller.mobileNumber)
            .put("barangay", reseller.originBarangay)
            .put("barangayId", reseller.barangayId ?: JSONObject.NULL)
            .put("createdAt", reseller.createdAt)
            .put("active", true)
        if (includeCommission && reseller.commissionRate > 0.0) {
            payload.put("commission", reseller.commissionRate)
            payload.put("commissionPercent", reseller.commissionRate)
            payload.put("commissionRate", reseller.commissionRate)
        }
        httpRequest("POST", "/api/resellers/sync", payload)
    }

    suspend fun fetchResellerCommissionFromServer(mobileNumber: String): Double? =
        withContext(Dispatchers.IO) {
            val targetKey = normalizeMobileKey(mobileNumber)
            if (targetKey.isEmpty()) return@withContext null
            val resp = httpRequest("GET", "/api/resellers") ?: return@withContext null
            if (resp.first !in 200..299 || resp.second.isBlank()) return@withContext null
            runCatching {
                val trimmed = resp.second.trim()
                val arr = if (trimmed.startsWith("[")) {
                    JSONArray(trimmed)
                } else {
                    val root = JSONObject(trimmed)
                    if (!root.optBoolean("ok", true)) return@runCatching null
                    root.optJSONArray("resellers") ?: return@runCatching null
                }
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val mobile = r.optString("mobile").ifBlank { r.optString("mobileNumber") }.trim()
                    if (normalizeMobileKey(mobile) == targetKey) {
                        return@runCatching parseNormalizedCommission(r)
                    }
                }
                null
            }.getOrNull()
        }

    suspend fun updateResellerCommissionOnServer(
        mobileNumber: String,
        commission: Double,
        allowExplicitZero: Boolean = true
    ): ServerCommissionUpdateResult = withContext(Dispatchers.IO) {
        val cleanMobile = mobileNumber.trim()
        if (cleanMobile.isEmpty()) {
            return@withContext ServerCommissionUpdateResult(
                ok = false,
                errorMessage = "Reseller mobile number is missing."
            )
        }
        val encoded = URLEncoder.encode(cleanMobile, "UTF-8").replace("+", "%20")
        val payload = JSONObject()
            .put("commission", commission)
            .put("commissionPercent", commission)
        val resp = httpRequest("PATCH", "/api/resellers/$encoded/commission", payload)
            ?: return@withContext ServerCommissionUpdateResult(
                ok = false,
                errorMessage = "Unable to reach the relay server. Check your connection and try again."
            )
        val httpCode = resp.first
        val rawBody = resp.second
        if (httpCode !in 200..299 || rawBody.isBlank()) {
            val serverError = runCatching {
                val obj = JSONObject(rawBody)
                obj.optString("error").ifBlank { obj.optString("message") }.takeIf { it.isNotBlank() }
            }.getOrNull()
            return@withContext ServerCommissionUpdateResult(
                ok = false,
                httpCode = httpCode,
                errorMessage = serverError ?: "Failed to save commission on relay server (HTTP $httpCode)."
            )
        }
        runCatching {
            val root = JSONObject(rawBody)
            if (!root.optBoolean("ok", true)) {
                val serverError = root.optString("error")
                    .ifBlank { root.optString("message") }
                    .ifBlank { "Relay server rejected commission update." }
                return@runCatching ServerCommissionUpdateResult(
                    ok = false,
                    httpCode = httpCode,
                    errorMessage = serverError
                )
            }
            val r = root.optJSONObject("reseller") ?: root
            val existing = findResellerByMobile(cleanMobile)
            val returnedMobile = r.optString("mobile").ifBlank { r.optString("mobileNumber") }.ifBlank { cleanMobile }.trim()
            val remoteName = r.optString("fullName").ifBlank { r.optString("name") }.trim()
            val mergedName = when {
                remoteName.isNotBlank() && !isMobileLikeName(remoteName, returnedMobile) -> remoteName
                existing != null && existing.fullName.isNotBlank() -> existing.fullName
                else -> remoteName.ifBlank { returnedMobile }
            }
            val parsedCommission = parseNormalizedCommission(r)
            val barangayName = r.optString("barangay").ifBlank { r.optString("originBarangay") }.trim()
            val barangay = if (barangayName.isNotBlank()) findBarangayLocal("", barangayName) else null
            val safeCommission = CommissionHelper.mergeCommission(
                existing = existing?.commissionRate,
                incoming = parsedCommission ?: commission,
                allowExplicitZero = allowExplicitZero
            )
            val savedReseller = if (existing != null) {
                val updated = existing.copy(
                    fullName = mergedName,
                    commissionRate = safeCommission,
                    barangayId = barangay?.id ?: existing.barangayId,
                    originBarangay = barangay?.originLabel ?: barangayName.ifBlank { existing.originBarangay }
                )
                resellerDao.updateReseller(updated)
                updated
            } else {
                val insertedId = resellerDao.insertReseller(
                    ResellerEntity(
                        fullName = mergedName,
                        mobileNumber = returnedMobile,
                        passwordHash = r.optString("passwordHash"),
                        commissionRate = safeCommission,
                        barangayId = barangay?.id,
                        originBarangay = barangay?.originLabel ?: barangayName,
                        createdAt = parseTimestamp(r.opt("createdAt"), System.currentTimeMillis())
                    )
                )
                resellerDao.getById(insertedId)
            }
            ServerCommissionUpdateResult(
                ok = true,
                reseller = savedReseller,
                httpCode = httpCode
            )
        }.getOrElse { err ->
            ServerCommissionUpdateResult(
                ok = false,
                httpCode = httpCode,
                errorMessage = err.message ?: "Failed to parse commission response from relay server."
            )
        }
    }

    suspend fun deleteResellerFromServer(mobileNumber: String): Boolean = withContext(Dispatchers.IO) {
        val cleanMobile = mobileNumber.trim()
        if (cleanMobile.isEmpty()) return@withContext false
        val encoded = URLEncoder.encode(cleanMobile, "UTF-8").replace("+", "%20")
        val resp = httpRequest("DELETE", "/api/resellers/$encoded")
        resp != null && resp.first in 200..299
    }

    suspend fun countActiveResellersForBarangay(
        barangay: BarangayEntity,
        remoteKey: String
    ): Pair<Int, Boolean> = withContext(Dispatchers.IO) {
        val resp = httpRequest("GET", "/api/resellers") ?: return@withContext 0 to false
        if (resp.first !in 200..299 || resp.second.isBlank()) return@withContext 0 to false
        return@withContext runCatching {
            val trimmed = resp.second.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                if (!root.optBoolean("ok", true)) return@runCatching 0 to false
                root.optJSONArray("resellers") ?: return@runCatching 0 to true
            }
            val matchKeys = buildSet {
                normalizeBarangayKey(remoteKey).takeIf { it.isNotEmpty() }?.let { add(it) }
                normalizeBarangayKey(barangay.name).takeIf { it.isNotEmpty() }?.let { add(it) }
                normalizeBarangayKey(barangay.originLabel).takeIf { it.isNotEmpty() }?.let { add(it) }
            }
            var activeCount = 0
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (!isServerResellerActive(r)) continue
                val assignedRaw = listOf(
                    r.optString("barangay"),
                    r.optString("originBarangay"),
                    r.optString("barangayId")
                ).map { normalizeBarangayKey(it) }.filter { it.isNotEmpty() }
                if (assignedRaw.any { it in matchKeys }) {
                    activeCount++
                }
            }
            activeCount to true
        }.getOrDefault(0 to false)
    }

    private fun isServerResellerActive(obj: JSONObject): Boolean {
        if (obj.has("isActive") && !obj.isNull("isActive") && !obj.optBoolean("isActive", true)) {
            return false
        }
        if (obj.has("active") && !obj.isNull("active") && !obj.optBoolean("active", true)) {
            return false
        }
        if (obj.has("disabled") && !obj.isNull("disabled") && obj.optBoolean("disabled", false)) {
            return false
        }
        val status = obj.optString("status").trim().lowercase(Locale.US)
        if (status in setOf("inactive", "deactivated", "disabled", "suspended", "deleted")) {
            return false
        }
        return true
    }

    suspend fun deleteBarangayFromServer(barangayKey: String): ServerDeleteResult = withContext(Dispatchers.IO) {
        val cleanKey = barangayKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ServerDeleteResult(ok = false, errorMessage = "Missing barangay identifier.")
        }
        val encoded = URLEncoder.encode(cleanKey, "UTF-8").replace("+", "%20")
        val resp = httpRequest("DELETE", "/api/barangays/$encoded")
            ?: return@withContext ServerDeleteResult(
                ok = false,
                errorMessage = "Could not reach relay server. Check your connection and try again."
            )
        val (code, body) = resp
        val parsed = runCatching { if (body.isNotBlank()) JSONObject(body) else null }.getOrNull()
        val serverOk = parsed?.optBoolean("ok", code in 200..299) ?: (code in 200..299)
        if (code in 200..299 && serverOk) {
            ServerDeleteResult(ok = true, httpCode = code)
        } else {
            val activeCount = parsed?.let { obj ->
                when {
                    obj.has("activeCount") && !obj.isNull("activeCount") -> obj.optInt("activeCount", -1)
                    obj.has("activeResellersCount") && !obj.isNull("activeResellersCount") -> obj.optInt("activeResellersCount", -1)
                    else -> -1
                }
            }?.takeIf { it >= 0 }
            val rawError = parsed?.optString("error")?.trim().takeUnless { it.isNullOrEmpty() }
                ?: parsed?.optString("message")?.trim().takeUnless { it.isNullOrEmpty() }
            val formattedError = if (code == 409) {
                val base = rawError ?: "Barangay has active resellers"
                if (activeCount != null && activeCount > 0) {
                    "Cannot delete barangay: $base ($activeCount active ${if (activeCount == 1) "reseller" else "resellers"} assigned). Reassign or deactivate them first."
                } else {
                    "Cannot delete barangay: $base. Reassign or deactivate active resellers first."
                }
            } else {
                rawError ?: "Relay server rejected delete (HTTP $code)."
            }
            ServerDeleteResult(
                ok = false,
                httpCode = code,
                errorMessage = formattedError,
                activeCount = activeCount
            )
        }
    }

    suspend fun pushActivationCodesToServer(codes: List<ActivationCodeEntity>) =
        withContext(Dispatchers.IO) {
            if (codes.isEmpty()) return@withContext
            val arr = JSONArray()
            codes.forEach { c ->
                arr.put(
                    JSONObject()
                        .put("code", c.code)
                        .put("isUsed", c.isUsed)
                        .put("presetCommissionRate", c.presetCommissionRate)
                        .put("originBarangay", c.originBarangay)
                        .put("barangay", c.originBarangay)
                        .put("createdBy", c.createdBy)
                        .put("createdAt", c.createdAt)
                        .put("usedByResellerName", c.usedByResellerName ?: JSONObject.NULL)
                        .put("usedByMobileNumber", c.usedByMobileNumber ?: JSONObject.NULL)
                        .put("usedAt", c.usedAt ?: JSONObject.NULL)
                )
            }
            httpRequest("POST", "/api/activation-codes/sync", JSONObject().put("codes", arr))
        }

    suspend fun hydrateGcashFromServer(): Boolean = withContext(Dispatchers.IO) {
        val resp = httpRequest("GET", "/api/gcash") ?: return@withContext false
        if (resp.first !in 200..299 || resp.second.isBlank()) return@withContext false
        runCatching {
            val root = JSONObject(resp.second)
            if (!root.optBoolean("ok", true)) return@runCatching false
            val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity(id = 1)
            val updated = parseGcashJsonToSettings(root, existing)
            adminSettingsDao.upsertSettings(updated)
            true
        }.getOrDefault(false)
    }

    private fun parseGcashJsonToSettings(
        root: JSONObject,
        existing: AdminSettingsEntity
    ): AdminSettingsEntity {
        val obj = root.optJSONObject("gcash")
            ?: root.optJSONObject("data")
            ?: root.optJSONObject("settings")
            ?: root
        val hasName = obj.has("accountName") && !obj.isNull("accountName") ||
            obj.has("gcashAccountName") && !obj.isNull("gcashAccountName")
        val remoteName = obj.optString("accountName")
            .ifBlank { obj.optString("gcashAccountName") }
            .trim()
        val hasNumber = obj.has("accountNumber") && !obj.isNull("accountNumber") ||
            obj.has("gcashNumber") && !obj.isNull("gcashNumber")
        val remoteNumber = obj.optString("accountNumber")
            .ifBlank { obj.optString("gcashNumber") }
            .trim()
        val hasQr = (obj.has("qrUrl") && !obj.isNull("qrUrl")) ||
            (obj.has("gcashQrImageUrl") && !obj.isNull("gcashQrImageUrl")) ||
            (obj.has("gcashQrUrl") && !obj.isNull("gcashQrUrl")) ||
            (obj.has("qrImageUrl") && !obj.isNull("qrImageUrl")) ||
            (obj.has("gcashQrImagePath") && !obj.isNull("gcashQrImagePath"))
        val remoteQrRaw = obj.optString("qrUrl")
            .ifBlank { obj.optString("gcashQrImageUrl") }
            .ifBlank { obj.optString("gcashQrUrl") }
            .ifBlank { obj.optString("qrImageUrl") }
            .ifBlank { obj.optString("gcashQrImagePath") }
            .trim()
        val resolvedQr = when {
            remoteQrRaw.isNotEmpty() -> resolveImageUrl(remoteQrRaw, baseUrl)
            hasQr -> null
            else -> existing.gcashQrImagePath
        }
        return existing.copy(
            id = 1,
            gcashAccountName = if (hasName) remoteName else existing.gcashAccountName,
            gcashNumber = if (hasNumber) remoteNumber else existing.gcashNumber,
            gcashQrImagePath = resolvedQr,
            defaultPromosSeeded = true,
            sampleBarangaysSeeded = true,
            updatedAt = parseTimestamp(obj.opt("updatedAt"), System.currentTimeMillis())
        )
    }

    private suspend fun hydrateSettings(): Boolean {
        val gcashOk = hydrateGcashFromServer()
        val resp = httpRequest("GET", "/api/settings") ?: return gcashOk
        if (resp.first !in 200..299 || resp.second.isBlank()) return gcashOk
        val settingsOk = runCatching {
            val json = JSONObject(resp.second)
            if (!json.optBoolean("ok", true)) return@runCatching false
            val s = json.optJSONObject("settings") ?: json
            val existing = adminSettingsDao.getSettings() ?: AdminSettingsEntity(id = 1)
            val remoteQr = s.optString("gcashQrImageUrl")
                .ifBlank { s.optString("gcashQrImagePath") }
                .ifBlank { s.optString("gcashQrUrl") }
                .ifBlank { s.optString("qrUrl") }
            val resolvedQr = resolveImageUrl(remoteQr, baseUrl) ?: existing.gcashQrImagePath
            adminSettingsDao.upsertSettings(
                existing.copy(
                    id = 1,
                    // Never let /api/settings overwrite GCash values already fetched from /api/gcash
                    gcashAccountName = if (gcashOk) existing.gcashAccountName else s.optString("gcashAccountName").ifBlank { s.optString("accountName") }.ifBlank { existing.gcashAccountName },
                    gcashNumber = if (gcashOk) existing.gcashNumber else s.optString("gcashNumber").ifBlank { s.optString("accountNumber") }.ifBlank { existing.gcashNumber },
                    gcashQrImagePath = if (gcashOk) existing.gcashQrImagePath else resolvedQr,
                    hotspotHeaderName = s.optString("hotspotHeaderName").ifBlank { existing.hotspotHeaderName },
                    hotspotServer = s.optString("hotspotServer").ifBlank { existing.hotspotServer },
                    voucherCodeLength = s.optInt("voucherCodeLength", existing.voucherCodeLength).coerceIn(4, 12),
                    voucherCodeCharset = s.optString("voucherCodeCharset").ifBlank { existing.voucherCodeCharset },
                    defaultPromosSeeded = true,
                    sampleBarangaysSeeded = true,
                    updatedAt = parseTimestamp(s.opt("updatedAt"), System.currentTimeMillis())
                )
            )
            true
        }.getOrDefault(false)
        return gcashOk || settingsOk
    }

    suspend fun hydrateBarangaysAndPromos(): Triple<Int, Int, Boolean> {
        val resp = httpRequest("GET", "/api/barangays") ?: return Triple(0, 0, false)
        if (resp.first !in 200..299 || resp.second.isBlank()) return Triple(0, 0, false)
        return runCatching {
            val root = JSONObject(resp.second)
            if (!root.optBoolean("ok", true)) return@runCatching Triple(0, 0, false)
            val arr = root.optJSONArray("barangays") ?: return@runCatching Triple(0, 0, false)
            var barangayCount = 0
            var promoCount = 0
            val serverBarangayIds = mutableSetOf<Long>()
            val syncedPromoBarangayIds = mutableSetOf<Long>()
            val freshRemoteIdMap = mutableMapOf<String, String>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val remoteId = item.optString("id").trim()
                val name = item.optString("name").trim()
                if (name.isEmpty()) continue
                if (remoteId.isNotEmpty()) {
                    freshRemoteIdMap[normalizeBarangayKey(name)] = remoteId
                }
                val local = findBarangayLocal(remoteId, name)
                val remotePass = item.optString("apiPassword", "")
                val finalPass = remotePass.ifBlank { local?.apiPassword.orEmpty() }
                val originLabel = item.optString("originLabel").ifBlank { local?.originLabel ?: name }
                val entity = BarangayEntity(
                    id = local?.id ?: 0L,
                    name = name,
                    originLabel = originLabel,
                    remoteHostPort = item.optString("remoteHostPort", local?.remoteHostPort.orEmpty()),
                    apiMode = item.optString("apiMode", local?.apiMode ?: BarangayEntity.API_MODE_ROUTEROS_8728),
                    apiUsername = item.optString("apiUsername", local?.apiUsername.orEmpty()),
                    apiPassword = finalPass,
                    hotspotServer = item.optString("hotspotServer").ifBlank { local?.hotspotServer ?: "Vendo-Hotspot" },
                    hotspotHeaderName = item.optString("hotspotHeaderName").ifBlank { local?.hotspotHeaderName ?: "R_WIFI" },
                    voucherCodeLength = item.optInt("voucherCodeLength", local?.voucherCodeLength ?: 6).coerceIn(4, 12),
                    voucherCodeCharset = item.optString("voucherCodeCharset").ifBlank {
                        local?.voucherCodeCharset ?: AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC
                    },
                    connectionStatus = local?.connectionStatus ?: BarangayEntity.STATUS_UNTESTED,
                    lastConnectionMessage = local?.lastConnectionMessage.orEmpty(),
                    lastTestedAt = local?.lastTestedAt,
                    createdAt = local?.createdAt ?: System.currentTimeMillis()
                )
                val barangayId = if (local != null) {
                    barangayDao.updateBarangay(entity.copy(id = local.id))
                    local.id
                } else {
                    barangayDao.insertBarangay(entity.copy(id = 0L))
                }
                serverBarangayIds.add(barangayId)
                barangayCount++

                val parsedRemotePromos = extractPromoArray(item, barangayId)
                if (parsedRemotePromos != null) {
                    syncedPromoBarangayIds.add(barangayId)
                    promoCount += reconcileBarangayPromos(barangayId, parsedRemotePromos)
                }
            }
            // Strict server replacement: delete any stale local barangays (and their promos) missing from the server response.
            barangayDao.getAllBarangays()
                .filter { it.id !in serverBarangayIds }
                .forEach { stale ->
                    ticketPromoDao.deletePromosForBarangay(stale.id)
                    barangayDao.deleteBarangayById(stale.id)
                }
            remoteBarangayIdsByKey.clear()
            remoteBarangayIdsByKey.putAll(freshRemoteIdMap)
            lastRemotePromoBarangayIds = syncedPromoBarangayIds
            Triple(barangayCount, promoCount, true)
        }.getOrDefault(Triple(0, 0, false))
    }

    suspend fun hydrateResellers(): Pair<Int, Boolean> {
        val resp = httpRequest("GET", "/api/resellers") ?: return 0 to false
        if (resp.first !in 200..299 || resp.second.isBlank()) return 0 to false
        return runCatching {
            val trimmed = resp.second.trim()
            val arr = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val root = JSONObject(trimmed)
                if (!root.optBoolean("ok", true)) return@runCatching 0 to false
                root.optJSONArray("resellers") ?: return@runCatching 0 to true
            }
            val serverMobileKeys = mutableSetOf<String>()
            var count = 0
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val mobile = r.optString("mobile").ifBlank { r.optString("mobileNumber") }.trim()
                if (mobile.isEmpty()) continue
                val remoteResellerId = r.optString("id").ifBlank { r.optString("_id") }.trim()
                if (remoteResellerId.isNotEmpty()) {
                    ResellerSessionStore.recordRemoteResellerId(mobile, remoteResellerId)
                }
                val mobileKey = normalizeMobileKey(mobile)
                if (mobileKey.isNotEmpty()) serverMobileKeys.add(mobileKey)

                val remoteName = r.optString("fullName")
                    .ifBlank { r.optString("name") }
                    .trim()
                val barangayName = r.optString("barangay")
                    .ifBlank { r.optString("originBarangay") }
                    .trim()
                val barangay = if (barangayName.isNotBlank()) findBarangayLocal("", barangayName) else null
                val existing = findResellerByMobile(mobile)
                val mergedName = when {
                    remoteName.isNotBlank() && !isMobileLikeName(remoteName, mobile) -> remoteName
                    existing != null && existing.fullName.isNotBlank() -> existing.fullName
                    else -> remoteName.ifBlank { mobile }
                }
                val parsedCommission = parseNormalizedCommission(r)
                val mergedCommission = CommissionHelper.mergeCommission(
                    existing = existing?.commissionRate,
                    incoming = parsedCommission,
                    allowExplicitZero = false
                )
                val remoteHash = r.optString("passwordHash").ifBlank { existing?.passwordHash.orEmpty() }
                if (existing != null) {
                    resellerDao.updateReseller(
                        existing.copy(
                            fullName = mergedName,
                            passwordHash = remoteHash,
                            commissionRate = mergedCommission,
                            barangayId = barangay?.id ?: existing.barangayId,
                            originBarangay = barangay?.originLabel ?: barangayName.ifBlank { existing.originBarangay }
                        )
                    )
                } else {
                    resellerDao.insertReseller(
                        ResellerEntity(
                            fullName = mergedName,
                            mobileNumber = mobile,
                            passwordHash = remoteHash,
                            commissionRate = mergedCommission,
                            barangayId = barangay?.id,
                            originBarangay = barangay?.originLabel ?: barangayName,
                            createdAt = parseTimestamp(r.opt("createdAt"), System.currentTimeMillis())
                        )
                    )
                }
                count++
            }
            // Treat GET /api/resellers as the source of truth: remove deleted/stale local resellers
            resellerDao.getAllResellers()
                .filter { local ->
                    val key = normalizeMobileKey(local.mobileNumber)
                    key.isEmpty() || key !in serverMobileKeys
                }
                .forEach { stale ->
                    resellerDao.deleteResellerById(stale.id)
                }
            count to true
        }.getOrDefault(0 to false)
    }

    private suspend fun findBarangayLocal(remoteId: String, name: String): BarangayEntity? {
        barangayDao.findByName(name)?.let { return it }
        if (remoteId.isNotBlank()) {
            barangayDao.findByName(remoteId)?.let { return it }
        }
        val normName = normalizeBarangayKey(name)
        val normId = normalizeBarangayKey(remoteId)
        return barangayDao.getAllBarangays().firstOrNull { local ->
            val localNameKey = normalizeBarangayKey(local.name)
            val localOriginKey = normalizeBarangayKey(local.originLabel)
            (normName.isNotEmpty() && (localNameKey == normName || localOriginKey == normName)) ||
                (normId.isNotEmpty() && (localNameKey == normId || localOriginKey == normId))
        }
    }

    private suspend fun findResellerByMobile(mobile: String): ResellerEntity? {
        resellerDao.findByMobileNumber(mobile)?.let { return it }
        val key = normalizeMobileKey(mobile)
        if (key.isEmpty()) return null
        return resellerDao.getAllResellers().firstOrNull { normalizeMobileKey(it.mobileNumber) == key }
    }

    private fun normalizeBarangayKey(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    private fun normalizeMobileKey(raw: String): String =
        raw.filter { it.isDigit() }

    private fun parseNormalizedCommission(obj: JSONObject): Double? =
        CommissionHelper.parseCommission(obj)

    private fun extractPromoArray(item: JSONObject, barangayId: Long): List<TicketPromoEntity>? {
        val profilesArr = item.optJSONArray("profiles")
        val promosArr = item.optJSONArray("promos")
        val parsedProfiles = parsePromoList(profilesArr, barangayId)
        if (parsedProfiles.isNotEmpty()) return parsedProfiles
        val parsedPromos = parsePromoList(promosArr, barangayId)
        if (parsedPromos.isNotEmpty()) return parsedPromos
        return when {
            profilesArr != null -> emptyList()
            promosArr != null -> emptyList()
            else -> null
        }
    }

    private fun parsePromoList(arr: JSONArray?, barangayId: Long): List<TicketPromoEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (j in 0 until arr.length()) {
                val p = arr.optJSONObject(j) ?: continue
                val rawTitle = p.optString("title")
                    .ifBlank { p.optString("label") }
                    .ifBlank { p.optString("name") }
                    .trim()
                val title = VoucherOrderEntity.normalizePesoText(rawTitle).trim()
                val price = optFiniteDouble(p, "price") ?: optFiniteDouble(p, "amount") ?: Double.NaN
                val profile = p.optString("mikrotikProfile")
                    .ifBlank { p.optString("profile") }
                    .ifBlank { p.optString("code") }
                    .trim()
                if (title.isEmpty() || !price.isFinite() || price <= 0.0 || profile.isEmpty()) continue
                add(
                    TicketPromoEntity(
                        barangayId = barangayId,
                        title = title,
                        price = price,
                        mikrotikProfile = profile,
                        isActive = p.optBoolean("isActive", p.optBoolean("active", true))
                    )
                )
            }
        }
    }

    private suspend fun reconcileBarangayPromos(
        barangayId: Long,
        parsedRemotePromos: List<TicketPromoEntity>
    ): Int {
        lastRemotePromoBarangayIds = lastRemotePromoBarangayIds + barangayId
        val existingPromos = ticketPromoDao.getPromosForBarangay(barangayId)
        val matchedLocalIds = mutableSetOf<Long>()
        var promoCount = 0
        for (remotePromo in parsedRemotePromos) {
            val match = existingPromos.firstOrNull { localPromo ->
                localPromo.id !in matchedLocalIds && (
                    localPromo.mikrotikProfile.equals(remotePromo.mikrotikProfile, ignoreCase = true) ||
                        (localPromo.title.equals(remotePromo.title, ignoreCase = true) &&
                            kotlin.math.abs(localPromo.price - remotePromo.price) < 0.01)
                    )
            }
            if (match != null) {
                matchedLocalIds.add(match.id)
                ticketPromoDao.updatePromo(
                    match.copy(
                        title = remotePromo.title,
                        price = remotePromo.price,
                        mikrotikProfile = remotePromo.mikrotikProfile,
                        isActive = remotePromo.isActive
                    )
                )
            } else {
                ticketPromoDao.insertPromo(remotePromo)
            }
            promoCount++
        }
        existingPromos
            .filter { it.id !in matchedLocalIds }
            .forEach { stale -> ticketPromoDao.deletePromoById(stale.id) }
        return promoCount
    }

    suspend fun hydrateActivationCodes(): Pair<Int, Boolean> = withContext(Dispatchers.IO) {
        val resp = httpRequest("GET", "/api/activation-codes") ?: return@withContext 0 to false
        if (resp.first !in 200..299 || resp.second.isBlank()) return@withContext 0 to false
        runCatching {
            val root = JSONObject(resp.second)
            if (!root.optBoolean("ok", true)) return@runCatching 0 to false
            val arr = root.optJSONArray("codes") ?: return@runCatching 0 to true
            var count = 0
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val code = c.optString("code").trim().uppercase(Locale.US)
                if (code.isEmpty()) continue
                val origin = c.optString("originBarangay").ifBlank { c.optString("barangay") }.trim()
                val barangay = if (origin.isNotBlank()) barangayDao.findByName(origin) else null
                val existing = activationCodeDao.findByCode(code)
                val isUsed = c.optBoolean("isUsed", existing?.isUsed ?: false)
                val parsedPreset = CommissionHelper.parseCommissionValue(c.opt("presetCommissionRate"))
                    ?.takeIf { it > 0.0 }
                    ?: CommissionHelper.parseCommission(c)?.takeIf { it > 0.0 }
                    ?: CommissionHelper.parseCommissionValue(c.opt("presetCommissionRate"))
                    ?: CommissionHelper.parseCommission(c)
                val safePreset = CommissionHelper.mergeCommission(
                    existing = existing?.presetCommissionRate,
                    incoming = parsedPreset,
                    allowExplicitZero = false
                )
                val entity = ActivationCodeEntity(
                    id = existing?.id ?: 0L,
                    code = code,
                    isUsed = isUsed,
                    presetCommissionRate = safePreset,
                    barangayId = barangay?.id ?: existing?.barangayId,
                    originBarangay = barangay?.originLabel ?: origin.ifBlank { existing?.originBarangay.orEmpty() },
                    createdBy = c.optString("createdBy").ifBlank { existing?.createdBy ?: "Admin" },
                    createdAt = parseTimestamp(c.opt("createdAt"), existing?.createdAt ?: System.currentTimeMillis()),
                    usedByResellerId = existing?.usedByResellerId,
                    usedByResellerName = c.optString("usedByResellerName").ifBlank { existing?.usedByResellerName },
                    usedByMobileNumber = c.optString("usedByMobileNumber").ifBlank { existing?.usedByMobileNumber },
                    usedAt = if (c.has("usedAt") && !c.isNull("usedAt")) parseTimestamp(c.opt("usedAt"), 0L).takeIf { it > 0L } else existing?.usedAt
                )
                if (existing != null) {
                    activationCodeDao.updateCode(entity)
                } else {
                    activationCodeDao.insertIgnoreAll(listOf(entity.copy(id = 0L)))
                }
                count++
            }
            count to true
        }.getOrDefault(0 to false)
    }

    private suspend fun hydrateAllOrdersForAdmin(): Pair<Int, Boolean> {
        val resp = httpRequest("GET", "/api/tickets")
        if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
            val parsed = parseAndUpsertTicketsResponse(resp.second, fallbackReseller = null)
            if (parsed.second) return parsed
        }
        // Fallback if relay requires ?mobile= query parameter
        var total = 0
        var anyReached = false
        val resellers = resellerDao.getAllResellers()
        for (reseller in resellers) {
            val (c, ok) = hydrateOrdersForReseller(reseller.mobileNumber, reseller)
            if (ok) anyReached = true
            total += c
        }
        return total to anyReached
    }

    suspend fun fetchResellerMonthlyReport(
        reseller: ResellerEntity,
        month: MonthYearKey
    ): ResellerMonthlyReportResult = withContext(Dispatchers.IO) {
        val cleanMobile = reseller.mobileNumber.filter { it.isDigit() }
        val remoteResellerId = ResellerSessionStore.getRemoteResellerId(reseller.mobileNumber)
            ?.takeIf { it.isNotBlank() }
            ?: reseller.id.takeIf { it > 0L }?.toString()
            .orEmpty()
        val authToken = ResellerSessionStore.getAuthToken(reseller.mobileNumber)
        val queryParts = buildList {
            if (remoteResellerId.isNotBlank()) {
                add("resellerId=${URLEncoder.encode(remoteResellerId, "UTF-8")}")
            }
            if (cleanMobile.isNotBlank()) {
                add("mobile=${URLEncoder.encode(cleanMobile, "UTF-8")}")
            }
            add("year=${month.year}")
            add("month=${month.monthZeroBased + 1}")
        }.joinToString("&")

        val reportResp = httpRequest(
            method = "GET",
            path = "/api/reports/reseller?$queryParts",
            bearerToken = authToken
        )

        if (reportResp != null && reportResp.first in 200..299 && reportResp.second.isNotBlank()) {
            val parsed = parseResellerMonthlyReportJson(
                body = reportResp.second,
                reseller = reseller,
                allowedRemoteResellerId = remoteResellerId
            )
            if (parsed != null) {
                // Also keep local ticket cache aligned for this reseller in the background
                runCatching {
                    hydrateOrdersForReseller(
                        mobile = reseller.mobileNumber,
                        localReseller = reseller,
                        strictResellerScope = true
                    )
                }
                return@withContext parsed
            }
        }

        if (reportResp != null && (reportResp.first == 401 || reportResp.first == 403)) {
            return@withContext ResellerMonthlyReportResult(
                reachedServer = true,
                errorMessage = "Session expired or unauthorized to load this reseller report. Please sign in again."
            )
        }

        // Fallback to strictly-scoped GET /api/tickets when /api/reports/reseller is unavailable (e.g. 404)
        val (_, ticketsReached) = hydrateOrdersForReseller(
            mobile = reseller.mobileNumber,
            localReseller = reseller,
            strictResellerScope = true
        )
        ResellerMonthlyReportResult(
            reachedServer = ticketsReached,
            summary = null,
            errorMessage = if (!ticketsReached) "Offline — showing saved monthly summary for your account." else null
        )
    }

    private fun parseResellerMonthlyReportJson(
        body: String,
        reseller: ResellerEntity,
        allowedRemoteResellerId: String
    ): ResellerMonthlyReportResult? = runCatching {
        val root = JSONObject(body)
        if (!root.optBoolean("ok", true)) return@runCatching null
        val reportObj = root.optJSONObject("report")
            ?: root.optJSONObject("summary")
            ?: root.optJSONObject("data")
            ?: root

        val expectedMobileKey = normalizeMobileKey(reseller.mobileNumber)
        val respMobile = reportObj.optString("resellerMobileNumber")
            .ifBlank { reportObj.optString("mobile") }
            .ifBlank { root.optString("mobile") }
            .trim()
        if (respMobile.isNotEmpty() && expectedMobileKey.isNotEmpty() &&
            normalizeMobileKey(respMobile) != expectedMobileKey
        ) {
            return@runCatching null
        }

        val respResellerId = reportObj.optString("resellerId")
            .ifBlank { root.optString("resellerId") }
            .trim()
        if (respResellerId.isNotEmpty() && allowedRemoteResellerId.isNotEmpty() &&
            !respResellerId.equals(allowedRemoteResellerId, ignoreCase = true) &&
            respResellerId != reseller.id.toString()
        ) {
            return@runCatching null
        }

        val hasSummaryFields = reportObj.has("ticketsBought") ||
            reportObj.has("grossSales") ||
            reportObj.has("totalSales") ||
            reportObj.has("approvedOrderCount") ||
            reportObj.has("ordersCount")
        if (!hasSummaryFields) return@runCatching null

        val ticketsBought = reportObj.optInt("ticketsBought", reportObj.optInt("approvedTickets", 0))
        val ticketsRedeemed = reportObj.optInt("ticketsRedeemed", reportObj.optInt("usedTickets", 0))
        val ticketsRemaining = reportObj.optInt("ticketsRemaining", (ticketsBought - ticketsRedeemed).coerceAtLeast(0))
        val grossSales = VoucherRepository.roundCurrency(
            if (reportObj.has("grossSales")) reportObj.optDouble("grossSales", 0.0)
            else reportObj.optDouble("totalSales", 0.0)
        )
        val commission = VoucherRepository.roundCurrency(
            if (reportObj.has("resellerCommission")) reportObj.optDouble("resellerCommission", 0.0)
            else reportObj.optDouble("commission", 0.0)
        )
        val approvedOrders = reportObj.optInt("approvedOrderCount", reportObj.optInt("ordersCount", 0))
        val purgedCodes = reportObj.optInt("purgedCodesCount", 0)

        val promoList = mutableListOf<PromoMonthlyBreakdown>()
        val promoArr = reportObj.optJSONArray("promoBreakdown")
            ?: reportObj.optJSONArray("promos")
        if (promoArr != null) {
            for (i in 0 until promoArr.length()) {
                val p = promoArr.optJSONObject(i) ?: continue
                promoList.add(
                    PromoMonthlyBreakdown(
                        promoTitle = p.optString("promoTitle").ifBlank { p.optString("title") }.ifBlank { "Ticket Promo" },
                        unitPrice = p.optDouble("unitPrice", p.optDouble("price", 0.0)),
                        batchCount = p.optInt("batchCount", 0),
                        ticketsCount = p.optInt("ticketsCount", p.optInt("qty", 0)),
                        redeemedCount = p.optInt("redeemedCount", p.optInt("used", 0)),
                        grossSales = VoucherRepository.roundCurrency(p.optDouble("grossSales", p.optDouble("sales", 0.0))),
                        resellerCommission = VoucherRepository.roundCurrency(p.optDouble("resellerCommission", p.optDouble("commission", 0.0))),
                        netAdminShare = 0.0
                    )
                )
            }
        }

        ResellerMonthlyReportResult(
            reachedServer = true,
            summary = MonthlySummaryStats(
                ticketsBought = ticketsBought,
                ticketsRedeemed = ticketsRedeemed,
                ticketsRemaining = ticketsRemaining,
                grossSales = grossSales,
                resellerCommission = commission,
                netAdminShare = 0.0,
                approvedOrderCount = approvedOrders,
                promoBreakdown = promoList
            ),
            purgedCodesCount = purgedCodes
        )
    }.getOrNull()

    private suspend fun hydrateOrdersForReseller(
        mobile: String,
        localReseller: ResellerEntity,
        strictResellerScope: Boolean = false
    ): Pair<Int, Boolean> {
        val cleanMobile = mobile.filter { it.isDigit() }
        if (cleanMobile.isEmpty()) return 0 to false
        val remoteResellerId = if (strictResellerScope) {
            ResellerSessionStore.getRemoteResellerId(mobile)
                ?.takeIf { it.isNotBlank() }
                ?: localReseller.id.takeIf { it > 0L }?.toString()
        } else null
        val authToken = if (strictResellerScope) {
            ResellerSessionStore.getAuthToken(mobile)
        } else null
        val encodedMobile = URLEncoder.encode(cleanMobile, "UTF-8")
        val query = if (!remoteResellerId.isNullOrBlank()) {
            "resellerId=${URLEncoder.encode(remoteResellerId, "UTF-8")}&mobile=$encodedMobile"
        } else {
            "mobile=$encodedMobile"
        }
        val resp = httpRequest("GET", "/api/tickets?$query", bearerToken = authToken) ?: return 0 to false
        if (resp.first !in 200..299 || resp.second.isBlank()) return 0 to false
        return parseAndUpsertTicketsResponse(
            body = resp.second,
            fallbackReseller = localReseller,
            restrictToReseller = if (strictResellerScope) localReseller else null,
            allowedRemoteResellerId = remoteResellerId
        )
    }

    private suspend fun parseAndUpsertTicketsResponse(
        body: String,
        fallbackReseller: ResellerEntity?,
        restrictToReseller: ResellerEntity? = null,
        allowedRemoteResellerId: String? = null
    ): Pair<Int, Boolean> {
        return runCatching {
            val root = JSONObject(body)
            if (!root.optBoolean("ok", true)) return@runCatching 0 to false
            val arr = root.optJSONArray("tickets") ?: return@runCatching 0 to true
            val existingOrders = voucherOrderDao.getAllOrders()
            val expectedMobileKey = restrictToReseller?.let { normalizeMobileKey(it.mobileNumber) }.orEmpty()
            var count = 0
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (restrictToReseller != null) {
                    val ticketMobile = obj.optString("resellerMobileNumber")
                        .ifBlank { obj.optString("mobile") }
                        .trim()
                    val ticketMobileKey = normalizeMobileKey(ticketMobile)
                    val ticketResellerId = obj.optString("resellerId").trim()
                    val mobileMatches = ticketMobileKey.isNotEmpty() && ticketMobileKey == expectedMobileKey
                    val idMatches = !allowedRemoteResellerId.isNullOrBlank() &&
                        ticketResellerId.isNotEmpty() &&
                        (ticketResellerId.equals(allowedRemoteResellerId, ignoreCase = true) ||
                            ticketResellerId == restrictToReseller.id.toString())
                    if (ticketMobileKey.isNotEmpty() && !mobileMatches) continue
                    if (ticketResellerId.isNotEmpty() && !idMatches && !mobileMatches) continue
                }
                upsertOrderFromServer(obj, fallbackReseller, existingOrders)
                count++
            }
            count to true
        }.getOrDefault(0 to false)
    }

    private suspend fun upsertOrderFromServer(
        obj: JSONObject,
        fallbackReseller: ResellerEntity?,
        cachedOrders: List<VoucherOrderEntity>
    ) {
        val remoteId = obj.optString("id")
            .ifBlank { obj.optString("remoteId") }
            .ifBlank { obj.optString("_id") }
            .trim()
        val mobile = obj.optString("resellerMobileNumber")
            .ifBlank { obj.optString("mobile") }
            .ifBlank { fallbackReseller?.mobileNumber.orEmpty() }
            .trim()
        if (mobile.isEmpty()) return

        val reseller = fallbackReseller?.takeIf { normalizeMobileKey(it.mobileNumber) == normalizeMobileKey(mobile) }
            ?: findResellerByMobile(mobile)
        val barangayName = obj.optString("originBarangay")
            .ifBlank { obj.optString("barangay") }
            .ifBlank { reseller?.originBarangay.orEmpty() }
            .trim()
        val barangay = if (barangayName.isNotBlank()) findBarangayLocal("", barangayName) else null
        val remoteResellerName = obj.optString("resellerName")
            .ifBlank { obj.optString("name") }
            .trim()
        val resellerName = when {
            remoteResellerName.isNotBlank() && !isMobileLikeName(remoteResellerName, mobile) -> remoteResellerName
            reseller != null && reseller.fullName.isNotBlank() -> reseller.fullName
            else -> remoteResellerName.ifBlank { mobile }
        }
        val rawCommissionPercent = parseNormalizedCommission(obj)
        // Do NOT auto-add resellers from tickets (prevents deleted resellers from reappearing)
        val resolvedResellerId = reseller?.id ?: 0L
        val resellerCommissionFallback = reseller?.commissionRate ?: 0.0

        val createdAt = parseTimestamp(obj.opt("createdAt"), System.currentTimeMillis())
        val approvedAt = if (obj.has("approvedAt") && !obj.isNull("approvedAt")) {
            parseTimestamp(obj.opt("approvedAt"), 0L).takeIf { it > 0L }
        } else null
        val rejectedAt = if (obj.has("rejectedAt") && !obj.isNull("rejectedAt")) {
            parseTimestamp(obj.opt("rejectedAt"), 0L).takeIf { it > 0L }
        } else null

        val rawStatus = obj.optString("status", VoucherOrderEntity.STATUS_PENDING)
            .trim()
            .uppercase(Locale.US)
        val status = when (rawStatus) {
            "APPROVED", "COMPLETED", "PAID" -> VoucherOrderEntity.STATUS_APPROVED
            "PROCESSING", "IN_PROGRESS" -> VoucherOrderEntity.STATUS_PROCESSING
            "REJECTED", "CANCELLED", "DECLINED" -> VoucherOrderEntity.STATUS_REJECTED
            else -> VoucherOrderEntity.STATUS_PENDING
        }

        val codes = extractCodes(obj)
        val voucherDetails = extractVoucherDetails(obj)
        val codedDetails = voucherDetails.filter { it.code.isNotEmpty() }
        val distinctDetailPrices = voucherDetails.map { it.price }.filter { it > 0.0 }.distinct()
        val distinctDetailPromos = voucherDetails.map { it.promo }.filter { it.isNotBlank() && !it.equals("Ticket Promo", ignoreCase = true) }.distinct()
        val distinctDetailProfiles = voucherDetails.map { it.profile }.filter { it.isNotBlank() }.distinct()
        val unitPrice = (optFiniteDouble(obj, "unitPrice") ?: optFiniteDouble(obj, "price"))
            ?.takeIf { it > 0.0 }
            ?: distinctDetailPrices.singleOrNull()
            ?: 0.0
        val rawQty = obj.optInt("quantity", obj.optInt("qty", 0))
        val quantity = when {
            rawQty > 0 -> rawQty
            codedDetails.isNotEmpty() -> codedDetails.size
            codes.isNotEmpty() -> codes.size
            else -> 1
        }
        val rawTotalPrice = optFiniteDouble(obj, "totalPrice")
            ?: optFiniteDouble(obj, "grossTotal")
            ?: optFiniteDouble(obj, "amount")
        val detailsPriceSum = codedDetails.sumOf { it.price }.takeIf { it > 0.0 }
        val totalPrice = when {
            rawTotalPrice != null && rawTotalPrice > 0.0 -> rawTotalPrice
            detailsPriceSum != null -> detailsPriceSum
            unitPrice > 0.0 && quantity > 0 -> unitPrice * quantity
            else -> 0.0
        }
        val commissionPercent = when {
            rawCommissionPercent != null && rawCommissionPercent > 0.0 -> rawCommissionPercent
            resellerCommissionFallback > 0.0 -> resellerCommissionFallback
            else -> rawCommissionPercent ?: 0.0
        }
        val discountAmount = optFiniteDouble(obj, "discountAmount")
            ?: (totalPrice * (commissionPercent / 100.0))
        val netAmountToPay = optFiniteDouble(obj, "netAmountToPay")
            ?: (totalPrice - discountAmount).coerceAtLeast(0.0)
        val redeemedCount = obj.optInt("redeemedCount", extractUsedCount(obj))
        val mikrotikComment = obj.optString("mikrotikComment").ifBlank { obj.optString("comment") }
        val rawPromoTitle = obj.optString("promoTitle")
            .ifBlank { obj.optString("promoName") }
            .ifBlank { obj.optString("promo") }
            .ifBlank { obj.optString("title") }
            .ifBlank { distinctDetailPromos.singleOrNull().orEmpty() }
            .ifBlank { distinctDetailPromos.joinToString(" + ") }
        val normalizedPromoTitle = VoucherOrderEntity.normalizePesoText(rawPromoTitle).trim()
        val isGenericPromoTitle = normalizedPromoTitle.isBlank() ||
            normalizedPromoTitle.equals("Ticket Promo", ignoreCase = true)
        val promoTitle = when {
            isGenericPromoTitle -> "Ticket Promo"
            normalizedPromoTitle.contains("₱") -> normalizedPromoTitle
            unitPrice > 0.0 -> VoucherRepository.formatPromoLabel(unitPrice, normalizedPromoTitle)
            else -> normalizedPromoTitle
        }
        val serverProfile = obj.optString("mikrotikProfile")
            .ifBlank { obj.optString("profile") }
            .ifBlank { distinctDetailProfiles.joinToString(", ") }
            .trim()
        val rawProofUrl = obj.optString("receiptImagePath")
            .ifBlank { obj.optString("receiptImageUrl") }
            .ifBlank { obj.optString("proofUrl") }
            .ifBlank { obj.optString("receiptUrl") }
            .ifBlank { obj.optString("paymentProofUrl") }
        val proofPath = resolveImageUrl(rawProofUrl, baseUrl)
        val fallbackBatchItemsJson = extractBatchItemsJson(obj)
        val fallbackItemsQty = if (fallbackBatchItemsJson.isNotBlank()) {
            VoucherOrderEntity.decodeLineItems(fallbackBatchItemsJson).sumOf { it.quantity.coerceAtLeast(0) }
        } else 0
        val voucherDetailsBatchJson = buildBatchItemsJsonFromVoucherDetails(
            details = voucherDetails,
            requestedTotalQty = quantity,
            fallbackUnitPrice = unitPrice,
            fallbackPromo = promoTitle,
            fallbackProfile = serverProfile,
            commissionPercent = commissionPercent,
            codesFallback = codes
        )
        val detailsItemsQty = if (voucherDetailsBatchJson.isNotBlank()) {
            VoucherOrderEntity.decodeLineItems(voucherDetailsBatchJson).sumOf { it.quantity.coerceAtLeast(0) }
        } else 0
        val batchItemsJson = when {
            // Preserve valid requested quantities from batchItemsJson when voucherDetails lacks codes or under-counts qty
            fallbackBatchItemsJson.isNotBlank() && fallbackItemsQty >= quantity && codedDetails.size < quantity ->
                fallbackBatchItemsJson
            codedDetails.isNotEmpty() && detailsItemsQty >= quantity && voucherDetailsBatchJson.isNotBlank() ->
                voucherDetailsBatchJson
            fallbackBatchItemsJson.isNotBlank() && fallbackItemsQty >= detailsItemsQty ->
                fallbackBatchItemsJson
            voucherDetailsBatchJson.isNotBlank() -> voucherDetailsBatchJson
            else -> ""
        }

        val match = (if (remoteId.isNotBlank()) voucherOrderDao.findByRemoteId(remoteId) else null)
            ?: cachedOrders.firstOrNull { local ->
                (remoteId.isNotBlank() && local.remoteId == remoteId) ||
                    (mikrotikComment.isNotBlank() && local.mikrotikComment == mikrotikComment) ||
                    (local.resellerMobileNumber == mobile &&
                        kotlin.math.abs(local.createdAt - createdAt) < 5_000L &&
                        local.quantity == quantity &&
                        kotlin.math.abs(local.totalPrice - totalPrice) < 0.01)
            }

        if (match != null) {
            val localCodes = match.codesList()
            val hasPurgedCodes = match.purgedCodesCount > 0
            val mergedCodesList = when {
                hasPurgedCodes -> localCodes
                else -> (localCodes + codes).map { it.trim() }.filter { isValidVoucherCode(it) }.distinct()
            }
            val mergedCodes = mergedCodesList.joinToString("\n")
            val targetQty = if (quantity > 0) quantity else match.quantity
            val incomingBatchQty = if (batchItemsJson.isNotBlank()) {
                VoucherOrderEntity.decodeLineItems(batchItemsJson).sumOf { it.quantity.coerceAtLeast(0) }
            } else 0
            val localBatchQty = if (match.batchItemsJson.isNotBlank()) {
                VoucherOrderEntity.decodeLineItems(match.batchItemsJson).sumOf { it.quantity.coerceAtLeast(0) }
            } else 0
            val mergedBatchJson = when {
                hasPurgedCodes -> match.batchItemsJson
                match.status == VoucherOrderEntity.STATUS_PROCESSING && match.batchItemsJson.isNotBlank() ->
                    match.batchItemsJson
                // Never overwrite full requested line-item quantities with a corrupted qty=1 summary from stub voucherDetails
                match.batchItemsJson.isNotBlank() && localBatchQty >= targetQty && incomingBatchQty < targetQty ->
                    match.batchItemsJson
                batchItemsJson.isNotBlank() && incomingBatchQty >= localBatchQty -> batchItemsJson
                batchItemsJson.isNotBlank() -> batchItemsJson
                else -> match.batchItemsJson
            }
            val mergedProof = proofPath ?: match.receiptImagePath
            val mergedStatus = when {
                match.status == VoucherOrderEntity.STATUS_APPROVED || status == VoucherOrderEntity.STATUS_APPROVED ->
                    VoucherOrderEntity.STATUS_APPROVED
                match.status == VoucherOrderEntity.STATUS_REJECTED || status == VoucherOrderEntity.STATUS_REJECTED ->
                    VoucherOrderEntity.STATUS_REJECTED
                match.status == VoucherOrderEntity.STATUS_PROCESSING || status == VoucherOrderEntity.STATUS_PROCESSING ->
                    VoucherOrderEntity.STATUS_PROCESSING
                else -> VoucherOrderEntity.STATUS_PENDING
            }
            val mergedResellerName = when {
                remoteResellerName.isNotBlank() && !isMobileLikeName(remoteResellerName, mobile) -> remoteResellerName
                match.resellerName.isNotBlank() && !isMobileLikeName(match.resellerName, mobile) -> match.resellerName
                reseller != null && reseller.fullName.isNotBlank() && !isMobileLikeName(reseller.fullName, mobile) -> reseller.fullName
                match.resellerName.isNotBlank() -> match.resellerName
                else -> resellerName
            }
            val mergedUnitPrice = if (unitPrice > 0.0) unitPrice else match.unitPrice
            val mergedTotalPrice = if (totalPrice > 0.0) totalPrice else match.totalPrice
            val mergedCommissionPercent = when {
                rawCommissionPercent != null && rawCommissionPercent > 0.0 -> rawCommissionPercent
                match.commissionPercent > 0.0 -> match.commissionPercent
                resellerCommissionFallback > 0.0 -> resellerCommissionFallback
                else -> rawCommissionPercent ?: match.commissionPercent
            }
            val mergedDiscountAmount = if (discountAmount > 0.0) discountAmount else match.discountAmount
            val mergedNetAmountToPay = if (netAmountToPay > 0.0) netAmountToPay else match.netAmountToPay
            val mergedPromoTitle = when {
                !isGenericPromoTitle && normalizedPromoTitle.contains("₱") -> normalizedPromoTitle
                !isGenericPromoTitle && mergedUnitPrice > 0.0 ->
                    VoucherRepository.formatPromoLabel(mergedUnitPrice, normalizedPromoTitle)
                !isGenericPromoTitle -> normalizedPromoTitle
                match.promoTitle.isNotBlank() && !match.promoTitle.equals("Ticket Promo", ignoreCase = true) ->
                    match.promoTitle
                else -> match.promoTitle.ifBlank { promoTitle }
            }
            voucherOrderDao.updateOrder(
                match.copy(
                    resellerId = if (resolvedResellerId > 0L) resolvedResellerId else match.resellerId,
                    resellerName = mergedResellerName,
                    resellerMobileNumber = mobile,
                    barangayId = barangay?.id ?: match.barangayId,
                    originBarangay = barangay?.originLabel ?: barangayName.ifBlank { match.originBarangay },
                    promoTitle = mergedPromoTitle,
                    mikrotikProfile = serverProfile.ifBlank { match.mikrotikProfile },
                    unitPrice = mergedUnitPrice,
                    quantity = if (quantity > 0) quantity else match.quantity,
                    redeemedCount = maxOf(match.redeemedCount, redeemedCount),
                    totalPrice = mergedTotalPrice,
                    commissionPercent = mergedCommissionPercent,
                    discountAmount = mergedDiscountAmount,
                    netAmountToPay = mergedNetAmountToPay,
                    gcashRefNumber = obj.optString("gcashRefNumber").ifBlank { match.gcashRefNumber },
                    receiptImagePath = mergedProof,
                    status = mergedStatus,
                    generatedCodes = mergedCodes,
                    mikrotikComment = mikrotikComment.ifBlank { match.mikrotikComment },
                    hotspotHeaderName = obj.optString("hotspotHeaderName").ifBlank { match.hotspotHeaderName },
                    rejectionReason = obj.optString("rejectionReason").ifBlank { match.rejectionReason },
                    approvedAt = approvedAt ?: match.approvedAt,
                    rejectedAt = rejectedAt ?: match.rejectedAt,
                    batchItemsJson = mergedBatchJson,
                    remoteId = remoteId.ifBlank { match.remoteId }
                )
            )
        } else {
            voucherOrderDao.insertOrder(
                VoucherOrderEntity(
                    resellerId = resolvedResellerId,
                    resellerName = resellerName,
                    resellerMobileNumber = mobile,
                    barangayId = barangay?.id ?: reseller?.barangayId,
                    originBarangay = barangay?.originLabel ?: barangayName,
                    promoId = obj.optLong("promoId", 0L),
                    promoTitle = promoTitle,
                    mikrotikProfile = serverProfile,
                    unitPrice = unitPrice,
                    quantity = quantity,
                    redeemedCount = redeemedCount,
                    totalPrice = totalPrice,
                    commissionPercent = commissionPercent,
                    discountAmount = discountAmount,
                    netAmountToPay = netAmountToPay,
                    gcashRefNumber = obj.optString("gcashRefNumber").ifBlank { obj.optString("refNumber") },
                    receiptImagePath = proofPath,
                    status = status,
                    generatedCodes = codes.joinToString("\n"),
                    mikrotikComment = mikrotikComment,
                    hotspotHeaderName = obj.optString("hotspotHeaderName").ifBlank {
                        barangay?.hotspotHeaderName ?: AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER
                    },
                    rejectionReason = obj.optString("rejectionReason").takeIf { it.isNotBlank() },
                    createdAt = createdAt,
                    approvedAt = approvedAt,
                    rejectedAt = rejectedAt,
                    batchItemsJson = batchItemsJson,
                    remoteId = remoteId
                )
            )
        }
    }

    private data class OrderSummaryFields(
        val qty: Int,
        val amount: Double,
        val unitPrice: Double,
        val promoName: String,
        val profile: String
    )

    private data class VoucherDetailDto(
        val code: String,
        val price: Double,
        val promo: String,
        val profile: String,
        val qty: Int = 0
    )

    private fun buildOrderSummaryFields(order: VoucherOrderEntity): OrderSummaryFields {
        val items = order.lineItems()
        val itemsQty = items.sumOf { it.quantity.coerceAtLeast(0) }
        val qty = if (order.quantity > 0) order.quantity else itemsQty
        val itemsAmount = items.sumOf {
            when {
                it.lineTotal.isFinite() && it.lineTotal > 0.0 -> it.lineTotal
                it.unitPrice.isFinite() && it.unitPrice > 0.0 && it.quantity > 0 -> it.unitPrice * it.quantity
                else -> 0.0
            }
        }
        val amount = if (order.totalPrice.isFinite() && order.totalPrice > 0.0) order.totalPrice else itemsAmount
        val unitPrice = when {
            items.size == 1 && items.first().unitPrice.isFinite() && items.first().unitPrice > 0.0 ->
                items.first().unitPrice
            order.unitPrice.isFinite() && order.unitPrice > 0.0 -> order.unitPrice
            items.size == 1 && qty > 0 && amount > 0.0 -> amount / qty
            else -> 0.0
        }
        val rawTitle = VoucherOrderEntity.normalizePesoText(order.promoTitle).trim()
        val promoName = when {
            rawTitle.isNotBlank() && !rawTitle.equals("Ticket Promo", ignoreCase = true) -> rawTitle
            items.size == 1 -> VoucherOrderEntity.normalizePesoText(items.first().promoTitle).trim().ifBlank { rawTitle }
            items.isNotEmpty() -> items.joinToString(" + ") { item ->
                val cleanPromo = VoucherOrderEntity.normalizePesoText(item.promoTitle).trim()
                "${item.quantity}x $cleanPromo"
            }
            else -> rawTitle
        }
        val profile = order.mikrotikProfile.trim().ifBlank {
            items.map { it.mikrotikProfile.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
        }
        return OrderSummaryFields(
            qty = qty,
            amount = amount,
            unitPrice = unitPrice,
            promoName = promoName,
            profile = profile
        )
    }

    private fun isValidVoucherCode(raw: String?): Boolean {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return !clean.equals("undefined", ignoreCase = true) &&
            !clean.equals("null", ignoreCase = true) &&
            !clean.equals("nan", ignoreCase = true)
    }

    private fun buildVoucherDetailsArray(
        order: VoucherOrderEntity,
        summary: OrderSummaryFields,
        forApproval: Boolean
    ): JSONArray {
        val arr = JSONArray()
        val seenCodes = mutableSetOf<String>()
        if (forApproval) {
            order.stubEntries().forEach { entry ->
                val code = entry.code.trim()
                if (!isValidVoucherCode(code) || !seenCodes.add(code)) return@forEach
                val price = if (entry.unitPrice.isFinite() && entry.unitPrice > 0.0) entry.unitPrice else summary.unitPrice
                val promo = VoucherOrderEntity.normalizePesoText(entry.promoTitle).trim()
                    .takeUnless { it.isBlank() || it.equals("Ticket Promo", ignoreCase = true) }
                    ?: summary.promoName
                val profile = entry.mikrotikProfile.trim()
                    .takeUnless { it.isBlank() || (it == "default" && summary.profile.isNotBlank() && summary.profile != "default") }
                    ?: summary.profile
                arr.put(
                    JSONObject()
                        .put("code", code)
                        .put("profile", profile)
                        .put("mikrotikProfile", profile)
                        .put("promo", promo)
                        .put("promoTitle", promo)
                        .put("price", price)
                )
            }
            order.codesList().forEach { rawCode ->
                val code = rawCode.trim()
                if (!isValidVoucherCode(code) || !seenCodes.add(code)) return@forEach
                arr.put(
                    JSONObject()
                        .put("code", code)
                        .put("profile", summary.profile)
                        .put("mikrotikProfile", summary.profile)
                        .put("promo", summary.promoName)
                        .put("promoTitle", summary.promoName)
                        .put("price", summary.unitPrice)
                )
            }
        } else {
            // Never emit placeholder objects with code:"" into voucherDetails.
            // Pending line items are persisted via batchItemsJson; voucherDetails only carries real generated codes.
            order.lineItems().forEach { item ->
                val price = if (item.unitPrice.isFinite() && item.unitPrice > 0.0) item.unitPrice else summary.unitPrice
                val promo = VoucherOrderEntity.normalizePesoText(item.promoTitle).trim()
                    .takeUnless { it.isBlank() || it.equals("Ticket Promo", ignoreCase = true) }
                    ?: summary.promoName
                val profile = item.mikrotikProfile.trim().ifBlank { summary.profile }
                item.generatedCodes.forEach { rawCode ->
                    val code = rawCode.trim()
                    if (!isValidVoucherCode(code) || !seenCodes.add(code)) return@forEach
                    arr.put(
                        JSONObject()
                            .put("code", code)
                            .put("profile", profile)
                            .put("mikrotikProfile", profile)
                            .put("promo", promo)
                            .put("promoTitle", promo)
                            .put("price", price)
                    )
                }
            }
        }
        return arr
    }

    private fun extractVoucherDetails(obj: JSONObject): List<VoucherDetailDto> {
        val arr = obj.optJSONArray("voucherDetails") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val code = item.optString("code").ifBlank { item.optString("name") }.trim()
                if (!isValidVoucherCode(code)) continue
                val price = (optFiniteDouble(item, "price") ?: optFiniteDouble(item, "unitPrice"))
                    ?.takeIf { it >= 0.0 } ?: 0.0
                val promo = VoucherOrderEntity.normalizePesoText(
                    item.optString("promo")
                        .ifBlank { item.optString("promoName") }
                        .ifBlank { item.optString("promoTitle") }
                        .ifBlank { item.optString("title") }
                ).trim()
                val profile = item.optString("profile")
                    .ifBlank { item.optString("mikrotikProfile") }
                    .trim()
                val itemQty = item.optInt("quantity", item.optInt("qty", 0)).coerceAtLeast(0)
                add(VoucherDetailDto(code = code, price = price, promo = promo, profile = profile, qty = itemQty))
            }
        }
    }

    private fun buildBatchItemsJsonFromVoucherDetails(
        details: List<VoucherDetailDto>,
        requestedTotalQty: Int,
        fallbackUnitPrice: Double,
        fallbackPromo: String,
        fallbackProfile: String,
        commissionPercent: Double,
        codesFallback: List<String>
    ): String {
        if (details.isEmpty()) return ""
        val byCode = details.filter { it.code.isNotEmpty() }.associateBy { it.code }
        val ordered = if (codesFallback.isNotEmpty() && byCode.isNotEmpty()) {
            codesFallback.map { code ->
                byCode[code] ?: VoucherDetailDto(
                    code = code,
                    price = fallbackUnitPrice,
                    promo = fallbackPromo,
                    profile = fallbackProfile
                )
            }
        } else {
            details
        }
        val grouped = LinkedHashMap<Triple<String, Double, String>, Pair<MutableList<String>, Int>>()
        ordered.forEach { d ->
            val resolvedPrice = if (d.price > 0.0) d.price else fallbackUnitPrice
            val resolvedPromo = d.promo.takeUnless { it.isBlank() || it.equals("Ticket Promo", ignoreCase = true) }
                ?: fallbackPromo
            val resolvedProfile = d.profile.ifBlank { fallbackProfile }
            val key = Triple(resolvedPromo, resolvedPrice, resolvedProfile)
            val prev = grouped[key] ?: (mutableListOf<String>() to 0)
            if (d.code.isNotEmpty()) prev.first.add(d.code)
            val nextQtySum = prev.second + d.qty.coerceAtLeast(0)
            grouped[key] = prev.first to nextQtySum
        }
        val groupCount = grouped.size
        val lineItems = grouped.entries.map { (key, pair) ->
            val (promo, price, profile) = key
            val groupCodes = pair.first.distinct()
            val declaredQty = pair.second
            val qty = when {
                declaredQty > 0 -> maxOf(declaredQty, groupCodes.size)
                groupCount == 1 && requestedTotalQty > 0 -> maxOf(requestedTotalQty, groupCodes.size)
                groupCodes.isNotEmpty() -> groupCodes.size
                else -> 1
            }
            val lineTotal = price * qty
            val discount = lineTotal * (commissionPercent.coerceIn(0.0, 100.0) / 100.0)
            OrderLineItem(
                promoId = 0L,
                promoTitle = promo,
                promoDuration = VoucherOrderEntity.extractDurationLabel(promo),
                mikrotikProfile = profile,
                unitPrice = price,
                quantity = qty,
                lineTotal = lineTotal,
                discountAmount = discount,
                netAmountToPay = (lineTotal - discount).coerceAtLeast(0.0),
                generatedCodes = groupCodes
            )
        }
        return if (lineItems.isNotEmpty()) VoucherOrderEntity.encodeLineItems(lineItems) else ""
    }

    private fun orderToJson(order: VoucherOrderEntity): JSONObject {
        val summary = buildOrderSummaryFields(order)
        val codesArr = JSONArray()
        order.codesList().forEach { codesArr.put(it) }
        val voucherDetailsArr = buildVoucherDetailsArray(order, summary, forApproval = false)
        return JSONObject()
            .apply { if (order.remoteId.isNotBlank()) put("id", order.remoteId) }
            .put("resellerName", order.resellerName)
            .put("mobile", order.resellerMobileNumber)
            .put("resellerMobileNumber", order.resellerMobileNumber)
            .put("barangay", order.originBarangay)
            .put("originBarangay", order.originBarangay)
            .put("promoId", order.promoId)
            .put("promoTitle", summary.promoName)
            .put("promoName", summary.promoName)
            .put("mikrotikProfile", summary.profile)
            .put("profile", summary.profile)
            .put("unitPrice", summary.unitPrice)
            .put("qty", summary.qty)
            .put("quantity", summary.qty)
            .put("redeemedCount", order.redeemedCount)
            .put("amount", summary.amount)
            .put("totalPrice", summary.amount)
            .put("commissionPercent", order.commissionPercent)
            .put("discountAmount", order.discountAmount)
            .put("netAmountToPay", order.netAmountToPay)
            .put("gcashRefNumber", order.gcashRefNumber)
            .put("proofUrl", resolveImageUrl(order.receiptImagePath, baseUrl).orEmpty())
            .put("receiptImagePath", resolveImageUrl(order.receiptImagePath, baseUrl).orEmpty())
            .put("status", order.status)
            .put("vouchers", codesArr)
            .put("voucherDetails", voucherDetailsArr)
            .put("generatedCodes", order.generatedCodes)
            .put("mikrotikComment", order.mikrotikComment)
            .put("hotspotHeaderName", order.hotspotHeaderName)
            .put("rejectionReason", order.rejectionReason ?: JSONObject.NULL)
            .put("createdAt", order.createdAt)
            .put("approvedAt", order.approvedAt ?: JSONObject.NULL)
            .put("rejectedAt", order.rejectedAt ?: JSONObject.NULL)
            .put("batchItemsJson", order.batchItemsJson)
    }

    private fun extractCodes(obj: JSONObject): List<String> {
        val arr = obj.optJSONArray("vouchers")
            ?: obj.optJSONArray("generatedCodes")
            ?: obj.optJSONArray("codes")
        if (arr != null) {
            return buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    val code = when (item) {
                        is JSONObject -> item.optString("code").ifBlank { item.optString("name") }
                        else -> item?.toString().orEmpty()
                    }.trim()
                    if (isValidVoucherCode(code)) add(code)
                }
            }
        }
        val rawStr = obj.optString("generatedCodes").ifBlank { obj.optString("vouchers") }
        return rawStr.split("\n", ",").map { it.trim() }.filter { isValidVoucherCode(it) }
    }

    private fun extractUsedCount(obj: JSONObject): Int {
        val arr = obj.optJSONArray("vouchers") ?: return 0
        var used = 0
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optBoolean("used", false) || item.optBoolean("redeemed", false)) used++
        }
        return used
    }

    private fun extractBatchItemsJson(obj: JSONObject): String {
        val rawStr = obj.optString("batchItemsJson").trim()
        if (rawStr.isNotEmpty()) {
            val decoded = VoucherOrderEntity.decodeLineItems(rawStr)
            return if (decoded.isNotEmpty()) VoucherOrderEntity.encodeLineItems(decoded) else rawStr
        }
        val itemsArr = obj.optJSONArray("batchItems") ?: obj.optJSONArray("items") ?: return ""
        val parsed = mutableListOf<OrderLineItem>()
        for (i in 0 until itemsArr.length()) {
            val item = itemsArr.optJSONObject(i) ?: continue
            val itemCodes = extractCodes(item)
            parsed.add(
                OrderLineItem(
                    promoId = item.optLong("promoId", 0L),
                    promoTitle = VoucherOrderEntity.normalizePesoText(item.optString("promoTitle")),
                    promoDuration = VoucherOrderEntity.normalizePesoText(item.optString("promoDuration")),
                    mikrotikProfile = item.optString("mikrotikProfile"),
                    unitPrice = item.optDouble("unitPrice", 0.0),
                    quantity = item.optInt("quantity", 0),
                    lineTotal = item.optDouble("lineTotal", 0.0),
                    discountAmount = item.optDouble("discountAmount", 0.0),
                    netAmountToPay = item.optDouble("netAmountToPay", 0.0),
                    generatedCodes = itemCodes,
                    redeemedCount = item.optInt("redeemedCount", 0)
                )
            )
        }
        return if (parsed.isNotEmpty()) VoucherOrderEntity.encodeLineItems(parsed) else ""
    }

    private fun httpRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        readTimeoutMs: Int = 10_000,
        bearerToken: String? = null
    ): Pair<Int, String>? {
        return try {
            val isGet = method.equals("GET", ignoreCase = true)
            val finalPath = if (isGet) {
                val sep = if (path.contains("?")) "&" else "?"
                "$path${sep}t=${System.currentTimeMillis()}"
            } else {
                path
            }
            val requestBody = body?.toString()
                ?.toRequestBody("application/json; charset=UTF-8".toMediaType())
            val reqBuilder = Request.Builder()
                .url("$baseUrl$finalPath")
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store, no-cache")
                .header("Pragma", "no-cache")
            if (isGet) {
                reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
            }
            if (apiKey.isNotBlank()) {
                reqBuilder.header("x-api-key", apiKey)
            }
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
            }
            val upperMethod = method.uppercase(Locale.US)
            when (upperMethod) {
                "GET" -> reqBuilder.get()
                "DELETE" -> if (requestBody != null) reqBuilder.delete(requestBody) else reqBuilder.delete()
                else -> reqBuilder.method(upperMethod, requestBody ?: "".toRequestBody("application/json; charset=UTF-8".toMediaType()))
            }
            val client = if (readTimeoutMs == 10_000) {
                httpClient
            } else {
                httpClient.newBuilder().readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
            }
            client.newCall(reqBuilder.build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                response.code to text
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeFileToDataUrl(file: File): String? = runCatching {
        if (file.length() > MAX_UPLOAD_BYTES) return null
        val bytes = file.readBytes()
        val ext = file.extension.lowercase(Locale.US)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        "data:$mime;base64,$b64"
    }.getOrNull()

    private fun parseTimestamp(raw: Any?, fallback: Long): Long {
        if (raw == null || raw === JSONObject.NULL) return fallback
        when (raw) {
            is Number -> return raw.toLong()
            is String -> {
                raw.toLongOrNull()?.let { return it }
                val patterns = listOf(
                    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    "yyyy-MM-dd HH:mm:ss"
                )
                for (pattern in patterns) {
                    runCatching {
                        SimpleDateFormat(pattern, Locale.US).apply {
                            timeZone = TimeZone.getTimeZone("UTC")
                        }.parse(raw)?.time
                    }.getOrNull()?.let { return it }
                }
            }
        }
        return fallback
    }

    private fun optFiniteDouble(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optDouble(key, Double.NaN)
        return if (value.isFinite()) value else null
    }

    private fun isMobileLikeName(name: String, mobile: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return true
        val cleanMobile = mobile.trim()
        if (cleanName.equals(cleanMobile, ignoreCase = true)) return true
        val nameDigits = cleanName.filter { it.isDigit() }
        val mobileDigits = cleanMobile.filter { it.isDigit() }
        return nameDigits.isNotEmpty() &&
            nameDigits == mobileDigits &&
            cleanName.all { it.isDigit() || it in " +()-." }
    }

    companion object {
        const val DEFAULT_RELAY_URL = "http://207.148.65.231:3001"
        private const val MAX_UPLOAD_BYTES = 4L * 1024L * 1024L

        fun resolveBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            return if (trimmed.isEmpty() || trimmed.contains("YOUR_MIKROTIK_RELAY_BASE_URL", ignoreCase = true)) {
                DEFAULT_RELAY_URL
            } else {
                trimmed
            }
        }

        fun resolveImageUrl(pathOrUrl: String?, relayBaseUrl: String = DEFAULT_RELAY_URL): String? {
            val clean = pathOrUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when {
                isDataImageUri(clean) -> clean
                clean.startsWith("http://", ignoreCase = true) ||
                    clean.startsWith("https://", ignoreCase = true) -> clean
                clean.startsWith("/") && !clean.startsWith("/data/") && !clean.startsWith("/storage/") ->
                    "${resolveBaseUrl(relayBaseUrl)}$clean"
                else -> clean
            }
        }

        fun isDataImageUri(pathOrUrl: String?): Boolean {
            val clean = pathOrUrl?.trim().orEmpty()
            return clean.startsWith("data:image/", ignoreCase = true)
        }

        fun toImageModel(pathOrUrl: String?): Any? {
            val clean = pathOrUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return when {
                isDataImageUri(clean) -> runCatching {
                    val commaIdx = clean.indexOf(',')
                    if (commaIdx <= 0) return@runCatching null
                    val b64 = clean.substring(commaIdx + 1)
                    Base64.decode(b64, Base64.DEFAULT)
                }.getOrNull()
                isRemoteUrl(clean) -> clean
                clean.startsWith("/") && !clean.startsWith("/data/") && !clean.startsWith("/storage/") ->
                    "$DEFAULT_RELAY_URL$clean"
                else -> StorageHelper.safeExistingFile(clean)
            }
        }

        fun isRemoteUrl(pathOrUrl: String?): Boolean {
            val clean = pathOrUrl?.trim().orEmpty()
            return clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true)
        }
    }
}
