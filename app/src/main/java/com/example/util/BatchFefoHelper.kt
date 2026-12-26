package com.example.util

import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import java.util.Calendar
import java.util.concurrent.TimeUnit

const val MAX_BATCHES_PER_MEDICINE = 10

data class BatchUpdateResult(
    val batches: List<MedicineBatch>,
    val totalStock: Int,
    val primaryBatchNumber: String,
    val primaryExpiryMillis: Long,
    val affectedBatchNumber: String
)

data class FefoDeductionSlice(
    val batchNumber: String,
    val expiryDateMillis: Long,
    val deductedQty: Int,
    val remainingQty: Int
)

data class FefoDeductionResult(
    val batches: List<MedicineBatch>,
    val totalStock: Int,
    val actualDelta: Int,
    val primaryBatchNumber: String,
    val primaryExpiryMillis: Long,
    val movementBatchLabel: String,
    val slices: List<FefoDeductionSlice>
)

data class BatchWithdrawalResult(
    val batches: List<MedicineBatch>,
    val totalStock: Int,
    val withdrawnQty: Int,
    val primaryBatchNumber: String,
    val primaryExpiryMillis: Long,
    val withdrawnBatchNumber: String
)

object BatchFefoHelper {

    const val CATEGORY_TABLET_KAPSUL = "Tablet/Kapsul"
    const val CATEGORY_SIRUP = "Sirup"
    const val CATEGORY_TETES = "Tetes"
    const val CATEGORY_SALEP = "Salep"

    val PHARMACY_CATEGORIES = listOf(
        CATEGORY_TABLET_KAPSUL,
        CATEGORY_SIRUP,
        CATEGORY_TETES,
        CATEGORY_SALEP
    )

    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val ML_VOLUME_REGEX = Regex("\\b\\d+\\s*ml\\b")

    private val SALEP_EXPLICIT_TOKENS = setOf(
        "salep", "salp", "slp", "zalf", "salf", "krim", "cream", "crm",
        "gel", "ointment", "ung", "unguentum", "topikal", "tube"
    )

    private val SALEP_BRAND_TOKENS = setOf(
        "kalpanax", "canesten", "bioplacenton", "fungiderm", "inerson",
        "counterpain", "thrombophob", "nebacetin", "hydrocortisone",
        "hidrokortison", "betamethasone", "betametason", "ketoconazole",
        "miconazole", "scabimite"
    )

    private val DROP_EXPLICIT_TOKENS = setOf(
        "tetes", "drop", "drops", "nasal"
    )

    private val DROP_BRAND_TOKENS = setOf(
        "insto", "rohto", "braito", "cendo", "erlamycetin",
        "otopain", "forumen", "iliadin", "breathy"
    )

    private val SYRUP_EXPLICIT_TOKENS = setOf(
        "sirup", "syrup", "syr", "susp", "suspensi", "eliksir", "botol", "btl"
    )

    private val TABLET_EXPLICIT_TOKENS = setOf(
        "tablet", "tab", "tbl", "kapsul", "kaps", "cap", "caps",
        "kaplet", "kapl", "kap", "pil", "puyer"
    )

    private fun tokenizeForCategory(text: String): Set<String> =
        text.lowercase()
            .split(NON_ALNUM_REGEX)
            .filter { it.isNotBlank() }
            .toSet()

    fun normalizeCategory(rawCategory: String?, fallbackName: String = ""): String {
        val trimmedRaw = rawCategory?.trim().orEmpty()
        val exactPreset = PHARMACY_CATEGORIES.firstOrNull { it.equals(trimmedRaw, ignoreCase = true) }
        if (exactPreset != null) return exactPreset

        if (trimmedRaw.isNotEmpty()) {
            val rawTokens = tokenizeForCategory(trimmedRaw)
            when {
                rawTokens.any { it in SALEP_EXPLICIT_TOKENS } -> return CATEGORY_SALEP
                rawTokens.any { it in DROP_EXPLICIT_TOKENS } -> return CATEGORY_TETES
                rawTokens.any { it in SYRUP_EXPLICIT_TOKENS } -> return CATEGORY_SIRUP
                rawTokens.any { it in TABLET_EXPLICIT_TOKENS } -> return CATEGORY_TABLET_KAPSUL
            }
        }
        return inferCategory(fallbackName, null)
    }

