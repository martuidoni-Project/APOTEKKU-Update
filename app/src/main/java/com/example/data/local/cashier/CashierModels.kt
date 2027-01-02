package com.example.data.local.cashier

import androidx.compose.runtime.Immutable
import com.example.data.remote.MultiScanOutItem
import com.example.util.Formatters
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.roundToLong

data class CloudPriceSyncItem(
    val medicineId: String,
    val medicineName: String,
    val sellPrice: Long,
    val retailSellPrice: Long,
    val marginPercent: Double
)

data class CloudPriceSyncResult(
    val syncedCount: Int,
    val missingOrFailedCount: Int,
    val totalCount: Int,
    val sampleMissingNames: List<String> = emptyList()
)

fun CashierCatalogCacheEntity.toCashierProduct(): CashierProduct = CashierProduct(
    medicineId = medicineId,
    barcode = barcode,
    name = name,
    genericName = genericName,
    category = category,
    unit = unit,
    buyPrice = buyPrice,
    sellPrice = sellPrice,
    hasCustomSellPrice = hasCustomSellPrice,
    warehouseStock = warehouseStock,
    pendingSoldQty = 0,
    manufacturer = manufacturer,
    rackLocation = rackLocation,
    buyDiscountPercent = buyDiscountPercent,
    includeTax11 = includeTax11,
    marginPercent = marginPercent,
    unitsPerPack = unitsPerPack,
    retailUnitName = retailUnitName,
    retailSellPrice = retailSellPrice,
    hasCustomRetailPrice = hasCustomRetailPrice,
    pendingSoldRetailUnits = 0,
    pbfDiscountStatus = PbfDiscountStatus.fromStorageKey(pbfDiscountStatus),
    pbfDiscountPercent = pbfDiscountPercent,
    pbfHnaPerUnit = pbfHnaPerUnit,
    pbfDiscountSupplier = pbfDiscountSupplier,
    pbfDiscountUpdatedAtMillis = pbfDiscountUpdatedAtMillis
)

enum class CashierPaymentMethod(val label: String) {
    CASH("Tunai"),
    QRIS("QRIS"),
    TRANSFER("Transfer"),
    DEBIT("Debit");

    val isCash: Boolean get() = this == CASH

    companion object {
        fun fromLabel(raw: String): CashierPaymentMethod =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) } ?: CASH
    }
}

enum class PbfDiscountStatus(val storageKey: String, val label: String) {
    UNRECORDED("UNRECORDED", "Belum Tercatat"),
    DISCOUNTED("DISCOUNTED", "Sudah Diskon"),
    NO_DISCOUNT("NO_DISCOUNT", "Tanpa Diskon (0%)");

    fun badgeText(discountPercent: Double): String = when (this) {
        DISCOUNTED -> {
            val pct = if (discountPercent % 1.0 == 0.0) {
                discountPercent.toInt().toString()
            } else {
                discountPercent.toString()
            }
            if (discountPercent > 0.0) "Sudah Diskon $pct%" else "Sudah Diskon"
        }
        NO_DISCOUNT -> "Tanpa Diskon (0%)"
        UNRECORDED -> "Diskon: Belum Tercatat"
    }

    companion object {
        fun fromStorageKey(raw: String?): PbfDiscountStatus =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: UNRECORDED
    }
}

@Immutable
data class InvoicePbfDiscountMeta(
    val medicineId: String?,
    val medicineName: String,
    val hnaPerUnit: Long,
    val discountPercent: Double,
    val supplierName: String,
    val status: PbfDiscountStatus = if (discountPercent > 0.0) PbfDiscountStatus.DISCOUNTED else PbfDiscountStatus.NO_DISCOUNT,
    val retailUnitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val updateDiscountMeta: Boolean = true
)

@Immutable
@Serializable
data class CashierSaleItem(
    val medicineId: String,
    val name: String,
    val unit: String,
    val unitPrice: Long,
    val quantity: Int,
    val isRetail: Boolean = false,
    val unitsPerPack: Int = 1
) {
    val lineTotal: Long get() = unitPrice * quantity.coerceAtLeast(0).toLong()
}

