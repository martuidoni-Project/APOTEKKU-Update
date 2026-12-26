package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.InvoiceAnalyzer
import com.example.data.ai.InvoiceCrossCheckReport
import com.example.data.ai.MedicinePackageAnalyzer
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.InvoiceIntakeRequestItem
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.data.remote.MultiScanOutItem
import com.example.data.remote.StockMovement
import com.example.data.remote.StockOpnameEntry
import com.example.data.remote.Warehouse
import com.example.data.remote.toFriendlyIndonesianMessage
import com.example.data.repository.FirestoreWarehouseRepository
import com.example.data.repository.MovementCleanupMode
import com.example.util.ApkShareHelper
import com.example.util.BatchFefoHelper
import com.example.util.DailyAlertScheduler
import com.example.util.DailyAlertSnapshot
import com.example.util.DailyAlertSnapshotStore
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.InvoiceDueDateHelper
import com.example.util.InvoiceDueStatus
import com.example.util.LowStockNotifier
import com.example.util.MedicineMatcher
import com.example.util.PbfPriceComparisonRow
import com.example.util.PurchaseOrderHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "ApotekViewModel"

private data class CategoryAccumulator(
    var skuCount: Int = 0,
    var totalUnits: Int = 0,
    var valuation: Long = 0L
)

private class PbfSourceAccumulator(
    val supplierName: String
) {
    val manufacturers = LinkedHashSet<String>()
    val rackLocations = LinkedHashSet<String>()
    val batches = ArrayList<MedicineBatch>()
    var totalStock: Int = 0
    var latestBuyPrice: Long = 0L
    var latestExpiryForPrice: Long = Long.MIN_VALUE
    var earliestExpiryMillis: Long = Long.MAX_VALUE
}

private class PbfMedicineAccumulator(
    val key: String,
    val medicineName: String,
    val genericName: String,
    val category: String,
    val unit: String
) {
    var totalStock: Int = 0
    var minStock: Int = 0
    val sourcesBySupplier = LinkedHashMap<String, PbfSourceAccumulator>()
}

private data class StatusFlags(
    val scanResult: WarehouseScanResult?,
    val invoiceState: InvoiceScanUiState,
    val packageState: PackageScanUiState,
    val isJoining: Boolean,
    val isSharing: Boolean,
    val isCleaning: Boolean,
    val isBatchSaving: Boolean,
    val snackbar: String?,
    val movementLimit: Long,
    val invoiceLimit: Long,
    val isLoadingMoreMovements: Boolean,
    val isLoadingMoreInvoices: Boolean
)

private data class PaginationFlags(
    val movementLimit: Long,
    val invoiceLimit: Long,
    val isLoadingMoreMovements: Boolean,
    val isLoadingMoreInvoices: Boolean
)

private sealed interface SyncStreamResult<out T> {
    data object Loading : SyncStreamResult<Nothing>
    data class Success<T>(val data: T) : SyncStreamResult<T>
    data class Error(val message: String) : SyncStreamResult<Nothing>
}


