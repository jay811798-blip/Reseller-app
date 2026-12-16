package com.example.data.remote

import com.example.data.local.entity.BarangayEntity
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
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
        apiMode: String
    ): MikrotikResult<Unit> = createHotspotVoucherUser(
        routerIp = routerHostPort,
        username = username,
        password = password,
        server = server,
        profile = profile,
        voucherCode = voucherCode,
        comment = comment
    )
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
    ): MikrotikResult<MikrotikSystemInfo> = testConnectionRest(routerIp, username, password)

    override suspend fun createHotspotVoucherUser(
        routerIp: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit> = createHotspotVoucherUserRest(
        routerIp = routerIp,
        username = username,
        password = password,
        server = server,
        profile = profile,
        voucherCode = voucherCode,
        comment = comment
    )

    override suspend fun testConnectionWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        apiMode: String
    ): MikrotikResult<MikrotikSystemInfo> {
        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            testConnectionBinaryApi(routerHostPort, username, password)
        } else {
            testConnectionRest(routerHostPort, username, password)
        }
    }

    override suspend fun createHotspotVoucherUserWithMode(
        routerHostPort: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String,
        apiMode: String
    ): MikrotikResult<Unit> {
        return if (apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) {
            createHotspotVoucherUserBinaryApi(
                routerHostPort = routerHostPort,
                username = username,
                password = password,
                server = server,
                profile = profile,
                voucherCode = voucherCode,
                comment = comment
            )
        } else {
            createHotspotVoucherUserRest(
                routerIp = routerHostPort,
                username = username,
                password = password,
                server = server,
                profile = profile,
                voucherCode = voucherCode,
                comment = comment
            )
        }
    }

    private suspend fun testConnectionRest(
        routerIp: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(routerIp)
            ?: return@withContext MikrotikResult.Error("Invalid Router Host/IP or URL: \"$routerIp\"")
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
                "Could not reach MikroTik REST API at $routerIp (${e.message ?: "unreachable"})."
            )
        }
    }

    private suspend fun createHotspotVoucherUserRest(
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
                "Could not reach MikroTik REST API at $routerIp (${e.message ?: "connection failed"})."
            )
        }
    }

    private suspend fun testConnectionBinaryApi(
        routerHostPort: String,
        username: String,
        password: String
    ): MikrotikResult<MikrotikSystemInfo> = withContext(Dispatchers.IO) {
        val (host, port) = parseHostAndPort(routerHostPort, DEFAULT_ROUTEROS_API_PORT)
            ?: return@withContext MikrotikResult.Error("Invalid Host:Port \"$routerHostPort\".")
        if (username.isBlank()) {
            return@withContext MikrotikResult.Error("RouterOS API username is required.")
        }

        return@withContext try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), SOCKET_TIMEOUT_MS)
                socket.soTimeout = SOCKET_TIMEOUT_MS
                val input = socket.getInputStream()
                val output = socket.getOutputStream()

                loginBinaryApi(input, output, username.trim(), password)
                    ?.let { err -> return@use MikrotikResult.Error(err) }

                writeSentence(output, listOf("/system/resource/print"))
                val sentences = readSentencesUntilDone(input)
                val trap = sentences.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
                if (trap != null) {
                    return@use MikrotikResult.Error(
                        trap.attributes["message"] ?: "RouterOS API error querying system resource."
                    )
                }
                val infoAttrs = sentences.firstOrNull { it.type == "!re" }?.attributes.orEmpty()
                MikrotikResult.Success(
                    MikrotikSystemInfo(
                        boardName = infoAttrs["board-name"].orEmpty().ifBlank { "MikroTik hEX" },
                        version = infoAttrs["version"].orEmpty().ifBlank { "RouterOS API" },
                        platform = infoAttrs["platform"].orEmpty().ifBlank { "MikroTik" }
                    )
                )
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                "Could not reach RouterOS API at $host:$port (${e.message ?: "connection failed"})."
            )
        }
    }

    private suspend fun createHotspotVoucherUserBinaryApi(
        routerHostPort: String,
        username: String,
        password: String,
        server: String,
        profile: String,
        voucherCode: String,
        comment: String
    ): MikrotikResult<Unit> = withContext(Dispatchers.IO) {
        val (host, port) = parseHostAndPort(routerHostPort, DEFAULT_ROUTEROS_API_PORT)
            ?: return@withContext MikrotikResult.Error("Invalid Host:Port \"$routerHostPort\".")
        if (username.isBlank()) {
            return@withContext MikrotikResult.Error("RouterOS API username is required.")
        }

        return@withContext try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), SOCKET_TIMEOUT_MS)
                socket.soTimeout = SOCKET_TIMEOUT_MS
                val input = socket.getInputStream()
                val output = socket.getOutputStream()

                loginBinaryApi(input, output, username.trim(), password)
                    ?.let { err -> return@use MikrotikResult.Error(err) }

                writeSentence(
                    output,
                    listOf(
                        "/ip/hotspot/user/add",
                        "=server=${server.ifBlank { "all" }}",
                        "=profile=$profile",
                        "=name=$voucherCode",
                        "=password=$voucherCode",
                        "=comment=$comment"
                    )
                )
                val sentences = readSentencesUntilDone(input)
                val trap = sentences.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
                if (trap != null) {
                    return@use MikrotikResult.Error(
                        trap.attributes["message"] ?: "Failed to create hotspot user on RouterOS API."
                    )
                }
                MikrotikResult.Success(Unit)
            }
        } catch (e: IOException) {
            MikrotikResult.Error(
                "Could not reach RouterOS API at $host:$port (${e.message ?: "connection failed"})."
            )
        }
    }

    private fun loginBinaryApi(
        input: InputStream,
        output: OutputStream,
        username: String,
        password: String
    ): String? {
        writeSentence(
            output,
            listOf("/login", "=name=$username", "=password=$password")
        )
        val reply = readSentencesUntilDone(input)
        val trap = reply.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
        if (trap != null) {
            return trap.attributes["message"] ?: "RouterOS API authentication failed."
        }
        val done = reply.firstOrNull { it.type == "!done" }
        val challengeHex = done?.attributes?.get("ret")
        if (!challengeHex.isNullOrBlank()) {
            val challengeBytes = hexToBytes(challengeHex)
            val md5 = MessageDigest.getInstance("MD5").apply {
                update(0)
                update(password.toByteArray(Charsets.UTF_8))
                update(challengeBytes)
            }.digest()
            val responseHex = "00" + md5.joinToString("") { "%02x".format(it) }
            writeSentence(
                output,
                listOf("/login", "=name=$username", "=response=$responseHex")
            )
            val challengeReply = readSentencesUntilDone(input)
            val challengeTrap = challengeReply.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
            if (challengeTrap != null) {
                return challengeTrap.attributes["message"] ?: "RouterOS legacy challenge login failed."
            }
        }
        return null
    }

    private data class ApiSentence(
        val type: String,
        val attributes: Map<String, String>
    )

    private fun writeSentence(output: OutputStream, words: List<String>) {
        val buffer = ByteArrayOutputStream()
        for (word in words) {
            val wordBytes = word.toByteArray(Charsets.UTF_8)
            writeWordLength(buffer, wordBytes.size)
            buffer.write(wordBytes)
        }
        buffer.write(0)
        output.write(buffer.toByteArray())
        output.flush()
    }

    private fun readSentencesUntilDone(input: InputStream): List<ApiSentence> {
        val result = mutableListOf<ApiSentence>()
        while (true) {
            val words = readSentenceWords(input) ?: break
            if (words.isEmpty()) continue
            val type = words.first()
            val attrs = mutableMapOf<String, String>()
            for (word in words.drop(1)) {
                if (word.startsWith("=")) {
                    val eqIdx = word.indexOf('=', startIndex = 1)
                    if (eqIdx > 1) {
                        attrs[word.substring(1, eqIdx)] = word.substring(eqIdx + 1)
                    }
                }
            }
            result.add(ApiSentence(type = type, attributes = attrs))
            if (type == "!done" || type == "!fatal") break
        }
        return result
    }

    private fun readSentenceWords(input: InputStream): List<String>? {
        val words = mutableListOf<String>()
        while (true) {
            val len = readWordLength(input)
            if (len == 0) {
                return words
            }
            val data = ByteArray(len)
            var offset = 0
            while (offset < len) {
                val read = input.read(data, offset, len - offset)
                if (read < 0) throw EOFException("Unexpected end of RouterOS API stream")
                offset += read
            }
            words.add(String(data, Charsets.UTF_8))
        }
    }

    private fun writeWordLength(out: ByteArrayOutputStream, len: Int) {
        when {
            len < 0x80 -> out.write(len)
            len < 0x4000 -> {
                val v = len or 0x8000
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            len < 0x200000 -> {
                val v = len or 0xC00000
                out.write((v shr 16) and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            len < 0x10000000 -> {
                val v = len or 0xE0000000.toInt()
                out.write((v shr 24) and 0xFF)
                out.write((v shr 16) and 0xFF)
                out.write((v shr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            else -> {
                out.write(0xF0)
                out.write((len shr 24) and 0xFF)
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
    }

    private fun readWordLength(input: InputStream): Int {
        val b0 = input.read()
        if (b0 < 0) throw EOFException("RouterOS API socket closed")
        return when {
            (b0 and 0x80) == 0 -> b0
            (b0 and 0xC0) == 0x80 -> {
                val b1 = readByte(input)
                ((b0 and 0x3F) shl 8) or b1
            }
            (b0 and 0xE0) == 0xC0 -> {
                val b1 = readByte(input)
                val b2 = readByte(input)
                ((b0 and 0x1F) shl 16) or (b1 shl 8) or b2
            }
            (b0 and 0xF0) == 0xE0 -> {
                val b1 = readByte(input)
                val b2 = readByte(input)
                val b3 = readByte(input)
                ((b0 and 0x0F) shl 24) or (b1 shl 16) or (b2 shl 8) or b3
            }
            else -> {
                val b1 = readByte(input)
                val b2 = readByte(input)
                val b3 = readByte(input)
                val b4 = readByte(input)
                (b1 shl 24) or (b2 shl 16) or (b3 shl 8) or b4
            }
        }
    }

    private fun readByte(input: InputStream): Int {
        val b = input.read()
        if (b < 0) throw EOFException("RouterOS API socket closed")
        return b
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        val out = ByteArray(clean.length / 2)
        var i = 0
        while (i + 1 < clean.length) {
            out[i / 2] = clean.substring(i, i + 2).toInt(16).toByte()
            i += 2
        }
        return out
    }

    companion object {
        const val DEFAULT_ROUTEROS_API_PORT = 8728
        private const val SOCKET_TIMEOUT_MS = 6_000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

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
