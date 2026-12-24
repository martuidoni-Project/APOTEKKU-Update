package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlin.math.abs
import kotlin.math.roundToLong

data class PbfItemAliasHint(
    val supplierName: String,
    val invoiceItemName: String,
    val medicineId: String,
    val medicineName: String
)

data class InvoiceCrossCheckReport(
    val statedGrandTotal: Long?,
    val statedTaxAmount: Long?,
    val computedItemsSubtotal: Long,
    val computedEstimatedGrandTotal: Long,
    val ppnApplied: Boolean,
    val discrepancyAmount: Long,
    val hasSignificantDiscrepancy: Boolean,
    val summaryLabel: String
)

data class CleanedInvoiceItemName(
    val cleanName: String,
    val detectedUnit: String? = null,
    val detectedPackCount: Int? = null,
    val detectedPackUnit: String? = null
)

enum class InvoiceBuyPriceStrategy(val label: String, val shortHint: String) {
    HIGHEST(
        label = "Tertinggi",
        shortHint = "Anti-rugi: pakai harga modal lebih tinggi agar diskon promo PBF tidak menurunkan harga jual kasir."
    ),
    WEIGHTED_AVERAGE(
        label = "Rata-rata",
        shortHint = "Hitung rata-rata tertimbang dari stok lama dan stok masuk faktur baru."
    ),
    LATEST(
        label = "Terakhir",
        shortHint = "Selalu perbarui harga modal mengikuti harga netto faktur terbaru."
    )
}

data class BuyPriceComparison(
    val existingPrice: Long,
    val incomingPrice: Long,
    val resolvedPrice: Long,
    val deltaAmount: Long,
    val deltaPercent: Double,
    val isLowerThanExisting: Boolean,
    val isSignificantRise: Boolean,
    val hasDifference: Boolean
)

object InvoiceIntelligenceHelper {

