package com.example.data.repository
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminEntity
import com.example.data.local.entity.ResellerEntity
import com.example.security.PasswordHasher
import com.example.util.CommissionHelper
import com.example.util.ResellerSessionStore
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AdminSyncStatus(
    val admin: AdminEntity?,
    val isDefaultPasswordActive: Boolean,
    val reachedServer: Boolean
)

sealed interface AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>
    data class Error(val message: String) : AuthResult<Nothing>
}

class AuthRepository(
    private val database: AppDatabase,
    private val relayBaseUrl: String = ""
) 
{
    private val adminDao = database.adminDao()
    private val resellerDao = database.resellerDao()
    private val activationCodeDao = database.activationCodeDao()
    private val barangayDao = database.barangayDao()
    private val relaySync = RelaySyncRepository(database, relayBaseUrl)
    private val seedMutex = Mutex()
    private val secureRandom = SecureRandom()

    val adminFlow: Flow<AdminEntity?> = adminDao.observeAdmin()
    val resellerCountFlow: Flow<Int> = resellerDao.observeResellerCount()
    val activationCodesFlow: Flow<List<ActivationCodeEntity>> = activationCodeDao.observeAllCodes()

    fun observeActivationCodesForBarangay(barangayId: Long): Flow<List<ActivationCodeEntity>> =
        activationCodeDao.observeCodesForBarangay(barangayId)

    suspend fun syncAdminFromServer(): AdminSyncStatus = withContext(Dispatchers.IO) {
        seedMutex.withLock {
            val existing = adminDao.getAdmin()
            val remote = relaySync.fetchRemoteAdmin()
            if (remote.reachedServer) {
                if (remote.hasCustomCredentials) {
                    val syncedMobile = remote.mobile.ifBlank { existing?.mobileNumber.orEmpty() }
                    val syncedHash = if (remote.password.isNotEmpty()) {
                        PasswordHasher.hash(remote.password)
                    } else {
                        existing?.passwordHash.orEmpty()
                    }
                    val syncedAdmin = AdminEntity(
                        id = 1,
                        mobileNumber = syncedMobile,
                        passwordHash = syncedHash,
                        isDefaultPassword = false,
                        updatedAt = remote.updatedAt
                    )
                    adminDao.upsertAdmin(syncedAdmin)
                    return@withLock AdminSyncStatus(
                        admin = syncedAdmin,
                        isDefaultPasswordActive = false,
                        reachedServer = true
                    )
                }

                // Server explicitly reports no custom password configured yet
                val effectiveAdmin = existing ?: AdminEntity(
                    id = 1,
                    mobileNumber = remote.mobile.ifBlank { DEFAULT_ADMIN_NUMBER },
                    passwordHash = PasswordHasher.hash(DEFAULT_ADMIN_PASSWORD),
                    isDefaultPassword = true,
                    updatedAt = System.currentTimeMillis()
                ).also { adminDao.upsertAdmin(it) }

                return@withLock AdminSyncStatus(
                    admin = effectiveAdmin,
                    isDefaultPasswordActive = effectiveAdmin.isDefaultPassword,
                    reachedServer = true
                )
            }

            // Offline / unreachable: never assume default credentials on an empty DB
            AdminSyncStatus(
                admin = existing,
                isDefaultPasswordActive = existing?.isDefaultPassword == true,
                reachedServer = false
            )
        }
    }

    suspend fun ensureDefaultAdminSeeded() {
        syncAdminFromServer()
    }

    suspend fun loginAdmin(mobileNumber: String, password: String): AuthResult<AdminEntity> =
    withContext(Dispatchers.IO) {
        val normalizedNumber = mobileNumber.trim()
        if (normalizedNumber.isEmpty() || password.isEmpty()) {
            return@withContext AuthResult.Error("Please enter both mobile number and password.")
        }

        val rawBaseUrl = relayBaseUrl.trim().trimEnd('/')
        val baseUrl = if (
            rawBaseUrl.isEmpty() ||
            rawBaseUrl.contains("YOUR_MIKROTIK_RELAY_BASE_URL", ignoreCase = true)
        ) {
            "http://207.148.65.231:3001"
        } else {
            rawBaseUrl
        }

        val existing = adminDao.getAdmin()
        val remote = relaySync.fetchRemoteAdmin()

        if (remote.reachedServer && remote.hasCustomCredentials) {
            val syncedMobile = remote.mobile.ifBlank { existing?.mobileNumber.orEmpty() }
            val syncedHash = if (remote.password.isNotEmpty()) {
                PasswordHasher.hash(remote.password)
            } else {
                existing?.passwordHash.orEmpty()
            }
            val syncedAdmin = AdminEntity(
                id = 1,
                mobileNumber = syncedMobile,
                passwordHash = syncedHash,
                isDefaultPassword = false,
                updatedAt = remote.updatedAt
            )
            adminDao.upsertAdmin(syncedAdmin)

            if (remote.mobile.isNotEmpty() && remote.password.isNotEmpty()) {
                val mobileMatches = normalizedNumber == remote.mobile
                val passwordMatches = MessageDigest.isEqual(
                    password.toByteArray(Charsets.UTF_8),
                    remote.password.toByteArray(Charsets.UTF_8)
                )
                return@withContext if (mobileMatches && passwordMatches) {
                    AuthResult.Success(syncedAdmin)
                } else {
                    AuthResult.Error("Invalid admin mobile number or password.")
                }
            }

            // Server reports hasPassword=true without returning plaintext: verify via POST route only
            val remotePostResult = attemptAdminLoginPost(baseUrl, normalizedNumber, password)
            return@withContext when (remotePostResult) {
                is AuthResult.Success -> {
                    val verifiedAdmin = remotePostResult.data.copy(isDefaultPassword = false)
                    adminDao.upsertAdmin(verifiedAdmin)
                    AuthResult.Success(verifiedAdmin)
                }
                is AuthResult.Error -> remotePostResult
                null -> AuthResult.Error("Unable to verify admin credentials with the server. Please try again.")
            }
        }

        // Try server POST auth route first when reachable or when custom creds weren't returned by GET
        val remotePostResult = attemptAdminLoginPost(baseUrl, normalizedNumber, password)
        if (remotePostResult != null) {
            if (remotePostResult is AuthResult.Success) {
                adminDao.upsertAdmin(remotePostResult.data)
            }
            return@withContext remotePostResult
        }

        if (remote.reachedServer && !remote.hasCustomCredentials) {
            val localOrSeeded = existing ?: AdminEntity(
                id = 1,
                mobileNumber = remote.mobile.ifBlank { DEFAULT_ADMIN_NUMBER },
                passwordHash = PasswordHasher.hash(DEFAULT_ADMIN_PASSWORD),
                isDefaultPassword = true,
                updatedAt = System.currentTimeMillis()
            ).also { adminDao.upsertAdmin(it) }

            if (localOrSeeded.mobileNumber != normalizedNumber ||
                !PasswordHasher.verify(password, localOrSeeded.passwordHash)
            ) {
                return@withContext AuthResult.Error("Invalid admin mobile number or password.")
            }
            return@withContext AuthResult.Success(localOrSeeded)
        }

        // Offline fallback only when a local admin account already exists (never seed hardcoded defaults offline)
        val localAdmin = existing
            ?: return@withContext AuthResult.Error(
                "Unable to reach server to verify admin credentials. Check your connection and try again."
            )

        if (localAdmin.passwordHash.isBlank() ||
            localAdmin.mobileNumber != normalizedNumber ||
            !PasswordHasher.verify(password, localAdmin.passwordHash)
        ) {
            return@withContext AuthResult.Error("Invalid admin mobile number or password.")
        }

        AuthResult.Success(localAdmin)
    }

    private fun attemptAdminLoginPost(
        baseUrl: String,
        mobileNumber: String,
        password: String
    ): AuthResult<AdminEntity>? {
        return try {
            val url = URL("$baseUrl/api/auth/admin-login")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }

            val payload = JSONObject()
                .put("mobile", mobileNumber)
                .put("password", password)
                .toString()

            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
            }

            val statusCode = conn.responseCode
            val responseStream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (statusCode in 200..299 && body.isNotBlank()) {
                val json = JSONObject(body)
                if (json.optBoolean("ok", false)) {
                    val syncedAdmin = AdminEntity(
                        id = 1,
                        mobileNumber = mobileNumber,
                        passwordHash = PasswordHasher.hash(password),
                        isDefaultPassword = json.optBoolean("isDefaultPassword", false),
                        updatedAt = System.currentTimeMillis()
                    )
                    AuthResult.Success(syncedAdmin)
                } else {
                    val serverMsg = json.optString("error")
                        .ifBlank { json.optString("message") }
                        .ifBlank { "Invalid admin mobile number or password." }
                    AuthResult.Error(serverMsg)
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

suspend fun updateAdminCredentials(
    newMobileNumber: String,
    newPassword: String
): AuthResult<AdminEntity> = withContext(Dispatchers.IO) {
    val normalizedNumber = newMobileNumber.trim()
    if (!isValidMobileNumber(normalizedNumber)) {
        return@withContext AuthResult.Error("Enter a valid mobile number (7 to 15 digits, e.g., 09171234567).")
    }
    if (newPassword.length < MIN_PASSWORD_LENGTH) {
        return@withContext AuthResult.Error("Password must be at least $MIN_PASSWORD_LENGTH characters.")
    }

    val rawBaseUrl = relayBaseUrl.trim().trimEnd('/')
    val baseUrl = if (
        rawBaseUrl.isEmpty() ||
        rawBaseUrl.contains("YOUR_MIKROTIK_RELAY_BASE_URL", ignoreCase = true)
    ) {
        "http://207.148.65.231:3001"
    } else {
        rawBaseUrl
    }

    val passwordHash = PasswordHasher.hash(newPassword)

    try {
        val url = URL("$baseUrl/api/admin/update-credentials")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }

        val payload = JSONObject()
            .put("mobile", normalizedNumber)
            .put("password", newPassword)
            .put("passwordHash", passwordHash)
            .toString()

        conn.outputStream.use { os ->
            os.write(payload.toByteArray(Charsets.UTF_8))
        }

        val statusCode = conn.responseCode
        val responseStream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (statusCode !in 200..299 || body.isBlank()) {
            return@withContext AuthResult.Error("Relay sync error ($baseUrl): HTTP $statusCode")
        }

        val json = JSONObject(body)
        if (!json.optBoolean("ok", false)) {
            val serverMsg = json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { "Failed to update admin credentials online." }
            return@withContext AuthResult.Error(serverMsg)
        }
    } catch (e: Exception) {
        return@withContext AuthResult.Error("Relay sync error ($baseUrl): ${e.javaClass.simpleName}: ${e.message}")
    }

    val updated = AdminEntity(
        id = 1,
        mobileNumber = normalizedNumber,
        passwordHash = passwordHash,
        isDefaultPassword = false,
        updatedAt = System.currentTimeMillis()
    )
    adminDao.upsertAdmin(updated)
    AuthResult.Success(updated)
}

    

    suspend fun generateActivationCodes(
        count: Int = 1,
        presetCommissionRate: Double = 0.0,
        barangayId: Long? = null,
        originBarangay: String = "",
        createdBy: String = "Admin"
    ): AuthResult<List<ActivationCodeEntity>> = withContext(Dispatchers.IO) {
        if (count !in 1..10) {
            return@withContext AuthResult.Error("Generate between 1 and 10 activation codes at a time.")
        }
        if (presetCommissionRate < 0.0 || presetCommissionRate > 100.0) {
            return@withContext AuthResult.Error("Commission rate must be between 0% and 100%.")
        }

        val resolvedOrigin = if (barangayId != null && originBarangay.isBlank()) {
            barangayDao.getBarangayById(barangayId)?.originLabel.orEmpty()
        } else {
            originBarangay.trim()
        }
        val resolvedCreator = createdBy.trim().ifBlank { "Admin" }

        val now = System.currentTimeMillis()
        val generatedCodes = mutableListOf<ActivationCodeEntity>()
        val usedCandidates = mutableSetOf<String>()

        var attempts = 0
        while (generatedCodes.size < count && attempts < count * 20) {
            attempts++
            val code = buildRandomActivationCode()
            if (usedCandidates.contains(code)) continue
            if (activationCodeDao.findByCode(code) != null) continue
            usedCandidates.add(code)
            generatedCodes.add(
                ActivationCodeEntity(
                    code = code,
                    isUsed = false,
                    presetCommissionRate = presetCommissionRate,
                    barangayId = barangayId,
                    originBarangay = resolvedOrigin,
                    createdBy = resolvedCreator,
                    createdAt = now
                )
            )
        }

        if (generatedCodes.size < count) {
            return@withContext AuthResult.Error("Could not generate unique activation codes. Please try again.")
        }

        return@withContext try {
            activationCodeDao.insertAll(generatedCodes)
            runCatching { relaySync.pushActivationCodesToServer(generatedCodes) }
            AuthResult.Success(generatedCodes)
        } catch (_: SQLiteConstraintException) {
            AuthResult.Error("Failed to save generated activation codes. Please try again.")
        }
    }

    suspend fun registerReseller(
    fullName: String,
    mobileNumber: String,
    password: String,
    activationCode: String
): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
    val trimmedName = fullName.trim()
    val normalizedNumber = mobileNumber.trim()
    val normalizedCode = activationCode.trim().uppercase()

    if (trimmedName.length < 2) {
        return@withContext AuthResult.Error("Please enter your full name.")
    }
    if (!isValidMobileNumber(normalizedNumber)) {
        return@withContext AuthResult.Error("Enter a valid mobile number (7 to 15 digits, e.g., 09171234567).")
    }
    if (password.length < MIN_PASSWORD_LENGTH) {
        return@withContext AuthResult.Error("Password must be at least $MIN_PASSWORD_LENGTH characters.")
    }
    if (normalizedCode.isEmpty()) {
        return@withContext AuthResult.Error(INVALID_ACTIVATION_CODE_MESSAGE)
    }

    // Always pull latest activation codes from VPS before validating/redeeming (supports Clear Data / fresh installs)
    runCatching { relaySync.hydrateActivationCodes() }

    val codeEntity = activationCodeDao.findByCode(normalizedCode)
    if (codeEntity == null || codeEntity.isUsed) {
        return@withContext AuthResult.Error(INVALID_ACTIVATION_CODE_MESSAGE)
    }

    val existing = resellerDao.findByMobileNumber(normalizedNumber)
    if (existing != null) {
        return@withContext AuthResult.Error("This mobile number is already registered.")
    }

    val rawBaseUrl = relayBaseUrl.trim().trimEnd('/')
    val baseUrl = if (
        rawBaseUrl.isEmpty() ||
        rawBaseUrl.contains("YOUR_MIKROTIK_RELAY_BASE_URL", ignoreCase = true)
    ) {
        "http://207.148.65.231:3001"
    } else {
        rawBaseUrl
    }

    val passwordHash = PasswordHasher.hash(password)
    val now = System.currentTimeMillis()
    val commissionRate = codeEntity.presetCommissionRate
    val barangayId = codeEntity.barangayId
    val originBarangay = codeEntity.originBarangay

    try {
        val url = URL("$baseUrl/api/resellers/sync")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }

        val payloadObj = JSONObject()
            .put("fullName", trimmedName)
            .put("mobile", normalizedNumber)
            .put("password", password)
            .put("passwordHash", passwordHash)
            .put("activationCode", normalizedCode)
            .put("barangayId", barangayId ?: JSONObject.NULL)
            .put("barangay", originBarangay)
        if (commissionRate > 0.0) {
            payloadObj.put("commission", commissionRate)
            payloadObj.put("commissionPercent", commissionRate)
            payloadObj.put("commissionRate", commissionRate)
            payloadObj.put("presetCommissionRate", commissionRate)
        }
        val payload = payloadObj.toString()

        conn.outputStream.use { os ->
            os.write(payload.toByteArray(Charsets.UTF_8))
        }

        val statusCode = conn.responseCode
        val responseStream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (statusCode !in 200..299 || body.isBlank()) {
            return@withContext AuthResult.Error("Relay sync error ($baseUrl): HTTP $statusCode")
        }

        val json = JSONObject(body)
        if (!json.optBoolean("ok", false)) {
            val serverMsg = json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { "Failed to sync reseller account online." }
            return@withContext AuthResult.Error(serverMsg)
        }
        val regResellerObj = json.optJSONObject("reseller")
        val regRemoteId = regResellerObj?.optString("id")
            ?.ifBlank { regResellerObj.optString("_id") }
            .orEmpty()
            .ifBlank { json.optString("resellerId") }
            .ifBlank { json.optString("id") }
        val regToken = json.optString("token")
            .ifBlank { json.optString("authToken") }
            .ifBlank { json.optString("accessToken") }
            .ifBlank { regResellerObj?.optString("token").orEmpty() }
            .ifBlank { regResellerObj?.optString("authToken").orEmpty() }
        if (regRemoteId.isNotBlank() || regToken.isNotBlank()) {
            ResellerSessionStore.saveSession(
                mobile = normalizedNumber,
                remoteResellerId = regRemoteId,
                authToken = regToken
            )
        }
    } catch (e: Exception) {
        return@withContext AuthResult.Error("Relay sync error ($baseUrl): ${e.javaClass.simpleName}: ${e.message}")
    }

    val localResult = try {
        database.withTransaction {
            val freshCode = activationCodeDao.findByCode(normalizedCode)
            if (freshCode == null || freshCode.isUsed) {
                return@withTransaction null to AuthResult.Error(INVALID_ACTIVATION_CODE_MESSAGE)
            }

            val freshExisting = resellerDao.findByMobileNumber(normalizedNumber)
            if (freshExisting != null) {
                return@withTransaction null to AuthResult.Error("This mobile number is already registered.")
            }

            val reseller = ResellerEntity(
                fullName = trimmedName,
                mobileNumber = normalizedNumber,
                passwordHash = passwordHash,
                commissionRate = commissionRate,
                barangayId = barangayId,
                originBarangay = originBarangay,
                createdAt = now
            )
            val insertedId = resellerDao.insertReseller(reseller)

            val markedCount = activationCodeDao.markAsUsedIfUnused(
                codeId = freshCode.id,
                resellerId = insertedId,
                resellerName = trimmedName,
                mobileNumber = normalizedNumber,
                usedAt = now
            )
            if (markedCount != 1) {
                throw IllegalStateException("Activation code redemption conflict")
            }

            val redeemedCode = freshCode.copy(
                isUsed = true,
                usedByResellerId = insertedId,
                usedByResellerName = trimmedName,
                usedByMobileNumber = normalizedNumber,
                usedAt = now
            )
            redeemedCode to AuthResult.Success(reseller.copy(id = insertedId))
        }
    } catch (_: SQLiteConstraintException) {
        return@withContext AuthResult.Error("This mobile number is already registered.")
    } catch (_: IllegalStateException) {
        return@withContext AuthResult.Error(INVALID_ACTIVATION_CODE_MESSAGE)
    }

    val redeemedCode = localResult.first
    val authResult = localResult.second
    if (authResult !is AuthResult.Success) {
        return@withContext authResult
    }

    var savedReseller = authResult.data
    // Sync redeemed activation code (including presetCommissionRate) to VPS immediately
    if (redeemedCode != null) {
        runCatching { relaySync.pushActivationCodesToServer(listOf(redeemedCode)) }
    }
    // Persist non-zero preset commission directly via PATCH /api/resellers/{mobile}/commission
    if (commissionRate > 0.0) {
        val patchResult = runCatching {
            relaySync.updateResellerCommissionOnServer(
                mobileNumber = normalizedNumber,
                commission = commissionRate,
                allowExplicitZero = false
            )
        }.getOrNull()
        val confirmedReseller = patchResult?.takeIf { it.ok }?.reseller
        if (confirmedReseller != null) {
            val safeCommission = CommissionHelper.mergeCommission(
                existing = commissionRate,
                incoming = confirmedReseller.commissionRate,
                allowExplicitZero = false
            )
            savedReseller = confirmedReseller.copy(commissionRate = safeCommission)
        }
    }

    return@withContext AuthResult.Success(savedReseller)
}

    

    suspend fun createResellerForBarangay(
        fullName: String,
        mobileNumber: String,
        password: String,
        commissionRate: Double,
        barangayId: Long
    ): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
        val trimmedName = fullName.trim()
        val normalizedNumber = mobileNumber.trim()
        if (trimmedName.length < 2) {
            return@withContext AuthResult.Error("Please enter the reseller's full name.")
        }
        if (!isValidMobileNumber(normalizedNumber)) {
            return@withContext AuthResult.Error("Enter a valid mobile number (7 to 15 digits).")
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            return@withContext AuthResult.Error("Initial password must be at least $MIN_PASSWORD_LENGTH characters.")
        }
        if (commissionRate < 0.0 || commissionRate > 100.0) {
            return@withContext AuthResult.Error("Commission rate must be between 0% and 100%.")
        }

        val barangay = barangayDao.getBarangayById(barangayId)
            ?: return@withContext AuthResult.Error("Selected barangay not found.")

        return@withContext try {
            val existing = resellerDao.findByMobileNumber(normalizedNumber)
            if (existing != null) {
                return@withContext AuthResult.Error("This mobile number is already registered.")
            }
            val reseller = ResellerEntity(
                fullName = trimmedName,
                mobileNumber = normalizedNumber,
                passwordHash = PasswordHasher.hash(password),
                commissionRate = commissionRate,
                barangayId = barangay.id,
                originBarangay = barangay.originLabel,
                createdAt = System.currentTimeMillis()
            )
            val id = resellerDao.insertReseller(reseller)
            val saved = reseller.copy(id = id)
            runCatching { relaySync.pushResellerToServer(saved, includeCommission = true) }
            AuthResult.Success(saved)
        } catch (_: SQLiteConstraintException) {
            AuthResult.Error("This mobile number is already registered.")
        }
    }