@Immutable
data class CashierCartItem(
    val medicineId: String,
    val barcode: String,
    val name: String,
    val unit: String,
    val unitPrice: Long,
    val quantity: Int,
    val maxAvailableStock: Int,
    val isRetail: Boolean = false,
    val unitsPerPack: Int = 1
) {
    val cartKey: String get() = CashierCalculations.cartKeyFor(medicineId, isRetail)
    val lineTotal: Long get() = unitPrice * quantity.coerceAtLeast(0).toLong()
    val effectiveUnitsPerPack: Int get() = unitsPerPack.coerceAtLeast(1)
    val retailUnitsConsumed: Int
        get() = if (isRetail) quantity.coerceAtLeast(0) else quantity.coerceAtLeast(0) * effectiveUnitsPerPack
}

@Immutable
data class CashierProduct(
    val medicineId: String,
    val barcode: String,
    val name: String,
    val genericName: String,
    val category: String,
    val unit: String,
    val buyPrice: Long,
    val sellPrice: Long,
    val hasCustomSellPrice: Boolean,
    val warehouseStock: Int,
    val pendingSoldQty: Int,
    val manufacturer: String,
    val rackLocation: String,
    val buyDiscountPercent: Double = 0.0,
    val includeTax11: Boolean = true,
    val marginPercent: Double = CashierCalculations.DEFAULT_MARGIN_PERCENT,
    val unitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val retailSellPrice: Long = 0L,
    val hasCustomRetailPrice: Boolean = false,
    val pendingSoldRetailUnits: Int = 0,
    val pbfDiscountStatus: PbfDiscountStatus = PbfDiscountStatus.UNRECORDED,
    val pbfDiscountPercent: Double = 0.0,
    val pbfHnaPerUnit: Long = 0L,
    val pbfDiscountSupplier: String = "",
    val pbfDiscountUpdatedAtMillis: Long = 0L
) {
    val discountBadgeLabel: String
        get() = pbfDiscountStatus.badgeText(pbfDiscountPercent)
    val hasRetailOption: Boolean get() = unitsPerPack > 1 && retailUnitName.isNotBlank()

    val totalRetailUnitsAvailable: Int
        get() = if (hasRetailOption) {
            (warehouseStock * unitsPerPack - pendingSoldRetailUnits).coerceAtLeast(0)
        } else {
            (warehouseStock - pendingSoldQty).coerceAtLeast(0)
        }

    val availableStock: Int
        get() = if (hasRetailOption) {
            totalRetailUnitsAvailable / unitsPerPack
        } else {
            totalRetailUnitsAvailable
        }

    val availableLooseRetailUnits: Int
        get() = if (hasRetailOption) {
            totalRetailUnitsAvailable % unitsPerPack
        } else {
            0
        }

    val effectiveUnitPrice: Long
        get() = if (hasCustomSellPrice && sellPrice >= 0L) {
            CashierCalculations.roundUpToCashStep(sellPrice)
        } else {
            CashierCalculations.suggestSellPrice(
                buyPrice = buyPrice,
                discountPercent = buyDiscountPercent,
                includeTax11 = includeTax11,
                marginPercent = marginPercent
            )
        }

    val effectiveRetailPrice: Long
        get() = if (!hasRetailOption) {
            effectiveUnitPrice
        } else if (hasCustomRetailPrice && retailSellPrice >= 0L) {
            CashierCalculations.roundUpToCashStep(retailSellPrice)
        } else {
            CashierCalculations.suggestRetailPrice(effectiveUnitPrice, unitsPerPack)
        }

    val formattedStockLabel: String
        get() = when {
            totalRetailUnitsAvailable <= 0 -> "Habis"
            hasRetailOption && availableLooseRetailUnits > 0 ->
                "Stok $availableStock $unit + $availableLooseRetailUnits $retailUnitName"
            hasRetailOption ->
                "Stok $availableStock $unit ($totalRetailUnitsAvailable $retailUnitName)"
            else ->
                "Stok $availableStock $unit"
        }
}

@Immutable
data class CashierSaleRecord(
    val id: String,
    val warehouseId: String,
    val receiptNumber: String,
    val createdAtMillis: Long,
    val paymentMethod: CashierPaymentMethod,
    val subtotal: Long,
    val discountAmount: Long,
    val totalAmount: Long,
    val amountPaid: Long,
    val changeAmount: Long,
    val note: String,
    val cashierName: String,
    val items: List<CashierSaleItem>,
    val synced: Boolean,
    val syncedAtMillis: Long?
) {
    val totalUnits: Int get() = items.sumOf { it.quantity.coerceAtLeast(0) }
}

