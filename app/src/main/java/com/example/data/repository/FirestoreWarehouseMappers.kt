package com.example.data.repository

import com.example.data.local.cashier.CashierCalculations
import com.example.data.remote.InvoiceIntakeRequestItem
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.util.BatchFefoHelper
import com.example.util.MedicineMatcher
import com.google.firebase.firestore.FieldValue
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private const val REVERSE_TS_ANCHOR = 9_999_999_999_999L
private val SAFE_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")

/**
 * Pure Firestore document mappers, ID sanitizers, and starter seed definitions
 * extracted from [FirestoreWarehouseRepository] to keep repository operations readable.
 */
internal object FirestoreWarehouseMappers {

    fun sanitizeMemberUids(memberUids: List<String>, uid: String): List<String> {
        return (memberUids + uid)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(20)
    }

    fun sanitizeId(raw: String, maxLen: Int = 64): String {
        val cleaned = raw.trim().replace(SAFE_ID_REGEX, "")
        return cleaned.take(maxLen).ifBlank { "id_${System.currentTimeMillis()}" }
    }

    fun safeName(raw: String?, fallback: String = "Petugas Gudang"): String {
        return raw?.trim().orEmpty().ifBlank { fallback }.take(80)
    }

    fun safePercent(raw: Double, maxPercent: Double = 95.0): Double {
        return if (raw.isFinite()) raw.coerceIn(0.0, maxPercent) else 0.0
    }

    fun generateOrderedMovementId(timestampMs: Long = System.currentTimeMillis()): String {
        val reverseTs = (REVERSE_TS_ANCHOR - timestampMs).coerceAtLeast(0L)
        val suffix = UUID.randomUUID().toString().replace("-", "").take(6)
        return "0_${reverseTs.toString().padStart(13, '0')}_$suffix"
    }

    fun generateInviteCode(uid: String): String {
        val hashPart = abs(uid.hashCode()).toString(36).uppercase().padStart(4, '0').take(4)
        val timePart = (System.currentTimeMillis() % 1679616L).toString(36).uppercase().padStart(4, '0').take(4)
        return "APT$hashPart$timePart"
    }