suspend fun loginReseller(
    mobileNumber: String,
    password: String
): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
    val normalizedNumber = mobileNumber.trim()
    if (normalizedNumber.isEmpty() || password.isEmpty()) {
        return@withContext AuthResult.Error("Please enter both mobile number and password.")
    }

    val rawBaseUrl = relayBaseUrl.trim().trimEnd('/')
    val baseUrl = if (
        rawBaseUrl.isEmpty() ||
        rawBaseUrl.contains("YOUR_MIKROTIK_RELAY_BASE_URL", ignoreCase = true)
    ) {
        "http://207.148.65.231:3001"
    } else {
        rawBaseUrl
    }

    if (baseUrl.isEmpty()) {
        return@withContext AuthResult.Error("Relay URL is not configured.")
    }

    try {
        val url = URL("$baseUrl/api/auth/reseller-login")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }

        val payload = JSONObject()
            .put("mobile", normalizedNumber)
            .put("password", password)
            .toString()

        conn.outputStream.use { os ->
            os.write(payload.toByteArray(Charsets.UTF_8))
        }

        val statusCode = conn.responseCode
        val responseStream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        val body = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (statusCode !in 200..299 || body.isBlank()) {
            return@withContext AuthResult.Error("Relay error ($baseUrl): HTTP $statusCode")
        }

        val json = JSONObject(body)
        if (!json.optBoolean("ok", false)) {
            val serverMsg = json.optString("error")
                .ifBlank { json.optString("message") }
                .ifBlank { "Invalid mobile number or password." }
            return@withContext AuthResult.Error(serverMsg)
        }

        val resellerJson = json.optJSONObject("reseller")
        val fullName = resellerJson?.optString("name")
            ?.takeIf { it.isNotBlank() }
            ?: resellerJson?.optString("fullName")
                ?.takeIf { it.isNotBlank() }
            ?: normalizedNumber

        val parsedCommission = CommissionHelper.parseCommission(resellerJson)?.takeIf { it > 0.0 }
            ?: CommissionHelper.parseCommission(json)?.takeIf { it > 0.0 }
            ?: CommissionHelper.parseCommission(resellerJson)
            ?: CommissionHelper.parseCommission(json)
        val serverCommission = if (parsedCommission == null || parsedCommission <= 0.0) {
            runCatching { relaySync.fetchResellerCommissionFromServer(normalizedNumber) }.getOrNull()
                ?.takeIf { it > 0.0 }
                ?: parsedCommission
        } else {
            parsedCommission
        }
        val originBarangay = resellerJson?.optString("barangay")
            ?.ifBlank { resellerJson.optString("originBarangay") }
            .orEmpty()
        val matchedBarangay = if (originBarangay.isNotBlank()) barangayDao.findByName(originBarangay) else null
        val passwordHash = PasswordHasher.hash(password)

        val existing = resellerDao.findByMobileNumber(normalizedNumber)
        val savedReseller = if (existing != null) {
            val updated = existing.copy(
                fullName = fullName,
                passwordHash = passwordHash,
                commissionRate = CommissionHelper.mergeCommission(
                    existing = existing.commissionRate,
                    incoming = serverCommission,
                    allowExplicitZero = false
                ),
                barangayId = matchedBarangay?.id ?: existing.barangayId,
                originBarangay = matchedBarangay?.originLabel ?: originBarangay.ifBlank { existing.originBarangay }
            )
            resellerDao.updateReseller(updated)
            updated
        } else {
            val created = ResellerEntity(
                fullName = fullName,
                mobileNumber = normalizedNumber,
                passwordHash = passwordHash,
                commissionRate = CommissionHelper.mergeCommission(
                    existing = null,
                    incoming = serverCommission,
                    allowExplicitZero = false
                ),
                barangayId = matchedBarangay?.id,
                originBarangay = matchedBarangay?.originLabel ?: originBarangay,
                createdAt = System.currentTimeMillis()
            )
            val newId = resellerDao.insertReseller(created)
            created.copy(id = newId)
        }

        val remoteResellerId = resellerJson?.optString("id")
            ?.ifBlank { resellerJson.optString("_id") }
            .orEmpty()
            .ifBlank { json.optString("resellerId") }
            .ifBlank { json.optString("id") }
        val authToken = json.optString("token")
            .ifBlank { json.optString("authToken") }
            .ifBlank { json.optString("accessToken") }
            .ifBlank { resellerJson?.optString("token").orEmpty() }
            .ifBlank { resellerJson?.optString("authToken").orEmpty() }
        ResellerSessionStore.saveSession(
            mobile = normalizedNumber,
            remoteResellerId = remoteResellerId,
            authToken = authToken
        )

        AuthResult.Success(savedReseller)
    } catch (e: Exception) {
        AuthResult.Error("Relay error ($baseUrl): ${e.javaClass.simpleName}: ${e.message}")
    }
}




    suspend fun updateResellerInfo(
        resellerId: Long,
        fullName: String,
        mobileNumber: String
    ): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
        val trimmedName = fullName.trim()
        val normalizedNumber = mobileNumber.trim()

        if (trimmedName.length < 2) {
            return@withContext AuthResult.Error("Please enter your full name.")
        }
        if (!isValidMobileNumber(normalizedNumber)) {
            return@withContext AuthResult.Error("Enter a valid mobile number (7 to 15 digits, e.g., 09171234567).")
        }

        val current = resellerDao.getById(resellerId)
            ?: return@withContext AuthResult.Error("Reseller account not found.")

        val conflict = resellerDao.findByMobileNumber(normalizedNumber)
        if (conflict != null && conflict.id != resellerId) {
            return@withContext AuthResult.Error("This mobile number is already registered to another account.")
        }

        return@withContext try {
            resellerDao.updateResellerInfo(
                resellerId = resellerId,
                fullName = trimmedName,
                mobileNumber = normalizedNumber
            )
            val updated = resellerDao.getById(resellerId) ?: current.copy(
                fullName = trimmedName,
                mobileNumber = normalizedNumber
            )
            runCatching { relaySync.pushResellerToServer(updated) }
            AuthResult.Success(updated)
        } catch (_: SQLiteConstraintException) {
            AuthResult.Error("This mobile number is already registered to another account.")
        }
    }

    suspend fun updateResellerPassword(
        resellerId: Long,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): AuthResult<ResellerEntity> = withContext(Dispatchers.IO) {
        if (currentPassword.isEmpty()) {
            return@withContext AuthResult.Error("Please enter your current password.")
        }
        if (newPassword.length < MIN_PASSWORD_LENGTH) {
            return@withContext AuthResult.Error("New password must be at least $MIN_PASSWORD_LENGTH characters.")
        }
        if (newPassword != confirmPassword) {
            return@withContext AuthResult.Error("New passwords do not match.")
        }

        val reseller = resellerDao.getById(resellerId)
            ?: return@withContext AuthResult.Error("Reseller account not found.")

        if (!PasswordHasher.verify(currentPassword, reseller.passwordHash)) {
            return@withContext AuthResult.Error("Current password is incorrect.")
        }

        val newHash = PasswordHasher.hash(newPassword)
        resellerDao.updatePasswordHash(resellerId, newHash)
        AuthResult.Success(reseller.copy(passwordHash = newHash))
    }

    fun observeReseller(resellerId: Long): Flow<ResellerEntity?> = resellerDao.observeById(resellerId)

    private fun buildRandomActivationCode(): String {
        val suffix = buildString(CODE_SUFFIX_LENGTH) {
            repeat(CODE_SUFFIX_LENGTH) {
                append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
            }
        }
        return "$CODE_PREFIX$suffix"
    }

    companion object {
        const val DEFAULT_ADMIN_NUMBER = "09000000000"
        const val DEFAULT_ADMIN_PASSWORD = "admin1234"
        const val MIN_PASSWORD_LENGTH = 4
        const val INVALID_ACTIVATION_CODE_MESSAGE =
            "Invalid or already used Activation Code. Please contact Admin."
        private const val CODE_PREFIX = "RES-"
        private const val CODE_SUFFIX_LENGTH = 4
        private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        fun isValidMobileNumber(number: String): Boolean {
            return number.length in 7..15 && number.all { it.isDigit() }
        }
    }
}