@Immutable
data class CashierShiftReport(
    val id: String,
    val closedAtMillis: Long,
    val cashierName: String,
    val transactionCount: Int,
    val totalUnitsSold: Int,
    val totalRevenue: Long,
    val cashRevenue: Long,
    val nonCashRevenue: Long,
    val syncMessage: String
)

@Immutable
data class CashierShiftSummary(
    val pendingCount: Int,
    val pendingUnits: Int,
    val pendingRevenue: Long,
    val cashRevenue: Long,
    val nonCashRevenue: Long,
    val distinctSkuCount: Int
)

@Immutable
data class CashierDeductionPreview(
    val medicineId: String,
    val warehouseUnitsToDeduct: Int,
    val soldPackCount: Int,
    val soldRetailCount: Int,
    val openedBoxRemainder: Int,
    val packUnitName: String,
    val retailUnitName: String
)

@Immutable
data class CashierPriceBreakdown(
    val baseBuyPrice: Long,
    val discountAmount: Long,
    val afterDiscount: Long,
    val taxAmount: Long,
    val afterTax: Long,
    val marginAmount: Long,
    val finalPrice: Long,
    val rawFinalPrice: Long = finalPrice,
    val roundingAdjustment: Long = 0L
)

object CashierCalculations {
    const val DEFAULT_TAX_RATE = 0.11
    const val DEFAULT_MARGIN_PERCENT = 10.0
    const val CASH_ROUNDING_STEP = 500L
    const val SYNC_CHUNK_SIZE = 70
    const val PRICE_SYNC_BATCH_SIZE = 400

    /**
     * Resolves the exact final cashier pack & retail selling prices (rounded up to Rp 500)
     * plus actual margin percent for Firestore cloud sync so Web Cashier matches APK 100%.
     * Never changes custom flags; avoids returning 0 if a non-zero price can be computed from buyPrice.
     */
    fun resolveFinalPricingForCloud(product: CashierProduct): CloudPriceSyncItem {
        val safeMargin = if (product.marginPercent.isFinite()) {
            product.marginPercent.coerceIn(0.0, 500.0)
        } else {
            DEFAULT_MARGIN_PERCENT
        }
        val effectivePack = product.effectiveUnitPrice.let { computed ->
            if (computed == 0L && product.buyPrice > 0L && !product.hasCustomSellPrice) {
                suggestSellPrice(
                    buyPrice = product.buyPrice,
                    discountPercent = product.buyDiscountPercent,
                    includeTax11 = product.includeTax11,
                    marginPercent = safeMargin
                )
            } else {
                computed
            }
        }.coerceIn(0L, 1_000_000_000L)

        val effectiveRetail = if (!product.hasRetailOption) {
            effectivePack
        } else {
            product.effectiveRetailPrice.let { computed ->
                if (computed == 0L && effectivePack > 0L && !product.hasCustomRetailPrice) {
                    suggestRetailPrice(effectivePack, product.unitsPerPack)
                } else {
                    computed
                }
            }
        }.coerceIn(0L, 1_000_000_000L)

        return CloudPriceSyncItem(
            medicineId = product.medicineId,
            medicineName = product.name.ifBlank { "Obat" },
            sellPrice = effectivePack,
            retailSellPrice = effectiveRetail,
            marginPercent = safeMargin
        )
    }

    val COMMON_RETAIL_UNITS = listOf("Strip", "Tablet", "Kapsul", "Sachet", "Botol", "Ampul", "Pcs")
    val QUICK_PACK_COUNTS = listOf(5, 6, 10, 12, 20, 30, 100)

    fun cartKeyFor(medicineId: String, isRetail: Boolean): String =
        "${medicineId}_${if (isRetail) "retail" else "pack"}"

    /**
     * Rounds a positive Rupiah price up to the nearest cash-friendly step (default Rp 500)
     * so Indonesian cashier totals never contain small satuan/puluhan fractions.
     * Example: 14.855 -> 15.000, 14.210 -> 14.500, 15.000 -> 15.000.
     */
    fun roundUpToCashStep(amount: Long, step: Long = CASH_ROUNDING_STEP): Long {
        if (amount <= 0L) return 0L
        val safeStep = step.coerceAtLeast(1L)
        val remainder = amount % safeStep
        return if (remainder == 0L) amount else amount + (safeStep - remainder)
    }

