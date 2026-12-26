package com.example.util

import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class ExpiryStatus(val label: String) {
    EXPIRED("Kadaluarsa"),
    CRITICAL_30("< 30 Hari"),
    WARNING_90("< 90 Hari"),
    SAFE("Aman")
}

object Formatters {
    private val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()

    private val rupiahFormatter = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat {
            val symbols = DecimalFormatSymbols(idLocale).apply {
                groupingSeparator = '.'
                decimalSeparator = ','
            }
            return DecimalFormat("#,###", symbols)
        }
    }

    private val dateShortFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM yyyy", idLocale)
    }

    private val dateTimeFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
    }

    private val monthYearFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM yy", idLocale)
    }

    private val monthKeyFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.US)
    }

    fun formatRupiah(amount: Long): String {
        val prefix = if (amount < 0) "-Rp " else "Rp "
        val formatted = rupiahFormatter.get()?.format(kotlin.math.abs(amount)) ?: kotlin.math.abs(amount).toString()
        return prefix + formatted
    }

    fun formatCompactRupiah(amount: Long): String {
        return when {
            amount >= 1_000_000L -> {
                val jt = amount / 1_000_000.0
                if (jt % 1.0 == 0.0) "${jt.toInt()}jt" else String.format(idLocale, "%.1fjt", jt)
            }
            amount >= 1_000L -> "${amount / 1_000L}rb"
            else -> amount.toString()
        }
    }

    fun formatDateShort(millis: Long): String = dateShortFormat.get()?.format(Date(millis)).orEmpty()

    private val isoDateParseFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
        }
    }

    fun formatIsoDateShort(iso: String?): String {
        val clean = iso?.trim().orEmpty()
        if (clean.isEmpty() || clean.equals("null", ignoreCase = true)) return ""
        val parsed = try {
            isoDateParseFormat.get()?.parse(clean)
        } catch (_: Exception) {
            null
        } ?: return clean
        return dateShortFormat.get()?.format(parsed).orEmpty()
    }

    fun formatDateTime(millis: Long): String = dateTimeFormat.get()?.format(Date(millis)).orEmpty()

    fun formatMonthLabel(millis: Long): String = monthYearFormat.get()?.format(Date(millis)).orEmpty()

    fun formatMonthKey(millis: Long): String = monthKeyFormat.get()?.format(Date(millis)).orEmpty()

    fun daysUntilExpiry(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): Long {
        val diff = expiryMillis - nowMillis
        return TimeUnit.MILLISECONDS.toDays(diff)
    }

    fun getExpiryStatus(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): ExpiryStatus {
        val days = daysUntilExpiry(expiryMillis, nowMillis)
        return when {
            days < 0 -> ExpiryStatus.EXPIRED
            days <= 30 -> ExpiryStatus.CRITICAL_30
            days <= 90 -> ExpiryStatus.WARNING_90
            else -> ExpiryStatus.SAFE
        }
    }

    fun parseInputDateToMillis(year: Int, month1Based: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun hashPin(pin: String): String {
        val salted = "ApotekKu_Offline_Salt_2026:$pin"
        val digest = MessageDigest.getInstance("SHA-256").digest(salted.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
