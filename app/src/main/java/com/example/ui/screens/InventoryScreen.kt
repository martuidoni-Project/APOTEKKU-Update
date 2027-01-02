package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.InvoicePbfDiscountMeta
import com.example.data.local.cashier.PbfDiscountStatus
import com.example.data.remote.Medicine
import com.example.data.remote.MultiScanOutItem
import com.example.data.remote.StockOpnameEntry
import com.example.ui.DetectedPackageInfo
import com.example.ui.InvoiceScanUiState
import com.example.ui.MedicineDisplayItem
import com.example.ui.PriceCloudSyncState
import java.text.NumberFormat
import java.util.Locale
import com.example.ui.PackageScanUiState
import com.example.ui.ReviewInvoiceLine
import com.example.ui.WarehouseScanResult
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.CashierPriceEditDialog
import com.example.ui.components.ExpiryStatusPill
import com.example.ui.components.InvoiceScanSheet
import com.example.ui.components.IosAlertPopup
import com.example.ui.components.IosSearchBar
import com.example.ui.components.MedicinePhotoSheet
import com.example.ui.components.MetricHighlightCard
import com.example.ui.components.MultiItemScanOutSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.StockOpnameSheet
import com.example.ui.components.StockStatusPill
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.TabularTitleSmall
import com.example.util.BatchFefoHelper
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlinx.coroutines.delay

private val InventoryCardShape = RoundedCornerShape(20.dp)
private val InventoryActionShape = RoundedCornerShape(12.dp)

private enum class InventoryFilter(val label: String) {
    ALL("Semua"),
    LOW_STOCK("Menipis"),
    OUT_OF_STOCK("Habis")
}

