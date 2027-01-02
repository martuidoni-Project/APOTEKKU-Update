package com.example.data.repository

import android.util.Log
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CloudPriceSyncItem
import com.example.data.local.cashier.CloudPriceSyncResult
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.data.remote.MultiScanOutItem
import com.example.data.remote.OperationType
import com.example.data.remote.StockOpnameEntry
import com.example.data.remote.handleFirestoreError
import com.example.util.BatchFefoHelper
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

internal object FirestoreWarehouseMaintenanceOps {

    private const val MAX_ITEMS_PER_TX_CHUNK = 4
    private const val MAX_BATCH_DELETES_PER_CHUNK = 12

    suspend fun applyStockOpname(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        memberUids: List<String>,
        entries: List<StockOpnameEntry>,
        note: String,
        actorUid: String,
        actorName: String
    ): Result<Int> {
        var currentStage = "warehouses/$warehouseId/medicines [OPNAME_INIT]"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = FirestoreWarehouseMappers.sanitizeMemberUids(memberUids, activeUid)
            val distinctEntries = entries.associateBy { it.medicineId }.values.toList().take(150)
            if (distinctEntries.isEmpty()) return Result.success(0)

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val cleanNote = note.trim().ifBlank { "Stock Opname Rak" }
            val chunks = distinctEntries.chunked(MAX_ITEMS_PER_TX_CHUNK)
            val baseTs = System.currentTimeMillis()
            var globalIdx = 0
            var totalAdjusted = 0

            for ((chunkIndex, chunkEntries) in chunks.withIndex()) {
                val startIdx = globalIdx
                currentStage = "warehouses/$warehouseId/medicines [OPNAME_CHUNK_${chunkIndex + 1}_OF_${chunks.size}]"
                val adjustedInChunk = db.runTransaction { tx ->
                    val liveMedicines = LinkedHashMap<String, Medicine>(chunkEntries.size)
                    for (entry in chunkEntries) {
                        val snap = tx.get(medCol.document(entry.medicineId))
                        val med = snap.takeIf { it.exists() }
                            ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (med != null) {
                            liveMedicines[entry.medicineId] = med
                        }
                    }

                    var updatedCount = 0
                    chunkEntries.forEachIndexed { localIdx, entry ->
                        val idx = startIdx + localIdx
                        val med = liveMedicines[entry.medicineId] ?: return@forEachIndexed
                        val normalizedBatches = BatchFefoHelper.normalizeBatches(med)
                        val currentStock = normalizedBatches.sumOf { it.stock }
                        val targetStock = entry.physicalStock.coerceIn(0, 10_000_000)
                        val diff = targetStock - currentStock
                        if (diff == 0) return@forEachIndexed

                        val medForOp = med.copy(batches = normalizedBatches, stock = currentStock)
                        val updatedBatches: List<MedicineBatch>
                        val finalStock: Int
                        val finalBatch: String
                        val finalExpiry: Long
                        val batchLabel: String

                        if (diff > 0) {
                            val added = BatchFefoHelper.addStockToBatches(
                                medicine = medForOp,
                                addQty = diff,
                                incomingBatchNumber = medForOp.batchNumber,
                                incomingExpiryMillis = medForOp.expiryDateMillis,
                                incomingSupplierName = medForOp.supplierName,
                                incomingBuyPrice = medForOp.buyPrice
                            )
                            updatedBatches = added.batches
                            finalStock = added.totalStock
                            finalBatch = added.primaryBatchNumber
                            finalExpiry = added.primaryExpiryMillis
                            batchLabel = added.affectedBatchNumber
                        } else {
                            val deducted = BatchFefoHelper.deductFefo(
                                medicine = medForOp,
                                deductQty = -diff
                            )
                            updatedBatches = deducted.batches
                            finalStock = deducted.totalStock
                            finalBatch = deducted.primaryBatchNumber
                            finalExpiry = deducted.primaryExpiryMillis
                            batchLabel = deducted.movementBatchLabel
                        }

                        val actualDelta = finalStock - currentStock
                        if (actualDelta != 0) {
                            tx.update(
                                medCol.document(med.id),
                                mapOf(
                                    "stock" to finalStock,
                                    "batchNumber" to finalBatch,
                                    "expiryDateMillis" to finalExpiry,
                                    "batches" to BatchFefoHelper.toFirestoreBatchList(updatedBatches),
                                    "memberUids" to safeMembers,
                                    "updatedByUid" to activeUid,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            val movRef = movCol.document(FirestoreWarehouseMappers.generateOrderedMovementId(baseTs + idx))
                            tx.set(
                                movRef,
                                FirestoreWarehouseMappers.buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = med.id,
                                    medicineName = med.name,
                                    delta = actualDelta,
                                    reason = "Opname ${med.rackLocation}: $cleanNote".take(160),
                                    batchNumber = batchLabel,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                            updatedCount++
                        }
                    }
                    updatedCount
                }.await()
                totalAdjusted += adjustedInChunk
                globalIdx += chunkEntries.size
            }

            Result.success(totalAdjusted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentStage)
            Result.failure(e)
        }
    }

    suspend fun applyMultiItemDeduction(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        memberUids: List<String>,
        items: List<MultiScanOutItem>,
        reason: String,
        actorUid: String,
        actorName: String
    ): Result<List<Medicine>> {
        var currentStage = "warehouses/$warehouseId/medicines [MULTI_OUT_INIT]"
        return try {
            val activeUid = requireUserId()
            check(activeUid == actorUid) { "Sesi akun berubah." }
            val safeMembers = FirestoreWarehouseMappers.sanitizeMemberUids(memberUids, activeUid)
            val groupedQty = LinkedHashMap<String, Int>()
            for (item in items) {
                if (item.medicineId.isNotBlank() && item.quantity > 0) {
                    groupedQty[item.medicineId] = (groupedQty[item.medicineId] ?: 0) + item.quantity
                }
            }
            val validEntries = groupedQty.entries.toList().take(80)
            if (validEntries.isEmpty()) return Result.success(emptyList())

            val medCol = db.collection("warehouses").document(warehouseId).collection("medicines")
            val movCol = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val cleanReason = reason.trim().ifBlank { "Scan Keluar Multi-Item" }.take(160)
            val chunks = validEntries.chunked(MAX_ITEMS_PER_TX_CHUNK)
            val allUpdated = ArrayList<Medicine>(validEntries.size)
            val baseTs = System.currentTimeMillis()
            var globalIdx = 0

            for ((chunkIndex, chunkEntries) in chunks.withIndex()) {
                val startIdx = globalIdx
                currentStage = "warehouses/$warehouseId/medicines [MULTI_OUT_CHUNK_${chunkIndex + 1}_OF_${chunks.size}]"
                val chunkUpdated = db.runTransaction { tx ->
                    val liveMedicines = LinkedHashMap<String, Medicine>(chunkEntries.size)
                    for (entry in chunkEntries) {
                        val snap = tx.get(medCol.document(entry.key))
                        val med = snap.takeIf { it.exists() }
                            ?.toObject(Medicine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (med != null) {
                            liveMedicines[entry.key] = med
                        }
                    }

                    val resultList = ArrayList<Medicine>(chunkEntries.size)
                    chunkEntries.forEachIndexed { localIdx, entry ->
                        val idx = startIdx + localIdx
                        val med = liveMedicines[entry.key] ?: return@forEachIndexed
                        val normalized = BatchFefoHelper.normalizeBatches(med)
                        val medForOp = med.copy(batches = normalized, stock = normalized.sumOf { it.stock })
                        val deducted = BatchFefoHelper.deductFefo(
                            medicine = medForOp,
                            deductQty = entry.value
                        )
                        if (deducted.actualDelta != 0) {
                            tx.update(
                                medCol.document(med.id),
                                mapOf(
                                    "stock" to deducted.totalStock,
                                    "batchNumber" to deducted.primaryBatchNumber,
                                    "expiryDateMillis" to deducted.primaryExpiryMillis,
                                    "batches" to BatchFefoHelper.toFirestoreBatchList(deducted.batches),
                                    "memberUids" to safeMembers,
                                    "updatedByUid" to activeUid,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            val movRef = movCol.document(FirestoreWarehouseMappers.generateOrderedMovementId(baseTs + idx))
                            tx.set(
                                movRef,
                                FirestoreWarehouseMappers.buildMovementCreateMap(
                                    warehouseId = warehouseId,
                                    memberUids = safeMembers,
                                    medicineId = med.id,
                                    medicineName = med.name,
                                    delta = deducted.actualDelta,
                                    reason = cleanReason,
                                    batchNumber = deducted.movementBatchLabel,
                                    actorUid = activeUid,
                                    actorName = actorName
                                )
                            )
                            resultList.add(
                                med.copy(
                                    stock = deducted.totalStock,
                                    batchNumber = deducted.primaryBatchNumber,
                                    expiryDateMillis = deducted.primaryExpiryMillis,
                                    batches = deducted.batches,
                                    memberUids = safeMembers,
                                    updatedByUid = activeUid
                                )
                            )
                        }
                    }
                    resultList
                }.await()
                allUpdated.addAll(chunkUpdated)
                globalIdx += chunkEntries.size
            }

            Result.success(allUpdated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentStage)
            Result.failure(e)
        }
    }

    suspend fun updateMedicinePricingAndRetail(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        medicineId: String,
        buyDiscountPercent: Double,
        includeTax11: Boolean,
        marginPercent: Double,
        sellPrice: Long,
        hasCustomSellPrice: Boolean,
        unitsPerPack: Int,
        retailUnitName: String,
        retailSellPrice: Long,
        hasCustomRetailPrice: Boolean
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            require(warehouseId.isNotBlank() && medicineId.isNotBlank()) { "Data obat tidak valid." }
            val now = System.currentTimeMillis()
            val payload = mapOf<String, Any>(
                "buyDiscountPercent" to FirestoreWarehouseMappers.safePercent(buyDiscountPercent, 95.0),
                "includeTax11" to includeTax11,
                "marginPercent" to FirestoreWarehouseMappers.safePercent(marginPercent, 500.0),
                "sellPrice" to sellPrice.coerceIn(0L, 1_000_000_000L),
                "hasCustomSellPrice" to hasCustomSellPrice,
                "unitsPerPack" to unitsPerPack.coerceIn(1, 5000),
                "retailUnitName" to retailUnitName.trim().ifBlank { "Strip" }.take(24),
                "retailSellPrice" to retailSellPrice.coerceIn(0L, 1_000_000_000L),
                "hasCustomRetailPrice" to hasCustomRetailPrice,
                "pricingUpdatedAtMillis" to now,
                "updatedByUid" to activeUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("warehouses").document(warehouseId)
                .collection("medicines").document(medicineId)
                .update(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMedicinePbfDiscountStatus(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        medicineId: String,
        status: String,
        discountPercent: Double,
        hnaPerUnit: Long? = null,
        supplierName: String? = null,
        resetManualBuyDiscount: Boolean = false,
        finalSellPrice: Long? = null,
        finalRetailSellPrice: Long? = null,
        finalMarginPercent: Double? = null
    ): Result<Unit> {
        val docPath = "warehouses/$warehouseId/medicines/$medicineId"
        return try {
            val activeUid = requireUserId()
            require(warehouseId.isNotBlank() && medicineId.isNotBlank()) { "Data obat tidak valid." }
            val normalizedStatus = when (status.uppercase()) {
                "DISCOUNTED" -> "DISCOUNTED"
                "NO_DISCOUNT" -> "NO_DISCOUNT"
                else -> "UNRECORDED"
            }
            val safeDisc = if (normalizedStatus == "DISCOUNTED") {
                FirestoreWarehouseMappers.safePercent(discountPercent, 95.0)
            } else {
                0.0
            }
            val now = System.currentTimeMillis()
            val payload = mutableMapOf<String, Any>(
                "pbfDiscountStatus" to normalizedStatus,
                "pbfDiscountPercent" to safeDisc,
                "pbfDiscountUpdatedAtMillis" to now,
                "updatedByUid" to activeUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (hnaPerUnit != null) {
                payload["pbfHnaPerUnit"] = hnaPerUnit.coerceIn(0L, 1_000_000_000L)
            }
            if (supplierName != null) {
                payload["pbfDiscountSupplier"] = supplierName.trim().take(100)
            }
            if (resetManualBuyDiscount) {
                payload["buyDiscountPercent"] = 0.0
            }
            if (finalSellPrice != null && finalRetailSellPrice != null) {
                payload["sellPrice"] = finalSellPrice.coerceIn(0L, 1_000_000_000L)
                payload["retailSellPrice"] = finalRetailSellPrice.coerceIn(0L, 1_000_000_000L)
                if (finalMarginPercent != null) {
                    payload["marginPercent"] = FirestoreWarehouseMappers.safePercent(finalMarginPercent, 500.0)
                }
                payload["pricingUpdatedAtMillis"] = now
            }
            db.collection("warehouses").document(warehouseId)
                .collection("medicines").document(medicineId)
                .update(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun batchSyncMedicinePricesToCloud(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        items: List<CloudPriceSyncItem>,
        onProgress: (processed: Int, total: Int) -> Unit
    ): Result<CloudPriceSyncResult> {
        val colPath = "warehouses/$warehouseId/medicines"
        val validIdRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        return try {
            val activeUid = requireUserId()
            require(warehouseId.isNotBlank()) { "Gudang belum aktif." }
            if (items.isEmpty()) {
                return Result.success(CloudPriceSyncResult(0, 0, 0))
            }

            val total = items.size
            val whRef = db.collection("warehouses").document(warehouseId)
            val colRef = whRef.collection("medicines")
            var processed = 0
            var syncedCount = 0
            var missingOrFailedCount = 0
            val sampleMissing = mutableListOf<String>()
            var membershipChecked = false
            var firstSingleError: FirebaseFirestoreException? = null

            suspend fun ensureWarehouseMembership() {
                if (membershipChecked) return
                val whSnap = whRef.get().await()
                val members = (whSnap.get("memberUids") as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                if (!whSnap.exists() || activeUid !in members) {
                    throw IllegalStateException(
                        "Akun Anda belum terdaftar sebagai anggota gudang ini. Masuk ulang atau gabung ulang ke gudang lalu coba lagi."
                    )
                }
                membershipChecked = true
            }

            suspend fun commitSubChunk(subItems: List<Pair<CloudPriceSyncItem, Map<String, Any>>>) {
                if (subItems.isEmpty()) return
                val batch = db.batch()
                subItems.forEach { (item, payload) ->
                    batch.update(colRef.document(item.medicineId.trim()), payload)
                }
                try {
                    batch.commit().await()
                    syncedCount += subItems.size
                    processed += subItems.size
                    onProgress(processed.coerceAtMost(total), total)
                } catch (batchErr: FirebaseFirestoreException) {
                    val isIsolatable = batchErr.code == FirebaseFirestoreException.Code.NOT_FOUND ||
                        batchErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                    if (!isIsolatable) throw batchErr

                    if (subItems.size == 1) {
                        val failedItem = subItems.first().first
                        if (firstSingleError == null) firstSingleError = batchErr
                        missingOrFailedCount++
                        processed++
                        if (sampleMissing.size < 5) sampleMissing.add(failedItem.medicineName)
                        Log.w(
                            "PriceCloudSync",
                            "Skipped medicineId=${failedItem.medicineId} (${batchErr.code}): ${batchErr.message}"
                        )
                        onProgress(processed.coerceAtMost(total), total)
                        if (syncedCount == 0 && missingOrFailedCount >= 8 &&
                            firstSingleError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                        ) {
                            throw IllegalStateException(
                                "Server menolak pembaruan harga (PERMISSION_DENIED). " +
                                    "Kemungkinan aturan Firestore di server belum diperbarui atau dokumen obat memiliki format lama/tidak sesuai. " +
                                    "Contoh: ${sampleMissing.joinToString(", ")}"
                            )
                        }
                        return
                    }

                    // A single deleted doc, legacy field, or missing memberUid causes Firestore rules
                    // to reject the entire WriteBatch with PERMISSION_DENIED. Verify membership once,
                    // then binary-split to commit all valid medicines in large batches.
                    if (syncedCount == 0) {
                        ensureWarehouseMembership()
                    }
                    val mid = subItems.size / 2
                    commitSubChunk(subItems.subList(0, mid))
                    commitSubChunk(subItems.subList(mid, subItems.size))
                }
            }

            val chunks = items.chunked(CashierCalculations.PRICE_SYNC_BATCH_SIZE)
            for (chunk in chunks) {
                val syncNow = System.currentTimeMillis()
                val validItems = mutableListOf<Pair<CloudPriceSyncItem, Map<String, Any>>>()
                for (item in chunk) {
                    val cleanId = item.medicineId.trim()
                    if (cleanId.isEmpty() || cleanId.length > 128 || !validIdRegex.matches(cleanId)) {
                        missingOrFailedCount++
                        if (sampleMissing.size < 5) sampleMissing.add(item.medicineName)
                        processed++
                        continue
                    }
                    val payload = mapOf<String, Any>(
                        "sellPrice" to item.sellPrice.coerceIn(0L, 1_000_000_000L),
                        "retailSellPrice" to item.retailSellPrice.coerceIn(0L, 1_000_000_000L),
                        "marginPercent" to FirestoreWarehouseMappers.safePercent(item.marginPercent, 500.0),
                        "pricingUpdatedAtMillis" to syncNow,
                        "updatedByUid" to activeUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    validItems.add(item to payload)
                }

                if (validItems.isNotEmpty()) {
                    commitSubChunk(validItems)
                } else {
                    onProgress(processed.coerceAtMost(total), total)
                }
            }

            if (syncedCount == 0 && missingOrFailedCount > 0 &&
                firstSingleError?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                return Result.failure(
                    IllegalStateException(
                        "Server menolak pembaruan harga (PERMISSION_DENIED) untuk seluruh $missingOrFailedCount barang yang dicek. " +
                            "Pastikan aturan Firestore di server sesuai dan dokumen obat tidak memiliki field di luar skema. " +
                            "Contoh: ${sampleMissing.joinToString(", ")}"
                    )
                )
            }

            Result.success(
                CloudPriceSyncResult(
                    syncedCount = syncedCount,
                    missingOrFailedCount = missingOrFailedCount,
                    totalCount = total,
                    sampleMissingNames = sampleMissing
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, colPath)
            Result.failure(e)
        }
    }

    suspend fun cleanupOldStockMovements(
        db: FirebaseFirestore,
        requireUserId: () -> String,
        warehouseId: String,
        uid: String,
        mode: MovementCleanupMode
    ): Result<Int> {
        val colPath = "warehouses/$warehouseId/stock_movements"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Sesi akun berubah." }
            val colRef = db.collection("warehouses").document(warehouseId).collection("stock_movements")
            val docs = colRef.whereArrayContains("memberUids", activeUid)
                .get()
                .await()
                .documents

            val refsToDelete = when (mode) {
                MovementCleanupMode.KEEP_LATEST_50 -> {
                    docs.sortedByDescending { doc ->
                        val created = doc.getTimestamp("createdAt")?.toDate()?.time
                        val updated = doc.getTimestamp("updatedAt")?.toDate()?.time
                        created ?: updated ?: 0L
                    }.drop(50).map { it.reference }
                }
                MovementCleanupMode.OLDER_THAN_30_DAYS -> {
                    val cutoffMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
                    docs.filter { doc ->
                        val ts = doc.getTimestamp("createdAt")?.toDate()?.time
                            ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                        ts != null && ts < cutoffMs
                    }.map { it.reference }
                }
            }

            if (refsToDelete.isEmpty()) {
                return Result.success(0)
            }

            refsToDelete.chunked(MAX_BATCH_DELETES_PER_CHUNK).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            Result.success(refsToDelete.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }
}
