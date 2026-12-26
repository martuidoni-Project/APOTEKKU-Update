package com.example.data.remote

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Immutable
@Keep
@IgnoreExtraProperties
data class UserConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val activeWarehouseId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class WarehouseInvite(
    @DocumentId val inviteCode: String = "",
    val warehouseId: String = "",
    val warehouseName: String = "",
    val ownerId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class Warehouse(
    @DocumentId val id: String = "",
    val name: String = "",
    val ownerId: String = "",
    val inviteCode: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class MedicineBatch(
    val batchNumber: String = "",
    val expiryDateMillis: Long = System.currentTimeMillis(),
    val stock: Int = 0,
    val supplierName: String = "",
    val buyPrice: Long = 0L,
    val invoiceNumber: String = "",
    val invoiceDateIso: String = "",
    val dueDateIso: String = ""
)

@Immutable
@Keep
@IgnoreExtraProperties
data class Medicine(
    @DocumentId val id: String = "",
    val warehouseId: String = "",
    val memberUids: List<String> = emptyList(),
    val barcode: String = "",
    val name: String = "",
    val genericName: String = "",
    val category: String = "",
    val unit: String = "",
    val rackLocation: String = "",
    val buyPrice: Long = 0L,
    val stock: Int = 0,
    val minStock: Int = 10,
    val batchNumber: String = "",
    val supplierName: String = "",
    val manufacturer: String = "",
    val expiryDateMillis: Long = System.currentTimeMillis(),
    val batches: List<MedicineBatch> = emptyList(),
    val sellPrice: Long = 0L,
    val hasCustomSellPrice: Boolean = false,
    val buyDiscountPercent: Double = 0.0,
    val includeTax11: Boolean = true,
    val marginPercent: Double = 10.0,
    val unitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val retailSellPrice: Long = 0L,
    val hasCustomRetailPrice: Boolean = false,
    val pbfDiscountStatus: String = "UNRECORDED",
    val pbfDiscountPercent: Double = 0.0,
    val pbfHnaPerUnit: Long = 0L,
    val pbfDiscountSupplier: String = "",
    val pbfDiscountUpdatedAtMillis: Long = 0L,
    val pricingUpdatedAtMillis: Long = 0L,
    val updatedByUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
@Keep
@IgnoreExtraProperties
data class StockMovement(
    @DocumentId val id: String = "",
    val warehouseId: String = "",
    val memberUids: List<String> = emptyList(),
    val medicineId: String = "",
    val medicineName: String = "",
    val delta: Int = 0,
    val reason: String = "",
    val batchNumber: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val timestampMillis: Long
        get() = (createdAt ?: updatedAt)?.toDate()?.time ?: System.currentTimeMillis()
}

data class InvoiceIntakeRequestItem(
    val matchedMedicineId: String?,
    val name: String,
    val quantity: Int,
    val unit: String,
    val buyPrice: Long,
    val batchNumber: String,
    val manufacturer: String = "",
    val category: String = "",
    val expiryDateMillis: Long?,
    val forceCreateNew: Boolean = false,
    val updatePbfDiscountMeta: Boolean = false,
    val pbfHnaPerUnit: Long = 0L,
    val pbfDiscountPercent: Double = 0.0,
    val retailUnitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val updateCashierTaxMode: Boolean = false,
    val cashierIncludeTax11: Boolean = true,
    val bonusQuantity: Int = 0,
    val lineTotalPrinted: Long = 0L,
    val priceIncludesPpn: Boolean = false
)

@Immutable
@Keep
@IgnoreExtraProperties
data class InvoiceArchiveLine(
    val medicineId: String = "",
    val medicineName: String = "",
    val quantity: Int = 0,
    val unit: String = "",
    val buyPrice: Long = 0L,
    val batchNumber: String = "",
    val manufacturer: String = "",
    val expiryDateMillis: Long = 0L,
    val hnaPerUnit: Long = 0L,
    val discountPercent: Double = 0.0,
    val bonusQuantity: Int = 0,
    val lineTotalPrinted: Long = 0L,
    val priceIncludesPpn: Boolean = false
)

@Immutable
@Keep
@IgnoreExtraProperties
data class InvoiceArchiveRecord(
    @DocumentId val id: String = "",
    val warehouseId: String = "",
    val memberUids: List<String> = emptyList(),
    val invoiceNumber: String = "",
    val supplierName: String = "",
    val totalItems: Int = 0,
    val totalUnits: Int = 0,
    val totalAmount: Long = 0L,
    val items: List<InvoiceArchiveLine> = emptyList(),
    val invoiceDateIso: String = "",
    val dueDateIso: String = "",
    val statedTaxAmount: Long = 0L,
    val statedGrandTotal: Long = 0L,
    val ppnIncludedInLinePrices: Boolean = false,
    val pageCount: Int = 1,
    val isPaid: Boolean = false,
    val paidAtMillis: Long = 0L,
    val actorUid: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val timestampMillis: Long
        get() = (createdAt ?: updatedAt)?.toDate()?.time ?: System.currentTimeMillis()
}

@Immutable
data class StockOpnameEntry(
    val medicineId: String,
    val physicalStock: Int
)

@Immutable
data class MultiScanOutItem(
    val medicineId: String,
    val quantity: Int
)