@Composable
fun InventoryScreen(
    medicines: List<Medicine>,
    displayItems: List<MedicineDisplayItem>,
    availableSuppliers: List<String> = emptyList(),
    lowStockCount: Int,
    totalUnits: Int,
    totalValuation: Long,
    pendingScanResult: WarehouseScanResult?,
    invoiceScanState: InvoiceScanUiState,
    packageScanState: PackageScanUiState = PackageScanUiState.Idle,
    onScanBarcode: (barcode: String, quickSubtractOne: Boolean) -> Unit,
    onClearPendingScan: () -> Unit,
    onAnalyzeInvoicePhoto: (Uri) -> Unit,
    onAnalyzeInvoicePhotos: (List<Uri>) -> Unit = { uris -> uris.firstOrNull()?.let(onAnalyzeInvoicePhoto) },
    onAppendInvoicePhotos: (List<Uri>) -> Unit = {},
    onRetryInvoiceScan: () -> Unit = {},
    onConfirmInvoiceIntake: (
        invoiceNumber: String,
        supplierName: String,
        lines: List<ReviewInvoiceLine>,
        metadata: com.example.ui.InvoiceIntakeMetadata
    ) -> Unit,
    onResetInvoiceScan: () -> Unit,
    onAnalyzePackagePhoto: (Uri) -> Unit = {},
    onAnalyzeSecondPackageSide: (Uri) -> Unit = {},
    onResetPackageScan: () -> Unit = {},
    onSaveMedicine: (Medicine) -> Unit,
    onAdjustStock: (medicineId: String, delta: Int, reason: String, newBatch: String?, newExpiryMillis: Long?, newSupplierName: String?) -> Unit,
    onDeleteMedicine: (Medicine) -> Unit,
    onCheckAlertsNow: () -> Unit,
    onOpenRestockWatch: () -> Unit = {},
    isBatchSaving: Boolean = false,
    onCommitStockOpname: (entries: List<StockOpnameEntry>, note: String, onDone: () -> Unit) -> Unit = { _, _, _ -> },
    onCommitMultiItemOut: (items: List<MultiScanOutItem>, reason: String, onDone: () -> Unit) -> Unit = { _, _, _ -> },
    cashierProductsById: Map<String, CashierProduct> = emptyMap(),
    onUpdateCashierPricingAndRetail: (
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
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdatePbfDiscountStatus: (
        medicineId: String,
        status: PbfDiscountStatus,
        discountPercent: Double
    ) -> Unit = { _, _, _ -> },
    onSaveMedicineWithDiscountMeta: ((Medicine, InvoicePbfDiscountMeta?) -> Unit)? = null,
    priceCloudSyncState: PriceCloudSyncState = PriceCloudSyncState.Idle,
    onSyncAllPricesToCloud: () -> Unit = {},
    onDismissPriceCloudSync: () -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedSearchQuery = ""
        } else {
            delay(120)
            debouncedSearchQuery = searchQuery
        }
    }
    var activeFilter by remember { mutableStateOf(InventoryFilter.ALL) }
    var selectedCategory by remember { mutableStateOf("Semua") }
    var showFormDialog by remember { mutableStateOf(false) }
    var prefillBarcodeForNew by remember { mutableStateOf<String?>(null) }
    var prefillPackageForForm by remember { mutableStateOf<DetectedPackageInfo?>(null) }
    var editingMedicine by remember { mutableStateOf<Medicine?>(null) }
    var restockingMedicine by remember { mutableStateOf<Medicine?>(null) }
    var restockInitialAddMode by remember { mutableStateOf(true) }
    var prefillRestockBatch by remember { mutableStateOf<String?>(null) }
    var prefillRestockExpiryMillis by remember { mutableStateOf<Long?>(null) }
    var deletingMedicine by remember { mutableStateOf<Medicine?>(null) }
    var viewingBatchesItem by remember { mutableStateOf<MedicineDisplayItem?>(null) }
    var showWarehouseScanner by remember { mutableStateOf(false) }
    var showInvoiceSheet by remember { mutableStateOf(false) }
    var showPackagePhotoSheet by remember { mutableStateOf(false) }
    var showStockOpnameSheet by remember { mutableStateOf(false) }
    var showMultiScanOutSheet by remember { mutableStateOf(false) }
    var showWarehouseToolsMenu by remember { mutableStateOf(false) }
    var lastUsedSupplierForNew by remember { mutableStateOf<String?>(null) }
    var lastUsedRackForNew by remember { mutableStateOf<String?>(null) }
    var pricingMedicine by remember { mutableStateOf<Medicine?>(null) }
    var showPriceSyncDialog by remember { mutableStateOf(false) }

    LaunchedEffect(pendingScanResult) {
        when (pendingScanResult) {
            is WarehouseScanResult.ExistingMedicine -> {
                restockInitialAddMode = true
                restockingMedicine = pendingScanResult.medicine
                onClearPendingScan()
            }
            is WarehouseScanResult.NewBarcode -> {
                editingMedicine = null
                prefillPackageForForm = null
                prefillBarcodeForNew = pendingScanResult.barcode
                onResetPackageScan()
                showFormDialog = true
                onClearPendingScan()
            }
            null -> Unit
        }
    }

    val (categories, lowCount, outCount) = remember(displayItems) {
        val catSet = LinkedHashSet<String>(BatchFefoHelper.PHARMACY_CATEGORIES)
        var low = 0
        var out = 0
        for (item in displayItems) {
            val med = item.medicine
            val normalizedCat = BatchFefoHelper.normalizeCategory(med.category, med.name)
            catSet.add(normalizedCat)
            if (med.stock <= 0) out++
            else if (med.stock <= med.minStock) low++
        }
        Triple(listOf("Semua") + catSet.toList(), low, out)
    }

    val filteredItems by remember(displayItems, debouncedSearchQuery, activeFilter, selectedCategory) {
        derivedStateOf {
            val preparedQuery = MedicineMatcher.prepareSearchQuery(debouncedSearchQuery)
            displayItems.filter { item ->
                val med = item.medicine
                val matchesFilter = when (activeFilter) {
                    InventoryFilter.ALL -> true
                    InventoryFilter.LOW_STOCK -> med.stock <= med.minStock && med.stock > 0
                    InventoryFilter.OUT_OF_STOCK -> med.stock <= 0
                }
                val normalizedCat = BatchFefoHelper.normalizeCategory(med.category, med.name)
                val matchesCategory = selectedCategory == "Semua" ||
                    normalizedCat == selectedCategory ||
                    med.category == selectedCategory
                val matchesQuery = preparedQuery.isEmpty || MedicineMatcher.matchesPreparedQuery(item.searchKey, preparedQuery)
                matchesFilter && matchesCategory && matchesQuery
            }
        }
    }

    val handleQuickAdjust: (String, Int, String) -> Unit = remember(onAdjustStock) {
        { medId, delta, reason -> onAdjustStock(medId, delta, reason, null, null, null) }
    }
    val handleOpenStockOut: (Medicine) -> Unit = remember {
        { med ->
            prefillRestockBatch = null
            prefillRestockExpiryMillis = null
            onResetPackageScan()
            restockInitialAddMode = false
            restockingMedicine = med
        }
    }
    val handleOpenStockIn: (Medicine) -> Unit = remember {
        { med ->
            prefillRestockBatch = null
            prefillRestockExpiryMillis = null
            onResetPackageScan()
            restockInitialAddMode = true
            restockingMedicine = med
        }
    }
    val handleEdit: (Medicine) -> Unit = remember {
        { med ->
            editingMedicine = med
            prefillBarcodeForNew = null
            prefillPackageForForm = null
            onResetPackageScan()
            showFormDialog = true
        }
    }
    val handleDelete: (Medicine) -> Unit = remember {
        { med -> deletingMedicine = med }
    }
    val handleViewBatches: (MedicineDisplayItem) -> Unit = remember {
        { item -> viewingBatchesItem = item }
    }

    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Warehouse KPI Summary Strip
            item(key = "kpi_summary", contentType = "kpi_summary") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricHighlightCard(
                        title = "Total SKU",
                        value = "${displayItems.size}",
                        subtitle = "$totalUnits unit tersimpan",
                        icon = ImageVector.vectorResource(R.drawable.ic_medication),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricHighlightCard(
                        title = "Aset Gudang",
                        value = Formatters.formatCompactRupiah(totalValuation),
                        subtitle = "$lowStockCount perlu restok",
                        icon = ImageVector.vectorResource(R.drawable.ic_inventory),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (lowStockCount > 0) {
                item(key = "low_stock_banner", contentType = "low_stock_banner") {
                    val warningColor = ApotekStatusColors.Warning
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .drawBehind {
                                drawRoundRect(
                                    color = warningColor,
                                    topLeft = Offset(0f, size.height * 0.2f),
                                    size = Size(3.5.dp.toPx(), size.height * 0.6f),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                )
                            }
                            .border(
                                width = 0.75.dp,
                                color = warningColor.copy(alpha = 0.30f),
                                shape = RoundedCornerShape(16.dp)
                            ),
                        shape = RoundedCornerShape(16.dp),
                        color = ApotekStatusColors.WarningBg
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Notifications,
                                    contentDescription = null,
                                    tint = warningColor,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "$lowStockCount obat menipis",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = warningColor,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                TextButton(
                                    onClick = onOpenRestockWatch,
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.testTag("banner_open_restock_button")
                                ) {
                                    Text("Lihat", color = warningColor, fontWeight = FontWeight.Bold)
                                }
                                TextButton(
                                    onClick = onCheckAlertsNow,
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Text("Notif", color = warningColor, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Search & Elevated Primary Actions + Tools Menu
            item(key = "search_and_scan", contentType = "search_and_scan") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IosSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Cari obat, batch, PBF, barcode...",
                        modifier = Modifier.testTag("inventory_search_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { showInvoiceSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 0.dp,
                                pressedElevation = 0.dp
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1.15f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("warehouse_invoice_photo_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_receipt),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when (invoiceScanState) {
                                    is InvoiceScanUiState.Review -> "Faktur (${invoiceScanState.lines.size})"
                                    is InvoiceScanUiState.Analyzing -> "Memindai..."
                                    else -> "Foto Faktur"
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        FilledTonalButton(
                            onClick = { showWarehouseScanner = true },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(0.95f)
                                .defaultMinSize(minHeight = 48.dp)
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .testTag("warehouse_scan_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_qr_scanner),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Scan",
                                maxLines = 1,
                                softWrap = false,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box {
                            FilledTonalIconButton(
                                onClick = { showWarehouseToolsMenu = true },
                                shape = RoundedCornerShape(14.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .border(
                                        width = 0.75.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .testTag("warehouse_more_actions_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Alat gudang lainnya"
                                )
                            }
                            DropdownMenu(
                                expanded = showWarehouseToolsMenu,
                                onDismissRequest = { showWarehouseToolsMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("Foto Box / Botol Sirup", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Isi data & cek ED cepat lewat foto",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_camera),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        showWarehouseToolsMenu = false
                                        onResetPackageScan()
                                        showPackagePhotoSheet = true
                                    },
                                    modifier = Modifier.testTag("warehouse_package_photo_button")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("Scan Keluar Multi-Item", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Keluar banyak obat sekaligus (FEFO)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_qr_scanner),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        showWarehouseToolsMenu = false
                                        showMultiScanOutSheet = true
                                    },
                                    modifier = Modifier.testTag("warehouse_multi_scan_out_button")
                                )
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("Stock Opname Rak", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Hitung stok fisik & samakan ke sistem",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_inventory),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        showWarehouseToolsMenu = false
                                        showStockOpnameSheet = true
                                    },
                                    modifier = Modifier.testTag("warehouse_stock_opname_button")
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text("Sinkronkan Semua Harga ke Cloud", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                "Samakan harga Kasir Web dengan Kasir APK",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    },
                                    onClick = {
                                        showWarehouseToolsMenu = false
                                        showPriceSyncDialog = true
                                        onSyncAllPricesToCloud()
                                    },
                                    modifier = Modifier.testTag("warehouse_sync_prices_cloud_button")
                                )
                            }
                        }
                    }
                }
            }

            // Compact Pill Filters (Stock Status + Category)
            item(key = "combined_filters", contentType = "filter_row") {
                val colorScheme = MaterialTheme.colorScheme
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            items = InventoryFilter.entries,
                            key = { it.name },
                            contentType = { "inventory_stock_filter_chip" }
                        ) { filter ->
                            val count = when (filter) {
                                InventoryFilter.ALL -> displayItems.size
                                InventoryFilter.LOW_STOCK -> lowCount
                                InventoryFilter.OUT_OF_STOCK -> outCount
                            }
                            val isSelected = activeFilter == filter
                            FilterChip(
                                selected = isSelected,
                                onClick = { activeFilter = filter },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.primaryContainer,
                                    selectedLabelColor = colorScheme.onPrimaryContainer,
                                    containerColor = colorScheme.surfaceContainerLowest
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = colorScheme.outlineVariant.copy(alpha = 0.65f),
                                    selectedBorderColor = colorScheme.primary.copy(alpha = 0.55f)
                                ),
                                label = {
                                    Text(
                                        text = "${filter.label} ($count)",
                                        maxLines = 1,
                                        softWrap = false,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            items = categories,
                            key = { it },
                            contentType = { "inventory_category_chip" }
                        ) { category ->
                            val isSelected = selectedCategory == category
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedCategory = category },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colorScheme.secondaryContainer,
                                    selectedLabelColor = colorScheme.onSecondaryContainer,
                                    containerColor = colorScheme.surfaceContainerLowest
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = colorScheme.outlineVariant.copy(alpha = 0.55f),
                                    selectedBorderColor = colorScheme.primary.copy(alpha = 0.35f)
                                ),
                                label = {
                                    Text(
                                        text = category,
                                        maxLines = 1,
                                        softWrap = false,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }

                    val hasActiveFilter = activeFilter != InventoryFilter.ALL ||
                        selectedCategory != "Semua" ||
                        searchQuery.isNotBlank()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hasActiveFilter) {
                                "${filteredItems.size} dari ${displayItems.size} obat"
                            } else {
                                "Daftar Stok • ${filteredItems.size} Obat"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant
                        )
                        if (hasActiveFilter) {
                            Text(
                                text = "Reset filter",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable {
                                        activeFilter = InventoryFilter.ALL
                                        selectedCategory = "Semua"
                                        searchQuery = ""
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (filteredItems.isEmpty()) {
                item(key = "empty_state", contentType = "empty_state") {
                    val primaryColor = MaterialTheme.colorScheme.primary
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .border(
                                0.75.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                InventoryCardShape
                            ),
                        shape = InventoryCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(primaryColor.copy(alpha = 0.12f))
                                    .border(1.dp, primaryColor.copy(alpha = 0.25f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(
                                text = "Obat tidak ditemukan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Coba kata kunci lain, reset filter, atau scan barcode untuk menambah obat baru.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(
                    items = filteredItems,
                    key = { it.medicine.id },
                    contentType = { "medicine_card" }
                ) { item ->
                    InventoryMedicineCard(
                        item = item,
                        cashierProduct = cashierProductsById[item.medicine.id],
                        onEditCashierPrice = { pricingMedicine = it },
                        onQuickAdjust = handleQuickAdjust,
                        onOpenStockOut = handleOpenStockOut,
                        onOpenStockIn = handleOpenStockIn,
                        onEdit = handleEdit,
                        onDelete = handleDelete,
                        onViewBatches = handleViewBatches
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScrollToTopButton(
                listState = listState,
                showAfterItemIndex = 3,
                testTag = "inventory_scroll_to_top_button"
            )
            FloatingActionButton(
                onClick = {
                    editingMedicine = null
                    prefillBarcodeForNew = null
                    prefillPackageForForm = null
                    onResetPackageScan()
                    showFormDialog = true
                },
                shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp
                ),
                modifier = Modifier.testTag("inventory_add_fab"),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah obat baru")
            }
        }
    }

    if (showWarehouseScanner) {
        val sampleMedicines = remember(medicines) { medicines.take(4) }
        BarcodeScannerSheet(
            title = "Scan Barcode Gudang",
            quickSampleMedicines = sampleMedicines,
            showQuickSubtractOption = true,
            onBarcodeDetected = { code -> onScanBarcode(code, false) },
            onBarcodeDetectedWithMode = onScanBarcode,
            onDismiss = { showWarehouseScanner = false }
        )
    }

    if (showInvoiceSheet) {
        InvoiceScanSheet(
            scanState = invoiceScanState,
            catalogMedicines = medicines,
            cashierProductsById = cashierProductsById,
            onPhotoSelected = onAnalyzeInvoicePhoto,
            onPhotosSelected = onAnalyzeInvoicePhotos,
            onAppendInvoicePhotos = onAppendInvoicePhotos,
            onRetryAnalyze = onRetryInvoiceScan,
            onConfirmIntake = { inv, sup, lines, metadata ->
                onConfirmInvoiceIntake(inv, sup, lines, metadata)
                showInvoiceSheet = false
            },
            onReset = onResetInvoiceScan,
            onDismiss = { showInvoiceSheet = false }
        )
    }

    if (showPackagePhotoSheet) {
        MedicinePhotoSheet(
            scanState = packageScanState,
            catalogMedicines = medicines,
            onPrimaryPhotoSelected = onAnalyzePackagePhoto,
            onSecondaryPhotoSelected = onAnalyzeSecondPackageSide,
            onProceedAddStock = { existingMed, info ->
                showPackagePhotoSheet = false
                onResetPackageScan()
                prefillRestockBatch = info.batchNumber.takeIf { it.isNotBlank() }
                prefillRestockExpiryMillis = info.expiryDateMillis
                restockInitialAddMode = true
                restockingMedicine = existingMed
            },
            onProceedCreateNew = { info ->
                showPackagePhotoSheet = false
                onResetPackageScan()
                editingMedicine = null
                prefillBarcodeForNew = info.barcode.takeIf { it.isNotBlank() }
                prefillPackageForForm = info
                showFormDialog = true
            },
            onReset = onResetPackageScan,
            onDismiss = { showPackagePhotoSheet = false }
        )
    }

    if (showFormDialog) {
        val editingCashierProduct = editingMedicine?.let { cashierProductsById[it.id] }
        MedicineFormDialog(
            initial = editingMedicine,
            initialCashierProduct = editingCashierProduct,
            initialDiscountStatus = editingCashierProduct?.pbfDiscountStatus ?: PbfDiscountStatus.UNRECORDED,
            initialDiscountPercent = editingCashierProduct?.pbfDiscountPercent ?: 0.0,
            prefillBarcode = prefillBarcodeForNew,
            prefillPackage = prefillPackageForForm,
            catalogMedicines = medicines,
            availableSuppliers = availableSuppliers,
            defaultSupplier = lastUsedSupplierForNew,
            defaultRack = lastUsedRackForNew,
            packageScanState = packageScanState,
            onAnalyzePackagePhoto = onAnalyzePackagePhoto,
            onAnalyzeSecondPackageSide = onAnalyzeSecondPackageSide,
            onResetPackageScan = onResetPackageScan,
            onSave = { med, discountMeta ->
                lastUsedSupplierForNew = med.supplierName.takeIf { it.isNotBlank() }
                lastUsedRackForNew = med.rackLocation.takeIf { it.isNotBlank() }
                if (onSaveMedicineWithDiscountMeta != null) {
                    onSaveMedicineWithDiscountMeta(med, discountMeta)
                } else {
                    onSaveMedicine(med)
                }
                showFormDialog = false
                prefillBarcodeForNew = null
                prefillPackageForForm = null
                onResetPackageScan()
            },
            onSaveAndContinue = { med, discountMeta ->
                lastUsedSupplierForNew = med.supplierName.takeIf { it.isNotBlank() }
                lastUsedRackForNew = med.rackLocation.takeIf { it.isNotBlank() }
                if (onSaveMedicineWithDiscountMeta != null) {
                    onSaveMedicineWithDiscountMeta(med, discountMeta)
                } else {
                    onSaveMedicine(med)
                }
                prefillBarcodeForNew = null
                prefillPackageForForm = null
                onResetPackageScan()
            },
            onSwitchToRestock = { existingMed, batch, expiryMillis ->
                showFormDialog = false
                prefillBarcodeForNew = null
                prefillPackageForForm = null
                onResetPackageScan()
                prefillRestockBatch = batch?.takeIf { it.isNotBlank() }
                prefillRestockExpiryMillis = expiryMillis
                restockInitialAddMode = true
                restockingMedicine = existingMed
            },
            onDismiss = {
                showFormDialog = false
                prefillBarcodeForNew = null
                prefillPackageForForm = null
                onResetPackageScan()
            }
        )
    }

    val restockTarget = restockingMedicine
    if (restockTarget != null) {
        RestockDialog(
            medicine = restockTarget,
            availableSuppliers = availableSuppliers,
            initialAddMode = restockInitialAddMode,
            initialBatchNumber = prefillRestockBatch,
            initialExpiryMillis = prefillRestockExpiryMillis,
            packageScanState = packageScanState,
            onAnalyzePackagePhoto = onAnalyzePackagePhoto,
            onAnalyzeSecondPackageSide = onAnalyzeSecondPackageSide,
            onResetPackageScan = onResetPackageScan,
            onConfirm = { delta, reason, newBatch, newExpiry, newSupplier ->
                onAdjustStock(restockTarget.id, delta, reason, newBatch, newExpiry, newSupplier)
                restockingMedicine = null
                prefillRestockBatch = null
                prefillRestockExpiryMillis = null
                onResetPackageScan()
            },
            onDismiss = {
                restockingMedicine = null
                prefillRestockBatch = null
                prefillRestockExpiryMillis = null
                onResetPackageScan()
            }
        )
    }

    val deleteTarget = deletingMedicine
    if (deleteTarget != null) {
        IosAlertPopup(
            title = "Hapus Obat dari Gudang?",
            message = "Hapus ${deleteTarget.name} (${deleteTarget.barcode}) dari daftar stok gudang?",
            confirmLabel = "Hapus",
            isDestructive = true,
            onConfirm = {
                onDeleteMedicine(deleteTarget)
                deletingMedicine = null
            },
            onDismiss = { deletingMedicine = null }
        )
    }

    val priceTarget = pricingMedicine
    if (priceTarget != null) {
        val targetCashierProduct = cashierProductsById[priceTarget.id] ?: CashierProduct(
            medicineId = priceTarget.id,
            barcode = priceTarget.barcode,
            name = priceTarget.name,
            genericName = priceTarget.genericName,
            category = priceTarget.category,
            unit = priceTarget.unit.ifBlank { "Box" },
            buyPrice = priceTarget.buyPrice,
            sellPrice = CashierCalculations.suggestSellPrice(priceTarget.buyPrice),
            hasCustomSellPrice = false,
            warehouseStock = priceTarget.stock,
            pendingSoldQty = 0,
            manufacturer = priceTarget.manufacturer,
            rackLocation = priceTarget.rackLocation
        )
        CashierPriceEditDialog(
            product = targetCashierProduct,
            onSave = { discPct, includeTax11, marginPct, packPrice, customPack, unitsPerPack, retailUnit, retailPrice, customRetail ->
                onUpdateCashierPricingAndRetail(
                    priceTarget.id,
                    discPct,
                    includeTax11,
                    marginPct,
                    packPrice,
                    customPack,
                    unitsPerPack,
                    retailUnit,
                    retailPrice,
                    customRetail
                )
                pricingMedicine = null
            },
            onUpdatePbfDiscountStatus = { status, discPct ->
                onUpdatePbfDiscountStatus(priceTarget.id, status, discPct)
            },
            onDismiss = { pricingMedicine = null }
        )
    }

    val batchInspectItem = viewingBatchesItem
    if (batchInspectItem != null) {
        BatchBreakdownDialog(
            item = batchInspectItem,
            onDismiss = { viewingBatchesItem = null },
            onAddNewBatch = {
                viewingBatchesItem = null
                restockInitialAddMode = true
                restockingMedicine = batchInspectItem.medicine
            },
            onDeductFefo = {
                viewingBatchesItem = null
                restockInitialAddMode = false
                restockingMedicine = batchInspectItem.medicine
            }
        )
    }

    if (showPriceSyncDialog) {
        val numberFmt = remember { NumberFormat.getIntegerInstance(Locale("in", "ID")) }
        val isRunning = priceCloudSyncState is PriceCloudSyncState.Running
        AlertDialog(
            onDismissRequest = {
                if (!isRunning) {
                    showPriceSyncDialog = false
                    onDismissPriceCloudSync()
                }
            },
            title = {
                Text(
                    text = "Sinkron Harga ke Cloud",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (priceCloudSyncState) {
                        PriceCloudSyncState.Idle -> {
                            Text("Menyiapkan daftar harga dari database lokal...")
                        }
                        is PriceCloudSyncState.Running -> {
                            val progress = if (priceCloudSyncState.total > 0) {
                                (priceCloudSyncState.processed.toFloat() / priceCloudSyncState.total.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            Text(
                                text = "Menyinkronkan ${numberFmt.format(priceCloudSyncState.processed)} / ${numberFmt.format(priceCloudSyncState.total)} barang...",
                                fontWeight = FontWeight.SemiBold
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Mohon tunggu hingga selesai. Stok dan batch obat tidak akan berubah.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is PriceCloudSyncState.Completed -> {
                            val hasMissing = priceCloudSyncState.missingOrFailedCount > 0
                            Text(
                                text = if (hasMissing) {
                                    "Sinkron selesai: ${numberFmt.format(priceCloudSyncState.syncedCount)} berhasil, ${numberFmt.format(priceCloudSyncState.missingOrFailedCount)} tidak ditemukan/gagal dari ${numberFmt.format(priceCloudSyncState.totalCount)} barang."
                                } else {
                                    "Berhasil menyinkronkan ${numberFmt.format(priceCloudSyncState.syncedCount)} harga barang ke Cloud. Kasir Web kini menampilkan harga yang sama dengan Kasir APK."
                                },
                                color = if (hasMissing) ApotekStatusColors.Warning else ApotekStatusColors.Safe,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (priceCloudSyncState.sampleMissingNames.isNotEmpty()) {
                                Text(
                                    text = "Contoh gagal/tidak ditemukan di Firestore: ${priceCloudSyncState.sampleMissingNames.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        is PriceCloudSyncState.Failed -> {
                            Text(
                                text = "Sinkronisasi gagal: ${priceCloudSyncState.message}",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                if (!isRunning) {
                    Button(
                        onClick = {
                            showPriceSyncDialog = false
                            onDismissPriceCloudSync()
                        }
                    ) {
                        Text("Tutup")
                    }
                }
            }
        )
    }

    if (showStockOpnameSheet) {
        StockOpnameSheet(
            medicines = medicines,
            isSaving = isBatchSaving,
            onCommitOpname = { entries, note ->
                onCommitStockOpname(entries, note) {
                    showStockOpnameSheet = false
                }
            },
            onDismiss = {
                if (!isBatchSaving) showStockOpnameSheet = false
            }
        )
    }

    if (showMultiScanOutSheet) {
        MultiItemScanOutSheet(
            medicines = medicines,
            isSaving = isBatchSaving,
            onCommitMultiOut = { items, reason ->
                onCommitMultiItemOut(items, reason) {
                    showMultiScanOutSheet = false
                }
            },
            onDismiss = {
                if (!isBatchSaving) showMultiScanOutSheet = false
            }
        )
    }
}

@Composable
private fun InventoryMedicineCard(
    item: MedicineDisplayItem,
    cashierProduct: CashierProduct?,
    onEditCashierPrice: (Medicine) -> Unit,
    onQuickAdjust: (medicineId: String, delta: Int, reason: String) -> Unit,
    onOpenStockOut: (Medicine) -> Unit,
    onOpenStockIn: (Medicine) -> Unit,
    onEdit: (Medicine) -> Unit,
    onDelete: (Medicine) -> Unit,
    onViewBatches: (MedicineDisplayItem) -> Unit
) {
    val medicine = item.medicine
    val colorScheme = MaterialTheme.colorScheme
    val disabledBg = colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val disabledFg = colorScheme.onSurface.copy(alpha = 0.34f)
    val statusAccent = when {
        medicine.stock <= 0 -> ApotekStatusColors.Danger
        medicine.stock <= medicine.minStock -> ApotekStatusColors.Warning
        else -> ApotekStatusColors.Safe
    }
    val stockTarget = (medicine.minStock * 3).coerceAtLeast(10)
    val stockRatio = (medicine.stock.toFloat() / stockTarget.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(InventoryCardShape)
            .background(colorScheme.surfaceContainerLowest)
            .drawBehind {
                drawRoundRect(
                    color = statusAccent.copy(alpha = 0.85f),
                    topLeft = Offset(0f, 14.dp.toPx()),
                    size = Size(3.5.dp.toPx(), (size.height - 28.dp.toPx()).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
            .border(
                width = 0.85.dp,
                color = if (medicine.stock <= medicine.minStock) {
                    statusAccent.copy(alpha = 0.34f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
                shape = InventoryCardShape
            )
            .padding(start = 15.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header row: clear name + aligned tabular price
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = medicine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.supplierLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.border(
                        0.6.dp,
                        colorScheme.primary.copy(alpha = 0.24f),
                        RoundedCornerShape(10.dp)
                    )
                ) {
                    Text(
                        text = item.formattedPrice,
                        style = TabularTitleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "Aset ${item.formattedTotalValue}",
                    style = MonoLabelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        // Monospace batch / rack / ED telemetry strip
        Text(
            text = item.metaLine,
            style = MonoLabelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        // Subtle visual stock level indicator bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.5.dp)
                .clip(CircleShape)
                .background(statusAccent.copy(alpha = 0.14f))
        ) {
            if (stockRatio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(stockRatio)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    statusAccent.copy(alpha = 0.72f),
                                    statusAccent
                                )
                            )
                        )
                )
            }
        }

        if (item.batchCount > 1) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(InventoryActionShape)
                    .background(colorScheme.primaryContainer.copy(alpha = 0.42f))
                    .border(
                        0.6.dp,
                        colorScheme.primary.copy(alpha = 0.24f),
                        InventoryActionShape
                    )
                    .clickable { onViewBatches(item) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("view_batches_${medicine.id}"),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "FEFO Aktif: ${item.batchCount} Batch • Terdekat ${medicine.batchNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Status pills + edit/delete controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StockStatusPill(
                    stock = medicine.stock,
                    minStock = medicine.minStock,
                    unit = medicine.unit
                )
                if (medicine.stock > 0) {
                    ExpiryStatusPill(
                        status = item.expiryStatus,
                        daysRemaining = item.daysLeft
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onEdit(medicine) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit data obat",
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onDelete(medicine) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Hapus obat",
                        tint = colorScheme.error,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Inset cashier pricing strip
        val cashierPackPrice = cashierProduct?.effectiveUnitPrice
            ?: CashierCalculations.suggestSellPrice(medicine.buyPrice)
        val cashierUnitLabel = medicine.unit.ifBlank { "Box" }
        val retailSummary = if (cashierProduct?.hasRetailOption == true) {
            " • Ecer ${Formatters.formatRupiah(cashierProduct.effectiveRetailPrice)}/${cashierProduct.retailUnitName}"
        } else {
            ""
        }
        val discountStatus = cashierProduct?.pbfDiscountStatus ?: PbfDiscountStatus.UNRECORDED
        val discountBadgeLabel = discountStatus.badgeText(cashierProduct?.pbfDiscountPercent ?: 0.0)
        val (discBg, discFg) = when (discountStatus) {
            PbfDiscountStatus.DISCOUNTED -> ApotekStatusColors.SafeBg to ApotekStatusColors.Safe
            PbfDiscountStatus.NO_DISCOUNT -> ApotekStatusColors.InfoBg to ApotekStatusColors.Info
            PbfDiscountStatus.UNRECORDED -> ApotekStatusColors.WarningBg to ApotekStatusColors.Warning
        }
        Surface(
            onClick = { onEditCashierPrice(medicine) },
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surfaceContainerLow.copy(alpha = 0.78f),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .minimumInteractiveComponentSize()
                .border(
                    0.6.dp,
                    colorScheme.outlineVariant.copy(alpha = 0.45f),
                    RoundedCornerShape(12.dp)
                )
                .testTag("inventory_cashier_price_${medicine.id}")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (cashierPackPrice > 0L) {
                            "Kasir ${Formatters.formatRupiah(cashierPackPrice)}/$cashierUnitLabel$retailSummary"
                        } else {
                            "Harga jual kasir belum diatur"
                        },
                        style = MonoLabelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Atur",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary,
                        modifier = Modifier
                            .background(colorScheme.primary.copy(alpha = 0.12f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = discBg,
                        modifier = Modifier.testTag("inventory_discount_badge_${medicine.id}")
                    ) {
                        Text(
                            text = discountBadgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = discFg,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (cashierProduct != null &&
                        discountStatus == PbfDiscountStatus.DISCOUNTED &&
                        cashierProduct.pbfHnaPerUnit > 0L
                    ) {
                        Text(
                            text = "HNA ${Formatters.formatRupiah(cashierProduct.pbfHnaPerUnit)}",
                            style = MonoLabelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Bottom quick stock action row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickStockActionButton(
                label = "-1",
                enabled = medicine.stock > 0,
                containerColor = ApotekStatusColors.DangerBg,
                contentColor = ApotekStatusColors.Danger,
                borderColor = ApotekStatusColors.Danger.copy(alpha = 0.24f),
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = true,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("quick_minus_one_${medicine.id}"),
                onClick = { onQuickAdjust(medicine.id, -1, "Pengeluaran Cepat Gudang (-1)") }
            )
            QuickStockActionButton(
                label = "-5",
                enabled = medicine.stock >= 5,
                containerColor = ApotekStatusColors.DangerBg,
                contentColor = ApotekStatusColors.Danger,
                borderColor = ApotekStatusColors.Danger.copy(alpha = 0.24f),
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = true,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("quick_minus_five_${medicine.id}"),
                onClick = { onQuickAdjust(medicine.id, -5, "Pengeluaran Cepat Gudang (-5)") }
            )
            QuickStockActionButton(
                label = "- Keluar",
                enabled = medicine.stock > 0,
                containerColor = ApotekStatusColors.DangerBg,
                contentColor = ApotekStatusColors.Danger,
                borderColor = ApotekStatusColors.Danger.copy(alpha = 0.24f),
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = false,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("open_stock_out_${medicine.id}"),
                onClick = { onOpenStockOut(medicine) }
            )
            QuickStockActionButton(
                label = "+ Masuk",
                enabled = true,
                containerColor = colorScheme.primaryContainer,
                contentColor = colorScheme.onPrimaryContainer,
                borderColor = colorScheme.primary.copy(alpha = 0.28f),
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = true,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("open_stock_in_${medicine.id}"),
                onClick = { onOpenStockIn(medicine) }
            )
        }
    }
}

@Composable
private fun QuickStockActionButton(
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color,
    disabledContainerColor: Color,
    disabledContentColor: Color,
    bold: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(InventoryActionShape)
            .background(if (enabled) containerColor else disabledContainerColor)
            .border(
                width = 0.65.dp,
                color = if (enabled) borderColor else Color.Transparent,
                shape = InventoryActionShape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (enabled) contentColor else disabledContentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}
