package com.example.ui

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierCartItem
import com.example.data.local.cashier.CashierLocalRepository
import com.example.data.local.cashier.CashierPaymentMethod
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.CashierSaleRecord
import com.example.data.local.cashier.CashierShiftReport
import com.example.data.local.cashier.CashierShiftSummary
import com.example.data.local.cashier.InvoicePbfDiscountMeta
import com.example.data.local.cashier.PbfDiscountStatus
import com.example.data.local.cashier.toCashierProduct
import com.example.data.remote.Medicine
import com.example.data.remote.toFriendlyIndonesianMessage
import com.example.data.repository.FirestoreWarehouseRepository
import com.example.util.Formatters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "CashierVM"

@Immutable
sealed interface PriceCloudSyncState {
    data object Idle : PriceCloudSyncState
    data class Running(val processed: Int, val total: Int) : PriceCloudSyncState
    data class Completed(
        val syncedCount: Int,
        val missingOrFailedCount: Int,
        val totalCount: Int,
        val sampleMissingNames: List<String> = emptyList()
    ) : PriceCloudSyncState
    data class Failed(
        val message: String,
        val syncedBeforeFailure: Int = 0,
        val totalCount: Int = 0
    ) : PriceCloudSyncState
}

@Immutable
data class CashierUiState(
    val warehouseId: String = "",
    val warehouseName: String = "Apotek Firdaus Farma",
    val products: List<CashierProduct> = emptyList(),
    val cart: List<CashierCartItem> = emptyList(),
    val pendingSales: List<CashierSaleRecord> = emptyList(),
    val allSales: List<CashierSaleRecord> = emptyList(),
    val shiftHistory: List<CashierShiftReport> = emptyList(),
    val shiftSummary: CashierShiftSummary = CashierShiftSummary(0, 0, 0L, 0L, 0L, 0),
    val lastReceipt: CashierSaleRecord? = null,
    val isCheckingOut: Boolean = false,
    val isSyncingShift: Boolean = false,
    val priceCloudSyncState: PriceCloudSyncState = PriceCloudSyncState.Idle,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val cartSubtotal: Long get() = CashierCalculations.calculateSubtotal(cart)
    val cartItemCount: Int get() = cart.sumOf { it.quantity }
    val pendingSaleCount: Int get() = shiftSummary.pendingCount
}

