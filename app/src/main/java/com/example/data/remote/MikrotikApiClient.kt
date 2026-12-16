package com.example.data.remote

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

interface MikrotikClient {
    suspend fun testConnection(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo>

    suspend fun createHotspotVoucherUser(
        routerIp: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit>
}

class OkHttpMikrotikClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) : MikrotikClient {

    override suspend fun testConnection(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router IP or URL: \"$routerIp\"")
        if (username.isBlank()) {
            return@withContext MikrotikResult.Error("RouterOS API username is required.")
        }

        val request = Request.Builder()
            .url("$baseUrl/rest/system/resource")
            .header("Authorization", Credentials.basic(username.trim(), password))
            .header("Accept", "application/json")
            .get()
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(response.code, rawBody, routerIp)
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
                "Could not reach MikroTik at $routerIp (${e.message ?: "unreachable"}). Ensure phone is connected to the router LAN/Wi-Fi."
            )
        }
    }

    override suspend fun createHotspotVoucherUser(
        routerIp: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router IP or URL: \"$routerIp\"")
        if (username.isBlank()) {
            return@withContext MikrotikResult.Error("RouterOS API username is required.")
        }

        val payload = JSONObject().apply {
            put("server", server.ifBlank { "all" })
            put("profile", profile)
            put("name", voucherCode)
            put("password", voucherCode)
            put("comment", comment)
        }.toString()

        val request = Request.Builder()
            .url("$baseUrl/rest/ip/hotspot/user")
            .header("Authorization", Credentials.basic(username.trim(), password))
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@use MikrotikResult.Error(
                        formatHttpError(response.code, rawBody, routerIp)
                    )
                }
                MikrotikResult.Success(Unit)
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                "Could not reach MikroTik at $routerIp (${e.message ?: "connection failed"}). Ensure phone is on the router's LAN/Wi-Fi."
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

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
            return withScheme.toHttpUrlOrNull()?.toString()?.trimEnd('/')
        }

        private fun formatHttpError(code: Int, rawBody: String, routerIp: String): String {
            val detail = runCatching {
                val obj = JSONObject(rawBody)
                obj.optString("detail").ifBlank { obj.optString("message") }
            }.getOrNull().orEmpty()

            return when (code) {
                401, 403 -> "Authentication failed (HTTP $code). Check RouterOS API username and password."
                404 -> "REST API not found at $routerIp (HTTP 404). Ensure RouterOS v7.1+ REST API is enabled."
                else -> buildString {
                    append("MikroTik returned HTTP $code")
                    if (detail.isNotBlank()) {
                        append(": ")
                        append(detail)
                    }
                }
            }
        }
    }
}