    fun buildMedicineCreateMap(
        warehouseId: String,
        memberUids: List<String>,
        med: Medicine,
        actorUid: String
    ): Map<String, Any> {
        val normalizedBatches = BatchFefoHelper.normalizeBatches(med)
        val primary = normalizedBatches.first()
        val totalStock = normalizedBatches.sumOf { it.stock }.coerceIn(0, 10_000_000)
        val map = mutableMapOf<String, Any>(
            "warehouseId" to warehouseId,
            "memberUids" to memberUids,
            "barcode" to med.barcode.trim().ifBlank { "000000" }.take(64),
            "name" to med.name.trim().ifBlank { "Obat Gudang" }.take(120),
            "genericName" to med.genericName.trim().take(120),
            "category" to med.category.trim().ifBlank { BatchFefoHelper.CATEGORY_TABLET_KAPSUL }.take(60),
            "unit" to med.unit.trim().ifBlank { "Box" }.take(30),
            "rackLocation" to med.rackLocation.trim().ifBlank { "Rak A-01" }.take(60),
            "buyPrice" to med.buyPrice.coerceIn(0L, 1_000_000_000L),
            "stock" to totalStock,
            "minStock" to med.minStock.coerceIn(0, 1_000_000),
            "batchNumber" to primary.batchNumber,
            "supplierName" to med.supplierName.trim().take(100),
            "manufacturer" to med.manufacturer.trim().take(100),
            "expiryDateMillis" to primary.expiryDateMillis,
            "batches" to BatchFefoHelper.toFirestoreBatchList(normalizedBatches),
            "updatedByUid" to actorUid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (med.unitsPerPack > 1) {
            map["unitsPerPack"] = med.unitsPerPack.coerceIn(1, 5000)
            map["retailUnitName"] = med.retailUnitName.trim().ifBlank { "Strip" }.take(24)
        }
        val safeMargin = safePercent(med.marginPercent, 500.0)
        val safeBuyDisc = safePercent(med.buyDiscountPercent, 95.0)
        val safePackCount = med.unitsPerPack.coerceIn(1, 5000)
        val computedSell = if (med.hasCustomSellPrice && med.sellPrice > 0L) {
            CashierCalculations.roundUpToCashStep(med.sellPrice)
        } else {
            CashierCalculations.suggestSellPrice(
                buyPrice = med.buyPrice.coerceIn(0L, 1_000_000_000L),
                discountPercent = safeBuyDisc,
                includeTax11 = med.includeTax11,
                marginPercent = safeMargin
            )
        }.coerceIn(0L, 1_000_000_000L)
        val computedRetail = if (safePackCount <= 1) {
            computedSell
        } else if (med.hasCustomRetailPrice && med.retailSellPrice > 0L) {
            CashierCalculations.roundUpToCashStep(med.retailSellPrice)
        } else {
            CashierCalculations.suggestRetailPrice(computedSell, safePackCount)
        }.coerceIn(0L, 1_000_000_000L)
        if (med.pricingUpdatedAtMillis > 0L || computedSell > 0L) {
            map["sellPrice"] = computedSell
            map["hasCustomSellPrice"] = med.hasCustomSellPrice
            map["buyDiscountPercent"] = safeBuyDisc
            map["includeTax11"] = med.includeTax11
            map["marginPercent"] = safeMargin
            map["unitsPerPack"] = safePackCount
            map["retailUnitName"] = med.retailUnitName.trim().ifBlank { "Strip" }.take(24)
            map["retailSellPrice"] = computedRetail
            map["hasCustomRetailPrice"] = med.hasCustomRetailPrice
            map["pricingUpdatedAtMillis"] = med.pricingUpdatedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
        }
        if (med.pbfDiscountUpdatedAtMillis > 0L) {
            val safeStatus = when (med.pbfDiscountStatus.uppercase()) {
                "DISCOUNTED" -> "DISCOUNTED"
                "NO_DISCOUNT" -> "NO_DISCOUNT"
                else -> "UNRECORDED"
            }
            map["pbfDiscountStatus"] = safeStatus
            map["pbfDiscountPercent"] = if (safeStatus == "DISCOUNTED") safePercent(med.pbfDiscountPercent, 95.0) else 0.0
            map["pbfHnaPerUnit"] = med.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)
            map["pbfDiscountSupplier"] = med.pbfDiscountSupplier.trim().take(100)
            map["pbfDiscountUpdatedAtMillis"] = med.pbfDiscountUpdatedAtMillis.coerceAtLeast(0L)
        }
        return map
    }

