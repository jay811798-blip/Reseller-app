package com.example.data.remote

import com.example.BuildConfig
import com.example.data.local.entity.BarangayEntity
import com.example.util.CommissionHelper
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

sealed interface MikrotikResult<out T> {
    data class Success<T>(val data: T) : MikrotikResult<T>
    data class Error(val message: String) : MikrotikResult<Nothing>
}

data class MikrotikSystemInfo(
    val boardName: String,
    val version: String,
    val platform: String
)

data class MikrotikHotspotUser(
    val name: String,
    val uptime: String = "0s",
    val uptimeSeconds: Long = 0L,
    val limitUptime: String = "",
    val profile: String = "",
    val comment: String = "",
    val disabled: Boolean = false
)

data class MikrotikBatchVoucherResult(
    val createdCodes: List<String> = emptyList(),
    val existingCodes: List<String> = emptyList(),
    val collidedCodes: List<String> = emptyList(),
    val mismatchedCodes: List<String> = emptyList(),
    val failedCodes: List<String> = emptyList(),
    val totalForComment: Int? = null,
    val persistedToServer: Boolean = false,
    val serverStatus: String = "",
    val httpStatusCode: Int = 200,
    val serverErrorMessage: String = ""
) {
    val isHttpSuccess: Boolean
        get() = httpStatusCode in 200..299

    val confirmedCodes: List<String>
        get() = (existingCodes + createdCodes).map { it.trim() }.filter {
            it.isNotEmpty() &&
                !it.equals("undefined", ignoreCase = true) &&
                !it.equals("null", ignoreCase = true) &&
                !it.equals("nan", ignoreCase = true)
        }.distinct()
}

data class RelayResellerProfile(
    val id: String,
    val name: String,
    val mobile: String,
    val barangay: String,
    val active: Boolean,
    val commission: Double = 0.0,
    val commissionPercent: Double = 0.0,
    val authToken: String = ""
)