    fun inferCategory(name: String, rawCategory: String? = null): String {
        val trimmedRaw = rawCategory?.trim().orEmpty()
        val exactPreset = PHARMACY_CATEGORIES.firstOrNull { it.equals(trimmedRaw, ignoreCase = true) }
        if (exactPreset != null) return exactPreset

        if (trimmedRaw.isNotEmpty()) {
            val rawTokens = tokenizeForCategory(trimmedRaw)
            when {
                rawTokens.any { it in SALEP_EXPLICIT_TOKENS } -> return CATEGORY_SALEP
                rawTokens.any { it in DROP_EXPLICIT_TOKENS } -> return CATEGORY_TETES
                rawTokens.any { it in SYRUP_EXPLICIT_TOKENS } -> return CATEGORY_SIRUP
                rawTokens.any { it in TABLET_EXPLICIT_TOKENS } -> return CATEGORY_TABLET_KAPSUL
            }
        }

        val lower = name.lowercase()
        val nameTokens = tokenizeForCategory(lower)

        // Check explicit dosage form words first (so e.g. "Cendo Xitrol Salep Mata" -> Salep)
        if (nameTokens.any { it in SALEP_EXPLICIT_TOKENS }) {
            return CATEGORY_SALEP
        }
        if (nameTokens.any { it in DROP_EXPLICIT_TOKENS } ||
            "eye drop" in lower || "ear drop" in lower
        ) {
            return CATEGORY_TETES
        }
        if (nameTokens.any { it in SYRUP_EXPLICIT_TOKENS } ||
            "dry syrup" in lower || "dry syr" in lower ||
            ML_VOLUME_REGEX.containsMatchIn(lower)
        ) {
            return CATEGORY_SIRUP
        }
        if (nameTokens.any { it in DROP_BRAND_TOKENS }) {
            return CATEGORY_TETES
        }
        if (nameTokens.any { it in SALEP_BRAND_TOKENS }) {
            return CATEGORY_SALEP
        }

        return CATEGORY_TABLET_KAPSUL
    }

    fun normalizeBatches(medicine: Medicine): List<MedicineBatch> = normalizeBatches(
        batches = medicine.batches,
        fallbackBatch = medicine.batchNumber,
        fallbackExpiryMillis = medicine.expiryDateMillis,
        fallbackStock = medicine.stock,
        fallbackSupplier = medicine.supplierName,
        fallbackBuyPrice = medicine.buyPrice
    )