    fun buildMovementCreateMap(
        warehouseId: String,
        memberUids: List<String>,
        medicineId: String,
        medicineName: String,
        delta: Int,
        reason: String,
        batchNumber: String,
        actorUid: String,
        actorName: String
    ): Map<String, Any> {
        val nonZeroDelta = if (delta == 0) 1 else delta.coerceIn(-10_000_000, 10_000_000)
        return mapOf(
            "warehouseId" to warehouseId,
            "memberUids" to memberUids,
            "medicineId" to medicineId,
            "medicineName" to medicineName.trim().ifBlank { "Obat" }.take(120),
            "delta" to nonZeroDelta,
            "reason" to reason.trim().ifBlank { "Penyesuaian Stok" }.take(160),
            "batchNumber" to batchNumber.trim().take(60),
            "actorUid" to actorUid,
            "actorName" to safeName(actorName),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun buildInvoiceLineMap(
        medicineId: String,
        medicineName: String,
        quantity: Int,
        unit: String,
        buyPrice: Long,
        batchNumber: String,
        manufacturer: String,
        expiryDateMillis: Long,
        hnaPerUnit: Long = 0L,
        discountPercent: Double = 0.0,
        bonusQuantity: Int = 0,
        lineTotalPrinted: Long = 0L,
        priceIncludesPpn: Boolean = false
    ): Map<String, Any> {
        val map = linkedMapOf<String, Any>(
            "medicineId" to medicineId.take(128),
            "medicineName" to medicineName.trim().ifBlank { "Obat" }.take(120),
            "quantity" to quantity.coerceIn(1, 10_000_000),
            "unit" to unit.trim().ifBlank { "Box" }.take(30),
            "buyPrice" to buyPrice.coerceIn(0L, 1_000_000_000L),
            "batchNumber" to batchNumber.trim().take(60),
            "manufacturer" to manufacturer.trim().take(100),
            "expiryDateMillis" to expiryDateMillis.coerceAtLeast(0L)
        )
        if (hnaPerUnit > 0L) {
            map["hnaPerUnit"] = hnaPerUnit.coerceIn(0L, 1_000_000_000L)
        }
        val cleanDiscount = safePercent(discountPercent, 95.0)
        if (cleanDiscount > 0.0) {
            map["discountPercent"] = cleanDiscount
        }
        if (bonusQuantity > 0) {
            map["bonusQuantity"] = bonusQuantity.coerceIn(0, 10_000_000)
        }
        if (lineTotalPrinted > 0L) {
            map["lineTotalPrinted"] = lineTotalPrinted.coerceIn(0L, 1_000_000_000_000L)
        }
        if (priceIncludesPpn) {
            map["priceIncludesPpn"] = true
        }
        return map
    }

    fun buildInvoiceArchiveMap(
        warehouseId: String,
        memberUids: List<String>,
        invoiceNumber: String,
        supplierName: String,
        archivedLines: List<Map<String, Any>>,
        totalArchiveUnits: Int,
        totalArchiveAmount: Long,
        actorUid: String,
        actorName: String,
        invoiceDateIso: String = "",
        dueDateIso: String = "",
        statedTaxAmount: Long = 0L,
        statedGrandTotal: Long = 0L,
        ppnIncludedInLinePrices: Boolean = false,
        pageCount: Int = 1
    ): Map<String, Any> {
        val map = linkedMapOf<String, Any>(
            "warehouseId" to warehouseId,
            "memberUids" to memberUids,
            "invoiceNumber" to invoiceNumber,
            "supplierName" to supplierName,
            "totalItems" to archivedLines.size,
            "totalUnits" to totalArchiveUnits.coerceIn(1, 10_000_000),
            "totalAmount" to totalArchiveAmount.coerceIn(0L, 1_000_000_000_000L),
            "items" to archivedLines,
            "actorUid" to actorUid,
            "actorName" to safeName(actorName),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        invoiceDateIso.trim().take(20).takeIf { it.isNotEmpty() }?.let {
            map["invoiceDateIso"] = it
        }
        dueDateIso.trim().take(20).takeIf { it.isNotEmpty() }?.let {
            map["dueDateIso"] = it
        }
        if (statedTaxAmount > 0L) {
            map["statedTaxAmount"] = statedTaxAmount.coerceIn(0L, 1_000_000_000_000L)
        }
        if (statedGrandTotal > 0L) {
            map["statedGrandTotal"] = statedGrandTotal.coerceIn(0L, 1_000_000_000_000L)
        }
        if (ppnIncludedInLinePrices) {
            map["ppnIncludedInLinePrices"] = true
        }
        if (pageCount > 1) {
            map["pageCount"] = pageCount.coerceIn(1, 10)
        }
        return map
    }

    fun resolveInvoiceIntakeItems(
        validItems: List<InvoiceIntakeRequestItem>,
        currentCatalog: List<Medicine>
    ): List<InvoiceIntakeRequestItem> {
        return validItems.map { item ->
            val resolvedId = when {
                item.forceCreateNew -> null
                item.matchedMedicineId != null -> item.matchedMedicineId.takeIf { id ->
                    currentCatalog.any { it.id == id }
                }
                else -> MedicineMatcher.findBestMatch(item.name, item.manufacturer, currentCatalog)?.id
            }
            item.copy(matchedMedicineId = resolvedId)
        }
    }

    fun buildStarterMedicines(now: Long = System.currentTimeMillis()): List<Medicine> {
        fun daysFromNow(days: Long): Long = now + TimeUnit.DAYS.toMillis(days)
        return listOf(
            Medicine(
                barcode = "8992761001011",
                name = "Paracetamol 500mg",
                genericName = "Acetaminophen",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-01",
                buyPrice = 28_000L,
                stock = 48,
                minStock = 15,
                batchNumber = "PCM-2604A",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Kimia Farma",
                expiryDateMillis = daysFromNow(140),
                batches = listOf(
                    MedicineBatch("PCM-2604A", daysFromNow(140), 18),
                    MedicineBatch("PCM-2610B", daysFromNow(420), 30)
                )
            ),
            Medicine(
                barcode = "8993053002028",
                name = "Amoxicillin 500mg",
                genericName = "Amoxicillin Trihydrate",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak B-03",
                buyPrice = 52_000L,
                stock = 6,
                minStock = 15,
                batchNumber = "AMX-2601B",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Hexpharm Jaya",
                expiryDateMillis = daysFromNow(240)
            ),
            Medicine(
                barcode = "8991102003035",
                name = "Enervon-C Tablet",
                genericName = "Vitamin C + B Complex",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-02",
                buyPrice = 42_000L,
                stock = 35,
                minStock = 10,
                batchNumber = "EVC-2608C",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Darya-Varia",
                expiryDateMillis = daysFromNow(410)
            ),
            Medicine(
                barcode = "8994096004042",
                name = "OBH Combi Batuk 100ml",
                genericName = "Succus Liquiritiae",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak D-04",
                buyPrice = 14_000L,
                stock = 14,
                minStock = 8,
                batchNumber = "OBH-2511D",
                supplierName = "PT Combiphar Dist",
                manufacturer = "PT Combiphar",
                expiryDateMillis = daysFromNow(18)
            ),
            Medicine(
                barcode = "8992858005059",
                name = "Promag Tablet",
                genericName = "Hydrotalcite + Mg(OH)2",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-01",
                buyPrice = 24_000L,
                stock = 40,
                minStock = 12,
                batchNumber = "PMG-2607A",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Kalbe Farma",
                expiryDateMillis = daysFromNow(320)
            ),
            Medicine(
                barcode = "8999999006066",
                name = "Amoxicillin Dry Syrup 60ml",
                genericName = "Amoxicillin 125mg/5ml",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak E-02",
                buyPrice = 12_500L,
                stock = 19,
                minStock = 8,
                batchNumber = "AMS-2602F",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Kimia Farma",
                expiryDateMillis = daysFromNow(62)
            ),
            Medicine(
                barcode = "8993176007073",
                name = "Omeprazole 20mg",
                genericName = "Omeprazole",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-05",
                buyPrice = 34_000L,
                stock = 4,
                minStock = 10,
                batchNumber = "OMP-2603K",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Dexa Medica",
                expiryDateMillis = daysFromNow(280)
            ),
            Medicine(
                barcode = "8995022008080",
                name = "Cetirizine 10mg",
                genericName = "Cetirizine HCl",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak A-06",
                buyPrice = 19_000L,
                stock = 28,
                minStock = 10,
                batchNumber = "CTZ-2605H",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Phapros Tbk",
                expiryDateMillis = daysFromNow(390)
            ),
            Medicine(
                barcode = "8992745009097",
                name = "Sangobion Kapsul",
                genericName = "Ferrous Gluconate + Vit",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-04",
                buyPrice = 45_000L,
                stock = 22,
                minStock = 8,
                batchNumber = "SGB-2606M",
                supplierName = "PT Enseval Putera",
                manufacturer = "PT Merck Tbk",
                expiryDateMillis = daysFromNow(450)
            ),
            Medicine(
                barcode = "8991906010109",
                name = "Antasida Doen Syrup 60ml",
                genericName = "Al(OH)3 + Mg(OH)2",
                category = "Sirup",
                unit = "Botol",
                rackLocation = "Rak F-01",
                buyPrice = 5_500L,
                stock = 8,
                minStock = 5,
                batchNumber = "ANT-2412Z",
                supplierName = "PT Kimia Farma Trading",
                manufacturer = "PT Indofarma",
                expiryDateMillis = daysFromNow(-10)
            ),
            Medicine(
                barcode = "8998866011111",
                name = "Sanmol Forte 650mg",
                genericName = "Paracetamol 650mg",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak C-03",
                buyPrice = 31_000L,
                stock = 32,
                minStock = 10,
                batchNumber = "SNM-2609P",
                supplierName = "PT Bina San Prima",
                manufacturer = "PT Sanbe Farma",
                expiryDateMillis = daysFromNow(310)
            ),
            Medicine(
                barcode = "8997014012123",
                name = "Cefadroxil 500mg",
                genericName = "Cefadroxil Monohydrate",
                category = "Tablet/Kapsul",
                unit = "Box",
                rackLocation = "Rak B-07",
                buyPrice = 64_000L,
                stock = 9,
                minStock = 10,
                batchNumber = "CFD-2604W",
                supplierName = "PT Anugerah Argon",
                manufacturer = "PT Hexpharm Jaya",
                expiryDateMillis = daysFromNow(270)
            )
        )
    }
}