interface MikrotikClient {
    suspend fun testConnection(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo>
    
suspend fun saveRouterSettings(
    barangay: String,
    routerHostPort: String,
    username: String,
    password: String,
    apiMode: String,
    relayBaseUrl: String = "http://207.148.65.231:3001",
    relayApiKey: String = ""
): MikrotikResult<Unit>

    suspend fun createHotspotVoucherUser(
        routerIp: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit>

    suspend fun testConnectionWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String
    ): MikrotikResult<MikrotikSystemInfo> = testConnection(routerHostPort, username, password)

    suspend fun createHotspotVoucherUserWithMode(
    routerHostPort: String,
    username: String,
    password: String,
    server: String,
    profile: String,
    voucherCode: String,
    comment: String,
    apiMode: String,
    limitUptime: String = "",
    validity: String = ""
): MikrotikResult<Unit>
    
        suspend fun resellerLogin(
        mobile: String,
        password: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<RelayResellerProfile>

    suspend fun registerReseller(
        name: String,
        mobile: String,
        password: String,
        barangay: String,
        code: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<RelayResellerProfile>
    
    suspend fun syncResellers(
        resellersJsonArray: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<Int>

    suspend fun fetchResellers(
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<List<RelayResellerProfile>>
    suspend fun uploadProof(
        dataUrl: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<String>

    suspend fun createTicketOnServer(
        ticketJson: JSONObject,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<JSONObject>

    suspend fun approveTicketOnServer(
        ticketId: String,
        vouchers: List<String>,
        proofUrl: String,
        approvedBy: String = "admin",
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<JSONObject>

    suspend fun getTicketsByMobile(
        mobile: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<List<JSONObject>>

    suspend fun markVoucherUsedOnServer(
        ticketId: String,
        code: String,
        relayBaseUrl: String = "http://207.148.65.231:3001"
    ): MikrotikResult<Unit>

    suspend fun fetchHotspotUsersWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String,
        commentFilter: String = "",
        proplist: String = ""
    ): MikrotikResult<List<MikrotikHotspotUser>> =
        MikrotikResult.Error("Hotspot user sync is not implemented.")

    suspend fun generateVouchersBatchWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        codes: List<String>,
        comment: String,
        apiMode: String,
        ticketId: String = "",
        orderId: Long = 0L,
        requestedQty: Int = 0,
        limitUptime: String = "",
        promoTitle: String = "",
        unitPrice: Double = 0.0
    ): MikrotikResult<MikrotikBatchVoucherResult> =
        MikrotikResult.Error("Batch voucher generation is not implemented.")

}

/**
 * Routes MikroTik Test Connection and hotspot voucher creation through the configured
 * backend/API relay (`MIKROTIK_RELAY_BASE_URL` via Secrets/BuildConfig) so RouterOS
 * API (8728) never assumes direct client-to-8728 TCP sockets.
 *
 * When no relay URL is configured:
 * - RouterOS API (8728) returns a clear configuration/relay error (never opens a raw TCP socket).
 * - REST API falls back to direct HTTP/HTTPS calls with explicit timeout, auth, and network/CORS errors.
 */
class OkHttpMikrotikClient(
    
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val relayBaseUrl: String = defaultRelayBaseUrl(),
    private val relayApiKey: String = defaultRelayApiKey()
) : MikrotikClient {
    private fun parseJsonOrError(raw: String, code: Int, endpoint: String): Pair<JSONObject?, String?> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        return JSONObject() to null
    }
    if (trimmed.startsWith("<")) {
        val snippet = trimmed.replace(Regex("\\s+"), " ").take(120)
        return null to "Relay returned HTML instead of JSON on $endpoint (HTTP $code): $snippet"
    }
    return try {
        JSONObject(trimmed) to null
    } catch (e: Exception) {
        null to "Invalid JSON on $endpoint (HTTP $code): ${e.message}"
    }
}

override suspend fun saveRouterSettings(
    barangay: String,
    routerHostPort: String,
    username: String,
    password: String,
    apiMode: String,
    relayBaseUrl: String,
    relayApiKey: String
): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
    try {
        val base = normalizeRelayBaseUrl(relayBaseUrl)
            ?: relayBaseUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return@withContext MikrotikResult.Error("Relay base URL is empty.")
        }
val payload = JSONObject()
    .put("barangay", barangay.trim())
    .put("routerHostPort", routerHostPort.trim())
    .put("username", username.trim())
    .put("password", password)
    .put("apiMode", apiMode.trim())

     
        val reqBuilder = Request.Builder()
            .url("$base/api/router/settings")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Content-Type", "application/json")

        if (relayApiKey.isNotBlank()) {
            reqBuilder.header("x-api-key", relayApiKey.trim())
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/router/settings")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}

            if (!resp.isSuccessful || !json.optBoolean("ok", resp.isSuccessful)) {
                val msg = json.optString("error")
                    .ifBlank { json.optString("message") }
                    .ifBlank { "Relay push failed (HTTP ${resp.code})." }
                return@withContext MikrotikResult.Error(msg)
            }
            MikrotikResult.Success(Unit)
        }
    } catch (e: Exception) {
        MikrotikResult.Error(e.message ?: "Relay router settings push failed.")
    }
}
    override suspend fun uploadProof(
        dataUrl: String,
        relayBaseUrl: String
    ): MikrotikResult<String> = withContext(Dispatchers.IO) {
        try {
            if (!dataUrl.startsWith("data:image/")) return@withContext MikrotikResult.Success("")
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val payload = JSONObject().put("dataUrl", dataUrl)
            val reqBuilder = Request.Builder()
                .url("$base/api/upload-proof")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("Content-Type", "application/json")
            if (relayApiKey.isNotBlank()) reqBuilder.header("x-api-key", relayApiKey.trim())

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/upload-proof")
                if (parseError != null || json == null) {
                    return@withContext MikrotikResult.Error(parseError ?: "Invalid upload response.")
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(json.optString("error", "Upload failed"))
                }
                val relUrl = json.optString("url", "")
                val fullUrl = if (relUrl.startsWith("http")) relUrl else "$base$relUrl"
                MikrotikResult.Success(fullUrl)
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Proof upload failed.")
        }
    }

    override suspend fun createTicketOnServer(
        ticketJson: JSONObject,
        relayBaseUrl: String
    ): MikrotikResult<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val reqBuilder = Request.Builder()
                .url("$base/api/tickets")
                .post(ticketJson.toString().toRequestBody("application/json".toMediaType()))
                .header("Content-Type", "application/json")
            if (relayApiKey.isNotBlank()) reqBuilder.header("x-api-key", relayApiKey.trim())

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/tickets")
                if (parseError != null || json == null) {
                    return@withContext MikrotikResult.Error(parseError ?: "Invalid ticket response.")
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(json.optString("error", "Create ticket failed"))
                }
                MikrotikResult.Success(json.optJSONObject("ticket") ?: ticketJson)
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Create ticket failed.")
        }
    }

    override suspend fun approveTicketOnServer(
        ticketId: String,
        vouchers: List<String>,
        proofUrl: String,
        approvedBy: String,
        relayBaseUrl: String
    ): MikrotikResult<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val arr = org.json.JSONArray()
            vouchers.forEach { arr.put(it) }
            val payload = JSONObject()
                .put("vouchers", arr)
                .put("proofUrl", proofUrl)
                .put("approvedBy", approvedBy)

            val reqBuilder = Request.Builder()
                .url("$base/api/tickets/${java.net.URLEncoder.encode(ticketId, "UTF-8")}/approve")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("Content-Type", "application/json")
            if (relayApiKey.isNotBlank()) reqBuilder.header("x-api-key", relayApiKey.trim())

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/tickets/approve")
                if (parseError != null || json == null) {
                    return@withContext MikrotikResult.Error(parseError ?: "Invalid approve response.")
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(json.optString("error", "Approve failed"))
                }
                MikrotikResult.Success(json.optJSONObject("ticket") ?: JSONObject())
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Approve ticket failed.")
        }
    }

    override suspend fun getTicketsByMobile(
        mobile: String,
        relayBaseUrl: String
    ): MikrotikResult<List<JSONObject>> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val clean = mobile.filter { it.isDigit() }
            val reqBuilder = Request.Builder()
                .url("$base/api/tickets?mobile=${java.net.URLEncoder.encode(clean, "UTF-8")}")
                .get()
            if (relayApiKey.isNotBlank()) reqBuilder.header("x-api-key", relayApiKey.trim())

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/tickets")
                if (parseError != null || json == null) {
                    return@withContext MikrotikResult.Error(parseError ?: "Invalid tickets response.")
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(json.optString("error", "Fetch tickets failed"))
                }
                val arr = json.optJSONArray("tickets") ?: org.json.JSONArray()
                val list = mutableListOf<JSONObject>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(it) }
                }
                MikrotikResult.Success(list)
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Fetch tickets failed.")
        }
    }

    override suspend fun markVoucherUsedOnServer(
        ticketId: String,
        code: String,
        relayBaseUrl: String
    ): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val payload = JSONObject().put("code", code)
            val reqBuilder = Request.Builder()
                .url("$base/api/tickets/${java.net.URLEncoder.encode(ticketId, "UTF-8")}/mark-used")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .header("Content-Type", "application/json")
            if (relayApiKey.isNotBlank()) reqBuilder.header("x-api-key", relayApiKey.trim())

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/tickets/mark-used")
                if (parseError != null || json == null) {
                    return@withContext MikrotikResult.Error(parseError ?: "Invalid mark-used response.")
                }
                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(json.optString("error", "Mark used failed"))
                }
                MikrotikResult.Success(Unit)
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Mark voucher used failed.")
        }
    }

    override suspend fun testConnection(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo> = testConnectionWithMode(
        routerHostPort = routerIp,
        username = username,
        password = password,
        apiMode = BarangayEntity.API_MODE_REST
    )

override suspend fun createHotspotVoucherUser(
    routerIp: String,
    username: String,
    password: String,
    server: String,
    profile: String,
    voucherCode: String,
    comment: String
): MikrotikResult<Unit> = createHotspotVoucherUserWithMode(
    routerHostPort = routerIp,
    username = username,
    password = password,
    server = server,
    profile = profile,
    voucherCode = voucherCode,
    comment = comment,
    apiMode = BarangayEntity.API_MODE_REST,
    limitUptime = "",
    validity = ""
)

    override suspend fun createHotspotVoucherUserWithMode(
    routerHostPort: String,
    username: String,
    password: String,
    server: String,
    profile: String,
    voucherCode: String,
    comment: String,
    apiMode: String,
    limitUptime: String,
    validity: String
): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
    try {
        val cleanLimit = limitUptime.trim()
        val cleanValidity = validity.trim()
        val base = normalizeRelayBaseUrl(relayBaseUrl)
            ?: relayBaseUrl.trim().trimEnd('/')
        if (base.isBlank()) {
            return@withContext MikrotikResult.Error("Relay base URL is empty.")
        }

        val payload = JSONObject()
            .put("routerHostPort", routerHostPort.trim())
            .put("username", username.trim())
            .put("password", password)
            .put("server", server.trim())
            .put("profile", profile.trim())
            .put("voucherCode", voucherCode.trim())
            .put("comment", comment.trim())
            .put("apiMode", apiMode.trim())
        if (cleanLimit.isNotEmpty()) {
            payload.put("limitUptime", cleanLimit)
            payload.put("limit-uptime", cleanLimit)
        }
        if (cleanValidity.isNotEmpty()) {
            payload.put("validity", cleanValidity)
        }

        val reqBuilder = Request.Builder()
            .url("$base/api/hotspot/voucher")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Content-Type", "application/json")

        if (relayApiKey.isNotBlank()) {
            reqBuilder.header("x-api-key", relayApiKey.trim())
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            
            val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/hotspot/voucher")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}
            if (!resp.isSuccessful || (json.has("ok") && !json.optBoolean("ok", true))) {
                val msg = json.optString("error")
                    .ifBlank { json.optString("message") }
                    .ifBlank { "Voucher create failed (HTTP ${resp.code})." }
                return@withContext MikrotikResult.Error(msg)
            }
            MikrotikResult.Success(Unit)
        }
    } catch (e: Exception) {
        MikrotikResult.Error(e.message ?: "Failed to create hotspot voucher user.")
    }
}

    override suspend fun resellerLogin(
        mobile: String,
        password: String,
        relayBaseUrl: String
    ): MikrotikResult<RelayResellerProfile> = withContext(Dispatchers.IO) {
        try {
            val base = (normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/'))
            val bodyJson = JSONObject()
                .put("mobile", mobile.trim())
                .put("password", password)
            val reqBuilder = Request.Builder()
                .url("$base/api/auth/reseller-login")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            if (relayApiKey.isNotBlank()) {
                reqBuilder.header("x-api-key", relayApiKey)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/auth/reseller-login")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}

                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(
                        json.optString("error").ifBlank { "Invalid mobile number or password." }
                    )
                }
                val r = json.optJSONObject("reseller")
                    ?: return@withContext MikrotikResult.Error("Missing reseller profile.")
                val parsedCommission = CommissionHelper.parseCommission(r)?.takeIf { it > 0.0 }
                    ?: CommissionHelper.parseCommission(json)?.takeIf { it > 0.0 }
                    ?: CommissionHelper.parseCommission(r)
                    ?: CommissionHelper.parseCommission(json)
                    ?: 0.0
                val parsedToken = json.optString("token")
                    .ifBlank { json.optString("authToken") }
                    .ifBlank { json.optString("accessToken") }
                    .ifBlank { r.optString("token") }
                    .ifBlank { r.optString("authToken") }
                MikrotikResult.Success(
                    RelayResellerProfile(
                        id = r.optString("id"),
                        name = r.optString("name"),
                        mobile = r.optString("mobile"),
                        barangay = r.optString("barangay", "masaga"),
                        active = r.optBoolean("active", true),
                        commission = parsedCommission,
                        commissionPercent = parsedCommission,
                        authToken = parsedToken
                    )
                )
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Relay login failed.")
        }
    }
    
    override suspend fun registerReseller(
        name: String,
        mobile: String,
        password: String,
        barangay: String,
        code: String,
        relayBaseUrl: String
    ): MikrotikResult<RelayResellerProfile> = withContext(Dispatchers.IO) {
        try {
            val base = normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/')
            val bodyJson = JSONObject()
                .put("name", name.trim())
                .put("mobile", mobile.trim())
                .put("password", password)
                .put("barangay", barangay.trim())
                .put("code", code.trim())

            val reqBuilder = Request.Builder()
                .url("$base/api/auth/register")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            if (relayApiKey.isNotBlank()) {
                reqBuilder.header("x-api-key", relayApiKey)
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/auth/register")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}

                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(
                        json.optString("error").ifBlank { "Registration failed (${resp.code})." }
                    )
                }
                val r = json.optJSONObject("reseller")
                    ?: return@withContext MikrotikResult.Error("Missing reseller profile.")
                val parsedCommission = CommissionHelper.parseCommission(r) ?: 0.0
                val parsedToken = json.optString("token")
                    .ifBlank { json.optString("authToken") }
                    .ifBlank { json.optString("accessToken") }
                    .ifBlank { r.optString("token") }
                    .ifBlank { r.optString("authToken") }
                MikrotikResult.Success(
                    RelayResellerProfile(
                        id = r.optString("id"),
                        name = r.optString("name"),
                        mobile = r.optString("mobile"),
                        barangay = r.optString("barangay", barangay.trim().ifBlank { "masaga" }),
                        active = r.optBoolean("active", true),
                        commission = parsedCommission,
                        commissionPercent = parsedCommission,
                        authToken = parsedToken
                    )
                )
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Relay registration failed.")
        }
    }

    
    override suspend fun syncResellers(
        resellersJsonArray: String,
        relayBaseUrl: String
    ): MikrotikResult<Int> = withContext(Dispatchers.IO) {
        try {
            val base = (normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/'))
            val payload = "{\"resellers\":$resellersJsonArray}"
            val reqBuilder = Request.Builder()
                .url("$base/api/resellers/sync")
                .post(payload.toRequestBody("application/json".toMediaType()))
            if (relayApiKey.isNotBlank()) {
                reqBuilder.header("x-api-key", relayApiKey)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/resellers/sync")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}

                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error(
                        json.optString("error").ifBlank { "Sync failed (${resp.code})." }
                    )
                }
                MikrotikResult.Success(json.optInt("count", 0))
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Relay sync failed.")
        }
    }

    override suspend fun fetchResellers(
        relayBaseUrl: String
    ): MikrotikResult<List<RelayResellerProfile>> = withContext(Dispatchers.IO) {
        try {
            val base = (normalizeRelayBaseUrl(relayBaseUrl) ?: relayBaseUrl.trim().trimEnd('/'))
            val reqBuilder = Request.Builder()
                .url("$base/api/resellers?t=${System.currentTimeMillis()}")
                .header("Cache-Control", "no-store, no-cache")
                .header("Pragma", "no-cache")
                .get()
            if (relayApiKey.isNotBlank()) {
                reqBuilder.header("x-api-key", relayApiKey)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val (json, parseError) = parseJsonOrError(raw, resp.code, "/api/resellers")
if (parseError != null || json == null) {
    return@withContext MikrotikResult.Error(parseError ?: "Invalid relay response.")
}

                if (!resp.isSuccessful || !json.optBoolean("ok", false)) {
                    return@withContext MikrotikResult.Error("Failed to load resellers (${resp.code}).")
                }
                val arr = json.optJSONArray("resellers")
                val list = mutableListOf<RelayResellerProfile>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val r = arr.optJSONObject(i) ?: continue
                        val parsedCommission = CommissionHelper.parseCommission(r) ?: 0.0
                        list.add(
                            RelayResellerProfile(
                                id = r.optString("id"),
                                name = r.optString("name"),
                                mobile = r.optString("mobile"),
                                barangay = r.optString("barangay", "masaga"),
                                active = r.optBoolean("active", true),
                                commission = parsedCommission,
                                commissionPercent = parsedCommission
                            )
                        )
                    }
                }
                MikrotikResult.Success(list)
            }
        } catch (e: Exception) {
            MikrotikResult.Error(e.message ?: "Failed to fetch resellers.")
        }
    }

    override suspend fun testConnectionWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String
    ): MikrotikResult<MikrotikSystemInfo> {
        val trimmedHost = routerHostPort.trim()
        val trimmedUser = username.trim()
        if (trimmedHost.isEmpty()) {
            return MikrotikResult.Error("Enter a valid Remote Host / IP & Port.")
        }
        if (trimmedUser.isEmpty()) {
            return MikrotikResult.Error("RouterOS API username is required.")
        }

        val normalizedRelay = normalizeRelayBaseUrl(relayBaseUrl)
        if (normalizedRelay != null) {
            return testConnectionViaRelay(
                relayUrl = normalizedRelay,
                routerHostPort = trimmedHost,
                username = trimmedUser,
                password = password,
                apiMode = apiMode
            )
        }

        if (relayBaseUrl.isNotBlank()) {
            return MikrotikResult.Error(
                "Invalid backend relay URL configured in MIKROTIK_RELAY_BASE_URL. Use a valid http:// or https:// endpoint."
            )
        }

        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            val hostPort = parseHostAndPort(trimmedHost, DEFAULT_ROUTEROS_API_PORT)
                ?: return MikrotikResult.Error("Invalid Host:Port \"$trimmedHost\".")
            MikrotikResult.Error(
                "Backend API relay not configured for RouterOS API (8728) at ${hostPort.first}:${hostPort.second}. " +
                    "Direct TCP 8728 sockets are disabled. Set MIKROTIK_RELAY_BASE_URL in Secrets to route through your backend relay."
            )
        } else {
            testConnectionRestDirect(trimmedHost, trimmedUser, password)
        }
    }

    
    private suspend fun testConnectionViaRelay(
        relayUrl: String,
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String
    ): MikrotikResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val targetValidationError = validateTargetForMode(routerHostPort, apiMode)
        if (targetValidationError != null) {
            return@withContext MikrotikResult.Error(targetValidationError)
        }

        val parsedHostPort = parseHostAndPort(routerHostPort, DEFAULT_ROUTEROS_API_PORT)

        val payload = JSONObject().apply {
            if (parsedHostPort != null) {
                put("host", parsedHostPort.first)
                put("port", parsedHostPort.second)
            }
            put("hostPort", routerHostPort)
            put("apiMode", apiMode)
            put("username", username)
            put("user", username)
            put("password", password)
        }.toString()

        val request = buildRelayRequest(
            url = "$relayUrl$RELAY_TEST_PATH",
            jsonPayload = payload
        )

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerHostPort,
                            viaRelay = true
                        )
                    )
                }

                val hasExplicitFailure = json != null && (
                    (json.has("ok") && !json.optBoolean("ok", true)) ||
                        (json.has("success") && !json.optBoolean("success", true))
                    )
                if (hasExplicitFailure) {
                    return@use MikrotikResult.Error(
                        formatRelayJsonError(json, routerHostPort)
                    )
                }

                val dataObj = json?.optJSONObject("data")
                    ?: json?.optJSONObject("resource")
                    ?: json
                val boardName = dataObj?.optString("boardName")
                    ?.ifBlank { dataObj.optString("board-name") }
                    ?.ifBlank { dataObj.optString("board") }
                    .orEmpty()
                    .ifBlank { "MikroTik Router" }
                val version = dataObj?.optString("version")
                    .orEmpty()
                    .ifBlank {
                        if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
                            "RouterOS API via relay"
                        } else {
                            "RouterOS REST via relay"
                        }
                    }
                val platform = dataObj?.optString("platform")
                    .orEmpty()
                    .ifBlank { "MikroTik" }

                MikrotikResult.Success(
                    MikrotikSystemInfo(
                        boardName = boardName,
                        version = version,
                        platform = platform
                    )
                )
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerHostPort,
                    viaRelay = true
                )
            )
        }
    }

    private suspend fun createHotspotVoucherUserViaRelay(
        relayUrl: String,
        routerHostPort: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String,
        apiMode: String
    ): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
        val targetValidationError = validateTargetForMode(routerHostPort, apiMode)
        if (targetValidationError != null) {
            return@withContext MikrotikResult.Error(targetValidationError)
        }

        val parsedHostPort = parseHostAndPort(routerHostPort, DEFAULT_ROUTEROS_API_PORT)

        val payload = JSONObject().apply {
            if (parsedHostPort != null) {
                put("host", parsedHostPort.first)
                put("port", parsedHostPort.second)
            }
            put("hostPort", routerHostPort)
            put("apiMode", apiMode)
            put("username", username)
            put("user", username)
            put("password", password)
            put("server", server.ifBlank { "all" })
            put("profile", profile)
            put("code", voucherCode)
            put("voucherPassword", voucherCode)
            put("name", voucherCode)
            put("voucherCode", voucherCode)
            put("comment", comment)
        }.toString()

        val request = buildRelayRequest(
            url = "$relayUrl$RELAY_CREATE_USER_PATH",
            jsonPayload = payload
        )

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerHostPort,
                            viaRelay = true
                        )
                    )
                }
                val hasExplicitFailure = json != null && (
                    (json.has("ok") && !json.optBoolean("ok", true)) ||
                        (json.has("success") && !json.optBoolean("success", true))
                    )
                if (hasExplicitFailure) {
                    return@use MikrotikResult.Error(
                        formatRelayJsonError(json, routerHostPort)
                    )
                }
                MikrotikResult.Success(Unit)
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerHostPort,
                    viaRelay = true
                )
            )
        }
    }

    override suspend fun generateVouchersBatchWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        codes: List<String>,
        comment: String,
        apiMode: String,
        ticketId: String,
        orderId: Long,
        requestedQty: Int,
        limitUptime: String,
        promoTitle: String,
        unitPrice: Double
    ): MikrotikResult<MikrotikBatchVoucherResult> = withContext(Dispatchers.IO) {
        val cleanCodes = codes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanCodes.isEmpty()) {
            return@withContext MikrotikResult.Success(MikrotikBatchVoucherResult())
        }
        val trimmedHost = routerHostPort.trim()
        val trimmedUser = username.trim()
        if (trimmedHost.isEmpty() || trimmedUser.isEmpty()) {
            return@withContext MikrotikResult.Error(
                "Router Host/IP and API Username are required before generating vouchers."
            )
        }

        val relayUrl = normalizeRelayBaseUrl(relayBaseUrl)
            ?: return@withContext MikrotikResult.Error(
                "Invalid or missing MIKROTIK_RELAY_BASE_URL for $RELAY_BATCH_GENERATE_PATH."
            )
        val targetValidationError = validateTargetForMode(trimmedHost, apiMode)
        if (targetValidationError != null) {
            return@withContext MikrotikResult.Error(targetValidationError)
        }

        val parsedHostPort = parseHostAndPort(trimmedHost, DEFAULT_ROUTEROS_API_PORT)
        val codesArr = JSONArray().apply { cleanCodes.forEach { put(it) } }
        val effectiveLimit = limitUptime.trim()
        val payload = JSONObject().apply {
            if (parsedHostPort != null) {
                put("host", parsedHostPort.first)
                put("port", parsedHostPort.second)
            }
            put("hostPort", trimmedHost)
            put("routerHostPort", trimmedHost)
            put("apiMode", apiMode)
            put("username", trimmedUser)
            put("user", trimmedUser)
            put("password", password)
            put("server", server.ifBlank { "all" })
            put("profile", profile)
            put("mikrotikProfile", profile)
            put("comment", comment)
            put("codes", codesArr)
            put("qty", cleanCodes.size)
            put("count", cleanCodes.size)
            put("quantity", cleanCodes.size)
            put("chunkSize", cleanCodes.size)
            put("idempotent", true)
            put("timeoutSec", BATCH_ROUTER_TIMEOUT_SEC)
            if (requestedQty > 0) put("requestedQty", requestedQty)
            if (ticketId.isNotBlank()) put("ticketId", ticketId)
            if (orderId > 0L) put("orderId", orderId)
            if (effectiveLimit.isNotEmpty()) put("limitUptime", effectiveLimit)
            if (promoTitle.isNotBlank()) {
                put("promo", promoTitle)
                put("promoTitle", promoTitle)
            }
            if (unitPrice > 0.0) put("unitPrice", unitPrice)
        }.toString()

        val request = buildRelayRequest(
            url = "$relayUrl$RELAY_BATCH_GENERATE_PATH",
            jsonPayload = payload
        )
        val batchClient = client.newBuilder()
            .connectTimeout(BATCH_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
            .readTimeout(BATCH_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
            .writeTimeout(BATCH_WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
            .callTimeout(BATCH_CALL_TIMEOUT_SEC, TimeUnit.SECONDS)
            .build()

        return@withContext try {
            batchClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val httpCode = response.code
                val (json, parseError) = parseJsonOrError(rawBody, httpCode, RELAY_BATCH_GENERATE_PATH)
                val hasStructuredLists = json != null && (
                    json.has("createdCodes") || json.has("created") || json.has("addedCodes") ||
                        json.has("existingCodes") || json.has("existing") ||
                        json.has("skippedCodes") || json.has("skipped") ||
                        json.has("collidedCodes") || json.has("collided") ||
                        json.has("mismatchedCodes") || json.has("mismatched") ||
                        json.has("failedCodes") || json.has("failed")
                    )

                if (!response.isSuccessful) {
                    // Preserve confirmed partial results on HTTP 502 (or any non-2xx JSON carrying code arrays).
                    if (json != null && hasStructuredLists) {
                        val created = parseStringList(
                            json.optJSONArray("createdCodes")
                                ?: json.optJSONArray("created")
                                ?: json.optJSONArray("addedCodes")
                        )
                        val existing = parseStringList(
                            json.optJSONArray("existingCodes")
                                ?: json.optJSONArray("existing")
                                ?: json.optJSONArray("skippedCodes")
                                ?: json.optJSONArray("skipped")
                        )
                        val collided = parseStringList(
                            json.optJSONArray("collidedCodes") ?: json.optJSONArray("collided")
                        )
                        val mismatched = parseStringList(
                            json.optJSONArray("mismatchedCodes") ?: json.optJSONArray("mismatched")
                        )
                        val failed = parseStringList(
                            json.optJSONArray("failedCodes") ?: json.optJSONArray("failed")
                        )
                        val anyStructuredEntries = created.isNotEmpty() || existing.isNotEmpty() ||
                            collided.isNotEmpty() || mismatched.isNotEmpty() || failed.isNotEmpty()
                        if (anyStructuredEntries) {
                            val totalForComment = if (json.has("totalForComment") && !json.isNull("totalForComment")) {
                                json.optInt("totalForComment", -1).takeIf { it >= 0 }
                            } else null
                            return@use MikrotikResult.Success(
                                MikrotikBatchVoucherResult(
                                    createdCodes = created,
                                    existingCodes = existing,
                                    collidedCodes = collided,
                                    mismatchedCodes = mismatched,
                                    failedCodes = failed,
                                    totalForComment = totalForComment,
                                    persistedToServer = json.optBoolean("persistedToTicket", false),
                                    serverStatus = json.optString("status"),
                                    httpStatusCode = httpCode,
                                    serverErrorMessage = formatHttpError(
                                        code = httpCode,
                                        rawBody = rawBody,
                                        target = trimmedHost,
                                        viaRelay = true
                                    )
                                )
                            )
                        }
                    }
                    val msg = if (httpCode == 404) {
                        "Relay endpoint $RELAY_BATCH_GENERATE_PATH not found (HTTP 404). Update /opt/mikrotik-relay/index.js and restart the relay."
                    } else {
                        formatHttpError(
                            code = httpCode,
                            rawBody = rawBody,
                            target = trimmedHost,
                            viaRelay = true
                        )
                    }
                    return@use MikrotikResult.Error(msg)
                }

                if (parseError != null || json == null) {
                    return@use MikrotikResult.Error(parseError ?: "Invalid batch voucher response.")
                }
                if (json.has("ok") && !json.optBoolean("ok", true) && !hasStructuredLists) {
                    return@use MikrotikResult.Error(formatRelayJsonError(json, trimmedHost))
                }
                val created = parseStringList(
                    json.optJSONArray("createdCodes")
                        ?: json.optJSONArray("created")
                        ?: json.optJSONArray("addedCodes")
                )
                val existing = parseStringList(
                    json.optJSONArray("existingCodes")
                        ?: json.optJSONArray("existing")
                        ?: json.optJSONArray("skippedCodes")
                        ?: json.optJSONArray("skipped")
                )
                val collided = parseStringList(
                    json.optJSONArray("collidedCodes") ?: json.optJSONArray("collided")
                )
                val mismatched = parseStringList(
                    json.optJSONArray("mismatchedCodes") ?: json.optJSONArray("mismatched")
                )
                val failed = parseStringList(
                    json.optJSONArray("failedCodes") ?: json.optJSONArray("failed")
                )
                val allReturned = if (created.isEmpty() && existing.isEmpty() && collided.isEmpty() && mismatched.isEmpty() && failed.isEmpty()) {
                    parseStringList(json.optJSONArray("codes") ?: json.optJSONArray("vouchers")).ifEmpty { cleanCodes }
                } else {
                    created
                }
                val totalForComment = if (json.has("totalForComment") && !json.isNull("totalForComment")) {
                    json.optInt("totalForComment", -1).takeIf { it >= 0 }
                } else null
                MikrotikResult.Success(
                    MikrotikBatchVoucherResult(
                        createdCodes = allReturned,
                        existingCodes = existing,
                        collidedCodes = collided,
                        mismatchedCodes = mismatched,
                        failedCodes = failed,
                        totalForComment = totalForComment,
                        persistedToServer = json.optBoolean("persistedToTicket", false),
                        serverStatus = json.optString("status"),
                        httpStatusCode = httpCode,
                        serverErrorMessage = if (json.has("ok") && !json.optBoolean("ok", true)) {
                            formatRelayJsonError(json, trimmedHost)
                        } else ""
                    )
                )
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = trimmedHost,
                    viaRelay = true
                )
            )
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                val str = when (item) {
                    is JSONObject -> item.optString("code").ifBlank { item.optString("name") }
                    else -> item?.toString().orEmpty()
                }.trim()
                if (str.isNotEmpty()) add(str)
            }
        }.distinct()
    }

    private fun buildRelayRequest(url: String, jsonPayload: String): Request {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("X-Requested-With", "HotspotVoucherApp")
            .apply {
                val key = relayApiKey.trim()
                if (key.isNotEmpty()) {
                    header("Authorization", "Bearer $key")
                }
            }
            .post(jsonPayload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private suspend fun testConnectionRestDirect(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router Host/IP or URL: \"$routerIp\"")

        val request = Request.Builder()
            .url("$baseUrl/rest/system/resource")
            .header("Authorization", Credentials.basic(username, password))
            .header("Accept", "application/json")
            .get()
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerIp,
                            viaRelay = false
                        )
                    )
                }
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                MikrotikResult.Success(
                    MikrotikSystemInfo(
                        boardName = json?.optString("board-name").orEmpty().ifBlank { "MikroTik Router" },
                        version = json?.optString("version").orEmpty().ifBlank { "RouterOS" },
                        platform = json?.optString("platform").orEmpty().ifBlank { "MikroTik" }
                    )
                )
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerIp,
                    viaRelay = false
                )
            )
        }
    }

    private suspend fun createHotspotVoucherUserRestDirect(
        routerIp: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router Host/IP or URL: \"$routerIp\"")

        val payload = JSONObject().apply {
            put("server", server.ifBlank { "all" })
            put("profile", profile)
            put("name", voucherCode)
            put("password", voucherCode)
            put("comment", comment)
        }.toString()

        val request = Request.Builder()
            .url("$baseUrl/rest/ip/hotspot/user")
            .header("Authorization", Credentials.basic(username, password))
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerIp,
                            viaRelay = false
                        )
                    )
                }
                MikrotikResult.Success(Unit)
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerIp,
                    viaRelay = false
                )
            )
        }
    }

    override suspend fun fetchHotspotUsersWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String,
        commentFilter: String,
        proplist: String
    ): MikrotikResult<List<MikrotikHotspotUser>> {
        val trimmedHost = routerHostPort.trim()
        val trimmedUser = username.trim()
        if (trimmedHost.isEmpty()) {
            return MikrotikResult.Error("Enter a valid Remote Host / IP & Port.")
        }
        if (trimmedUser.isEmpty()) {
            return MikrotikResult.Error("RouterOS API username is required.")
        }

        val normalizedRelay = normalizeRelayBaseUrl(relayBaseUrl)
        if (normalizedRelay != null) {
            return fetchHotspotUsersViaRelay(
                relayUrl = normalizedRelay,
                routerHostPort = trimmedHost,
                username = trimmedUser,
                password = password,
                apiMode = apiMode,
                commentFilter = commentFilter,
                proplist = proplist
            )
        }

        if (relayBaseUrl.isNotBlank()) {
            return MikrotikResult.Error(
                "Invalid backend relay URL configured in MIKROTIK_RELAY_BASE_URL."
            )
        }

        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            MikrotikResult.Error(
                "Backend API relay not configured for RouterOS API (8728). Cannot sync /ip/hotspot/user."
            )
        } else {
            fetchHotspotUsersRestDirect(trimmedHost, trimmedUser, password)
        }
    }

    private suspend fun fetchHotspotUsersViaRelay(
        relayUrl: String,
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String,
        commentFilter: String = "",
        proplist: String = ""
    ): MikrotikResult<List<MikrotikHotspotUser>> = withContext(Dispatchers.IO) {
        val targetValidationError = validateTargetForMode(routerHostPort, apiMode)
        if (targetValidationError != null) {
            return@withContext MikrotikResult.Error(targetValidationError)
        }

        val parsedHostPort = parseHostAndPort(routerHostPort, DEFAULT_ROUTEROS_API_PORT)
        val cleanComment = commentFilter.trim()
        val cleanProplist = proplist.trim()
        val payload = JSONObject().apply {
            if (parsedHostPort != null) {
                put("host", parsedHostPort.first)
                put("port", parsedHostPort.second)
            }
            put("hostPort", routerHostPort)
            put("routerHostPort", routerHostPort)
            put("apiMode", apiMode)
            put("username", username)
            put("user", username)
            put("password", password)
            put("timeoutSec", 25)
            if (cleanComment.isNotEmpty()) put("comment", cleanComment)
            if (cleanProplist.isNotEmpty()) put("proplist", cleanProplist)
        }.toString()

        val request = buildRelayRequest(
            url = "$relayUrl$RELAY_LIST_USERS_PATH",
            jsonPayload = payload
        )
        val usersClient = if (cleanComment.isNotEmpty()) {
            client.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
        } else {
            client.newBuilder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .callTimeout(40, TimeUnit.SECONDS)
                .build()
        }

        return@withContext try {
            usersClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerHostPort,
                            viaRelay = true
                        )
                    )
                }
                val (json, parseError) = parseJsonOrError(rawBody, response.code, RELAY_LIST_USERS_PATH)
                if (parseError != null || json == null) {
                    return@use MikrotikResult.Error(parseError ?: "Invalid hotspot users response.")
                }
                if (json.has("ok") && !json.optBoolean("ok", true)) {
                    return@use MikrotikResult.Error(formatRelayJsonError(json, routerHostPort))
                }
                val usersArr = json.optJSONArray("users") ?: json.optJSONArray("data")
                    ?: return@use MikrotikResult.Error("Relay response missing 'users' list for /ip/hotspot/user.")
                MikrotikResult.Success(parseHotspotUsersArray(usersArr))
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerHostPort,
                    viaRelay = true
                )
            )
        }
    }

    private suspend fun fetchHotspotUsersRestDirect(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<List<MikrotikHotspotUser>> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router Host/IP or URL: \"$routerIp\"")

        val request = Request.Builder()
            .url("$baseUrl/rest/ip/hotspot/user")
            .header("Authorization", Credentials.basic(username, password))
            .header("Accept", "application/json")
            .get()
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(
                            code = response.code,
                            rawBody = rawBody,
                            target = routerIp,
                            viaRelay = false
                        )
                    )
                }
                val trimmed = rawBody.trim()
                if (!trimmed.startsWith("[")) {
                    return@use MikrotikResult.Error("Unexpected non-array response from /rest/ip/hotspot/user.")
                }
                val arr = runCatching { JSONArray(trimmed) }.getOrNull()
                    ?: return@use MikrotikResult.Error("Invalid JSON array from /rest/ip/hotspot/user.")
                MikrotikResult.Success(parseHotspotUsersArray(arr))
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                classifyNetworkError(
                    error = e,
                    target = routerIp,
                    viaRelay = false
                )
            )
        }
    }

    private fun parseHotspotUsersArray(arr: JSONArray): List<MikrotikHotspotUser> {
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").ifBlank { obj.optString("code") }.trim()
                if (name.isEmpty()) continue
                val uptimeRaw = obj.optString("uptime").ifBlank { "0s" }.trim()
                val uptimeSec = parseRouterOsDurationToSeconds(uptimeRaw)
                val limitUptime = obj.optString("limit-uptime").ifBlank { obj.optString("limitUptime") }.trim()
                val profile = obj.optString("profile").trim()
                val comment = obj.optString("comment").trim()
                val disabled = obj.optString("disabled").equals("true", ignoreCase = true) ||
                    obj.optBoolean("disabled", false)
                add(
                    MikrotikHotspotUser(
                        name = name,
                        uptime = uptimeRaw,
                        uptimeSeconds = uptimeSec,
                        limitUptime = limitUptime,
                        profile = profile,
                        comment = comment,
                        disabled = disabled
                    )
                )
            }
        }
    }

    private fun validateTargetForMode(hostPort: String, apiMode: String): String? {
        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            if (parseHostAndPort(hostPort, DEFAULT_ROUTEROS_API_PORT) == null) {
                "Invalid Host:Port \"$hostPort\"."
            } else {
                null
            }
        } else {
            if (normalizeBaseUrl(hostPort) == null) {
                "Invalid Router Host/IP or URL: \"$hostPort\""
            } else {
                null
            }
        }
    }

    companion object {
        const val DEFAULT_ROUTEROS_API_PORT = 8728
        const val RELAY_TEST_PATH = "/test-connection"
        const val RELAY_CREATE_USER_PATH = "/generate-voucher"
        const val RELAY_BATCH_GENERATE_PATH = "/api/generate-vouchers-batch"
        const val RELAY_LIST_USERS_PATH = "/api/hotspot/users"
        const val BATCH_ROUTER_TIMEOUT_SEC = 30
        const val BATCH_CONNECT_TIMEOUT_SEC = 15L
        const val BATCH_WRITE_TIMEOUT_SEC = 30L
        const val BATCH_READ_TIMEOUT_SEC = 120L
        const val BATCH_CALL_TIMEOUT_SEC = 135L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun parseRouterOsDurationToSeconds(raw: String?): Long {
            val clean = raw?.trim()?.lowercase()?.replace(" ", "").orEmpty()
            if (clean.isEmpty() || clean == "0" || clean == "0s" || clean == "00:00:00") return 0L
            var total = 0L
            var remaining = clean
            val unitRegex = Regex("""(\d+)([wdhms])""")
            var matchedAny = false
            unitRegex.findAll(remaining).forEach { m ->
                matchedAny = true
                val value = m.groupValues[1].toLongOrNull() ?: 0L
                total += when (m.groupValues[2]) {
                    "w" -> value * 604_800L
                    "d" -> value * 86_400L
                    "h" -> value * 3_600L
                    "m" -> value * 60L
                    "s" -> value
                    else -> 0L
                }
            }
            if (matchedAny) {
                remaining = remaining.replace(unitRegex, "")
            }
            val clockMatch = Regex("""(\d+):(\d{1,2})(?::(\d{1,2}))?""").find(remaining)
            if (clockMatch != null) {
                val h = clockMatch.groupValues[1].toLongOrNull() ?: 0L
                val m = clockMatch.groupValues[2].toLongOrNull() ?: 0L
                val s = clockMatch.groupValues[3].toLongOrNull() ?: 0L
                total += h * 3_600L + m * 60L + s
            }
            return total.coerceAtLeast(0L)
        }

        internal fun resolveRelayBaseUrl(
            primary: String?,
            viteFallback: String?
        ): String {
            val candidates = listOf(primary, viteFallback)
            for (candidate in candidates) {
                val cleaned = candidate.orEmpty().trim().trimEnd('/')
                if (cleaned.isNotEmpty() && !cleaned.startsWith("YOUR_", ignoreCase = true)) {
                    return cleaned
                }
            }
            return ""
        }

        private fun readOptionalBuildConfigString(fieldName: String): String {
            return runCatching {
                val value = BuildConfig::class.java.getField(fieldName).get(null) as? String
                value.orEmpty()
            }.getOrDefault("")
        }

        private fun defaultRelayBaseUrl(): String {
            val primary = runCatching { BuildConfig.MIKROTIK_RELAY_BASE_URL }.getOrDefault("")
                .takeIf { it.isNotBlank() && !it.startsWith("YOUR_", ignoreCase = true) }
                ?: runCatching { System.getenv("MIKROTIK_RELAY_BASE_URL") }.getOrNull().orEmpty()
            val viteFallback = readOptionalBuildConfigString("VITE_MIKROTIK_RELAY_BASE_URL")
                .takeIf { it.isNotBlank() && !it.startsWith("YOUR_", ignoreCase = true) }
                ?: runCatching { System.getenv("VITE_MIKROTIK_RELAY_BASE_URL") }.getOrNull().orEmpty()
            return resolveRelayBaseUrl(primary = primary, viteFallback = viteFallback)
        }

        private fun defaultRelayApiKey(): String {
            val raw = runCatching { BuildConfig.MIKROTIK_RELAY_API_KEY }.getOrDefault("").trim()
                .takeIf { it.isNotBlank() && !it.startsWith("YOUR_", ignoreCase = true) }
                ?: runCatching { System.getenv("MIKROTIK_RELAY_API_KEY") }.getOrNull().orEmpty().trim()
            return if (raw.startsWith("YOUR_", ignoreCase = true)) "" else raw
        }

        fun normalizeRelayBaseUrl(relayUrl: String): String? {
            val trimmed = relayUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val parsed = trimmed.toHttpUrlOrNull() ?: return null
            if (parsed.scheme != "http" && parsed.scheme != "https") return null
            return parsed.toString().trimEnd('/')
        }

        fun parseHostAndPort(
            hostPortInput: String,
            defaultPort: Int = DEFAULT_ROUTEROS_API_PORT
        ): Pair<String, Int>? {
            val cleaned = hostPortInput.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .removePrefix("tcp://")
                .substringBefore("/")
                .trim()
            if (cleaned.isEmpty()) return null

            val lastColon = cleaned.lastIndexOf(':')
            return if (lastColon > 0 && lastColon < cleaned.length - 1) {
                val host = cleaned.substring(0, lastColon).trim()
                val port = cleaned.substring(lastColon + 1).trim().toIntOrNull()
                if (host.isEmpty() || port == null || port !in 1..65535) null else host to port
            } else {
                cleaned to defaultPort
            }
        }

        fun normalizeBaseUrl(routerIp: String): String? {
            val trimmed = routerIp.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                trimmed
            } else {
                "http://$trimmed"
            }
            val parsed = withScheme.toHttpUrlOrNull() ?: return null
            if (parsed.scheme != "http" && parsed.scheme != "https") return null
            return parsed.toString().trimEnd('/')
        }

        private fun formatRelayJsonError(json: JSONObject, target: String): String {
            val errorCode = json.optString("code")
                .ifBlank { json.optString("errorCode") }
                .uppercase()
            val message = json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { json.optString("detail") }
                .trim()
            return when {
                errorCode.contains("TIMEOUT") || message.contains("timed out", ignoreCase = true) ||
                    message.contains("timeout", ignoreCase = true) ->
                    "Connection timeout via relay reaching $target${if (message.isNotBlank()) ": $message" else "."}"
                errorCode.contains("AUTH") || message.contains("cannot log in", ignoreCase = true) ||
                    message.contains("invalid user", ignoreCase = true) ||
                    message.contains("unauthorized", ignoreCase = true) ->
                    "Authentication error for $target${if (message.isNotBlank()) ": $message" else ". Check API username and password."}"
                errorCode.contains("CORS") || errorCode.contains("NETWORK") ||
                    message.contains("cors", ignoreCase = true) ->
                    "Network/CORS error via relay for $target${if (message.isNotBlank()) ": $message" else "."}"
                message.isNotBlank() ->
                    "Relay error for $target: $message"
                else ->
                    "Relay request failed for $target. Verify router settings and tunnel status."
            }
        }

        internal fun classifyNetworkError(
            error: IOException,
            target: String,
            viaRelay: Boolean
        ): String {
            val detail = error.message.orEmpty().trim()
            val scope = if (viaRelay) "backend relay" else "MikroTik REST API"
            return when {
                error is SocketTimeoutException || error is InterruptedIOException ||
                    detail.contains("timeout", ignoreCase = true) ->
                    "Connection timeout reaching $target via $scope. Check tunnel availability, port, and firewall rules."
                detail.contains("cors", ignoreCase = true) ->
                    "Network/CORS error reaching $target via $scope. Ensure your relay allows this client origin and responds to preflight requests."
                error is UnknownHostException ->
                    "Network/DNS error: could not resolve host while reaching $target via $scope."
                error is ConnectException ->
                    "Network error: connection refused reaching $target via $scope. Confirm the relay/router service is running."
                error is SSLException ->
                    "Network/TLS error reaching $target via $scope. Verify HTTPS certificate configuration."
                else ->
                    "Network/CORS error reaching $target via $scope${if (detail.isNotBlank()) " ($detail)" else ""}. Check connectivity or configure MIKROTIK_RELAY_BASE_URL."
            }
        }

        private fun formatHttpError(
            code: Int,
            rawBody: String,
            target: String,
            viaRelay: Boolean
        ): String {
            val json = runCatching { JSONObject(rawBody) }.getOrNull()
            val detail = json?.let {
                it.optString("detail")
                    .ifBlank { it.optString("error") }
                    .ifBlank { it.optString("message") }
            }.orEmpty().trim()

            return when (code) {
                401, 403 -> {
                    val subject = if (viaRelay) "RouterOS credentials or relay API key" else "RouterOS API username and password"
                    "Authentication error (HTTP $code) for $target. Check $subject."
                }
                404 -> {
                    if (viaRelay) {
                        "Relay endpoint not found (HTTP 404). Verify MIKROTIK_RELAY_BASE_URL supports $RELAY_TEST_PATH and $RELAY_CREATE_USER_PATH."
                    } else {
                        "REST API not found at $target (HTTP 404). Ensure RouterOS v7.1+ REST API is enabled."
                    }
                }
                408, 504 -> {
                    "Connection timeout (HTTP $code) reaching $target${if (detail.isNotBlank()) ": $detail" else "."}"
                }
                502, 503 -> {
                    "Network/CORS error (HTTP $code) reaching $target${if (detail.isNotBlank()) ": $detail" else ". Backend relay or router tunnel is unreachable."}"
                }
                else -> buildString {
                    append(if (viaRelay) "Relay returned HTTP $code" else "MikroTik returned HTTP $code")
                    append(" for ")
                    append(target)
                    if (detail.isNotBlank()) {
                        append(": ")
                        append(detail)
                    }
                }
            }
        }
    }
}