    fun normalizeBatches(
        batches: List<MedicineBatch>,
        fallbackBatch: String,
        fallbackExpiryMillis: Long,
        fallbackStock: Int,
        fallbackSupplier: String = "",
        fallbackBuyPrice: Long = 0L
    ): List<MedicineBatch> {
        val cleanFallbackBatch = fallbackBatch.trim().ifBlank { "BCH-01" }.take(60)
        val cleanFallbackExpiry = fallbackExpiryMillis.coerceAtLeast(1L)
        val cleanFallbackStock = fallbackStock.coerceIn(0, 10_000_000)
        val cleanFallbackSupplier = fallbackSupplier.trim().take(100)
        val cleanFallbackPrice = fallbackBuyPrice.coerceIn(0L, 1_000_000_000L)

        if (batches.isEmpty()) {
            return listOf(
                MedicineBatch(
                    batchNumber = cleanFallbackBatch,
                    expiryDateMillis = cleanFallbackExpiry,
                    stock = cleanFallbackStock,
                    supplierName = cleanFallbackSupplier,
                    buyPrice = cleanFallbackPrice
                )
            )
        }

        val grouped = LinkedHashMap<Triple<String, Long, String>, MedicineBatch>()
        for (raw in batches) {
            val bNum = raw.batchNumber.trim().ifBlank { cleanFallbackBatch }.take(60)
            val exp = raw.expiryDateMillis.coerceAtLeast(1L)
            val qty = raw.stock.coerceIn(0, 10_000_000)
            val sup = raw.supplierName.trim().ifBlank { cleanFallbackSupplier }.take(100)
            val supKey = MedicineMatcher.normalizeSupplierKey(sup)
            val price = (if (raw.buyPrice > 0L) raw.buyPrice else cleanFallbackPrice)
                .coerceIn(0L, 1_000_000_000L)
            val invNum = raw.invoiceNumber.trim().take(60)
            val invDate = raw.invoiceDateIso.trim().take(20)
            val dueDate = raw.dueDateIso.trim().take(20)
            val key = Triple(bNum.uppercase(), dayBucket(exp), supKey)
            val prev = grouped[key]
            grouped[key] = if (prev == null) {
                MedicineBatch(
                    batchNumber = bNum,
                    expiryDateMillis = exp,
                    stock = qty,
                    supplierName = sup,
                    buyPrice = price,
                    invoiceNumber = invNum,
                    invoiceDateIso = invDate,
                    dueDateIso = dueDate
                )
            } else {
                prev.copy(
                    expiryDateMillis = minOf(prev.expiryDateMillis, exp),
                    stock = (prev.stock + qty).coerceIn(0, 10_000_000),
                    supplierName = prev.supplierName.ifBlank { sup },
                    buyPrice = if (price > 0L) price else prev.buyPrice,
                    invoiceNumber = invNum.ifBlank { prev.invoiceNumber },
                    invoiceDateIso = invDate.ifBlank { prev.invoiceDateIso },
                    dueDateIso = dueDate.ifBlank { prev.dueDateIso }
                )
            }
        }

        val allSorted = grouped.values.sortedWith(
            compareBy<MedicineBatch>({ it.expiryDateMillis }, { it.batchNumber.uppercase() }, { MedicineMatcher.normalizeSupplierKey(it.supplierName) })
        )
        val activeOnly = allSorted.filter { it.stock > 0 }
        val result = if (activeOnly.isNotEmpty()) {
            capBatchCount(activeOnly)
        } else {
            val kept = allSorted.lastOrNull() ?: MedicineBatch(
                batchNumber = cleanFallbackBatch,
                expiryDateMillis = cleanFallbackExpiry,
                stock = 0,
                supplierName = cleanFallbackSupplier,
                buyPrice = cleanFallbackPrice
            )
            listOf(kept.copy(stock = 0))
        }
        return result
    }

    fun addStockToBatches(
        medicine: Medicine,
        addQty: Int,
        incomingBatchNumber: String? = null,
        incomingExpiryMillis: Long? = null,
        incomingSupplierName: String? = null,
        incomingBuyPrice: Long? = null,
        incomingInvoiceNumber: String? = null,
        incomingInvoiceDateIso: String? = null,
        incomingDueDateIso: String? = null
    ): BatchUpdateResult {
        val current = normalizeBatches(medicine)
        val primaryCurrent = current.first()
        val safeAdd = addQty.coerceIn(0, 10_000_000)
        val targetBatchNum = incomingBatchNumber?.trim()?.takeIf { it.isNotBlank() }?.take(60)
            ?: primaryCurrent.batchNumber
        val targetExpiry = incomingExpiryMillis?.takeIf { it > 0L }
            ?: primaryCurrent.expiryDateMillis
        val targetSupplier = incomingSupplierName?.trim()?.takeIf { it.isNotBlank() }?.take(100)
            ?: medicine.supplierName.trim().ifBlank { primaryCurrent.supplierName }.take(100)
        val targetBuyPrice = (incomingBuyPrice?.takeIf { it > 0L } ?: medicine.buyPrice)
            .coerceIn(0L, 1_000_000_000L)
        val targetInvoiceNum = incomingInvoiceNumber?.trim()?.take(60).orEmpty()
        val targetInvoiceDate = incomingInvoiceDateIso?.trim()?.take(20).orEmpty()
        val targetDueDate = incomingDueDateIso?.trim()?.take(20).orEmpty()

        val mutable = current.filter { it.stock > 0 }.toMutableList()
        val targetDay = dayBucket(targetExpiry)
        val targetSupKey = MedicineMatcher.normalizeSupplierKey(targetSupplier)
        val matchIdx = mutable.indexOfFirst {
            it.batchNumber.equals(targetBatchNum, ignoreCase = true) &&
                dayBucket(it.expiryDateMillis) == targetDay &&
                MedicineMatcher.normalizeSupplierKey(it.supplierName) == targetSupKey
        }

        if (matchIdx >= 0) {
            val prev = mutable[matchIdx]
            mutable[matchIdx] = prev.copy(
                stock = (prev.stock + safeAdd).coerceIn(0, 10_000_000),
                buyPrice = if (targetBuyPrice > 0L) targetBuyPrice else prev.buyPrice,
                invoiceNumber = targetInvoiceNum.ifBlank { prev.invoiceNumber },
                invoiceDateIso = targetInvoiceDate.ifBlank { prev.invoiceDateIso },
                dueDateIso = targetDueDate.ifBlank { prev.dueDateIso }
            )
        } else if (safeAdd > 0 || mutable.isEmpty()) {
            mutable.add(
                MedicineBatch(
                    batchNumber = targetBatchNum,
                    expiryDateMillis = targetExpiry,
                    stock = safeAdd,
                    supplierName = targetSupplier,
                    buyPrice = targetBuyPrice,
                    invoiceNumber = targetInvoiceNum,
                    invoiceDateIso = targetInvoiceDate,
                    dueDateIso = targetDueDate
                )
            )
        }

        val normalized = normalizeBatches(
            batches = mutable,
            fallbackBatch = targetBatchNum,
            fallbackExpiryMillis = targetExpiry,
            fallbackStock = safeAdd,
            fallbackSupplier = targetSupplier,
            fallbackBuyPrice = targetBuyPrice
        )
        val primary = normalized.first()
        return BatchUpdateResult(
            batches = normalized,
            totalStock = normalized.sumOf { it.stock }.coerceIn(0, 10_000_000),
            primaryBatchNumber = primary.batchNumber,
            primaryExpiryMillis = primary.expiryDateMillis,
            affectedBatchNumber = targetBatchNum
        )
    }

