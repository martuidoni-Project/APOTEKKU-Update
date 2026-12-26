package com.example.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.example.data.ai.InvoiceCrossCheckReport
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.data.remote.StockMovement
import com.example.data.remote.Warehouse
import com.example.util.ExpiryStatus
import com.example.util.PbfPriceComparisonRow

@Immutable
data class CategoryStockStat(
    val category: String,
    val skuCount: Int,
    val totalUnits: Int,
    val valuation: Long
)

@Immutable
data class MedicineDisplayItem(
    val medicine: Medicine,
    val expiryStatus: ExpiryStatus,
    val daysLeft: Long,
    val formattedPrice: String,
    val formattedTotalValue: String,
    val supplierLabel: String,
    val subtitle: String,
    val metaLine: String,
    val searchKey: String,
    val activeBatches: List<MedicineBatch> = emptyList(),
    val batchCount: Int = 1
)

@Immutable
data class BatchExpiryItem(
    val key: String,
    val medicine: Medicine,
    val batchNumber: String,
    val expiryDateMillis: Long,
    val stock: Int,
    val expiryStatus: ExpiryStatus,
    val daysLeft: Long,
    val formattedExpiry: String,
    val batchOrder: Int,
    val totalBatchesForMedicine: Int,
    val supplierName: String = "",
    val buyPrice: Long = 0L
)

@Immutable
data class PbfSourceBreakdown(
    val key: String,
    val supplierName: String,
    val manufacturer: String,
    val totalStock: Int,
    val unit: String,
    val latestBuyPrice: Long,
    val formattedBuyPrice: String,
    val earliestExpiryMillis: Long,
    val formattedEarliestExpiry: String,
    val earliestExpiryStatus: ExpiryStatus,
    val earliestDaysLeft: Long,
    val batchCount: Int,
    val batchesSummary: String,
    val rackLocation: String,
    val searchText: String = ""
)

@Immutable
data class MedicinePbfGroup(
    val key: String,
    val medicineName: String,
    val genericName: String,
    val category: String,
    val unit: String,
    val totalStock: Int,
    val minStock: Int,
    val pbfSources: List<PbfSourceBreakdown>,
    val pbfCount: Int,
    val searchKey: String
)

@Immutable
data class PbfFilterOption(
    val supplierName: String,
    val medicineCount: Int
)

@Immutable
sealed interface WarehouseScanResult {
    data class ExistingMedicine(val medicine: Medicine) : WarehouseScanResult
    data class NewBarcode(val barcode: String) : WarehouseScanResult
}

@Immutable
data class ReviewInvoiceLine(
    val localId: Int,
    val invoiceItemName: String,
    val matchedMedicineId: String?,
    val quantity: Int,
    val unit: String,
    val buyPricePerUnit: Long,
    val batchNumber: String,
    val manufacturer: String = "",
    val category: String = "",
    val expiryDateIso: String?,
    val included: Boolean = true,
    val forceCreateNew: Boolean = false,
    val hnaPerUnit: Long = 0L,
    val discountPercent: Double = 0.0,
    val bonusQuantity: Int = 0,
    val lineTotalPrinted: Long = 0L,
    val packQuantity: Int = quantity,
    val packUnit: String = unit,
    val packBuyPricePerUnit: Long = buyPricePerUnit,
    val packContentsCount: Int = 1,
    val packContentsUnit: String = "",
    val conversionApplied: Boolean = false,
    val mathWarning: String? = null,
    val manufacturerInferred: Boolean = false,
    val manufacturerSource: String = "",
    val baseBuyPricePerUnit: Long = buyPricePerUnit,
    val basePackBuyPricePerUnit: Long = packBuyPricePerUnit,
    val priceAlreadyIncludesPpn: Boolean = false,
    val retailUnitsPerPack: Int = if (packContentsCount > 1) packContentsCount else 1,
    val retailUnitName: String = packContentsUnit.ifBlank { "Strip" },
    val skipPbfDiscountUpdate: Boolean = false,
    val updateCashierTaxMode: Boolean = false,
    val cashierIncludeTax11: Boolean = true
)

@Immutable
data class InvoiceIntakeMetadata(
    val invoiceDateIso: String? = null,
    val dueDateIso: String? = null,
    val statedTaxAmount: Long? = null,
    val statedGrandTotal: Long? = null,
    val ppnIncludedInLinePrices: Boolean = false,
    val pageCount: Int = 1
)

@Immutable
sealed interface InvoiceScanUiState {
    data object Idle : InvoiceScanUiState
    data class Analyzing(
        val previewBitmap: Bitmap?,
        val statusMessage: String? = null,
        val pageCount: Int = 1
    ) : InvoiceScanUiState
    data class Review(
        val invoiceNumber: String,
        val supplierName: String,
        val lines: List<ReviewInvoiceLine>,
        val pageCount: Int = 1,
        val invoiceDateIso: String? = null,
        val dueDateIso: String? = null,
        val crossCheckReport: InvoiceCrossCheckReport? = null,
        val ppnIncludedInLinePrices: Boolean? = null,
        val statedTaxAmount: Long? = null,
        val statedGrandTotal: Long? = null
    ) : InvoiceScanUiState
    data class Error(val message: String, val previewBitmap: Bitmap? = null) : InvoiceScanUiState
}

