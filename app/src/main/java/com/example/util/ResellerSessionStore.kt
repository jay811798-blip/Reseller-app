package com.example.util

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * Stores the authenticated reseller's remote server ID and optional Bearer auth token
 * without modifying the Room schema or logging credentials.
 */
object ResellerSessionStore {
    private const val PREFS_NAME = "reseller_session_prefs"
    private const val KEY_ACTIVE_MOBILE = "active_mobile"
    private const val KEY_ACTIVE_REMOTE_ID = "active_remote_id"
    private const val KEY_ACTIVE_TOKEN = "active_auth_token"

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var activeMobileKey: String = ""

    @Volatile
    private var activeRemoteResellerId: String = ""

    @Volatile
    private var activeAuthToken: String = ""

    private val remoteIdByMobileKey = ConcurrentHashMap<String, String>()

    fun attachContext(context: Context) {
        val appContext = context.applicationContext
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs = sp
                    val savedMobile = sp.getString(KEY_ACTIVE_MOBILE, "").orEmpty()
                    val savedRemoteId = sp.getString(KEY_ACTIVE_REMOTE_ID, "").orEmpty()
                    val savedToken = sp.getString(KEY_ACTIVE_TOKEN, "").orEmpty()
                    if (activeMobileKey.isBlank() && savedMobile.isNotBlank()) {
                        activeMobileKey = normalizeMobileKey(savedMobile)
                    }
                    if (activeRemoteResellerId.isBlank() && savedRemoteId.isNotBlank()) {
                        activeRemoteResellerId = savedRemoteId
                    }
                    if (activeAuthToken.isBlank() && savedToken.isNotBlank()) {
                        activeAuthToken = savedToken
                    }
                    if (activeMobileKey.isNotBlank() && activeRemoteResellerId.isNotBlank()) {
                        remoteIdByMobileKey[activeMobileKey] = activeRemoteResellerId
                    }
                }
            }
        }
    }

    fun saveSession(
        mobile: String,
        remoteResellerId: String? = null,
        authToken: String? = null
    ) {
        val key = normalizeMobileKey(mobile)
        if (key.isEmpty()) return

        val switchingUser = activeMobileKey.isNotEmpty() && activeMobileKey != key
        activeMobileKey = key

        val cleanRemoteId = remoteResellerId?.trim().orEmpty()
        val cleanToken = authToken?.trim().orEmpty()

        if (cleanRemoteId.isNotEmpty()) {
            activeRemoteResellerId = cleanRemoteId
            remoteIdByMobileKey[key] = cleanRemoteId
        } else if (switchingUser) {
            activeRemoteResellerId = remoteIdByMobileKey[key].orEmpty()
        }

        if (cleanToken.isNotEmpty()) {
            activeAuthToken = cleanToken
        } else if (switchingUser) {
            activeAuthToken = ""
        }

        prefs?.edit()?.apply {
            putString(KEY_ACTIVE_MOBILE, activeMobileKey)
            putString(KEY_ACTIVE_REMOTE_ID, activeRemoteResellerId)
            putString(KEY_ACTIVE_TOKEN, activeAuthToken)
            apply()
        }
    }

    fun recordRemoteResellerId(mobile: String, remoteResellerId: String) {
        val key = normalizeMobileKey(mobile)
        val cleanId = remoteResellerId.trim()
        if (key.isEmpty() || cleanId.isEmpty()) return
        remoteIdByMobileKey[key] = cleanId
        if (activeMobileKey == key) {
            activeRemoteResellerId = cleanId
            prefs?.edit()?.putString(KEY_ACTIVE_REMOTE_ID, cleanId)?.apply()
        }
    }

    fun getRemoteResellerId(mobile: String): String? {
        val key = normalizeMobileKey(mobile)
        if (key.isEmpty()) return null
        val mapped = remoteIdByMobileKey[key]?.takeIf { it.isNotBlank() }
        if (mapped != null) return mapped
        return activeRemoteResellerId.takeIf { activeMobileKey == key && it.isNotBlank() }
    }

    fun getAuthToken(mobile: String): String? {
        val key = normalizeMobileKey(mobile)
        if (key.isEmpty()) return null
        return activeAuthToken.takeIf { activeMobileKey == key && it.isNotBlank() }
    }

    fun clearSession() {
        activeMobileKey = ""
        activeRemoteResellerId = ""
        activeAuthToken = ""
        prefs?.edit()?.clear()?.apply()
    }

    private fun normalizeMobileKey(mobile: String): String {
        val digits = mobile.filter { it.isDigit() }
        return if (digits.length > 10) digits.takeLast(10) else digits
    }
}