    fun previewFefoDeduction(medicine: Medicine, deductQty: Int): List<FefoDeductionSlice> {
        val current = normalizeBatches(medicine).filter { it.stock > 0 }
        var remaining = deductQty.coerceAtLeast(0)
        val slices = ArrayList<FefoDeductionSlice>()
        for (batch in current) {
            if (remaining <= 0) break
            val take = minOf(batch.stock, remaining)
            if (take > 0) {
                slices.add(
                    FefoDeductionSlice(
                        batchNumber = batch.batchNumber,
                        expiryDateMillis = batch.expiryDateMillis,
                        deductedQty = take,
                        remainingQty = batch.stock - take
                    )
                )
                remaining -= take
            }
        }
        return slices
    }

    fun deductFefo(medicine: Medicine, deductQty: Int): FefoDeductionResult {
        val current = normalizeBatches(medicine)
        val activeTotal = current.sumOf { it.stock }
        val targetDeduct = deductQty.coerceIn(0, activeTotal)

        if (targetDeduct == 0) {
            val primary = current.first()
            return FefoDeductionResult(
                batches = current,
                totalStock = activeTotal,
                actualDelta = 0,
                primaryBatchNumber = primary.batchNumber,
                primaryExpiryMillis = primary.expiryDateMillis,
                movementBatchLabel = primary.batchNumber,
                slices = emptyList()
            )
        }

        var remaining = targetDeduct
        val updated = ArrayList<MedicineBatch>(current.size)
        val slices = ArrayList<FefoDeductionSlice>()
        var lastDeductedBatch: MedicineBatch? = null

        for (batch in current) {
            if (batch.stock <= 0) continue
            if (remaining > 0) {
                val take = minOf(batch.stock, remaining)
                val leftover = batch.stock - take
                remaining -= take
                lastDeductedBatch = batch
                slices.add(
                    FefoDeductionSlice(
                        batchNumber = batch.batchNumber,
                        expiryDateMillis = batch.expiryDateMillis,
                        deductedQty = take,
                        remainingQty = leftover
                    )
                )
                if (leftover > 0) {
                    updated.add(batch.copy(stock = leftover))
                }
            } else {
                updated.add(batch)
            }
        }

        val finalBatches = if (updated.isNotEmpty()) {
            updated
        } else {
            val anchor = lastDeductedBatch ?: current.first()
            listOf(anchor.copy(stock = 0))
        }
        val primary = finalBatches.first()
        val batchLabel = formatDeductedBatchLabel(slices, primary.batchNumber)

        return FefoDeductionResult(
            batches = finalBatches,
            totalStock = finalBatches.sumOf { it.stock }.coerceIn(0, 10_000_000),
            actualDelta = -targetDeduct,
            primaryBatchNumber = primary.batchNumber,
            primaryExpiryMillis = primary.expiryDateMillis,
            movementBatchLabel = batchLabel,
            slices = slices
        )
    }

