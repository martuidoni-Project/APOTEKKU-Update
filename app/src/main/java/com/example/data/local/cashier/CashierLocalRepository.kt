package com.example.data.local.cashier

import android.content.Context
import com.example.data.remote.Medicine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PricingBackupEntry(
    val medicineId: String = "",
    val barcode: String = "",
    val name: String = "",
    val buyDiscountPercent: Double = 0.0,
    val includeTax11: Boolean = true,
    val marginPercent: Double = CashierCalculations.DEFAULT_MARGIN_PERCENT,
    val sellPrice: Long = 0L,
    val hasCustomSellPrice: Boolean = false,
    val unitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val retailSellPrice: Long = 0L,
    val hasCustomRetailPrice: Boolean = false,
    val pbfDiscountStatus: String = "UNRECORDED",
    val pbfDiscountPercent: Double = 0.0,
    val pbfHnaPerUnit: Long = 0L,
    val pbfDiscountSupplier: String = "",
    val pbfDiscountUpdatedAtMillis: Long = 0L
)

@Serializable
data class PricingBackupPayload(
    val version: Int = 1,
    val warehouseId: String = "",
    val exportedAtMillis: Long = 0L,
    val entries: List<PricingBackupEntry> = emptyList()
)

@Serializable
private data class PendingInvoiceMetaRecord(
    val medicineName: String,
    val hnaPerUnit: Long = 0L,
    val discountPercent: Double = 0.0,
    val supplierName: String = "",
    val status: String = PbfDiscountStatus.NO_DISCOUNT.storageKey,
    val retailUnitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val updateDiscountMeta: Boolean = true
)

@Serializable
private data class PendingQueuesPayload(
    val invoiceMetaByName: Map<String, PendingInvoiceMetaRecord> = emptyMap(),
    val restoredById: Map<String, PricingBackupEntry> = emptyMap(),
    val restoredByName: Map<String, PricingBackupEntry> = emptyMap()
)

interface PendingQueueStore {
    fun load(): String?
    fun save(rawJson: String)
}

class SharedPreferencesPendingQueueStore(
    context: Context
) : PendingQueueStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): String? = prefs.getString(KEY_PAYLOAD, null)

    override fun save(rawJson: String) {
        prefs.edit().putString(KEY_PAYLOAD, rawJson).apply()
    }

    companion object {
        private const val PREFS_NAME = "apotekku_pending_cashier_meta_prefs"
        private const val KEY_PAYLOAD = "pending_queues_json"
    }
}