@Immutable
data class DetectedPackageInfo(
    val name: String,
    val genericName: String,
    val manufacturer: String,
    val category: String,
    val unit: String,
    val barcode: String,
    val batchNumber: String,
    val expiryDateMillis: Long?,
    val expiryDateIso: String?,
    val packageType: String,
    val matchedMedicineId: String?,
    val detectionNotes: String,
    val primaryPreviewBitmap: Bitmap? = null,
    val secondaryPreviewBitmap: Bitmap? = null
)

@Immutable
sealed interface PackageScanUiState {
    data object Idle : PackageScanUiState
    data class Analyzing(
        val primaryPreview: Bitmap?,
        val secondaryPreview: Bitmap? = null
    ) : PackageScanUiState
    data class Result(val info: DetectedPackageInfo) : PackageScanUiState
    data class Error(
        val message: String,
        val primaryPreview: Bitmap? = null,
        val secondaryPreview: Bitmap? = null
    ) : PackageScanUiState
}

internal data class CatalogSummary(
    val medicines: List<Medicine> = emptyList(),
    val displayItems: List<MedicineDisplayItem> = emptyList(),
    val batchExpiryItems: List<BatchExpiryItem> = emptyList(),
    val pbfMedicineItems: List<MedicinePbfGroup> = emptyList(),
    val pbfFilterOptions: List<PbfFilterOption> = emptyList(),
    val availableSuppliers: List<String> = emptyList(),
    val distinctPbfCount: Int = 0,
    val multiPbfMedicineCount: Int = 0,
    val expiredBatchCount: Int = 0,
    val criticalBatchCount: Int = 0,
    val warningBatchCount: Int = 0,
    val safeBatchCount: Int = 0,
    val lowStockMedicines: List<Medicine> = emptyList(),
    val expiredMedicines: List<Medicine> = emptyList(),
    val criticalExpiryMedicines: List<Medicine> = emptyList(),
    val warningExpiryMedicines: List<Medicine> = emptyList(),
    val categoryStats: List<CategoryStockStat> = emptyList(),
    val totalUnitsInWarehouse: Int = 0,
    val totalWarehouseValuation: Long = 0L
)

@Immutable
data class ApotekUiState(
    val isInitialized: Boolean = false,
    val currentUserId: String = "",
    val currentUserName: String = "",
    val currentUserEmail: String = "",
    val activeWarehouse: Warehouse? = null,
    val medicines: List<Medicine> = emptyList(),
    val medicineDisplayItems: List<MedicineDisplayItem> = emptyList(),
    val batchExpiryItems: List<BatchExpiryItem> = emptyList(),
    val pbfMedicineItems: List<MedicinePbfGroup> = emptyList(),
    val pbfFilterOptions: List<PbfFilterOption> = emptyList(),
    val availableSuppliers: List<String> = emptyList(),
    val distinctPbfCount: Int = 0,
    val multiPbfMedicineCount: Int = 0,
    val expiredBatchCount: Int = 0,
    val criticalBatchCount: Int = 0,
    val warningBatchCount: Int = 0,
    val safeBatchCount: Int = 0,
    val lowStockMedicines: List<Medicine> = emptyList(),
    val expiredMedicines: List<Medicine> = emptyList(),
    val criticalExpiryMedicines: List<Medicine> = emptyList(),
    val warningExpiryMedicines: List<Medicine> = emptyList(),
    val stockMovements: List<StockMovement> = emptyList(),
    val invoiceArchives: List<InvoiceArchiveRecord> = emptyList(),
    val hasMoreMovements: Boolean = false,
    val isLoadingMoreMovements: Boolean = false,
    val hasMoreInvoices: Boolean = false,
    val isLoadingMoreInvoices: Boolean = false,
    val pbfPriceComparisons: List<PbfPriceComparisonRow> = emptyList(),
    val categoryStats: List<CategoryStockStat> = emptyList(),
    val totalUnitsInWarehouse: Int = 0,
    val totalWarehouseValuation: Long = 0L,
    val autoNotifyEnabled: Boolean = true,
    val pendingScanResult: WarehouseScanResult? = null,
    val invoiceScanState: InvoiceScanUiState = InvoiceScanUiState.Idle,
    val packageScanState: PackageScanUiState = PackageScanUiState.Idle,
    val isJoiningWarehouse: Boolean = false,
    val isSharingApk: Boolean = false,
    val isCleaningMovements: Boolean = false,
    val isBatchSaving: Boolean = false,
    val syncError: String? = null,
    val snackbarMessage: String? = null
)
