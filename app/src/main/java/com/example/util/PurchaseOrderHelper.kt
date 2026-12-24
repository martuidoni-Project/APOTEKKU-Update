package com.example.util

import androidx.compose.runtime.Immutable
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.ui.MedicinePbfGroup

const val PHARMACY_BRAND_NAME = "Apotek Firdaus Farma"

@Immutable
data class PurchaseOrderDraftItem(
    val key: String,
    val medicineId: String,
    val medicineName: String,
    val manufacturer: String,
    val unit: String,
    val currentStock: Int,
    val minStock: Int,
    val suggestedQty: Int,
    val orderQty: Int,
    val buyPrice: Long,
    val supplierName: String,
    val included: Boolean = true
)

@Immutable
data class PbfPurchaseOrderGroup(
    val supplierKey: String,
    val supplierName: String,
    val items: List<PurchaseOrderDraftItem>
)

@Immutable
data class PbfPriceOffer(
    val supplierName: String,
    val manufacturer: String,
    val price: Long,
    val sourceLabel: String,
    val lastRecordedMillis: Long
)

@Immutable
data class PbfPriceComparisonRow(
    val key: String,
    val medicineName: String,
    val category: String,
    val unit: String,
    val offers: List<PbfPriceOffer>,
    val cheapestPrice: Long,
    val highestPrice: Long,
    val savingsPerUnit: Long
)

object PurchaseOrderHelper {

    fun calculateSuggestedOrderQty(stock: Int, minStock: Int): Int {
        val safeStock = stock.coerceAtLeast(0)
        val safeMin = minStock.coerceAtLeast(0)
        return if (safeMin > 0) {
            ((safeMin * 2) - safeStock).coerceAtLeast(1)
        } else {
            if (safeStock <= 0) 5 else 2
        }
    }

    fun buildDefaultOrderGroups(
        medicines: List<Medicine>,
        lowStockOnly: Boolean = true,
        preferredSupplier: String? = null
    ): List<PbfPurchaseOrderGroup> {
        val filtered = if (lowStockOnly) {
            medicines.filter { it.stock <= 0 || it.stock <= it.minStock }
        } else {
            medicines
        }
        if (filtered.isEmpty()) return emptyList()

        val groups = LinkedHashMap<String, Pair<String, MutableList<PurchaseOrderDraftItem>>>()
        for (med in filtered.sortedBy { it.name.lowercase() }) {
            val rawSupplier = med.supplierName.trim().ifBlank { "PBF Umum" }
            val supKey = MedicineMatcher.normalizeSupplierKey(rawSupplier).ifBlank { "pbf umum" }
            val displaySupplier = MedicineMatcher.formatCleanSupplierName(rawSupplier).ifBlank { "PBF Umum" }
            val suggested = calculateSuggestedOrderQty(med.stock, med.minStock)
            val draft = PurchaseOrderDraftItem(
                key = med.id.ifBlank { "${med.name}_$supKey" },
                medicineId = med.id,
                medicineName = med.name,
                manufacturer = med.manufacturer.trim(),
                unit = med.unit.ifBlank { "Box" },
                currentStock = med.stock.coerceAtLeast(0),
                minStock = med.minStock.coerceAtLeast(0),
                suggestedQty = suggested,
                orderQty = suggested,
                buyPrice = med.buyPrice.coerceAtLeast(0L),
                supplierName = displaySupplier,
                included = true
            )
            val pair = groups.getOrPut(supKey) { displaySupplier to mutableListOf() }
            pair.second.add(draft)
        }

        val preferredKey = preferredSupplier?.let { MedicineMatcher.normalizeSupplierKey(it) }
        return groups.entries
            .map { (key, pair) ->
                PbfPurchaseOrderGroup(
                    supplierKey = key,
                    supplierName = pair.first,
                    items = pair.second
                )
            }
            .sortedWith(
                compareByDescending<PbfPurchaseOrderGroup> {
                    preferredKey != null && it.supplierKey == preferredKey
                }.thenBy { it.supplierName.lowercase() }
            )
    }

