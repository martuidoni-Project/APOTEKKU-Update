package com.example.data.repository

import com.example.data.local.cashier.CashierCalculations
import com.example.data.remote.InvoiceIntakeRequestItem
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.util.BatchFefoHelper
import com.example.util.MedicineMatcher
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

private data class InvoiceChunkResult(
    val count: Int,
    val createdMeds: List<Medicine>,
    val lines: List<Map<String, Any>>,
    val units: Int,
    val amount: Long
)

internal object FirestoreWarehouseInvoiceOps {

    private const val MAX_ITEMS_PER_CHUNK = 4

    suspend fun applyInvoiceIntake(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        memberUids: List<String>,
        invoiceNumber: String,
        supplierName: String,
        items: List<InvoiceIntakeRequestItem>,
        actorUid: String,
        actorName: String,
        invoiceDateIso: String? = null,
        dueDateIso: String? = null,
        statedTaxAmount: Long? = null,
        statedGrandTotal: Long? = null,
        ppnIncludedInLinePrices: Boolean = false,
        pageCount: Int = 1
    ): Result<Int> {
        var currentStage = "warehouses/$warehouseId/medicines [INIT]"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = FirestoreWarehouseMappers.sanitizeMemberUids(memberUids, activeUid)
            val validItems = items.filter { it.quantity > 0 && it.name.isNotBlank() }.take(40)
            if (validItems.isEmpty()) return Result.success(0)

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val invCol = db.collection("warehouses").document(warehouseId).collection("invoices")
            val cleanInv = invoiceNumber.trim().ifBlank { "BARU" }.take(60)
            val cleanInvoiceDateIso = invoiceDateIso?.trim().orEmpty().take(20)
            val cleanDueDateIso = dueDateIso?.trim().orEmpty().take(20)
            val cleanStatedTax = (statedTaxAmount ?: 0L).coerceIn(0L, 1_000_000_000_000L)
            val cleanStatedGrandTotal = (statedGrandTotal ?: 0L).coerceIn(0L, 1_000_000_000_000L)
            val cleanPageCount = pageCount.coerceIn(1, 10)

            currentStage = "warehouses/$warehouseId/medicines [READ_CATALOG]"
            val currentCatalog = medCol.whereArrayContains("memberUids", activeUid)
                .get()
                .await()
                .toObjects(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val catalogSuppliers = currentCatalog
                .flatMap { listOf(it.supplierName) + it.batches.map { b -> b.supplierName } }
                .filter { it.isNotBlank() }
            val cleanSupplier = MedicineMatcher.resolveCanonicalSupplierName(
                raw = supplierName,
                existingSuppliers = catalogSuppliers
            ).ifBlank { "Supplier Faktur" }.take(100)
            val movementReason = "Faktur $cleanInv • $cleanSupplier".take(160)

            val resolvedItems = FirestoreWarehouseMappers.resolveInvoiceIntakeItems(validItems, currentCatalog)
            val chunks = resolvedItems.chunked(MAX_ITEMS_PER_CHUNK)
            val newlyCreatedAcrossChunks = ArrayList<Medicine>()
            val archivedLines = ArrayList<Map<String, Any>>(resolvedItems.size)
            var totalArchiveUnits = 0
            var totalArchiveAmount = 0L
            var processedCount = 0

            val baseTimestamp = System.currentTimeMillis()
            var globalIdx = 0

            for ((chunkIndex, chunkItems) in chunks.withIndex()) {
                val startIdx = globalIdx
                currentStage = "warehouses/$warehouseId/medicines [CHUNK_${chunkIndex + 1}_OF_${chunks.size}]"

                val preparedChunk = chunkItems.map { item ->
                    if (item.matchedMedicineId != null || newlyCreatedAcrossChunks.isEmpty()) {
                        item
                    } else {
                        val earlierCreated = MedicineMatcher.findBestMatch(
                            item.name,
                            item.manufacturer,
                            newlyCreatedAcrossChunks
                        )
                        if (earlierCreated != null) item.copy(matchedMedicineId = earlierCreated.id) else item
                    }
                }

                val chunkResult = db.runTransaction { tx ->
                    val distinctMatchIds = preparedChunk.mapNotNull { it.matchedMedicineId }.distinct()
                    val liveMatchedMap = HashMap<String, Medicine>()
                    for (id in distinctMatchIds) {
                        val snap = tx.get(medCol.document(id))
                        val med = snap.takeIf { it.exists() }
                            ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (med != null) {
                            liveMatchedMap[id] = med
                        }
                    }

                    var localCount = 0
                    val newlyCreatedMap = HashMap<String, Pair<DocumentReference, Medicine>>()
                    val localLines = ArrayList<Map<String, Any>>(preparedChunk.size)
                    var localUnits = 0
                    var localAmount = 0L

                    preparedChunk.forEachIndexed { localIdx, item ->
                        val idx = startIdx + localIdx
                        val matchedMed = item.matchedMedicineId?.let { liveMatchedMap[it] }
                        val safeItemDisc = FirestoreWarehouseMappers.safePercent(item.pbfDiscountPercent, 95.0)
                        val safeItemHna = item.pbfHnaPerUnit.coerceIn(0L, 1_000_000_000L)

                        if (matchedMed != null) {
                            val incomingBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                            val newBuyPrice = if (item.buyPrice > 0L) item.buyPrice.coerceAtMost(1_000_000_000L) else matchedMed.buyPrice
                            val newSupplier = cleanSupplier.ifBlank { matchedMed.supplierName }.take(100)
                            val newManufacturer = item.manufacturer.trim().ifBlank { matchedMed.manufacturer }.take(100)
                            val batchAdded = BatchFefoHelper.addStockToBatches(
                                medicine = matchedMed,
                                addQty = item.quantity,
                                incomingBatchNumber = incomingBatch,
                                incomingExpiryMillis = item.expiryDateMillis,
                                incomingSupplierName = newSupplier,
                                incomingBuyPrice = newBuyPrice,
                                incomingInvoiceNumber = cleanInv,
                                incomingInvoiceDateIso = cleanInvoiceDateIso,
                                incomingDueDateIso = cleanDueDateIso
                            )

                            val updateFields = mutableMapOf<String, Any>(
                                "stock" to batchAdded.totalStock,
                                "batchNumber" to batchAdded.primaryBatchNumber,
                                "expiryDateMillis" to batchAdded.primaryExpiryMillis,
                                "batches" to BatchFefoHelper.toFirestoreBatchList(batchAdded.batches),
                                "buyPrice" to newBuyPrice,
                                "supplierName" to newSupplier,
                                "manufacturer" to newManufacturer,
                                "memberUids" to safeMembers,
                                "updatedByUid" to activeUid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                            val syncNow = System.currentTimeMillis()
                            var nextUnitsPerPack = matchedMed.unitsPerPack
                            var nextRetailUnitName = matchedMed.retailUnitName
                            var nextHasCustomRetail = matchedMed.hasCustomRetailPrice
                            var nextRetailSellPrice = matchedMed.retailSellPrice
                            if (item.retailUnitsPerPack > 1) {
                                val safeRetailCount = item.retailUnitsPerPack.coerceIn(1, 5000)
                                val safeRetailUnit = item.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                                updateFields["unitsPerPack"] = safeRetailCount
                                updateFields["retailUnitName"] = safeRetailUnit
                                nextUnitsPerPack = safeRetailCount
                                nextRetailUnitName = safeRetailUnit
                                if (matchedMed.unitsPerPack != safeRetailCount) {
                                    updateFields["hasCustomRetailPrice"] = false
                                    updateFields["retailSellPrice"] = 0L
                                    nextHasCustomRetail = false
                                    nextRetailSellPrice = 0L
                                }
                            }
                            var nextBuyDiscountPct = matchedMed.buyDiscountPercent
                            var nextPbfStatus = matchedMed.pbfDiscountStatus
                            var nextPbfDiscPct = matchedMed.pbfDiscountPercent
                            var nextPbfHna = matchedMed.pbfHnaPerUnit
                            var nextPbfSupplier = matchedMed.pbfDiscountSupplier
                            var nextPbfUpdatedAt = matchedMed.pbfDiscountUpdatedAtMillis
                            if (item.updatePbfDiscountMeta) {
                                val safeStatus = if (safeItemDisc > 0.0) "DISCOUNTED" else "NO_DISCOUNT"
                                updateFields["buyDiscountPercent"] = 0.0
                                updateFields["pbfDiscountStatus"] = safeStatus
                                updateFields["pbfDiscountPercent"] = safeItemDisc
                                updateFields["pbfHnaPerUnit"] = safeItemHna
                                updateFields["pbfDiscountSupplier"] = newSupplier
                                updateFields["pbfDiscountUpdatedAtMillis"] = syncNow
                                nextBuyDiscountPct = 0.0
                                nextPbfStatus = safeStatus
                                nextPbfDiscPct = safeItemDisc
                                nextPbfHna = safeItemHna
                                nextPbfSupplier = newSupplier
                                nextPbfUpdatedAt = syncNow
                            }
                            var nextSellPrice = matchedMed.sellPrice
                            var nextHasCustomSell = matchedMed.hasCustomSellPrice
                            var nextIncludeTax11 = matchedMed.includeTax11
                            var nextMarginPercent = matchedMed.marginPercent
                            var nextPricingUpdatedAt = matchedMed.pricingUpdatedAtMillis
                            val shouldSyncCashierTaxMode = item.updateCashierTaxMode ||
                                (matchedMed.pricingUpdatedAtMillis > 0L && matchedMed.includeTax11 != item.cashierIncludeTax11)
                            if (shouldSyncCashierTaxMode) {
                                nextIncludeTax11 = item.cashierIncludeTax11
                                nextMarginPercent = 10.0
                                nextHasCustomSell = false
                                nextBuyDiscountPct = 0.0
                                nextPricingUpdatedAt = syncNow
                            }
                            val resolvedFinalSellPrice = if (nextHasCustomSell && nextSellPrice > 0L) {
                                CashierCalculations.roundUpToCashStep(nextSellPrice)
                            } else {
                                CashierCalculations.suggestSellPrice(
                                    buyPrice = newBuyPrice,
                                    discountPercent = nextBuyDiscountPct,
                                    includeTax11 = nextIncludeTax11,
                                    marginPercent = nextMarginPercent
                                )
                            }.coerceIn(0L, 1_000_000_000L)
                            val resolvedFinalRetailPrice = if (nextUnitsPerPack <= 1) {
                                resolvedFinalSellPrice
                            } else if (nextHasCustomRetail && nextRetailSellPrice > 0L) {
                                CashierCalculations.roundUpToCashStep(nextRetailSellPrice)
                            } else {
                                CashierCalculations.suggestRetailPrice(resolvedFinalSellPrice, nextUnitsPerPack)
                            }.coerceIn(0L, 1_000_000_000L)

                            if (shouldSyncCashierTaxMode || item.retailUnitsPerPack > 1 || item.updatePbfDiscountMeta || resolvedFinalSellPrice > 0L) {
                                nextSellPrice = resolvedFinalSellPrice
                                nextRetailSellPrice = resolvedFinalRetailPrice
                                nextPricingUpdatedAt = syncNow
                                updateFields["includeTax11"] = nextIncludeTax11
                                updateFields["marginPercent"] = FirestoreWarehouseMappers.safePercent(nextMarginPercent, 500.0)
                                updateFields["hasCustomSellPrice"] = nextHasCustomSell
                                updateFields["sellPrice"] = resolvedFinalSellPrice
                                updateFields["buyDiscountPercent"] = FirestoreWarehouseMappers.safePercent(nextBuyDiscountPct, 95.0)
                                updateFields["unitsPerPack"] = nextUnitsPerPack.coerceIn(1, 5000)
                                updateFields["retailUnitName"] = nextRetailUnitName.trim().ifBlank { "Strip" }.take(24)
                                updateFields["hasCustomRetailPrice"] = nextHasCustomRetail
                                updateFields["retailSellPrice"] = resolvedFinalRetailPrice
                                updateFields["pricingUpdatedAtMillis"] = syncNow
                            }
                            tx.update(medCol.document(matchedMed.id), updateFields)
                            liveMatchedMap[matchedMed.id] = matchedMed.copy(
                                stock = batchAdded.totalStock,
                                batchNumber = batchAdded.primaryBatchNumber,
                                expiryDateMillis = batchAdded.primaryExpiryMillis,
                                batches = batchAdded.batches,
                                buyPrice = newBuyPrice,
                                supplierName = newSupplier,
                                manufacturer = newManufacturer,
                                sellPrice = nextSellPrice,
                                hasCustomSellPrice = nextHasCustomSell,
                                buyDiscountPercent = nextBuyDiscountPct,
                                includeTax11 = nextIncludeTax11,
                                marginPercent = nextMarginPercent,
                                unitsPerPack = nextUnitsPerPack,
                                retailUnitName = nextRetailUnitName,
                                hasCustomRetailPrice = nextHasCustomRetail,
                                retailSellPrice = nextRetailSellPrice,
                                pbfDiscountStatus = nextPbfStatus,
                                pbfDiscountPercent = nextPbfDiscPct,
                                pbfHnaPerUnit = nextPbfHna,
                                pbfDiscountSupplier = nextPbfSupplier,
                                pbfDiscountUpdatedAtMillis = nextPbfUpdatedAt,
                                pricingUpdatedAtMillis = nextPricingUpdatedAt
                            )

                            val movRef = movCol.document(FirestoreWarehouseMappers.generateOrderedMovementId(baseTimestamp + idx))
                            tx.set(
                                movRef,
                                FirestoreWarehouseMappers.buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = matchedMed.id,
                                    medicineName = matchedMed.name,
                                    delta = item.quantity,
                                    reason = movementReason,
                                    batchNumber = batchAdded.affectedBatchNumber,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                            localLines.add(
                                FirestoreWarehouseMappers.buildInvoiceLineMap(
                                    medicineId = matchedMed.id,
                                    medicineName = matchedMed.name,
                                    quantity = item.quantity,
                                    unit = item.unit.ifBlank { matchedMed.unit }.ifBlank { "Box" },
                                    buyPrice = newBuyPrice,
                                    batchNumber = batchAdded.affectedBatchNumber,
                                    manufacturer = newManufacturer,
                                    expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis,
                                    hnaPerUnit = safeItemHna,
                                    discountPercent = safeItemDisc,
                                    bonusQuantity = item.bonusQuantity,
                                    lineTotalPrinted = item.lineTotalPrinted,
                                    priceIncludesPpn = item.priceIncludesPpn
                                )
                            )
                            localUnits += item.quantity
                            localAmount += newBuyPrice * item.quantity.toLong()
                            localCount++
                        } else {
                            val existingInBatch = MedicineMatcher.findBestMatch(
                                item.name,
                                item.manufacturer,
                                newlyCreatedMap.values.map { it.second }
                            )
                            if (existingInBatch != null) {
                                val (existingRef, prevNewMed) = newlyCreatedMap.getValue(existingInBatch.id)
                                val incomingBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                                val newBuyPrice = if (item.buyPrice > 0L) item.buyPrice.coerceAtMost(1_000_000_000L) else prevNewMed.buyPrice
                                val batchAdded = BatchFefoHelper.addStockToBatches(
                                    medicine = prevNewMed,
                                    addQty = item.quantity,
                                    incomingBatchNumber = incomingBatch,
                                    incomingExpiryMillis = item.expiryDateMillis,
                                    incomingSupplierName = cleanSupplier,
                                    incomingBuyPrice = newBuyPrice,
                                    incomingInvoiceNumber = cleanInv,
                                    incomingInvoiceDateIso = cleanInvoiceDateIso,
                                    incomingDueDateIso = cleanDueDateIso
                                )
                                val updatedNewMed = prevNewMed.copy(
                                    stock = batchAdded.totalStock,
                                    batchNumber = batchAdded.primaryBatchNumber,
                                    expiryDateMillis = batchAdded.primaryExpiryMillis,
                                    batches = batchAdded.batches,
                                    buyPrice = newBuyPrice
                                )
                                tx.set(existingRef, FirestoreWarehouseMappers.buildMedicineCreateMap(warehouseId, safeMembers, updatedNewMed, activeUid))
                                newlyCreatedMap[existingInBatch.id] = existingRef to updatedNewMed

                                val movRef = movCol.document(FirestoreWarehouseMappers.generateOrderedMovementId(baseTimestamp + idx))
                                tx.set(
                                    movRef,
                                    FirestoreWarehouseMappers.buildMovementCreateMap(
                                        warehouseId = warehouseId,
                                        memberUids = safeMembers,
                                        medicineId = existingInBatch.id,
                                        medicineName = updatedNewMed.name,
                                        delta = item.quantity,
                                        reason = movementReason,
                                        batchNumber = batchAdded.affectedBatchNumber,
                                        actorUid = activeUid,
                                        actorName = actorName
                                    )
                                )
                                localLines.add(
                                    FirestoreWarehouseMappers.buildInvoiceLineMap(
                                        medicineId = existingInBatch.id,
                                        medicineName = updatedNewMed.name,
                                        quantity = item.quantity,
                                        unit = item.unit.ifBlank { updatedNewMed.unit }.ifBlank { "Box" },
                                        buyPrice = newBuyPrice,
                                        batchNumber = batchAdded.affectedBatchNumber,
                                        manufacturer = updatedNewMed.manufacturer,
                                        expiryDateMillis = item.expiryDateMillis ?: batchAdded.primaryExpiryMillis,
                                        hnaPerUnit = safeItemHna,
                                        discountPercent = safeItemDisc,
                                        bonusQuantity = item.bonusQuantity,
                                        lineTotalPrinted = item.lineTotalPrinted,
                                        priceIncludesPpn = item.priceIncludesPpn
                                    )
                                )
                                localUnits += item.quantity
                                localAmount += newBuyPrice * item.quantity.toLong()
                                localCount++
                            } else {
                                val fallbackExpiry = item.expiryDateMillis?.takeIf { it > 0L }
                                    ?: (System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365))
                                val newBatch = item.batchNumber.trim().ifBlank { "FAK-$cleanInv" }.take(60)
                                val genBarcode = "899${(baseTimestamp % 1_000_000_000L).toString().padStart(9, '0')}$idx".take(64)
                                val cleanItemName = MedicineMatcher.formatCleanDisplayName(item.name).take(120)
                                val cleanManufacturer = item.manufacturer.trim().take(100)
                                val resolvedCategory = BatchFefoHelper.inferCategory(cleanItemName, item.category)
                                val initialQty = item.quantity.coerceIn(0, 10_000_000)
                                val newBuyPrice = item.buyPrice.coerceIn(0L, 1_000_000_000L)
                                val newMedRef = medCol.document()
                                val newSyncNow = System.currentTimeMillis()
                                val newSafeRetailCount = item.retailUnitsPerPack.coerceIn(1, 5000)
                                val newSafeRetailUnit = item.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                                val newIncludeTax11 = if (item.updateCashierTaxMode) item.cashierIncludeTax11 else true
                                val newComputedSellPrice = CashierCalculations.suggestSellPrice(
                                    buyPrice = newBuyPrice,
                                    discountPercent = 0.0,
                                    includeTax11 = newIncludeTax11,
                                    marginPercent = CashierCalculations.DEFAULT_MARGIN_PERCENT
                                ).coerceIn(0L, 1_000_000_000L)
                                val newComputedRetailPrice = if (newSafeRetailCount > 1) {
                                    CashierCalculations.suggestRetailPrice(newComputedSellPrice, newSafeRetailCount)
                                } else {
                                    newComputedSellPrice
                                }.coerceIn(0L, 1_000_000_000L)
                                val newMed = Medicine(
                                    id = newMedRef.id,
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    barcode = genBarcode,
                                    name = cleanItemName,
                                    genericName = cleanItemName,
                                    category = resolvedCategory,
                                    unit = item.unit.trim().ifBlank { "Box" }.take(30),
                                    rackLocation = "Rak Penerimaan",
                                    buyPrice = newBuyPrice,
                                    stock = initialQty,
                                    minStock = 0,
                                    batchNumber = newBatch,
                                    supplierName = cleanSupplier,
                                    manufacturer = cleanManufacturer,
                                    expiryDateMillis = fallbackExpiry,
                                    batches = listOf(
                                        MedicineBatch(
                                            batchNumber = newBatch,
                                            expiryDateMillis = fallbackExpiry,
                                            stock = initialQty,
                                            supplierName = cleanSupplier,
                                            buyPrice = newBuyPrice,
                                            invoiceNumber = cleanInv,
                                            invoiceDateIso = cleanInvoiceDateIso,
                                            dueDateIso = cleanDueDateIso
                                        )
                                    ),
                                    sellPrice = newComputedSellPrice,
                                    hasCustomSellPrice = false,
                                    buyDiscountPercent = 0.0,
                                    includeTax11 = newIncludeTax11,
                                    marginPercent = CashierCalculations.DEFAULT_MARGIN_PERCENT,
                                    unitsPerPack = if (newSafeRetailCount > 1) newSafeRetailCount else 1,
                                    retailUnitName = newSafeRetailUnit,
                                    retailSellPrice = newComputedRetailPrice,
                                    hasCustomRetailPrice = false,
                                    pbfDiscountStatus = if (item.updatePbfDiscountMeta) {
                                        if (safeItemDisc > 0.0) "DISCOUNTED" else "NO_DISCOUNT"
                                    } else {
                                        "UNRECORDED"
                                    },
                                    pbfDiscountPercent = if (item.updatePbfDiscountMeta) safeItemDisc else 0.0,
                                    pbfHnaPerUnit = if (item.updatePbfDiscountMeta) safeItemHna else 0L,
                                    pbfDiscountSupplier = if (item.updatePbfDiscountMeta) cleanSupplier else "",
                                    pbfDiscountUpdatedAtMillis = if (item.updatePbfDiscountMeta) newSyncNow else 0L,
                                    pricingUpdatedAtMillis = if (item.updateCashierTaxMode || newComputedSellPrice > 0L) newSyncNow else 0L,
                                    updatedByUid = activeUid
                                )
                                tx.set(newMedRef, FirestoreWarehouseMappers.buildMedicineCreateMap(warehouseId, safeMembers, newMed, activeUid))
                                newlyCreatedMap[newMedRef.id] = newMedRef to newMed
                                val movRef = movCol.document(FirestoreWarehouseMappers.generateOrderedMovementId(baseTimestamp + idx))
                                tx.set(
                                    movRef,
                                    FirestoreWarehouseMappers.buildMovementCreateMap(
                                        warehouseId = warehouseId,
                                        memberUids = safeMembers,
                                        medicineId = newMedRef.id,
                                        medicineName = newMed.name,
                                        delta = item.quantity,
                                        reason = movementReason,
                                        batchNumber = newBatch,
                                        actorUid = activeUid,
                                        actorName = actorName
                                    )
                                )
                                localLines.add(
                                    FirestoreWarehouseMappers.buildInvoiceLineMap(
                                        medicineId = newMedRef.id,
                                        medicineName = newMed.name,
                                        quantity = item.quantity,
                                        unit = newMed.unit,
                                        buyPrice = newBuyPrice,
                                        batchNumber = newBatch,
                                        manufacturer = cleanManufacturer,
                                        expiryDateMillis = fallbackExpiry,
                                        hnaPerUnit = safeItemHna,
                                        discountPercent = safeItemDisc,
                                        bonusQuantity = item.bonusQuantity,
                                        lineTotalPrinted = item.lineTotalPrinted,
                                        priceIncludesPpn = item.priceIncludesPpn
                                    )
                                )
                                localUnits += item.quantity
                                localAmount += newBuyPrice * item.quantity.toLong()
                                localCount++
                            }
                        }
                    }

                    InvoiceChunkResult(
                        count = localCount,
                        createdMeds = newlyCreatedMap.values.map { it.second },
                        lines = localLines,
                        units = localUnits,
                        amount = localAmount
                    )
                }.await()

                newlyCreatedAcrossChunks.addAll(chunkResult.createdMeds)
                archivedLines.addAll(chunkResult.lines)
                totalArchiveUnits += chunkResult.units
                totalArchiveAmount += chunkResult.amount
                processedCount += chunkResult.count
                globalIdx += chunkItems.size
            }

            if (archivedLines.isNotEmpty()) {
                currentStage = "warehouses/$warehouseId/invoices [ARCHIVE]"
                val invRef = invCol.document(FirestoreWarehouseMappers.generateOrderedMovementId())
                invRef.set(
                    FirestoreWarehouseMappers.buildInvoiceArchiveMap(
                        warehouseId = warehouseId,
                        memberUids = safeMembers,
                        invoiceNumber = cleanInv,
                        supplierName = cleanSupplier,
                        archivedLines = archivedLines,
                        totalArchiveUnits = totalArchiveUnits,
                        totalArchiveAmount = totalArchiveAmount,
                        actorUid = activeUid,
                        actorName = actorName,
                        invoiceDateIso = cleanInvoiceDateIso,
                        dueDateIso = cleanDueDateIso,
                        statedTaxAmount = cleanStatedTax,
                        statedGrandTotal = cleanStatedGrandTotal,
                        ppnIncludedInLinePrices = ppnIncludedInLinePrices,
                        pageCount = cleanPageCount
                    )
                ).await()
            }

            Result.success(processedCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentStage)
            Result.failure(e)
        }
    }

    suspend fun setInvoicePaidStatus(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        invoiceId: String,
        isPaid: Boolean
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/invoices/$invoiceId"
        return try {
            requireUserId()
            require(invoiceId.isNotBlank()) { "ID faktur tidak valid." }
            val paidAt = if (isPaid) System.currentTimeMillis() else 0L
            db.collection("warehouses")
                .document(warehouseId)
                .collection("invoices")
                .document(invoiceId)
                .update(
                    mapOf(
                        "isPaid" to isPaid,
                        "paidAtMillis" to paidAt,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