class CashierLocalRepository(
    private val dao: CashierDao,
    private val pendingQueueStore: PendingQueueStore? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // Prevents concurrent Firestore catalog syncs from overwriting a freshly saved retail price
    private val catalogMutex = Mutex()

    // Holds discount & retail metadata for brand-new invoice medicines until Firestore assigns their ID
    private val pendingNewItemDiscountMeta = ConcurrentHashMap<String, InvoicePbfDiscountMeta>()

    // Holds restored pricing entries for medicines that haven't synced into Room yet
    private val pendingRestoredById = ConcurrentHashMap<String, PricingBackupEntry>()
    private val pendingRestoredByName = ConcurrentHashMap<String, PricingBackupEntry>()

    init {
        restorePendingQueues()
    }

    private fun restorePendingQueues() {
        val raw = pendingQueueStore?.load()?.takeIf { it.isNotBlank() } ?: return
        runCatching {
            val payload = json.decodeFromString<PendingQueuesPayload>(raw)
            payload.invoiceMetaByName.forEach { (key, record) ->
                pendingNewItemDiscountMeta[key] = InvoicePbfDiscountMeta(
                    medicineId = null,
                    medicineName = record.medicineName,
                    hnaPerUnit = record.hnaPerUnit,
                    discountPercent = record.discountPercent,
                    supplierName = record.supplierName,
                    status = PbfDiscountStatus.fromStorageKey(record.status),
                    retailUnitsPerPack = record.retailUnitsPerPack.coerceAtLeast(1),
                    retailUnitName = record.retailUnitName.ifBlank { "Strip" },
                    updateDiscountMeta = record.updateDiscountMeta
                )
            }
            pendingRestoredById.putAll(payload.restoredById)
            pendingRestoredByName.putAll(payload.restoredByName)
        }
    }

    private fun persistPendingQueues() {
        val store = pendingQueueStore ?: return
        runCatching {
            val payload = PendingQueuesPayload(
                invoiceMetaByName = pendingNewItemDiscountMeta.mapValues { (_, entry) ->
                    PendingInvoiceMetaRecord(
                        medicineName = entry.medicineName,
                        hnaPerUnit = entry.hnaPerUnit,
                        discountPercent = entry.discountPercent,
                        supplierName = entry.supplierName,
                        status = entry.status.storageKey,
                        retailUnitsPerPack = entry.retailUnitsPerPack,
                        retailUnitName = entry.retailUnitName,
                        updateDiscountMeta = entry.updateDiscountMeta
                    )
                },
                restoredById = pendingRestoredById.toMap(),
                restoredByName = pendingRestoredByName.toMap()
            )
            store.save(json.encodeToString(payload))
        }
    }

    private fun normalizeNameKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun PricingBackupEntry.hasAnyCustomSetting(): Boolean =
        hasCustomSellPrice ||
            buyDiscountPercent > 0.0 ||
            !includeTax11 ||
            marginPercent != CashierCalculations.DEFAULT_MARGIN_PERCENT ||
            unitsPerPack > 1 ||
            hasCustomRetailPrice ||
            pbfDiscountStatus != PbfDiscountStatus.UNRECORDED.storageKey

    fun observeCatalogCache(warehouseId: String): Flow<List<CashierCatalogCacheEntity>> =
        dao.observeCatalog(warehouseId)

    suspend fun getCatalogProductsSnapshot(warehouseId: String): List<CashierProduct> =
        withContext(Dispatchers.IO) {
            if (warehouseId.isBlank()) return@withContext emptyList()
            catalogMutex.withLock {
                dao.getCatalogSnapshot(warehouseId).map { it.toCashierProduct() }
            }
        }

    suspend fun getCatalogProductById(medicineId: String): CashierProduct? =
        withContext(Dispatchers.IO) {
            if (medicineId.isBlank()) return@withContext null
            catalogMutex.withLock {
                dao.getCatalogItemById(medicineId)?.toCashierProduct()
            }
        }

    fun observeSales(warehouseId: String): Flow<List<CashierSaleRecord>> =
        dao.observeSales(warehouseId).map { list -> list.map { it.toDomain() } }

    fun observePendingSales(warehouseId: String): Flow<List<CashierSaleRecord>> =
        dao.observePendingSales(warehouseId).map { list -> list.map { it.toDomain() } }

    fun observeShiftHistory(warehouseId: String): Flow<List<CashierShiftReport>> =
        dao.observeShiftHistory(warehouseId).map { list ->
            list.map { entity ->
                CashierShiftReport(
                    id = entity.id,
                    closedAtMillis = entity.closedAtMillis,
                    cashierName = entity.cashierName,
                    transactionCount = entity.transactionCount,
                    totalUnitsSold = entity.totalUnitsSold,
                    totalRevenue = entity.totalRevenue,
                    cashRevenue = entity.cashRevenue,
                    nonCashRevenue = entity.nonCashRevenue,
                    syncMessage = entity.syncMessage
                )
            }
        }

    /**
     * Mirrors the online Firestore medicine catalog into Room so the cashier screen stays
     * blazingly fast and fully usable even with zero internet connection.
     * Preserves any custom pricing formula and retail/eceran configuration previously set.
     */
    suspend fun syncCatalogFromWarehouse(
        warehouseId: String,
        medicines: List<Medicine>
    ) = withContext(Dispatchers.IO) {
        if (warehouseId.isBlank() || medicines.isEmpty()) return@withContext
        catalogMutex.withLock {
            val existingById = dao.getCatalogSnapshot(warehouseId).associateBy { it.medicineId }
            val now = System.currentTimeMillis()
            var consumedAnyPending = false
            val entities = medicines
                .filter { it.id.isNotBlank() }
                .map { med ->
                    val prev = existingById[med.id]
                    val nameKey = normalizeNameKey(med.name)
                    val restored = if (prev == null) {
                        (pendingRestoredById.remove(med.id) ?: pendingRestoredByName.remove(nameKey))
                            ?.also { consumedAnyPending = true }
                    } else null

                    val hasCloudPricing = med.pricingUpdatedAtMillis > 0L
                    val hasCloudPbfMeta = med.pbfDiscountUpdatedAtMillis > 0L

                    val keepCustom = when {
                        hasCloudPricing -> med.hasCustomSellPrice
                        else -> restored?.hasCustomSellPrice ?: (prev != null && prev.hasCustomSellPrice)
                    }
                    val discPct = when {
                        hasCloudPricing -> med.buyDiscountPercent
                        else -> restored?.buyDiscountPercent ?: prev?.buyDiscountPercent ?: 0.0
                    }.coerceIn(0.0, 95.0)
                    val includeTax = when {
                        hasCloudPricing -> med.includeTax11
                        else -> restored?.includeTax11 ?: prev?.includeTax11 ?: true
                    }
                    val marginPct = when {
                        hasCloudPricing -> med.marginPercent
                        else -> restored?.marginPercent ?: prev?.marginPercent ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
                    }.coerceIn(0.0, 500.0)
                    val suggestedPackPrice = CashierCalculations.suggestSellPrice(
                        buyPrice = med.buyPrice,
                        discountPercent = discPct,
                        includeTax11 = includeTax,
                        marginPercent = marginPct
                    )
                    val finalPackPrice = if (keepCustom) {
                        val rawCustom = when {
                            hasCloudPricing -> med.sellPrice
                            else -> restored?.sellPrice ?: prev!!.sellPrice
                        }
                        rawCustom.coerceAtLeast(0L)
                    } else {
                        suggestedPackPrice
                    }
                    val pendingMeta = if (prev == null) {
                        pendingNewItemDiscountMeta.remove(nameKey)?.also { consumedAnyPending = true }
                    } else null
                    val metaRetailCount = pendingMeta?.retailUnitsPerPack?.takeIf { it > 1 }
                    val unitsPerPack = when {
                        hasCloudPricing -> med.unitsPerPack
                        med.unitsPerPack > 1 -> med.unitsPerPack
                        else -> metaRetailCount ?: restored?.unitsPerPack ?: prev?.unitsPerPack ?: 1
                    }.coerceAtLeast(1)
                    val retailUnitName = when {
                        hasCloudPricing -> med.retailUnitName
                        med.unitsPerPack > 1 -> med.retailUnitName
                        metaRetailCount != null -> pendingMeta.retailUnitName
                        else -> restored?.retailUnitName ?: prev?.retailUnitName
                    }
                        ?.trim()
                        ?.ifBlank { "Strip" }
                        ?: "Strip"
                    val keepCustomRetail = when {
                        hasCloudPricing -> med.hasCustomRetailPrice
                        med.unitsPerPack > 1 -> {
                            // Legacy cloud doc where invoice set unitsPerPack: keep local custom retail price if pack size didn't change
                            if (prev != null && prev.unitsPerPack == med.unitsPerPack) prev.hasCustomRetailPrice else false
                        }
                        metaRetailCount != null -> false
                        else -> restored?.hasCustomRetailPrice ?: (prev != null && prev.hasCustomRetailPrice)
                    }
                    val finalRetailPrice = if (keepCustomRetail) {
                        val rawRetail = when {
                            hasCloudPricing -> med.retailSellPrice
                            else -> restored?.retailSellPrice ?: prev!!.retailSellPrice
                        }
                        rawRetail.coerceAtLeast(0L)
                    } else if (unitsPerPack > 1) {
                        CashierCalculations.suggestRetailPrice(finalPackPrice, unitsPerPack)
                    } else {
                        0L
                    }
                    val pbfStatus = when {
                        hasCloudPbfMeta -> med.pbfDiscountStatus
                        else -> pendingMeta?.status?.storageKey
                            ?: restored?.pbfDiscountStatus
                            ?: prev?.pbfDiscountStatus
                            ?: PbfDiscountStatus.UNRECORDED.storageKey
                    }
                    val pbfDiscPct = when {
                        hasCloudPbfMeta -> med.pbfDiscountPercent
                        else -> pendingMeta?.discountPercent
                            ?: restored?.pbfDiscountPercent
                            ?: prev?.pbfDiscountPercent
                            ?: 0.0
                    }
                    val pbfHna = when {
                        hasCloudPbfMeta -> med.pbfHnaPerUnit
                        else -> pendingMeta?.hnaPerUnit
                            ?: restored?.pbfHnaPerUnit
                            ?: prev?.pbfHnaPerUnit
                            ?: 0L
                    }
                    val pbfSupplier = when {
                        hasCloudPbfMeta -> med.pbfDiscountSupplier
                        else -> pendingMeta?.supplierName
                            ?: restored?.pbfDiscountSupplier
                            ?: prev?.pbfDiscountSupplier.orEmpty()
                    }
                    val pbfUpdatedAt = when {
                        hasCloudPbfMeta -> med.pbfDiscountUpdatedAtMillis
                        pendingMeta != null -> now
                        restored != null -> restored.pbfDiscountUpdatedAtMillis
                        else -> prev?.pbfDiscountUpdatedAtMillis ?: 0L
                    }
                    CashierCatalogCacheEntity(
                        medicineId = med.id,
                        warehouseId = warehouseId,
                        barcode = med.barcode,
                        name = med.name,
                        genericName = med.genericName,
                        category = med.category,
                        unit = med.unit.ifBlank { "Box" },
                        buyPrice = med.buyPrice.coerceAtLeast(0L),
                        sellPrice = finalPackPrice,
                        hasCustomSellPrice = keepCustom,
                        warehouseStock = med.stock.coerceAtLeast(0),
                        manufacturer = med.manufacturer,
                        rackLocation = med.rackLocation,
                        updatedAtMillis = now,
                        buyDiscountPercent = discPct,
                        includeTax11 = includeTax,
                        marginPercent = marginPct,
                        unitsPerPack = unitsPerPack,
                        retailUnitName = retailUnitName,
                        retailSellPrice = finalRetailPrice,
                        hasCustomRetailPrice = keepCustomRetail,
                        pbfDiscountStatus = pbfStatus,
                        pbfDiscountPercent = pbfDiscPct,
                        pbfHnaPerUnit = pbfHna,
                        pbfDiscountSupplier = pbfSupplier,
                        pbfDiscountUpdatedAtMillis = pbfUpdatedAt
                    )
                }
            dao.upsertCatalogItems(entities)
            val activeIds = entities.map { it.medicineId }
            if (activeIds.isNotEmpty()) {
                dao.pruneDeletedCatalogItems(warehouseId, activeIds)
            }
            if (consumedAnyPending) {
                persistPendingQueues()
            }
        }
    }

    suspend fun updateSellPrice(medicineId: String, sellPrice: Long) = withContext(Dispatchers.IO) {
        catalogMutex.withLock {
            dao.updateCustomSellPrice(
                medicineId = medicineId,
                sellPrice = sellPrice.coerceAtLeast(0L),
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun updateProductPricingAndRetail(
        medicineId: String,
        buyDiscountPercent: Double,
        includeTax11: Boolean,
        marginPercent: Double,
        sellPrice: Long,
        hasCustomSellPrice: Boolean,
        unitsPerPack: Int,
        retailUnitName: String,
        retailSellPrice: Long,
        hasCustomRetailPrice: Boolean,
        warehouseId: String = "",
        fallbackMedicine: Medicine? = null
    ) = withContext(Dispatchers.IO) {
        catalogMutex.withLock {
            val now = System.currentTimeMillis()
            val safeDisc = buyDiscountPercent.coerceIn(0.0, 95.0)
            val safeMargin = marginPercent.coerceIn(0.0, 500.0)
            val safePackPrice = sellPrice.coerceAtLeast(0L)
            val safePackCount = unitsPerPack.coerceAtLeast(1)
            val safeRetailUnit = retailUnitName.trim().ifBlank { "Strip" }
            val safeRetailPrice = retailSellPrice.coerceAtLeast(0L)

            val updatedRows = dao.updateProductPricingAndRetail(
                medicineId = medicineId,
                buyDiscountPercent = safeDisc,
                includeTax11 = includeTax11,
                marginPercent = safeMargin,
                sellPrice = safePackPrice,
                hasCustomSellPrice = hasCustomSellPrice,
                unitsPerPack = safePackCount,
                retailUnitName = safeRetailUnit,
                retailSellPrice = safeRetailPrice,
                hasCustomRetailPrice = hasCustomRetailPrice,
                updatedAt = now
            )

            // If the medicine was not yet cached locally when Atur Harga was saved, insert it now
            if (updatedRows == 0 && fallbackMedicine != null && warehouseId.isNotBlank()) {
                dao.upsertCatalogItems(
                    listOf(
                        CashierCatalogCacheEntity(
                            medicineId = medicineId,
                            warehouseId = warehouseId,
                            barcode = fallbackMedicine.barcode,
                            name = fallbackMedicine.name,
                            genericName = fallbackMedicine.genericName,
                            category = fallbackMedicine.category,
                            unit = fallbackMedicine.unit.ifBlank { "Box" },
                            buyPrice = fallbackMedicine.buyPrice.coerceAtLeast(0L),
                            sellPrice = safePackPrice,
                            hasCustomSellPrice = hasCustomSellPrice,
                            warehouseStock = fallbackMedicine.stock.coerceAtLeast(0),
                            manufacturer = fallbackMedicine.manufacturer,
                            rackLocation = fallbackMedicine.rackLocation,
                            updatedAtMillis = now,
                            buyDiscountPercent = safeDisc,
                            includeTax11 = includeTax11,
                            marginPercent = safeMargin,
                            unitsPerPack = safePackCount,
                            retailUnitName = safeRetailUnit,
                            retailSellPrice = safeRetailPrice,
                            hasCustomRetailPrice = hasCustomRetailPrice
                        )
                    )
                )
            }
        }
    }

    suspend fun exportPricingBackupJson(warehouseId: String): String = withContext(Dispatchers.IO) {
        if (warehouseId.isBlank()) throw IllegalStateException("Gudang belum siap.")
        catalogMutex.withLock {
            val entries = dao.getCatalogSnapshot(warehouseId)
                .map { entity ->
                    PricingBackupEntry(
                        medicineId = entity.medicineId,
                        barcode = entity.barcode,
                        name = entity.name,
                        buyDiscountPercent = entity.buyDiscountPercent,
                        includeTax11 = entity.includeTax11,
                        marginPercent = entity.marginPercent,
                        sellPrice = entity.sellPrice,
                        hasCustomSellPrice = entity.hasCustomSellPrice,
                        unitsPerPack = entity.unitsPerPack,
                        retailUnitName = entity.retailUnitName,
                        retailSellPrice = entity.retailSellPrice,
                        hasCustomRetailPrice = entity.hasCustomRetailPrice,
                        pbfDiscountStatus = entity.pbfDiscountStatus,
                        pbfDiscountPercent = entity.pbfDiscountPercent,
                        pbfHnaPerUnit = entity.pbfHnaPerUnit,
                        pbfDiscountSupplier = entity.pbfDiscountSupplier,
                        pbfDiscountUpdatedAtMillis = entity.pbfDiscountUpdatedAtMillis
                    )
                }
                .filter { it.hasAnyCustomSetting() }
                .take(5000)

            json.encodeToString(
                PricingBackupPayload(
                    version = 1,
                    warehouseId = warehouseId,
                    exportedAtMillis = System.currentTimeMillis(),
                    entries = entries
                )
            )
        }
    }

    suspend fun importPricingBackupJson(
        warehouseId: String,
        rawJson: String
    ): Int = withContext(Dispatchers.IO) {
        if (warehouseId.isBlank()) throw IllegalStateException("Gudang belum siap.")
        require(rawJson.length <= 5_000_000) { "Ukuran file cadangan terlalu besar." }
        val payload = json.decodeFromString<PricingBackupPayload>(rawJson)
        val entries = payload.entries.take(5000)
        if (entries.isEmpty()) return@withContext 0

        catalogMutex.withLock {
            val existing = dao.getCatalogSnapshot(warehouseId)
            val byId = existing.associateBy { it.medicineId }
            val byBarcode = existing.filter { it.barcode.isNotBlank() }.associateBy { it.barcode.trim().lowercase() }
            val byName = existing.filter { it.name.isNotBlank() }.associateBy { normalizeNameKey(it.name) }
            val now = System.currentTimeMillis()
            val updatedEntities = mutableListOf<CashierCatalogCacheEntity>()
            var restoredCount = 0

            entries.forEach { entry ->
                val target = byId[entry.medicineId]
                    ?: entry.barcode.trim().lowercase().takeIf { it.isNotBlank() }?.let { byBarcode[it] }
                    ?: normalizeNameKey(entry.name).takeIf { it.isNotBlank() }?.let { byName[it] }

                val safeDisc = entry.buyDiscountPercent.coerceIn(0.0, 95.0)
                val safeMargin = entry.marginPercent.coerceIn(0.0, 500.0)
                val safePackPrice = entry.sellPrice.coerceAtLeast(0L)
                val safePackCount = entry.unitsPerPack.coerceAtLeast(1)
                val safeRetailUnit = entry.retailUnitName.trim().ifBlank { "Strip" }
                val safeRetailPrice = entry.retailSellPrice.coerceAtLeast(0L)
                val safeStatus = PbfDiscountStatus.fromStorageKey(entry.pbfDiscountStatus).storageKey
                val safePbfDisc = entry.pbfDiscountPercent.coerceIn(0.0, 95.0)
                val safeHna = entry.pbfHnaPerUnit.coerceAtLeast(0L)
                val safeSupplier = entry.pbfDiscountSupplier.trim().take(80)

                if (target != null) {
                    val recomputedPack = if (entry.hasCustomSellPrice) {
                        safePackPrice
                    } else {
                        CashierCalculations.suggestSellPrice(
                            buyPrice = target.buyPrice,
                            discountPercent = safeDisc,
                            includeTax11 = entry.includeTax11,
                            marginPercent = safeMargin
                        )
                    }
                    val recomputedRetail = if (entry.hasCustomRetailPrice) {
                        safeRetailPrice
                    } else if (safePackCount > 1) {
                        CashierCalculations.suggestRetailPrice(recomputedPack, safePackCount)
                    } else {
                        0L
                    }
                    updatedEntities.add(
                        target.copy(
                            buyDiscountPercent = safeDisc,
                            includeTax11 = entry.includeTax11,
                            marginPercent = safeMargin,
                            sellPrice = recomputedPack,
                            hasCustomSellPrice = entry.hasCustomSellPrice,
                            unitsPerPack = safePackCount,
                            retailUnitName = safeRetailUnit,
                            retailSellPrice = recomputedRetail,
                            hasCustomRetailPrice = entry.hasCustomRetailPrice,
                            pbfDiscountStatus = safeStatus,
                            pbfDiscountPercent = safePbfDisc,
                            pbfHnaPerUnit = safeHna,
                            pbfDiscountSupplier = safeSupplier,
                            pbfDiscountUpdatedAtMillis = entry.pbfDiscountUpdatedAtMillis,
                            updatedAtMillis = now
                        )
                    )
                    restoredCount++
                } else {
                    val cleanEntry = entry.copy(
                        buyDiscountPercent = safeDisc,
                        marginPercent = safeMargin,
                        sellPrice = safePackPrice,
                        unitsPerPack = safePackCount,
                        retailUnitName = safeRetailUnit,
                        retailSellPrice = safeRetailPrice,
                        pbfDiscountStatus = safeStatus,
                        pbfDiscountPercent = safePbfDisc,
                        pbfHnaPerUnit = safeHna,
                        pbfDiscountSupplier = safeSupplier
                    )
                    if (entry.medicineId.isNotBlank()) pendingRestoredById[entry.medicineId] = cleanEntry
                    val nKey = normalizeNameKey(entry.name)
                    if (nKey.isNotBlank()) pendingRestoredByName[nKey] = cleanEntry
                }
            }

            if (updatedEntities.isNotEmpty()) {
                dao.upsertCatalogItems(updatedEntities)
            }
            persistPendingQueues()
            restoredCount
        }
    }

    /**
     * Resets manual cashier buyDiscountPercent back to 0% and records the 3-state PBF discount
     * metadata (DISCOUNTED / NO_DISCOUNT) for all medicines imported via invoice scan.
     */
    suspend fun recordInvoicePbfDiscountMetadata(
        entries: List<InvoicePbfDiscountMeta>
    ) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        catalogMutex.withLock {
            val now = System.currentTimeMillis()
            var queuedNewItem = false
            entries.forEach { entry ->
                val safeDisc = entry.discountPercent.coerceIn(0.0, 95.0)
                val safeHna = entry.hnaPerUnit.coerceAtLeast(0L)
                val safeSupplier = entry.supplierName.trim().take(80)
                val resolvedStatus = when {
                    safeDisc > 0.0 -> PbfDiscountStatus.DISCOUNTED
                    entry.status == PbfDiscountStatus.DISCOUNTED -> PbfDiscountStatus.DISCOUNTED
                    else -> PbfDiscountStatus.NO_DISCOUNT
                }
                val safeRetailCount = entry.retailUnitsPerPack.coerceAtLeast(1)
                val safeRetailUnit = entry.retailUnitName.trim().ifBlank { "Strip" }.take(24)
                val id = entry.medicineId?.takeIf { it.isNotBlank() }
                if (id != null) {
                    if (entry.updateDiscountMeta) {
                        dao.recordInvoicePbfDiscount(
                            medicineId = id,
                            status = resolvedStatus.storageKey,
                            discountPercent = safeDisc,
                            hnaPerUnit = safeHna,
                            supplierName = safeSupplier,
                            recordedAt = now
                        )
                    }
                    if (safeRetailCount > 1) {
                        dao.updateRetailFromInvoice(
                            medicineId = id,
                            unitsPerPack = safeRetailCount,
                            retailUnitName = safeRetailUnit,
                            recordedAt = now
                        )
                    }
                } else {
                    val key = normalizeNameKey(entry.medicineName)
                    if (key.isNotBlank()) {
                        pendingNewItemDiscountMeta[key] = entry.copy(
                            discountPercent = safeDisc,
                            hnaPerUnit = safeHna,
                            supplierName = safeSupplier,
                            status = resolvedStatus,
                            retailUnitsPerPack = safeRetailCount,
                            retailUnitName = safeRetailUnit
                        )
                        queuedNewItem = true
                    }
                }
            }
            if (queuedNewItem) {
                persistPendingQueues()
            }
        }
    }

    suspend fun updatePbfDiscountStatus(
        medicineId: String,
        status: PbfDiscountStatus,
        discountPercent: Double
    ) = withContext(Dispatchers.IO) {
        if (medicineId.isBlank()) return@withContext
        catalogMutex.withLock {
            val safeDisc = if (status == PbfDiscountStatus.DISCOUNTED) discountPercent.coerceIn(0.0, 95.0) else 0.0
            dao.updatePbfDiscountStatus(
                medicineId = medicineId,
                status = status.storageKey,
                discountPercent = safeDisc,
                recordedAt = System.currentTimeMillis()
            )
        }
    }

    suspend fun recordOfflineSale(
        warehouseId: String,
        cashierName: String,
        items: List<CashierCartItem>,
        paymentMethod: CashierPaymentMethod,
        discountAmount: Long,
        amountPaid: Long,
        note: String
    ): CashierSaleRecord = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val todaySeq = dao.countSalesSince(warehouseId, startOfDay) + 1
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val dateCode = "%02d%02d".format(cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1)
        val receiptNumber = "KSR-$dateCode-${todaySeq.toString().padStart(3, '0')}"
        val saleId = "sale_${now}_${UUID.randomUUID().toString().take(6)}"

        val saleItems = items.map { cart ->
            CashierSaleItem(
                medicineId = cart.medicineId,
                name = cart.name,
                unit = cart.unit,
                unitPrice = cart.unitPrice.coerceAtLeast(0L),
                quantity = cart.quantity.coerceAtLeast(1),
                isRetail = cart.isRetail,
                unitsPerPack = cart.unitsPerPack.coerceAtLeast(1)
            )
        }
        val subtotal = saleItems.sumOf { it.lineTotal }
        val safeDiscount = discountAmount.coerceIn(0L, subtotal)
        val total = CashierCalculations.calculateTotal(subtotal, safeDiscount)
        val resolvedPaid = if (paymentMethod.isCash) amountPaid.coerceAtLeast(total) else total
        val change = if (paymentMethod.isCash) CashierCalculations.calculateChange(total, resolvedPaid) else 0L

        val entity = CashierSaleEntity(
            id = saleId,
            warehouseId = warehouseId,
            receiptNumber = receiptNumber,
            createdAtMillis = now,
            paymentMethod = paymentMethod.label,
            subtotal = subtotal,
            discountAmount = safeDiscount,
            totalAmount = total,
            amountPaid = resolvedPaid,
            changeAmount = change,
            note = note.trim().take(120),
            cashierName = cashierName.trim().ifBlank { "Kasir" }.take(80),
            itemsJson = json.encodeToString(saleItems),
            syncStatus = SYNC_STATUS_PENDING,
            syncedAtMillis = null
        )
        dao.insertSale(entity)
        entity.toDomain()
    }

    suspend fun deletePendingSale(saleId: String) = withContext(Dispatchers.IO) {
        dao.deletePendingSaleById(saleId)
    }

    suspend fun markSalesSyncedAndLogShift(
        warehouseId: String,
        cashierName: String,
        syncedSales: List<CashierSaleRecord>,
        syncMessage: String
    ) = withContext(Dispatchers.IO) {
        if (syncedSales.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        dao.markSalesSynced(syncedSales.map { it.id }, now)
        val summary = CashierCalculations.buildShiftSummary(syncedSales)
        dao.insertShiftRecord(
            CashierCloseShiftEntity(
                id = "shift_${now}_${UUID.randomUUID().toString().take(5)}",
                warehouseId = warehouseId,
                closedAtMillis = now,
                cashierName = cashierName.trim().ifBlank { "Kasir" }.take(80),
                transactionCount = summary.pendingCount,
                totalUnitsSold = summary.pendingUnits,
                totalRevenue = summary.pendingRevenue,
                cashRevenue = summary.cashRevenue,
                nonCashRevenue = summary.nonCashRevenue,
                syncMessage = syncMessage.take(180)
            )
        )
        // Simpan maksimal 90 hari riwayat lokal yang sudah tersinkron; transaksi PENDING tidak pernah dihapus.
        dao.pruneOldSyncedSales(
            warehouseId = warehouseId,
            cutoffMillis = now - (90L * 24L * 60L * 60L * 1000L)
        )
    }

    private fun CashierSaleEntity.toDomain(): CashierSaleRecord {
        val parsedItems = runCatching {
            json.decodeFromString<List<CashierSaleItem>>(itemsJson)
        }.getOrDefault(emptyList())
        return CashierSaleRecord(
            id = id,
            warehouseId = warehouseId,
            receiptNumber = receiptNumber,
            createdAtMillis = createdAtMillis,
            paymentMethod = CashierPaymentMethod.fromLabel(paymentMethod),
            subtotal = subtotal,
            discountAmount = discountAmount,
            totalAmount = totalAmount,
            amountPaid = amountPaid,
            changeAmount = changeAmount,
            note = note,
            cashierName = cashierName,
            items = parsedItems,
            synced = syncStatus == SYNC_STATUS_SYNCED,
            syncedAtMillis = syncedAtMillis
        )
    }
}