    /**
     * Computes step-by-step pharmacy selling price breakdown:
     * (Harga Awal - Diskon %) -> (+ Pajak PPN 11%) -> (+ Pendapatan/Margin %) -> Pembulatan Rp 500.
     */
    fun computePriceBreakdown(
        buyPrice: Long,
        discountPercent: Double = 0.0,
        includeTax11: Boolean = true,
        marginPercent: Double = DEFAULT_MARGIN_PERCENT
    ): CashierPriceBreakdown {
        val safeBase = buyPrice.coerceAtLeast(0L)
        if (safeBase == 0L) {
            return CashierPriceBreakdown(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L)
        }
        val safeDisc = if (discountPercent.isFinite()) {
            discountPercent.coerceIn(0.0, 95.0)
        } else {
            0.0
        }
        val safeMargin = if (marginPercent.isFinite()) {
            marginPercent.coerceIn(0.0, 500.0)
        } else {
            DEFAULT_MARGIN_PERCENT
        }

        val afterDiscountDouble = safeBase.toDouble() * (1.0 - safeDisc / 100.0)
        val afterDiscount = afterDiscountDouble.roundToLong().coerceAtLeast(0L)
        val discountAmount = (safeBase - afterDiscount).coerceAtLeast(0L)

        val afterTaxDouble = if (includeTax11) {
            afterDiscountDouble * (1.0 + DEFAULT_TAX_RATE)
        } else {
            afterDiscountDouble
        }
        val afterTax = afterTaxDouble.roundToLong().coerceAtLeast(0L)
        val taxAmount = (afterTax - afterDiscount).coerceAtLeast(0L)

        val rawFinalPrice = (afterTaxDouble * (1.0 + safeMargin / 100.0)).roundToLong().coerceAtLeast(0L)
        val marginAmount = (rawFinalPrice - afterTax).coerceAtLeast(0L)
        val finalPrice = roundUpToCashStep(rawFinalPrice)
        val roundingAdjustment = (finalPrice - rawFinalPrice).coerceAtLeast(0L)

        return CashierPriceBreakdown(
            baseBuyPrice = safeBase,
            discountAmount = discountAmount,
            afterDiscount = afterDiscount,
            taxAmount = taxAmount,
            afterTax = afterTax,
            marginAmount = marginAmount,
            finalPrice = finalPrice,
            rawFinalPrice = rawFinalPrice,
            roundingAdjustment = roundingAdjustment
        )
    }

    /**
     * Suggests a pharmacy selling price rounded up to Rp 500:
     * (Harga beli - Diskon jika ada) + Pajak PPN 11% + Pendapatan 10%.
     */
    fun suggestSellPrice(
        buyPrice: Long,
        discountPercent: Double = 0.0,
        includeTax11: Boolean = true,
        marginPercent: Double = DEFAULT_MARGIN_PERCENT
    ): Long = computePriceBreakdown(
        buyPrice = buyPrice,
        discountPercent = discountPercent,
        includeTax11 = includeTax11,
        marginPercent = marginPercent
    ).finalPrice

    /**
     * Calculates the per-retail-unit price from the pack selling price,
     * rounded up to the nearest Rp 500 for Indonesian cash transactions.
     */
    fun suggestRetailPrice(packSellPrice: Long, unitsPerPack: Int): Long {
        if (packSellPrice <= 0L) return 0L
        val safeCount = unitsPerPack.coerceAtLeast(1)
        val rawRetail = (packSellPrice.toDouble() / safeCount.toDouble()).roundToLong().coerceAtLeast(0L)
        return roundUpToCashStep(rawRetail)
    }

    fun calculateSubtotal(items: List<CashierCartItem>): Long =
        items.sumOf { it.lineTotal }

    fun calculateTotal(subtotal: Long, discountAmount: Long): Long {
        val safeSub = subtotal.coerceAtLeast(0L)
        val safeDiscount = discountAmount.coerceIn(0L, safeSub)
        return safeSub - safeDiscount
    }

