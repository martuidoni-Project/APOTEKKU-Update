package com.example.util

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DailyAlertSnapshot(
    val autoNotifyEnabled: Boolean = true,
    val lowStockCount: Int = 0,
    val outOfStockCount: Int = 0,
    val lowStockSamples: List<String> = emptyList(),
    val expiredCount: Int = 0,
    val criticalExpiryCount: Int = 0,
    val expirySamples: List<String> = emptyList(),
    val overdueInvoiceCount: Int = 0,
    val dueSoonInvoiceCount: Int = 0,
    val invoiceDueSamples: List<String> = emptyList(),
    val updatedAtMillis: Long = 0L
) {
    val hasAnyAlert: Boolean
        get() = lowStockCount > 0 || expiredCount > 0 || criticalExpiryCount > 0 ||
            overdueInvoiceCount > 0 || dueSoonInvoiceCount > 0
}

/**
 * Lightweight local snapshot so daily background reminders run with zero
 * background Firestore reads and still work while offline.
 */
object DailyAlertSnapshotStore {
    private const val PREFS_NAME = "apotekku_daily_alert_snapshot"
    private const val KEY_JSON = "snapshot_json"
    private const val KEY_LAST_FIRED_DAY = "last_fired_day_key"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun save(context: Context, snapshot: DailyAlertSnapshot) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        runCatching {
            prefs.edit().putString(KEY_JSON, json.encodeToString(snapshot)).apply()
        }
    }

    fun load(context: Context): DailyAlertSnapshot? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_JSON, null) ?: return null
        return runCatching { json.decodeFromString<DailyAlertSnapshot>(raw) }.getOrNull()
    }

    fun updateAutoNotifyEnabled(context: Context, enabled: Boolean) {
        val existing = load(context) ?: DailyAlertSnapshot(autoNotifyEnabled = enabled)
        save(context, existing.copy(autoNotifyEnabled = enabled))
    }

    fun hasFiredToday(context: Context, dayKey: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_FIRED_DAY, null) == dayKey
    }

    fun markFiredToday(context: Context, dayKey: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LAST_FIRED_DAY, dayKey).apply()
    }

    fun clear(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_JSON).apply()
    }
}
