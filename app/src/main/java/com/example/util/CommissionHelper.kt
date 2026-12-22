package com.example.util

import java.util.Locale
import org.json.JSONObject

object CommissionHelper {
    private val COMMISSION_KEYS = listOf(
        "commissionPercent",
        "discountPercent",
        "commission_rate",
        "discount",
        "commission",
        "commissionRate"
    )

    /**
     * Parses a raw JSON value (number or string like "10" / "10%") into a finite percentage (0..100).
     * Treats null, JSONObject.NULL, undefined/empty strings, and NaN as unset (returns null, NOT 0).
     */
    fun parseCommissionValue(raw: Any?): Double? {
        if (raw == null || raw === JSONObject.NULL) return null
        val parsed = when (raw) {
            is Number -> raw.toDouble()
            is String -> {
                val cleaned = raw.trim()
                    .removeSuffix("%")
                    .trim()
                    .replace(",", "")
                if (cleaned.isEmpty() ||
                    cleaned.equals("null", ignoreCase = true) ||
                    cleaned.equals("undefined", ignoreCase = true) ||
                    cleaned.equals("nan", ignoreCase = true)
                ) {
                    return null
                }
                cleaned.toDoubleOrNull() ?: return null
            }
            else -> return null
        }
        return if (parsed.isFinite()) parsed.coerceIn(0.0, 100.0) else null
    }

    /**
     * Extracts normalized commission percent from a JSONObject across supported field names:
     * commissionPercent, discountPercent, commission_rate, discount, commission, commissionRate.
     * Prefers the first valid non-zero value; returns 0.0 only if present fields are explicitly 0;
     * returns null if all fields are missing, null, empty, or NaN.
     */
    fun parseCommission(obj: JSONObject?): Double? {
        if (obj == null) return null
        var seenZero = false
        for (key in COMMISSION_KEYS) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = parseCommissionValue(obj.opt(key)) ?: continue
            if (value > 0.0) return value
            seenZero = true
        }
        return if (seenZero) 0.0 else null
    }

    /**
     * Safely merges an incoming commission with an existing commission value.
     * Never overwrites a valid non-zero commission with null/unset or 0 during sync/restore.
     * Pass allowExplicitZero = true only for explicit admin save responses.
     */
    fun mergeCommission(
        existing: Double?,
        incoming: Double?,
        allowExplicitZero: Boolean = false
    ): Double {
        val safeExisting = existing?.takeIf { it.isFinite() && it >= 0.0 }?.coerceIn(0.0, 100.0) ?: 0.0
        if (incoming == null || !incoming.isFinite()) return safeExisting
        val safeIncoming = incoming.coerceIn(0.0, 100.0)
        return when {
            safeIncoming > 0.0 -> safeIncoming
            allowExplicitZero -> safeIncoming
            safeExisting > 0.0 -> safeExisting
            else -> safeIncoming
        }
    }

    fun formatPercent(value: Double): String {
        val safe = if (value.isFinite()) value.coerceIn(0.0, 100.0) else 0.0
        return if (safe % 1.0 == 0.0) {
            safe.toInt().toString()
        } else {
            "%.2f".format(Locale.US, safe).trimEnd('0').trimEnd('.').ifEmpty { "0" }
        }
    }
}