    fun calculateChange(totalAmount: Long, amountPaid: Long): Long =
        (amountPaid - totalAmount).coerceAtLeast(0L)

    /**
     * Counts pending sold items converted into base/retail units per medicineId so both
     * full-box sales and loose retail (eceran) sales share the exact same stock pool.
     */
    fun pendingSoldBaseUnitsByMedicine(
        pendingSales: List<CashierSaleRecord>,
        productsById: Map<String, CashierProduct> = emptyMap()
    ): Map<String, Int> {
        val totals = LinkedHashMap<String, Int>()
        for (sale in pendingSales) {
            if (sale.synced) continue
            for (item in sale.items) {
                if (item.medicineId.isBlank() || item.quantity <= 0) continue
                val catalogPackSize = productsById[item.medicineId]?.unitsPerPack?.coerceAtLeast(1) ?: 1
                val itemPackSize = item.unitsPerPack.coerceAtLeast(catalogPackSize).coerceAtLeast(1)
                val baseUnits = if (item.isRetail) {
                    item.quantity
                } else {
                    item.quantity * itemPackSize
                }
                totals[item.medicineId] = (totals[item.medicineId] ?: 0) + baseUnits
            }
        }
        return totals
    }

    /**
     * Builds human-readable warehouse deduction previews for the Tutup Kasir sheet, converting
     * mixed box + eceran sales into whole warehouse units (ceil) and flagging opened-box remainders.
     */
    fun buildDeductionPreviews(
        pendingSales: List<CashierSaleRecord>,
        productsById: Map<String, CashierProduct> = emptyMap()
    ): List<CashierDeductionPreview> {
        data class Accumulator(
            var packQty: Int = 0,
            var retailQty: Int = 0,
            var packSize: Int = 1,
            var packUnit: String = "Box",
            var retailUnit: String = "Strip"
        )
        val map = LinkedHashMap<String, Accumulator>()
        for (sale in pendingSales) {
            if (sale.synced) continue
            for (item in sale.items) {
                if (item.medicineId.isBlank() || item.quantity <= 0) continue
                val product = productsById[item.medicineId]
                val acc = map.getOrPut(item.medicineId) {
                    Accumulator(
                        packSize = product?.unitsPerPack?.coerceAtLeast(1) ?: item.unitsPerPack.coerceAtLeast(1),
                        packUnit = product?.unit?.ifBlank { "Box" } ?: if (!item.isRetail) item.unit else "Box",
                        retailUnit = product?.retailUnitName?.ifBlank { "Strip" } ?: if (item.isRetail) item.unit else "Strip"
                    )
                }
                if (item.unitsPerPack > acc.packSize) {
                    acc.packSize = item.unitsPerPack
                }
                if (item.isRetail) {
                    acc.retailQty += item.quantity
                    if (item.unit.isNotBlank()) acc.retailUnit = item.unit
                } else {
                    acc.packQty += item.quantity
                    if (item.unit.isNotBlank()) acc.packUnit = item.unit
                }
            }
        }
        return map.entries.map { (medId, acc) ->
            val safePackSize = acc.packSize.coerceAtLeast(1)
            val totalRetailEquivalent = acc.packQty * safePackSize + acc.retailQty
            val wholeBoxes = if (safePackSize > 1) {
                ceil(totalRetailEquivalent.toDouble() / safePackSize.toDouble()).toInt()
            } else {
                totalRetailEquivalent
            }
            val remainder = if (safePackSize > 1 && acc.retailQty > 0) {
                (wholeBoxes * safePackSize) - totalRetailEquivalent
            } else {
                0
            }
            CashierDeductionPreview(
                medicineId = medId,
                warehouseUnitsToDeduct = wholeBoxes,
                soldPackCount = acc.packQty,
                soldRetailCount = acc.retailQty,
                openedBoxRemainder = remainder,
                packUnitName = acc.packUnit,
                retailUnitName = acc.retailUnit
            )
        }
    }