@OptIn(ExperimentalCoroutinesApi::class)
class ApotekViewModel(
    private val repository: FirestoreWarehouseRepository,
    private val currentUserId: String,
    private val currentUserName: String,
    private val currentUserEmail: String,
    private val appContext: Context
) : ViewModel() {

    private val notifier = LowStockNotifier(appContext)
    private val invoiceAnalyzer by lazy { InvoiceAnalyzer() }
    private val packageAnalyzer by lazy { MedicinePackageAnalyzer() }
    private var lastAlertSnapshotKey: String = ""

    private val _bootstrapDone = MutableStateFlow(false)
    private val _retrySignal = MutableStateFlow(0)
    private val _pendingScanResult = MutableStateFlow<WarehouseScanResult?>(null)
    private val _invoiceScanState = MutableStateFlow<InvoiceScanUiState>(InvoiceScanUiState.Idle)
    private val _packageScanState = MutableStateFlow<PackageScanUiState>(PackageScanUiState.Idle)
    private var lastInvoicePhotoUris: List<Uri> = emptyList()
    private var lastPrimaryPackageUri: Uri? = null
    private var lastSecondaryPackageUri: Uri? = null
    private val _isJoiningWarehouse = MutableStateFlow(false)
    private val _isSharingApk = MutableStateFlow(false)
    private val _isCleaningMovements = MutableStateFlow(false)
    private val _isBatchSaving = MutableStateFlow(false)
    private val _movementLimit = MutableStateFlow(com.example.data.repository.MOVEMENT_QUERY_LIMIT)
    private val _invoiceLimit = MutableStateFlow(com.example.data.repository.INVOICE_QUERY_LIMIT)
    private val _isLoadingMoreMovements = MutableStateFlow(false)
    private val _isLoadingMoreInvoices = MutableStateFlow(false)
    private val _snackbar = MutableStateFlow<String?>(null)
    private var hasNotifiedInitialSession = false
    private var lastSyncedMemberKey: String? = null
    private var lastPaginatedWarehouseId: String? = null

    init {
        bootstrapWarehouse()
    }

    private fun bootstrapWarehouse() {
        viewModelScope.launch {
            _bootstrapDone.value = false
            val res = repository.bootstrapUserWarehouse(currentUserId, currentUserName)
            res.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menyiapkan gudang cloud")
            }
            _bootstrapDone.value = true
        }
    }

    fun retrySync() {
        bootstrapWarehouse()
        _retrySignal.value += 1
    }

    private fun <T> Flow<T>.asSyncResult(errorLabel: String): Flow<SyncStreamResult<T>> =
        map<T, SyncStreamResult<T>> { SyncStreamResult.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, errorLabel, rootError)
                emit(SyncStreamResult.Error(rootError.toFriendlyIndonesianMessage(errorLabel)))
            }

    private val activeWarehouseIdFlow: Flow<SyncStreamResult<String>> = _retrySignal
        .flatMapLatest {
            repository.observeUserConfig(currentUserId)
                .map { it?.activeWarehouseId.orEmpty() }
                .asSyncResult("Gagal memuat konfigurasi gudang")
        }
        .distinctUntilChanged()

    private val warehouseFlow: Flow<SyncStreamResult<Warehouse?>> = activeWarehouseIdFlow
        .flatMapLatest { whIdRes ->
            when (whIdRes) {
                is SyncStreamResult.Loading -> flowOf(SyncStreamResult.Loading)
                is SyncStreamResult.Error -> flowOf(SyncStreamResult.Error(whIdRes.message))
                is SyncStreamResult.Success -> {
                    val whId = whIdRes.data
                    if (whId.isBlank()) {
                        flowOf(SyncStreamResult.Success(null))
                    } else {
                        repository.observeWarehouse(whId, currentUserId)
                            .asSyncResult("Gagal menyinkronkan data gudang")
                    }
                }
            }
        }
        .distinctUntilChanged()

    private val medicinesStreamFlow: Flow<SyncStreamResult<List<Medicine>>> = activeWarehouseIdFlow
        .flatMapLatest { whIdRes ->
            when (whIdRes) {
                is SyncStreamResult.Loading -> flowOf(SyncStreamResult.Loading)
                is SyncStreamResult.Error -> flowOf(SyncStreamResult.Error(whIdRes.message))
                is SyncStreamResult.Success -> {
                    val whId = whIdRes.data
                    if (whId.isBlank()) {
                        flowOf(SyncStreamResult.Success(emptyList()))
                    } else {
                        repository.observeMedicines(whId, currentUserId)
                            .asSyncResult("Gagal menyinkronkan stok obat")
                    }
                }
            }
        }

    private val movementsStreamFlow: Flow<SyncStreamResult<List<StockMovement>>> = combine(
        activeWarehouseIdFlow,
        _movementLimit
    ) { whIdRes, limit -> whIdRes to limit }
        .flatMapLatest { (whIdRes, limit) ->
            when (whIdRes) {
                is SyncStreamResult.Loading -> flowOf(SyncStreamResult.Loading)
                is SyncStreamResult.Error -> flowOf(SyncStreamResult.Error(whIdRes.message))
                is SyncStreamResult.Success -> {
                    val whId = whIdRes.data
                    if (whId != lastPaginatedWarehouseId) {
                        lastPaginatedWarehouseId = whId
                        _movementLimit.value = com.example.data.repository.MOVEMENT_QUERY_LIMIT
                        _invoiceLimit.value = com.example.data.repository.INVOICE_QUERY_LIMIT
                    }
                    if (whId.isBlank()) {
                        _isLoadingMoreMovements.value = false
                        flowOf(SyncStreamResult.Success(emptyList()))
                    } else {
                        repository.observeStockMovements(whId, currentUserId, limit)
                            .asSyncResult("Gagal menyinkronkan log mutasi")
                            .map { result ->
                                _isLoadingMoreMovements.value = false
                                result
                            }
                    }
                }
            }
        }

    private val invoicesStreamFlow: Flow<SyncStreamResult<List<InvoiceArchiveRecord>>> = combine(
        activeWarehouseIdFlow,
        _invoiceLimit
    ) { whIdRes, limit -> whIdRes to limit }
        .flatMapLatest { (whIdRes, limit) ->
            when (whIdRes) {
                is SyncStreamResult.Loading -> flowOf(SyncStreamResult.Loading)
                is SyncStreamResult.Error -> flowOf(SyncStreamResult.Error(whIdRes.message))
                is SyncStreamResult.Success -> {
                    val whId = whIdRes.data
                    if (whId.isBlank()) {
                        _isLoadingMoreInvoices.value = false
                        flowOf(SyncStreamResult.Success(emptyList()))
                    } else {
                        repository.observeInvoices(whId, currentUserId, limit)
                            .asSyncResult("Gagal menyinkronkan arsip faktur")
                            .map { result ->
                                _isLoadingMoreInvoices.value = false
                                result
                            }
                    }
                }
            }
        }

    fun loadMoreMovements() {
        val current = _movementLimit.value
        val max = com.example.data.repository.MOVEMENT_QUERY_MAX_LIMIT
        if (current >= max || _isLoadingMoreMovements.value) return
        _isLoadingMoreMovements.value = true
        _movementLimit.value = (current + com.example.data.repository.MOVEMENT_QUERY_LIMIT).coerceAtMost(max)
    }

    fun loadMoreInvoices() {
        val current = _invoiceLimit.value
        val max = com.example.data.repository.INVOICE_QUERY_MAX_LIMIT
        if (current >= max || _isLoadingMoreInvoices.value) return
        _isLoadingMoreInvoices.value = true
        _invoiceLimit.value = (current + com.example.data.repository.INVOICE_QUERY_LIMIT).coerceAtMost(max)
    }

    private val legacySupplierMapFlow: Flow<Map<Pair<String, String>, String>> = movementsStreamFlow
        .map { movRes ->
            val movements = (movRes as? SyncStreamResult.Success)?.data.orEmpty()
            if (movements.isEmpty()) return@map emptyMap()
            val map = HashMap<Pair<String, String>, String>()
            for (mov in movements) {
                if (mov.delta > 0 && mov.medicineId.isNotBlank() && mov.batchNumber.isNotBlank()) {
                    val parsedSupplier = extractSupplierFromMovementReason(mov.reason)
                    if (parsedSupplier != null) {
                        val key = mov.medicineId to mov.batchNumber.trim().uppercase()
                        map.putIfAbsent(key, parsedSupplier)
                    }
                }
            }
            map
        }
        .distinctUntilChanged()

    private val catalogSummaryFlow: Flow<Pair<CatalogSummary, String?>> = combine(
        medicinesStreamFlow,
        legacySupplierMapFlow
    ) { medRes, legacySupplierByBatch ->
        when (medRes) {
            is SyncStreamResult.Loading -> CatalogSummary() to null
            is SyncStreamResult.Error -> CatalogSummary() to medRes.message
            is SyncStreamResult.Success -> summarizeCatalog(medRes.data, legacySupplierByBatch) to null
        }
    }
        .flowOn(Dispatchers.Default)

    private fun summarizeCatalog(
        medicines: List<Medicine>,
        legacySupplierByBatch: Map<Pair<String, String>, String> = emptyMap()
    ): CatalogSummary = summarizeWarehouseCatalog(
        medicines = medicines,
        legacySupplierByBatch = legacySupplierByBatch,
        now = System.currentTimeMillis()
    )

    companion object {
        internal fun summarizeWarehouseCatalog(
            medicines: List<Medicine>,
            legacySupplierByBatch: Map<Pair<String, String>, String> = emptyMap(),
            now: Long = System.currentTimeMillis()
        ): CatalogSummary {
            val displayItems = ArrayList<MedicineDisplayItem>(medicines.size)
            val batchExpiryItems = ArrayList<BatchExpiryItem>(medicines.size)
            val lowStock = ArrayList<Medicine>()
            val expired = ArrayList<Medicine>()
            val critical30 = ArrayList<Medicine>()
            val warning90 = ArrayList<Medicine>()
            var expBatchCount = 0
            var critBatchCount = 0
            var warnBatchCount = 0
            var safeBatchCount = 0
            val categoryMap = HashMap<String, CategoryAccumulator>()
            var totalUnits = 0
            var totalValuation = 0L
            val pbfGroupMap = LinkedHashMap<String, PbfMedicineAccumulator>(medicines.size)

            for (med in medicines) {
                val normalizedBatches = BatchFefoHelper.normalizeBatches(med)
                val nonEmptyBatches = normalizedBatches.filter { it.stock > 0 }
                val pbfBatches = nonEmptyBatches.ifEmpty { normalizedBatches }
                val primaryBatch = pbfBatches.first()
                val normalizedCategory = BatchFefoHelper.normalizeCategory(med.category, med.name)
                val effectiveMed = if (med.batches.isEmpty()) {
                    if (med.category == normalizedCategory) med else med.copy(category = normalizedCategory)
                } else {
                    med.copy(
                        category = normalizedCategory,
                        batches = normalizedBatches,
                        batchNumber = primaryBatch.batchNumber,
                        expiryDateMillis = primaryBatch.expiryDateMillis
                    )
                }

                if (effectiveMed.stock <= 0 || effectiveMed.stock <= effectiveMed.minStock) {
                    lowStock.add(effectiveMed)
                }
                val daysLeft = Formatters.daysUntilExpiry(primaryBatch.expiryDateMillis, now)
                val expiryStatus = when {
                    daysLeft < 0 -> ExpiryStatus.EXPIRED
                    daysLeft <= 30 -> ExpiryStatus.CRITICAL_30
                    daysLeft <= 90 -> ExpiryStatus.WARNING_90
                    else -> ExpiryStatus.SAFE
                }
                if (effectiveMed.stock > 0 && primaryBatch.stock > 0) {
                    when (expiryStatus) {
                        ExpiryStatus.EXPIRED -> expired.add(effectiveMed)
                        ExpiryStatus.CRITICAL_30 -> critical30.add(effectiveMed)
                        ExpiryStatus.WARNING_90 -> warning90.add(effectiveMed)
                        ExpiryStatus.SAFE -> Unit
                    }
                }

                val groupKey = MedicineMatcher.canonicalGroupKey(effectiveMed.name, effectiveMed.category)
                val groupAcc = pbfGroupMap.getOrPut(groupKey) {
                    PbfMedicineAccumulator(
                        key = groupKey,
                        medicineName = effectiveMed.name,
                        genericName = effectiveMed.genericName,
                        category = effectiveMed.category,
                        unit = effectiveMed.unit
                    )
                }
                groupAcc.totalStock += effectiveMed.stock
                groupAcc.minStock += effectiveMed.minStock

                var activeBatchIdx = 0
                for (batch in pbfBatches) {
                    val rawBatchSupplier = if (med.batches.any {
                            it.batchNumber.equals(batch.batchNumber, ignoreCase = true) && it.supplierName.isNotBlank()
                        }
                    ) {
                        batch.supplierName
                    } else {
                        legacySupplierByBatch[effectiveMed.id to batch.batchNumber.trim().uppercase()]
                            ?: batch.supplierName
                    }
                    val rawResolvedSupplier = rawBatchSupplier.trim()
                        .ifBlank { effectiveMed.supplierName.trim() }
                        .ifBlank { "PBF Umum" }
                    val supplierKey = MedicineMatcher.normalizeSupplierKey(rawResolvedSupplier)
                        .ifBlank { "pbf umum" }
                    val displaySupplier = MedicineMatcher.formatCleanSupplierName(rawResolvedSupplier)
                        .ifBlank { "PBF Umum" }
                    val batchPrice = if (batch.buyPrice > 0L) batch.buyPrice else effectiveMed.buyPrice

                    if (batch.stock > 0) {
                        val bDays = Formatters.daysUntilExpiry(batch.expiryDateMillis, now)
                        val bStatus = when {
                            bDays < 0 -> ExpiryStatus.EXPIRED
                            bDays <= 30 -> ExpiryStatus.CRITICAL_30
                            bDays <= 90 -> ExpiryStatus.WARNING_90
                            else -> ExpiryStatus.SAFE
                        }
                        when (bStatus) {
                            ExpiryStatus.EXPIRED -> expBatchCount++
                            ExpiryStatus.CRITICAL_30 -> critBatchCount++
                            ExpiryStatus.WARNING_90 -> warnBatchCount++
                            ExpiryStatus.SAFE -> safeBatchCount++
                        }
                        batchExpiryItems.add(
                            BatchExpiryItem(
                                key = "${effectiveMed.id}_${activeBatchIdx}_${batch.batchNumber}_${batch.expiryDateMillis}",
                                medicine = effectiveMed,
                                batchNumber = batch.batchNumber,
                                expiryDateMillis = batch.expiryDateMillis,
                                stock = batch.stock,
                                expiryStatus = bStatus,
                                daysLeft = bDays,
                                formattedExpiry = Formatters.formatDateShort(batch.expiryDateMillis),
                                batchOrder = activeBatchIdx + 1,
                                totalBatchesForMedicine = nonEmptyBatches.size,
                                supplierName = displaySupplier,
                                buyPrice = batchPrice
                            )
                        )
                        activeBatchIdx++
                    }

                    val supAcc = groupAcc.sourcesBySupplier.getOrPut(supplierKey) {
                        PbfSourceAccumulator(supplierName = displaySupplier)
                    }
                    if (effectiveMed.manufacturer.isNotBlank()) {
                        supAcc.manufacturers.add(effectiveMed.manufacturer.trim())
                    }
                    if (effectiveMed.rackLocation.isNotBlank()) {
                        supAcc.rackLocations.add(effectiveMed.rackLocation.trim())
                    }
                    supAcc.batches.add(batch)
                    supAcc.totalStock += batch.stock
                    if (batch.expiryDateMillis < supAcc.earliestExpiryMillis) {
                        supAcc.earliestExpiryMillis = batch.expiryDateMillis
                    }
                    if (batchPrice > 0L && batch.expiryDateMillis >= supAcc.latestExpiryForPrice) {
                        supAcc.latestExpiryForPrice = batch.expiryDateMillis
                        supAcc.latestBuyPrice = batchPrice
                    } else if (supAcc.latestBuyPrice == 0L && batchPrice > 0L) {
                        supAcc.latestBuyPrice = batchPrice
                    }
                }

                val itemValue = effectiveMed.buyPrice * effectiveMed.stock
                totalUnits += effectiveMed.stock
                totalValuation += itemValue
                val acc = categoryMap.getOrPut(effectiveMed.category) { CategoryAccumulator() }
                acc.skuCount += 1
                acc.totalUnits += effectiveMed.stock
                acc.valuation += itemValue

                val supplierLabel = if (effectiveMed.manufacturer.isNotBlank()) {
                    "Pabrik: ${effectiveMed.manufacturer} • PBF: ${effectiveMed.supplierName}"
                } else {
                    "PBF: ${effectiveMed.supplierName}"
                }
                val formattedExpiry = Formatters.formatDateShort(primaryBatch.expiryDateMillis)
                val batchCount = nonEmptyBatches.size
                val batchTag = if (batchCount > 1) " ($batchCount Batch)" else ""
                val batchSearchTokens = pbfBatches.joinToString(" ") {
                    listOf(it.batchNumber, it.supplierName).filter { tok -> tok.isNotBlank() }.joinToString(" ")
                }
                displayItems.add(
                    MedicineDisplayItem(
                        medicine = effectiveMed,
                        expiryStatus = expiryStatus,
                        daysLeft = daysLeft,
                        formattedPrice = Formatters.formatRupiah(effectiveMed.buyPrice),
                        formattedTotalValue = Formatters.formatCompactRupiah(itemValue),
                        supplierLabel = supplierLabel,
                        subtitle = "${effectiveMed.genericName} • ${effectiveMed.category}",
                        metaLine = "Barcode: ${effectiveMed.barcode}  |  Batch: ${primaryBatch.batchNumber}$batchTag  |  ${effectiveMed.rackLocation}  |  ED: $formattedExpiry",
                        searchKey = "${effectiveMed.name} ${effectiveMed.genericName} ${effectiveMed.category} ${effectiveMed.rackLocation} ${effectiveMed.barcode} $batchSearchTokens ${effectiveMed.supplierName} ${effectiveMed.manufacturer}".lowercase(),
                        activeBatches = pbfBatches,
                        batchCount = batchCount
                    )
                )
            }

        lowStock.sortBy { it.stock }
        expired.sortBy { it.expiryDateMillis }
        critical30.sortBy { it.expiryDateMillis }
        warning90.sortBy { it.expiryDateMillis }
        batchExpiryItems.sortBy { it.expiryDateMillis }

        val pbfSupplierCounts = LinkedHashMap<String, Pair<String, Int>>()
        val pbfMedicineItems = pbfGroupMap.values.map { acc ->
            val sources = acc.sourcesBySupplier.values
                .sortedWith(
                    compareByDescending<PbfSourceAccumulator> { it.totalStock }
                        .thenBy { it.earliestExpiryMillis }
                        .thenBy { it.supplierName.lowercase() }
                )
                .map { sAcc ->
                    val sortedBatches = sAcc.batches.sortedBy { it.expiryDateMillis }
                    val earliest = sortedBatches.firstOrNull()?.expiryDateMillis ?: now
                    val dLeft = Formatters.daysUntilExpiry(earliest, now)
                    val eStatus = when {
                        dLeft < 0 -> ExpiryStatus.EXPIRED
                        dLeft <= 30 -> ExpiryStatus.CRITICAL_30
                        dLeft <= 90 -> ExpiryStatus.WARNING_90
                        else -> ExpiryStatus.SAFE
                    }
                    val formattedEarliest = Formatters.formatDateShort(earliest)
                    val batchSummary = when {
                        sortedBatches.isEmpty() -> "Belum ada batch"
                        sortedBatches.size == 1 -> {
                            val b = sortedBatches.first()
                            "Batch ${b.batchNumber} (${b.stock} ${acc.unit}) • ED $formattedEarliest"
                        }
                        else -> {
                            val preview = sortedBatches.take(2).joinToString(", ") { "${it.batchNumber} (${it.stock})" }
                            val more = if (sortedBatches.size > 2) " +${sortedBatches.size - 2} batch" else ""
                            "$preview$more • ED terdekat $formattedEarliest"
                        }
                    }
                    val supKey = MedicineMatcher.normalizeSupplierKey(sAcc.supplierName)
                        .ifBlank { sAcc.supplierName.lowercase() }
                    val prevSupCount = pbfSupplierCounts[supKey]
                    pbfSupplierCounts[supKey] = (prevSupCount?.first ?: sAcc.supplierName) to ((prevSupCount?.second ?: 0) + 1)

                    val mfgText = sAcc.manufacturers.joinToString(", ")
                    val rackText = sAcc.rackLocations.joinToString(", ")
                    PbfSourceBreakdown(
                        key = "${acc.key}_$supKey",
                        supplierName = sAcc.supplierName,
                        manufacturer = mfgText,
                        totalStock = sAcc.totalStock,
                        unit = acc.unit,
                        latestBuyPrice = sAcc.latestBuyPrice,
                        formattedBuyPrice = Formatters.formatRupiah(sAcc.latestBuyPrice),
                        earliestExpiryMillis = earliest,
                        formattedEarliestExpiry = formattedEarliest,
                        earliestExpiryStatus = eStatus,
                        earliestDaysLeft = dLeft,
                        batchCount = sortedBatches.size,
                        batchesSummary = batchSummary,
                        rackLocation = rackText,
                        searchText = "${sAcc.supplierName} $mfgText $batchSummary $rackText".lowercase()
                    )
                }

            val searchTokens = buildString {
                append(acc.medicineName)
                append(' ')
                append(acc.genericName)
                append(' ')
                append(acc.category)
                for (src in sources) {
                    append(' ')
                    append(src.supplierName)
                    append(' ')
                    append(src.manufacturer)
                    append(' ')
                    append(src.batchesSummary)
                    append(' ')
                    append(src.rackLocation)
                }
            }.lowercase()

            MedicinePbfGroup(
                key = acc.key,
                medicineName = acc.medicineName,
                genericName = acc.genericName,
                category = acc.category,
                unit = acc.unit,
                totalStock = acc.totalStock,
                minStock = acc.minStock,
                pbfSources = sources,
                pbfCount = sources.size,
                searchKey = searchTokens
            )
        }.sortedWith(
            compareByDescending<MedicinePbfGroup> { it.pbfCount }
                .thenBy { it.medicineName.lowercase() }
        )

        val pbfFilterOptions = pbfSupplierCounts.values
            .map { (name, count) -> PbfFilterOption(supplierName = name, medicineCount = count) }
            .sortedWith(
                compareByDescending<PbfFilterOption> { it.medicineCount }
                    .thenBy { it.supplierName.lowercase() }
            )
        val availableSuppliers = pbfFilterOptions.map { it.supplierName }

        val categoryStats = categoryMap.map { (cat, acc) ->
            CategoryStockStat(
                category = cat,
                skuCount = acc.skuCount,
                totalUnits = acc.totalUnits,
                valuation = acc.valuation
            )
        }.sortedByDescending { it.totalUnits }

        return CatalogSummary(
            medicines = medicines,
            displayItems = displayItems,
            batchExpiryItems = batchExpiryItems,
            pbfMedicineItems = pbfMedicineItems,
            pbfFilterOptions = pbfFilterOptions,
            availableSuppliers = availableSuppliers,
            distinctPbfCount = pbfFilterOptions.size,
            multiPbfMedicineCount = pbfMedicineItems.count { it.pbfCount > 1 },
            expiredBatchCount = expBatchCount,
            criticalBatchCount = critBatchCount,
            warningBatchCount = warnBatchCount,
            safeBatchCount = safeBatchCount,
            lowStockMedicines = lowStock,
            expiredMedicines = expired,
            criticalExpiryMedicines = critical30,
            warningExpiryMedicines = warning90,
            categoryStats = categoryStats,
            totalUnitsInWarehouse = totalUnits,
            totalWarehouseValuation = totalValuation
        )
        }
    }

    private fun extractSupplierFromMovementReason(reason: String): String? {
        val trimmed = reason.trim()
        return when {
            trimmed.startsWith("Faktur ", ignoreCase = true) && " • " in trimmed -> {
                trimmed.substringAfter(" • ").trim().takeIf { it.isNotBlank() }
            }
            trimmed.startsWith("Stok Masuk Supplier (", ignoreCase = true) && trimmed.endsWith(")") -> {
                trimmed.substringAfter("Stok Masuk Supplier (")
                    .removeSuffix(")")
                    .trim()
                    .takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    private val paginationFlagsFlow = combine(
        _movementLimit,
        _invoiceLimit,
        _isLoadingMoreMovements,
        _isLoadingMoreInvoices
    ) { movLimit, invLimit, loadingMov, loadingInv ->
        PaginationFlags(
            movementLimit = movLimit,
            invoiceLimit = invLimit,
            isLoadingMoreMovements = loadingMov,
            isLoadingMoreInvoices = loadingInv
        )
    }

    private val statusFlagsFlow = combine(
        _pendingScanResult,
        _invoiceScanState,
        _packageScanState,
        _isJoiningWarehouse,
        _isSharingApk,
        _isCleaningMovements,
        _isBatchSaving,
        _snackbar,
        paginationFlagsFlow
    ) { values ->
        val pageFlags = values[8] as PaginationFlags
        StatusFlags(
            scanResult = values[0] as WarehouseScanResult?,
            invoiceState = values[1] as InvoiceScanUiState,
            packageState = values[2] as PackageScanUiState,
            isJoining = values[3] as Boolean,
            isSharing = values[4] as Boolean,
            isCleaning = values[5] as Boolean,
            isBatchSaving = values[6] as Boolean,
            snackbar = values[7] as String?,
            movementLimit = pageFlags.movementLimit,
            invoiceLimit = pageFlags.invoiceLimit,
            isLoadingMoreMovements = pageFlags.isLoadingMoreMovements,
            isLoadingMoreInvoices = pageFlags.isLoadingMoreInvoices
        )
    }

    private val priceComparisonsFlow: Flow<List<PbfPriceComparisonRow>> = combine(
        catalogSummaryFlow,
        invoicesStreamFlow
    ) { summaryPair, invRes ->
        val archives = (invRes as? SyncStreamResult.Success)?.data.orEmpty()
        PurchaseOrderHelper.buildPbfPriceComparisons(
            pbfGroups = summaryPair.first.pbfMedicineItems,
            invoiceArchives = archives
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<ApotekUiState> = combine(
        _bootstrapDone,
        warehouseFlow,
        catalogSummaryFlow,
        movementsStreamFlow,
        invoicesStreamFlow,
        priceComparisonsFlow,
        repository.autoLowStockNotification.distinctUntilChanged(),
        statusFlagsFlow
    ) { values ->
        val bootstrapped = values[0] as Boolean
        @Suppress("UNCHECKED_CAST")
        val whRes = values[1] as SyncStreamResult<Warehouse?>
        @Suppress("UNCHECKED_CAST")
        val summaryPair = values[2] as Pair<CatalogSummary, String?>
        @Suppress("UNCHECKED_CAST")
        val movRes = values[3] as SyncStreamResult<List<StockMovement>>
        @Suppress("UNCHECKED_CAST")
        val invRes = values[4] as SyncStreamResult<List<InvoiceArchiveRecord>>
        @Suppress("UNCHECKED_CAST")
        val priceComparisons = values[5] as List<PbfPriceComparisonRow>
        val autoNotif = values[6] as Boolean
        val flags = values[7] as StatusFlags
        val scanResult = flags.scanResult
        val invoiceState = flags.invoiceState
        val packageState = flags.packageState
        val isJoining = flags.isJoining
        val isSharing = flags.isSharing
        val isCleaning = flags.isCleaning
        val isBatchSaving = flags.isBatchSaving
        val snackbar = flags.snackbar

        val warehouse = (whRes as? SyncStreamResult.Success)?.data
        val summary = summaryPair.first
        val movements = (movRes as? SyncStreamResult.Success)?.data.orEmpty()
        val invoices = (invRes as? SyncStreamResult.Success)?.data.orEmpty()
        val errorMsg = listOfNotNull(
            (whRes as? SyncStreamResult.Error)?.message,
            summaryPair.second,
            (movRes as? SyncStreamResult.Error)?.message
        ).firstOrNull()

        if (warehouse != null && warehouse.memberUids.size > 1) {
            val memberKey = "${warehouse.id}:${warehouse.memberUids.sorted().joinToString(",")}"
            if (lastSyncedMemberKey != memberKey) {
                lastSyncedMemberKey = memberKey
                viewModelScope.launch {
                    repository.syncMemberUids(warehouse.id, warehouse.memberUids, currentUserId)
                }
            }
        }

        if (bootstrapped && !hasNotifiedInitialSession && autoNotif && summary.lowStockMedicines.isNotEmpty()) {
            hasNotifiedInitialSession = true
            notifier.notifyLowStock(summary.lowStockMedicines)
        }

        if (bootstrapped && warehouse != null) {
            val overdueInvs = invoices.filter {
                InvoiceDueDateHelper.evaluate(it).status == InvoiceDueStatus.OVERDUE
            }
            val dueSoonInvs = invoices.filter {
                InvoiceDueDateHelper.evaluate(it).status == InvoiceDueStatus.DUE_SOON
            }
            val snapKey = "${autoNotif}_${summary.lowStockMedicines.size}_${summary.expiredMedicines.size}_${summary.criticalExpiryMedicines.size}_${overdueInvs.size}_${dueSoonInvs.size}_${summary.medicines.size}"
            if (snapKey != lastAlertSnapshotKey) {
                lastAlertSnapshotKey = snapKey
                val snapshot = DailyAlertSnapshot(
                    autoNotifyEnabled = autoNotif,
                    lowStockCount = summary.lowStockMedicines.size,
                    outOfStockCount = summary.lowStockMedicines.count { it.stock <= 0 },
                    lowStockSamples = summary.lowStockMedicines.take(5).map { med ->
                        val status = if (med.stock <= 0) "HABIS" else "Sisa ${med.stock} ${med.unit}"
                        "• ${med.name}: $status"
                    },
                    expiredCount = summary.expiredMedicines.size,
                    criticalExpiryCount = summary.criticalExpiryMedicines.size,
                    expirySamples = (summary.expiredMedicines + summary.criticalExpiryMedicines).take(5).map { med ->
                        "• ${med.name} (ED: ${Formatters.formatDateShort(med.expiryDateMillis)})"
                    },
                    overdueInvoiceCount = overdueInvs.size,
                    dueSoonInvoiceCount = dueSoonInvs.size,
                    invoiceDueSamples = (overdueInvs + dueSoonInvs).take(5).map { inv ->
                        val info = InvoiceDueDateHelper.evaluate(inv)
                        "• ${inv.supplierName} (${inv.invoiceNumber}): ${info.badgeLabel}"
                    },
                    updatedAtMillis = System.currentTimeMillis()
                )
                DailyAlertSnapshotStore.save(appContext, snapshot)
            }
        }

        ApotekUiState(
            isInitialized = bootstrapped,
            currentUserId = currentUserId,
            currentUserName = currentUserName,
            currentUserEmail = currentUserEmail,
            activeWarehouse = warehouse,
            medicines = summary.medicines,
            medicineDisplayItems = summary.displayItems,
            batchExpiryItems = summary.batchExpiryItems,
            pbfMedicineItems = summary.pbfMedicineItems,
            pbfFilterOptions = summary.pbfFilterOptions,
            availableSuppliers = summary.availableSuppliers,
            distinctPbfCount = summary.distinctPbfCount,
            multiPbfMedicineCount = summary.multiPbfMedicineCount,
            expiredBatchCount = summary.expiredBatchCount,
            criticalBatchCount = summary.criticalBatchCount,
            warningBatchCount = summary.warningBatchCount,
            safeBatchCount = summary.safeBatchCount,
            lowStockMedicines = summary.lowStockMedicines,
            expiredMedicines = summary.expiredMedicines,
            criticalExpiryMedicines = summary.criticalExpiryMedicines,
            warningExpiryMedicines = summary.warningExpiryMedicines,
            stockMovements = movements,
            invoiceArchives = invoices,
            hasMoreMovements = movements.size.toLong() >= flags.movementLimit &&
                flags.movementLimit < com.example.data.repository.MOVEMENT_QUERY_MAX_LIMIT,
            isLoadingMoreMovements = flags.isLoadingMoreMovements,
            hasMoreInvoices = invoices.size.toLong() >= flags.invoiceLimit &&
                flags.invoiceLimit < com.example.data.repository.INVOICE_QUERY_MAX_LIMIT,
            isLoadingMoreInvoices = flags.isLoadingMoreInvoices,
            pbfPriceComparisons = priceComparisons,
            categoryStats = summary.categoryStats,
            totalUnitsInWarehouse = summary.totalUnitsInWarehouse,
            totalWarehouseValuation = summary.totalWarehouseValuation,
            autoNotifyEnabled = autoNotif,
            pendingScanResult = scanResult,
            invoiceScanState = invoiceState,
            packageScanState = packageState,
            isJoiningWarehouse = isJoining,
            isSharingApk = isSharing,
            isCleaningMovements = isCleaning,
            isBatchSaving = isBatchSaving,
            syncError = errorMsg,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ApotekUiState(
            currentUserId = currentUserId,
            currentUserName = currentUserName,
            currentUserEmail = currentUserEmail
        )
    )

    // --- Real-time Multi-Device Warehouse Sync & APK Sharing ---
    fun joinWarehouseByInviteCode(code: String, onJoined: () -> Unit = {}) {
        if (_isJoiningWarehouse.value) return
        viewModelScope.launch {
            _isJoiningWarehouse.value = true
            val res = repository.joinWarehouseByInviteCode(code, currentUserId, currentUserName)
            res.onSuccess { whName ->
                _snackbar.value = "Terhubung realtime ke $whName"
                onJoined()
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal bergabung ke gudang")
            }
            _isJoiningWarehouse.value = false
        }
    }

    fun switchToPersonalWarehouse() {
        if (_isJoiningWarehouse.value) return
        viewModelScope.launch {
            _isJoiningWarehouse.value = true
            val res = repository.ensurePersonalWarehouse(currentUserId, currentUserName)
            res.onSuccess {
                _snackbar.value = "Beralih ke gudang pribadi Anda"
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal beralih ke gudang pribadi")
            }
            _isJoiningWarehouse.value = false
        }
    }

    fun shareApkToOtherDevice() {
        if (_isSharingApk.value) return
        viewModelScope.launch {
            _isSharingApk.value = true
            val res = ApkShareHelper.prepareAndShareApk(appContext)
            res.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menyiapkan file APK untuk dibagikan")
            }
            _isSharingApk.value = false
        }
    }

    // --- Invoice Photo AI Extraction (Multi-page + PBF Alias Learning + Math Cross-Check) ---
    fun analyzeInvoicePhoto(uri: Uri) {
        analyzeInvoicePhotos(listOf(uri))
    }

    fun analyzeInvoicePhotos(uris: List<Uri>) {
        val cleanUris = uris.distinct().take(5)
        if (cleanUris.isEmpty()) return
        lastInvoicePhotoUris = cleanUris

        viewModelScope.launch {
            val aiBitmaps = mutableListOf<Bitmap>()
            var previewThumb: Bitmap? = null
            try {
                val maxDim = if (cleanUris.size > 1) 1500 else 1800
                for (uri in cleanUris) {
                    val bmp = InvoiceAnalyzer.loadScaledBitmapFromUri(
                        context = appContext,
                        uri = uri,
                        maxDim = maxDim,
                        enhanceForOcr = true
                    )
                    aiBitmaps.add(bmp)
                }
                previewThumb = createPreviewThumbnail(aiBitmaps.first(), maxDim = 360)
                _invoiceScanState.value = InvoiceScanUiState.Analyzing(
                    previewBitmap = previewThumb,
                    pageCount = cleanUris.size
                )

                val catalog = uiState.value.medicines
                val catalogById = catalog.associateBy { it.id }
                val result = invoiceAnalyzer.analyzeInvoicePhotos(
                    bitmaps = aiBitmaps,
                    existingCatalog = catalog,
                    invoiceArchives = uiState.value.invoiceArchives,
                    onRetryStatus = { retryMsg ->
                        _invoiceScanState.value = InvoiceScanUiState.Analyzing(
                            previewBitmap = previewThumb,
                            statusMessage = retryMsg,
                            pageCount = cleanUris.size
                        )
                    }
                )
                if (result.items.isEmpty()) {
                    _invoiceScanState.value = InvoiceScanUiState.Error(
                        message = "Tidak ada daftar obat yang terbaca di foto faktur. Pastikan tulisan obat terlihat jelas.",
                        previewBitmap = previewThumb
                    )
                } else {
                    _invoiceScanState.value = InvoiceScanUiState.Review(
                        invoiceNumber = result.invoiceNumber,
                        supplierName = result.supplierName,
                        pageCount = cleanUris.size,
                        invoiceDateIso = result.invoiceDateIso,
                        dueDateIso = result.dueDateIso,
                        crossCheckReport = result.crossCheckReport,
                        ppnIncludedInLinePrices = result.ppnIncludedInLinePrices,
                        statedTaxAmount = result.statedTaxAmount,
                        statedGrandTotal = result.statedGrandTotal,
                        lines = result.items.mapIndexed { idx, item ->
                            val matchedMed = item.matchedMedicineId?.let { catalogById[it] }
                            val canConvertPack = item.packContentsCount > 1 && item.packContentsUnit.isNotBlank()
                            val shouldAutoConvert = canConvertPack &&
                                matchedMed != null &&
                                matchedMed.unit.equals(item.packContentsUnit, ignoreCase = true) &&
                                !item.unit.equals(matchedMed.unit, ignoreCase = true)

                            val effectiveQty = if (shouldAutoConvert) {
                                item.quantity * item.packContentsCount
                            } else {
                                item.quantity
                            }
                            val effectiveUnit = if (shouldAutoConvert) {
                                item.packContentsUnit
                            } else {
                                item.unit
                            }
                            val effectivePrice = if (shouldAutoConvert && item.buyPricePerUnit > 0L) {
                                (item.buyPricePerUnit.toDouble() / item.packContentsCount.toDouble()).toLong()
                            } else {
                                item.buyPricePerUnit
                            }

                            ReviewInvoiceLine(
                                localId = idx,
                                invoiceItemName = item.invoiceItemName,
                                matchedMedicineId = item.matchedMedicineId,
                                quantity = effectiveQty,
                                unit = effectiveUnit,
                                buyPricePerUnit = effectivePrice,
                                batchNumber = item.batchNumber,
                                manufacturer = item.manufacturer,
                                category = item.category,
                                expiryDateIso = item.expiryDateIso,
                                included = true,
                                hnaPerUnit = item.hnaPerUnit,
                                discountPercent = item.discountPercent,
                                bonusQuantity = item.bonusQuantity,
                                lineTotalPrinted = item.lineTotalPrinted,
                                packQuantity = item.quantity,
                                packUnit = item.unit,
                                packBuyPricePerUnit = item.buyPricePerUnit,
                                packContentsCount = item.packContentsCount,
                                packContentsUnit = item.packContentsUnit,
                                conversionApplied = shouldAutoConvert,
                                mathWarning = item.mathWarning,
                                manufacturerInferred = item.manufacturerInferred,
                                manufacturerSource = item.manufacturerSource,
                                baseBuyPricePerUnit = effectivePrice,
                                basePackBuyPricePerUnit = item.buyPricePerUnit,
                                priceAlreadyIncludesPpn = item.priceIncludesPpn
                            )
                        }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Invoice AI analysis timed out", e)
                _invoiceScanState.value = InvoiceScanUiState.Error(
                    message = InvoiceAnalyzer.formatIndonesianAiError(e),
                    previewBitmap = previewThumb
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Invoice AI analysis failed", e)
                _invoiceScanState.value = InvoiceScanUiState.Error(
                    message = InvoiceAnalyzer.formatIndonesianAiError(e),
                    previewBitmap = previewThumb
                )
            } finally {
                aiBitmaps.forEach { it.recycle() }
            }
        }
    }

    fun appendInvoicePhotos(additionalUris: List<Uri>) {
        val combined = (lastInvoicePhotoUris + additionalUris).distinct().take(5)
        if (combined.isEmpty()) return
        analyzeInvoicePhotos(combined)
    }

    fun retryLastInvoicePhoto() {
        if (lastInvoicePhotoUris.isEmpty()) return
        analyzeInvoicePhotos(lastInvoicePhotoUris)
    }

    fun confirmInvoiceIntake(
        invoiceNumber: String,
        supplierName: String,
        lines: List<ReviewInvoiceLine>,
        metadata: InvoiceIntakeMetadata = InvoiceIntakeMetadata(),
        onSuccess: () -> Unit = {}
    ) {
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar lalu coba lagi."
            return
        }
        val selected = lines.filter { it.included && it.quantity > 0 && it.invoiceItemName.isNotBlank() }
        if (selected.isEmpty()) {
            _snackbar.value = "Pilih minimal 1 item obat dari faktur"
            return
        }
        viewModelScope.launch {
            val requests = selected.map { line ->
                InvoiceIntakeRequestItem(
                    matchedMedicineId = line.matchedMedicineId,
                    name = line.invoiceItemName,
                    quantity = line.quantity,
                    unit = line.unit,
                    buyPrice = line.buyPricePerUnit,
                    batchNumber = line.batchNumber,
                    manufacturer = line.manufacturer,
                    category = line.category,
                    expiryDateMillis = InvoiceAnalyzer.parseIsoDateToMillis(line.expiryDateIso),
                    forceCreateNew = line.forceCreateNew,
                    updatePbfDiscountMeta = !line.skipPbfDiscountUpdate,
                    pbfHnaPerUnit = line.hnaPerUnit,
                    pbfDiscountPercent = line.discountPercent,
                    retailUnitsPerPack = if (!line.conversionApplied && line.retailUnitsPerPack > 1) {
                        line.retailUnitsPerPack
                    } else {
                        1
                    },
                    retailUnitName = line.retailUnitName.trim().ifBlank { "Strip" },
                    updateCashierTaxMode = line.updateCashierTaxMode,
                    cashierIncludeTax11 = line.cashierIncludeTax11,
                    bonusQuantity = line.bonusQuantity,
                    lineTotalPrinted = line.lineTotalPrinted,
                    priceIncludesPpn = line.priceAlreadyIncludesPpn || metadata.ppnIncludedInLinePrices
                )
            }
            val res = repository.applyInvoiceIntake(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                invoiceNumber = invoiceNumber,
                supplierName = supplierName,
                items = requests,
                actorUid = currentUserId,
                actorName = currentUserName,
                invoiceDateIso = metadata.invoiceDateIso,
                dueDateIso = metadata.dueDateIso,
                statedTaxAmount = metadata.statedTaxAmount,
                statedGrandTotal = metadata.statedGrandTotal,
                ppnIncludedInLinePrices = metadata.ppnIncludedInLinePrices,
                pageCount = metadata.pageCount
            )
            res.onSuccess { count ->
                _invoiceScanState.value = InvoiceScanUiState.Idle
                _snackbar.value = "Berhasil menambah stok $count jenis obat dari faktur $invoiceNumber"
                onSuccess()
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal memproses faktur ke gudang")
            }
        }
    }

    fun resetInvoiceScanState() {
        lastInvoicePhotoUris = emptyList()
        _invoiceScanState.value = InvoiceScanUiState.Idle
    }

    // --- Medicine Box / Syrup Bottle Photo AI Recognition ---
    fun analyzePackagePhoto(uri: Uri) {
        lastPrimaryPackageUri = uri
        lastSecondaryPackageUri = null
        runPackageAnalysis(primaryUri = uri, secondaryUri = null)
    }

    fun analyzeSecondPackageSide(secondaryUri: Uri) {
        val primary = lastPrimaryPackageUri
        if (primary == null) {
            lastPrimaryPackageUri = secondaryUri
            lastSecondaryPackageUri = null
            runPackageAnalysis(primaryUri = secondaryUri, secondaryUri = null)
        } else {
            lastSecondaryPackageUri = secondaryUri
            runPackageAnalysis(primaryUri = primary, secondaryUri = secondaryUri)
        }
    }

    private fun runPackageAnalysis(primaryUri: Uri, secondaryUri: Uri?) {
        viewModelScope.launch {
            var primaryAiBmp: Bitmap? = null
            var secondaryAiBmp: Bitmap? = null
            var primaryThumb: Bitmap? = null
            var secondaryThumb: Bitmap? = null
            try {
                primaryAiBmp = MedicinePackageAnalyzer.loadPackageBitmapFromUri(appContext, primaryUri, maxDim = 1280)
                primaryThumb = createPreviewThumbnail(primaryAiBmp, maxDim = 320)
                if (secondaryUri != null) {
                    secondaryAiBmp = MedicinePackageAnalyzer.loadPackageBitmapFromUri(appContext, secondaryUri, maxDim = 1280)
                    secondaryThumb = createPreviewThumbnail(secondaryAiBmp, maxDim = 320)
                }
                _packageScanState.value = PackageScanUiState.Analyzing(
                    primaryPreview = primaryThumb,
                    secondaryPreview = secondaryThumb
                )

                val result = packageAnalyzer.analyzePackagePhotos(
                    primaryBitmap = primaryAiBmp,
                    secondaryBitmap = secondaryAiBmp,
                    existingCatalog = uiState.value.medicines
                )
                val expiryMillis = InvoiceAnalyzer.parseIsoDateToMillis(result.expiryDateIso)
                _packageScanState.value = PackageScanUiState.Result(
                    DetectedPackageInfo(
                        name = result.name,
                        genericName = result.genericName,
                        manufacturer = result.manufacturer,
                        category = result.category,
                        unit = result.unit,
                        barcode = result.barcode,
                        batchNumber = result.batchNumber,
                        expiryDateMillis = expiryMillis,
                        expiryDateIso = result.expiryDateIso,
                        packageType = result.packageType,
                        matchedMedicineId = result.matchedMedicineId,
                        detectionNotes = result.detectionNotes,
                        primaryPreviewBitmap = primaryThumb,
                        secondaryPreviewBitmap = secondaryThumb
                    )
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Package photo AI analysis timed out", e)
                _packageScanState.value = PackageScanUiState.Error(
                    message = InvoiceAnalyzer.formatIndonesianAiError(
                        e,
                        defaultMessage = "Waktu pembacaan foto kemasan habis. Periksa koneksi internet lalu coba lagi."
                    ),
                    primaryPreview = primaryThumb,
                    secondaryPreview = secondaryThumb
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Package photo AI analysis failed", e)
                _packageScanState.value = PackageScanUiState.Error(
                    message = InvoiceAnalyzer.formatIndonesianAiError(
                        e,
                        defaultMessage = "Gagal membaca label box atau botol obat."
                    ),
                    primaryPreview = primaryThumb,
                    secondaryPreview = secondaryThumb
                )
            } finally {
                primaryAiBmp?.recycle()
                secondaryAiBmp?.recycle()
            }
        }
    }

    fun resetPackageScanState() {
        lastPrimaryPackageUri = null
        lastSecondaryPackageUri = null
        _packageScanState.value = PackageScanUiState.Idle
    }

    // --- Barcode Warehouse Operations ---
    fun handleWarehouseBarcodeScan(barcode: String, quickSubtractOne: Boolean = false) {
        val warehouse = uiState.value.activeWarehouse ?: return
        viewModelScope.launch {
            val clean = barcode.trim()
            val localCatalog = uiState.value.medicines
            val localMatch = localCatalog.firstOrNull {
                it.barcode.equals(clean, ignoreCase = true)
            } ?: if (localCatalog.isEmpty()) {
                repository.findMedicineByBarcode(warehouse.id, currentUserId, clean)
            } else {
                null
            }

            if (localMatch != null) {
                if (quickSubtractOne) {
                    if (localMatch.stock > 0) {
                        adjustStock(
                            medicineId = localMatch.id,
                            delta = -1,
                            reason = "Scan Barcode Keluar (-1)"
                        )
                    } else {
                        _snackbar.value = "Stok ${localMatch.name} sudah habis (0)"
                    }
                } else {
                    _pendingScanResult.value = WarehouseScanResult.ExistingMedicine(localMatch)
                }
            } else {
                _pendingScanResult.value = WarehouseScanResult.NewBarcode(clean)
                _snackbar.value = "Barcode $clean belum terdaftar. Silakan lengkapi data obat baru."
            }
        }
    }

    fun clearPendingScanResult() {
        _pendingScanResult.value = null
    }

    fun saveMedicine(medicine: Medicine, onSuccess: (Medicine) -> Unit = {}) {
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        viewModelScope.launch {
            val isCreate = medicine.id.isBlank()
            val res = repository.saveMedicine(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                medicine = medicine,
                actorUid = currentUserId,
                actorName = currentUserName,
                cachedCatalog = uiState.value.medicines.takeIf { it.isNotEmpty() }
            )
            res.onSuccess { saved ->
                _snackbar.value = when {
                    isCreate && saved.stock > medicine.stock -> {
                        "Stok ${saved.name} ditambahkan (+${medicine.stock}), total ${saved.stock} ${saved.unit}"
                    }
                    isCreate -> "Obat ${saved.name} ditambahkan ke gudang"
                    else -> "Data ${saved.name} berhasil diperbarui"
                }
                if (uiState.value.autoNotifyEnabled && saved.stock <= saved.minStock) {
                    notifier.notifyLowStock(listOf(saved))
                }
                onSuccess(saved)
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menyimpan data obat")
            }
        }
    }

    fun adjustStock(
        medicineId: String,
        delta: Int,
        reason: String,
        newBatchNumber: String? = null,
        newExpiryMillis: Long? = null,
        newSupplierName: String? = null
    ) {
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        viewModelScope.launch {
            val knownSuppliers = uiState.value.availableSuppliers
            val res = repository.adjustStock(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                medicineId = medicineId,
                delta = delta,
                reason = reason,
                actorUid = currentUserId,
                actorName = currentUserName,
                newBatchNumber = newBatchNumber,
                newExpiryMillis = newExpiryMillis,
                newSupplierName = newSupplierName,
                knownSuppliers = knownSuppliers
            )
            res.onSuccess { updated ->
                _snackbar.value = "Stok ${updated.name} kini ${updated.stock} ${updated.unit}"
                if (uiState.value.autoNotifyEnabled && updated.stock <= updated.minStock) {
                    notifier.notifyLowStock(listOf(updated))
                }
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal memperbarui stok obat")
            }
        }
    }

    fun withdrawExpiredBatch(
        medicine: Medicine,
        batchNumber: String = medicine.batchNumber,
        expiryDateMillis: Long = medicine.expiryDateMillis
    ) {
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        if (medicine.stock <= 0) {
            _snackbar.value = "Stok batch ini sudah 0"
            return
        }
        viewModelScope.launch {
            val res = repository.withdrawSpecificBatch(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                medicineId = medicine.id,
                targetBatchNumber = batchNumber,
                targetExpiryMillis = expiryDateMillis,
                actorUid = currentUserId,
                actorName = currentUserName
            )
            res.onSuccess { updated ->
                _snackbar.value = if (updated.stock <= 0 || updated.stock <= updated.minStock) {
                    "Batch $batchNumber (${updated.name}) ditarik. Item masuk ke tab Restock untuk pengisian stok baru."
                } else {
                    "Batch $batchNumber (${updated.name}) ditarik. Sisa total ${updated.stock} ${updated.unit}"
                }
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menarik batch kadaluarsa")
            }
        }
    }

    fun deleteMedicine(medicine: Medicine) {
        val warehouse = uiState.value.activeWarehouse ?: return
        viewModelScope.launch {
            val res = repository.deleteMedicine(warehouse.id, medicine.id)
            res.onSuccess {
                _snackbar.value = "${medicine.name} dihapus dari gudang"
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menghapus obat")
            }
        }
    }

    fun cleanupOldMovements(mode: MovementCleanupMode) {
        if (_isCleaningMovements.value) return
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        viewModelScope.launch {
            _isCleaningMovements.value = true
            val res = repository.cleanupOldStockMovements(
                warehouseId = warehouse.id,
                uid = currentUserId,
                mode = mode
            )
            res.onSuccess { deleted ->
                _snackbar.value = if (deleted == 0) {
                    "Tidak ada riwayat lama yang perlu dibersihkan"
                } else {
                    "Berhasil menghapus $deleted riwayat mutasi lama dari Firebase"
                }
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal membersihkan riwayat mutasi lama")
            }
            _isCleaningMovements.value = false
        }
    }

    fun commitStockOpname(
        entries: List<StockOpnameEntry>,
        note: String,
        onComplete: () -> Unit = {}
    ) {
        if (_isBatchSaving.value) return
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        if (entries.isEmpty()) {
            _snackbar.value = "Tidak ada selisih stok fisik yang perlu disesuaikan"
            onComplete()
            return
        }
        viewModelScope.launch {
            _isBatchSaving.value = true
            val res = repository.applyStockOpname(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                entries = entries,
                note = note,
                actorUid = currentUserId,
                actorName = currentUserName
            )
            res.onSuccess { count ->
                _snackbar.value = if (count == 0) {
                    "Semua stok fisik sudah sesuai dengan sistem"
                } else {
                    "Stock Opname tersimpan: $count item disesuaikan & dicatat ke log mutasi"
                }
                onComplete()
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal menyimpan hasil Stock Opname")
            }
            _isBatchSaving.value = false
        }
    }

    fun commitMultiItemOut(
        items: List<MultiScanOutItem>,
        reason: String,
        onComplete: () -> Unit = {}
    ) {
        if (_isBatchSaving.value) return
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        if (items.isEmpty()) {
            _snackbar.value = "Daftar barang keluar masih kosong"
            return
        }
        viewModelScope.launch {
            _isBatchSaving.value = true
            val res = repository.applyMultiItemDeduction(
                warehouseId = warehouse.id,
                memberUids = warehouse.memberUids,
                items = items,
                reason = reason,
                actorUid = currentUserId,
                actorName = currentUserName
            )
            res.onSuccess { updatedList ->
                val totalQty = items.sumOf { it.quantity }
                _snackbar.value = "Berhasil mengeluarkan $totalQty unit dari ${updatedList.size} obat (FEFO)"
                if (uiState.value.autoNotifyEnabled) {
                    val lowNow = updatedList.filter { it.stock <= it.minStock }
                    if (lowNow.isNotEmpty()) notifier.notifyLowStock(lowNow)
                }
                onComplete()
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal memproses pengeluaran multi-item")
            }
            _isBatchSaving.value = false
        }
    }

    fun toggleInvoicePaidStatus(invoice: InvoiceArchiveRecord) {
        val warehouse = uiState.value.activeWarehouse ?: run {
            _snackbar.value = "Gudang belum siap. Tunggu sebentar."
            return
        }
        val targetPaid = !invoice.isPaid
        viewModelScope.launch {
            val res = repository.setInvoicePaidStatus(
                warehouseId = warehouse.id,
                invoiceId = invoice.id,
                isPaid = targetPaid
            )
            res.onSuccess {
                _snackbar.value = if (targetPaid) {
                    "Faktur ${invoice.invoiceNumber} ditandai Lunas"
                } else {
                    "Faktur ${invoice.invoiceNumber} diubah ke Belum Lunas"
                }
            }.onFailure { err ->
                _snackbar.value = err.toFriendlyIndonesianMessage("Gagal memperbarui status pembayaran faktur")
            }
        }
    }

    fun toggleAutoNotification(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoLowStockNotification(enabled)
            DailyAlertSnapshotStore.updateAutoNotifyEnabled(appContext, enabled)
            if (enabled) {
                DailyAlertScheduler.schedule(appContext)
                val low = uiState.value.lowStockMedicines
                if (low.isNotEmpty()) notifier.notifyLowStock(low)
                _snackbar.value = "Notifikasi otomatis harian diaktifkan"
            } else {
                DailyAlertScheduler.cancel(appContext)
                _snackbar.value = "Notifikasi otomatis harian dimatikan"
            }
        }
    }

    fun triggerManualAlertCheck() {
        val low = uiState.value.lowStockMedicines
        val critical = uiState.value.expiredMedicines + uiState.value.criticalExpiryMedicines
        val overdueInvs = uiState.value.invoiceArchives.filter {
            InvoiceDueDateHelper.evaluate(it).status == InvoiceDueStatus.OVERDUE
        }
        val dueSoonInvs = uiState.value.invoiceArchives.filter {
            InvoiceDueDateHelper.evaluate(it).status == InvoiceDueStatus.DUE_SOON
        }
        if (low.isNotEmpty()) notifier.notifyLowStock(low)
        if (critical.isNotEmpty()) notifier.notifyExpiryWarning(critical)
        if (overdueInvs.isNotEmpty() || dueSoonInvs.isNotEmpty()) {
            notifier.notifyInvoiceDueDates(
                overdueCount = overdueInvs.size,
                dueSoonCount = dueSoonInvs.size,
                sampleLines = (overdueInvs + dueSoonInvs).map { inv ->
                    val info = InvoiceDueDateHelper.evaluate(inv)
                    "• ${inv.supplierName} (${inv.invoiceNumber}): ${info.badgeLabel}"
                }
            )
        }
        _snackbar.value = when {
            low.isEmpty() && critical.isEmpty() && overdueInvs.isEmpty() && dueSoonInvs.isEmpty() ->
                "Semua stok, kadaluarsa & jatuh tempo faktur dalam kondisi aman"
            else ->
                "Peringatan dikirim: ${low.size} restok, ${critical.size} ED kritis, ${overdueInvs.size + dueSoonInvs.size} faktur TOP"
        }
    }

    fun showMessage(message: String) {
        _snackbar.value = message
    }

    fun clearSnackbar() {
        _snackbar.value = null
    }

    private fun createPreviewThumbnail(source: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxDim) {
            return source.copy(Bitmap.Config.RGB_565, false)
        }
        val scale = maxDim.toFloat() / longest.toFloat()
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, w, h, true)
    }
}