    private val LEADING_PACK_PREFIX_REGEX = Regex(
        """^\s*[\(\[]?\s*(box|bx|dus|dos|botol|btl|bot|fls|flask|strip|str|tube|tub|sachet|sach|ampul|amp|vial|pack|pak|pot|kaleng|klg|karton|ctn)\s*[\)\]]?(?:\s*[-/:]\s*|\s+)""",
        RegexOption.IGNORE_CASE
    )
    private val PAREN_PACK_REGEX = Regex(
        """\s*[\(\[]\s*(?:(?:box|bx|dus|dos|botol|btl|bot|fls|flask|strip|str|blister|tube|tub|sachet|sach|ampul|amp|vial|pcs|pack|pak|pot|kaleng|klg|pouch|karton|ctn|zak)(?:[\s/\-:@]+(?:(?:isi|@)[\s:]*\d+|\d+\s*[xX×]\s*\d+|\d+(?!\s*(?:mg|ml|mcg|gr|g|iu|%)\b))[^)\]]*)?|isi\s*\d+[^)\]]*|@\s*\d+[^)\]]*|\d+\s*[xX×]\s*\d+[^)\]]*|\d+\s*'s)\s*[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val PACK_WITH_MULT_REGEX = Regex(
        """(?:^|[\s,/\-:(])(?:(?:box|bx|dus|dos|botol|btl|bot|strip|str|pack|pak|kaleng|klg|ctn|karton)[\s,/\-:@]*)?(\d+)\s*[xX×]\s*(\d+)\s*('?s|tab|tablet|tbl|kap|kapl|kaplet|kaps|kapsul|cap|caps|str|strip|btl|botol|sach|sachet|pcs|amp|ampul|vial|tube|blister)?(?=$|[\s,/\-:)])""",
        RegexOption.IGNORE_CASE
    )
    private val PACK_WITH_COUNT_REGEX = Regex(
        """(?:^|[\s,/\-:(])(?:(?:box|bx|dus|dos|botol|btl|bot|fls|pack|pak|isi)[\s,/\-:@]*|@\s*)(\d+)\s*('?s|tab|tablet|tbl|kap|kapl|kaplet|kaps|kapsul|cap|caps|str|strip|btl|botol|fls|sach|sachet|pcs|amp|ampul|vial|tube|blister)?(?=$|[\s,/\-:)])""",
        RegexOption.IGNORE_CASE
    )
    private val STANDALONE_PACK_TOKEN_REGEX = Regex(
        """(?:^|[\s,/\-:]+)(box|bx|dus|dos|kotak|botol|btl|btol|bot|fls|flakon|flask|strip|str|stp|blister|tube|tub|sachet|sach|ampul|amp|vial|pcs|pack|pak|pot|kaleng|klg|can|pouch|karton|carton|ctn|zak)(?=$|[\s,/\-:]+)""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_ISOLATED_PUNCT_REGEX = Regex("""[\s,/\-:;@]+$""")
    private val LEADING_ISOLATED_PUNCT_REGEX = Regex("""^[\s,/\-:;@]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val PACK_TOKEN_EXTRACT_REGEX = Regex(
        """\b(box|bx|dus|dos|kotak|botol|btl|btol|bot|fls|flakon|flask|strip|str|stp|blister|tube|tub|sachet|sach|ampul|amp|vial|pcs|pack|pak|pot|kaleng|klg|can|pouch|karton|carton|ctn|zak)\b""",
        RegexOption.IGNORE_CASE
    )
    private val EXPLICIT_DOSE_SUFFIX_REGEX = Regex("""^(mg|ml|mcg|gr|g|iu|%)$""", RegexOption.IGNORE_CASE)

    fun normalizeInvoiceUnit(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase()?.trimEnd('.', ',', ')')?.trimStart('(').orEmpty()
        if (cleaned.isEmpty() || cleaned == "null") return null
        return when (cleaned) {
            "box", "bx", "dus", "dos", "kotak", "karton", "carton", "ctn" -> "Box"
            "botol", "btl", "btol", "bot", "fls", "fl", "flakon", "flask" -> "Botol"
            "strip", "str", "stp" -> "Strip"
            "blister" -> "Blister"
            "tube", "tub" -> "Tube"
            "sachet", "sach" -> "Sachet"
            "ampul", "amp" -> "Ampul"
            "vial", "vl" -> "Vial"
            "pcs", "pc" -> "Pcs"
            "pack", "pak" -> "Pack"
            "pot" -> "Pot"
            "kaleng", "klg", "can" -> "Kaleng"
            "pouch" -> "Pouch"
            "zak" -> "Zak"
            "tab", "tbl", "tablet" -> "Tablet"
            "kap", "kapl", "kaplet" -> "Kaplet"
            "kaps", "kapsul", "cap", "caps" -> "Kapsul"
            else -> raw?.trim()?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        }
    }

    /**
     * Strips packaging labels (such as "Box", "Botol", "Btl", "Dus", "Tube", "@10 STR", "BOX/100")
     * that PBF distributors like PT Pangestu Farmindo Muliatama often embed directly inside the
     * medicine name column, while preserving brand names, dosages (mg/ml/gr/%), and dosage forms.
     */
    fun cleanInvoiceItemNameAndPackaging(raw: String): CleanedInvoiceItemName {
        val original = raw.trim().replace(MULTI_SPACE_REGEX, " ")
        if (original.isEmpty()) return CleanedInvoiceItemName(cleanName = "")

        var working = original
        var detectedUnit: String? = null
        var detectedPackCount: Int? = null
        var detectedPackUnit: String? = null

        // First capture outer packaging word if present anywhere in raw name (before stripping)
        PACK_TOKEN_EXTRACT_REGEX.find(working)?.let { match ->
            detectedUnit = normalizeInvoiceUnit(match.groupValues[1])
        }

        // Remove parenthetical packaging expressions e.g. "(BOX)", "[BOTOL]", "(BOX @10 STR)"
        PAREN_PACK_REGEX.findAll(working).forEach { m ->
            val inner = m.value
            if (detectedUnit == null) {
                PACK_TOKEN_EXTRACT_REGEX.find(inner)?.let { u ->
                    detectedUnit = normalizeInvoiceUnit(u.groupValues[1])
                }
            }
            extractPackSpecFromFragment(inner)?.let { (count, unit) ->
                if (detectedPackCount == null) detectedPackCount = count
                if (detectedPackUnit == null && unit != null) detectedPackUnit = unit
            }
        }
        working = PAREN_PACK_REGEX.replace(working, " ")

        // Remove explicit "BOX 10x10 TAB" or "10x10'S" packaging specs (but never touch "100ml" or "500mg")
        val multMatch = PACK_WITH_MULT_REGEX.find(working)
        if (multMatch != null) {
            val a = multMatch.groupValues[1].toIntOrNull()
            val b = multMatch.groupValues[2].toIntOrNull()
            val unitToken = multMatch.groupValues[3]
            if (a != null && b != null && a in 1..1000 && b in 1..1000) {
                if (detectedPackCount == null) detectedPackCount = a * b
                if (detectedPackUnit == null && unitToken.isNotBlank() && !unitToken.endsWith("s", ignoreCase = true)) {
                    detectedPackUnit = normalizeInvoiceUnit(unitToken)
                }
                working = working.removeRange(multMatch.range).trim()
            }
        }

        // Remove explicit "@10 STR", "BOX 100 TAB", "ISI 10", "BOX/100", "BOX 10'S"
        var safetyLoop = 0
        while (safetyLoop < 3) {
            safetyLoop++
            val countMatch = PACK_WITH_COUNT_REGEX.find(working) ?: break
            val matchedText = countMatch.value
            val countNum = countMatch.groupValues[1].toIntOrNull()
            val rawInnerUnit = countMatch.groupValues[2].trim()
            val hasExplicitPackCue = matchedText.contains("@") ||
                matchedText.contains("'s", ignoreCase = true) ||
                matchedText.contains("isi", ignoreCase = true) ||
                PACK_TOKEN_EXTRACT_REGEX.containsMatchIn(matchedText)
            if (!hasExplicitPackCue || EXPLICIT_DOSE_SUFFIX_REGEX.matches(rawInnerUnit)) {
                break
            }
            if (countNum != null && countNum in 2..10000) {
                if (detectedPackCount == null) detectedPackCount = countNum
                if (detectedPackUnit == null && rawInnerUnit.isNotBlank() && !rawInnerUnit.equals("'s", ignoreCase = true) && !rawInnerUnit.equals("s", ignoreCase = true)) {
                    detectedPackUnit = normalizeInvoiceUnit(rawInnerUnit)
                }
                val matchPrefix = PACK_TOKEN_EXTRACT_REGEX.find(matchedText)?.groupValues?.get(1)
                if (detectedUnit == null && matchPrefix != null) {
                    detectedUnit = normalizeInvoiceUnit(matchPrefix)
                }
            }
            working = working.removeRange(countMatch.range).let { "$it " }
        }

        // Strip leading packaging prefix like "BOX PARACETAMOL 500MG" or "BOTOL OBH COMBI 100ML"
        repeat(2) {
            val leadMatch = LEADING_PACK_PREFIX_REGEX.find(working)
            if (leadMatch != null) {
                if (detectedUnit == null) {
                    detectedUnit = normalizeInvoiceUnit(leadMatch.groupValues[1])
                }
                working = working.removeRange(leadMatch.range)
            }
        }

        // Strip standalone packaging tokens ("Box", "Botol", "Btl", "Dus", "Tube", etc.) anywhere
        // while keeping dosage/volume tokens such as "60ml", "500mg", "10gr" intact.
        working = STANDALONE_PACK_TOKEN_REGEX.replace(working, " ")

        // Remove leftover separators like trailing "/ ", "- ", "( )", empty parens
        working = working
            .replace(Regex("""\(\s*\)"""), " ")
            .replace(Regex("""\[\s*]"""), " ")
            .replace(Regex("""\s+[-/:;]\s+"""), " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .replace(LEADING_ISOLATED_PUNCT_REGEX, "")
            .replace(TRAILING_ISOLATED_PUNCT_REGEX, "")
            .trim()

        val finalRaw = if (working.isNotBlank()) working else original
        val formatted = MedicineMatcher.formatCleanDisplayName(finalRaw).ifBlank { original }
        return CleanedInvoiceItemName(
            cleanName = formatted,
            detectedUnit = detectedUnit,
            detectedPackCount = detectedPackCount,
            detectedPackUnit = detectedPackUnit
        )
    }

    private fun extractPackSpecFromFragment(fragment: String): Pair<Int, String?>? {
        PACK_WITH_MULT_REGEX.find(fragment)?.let { m ->
            val a = m.groupValues[1].toIntOrNull()
            val b = m.groupValues[2].toIntOrNull()
            val u = m.groupValues[3]
            if (a != null && b != null && a in 1..1000 && b in 1..1000) {
                val unit = u.takeIf { it.isNotBlank() && !it.endsWith("s", ignoreCase = true) }
                    ?.let { normalizeInvoiceUnit(it) }
                return (a * b) to unit
            }
        }
        PACK_WITH_COUNT_REGEX.find(fragment)?.let { m ->
            val c = m.groupValues[1].toIntOrNull()
            val u = m.groupValues[2]
            if (c != null && c in 2..10000) {
                val unit = u.takeIf { it.isNotBlank() && !it.equals("'s", ignoreCase = true) && !it.equals("s", ignoreCase = true) }
                    ?.let { normalizeInvoiceUnit(it) }
                return c to unit
            }
        }
        return null
    }

    fun enhanceBitmapForInvoiceOcr(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return source

        val enhanced = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(enhanced)
        val contrast = 1.16f
        val translate = (-0.5f * contrast + 0.5f) * 255f + 6f
        val colorMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return enhanced
    }

    fun buildCatalogPromptLines(
        catalog: List<Medicine>,
        preferredSupplier: String? = null,
        maxItems: Int = 250
    ): String {
        if (catalog.isEmpty()) return "(Katalog gudang masih kosong)"
        val supplierKey = preferredSupplier?.let { MedicineMatcher.normalizeSupplierKey(it) }.orEmpty()
        val sortedCatalog = if (supplierKey.isNotBlank()) {
            catalog.sortedByDescending { med ->
                val medSupKey = MedicineMatcher.normalizeSupplierKey(med.supplierName)
                val batchSupMatch = med.batches.any {
                    MedicineMatcher.normalizeSupplierKey(it.supplierName) == supplierKey
                }
                medSupKey == supplierKey || batchSupMatch
            }
        } else {
            catalog
        }
        return sortedCatalog.take(maxItems).joinToString("\n") { med ->
            val mfgLabel = med.manufacturer.ifBlank { med.supplierName }
            val genPart = med.genericName
                .takeIf { it.isNotBlank() && !it.equals(med.name, ignoreCase = true) }
                ?.let { " ($it)" } ?: ""
            "${med.id}|${med.name}$genPart|$mfgLabel|${med.unit}"
        }
    }

    fun extractPbfAliasHints(
        archives: List<InvoiceArchiveRecord>,
        catalog: List<Medicine>,
        limit: Int = 60
    ): List<PbfItemAliasHint> {
        if (archives.isEmpty() || catalog.isEmpty()) return emptyList()
        val catalogById = catalog.associateBy { it.id }
        val seenKeys = HashSet<String>()
        val hints = mutableListOf<PbfItemAliasHint>()

        for (archive in archives.sortedByDescending { it.timestampMillis }) {
            val supplier = archive.supplierName.trim().ifBlank { "Supplier Umum" }
            val supplierKey = MedicineMatcher.normalizeSupplierKey(supplier)
            for (line in archive.items) {
                val med = catalogById[line.medicineId] ?: continue
                val rawName = line.medicineName.trim()
                if (rawName.isBlank()) continue
                // Skip trivial exact matches; focus on abbreviations/aliases or supplier-specific names
                val dedupKey = "$supplierKey|${rawName.lowercase()}|${med.id}"
                if (!seenKeys.add(dedupKey)) continue
                hints.add(
                    PbfItemAliasHint(
                        supplierName = supplier,
                        invoiceItemName = rawName,
                        medicineId = med.id,
                        medicineName = med.name
                    )
                )
                if (hints.size >= limit) return hints
            }
        }
        return hints
    }

    fun findArchiveAliasMatchId(
        rawName: String,
        supplierName: String,
        manufacturer: String,
        archives: List<InvoiceArchiveRecord>,
        catalog: List<Medicine>
    ): String? {
        if (archives.isEmpty() || catalog.isEmpty() || rawName.isBlank()) return null
        val catalogById = catalog.associateBy { it.id }
        val targetNorm = normalizeAliasName(rawName)
        val targetCleanNorm = normalizeAliasName(cleanInvoiceItemNameAndPackaging(rawName).cleanName)
        val targetNorms = setOfNotNull(
            targetNorm.takeIf { it.isNotBlank() },
            targetCleanNorm.takeIf { it.isNotBlank() }
        )
        if (targetNorms.isEmpty()) return null
        val targetSupplierKey = MedicineMatcher.normalizeSupplierKey(supplierName)

        // Pass 1: exact same PBF supplier (trust verified historical PBF alias unless manufacturer explicitly conflicts)
        val inputMfgKey = MedicineMatcher.normalizeSupplierKey(manufacturer)
        if (targetSupplierKey.isNotBlank()) {
            for (archive in archives.sortedByDescending { it.timestampMillis }) {
                if (MedicineMatcher.normalizeSupplierKey(archive.supplierName) != targetSupplierKey) continue
                for (line in archive.items) {
                    val lineRawNorm = normalizeAliasName(line.medicineName)
                    val lineCleanNorm = normalizeAliasName(cleanInvoiceItemNameAndPackaging(line.medicineName).cleanName)
                    if (lineRawNorm in targetNorms || lineCleanNorm in targetNorms) {
                        val candidate = catalogById[line.medicineId] ?: continue
                        val candMfgKey = MedicineMatcher.normalizeSupplierKey(candidate.manufacturer)
                        val mfgCompatible = inputMfgKey.isBlank() || candMfgKey.isBlank() || inputMfgKey == candMfgKey
                        if (mfgCompatible || MedicineMatcher.isCompatibleMatch(rawName, manufacturer, candidate)) {
                            return candidate.id
                        }
                    }
                }
            }
        }

        // Pass 2: any PBF archive with exact normalized item name
        for (archive in archives.sortedByDescending { it.timestampMillis }) {
            for (line in archive.items) {
                val lineRawNorm = normalizeAliasName(line.medicineName)
                val lineCleanNorm = normalizeAliasName(cleanInvoiceItemNameAndPackaging(line.medicineName).cleanName)
                if (lineRawNorm in targetNorms || lineCleanNorm in targetNorms) {
                    val candidate = catalogById[line.medicineId] ?: continue
                    if (MedicineMatcher.isCompatibleMatch(rawName, manufacturer, candidate)) {
                        return candidate.id
                    }
                }
            }
        }
        return null
    }

    private fun normalizeAliasName(name: String): String {
        return name.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    const val DEFAULT_PPN_RATE = 0.11

    data class ResolvedUnitPrice(
        val unitPrice: Long,
        val includesPpn: Boolean
    )

    fun applyPpnToUnitPrice(
        baseUnitPrice: Long,
        includePpn: Boolean,
        ppnRate: Double = DEFAULT_PPN_RATE
    ): Long {
        val safeBase = baseUnitPrice.coerceAtLeast(0L)
        if (!includePpn || safeBase <= 0L) return safeBase
        return (safeBase.toDouble() * (1.0 + ppnRate.coerceAtLeast(0.0))).roundToLong()
    }

    fun stripPpnFromUnitPrice(
        priceWithPpn: Long,
        ppnRate: Double = DEFAULT_PPN_RATE
    ): Long {
        val safePrice = priceWithPpn.coerceAtLeast(0L)
        if (safePrice <= 0L) return 0L
        return (safePrice.toDouble() / (1.0 + ppnRate.coerceAtLeast(0.0))).roundToLong()
    }

    fun resolveNetUnitPrice(
        quantity: Int,
        buyPricePerUnit: Long,
        hnaPerUnit: Long,
        discountPercent: Double,
        lineTotalPrinted: Long,
        ppnIncludedInLinePrices: Boolean?
    ): Long = resolveNetUnitPriceWithMeta(
        quantity = quantity,
        buyPricePerUnit = buyPricePerUnit,
        hnaPerUnit = hnaPerUnit,
        discountPercent = discountPercent,
        lineTotalPrinted = lineTotalPrinted,
        ppnIncludedInLinePrices = ppnIncludedInLinePrices
    ).unitPrice

    fun resolveNetUnitPriceWithMeta(
        quantity: Int,
        buyPricePerUnit: Long,
        hnaPerUnit: Long,
        discountPercent: Double,
        lineTotalPrinted: Long,
        ppnIncludedInLinePrices: Boolean?
    ): ResolvedUnitPrice {
        val qty = quantity.coerceAtLeast(1)
        val clampedDisc = discountPercent.coerceIn(0.0, 95.0)
        val computedFromHna = if (hnaPerUnit > 0L) {
            (hnaPerUnit.toDouble() * (1.0 - clampedDisc / 100.0)).roundToLong().coerceAtLeast(0L)
        } else {
            0L
        }
        val computedFromPrinted = if (lineTotalPrinted > 0L) {
            (lineTotalPrinted.toDouble() / qty.toDouble()).roundToLong().coerceAtLeast(0L)
        } else {
            0L
        }

        val basePrice = when {
            buyPricePerUnit > 0L -> {
                // If AI copied HNA directly into buyPricePerUnit despite a discount and printed line total matches discounted value, prefer discounted
                if (hnaPerUnit > 0L &&
                    clampedDisc > 0.0 &&
                    abs(buyPricePerUnit - hnaPerUnit) <= 5L &&
                    computedFromPrinted > 0L &&
                    abs(computedFromPrinted - computedFromHna) < abs(computedFromPrinted - buyPricePerUnit)
                ) {
                    computedFromHna
                } else {
                    buyPricePerUnit
                }
            }
            computedFromHna > 0L -> computedFromHna
            else -> computedFromPrinted
        }

        // If the unit price is clearly pre-PPN and printed line total already includes 11% PPN, reflect netto incl PPN and flag it so UI won't double-apply PPN.
        return if (ppnIncludedInLinePrices == false && basePrice > 0L && computedFromPrinted > 0L) {
            val withPpn = applyPpnToUnitPrice(basePrice, includePpn = true)
            if (abs(withPpn - computedFromPrinted) <= maxOf(50L, (computedFromPrinted * 0.02).roundToLong())) {
                ResolvedUnitPrice(unitPrice = withPpn, includesPpn = true)
            } else {
                ResolvedUnitPrice(unitPrice = basePrice, includesPpn = false)
            }
        } else {
            ResolvedUnitPrice(
                unitPrice = basePrice,
                includesPpn = ppnIncludedInLinePrices == true
            )
        }
    }

    fun buildLineMathWarning(
        quantity: Int,
        effectiveUnitPrice: Long,
        hnaPerUnit: Long,
        discountPercent: Double,
        lineTotalPrinted: Long,
        expiryDateIso: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): String? {
        val qty = quantity.coerceAtLeast(1)
        if (lineTotalPrinted > 0L && effectiveUnitPrice > 0L) {
            val calcFromNet = effectiveUnitPrice * qty
            val calcFromHnaDisc = if (hnaPerUnit > 0L) {
                (hnaPerUnit * (1.0 - discountPercent.coerceIn(0.0, 95.0) / 100.0) * qty).roundToLong()
            } else {
                calcFromNet
            }
            val bestExpected = if (abs(calcFromHnaDisc - lineTotalPrinted) < abs(calcFromNet - lineTotalPrinted)) {
                calcFromHnaDisc
            } else {
                calcFromNet
            }
            val diff = abs(bestExpected - lineTotalPrinted)
            val tolerance = maxOf(500L, (lineTotalPrinted * 0.03).roundToLong())
            if (diff > tolerance) {
                return "Cek angka baris: hitungan ${Formatters.formatRupiah(bestExpected)} vs tercetak ${Formatters.formatRupiah(lineTotalPrinted)}"
            }
        }

        val expiryMillis = InvoiceAnalyzer.parseIsoDateToMillis(expiryDateIso)
        if (expiryMillis != null && expiryMillis < nowMillis) {
            return "Perhatian: tanggal ED (${InvoiceAnalyzer.formatIsoToDisplayInput(expiryDateIso)}) sudah lewat, cek kembali tahun di faktur."
        }
        return null
    }

    fun verifyInvoiceTotals(
        items: List<ExtractedInvoiceItem>,
        statedTaxAmount: Long?,
        statedGrandTotal: Long?,
        ppnIncludedInLinePrices: Boolean?
    ): InvoiceCrossCheckReport? {
        if (items.isEmpty()) return null
        val subtotalFromNet = items.sumOf { item ->
            val unitNet = item.buyPricePerUnit.coerceAtLeast(0L)
            unitNet * item.quantity.coerceAtLeast(1)
        }
        val subtotalFromPrinted = items.sumOf { it.lineTotalPrinted.coerceAtLeast(0L) }
        val baseSubtotal = if (subtotalFromNet > 0L) subtotalFromNet else subtotalFromPrinted
        if (baseSubtotal <= 0L && (statedGrandTotal == null || statedGrandTotal <= 0L)) {
            return null
        }

        val taxPositive = (statedTaxAmount ?: 0L).coerceAtLeast(0L)
        val estimatedGrandTotal: Long
        val ppnApplied: Boolean

        if (statedGrandTotal != null && statedGrandTotal > 0L) {
            val withExplicitTax = baseSubtotal + taxPositive
            val withEstimated11 = (baseSubtotal * 1.11).roundToLong()

            when (ppnIncludedInLinePrices) {
                true -> {
                    estimatedGrandTotal = baseSubtotal
                    ppnApplied = false
                }
                false -> {
                    estimatedGrandTotal = if (taxPositive > 0L) withExplicitTax else withEstimated11
                    ppnApplied = true
                }
                null -> {
                    val candidates = buildList {
                        add(baseSubtotal to false)
                        if (taxPositive > 0L) add(withExplicitTax to true)
                        add(withEstimated11 to true)
                    }
                    val best = candidates.minByOrNull { abs(it.first - statedGrandTotal) } ?: (baseSubtotal to false)
                    estimatedGrandTotal = best.first
                    ppnApplied = best.second
                }
            }

            val diff = abs(estimatedGrandTotal - statedGrandTotal)
            val tolerance = maxOf(1_000L, (statedGrandTotal * 0.02).roundToLong())
            val significant = diff > tolerance
            val label = if (!significant) {
                "Cocok dengan total faktur (${Formatters.formatRupiah(statedGrandTotal)})"
            } else {
                "Selisih ${Formatters.formatRupiah(diff)}: hitung ${Formatters.formatRupiah(estimatedGrandTotal)} vs faktur ${Formatters.formatRupiah(statedGrandTotal)}"
            }
            return InvoiceCrossCheckReport(
                statedGrandTotal = statedGrandTotal,
                statedTaxAmount = statedTaxAmount,
                computedItemsSubtotal = baseSubtotal,
                computedEstimatedGrandTotal = estimatedGrandTotal,
                ppnApplied = ppnApplied,
                discrepancyAmount = diff,
                hasSignificantDiscrepancy = significant,
                summaryLabel = label
            )
        } else {
            val withTax = if (ppnIncludedInLinePrices == false && taxPositive > 0L) {
                baseSubtotal + taxPositive
            } else if (ppnIncludedInLinePrices == false) {
                (baseSubtotal * 1.11).roundToLong()
            } else {
                baseSubtotal
            }
            return InvoiceCrossCheckReport(
                statedGrandTotal = null,
                statedTaxAmount = statedTaxAmount,
                computedItemsSubtotal = baseSubtotal,
                computedEstimatedGrandTotal = withTax,
                ppnApplied = ppnIncludedInLinePrices == false,
                discrepancyAmount = 0L,
                hasSignificantDiscrepancy = false,
                summaryLabel = "Estimasi total faktur: ${Formatters.formatRupiah(withTax)}"
            )
        }
    }

    /**
     * Resolves the buy price to store in warehouse stock when importing an invoice line
     * for a medicine that already exists (handling different discounts across PBFs).
     */
    fun resolveMergedBuyPrice(
        existingBuyPrice: Long,
        existingStock: Int,
        incomingBuyPrice: Long,
        incomingQty: Int,
        strategy: InvoiceBuyPriceStrategy
    ): Long {
        val safeExisting = existingBuyPrice.coerceAtLeast(0L)
        val safeIncoming = incomingBuyPrice.coerceAtLeast(0L)
        if (safeExisting == 0L) return safeIncoming
        if (safeIncoming == 0L) return safeExisting
        return when (strategy) {
            InvoiceBuyPriceStrategy.LATEST -> safeIncoming
            InvoiceBuyPriceStrategy.HIGHEST -> maxOf(safeExisting, safeIncoming)
            InvoiceBuyPriceStrategy.WEIGHTED_AVERAGE -> {
                val oldQty = existingStock.coerceAtLeast(0).toLong()
                val newQty = incomingQty.coerceAtLeast(0).toLong()
                val totalQty = oldQty + newQty
                if (totalQty <= 0L) {
                    ((safeExisting + safeIncoming) / 2.0).roundToLong()
                } else {
                    val numerator = (safeExisting.toDouble() * oldQty) + (safeIncoming.toDouble() * newQty)
                    (numerator / totalQty.toDouble()).roundToLong().coerceAtLeast(0L)
                }
            }
        }
    }

    fun compareBuyPrices(
        existingBuyPrice: Long,
        existingStock: Int,
        incomingBuyPrice: Long,
        incomingQty: Int,
        strategy: InvoiceBuyPriceStrategy
    ): BuyPriceComparison? {
        val safeExisting = existingBuyPrice.coerceAtLeast(0L)
        val safeIncoming = incomingBuyPrice.coerceAtLeast(0L)
        if (safeExisting <= 0L || safeIncoming <= 0L) return null
        val resolved = resolveMergedBuyPrice(
            existingBuyPrice = safeExisting,
            existingStock = existingStock,
            incomingBuyPrice = safeIncoming,
            incomingQty = incomingQty,
            strategy = strategy
        )
        val delta = safeIncoming - safeExisting
        val deltaPct = (delta.toDouble() / safeExisting.toDouble()) * 100.0
        val hasDiff = abs(delta) >= 50L
        return BuyPriceComparison(
            existingPrice = safeExisting,
            incomingPrice = safeIncoming,
            resolvedPrice = resolved,
            deltaAmount = delta,
            deltaPercent = deltaPct,
            isLowerThanExisting = hasDiff && delta < 0L,
            isSignificantRise = hasDiff && deltaPct >= 10.0,
            hasDifference = hasDiff
        )
    }
}
