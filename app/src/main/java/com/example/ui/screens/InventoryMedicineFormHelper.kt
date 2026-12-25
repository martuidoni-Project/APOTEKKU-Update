package com.example.ui.screens

import com.example.data.remote.Medicine
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import java.util.Calendar
import java.util.TimeZone

internal data class DuplicateMedicineMatch(
    val medicine: Medicine,
    val reason: String
)

internal enum class ManualPriceBasis(
    val label: String,
    val testTag: String,
    val hint: String,
    val addPpnToStoredPrice: Boolean,
    val cashierIncludeTax11: Boolean
) {
    NETTO(
        label = "Netto (Setelah Diskon)",
        testTag = "manual_price_mode_netto",
        hint = "Modal disimpan netto. Kasir otomatis menghitung +PPN 11% + Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = true
    ),
    INCLUDED_PPN(
        label = "Sudah Ada PPN",
        testTag = "manual_price_mode_ppn_included",
        hint = "Modal sudah termasuk PPN dari PBF (tanpa +PPN lagi). Kasir hanya menambahkan Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = false
    ),
    ADD_PPN_11(
        label = "+ PPN 11%",
        testTag = "manual_price_mode_ppn",
        hint = "Modal gudang ditambah PPN 11%. Kasir hanya menambahkan Laba 10% (tanpa PPN ganda).",
        addPpnToStoredPrice = true,
        cashierIncludeTax11 = false
    )
}

internal object MedicineFormHelper {
    val COMMON_UNITS = listOf("Box", "Strip", "Botol", "Tube", "Vial", "Sachet", "Pcs")
    val RETAIL_UNIT_CHOICES = listOf("Strip", "Lembar", "Tablet", "Kapsul", "Sachet", "Botol", "Ampul", "Pcs")
    val MIN_STOCK_PRESETS = listOf(5, 10, 20, 50)
    val DEFAULT_RACK_PRESETS = listOf("Rak A-01", "Rak A-02", "Rak B-01", "Etalase", "Kulkas")

    fun maxDayOfMonth(year: Int, month1Based: Int): Int {
        val safeMonth = month1Based.coerceIn(1, 12)
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth - 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun parseValidatedExpiryMillis(dayText: String, monthText: String, yearText: String): Long? {
        val d = dayText.trim().toIntOrNull() ?: return null
        val m = monthText.trim().toIntOrNull() ?: return null
        val y = yearText.trim().toIntOrNull() ?: return null
        if (y !in 2024..2040) return null
        if (m !in 1..12) return null
        val maxDay = maxDayOfMonth(y, m)
        if (d !in 1..maxDay) return null
        return Formatters.parseInputDateToMillis(y, m, d)
    }

    fun defaultAutoBatchCode(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val yy = (cal.get(Calendar.YEAR) % 100).toString().padStart(2, '0')
        val mm = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        return "BCH-$yy$mm"
    }

    fun generateInternalBarcode(nowMillis: Long = System.currentTimeMillis()): String {
        return "899${(nowMillis % 1_000_000_000L).toString().padStart(9, '0')}"
    }

    fun localYmdToUtcPickerMillis(year: Int, month1Based: Int, day: Int): Long {
        val safeMonth = month1Based.coerceIn(1, 12)
        val safeDay = day.coerceIn(1, maxDayOfMonth(year, safeMonth))
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth - 1)
            set(Calendar.DAY_OF_MONTH, safeDay)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun utcPickerMillisToYmd(utcMillis: Long): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        return Triple(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun expiryPresetYmd(monthsAhead: Int, nowMillis: Long = System.currentTimeMillis()): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, monthsAhead)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        return Triple(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun findDuplicateMedicine(
        nameInput: String,
        barcodeInput: String,
        catalog: List<Medicine>,
        excludeId: String? = null
    ): DuplicateMedicineMatch? {
        if (catalog.isEmpty()) return null
        val filtered = if (excludeId.isNullOrBlank()) catalog else catalog.filterNot { it.id == excludeId }
        if (filtered.isEmpty()) return null

        val trimmedBarcode = barcodeInput.trim()
        if (trimmedBarcode.length >= 4) {
            val barcodeMatch = filtered.firstOrNull {
                it.barcode.trim().equals(trimmedBarcode, ignoreCase = true)
            }
            if (barcodeMatch != null) {
                return DuplicateMedicineMatch(barcodeMatch, "Barcode sudah terdaftar")
            }
        }

        val trimmedName = nameInput.trim()
        if (trimmedName.length < 3) return null
        val normalizedQuery = trimmedName.lowercase()
        val exactMatch = filtered.firstOrNull {
            it.name.trim().equals(trimmedName, ignoreCase = true)
        }
        if (exactMatch != null) {
            return DuplicateMedicineMatch(exactMatch, "Nama sudah ada di gudang")
        }

        val fuzzyMatch = MedicineMatcher.findBestMatch(trimmedName, "", filtered)
        if (fuzzyMatch != null) {
            return DuplicateMedicineMatch(fuzzyMatch, "Mirip dengan obat terdaftar")
        }

        if (normalizedQuery.length >= 4) {
            val containsMatch = filtered.firstOrNull {
                it.name.trim().lowercase().contains(normalizedQuery)
            }
            if (containsMatch != null) {
                return DuplicateMedicineMatch(containsMatch, "Mirip dengan obat terdaftar")
            }
        }
        return null
    }

    fun missingFieldHints(
        name: String,
        stock: String,
        validatedExpiryMillis: Long?
    ): List<String> {
        val missing = mutableListOf<String>()
        if (name.isBlank()) missing.add("Nama Obat")
        if (stock.toIntOrNull() == null) missing.add("Stok Total")
        if (validatedExpiryMillis == null) missing.add("Tanggal ED valid")
        return missing
    }
}