@OptIn(ExperimentalCoroutinesApi::class)
class CashierViewModel(
    private val localRepository: CashierLocalRepository,
    private val warehouseRepository: FirestoreWarehouseRepository,
    private val currentUserId: String,
    private val currentUserName: String
) : ViewModel() {

    private val activeWarehouseId = MutableStateFlow("")
    private var activeMemberUids: List<String> = emptyList()
    private val cartState = MutableStateFlow<List<CashierCartItem>>(emptyList())

    private val _uiState = MutableStateFlow(CashierUiState())
    val uiState: StateFlow<CashierUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            activeWarehouseId
                .flatMapLatest { whId ->
                    if (whId.isBlank()) {
                        flowOf(
                            Triple(
                                emptyList<com.example.data.local.cashier.CashierCatalogCacheEntity>(),
                                emptyList<CashierSaleRecord>(),
                                emptyList<CashierShiftReport>()
                            )
                        )
                    } else {
                        combine(
                            localRepository.observeCatalogCache(whId),
                            localRepository.observeSales(whId),
                            localRepository.observeShiftHistory(whId)
                        ) { catalog, sales, shifts ->
                            Triple(catalog, sales, shifts)
                        }
                    }
                }
                .combine(cartState) { (catalog, sales, shifts), cart ->
                    val pendingSales = sales.filterNot { it.synced }
                    val rawProducts = catalog.map { it.toCashierProduct() }
                    val rawProductById = rawProducts.associateBy { it.medicineId }
                    val pendingBoxesByMed = CashierCalculations.pendingSoldByMedicine(pendingSales, rawProductById)
                    val pendingBaseUnitsByMed = CashierCalculations.pendingSoldBaseUnitsByMedicine(pendingSales, rawProductById)
                    val products = rawProducts.map { p ->
                        p.copy(
                            pendingSoldQty = pendingBoxesByMed[p.medicineId] ?: 0,
                            pendingSoldRetailUnits = pendingBaseUnitsByMed[p.medicineId] ?: 0
                        )
                    }
                    val productById = products.associateBy { it.medicineId }
                    val reconciledCart = cart.mapNotNull { item ->
                        val p = productById[item.medicineId] ?: return@mapNotNull item
                        val effectiveIsRetail = item.isRetail && p.hasRetailOption
                        val unitPrice = if (effectiveIsRetail) p.effectiveRetailPrice else p.effectiveUnitPrice
                        val unitLabel = if (effectiveIsRetail) p.retailUnitName else p.unit
                        val maxForLine = if (effectiveIsRetail) p.totalRetailUnitsAvailable else p.availableStock
                        item.copy(
                            unit = unitLabel,
                            unitPrice = unitPrice,
                            isRetail = effectiveIsRetail,
                            unitsPerPack = p.unitsPerPack.coerceAtLeast(1),
                            maxAvailableStock = maxForLine,
                            quantity = item.quantity.coerceAtMost(maxForLine.coerceAtLeast(1))
                        )
                    }
                    val summary = CashierCalculations.buildShiftSummary(pendingSales)
                    _uiState.update { prev ->
                        prev.copy(
                            products = products,
                            cart = reconciledCart,
                            pendingSales = pendingSales,
                            allSales = sales,
                            shiftHistory = shifts,
                            shiftSummary = summary
                        )
                    }
                }
                .collect { }
        }
    }

    /**
     * Called whenever the online warehouse state updates. Silently refreshes the local Room
     * catalog cache without blocking the cashier screen.
     */
    fun updateWarehouseContext(
        warehouseId: String,
        warehouseName: String,
        memberUids: List<String>,
        medicines: List<Medicine>
    ) {
        if (warehouseId.isBlank()) return
        val changedWarehouse = activeWarehouseId.value != warehouseId
        activeMemberUids = memberUids
        _uiState.update {
            it.copy(
                warehouseId = warehouseId,
                warehouseName = warehouseName.ifBlank { "Apotek Firdaus Farma" }
            )
        }
        if (changedWarehouse) {
            cartState.value = emptyList()
            activeWarehouseId.value = warehouseId
        }
        if (medicines.isNotEmpty()) {
            viewModelScope.launch {
                runCatching {
                    localRepository.syncCatalogFromWarehouse(warehouseId, medicines)
                }.onFailure { err ->
                    Log.w(TAG, "Failed to cache warehouse catalog locally", err)
                }
            }
        }
    }

    fun addProductToCart(product: CashierProduct, isRetail: Boolean = false) {
        val useRetail = isRetail && product.hasRetailOption
        val unitCostInBase = if (useRetail) 1 else if (product.hasRetailOption) product.unitsPerPack else 1
        val unitLabel = if (useRetail) product.retailUnitName else product.unit
        val unitPrice = if (useRetail) product.effectiveRetailPrice else product.effectiveUnitPrice
        val totalBaseAvailable = product.totalRetailUnitsAvailable

        if (totalBaseAvailable < unitCostInBase) {
            emitError(
                if (useRetail) "Stok ${product.name} habis di kasir offline."
                else "Stok ${product.unit} utuh ${product.name} tidak mencukupi."
            )
            return
        }
        val targetKey = CashierCalculations.cartKeyFor(product.medicineId, useRetail)
        cartState.update { current ->
            val alreadyConsumedBase = current
                .filter { it.medicineId == product.medicineId }
                .sumOf { it.retailUnitsConsumed }
            val remainingBase = (totalBaseAvailable - alreadyConsumedBase).coerceAtLeast(0)
            if (remainingBase < unitCostInBase) {
                val hint = if (product.hasRetailOption) {
                    "Sisa stok ${product.name} hanya $remainingBase ${product.retailUnitName}."
                } else {
                    "Maksimal $totalBaseAvailable ${product.unit} tersedia."
                }
                emitError(hint)
                return@update current
            }
            val existingIdx = current.indexOfFirst { it.cartKey == targetKey }
            if (existingIdx >= 0) {
                val existing = current[existingIdx]
                current.toMutableList().apply {
                    set(
                        existingIdx,
                        existing.copy(
                            quantity = existing.quantity + 1,
                            unitPrice = unitPrice,
                            maxAvailableStock = if (useRetail) totalBaseAvailable else product.availableStock
                        )
                    )
                }
            } else {
                current + CashierCartItem(
                    medicineId = product.medicineId,
                    barcode = product.barcode,
                    name = product.name,
                    unit = unitLabel,
                    unitPrice = unitPrice,
                    quantity = 1,
                    maxAvailableStock = if (useRetail) totalBaseAvailable else product.availableStock,
                    isRetail = useRetail,
                    unitsPerPack = product.unitsPerPack.coerceAtLeast(1)
                )
            }
        }
    }

    fun addByBarcode(rawBarcode: String): Boolean {
        val code = rawBarcode.trim()
        if (code.isBlank()) return false
        val found = _uiState.value.products.firstOrNull {
            it.barcode.trim().equals(code, ignoreCase = true)
        }
        return if (found != null) {
            addProductToCart(found, isRetail = false)
            emitMessage("Ditambahkan: ${found.name}")
            true
        } else {
            emitError("Barcode $code tidak ditemukan di katalog kasir.")
            false
        }
    }

    fun incrementCartItem(cartKey: String) {
        cartState.update { current ->
            val idx = current.indexOfFirst { it.cartKey == cartKey }
            if (idx < 0) return@update current
            val item = current[idx]
            val product = _uiState.value.products.firstOrNull { it.medicineId == item.medicineId }
            val unitCostInBase = if (item.isRetail) 1 else if (product?.hasRetailOption == true) product.unitsPerPack else 1
            val totalBaseAvailable = product?.totalRetailUnitsAvailable ?: item.maxAvailableStock
            val alreadyConsumedBase = current
                .filter { it.medicineId == item.medicineId }
                .sumOf { it.retailUnitsConsumed }
            val remainingBase = (totalBaseAvailable - alreadyConsumedBase).coerceAtLeast(0)
            if (remainingBase < unitCostInBase) {
                val unitHint = if (product?.hasRetailOption == true) product.retailUnitName else item.unit
                emitError("Sisa stok tersedia hanya $remainingBase $unitHint.")
                return@update current
            }
            current.toMutableList().apply {
                set(idx, item.copy(quantity = item.quantity + 1))
            }
        }
    }

    fun decrementCartItem(cartKey: String) {
        cartState.update { current ->
            val idx = current.indexOfFirst { it.cartKey == cartKey }
            if (idx < 0) return@update current
            val item = current[idx]
            if (item.quantity <= 1) {
                current.filterNot { it.cartKey == cartKey }
            } else {
                current.toMutableList().apply {
                    set(idx, item.copy(quantity = item.quantity - 1))
                }
            }
        }
    }

    fun removeCartItem(cartKey: String) {
        cartState.update { current -> current.filterNot { it.cartKey == cartKey } }
    }

    fun clearCart() {
        cartState.value = emptyList()
    }

    fun updateProductSellPrice(medicineId: String, newPrice: Long) {
        val safePrice = CashierCalculations.roundUpToCashStep(newPrice.coerceAtLeast(0L))
        viewModelScope.launch {
            localRepository.updateSellPrice(medicineId, safePrice)
            cartState.update { current ->
                current.map { item ->
                    if (item.medicineId == medicineId && !item.isRetail) item.copy(unitPrice = safePrice) else item
                }
            }
            val whId = activeWarehouseId.value
            val cached = localRepository.getCatalogProductById(medicineId)
            val cloudSyncRes = if (whId.isNotBlank() && cached != null) {
                val resolved = CashierCalculations.resolveFinalPricingForCloud(
                    cached.copy(sellPrice = safePrice, hasCustomSellPrice = true)
                )
                warehouseRepository.updateMedicinePricingAndRetail(
                    warehouseId = whId,
                    medicineId = medicineId,
                    buyDiscountPercent = cached.buyDiscountPercent,
                    includeTax11 = cached.includeTax11,
                    marginPercent = resolved.marginPercent,
                    sellPrice = resolved.sellPrice,
                    hasCustomSellPrice = true,
                    unitsPerPack = cached.unitsPerPack,
                    retailUnitName = cached.retailUnitName,
                    retailSellPrice = resolved.retailSellPrice,
                    hasCustomRetailPrice = cached.hasCustomRetailPrice
                ).onFailure { err ->
                    Log.w(TAG, "Failed to sync quick sellPrice update to Firestore", err)
                }
            } else {
                null
            }
            val baseMsg = "Harga jual diperbarui: ${Formatters.formatRupiah(safePrice)}"
            val msg = when {
                cloudSyncRes?.isSuccess == true -> "$baseMsg (tersinkron ke Cloud)"
                cloudSyncRes?.isFailure == true -> {
                    val reason = cloudSyncRes.exceptionOrNull()
                        ?.toFriendlyIndonesianMessage("gagal kirim ke server")
                        .orEmpty()
                    "$baseMsg (tersimpan lokal: $reason)"
                }
                else -> baseMsg
            }
            emitMessage(msg)
        }
    }

    fun updateProductPricingAndRetail(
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
        fallbackMedicine: Medicine? = null
    ) {
        val safePackCount = unitsPerPack.coerceAtLeast(1)
        val safeRetailUnit = retailUnitName.trim().ifBlank { "Strip" }
        val safeDisc = buyDiscountPercent.coerceIn(0.0, 95.0)
        val safeMargin = if (marginPercent.isFinite()) marginPercent.coerceIn(0.0, 500.0) else CashierCalculations.DEFAULT_MARGIN_PERCENT
        val effectiveBuyPrice = _uiState.value.products
            .firstOrNull { it.medicineId == medicineId }?.buyPrice
            ?: fallbackMedicine?.buyPrice
            ?: 0L
        val safePackPrice = if (hasCustomSellPrice) {
            CashierCalculations.roundUpToCashStep(sellPrice.coerceAtLeast(0L))
        } else {
            val raw = sellPrice.coerceAtLeast(0L)
            if (raw > 0L) CashierCalculations.roundUpToCashStep(raw)
            else CashierCalculations.suggestSellPrice(
                buyPrice = effectiveBuyPrice,
                discountPercent = safeDisc,
                includeTax11 = includeTax11,
                marginPercent = safeMargin
            )
        }
        val safeHasCustomRetail = safePackCount > 1 && hasCustomRetailPrice
        val safeRetailPriceForLocal = if (safePackCount > 1) {
            if (safeHasCustomRetail) {
                CashierCalculations.roundUpToCashStep(retailSellPrice.coerceAtLeast(0L))
            } else {
                CashierCalculations.suggestRetailPrice(safePackPrice, safePackCount)
            }
        } else {
            0L
        }
        val safeRetailPriceForCloud = if (safePackCount > 1) {
            safeRetailPriceForLocal
        } else {
            safePackPrice
        }
        viewModelScope.launch {
            localRepository.updateProductPricingAndRetail(
                medicineId = medicineId,
                buyDiscountPercent = safeDisc,
                includeTax11 = includeTax11,
                marginPercent = safeMargin,
                sellPrice = safePackPrice,
                hasCustomSellPrice = hasCustomSellPrice,
                unitsPerPack = safePackCount,
                retailUnitName = safeRetailUnit,
                retailSellPrice = safeRetailPriceForLocal,
                hasCustomRetailPrice = safeHasCustomRetail,
                warehouseId = activeWarehouseId.value,
                fallbackMedicine = fallbackMedicine
            )
            cartState.update { current ->
                current.map { item ->
                    if (item.medicineId != medicineId) return@map item
                    if (item.isRetail) {
                        if (safePackCount > 1) {
                            item.copy(
                                unit = safeRetailUnit,
                                unitPrice = safeRetailPriceForLocal,
                                unitsPerPack = safePackCount
                            )
                        } else {
                            item.copy(isRetail = false, unitPrice = safePackPrice, unitsPerPack = 1)
                        }
                    } else {
                        item.copy(unitPrice = safePackPrice, unitsPerPack = safePackCount)
                    }
                }
            }
            val whId = activeWarehouseId.value
            val cloudSyncRes = if (whId.isNotBlank()) {
                warehouseRepository.updateMedicinePricingAndRetail(
                    warehouseId = whId,
                    medicineId = medicineId,
                    buyDiscountPercent = safeDisc,
                    includeTax11 = includeTax11,
                    marginPercent = safeMargin,
                    sellPrice = safePackPrice,
                    hasCustomSellPrice = hasCustomSellPrice,
                    unitsPerPack = safePackCount,
                    retailUnitName = safeRetailUnit,
                    retailSellPrice = safeRetailPriceForCloud,
                    hasCustomRetailPrice = safeHasCustomRetail
                )
            } else {
                null
            }
            val baseMsg = if (safePackCount > 1) {
                "Harga ${Formatters.formatRupiah(safePackPrice)} • Eceran ${Formatters.formatRupiah(safeRetailPriceForLocal)}/$safeRetailUnit"
            } else {
                "Harga jual disimpan: ${Formatters.formatRupiah(safePackPrice)}"
            }
            val msg = when {
                cloudSyncRes?.isSuccess == true -> "$baseMsg (tersinkron ke Cloud)"
                cloudSyncRes?.isFailure == true -> {
                    val reason = cloudSyncRes.exceptionOrNull()
                        ?.toFriendlyIndonesianMessage("gagal kirim ke server")
                        .orEmpty()
                    "$baseMsg (tersimpan lokal: $reason)"
                }
                else -> baseMsg
            }
            emitMessage(msg)
        }
    }

    fun syncAllPricesToCloud(onComplete: ((PriceCloudSyncState) -> Unit)? = null) {
        val whId = activeWarehouseId.value
        if (whId.isBlank()) {
            val failed = PriceCloudSyncState.Failed("Gudang belum aktif. Pastikan Anda sudah masuk dan online.")
            _uiState.update { it.copy(priceCloudSyncState = failed, errorMessage = failed.message) }
            onComplete?.invoke(failed)
            return
        }
        if (_uiState.value.priceCloudSyncState is PriceCloudSyncState.Running) return

        viewModelScope.launch {
            val localProducts = localRepository.getCatalogProductsSnapshot(whId)
            if (localProducts.isEmpty()) {
                val done = PriceCloudSyncState.Completed(syncedCount = 0, missingOrFailedCount = 0, totalCount = 0)
                _uiState.update {
                    it.copy(
                        priceCloudSyncState = done,
                        statusMessage = "Tidak ada obat di database lokal kasir untuk disinkronkan."
                    )
                }
                onComplete?.invoke(done)
                return@launch
            }

            val syncItems = localProducts.map { CashierCalculations.resolveFinalPricingForCloud(it) }
            val total = syncItems.size
            _uiState.update {
                it.copy(
                    priceCloudSyncState = PriceCloudSyncState.Running(processed = 0, total = total),
                    errorMessage = null
                )
            }

            val res = warehouseRepository.batchSyncMedicinePricesToCloud(
                warehouseId = whId,
                items = syncItems,
                onProgress = { processed, totalCount ->
                    _uiState.update {
                        it.copy(priceCloudSyncState = PriceCloudSyncState.Running(processed, totalCount))
                    }
                }
            )

            val finalState = res.fold(
                onSuccess = { summary ->
                    val completed = PriceCloudSyncState.Completed(
                        syncedCount = summary.syncedCount,
                        missingOrFailedCount = summary.missingOrFailedCount,
                        totalCount = summary.totalCount,
                        sampleMissingNames = summary.sampleMissingNames
                    )
                    val msg = if (summary.missingOrFailedCount > 0) {
                        "Sinkron selesai: ${summary.syncedCount} berhasil, ${summary.missingOrFailedCount} tidak ditemukan/gagal dari ${summary.totalCount} barang."
                    } else {
                        "Berhasil menyinkronkan harga ${summary.syncedCount} barang ke Cloud."
                    }
                    _uiState.update { it.copy(priceCloudSyncState = completed, statusMessage = msg) }
                    completed
                },
                onFailure = { err ->
                    val message = err.toFriendlyIndonesianMessage(
                        "Gagal menyinkronkan harga ke Cloud. Periksa koneksi internet lalu coba lagi."
                    )
                    val failed = PriceCloudSyncState.Failed(
                        message = message,
                        totalCount = total
                    )
                    _uiState.update { it.copy(priceCloudSyncState = failed, errorMessage = message) }
                    failed
                }
            )
            onComplete?.invoke(finalState)
        }
    }

    fun resetPriceCloudSyncState() {
        if (_uiState.value.priceCloudSyncState !is PriceCloudSyncState.Running) {
            _uiState.update { it.copy(priceCloudSyncState = PriceCloudSyncState.Idle) }
        }
    }

    fun exportPricingBackupJson(onResult: (Result<String>) -> Unit) {
        val whId = activeWarehouseId.value
        if (whId.isBlank()) {
            onResult(Result.failure(IllegalStateException("Gudang belum aktif. Buka aplikasi saat online dulu.")))
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                localRepository.exportPricingBackupJson(whId)
            }
            onResult(result)
        }
    }

    fun importPricingBackupJson(rawJson: String, onResult: (Result<Int>) -> Unit) {
        val whId = activeWarehouseId.value
        if (whId.isBlank()) {
            onResult(Result.failure(IllegalStateException("Gudang belum aktif. Buka aplikasi saat online dulu.")))
            return
        }
        viewModelScope.launch {
            val result = runCatching {
                localRepository.importPricingBackupJson(whId, rawJson)
            }
            result.onSuccess { count ->
                emitMessage(
                    if (count > 0) "$count pengaturan harga dipulihkan. Ketuk Sinkronkan Semua Harga ke Cloud agar Kasir Web ikut diperbarui."
                    else "File dibaca. Pengaturan akan diterapkan saat katalog tersinkron."
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed to import pricing backup JSON", err)
                emitError("Gagal memulihkan cadangan harga: ${err.localizedMessage ?: "format tidak valid"}")
            }
            onResult(result)
        }
    }

    fun recordInvoiceDiscountMetadata(
        entries: List<InvoicePbfDiscountMeta>,
        syncToCloud: Boolean = false
    ) {
        if (entries.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                localRepository.recordInvoicePbfDiscountMetadata(entries)
            }.onFailure { err ->
                Log.w(TAG, "Failed to record PBF discount metadata after invoice import", err)
            }
            if (syncToCloud) {
                val whId = activeWarehouseId.value
                if (whId.isNotBlank()) {
                    entries.forEach { entry ->
                        val medId = entry.medicineId?.takeIf { it.isNotBlank() } ?: return@forEach
                        val safeDisc = entry.discountPercent.coerceIn(0.0, 95.0)
                        val resolvedStatus = when {
                            safeDisc > 0.0 -> "DISCOUNTED"
                            entry.status == PbfDiscountStatus.DISCOUNTED -> "DISCOUNTED"
                            else -> "NO_DISCOUNT"
                        }
                        val resolvedPrice = localRepository.getCatalogProductById(medId)
                            ?.let { CashierCalculations.resolveFinalPricingForCloud(it) }
                        warehouseRepository.updateMedicinePbfDiscountStatus(
                            warehouseId = whId,
                            medicineId = medId,
                            status = resolvedStatus,
                            discountPercent = safeDisc,
                            hnaPerUnit = entry.hnaPerUnit.coerceAtLeast(0L),
                            supplierName = entry.supplierName,
                            resetManualBuyDiscount = entry.updateDiscountMeta,
                            finalSellPrice = resolvedPrice?.sellPrice,
                            finalRetailSellPrice = resolvedPrice?.retailSellPrice,
                            finalMarginPercent = resolvedPrice?.marginPercent
                        ).onFailure { err ->
                            Log.w(TAG, "Failed to sync PBF discount metadata to Firestore", err)
                        }
                    }
                }
            }
        }
    }

    fun updatePbfDiscountStatus(
        medicineId: String,
        status: PbfDiscountStatus,
        discountPercent: Double
    ) {
        viewModelScope.launch {
            runCatching {
                localRepository.updatePbfDiscountStatus(medicineId, status, discountPercent)
            }.onFailure { err ->
                Log.w(TAG, "Failed to update PBF discount status", err)
            }
            val whId = activeWarehouseId.value
            if (whId.isNotBlank() && medicineId.isNotBlank()) {
                val resolvedPrice = localRepository.getCatalogProductById(medicineId)
                    ?.let { CashierCalculations.resolveFinalPricingForCloud(it) }
                warehouseRepository.updateMedicinePbfDiscountStatus(
                    warehouseId = whId,
                    medicineId = medicineId,
                    status = status.storageKey,
                    discountPercent = discountPercent,
                    finalSellPrice = resolvedPrice?.sellPrice,
                    finalRetailSellPrice = resolvedPrice?.retailSellPrice,
                    finalMarginPercent = resolvedPrice?.marginPercent
                ).onFailure { err ->
                    Log.w(TAG, "Failed to sync PBF discount status to Firestore", err)
                }
            }
        }
    }

    fun completeSale(
        paymentMethod: CashierPaymentMethod,
        discountAmount: Long,
        amountPaid: Long,
        note: String,
        onSuccess: (CashierSaleRecord) -> Unit = {}
    ) {
        val whId = activeWarehouseId.value
        val items = cartState.value
        if (whId.isBlank()) {
            emitError("Gudang belum aktif. Buka aplikasi sekali saat online terlebih dahulu.")
            return
        }
        if (items.isEmpty()) {
            emitError("Keranjang masih kosong.")
            return
        }
        val subtotal = CashierCalculations.calculateSubtotal(items)
        val total = CashierCalculations.calculateTotal(subtotal, discountAmount)
        if (paymentMethod.isCash && amountPaid < total) {
            emitError("Uang bayar kurang dari total belanja (${Formatters.formatRupiah(total)}).")
            return
        }
        if (_uiState.value.isCheckingOut) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingOut = true, errorMessage = null) }
            runCatching {
                localRepository.recordOfflineSale(
                    warehouseId = whId,
                    cashierName = currentUserName,
                    items = items,
                    paymentMethod = paymentMethod,
                    discountAmount = discountAmount,
                    amountPaid = amountPaid,
                    note = note
                )
            }.onSuccess { sale ->
                cartState.value = emptyList()
                _uiState.update {
                    it.copy(
                        isCheckingOut = false,
                        lastReceipt = sale,
                        statusMessage = "Transaksi ${sale.receiptNumber} tersimpan offline."
                    )
                }
                onSuccess(sale)
            }.onFailure { err ->
                Log.e(TAG, "Failed saving offline sale", err)
                _uiState.update {
                    it.copy(
                        isCheckingOut = false,
                        errorMessage = "Gagal menyimpan transaksi offline. Coba lagi."
                    )
                }
            }
        }
    }

    fun dismissReceipt() {
        _uiState.update { it.copy(lastReceipt = null) }
    }

    fun voidPendingSale(saleId: String) {
        viewModelScope.launch {
            localRepository.deletePendingSale(saleId)
            emitMessage("Transaksi offline dibatalkan.")
        }
    }

    /**
     * End-of-day sync: aggregates all PENDING offline cashier sales by medicineId, deducts them
     * online from Firestore warehouse stock using FEFO batches + StockMovement audit logs, and
     * marks sales SYNCED only after the online server confirms success.
     */
    fun syncCloseShiftToWarehouse(onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        val whId = activeWarehouseId.value
        val pendingSnapshot = _uiState.value.pendingSales.filterNot { it.synced }
        if (whId.isBlank()) {
            val msg = "Gudang belum terhubung."
            emitError(msg)
            onComplete(false, msg)
            return
        }
        if (pendingSnapshot.isEmpty()) {
            val msg = "Tidak ada transaksi offline yang perlu dikirim."
            emitMessage(msg)
            onComplete(true, msg)
            return
        }
        if (_uiState.value.isSyncingShift) return

        val productsById = _uiState.value.products.associateBy { it.medicineId }
        val chunks = CashierCalculations.aggregateDeductionsForSync(pendingSnapshot, productsById)
        val summary = CashierCalculations.buildShiftSummary(pendingSnapshot)
        val reasonText = "Penjualan Kasir Offline • Tutup Shift (${summary.pendingCount} struk • ${Formatters.formatRupiah(summary.pendingRevenue)})"
            .take(160)

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingShift = true, errorMessage = null) }
            var allSuccess = true
            var failureReason: String? = null
            val updatedMedicinesFromServer = mutableListOf<Medicine>()

            for (chunk in chunks) {
                val res = warehouseRepository.applyMultiItemDeduction(
                    warehouseId = whId,
                    memberUids = activeMemberUids,
                    items = chunk,
                    reason = reasonText,
                    actorUid = currentUserId,
                    actorName = currentUserName
                )
                if (res.isFailure) {
                    allSuccess = false
                    failureReason = res.exceptionOrNull()?.localizedMessage
                    break
                } else {
                    res.getOrNull()?.let { updatedMedicinesFromServer.addAll(it) }
                }
            }

            if (allSuccess) {
                if (updatedMedicinesFromServer.isNotEmpty()) {
                    val mergedById = LinkedHashMap<String, Medicine>()
                    updatedMedicinesFromServer.forEach { mergedById[it.id] = it }
                    val existingCatalogMap = _uiState.value.products.associateBy { it.medicineId }
                    val patchedList = existingCatalogMap.values.map { p ->
                        mergedById[p.medicineId] ?: Medicine(
                            id = p.medicineId,
                            warehouseId = whId,
                            barcode = p.barcode,
                            name = p.name,
                            genericName = p.genericName,
                            category = p.category,
                            unit = p.unit,
                            rackLocation = p.rackLocation,
                            buyPrice = p.buyPrice,
                            stock = p.warehouseStock,
                            manufacturer = p.manufacturer
                        )
                    }
                    runCatching {
                        localRepository.syncCatalogFromWarehouse(whId, patchedList)
                    }
                }
                val updatedSkus = updatedMedicinesFromServer.map { it.id }.distinct().size
                val successMsg = "Berhasil kirim ${summary.pendingCount} transaksi (${summary.pendingUnits} unit, $updatedSkus produk) ke stok gudang online."
                localRepository.markSalesSyncedAndLogShift(
                    warehouseId = whId,
                    cashierName = currentUserName,
                    syncedSales = pendingSnapshot,
                    syncMessage = successMsg
                )
                _uiState.update {
                    it.copy(
                        isSyncingShift = false,
                        statusMessage = successMsg
                    )
                }
                onComplete(true, successMsg)
            } else {
                val errMsg = if (!failureReason.isNullOrBlank()) {
                    "Gagal kirim ke gudang online: $failureReason. Transaksi offline tetap aman tersimpan."
                } else {
                    "Belum terhubung ke server gudang. Transaksi offline tetap aman tersimpan — coba kirim lagi saat ada internet."
                }
                _uiState.update {
                    it.copy(
                        isSyncingShift = false,
                        errorMessage = errMsg
                    )
                }
                onComplete(false, errMsg)
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun emitMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    private fun emitError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }
}