    fun generatePurchaseOrderNumber(nowMillis: Long = System.currentTimeMillis()): String {
        val dateCode = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date(nowMillis))
        val seq = ((nowMillis / 1000L) % 900L + 100L).toString()
        return "SP-FF-$dateCode-$seq"
    }

    fun formatPurchaseOrderText(
        pharmacyName: String = PHARMACY_BRAND_NAME,
        supplierName: String,
        poNumber: String,
        orderDateText: String,
        items: List<PurchaseOrderDraftItem>,
        note: String = "",
        warehouseSubtitle: String = ""
    ): String {
        val selected = items.filter { it.included && it.orderQty > 0 }
        val totalUnits = selected.sumOf { it.orderQty }
        val totalEstimate = selected.sumOf { it.orderQty.toLong() * it.buyPrice.coerceAtLeast(0L) }

        return buildString {
            appendLine("*SURAT PESANAN OBAT (SP)*")
            appendLine("*$pharmacyName*")
            if (warehouseSubtitle.isNotBlank()) {
                appendLine("Unit: $warehouseSubtitle")
            }
            appendLine("No. SP: $poNumber")
            appendLine("Tanggal: $orderDateText")
            appendLine("Kepada Yth: *$supplierName*")
            appendLine()
            appendLine("Mohon dapat dikirimkan pesanan obat berikut:")
            selected.forEachIndexed { idx, item ->
                val mfgPart = if (item.manufacturer.isNotBlank()) " (${item.manufacturer})" else ""
                val pricePart = if (item.buyPrice > 0L) {
                    " • Est. ${Formatters.formatRupiah(item.buyPrice)}/${item.unit}"
                } else ""
                appendLine("${idx + 1}. ${item.medicineName}$mfgPart — *${item.orderQty} ${item.unit}*$pricePart")
            }
            appendLine()
            appendLine("Total Pesanan: ${selected.size} jenis ($totalUnits unit)")
            if (totalEstimate > 0L) {
                appendLine("Perkiraan Nilai: ${Formatters.formatRupiah(totalEstimate)}")
            }
            if (note.isNotBlank()) {
                appendLine("Catatan: ${note.trim()}")
            }
            appendLine()
            appendLine("Terima kasih atas kerja samanya.")
            appendLine("Hormat kami,")
            append("*$pharmacyName*")
        }
    }

    fun buildPbfPriceComparisons(
        pbfGroups: List<MedicinePbfGroup>,
        invoiceArchives: List<InvoiceArchiveRecord>
    ): List<PbfPriceComparisonRow> {
        data class MutableOffer(
            val supplierName: String,
            var manufacturer: String,
            var price: Long,
            var sourceLabel: String,
            var lastRecordedMillis: Long
        )

        data class MutableMedRow(
            val key: String,
            val medicineName: String,
            val category: String,
            val unit: String,
            val offersBySupplierKey: LinkedHashMap<String, MutableOffer> = LinkedHashMap()
        )

        val rowsByKey = LinkedHashMap<String, MutableMedRow>()

        // 1. Seed from active warehouse catalog PBF breakdowns
        for (group in pbfGroups) {
            val row = rowsByKey.getOrPut(group.key) {
                MutableMedRow(
                    key = group.key,
                    medicineName = group.medicineName,
                    category = group.category,
                    unit = group.unit
                )
            }
            for (src in group.pbfSources) {
                if (src.latestBuyPrice <= 0L) continue
                val supKey = MedicineMatcher.normalizeSupplierKey(src.supplierName)
                    .ifBlank { src.supplierName.trim().lowercase() }
                row.offersBySupplierKey[supKey] = MutableOffer(
                    supplierName = src.supplierName,
                    manufacturer = src.manufacturer,
                    price = src.latestBuyPrice,
                    sourceLabel = "Katalog Aktif",
                    lastRecordedMillis = 0L
                )
            }
        }

        // 2. Enrich & override with timestamped archived invoice records (newest invoice wins per supplier)
        for (archive in invoiceArchives.sortedByDescending { it.timestampMillis }) {
            val cleanSup = MedicineMatcher.formatCleanSupplierName(archive.supplierName)
                .ifBlank { archive.supplierName.trim() }
            val supKey = MedicineMatcher.normalizeSupplierKey(cleanSup)
                .ifBlank { cleanSup.lowercase() }
            if (supKey.isBlank()) continue

            for (line in archive.items) {
                if (line.buyPrice <= 0L || line.medicineName.isBlank()) continue
                val catGuess = BatchFefoHelper.inferCategory(line.medicineName)
                val medKey = MedicineMatcher.canonicalGroupKey(line.medicineName, catGuess)
                val row = rowsByKey.getOrPut(medKey) {
                    MutableMedRow(
                        key = medKey,
                        medicineName = line.medicineName,
                        category = catGuess,
                        unit = line.unit.ifBlank { "Box" }
                    )
                }
                val existing = row.offersBySupplierKey[supKey]
                if (existing == null || archive.timestampMillis >= existing.lastRecordedMillis) {
                    row.offersBySupplierKey[supKey] = MutableOffer(
                        supplierName = cleanSup,
                        manufacturer = line.manufacturer.ifBlank { existing?.manufacturer.orEmpty() },
                        price = line.buyPrice,
                        sourceLabel = "Faktur ${archive.invoiceNumber}",
                        lastRecordedMillis = archive.timestampMillis
                    )
                }
            }
        }

        return rowsByKey.values.mapNotNull { row ->
            val sortedOffers = row.offersBySupplierKey.values
                .filter { it.price > 0L }
                .sortedBy { it.price }
                .map {
                    PbfPriceOffer(
                        supplierName = it.supplierName,
                        manufacturer = it.manufacturer,
                        price = it.price,
                        sourceLabel = it.sourceLabel,
                        lastRecordedMillis = it.lastRecordedMillis
                    )
                }
            if (sortedOffers.isEmpty()) return@mapNotNull null
            val cheapest = sortedOffers.first().price
            val highest = sortedOffers.last().price
            PbfPriceComparisonRow(
                key = row.key,
                medicineName = row.medicineName,
                category = row.category,
                unit = row.unit,
                offers = sortedOffers,
                cheapestPrice = cheapest,
                highestPrice = highest,
                savingsPerUnit = (highest - cheapest).coerceAtLeast(0L)
            )
        }.sortedWith(
            compareByDescending<PbfPriceComparisonRow> { it.offers.size > 1 }
                .thenByDescending { it.savingsPerUnit }
                .thenByDescending { it.offers.size }
                .thenBy { it.medicineName.lowercase() }
        )
    }
}