    /**
     * Returns whole warehouse units to deduct per medicineId (ceil for retail sales so warehouse
     * box stock never overstates sealed inventory).
     */
    fun pendingSoldByMedicine(
        pendingSales: List<CashierSaleRecord>,
        productsById: Map<String, CashierProduct> = emptyMap()
    ): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        buildDeductionPreviews(pendingSales, productsById).forEach { preview ->
            if (preview.warehouseUnitsToDeduct > 0) {
                result[preview.medicineId] = preview.warehouseUnitsToDeduct
            }
        }
        return result
    }

    fun buildShiftSummary(pendingSales: List<CashierSaleRecord>): CashierShiftSummary {
        val unsynced = pendingSales.filterNot { it.synced }
        val totalSoldUnits = unsynced.sumOf { it.totalUnits }
        val distinctSkus = unsynced.flatMap { it.items }.map { it.medicineId }.filter { it.isNotBlank() }.distinct().size
        var cashTotal = 0L
        var nonCashTotal = 0L
        for (sale in unsynced) {
            if (sale.paymentMethod.isCash) cashTotal += sale.totalAmount
            else nonCashTotal += sale.totalAmount
        }
        return CashierShiftSummary(
            pendingCount = unsynced.size,
            pendingUnits = totalSoldUnits,
            pendingRevenue = unsynced.sumOf { it.totalAmount },
            cashRevenue = cashTotal,
            nonCashRevenue = nonCashTotal,
            distinctSkuCount = distinctSkus
        )
    }

    /**
     * Groups all unsynced offline sales by medicineId (rounded up to whole warehouse units when
     * retail/eceran sales exist) and chunks them safely for Firestore atomic transactions.
     */
    fun aggregateDeductionsForSync(
        pendingSales: List<CashierSaleRecord>,
        productsById: Map<String, CashierProduct> = emptyMap(),
        chunkSize: Int = SYNC_CHUNK_SIZE
    ): List<List<MultiScanOutItem>> {
        val grouped = pendingSoldByMedicine(pendingSales, productsById)
        val items = grouped.entries.map { (medId, qty) ->
            MultiScanOutItem(medicineId = medId, quantity = qty)
        }
        if (items.isEmpty()) return emptyList()
        return items.chunked(chunkSize.coerceAtLeast(1))
    }

    fun quickCashSuggestions(totalAmount: Long): List<Long> {
        if (totalAmount <= 0L) return emptyList()
        val set = LinkedHashSet<Long>()
        set.add(totalAmount)
        val roundTargets = listOf(10_000L, 20_000L, 50_000L, 100_000L, 200_000L)
        for (step in roundTargets) {
            val rounded = ((totalAmount + step - 1) / step) * step
            if (rounded > totalAmount) set.add(rounded)
        }
        return set.toList().take(4)
    }

    fun formatReceiptText(
        pharmacyName: String,
        sale: CashierSaleRecord
    ): String = buildString {
        appendLine(pharmacyName.ifBlank { "Apotek Firdaus Farma" })
        appendLine("Struk Kasir: ${sale.receiptNumber}")
        appendLine("Tanggal: ${Formatters.formatDateTime(sale.createdAtMillis)}")
        appendLine("Kasir: ${sale.cashierName}")
        appendLine("Metode: ${sale.paymentMethod.label}")
        appendLine("--------------------------------")
        sale.items.forEach { item ->
            val modeSuffix = if (item.isRetail) " (eceran)" else ""
            appendLine("${item.name}")
            appendLine("  ${item.quantity} ${item.unit}$modeSuffix x ${Formatters.formatRupiah(item.unitPrice)} = ${Formatters.formatRupiah(item.lineTotal)}")
        }
        appendLine("--------------------------------")
        appendLine("Subtotal : ${Formatters.formatRupiah(sale.subtotal)}")
        if (sale.discountAmount > 0L) {
            appendLine("Diskon   : -${Formatters.formatRupiah(sale.discountAmount)}")
        }
        appendLine("TOTAL    : ${Formatters.formatRupiah(sale.totalAmount)}")
        if (sale.paymentMethod.isCash) {
            appendLine("Bayar    : ${Formatters.formatRupiah(sale.amountPaid)}")
            appendLine("Kembali  : ${Formatters.formatRupiah(sale.changeAmount)}")
        }
        if (sale.note.isNotBlank()) {
            appendLine("Catatan  : ${sale.note}")
        }
        appendLine("Status   : ${if (sale.synced) "Terkirim ke gudang" else "Offline (menunggu tutup kasir)"}")
        append("Terima kasih, semoga lekas sembuh.")
    }
}