    fun withdrawSpecificBatch(
        medicine: Medicine,
        targetBatchNumber: String,
        targetExpiryMillis: Long
    ): BatchWithdrawalResult {
        val current = normalizeBatches(medicine)
        val cleanTarget = targetBatchNumber.trim()
        val targetDay = dayBucket(targetExpiryMillis)

        var idx = current.indexOfFirst {
            it.stock > 0 &&
                it.batchNumber.equals(cleanTarget, ignoreCase = true) &&
                dayBucket(it.expiryDateMillis) == targetDay
        }
        if (idx < 0) {
            idx = current.indexOfFirst {
                it.stock > 0 && it.batchNumber.equals(cleanTarget, ignoreCase = true)
            }
        }
        if (idx < 0) {
            val primary = current.first()
            return BatchWithdrawalResult(
                batches = current,
                totalStock = current.sumOf { it.stock },
                withdrawnQty = 0,
                primaryBatchNumber = primary.batchNumber,
                primaryExpiryMillis = primary.expiryDateMillis,
                withdrawnBatchNumber = primary.batchNumber
            )
        }

        val removed = current[idx]
        val remaining = current.filterIndexed { i, batch -> i != idx && batch.stock > 0 }
        val finalBatches = if (remaining.isNotEmpty()) {
            remaining
        } else {
            listOf(removed.copy(stock = 0))
        }
        val primary = finalBatches.first()
        return BatchWithdrawalResult(
            batches = finalBatches,
            totalStock = finalBatches.sumOf { it.stock }.coerceIn(0, 10_000_000),
            withdrawnQty = removed.stock,
            primaryBatchNumber = primary.batchNumber,
            primaryExpiryMillis = primary.expiryDateMillis,
            withdrawnBatchNumber = removed.batchNumber
        )
    }

    fun syncBatchesOnManualEdit(
        existingBatches: List<MedicineBatch>,
        existingFallbackBatch: String,
        existingFallbackExpiry: Long,
        existingFallbackStock: Int,
        editedMedicine: Medicine,
        existingFallbackSupplier: String = editedMedicine.supplierName,
        existingFallbackBuyPrice: Long = editedMedicine.buyPrice
    ): BatchUpdateResult {
        val normalizedExisting = normalizeBatches(
            batches = existingBatches,
            fallbackBatch = existingFallbackBatch,
            fallbackExpiryMillis = existingFallbackExpiry,
            fallbackStock = existingFallbackStock,
            fallbackSupplier = existingFallbackSupplier,
            fallbackBuyPrice = existingFallbackBuyPrice
        )
        val activeExistingCount = normalizedExisting.count { it.stock > 0 }
        if (activeExistingCount <= 1) {
            val single = MedicineBatch(
                batchNumber = editedMedicine.batchNumber.trim().ifBlank { "BCH-01" }.take(60),
                expiryDateMillis = editedMedicine.expiryDateMillis.coerceAtLeast(1L),
                stock = editedMedicine.stock.coerceIn(0, 10_000_000),
                supplierName = editedMedicine.supplierName.trim().take(100),
                buyPrice = editedMedicine.buyPrice.coerceIn(0L, 1_000_000_000L)
            )
            return BatchUpdateResult(
                batches = listOf(single),
                totalStock = single.stock,
                primaryBatchNumber = single.batchNumber,
                primaryExpiryMillis = single.expiryDateMillis,
                affectedBatchNumber = single.batchNumber
            )
        }

        val oldTotal = normalizedExisting.sumOf { it.stock }
        val targetTotal = editedMedicine.stock.coerceIn(0, 10_000_000)
        val tempMed = editedMedicine.copy(batches = normalizedExisting, stock = oldTotal)

        return when {
            targetTotal == oldTotal -> {
                val primary = normalizedExisting.first()
                BatchUpdateResult(
                    batches = normalizedExisting,
                    totalStock = oldTotal,
                    primaryBatchNumber = primary.batchNumber,
                    primaryExpiryMillis = primary.expiryDateMillis,
                    affectedBatchNumber = primary.batchNumber
                )
            }
            targetTotal > oldTotal -> {
                addStockToBatches(
                    medicine = tempMed,
                    addQty = targetTotal - oldTotal,
                    incomingBatchNumber = editedMedicine.batchNumber,
                    incomingExpiryMillis = editedMedicine.expiryDateMillis,
                    incomingSupplierName = editedMedicine.supplierName,
                    incomingBuyPrice = editedMedicine.buyPrice
                )
            }
            else -> {
                val res = deductFefo(tempMed, oldTotal - targetTotal)
                BatchUpdateResult(
                    batches = res.batches,
                    totalStock = res.totalStock,
                    primaryBatchNumber = res.primaryBatchNumber,
                    primaryExpiryMillis = res.primaryExpiryMillis,
                    affectedBatchNumber = res.movementBatchLabel
                )
            }
        }
    }

    fun toFirestoreBatchList(batches: List<MedicineBatch>): List<Map<String, Any>> {
        return batches.take(MAX_BATCHES_PER_MEDICINE).map { batch ->
            val map = linkedMapOf<String, Any>(
                "batchNumber" to batch.batchNumber.trim().ifBlank { "BCH-01" }.take(60),
                "expiryDateMillis" to batch.expiryDateMillis.coerceAtLeast(1L),
                "stock" to batch.stock.coerceIn(0, 10_000_000),
                "supplierName" to batch.supplierName.trim().take(100),
                "buyPrice" to batch.buyPrice.coerceIn(0L, 1_000_000_000L)
            )
            batch.invoiceNumber.trim().take(60).takeIf { it.isNotEmpty() }?.let {
                map["invoiceNumber"] = it
            }
            batch.invoiceDateIso.trim().take(20).takeIf { it.isNotEmpty() }?.let {
                map["invoiceDateIso"] = it
            }
            batch.dueDateIso.trim().take(20).takeIf { it.isNotEmpty() }?.let {
                map["dueDateIso"] = it
            }
            map
        }
    }

    private fun formatDeductedBatchLabel(
        slices: List<FefoDeductionSlice>,
        fallbackBatch: String
    ): String {
        if (slices.isEmpty()) return fallbackBatch.take(60)
        if (slices.size == 1) return slices.first().batchNumber.take(60)
        return slices.joinToString(", ") { "${it.batchNumber} (-${it.deductedQty})" }.take(60)
    }

    private fun capBatchCount(sortedBatches: List<MedicineBatch>): List<MedicineBatch> {
        if (sortedBatches.size <= MAX_BATCHES_PER_MEDICINE) return sortedBatches
        val head = sortedBatches.take(MAX_BATCHES_PER_MEDICINE - 1).toMutableList()
        val tail = sortedBatches.drop(MAX_BATCHES_PER_MEDICINE - 1)
        val anchor = tail.first()
        val mergedTail = MedicineBatch(
            batchNumber = anchor.batchNumber,
            expiryDateMillis = anchor.expiryDateMillis,
            stock = tail.sumOf { it.stock }.coerceIn(0, 10_000_000),
            supplierName = anchor.supplierName,
            buyPrice = anchor.buyPrice,
            invoiceNumber = anchor.invoiceNumber,
            invoiceDateIso = anchor.invoiceDateIso,
            dueDateIso = anchor.dueDateIso
        )
        head.add(mergedTail)
        return head
    }

    private fun dayBucket(millis: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val y = cal.get(Calendar.YEAR).toLong()
        val d = cal.get(Calendar.DAY_OF_YEAR).toLong()
        return y * 1000L + d
    }

    fun isSameCalendarDay(aMillis: Long, bMillis: Long): Boolean {
        return TimeUnit.MILLISECONDS.toDays(kotlin.math.abs(aMillis - bMillis)) <= 1L &&
            dayBucket(aMillis) == dayBucket(bMillis)
    }
}
