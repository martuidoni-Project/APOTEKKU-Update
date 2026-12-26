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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.util.BatchFefoHelper
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlinx.coroutines.delay

private val InventoryCardShape = RoundedCornerShape(18.dp)
private val InventoryActionShape = RoundedCornerShape(12.dp)

private enum class InventoryFilter(val label: String) {
    ALL("Semua"),
    LOW_STOCK("Stok Menipis"),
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
    onSaveMedicineWithDiscountMeta: ((Medicine, InvoicePbfDiscountMeta?) -> Unit)? = null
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Warehouse KPI Summary Strip
            item(key = "kpi_summary", contentType = "kpi_summary") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricHighlightCard(
                        title = "Total SKU Obat",
                        value = "${displayItems.size} Item",
                        subtitle = "$totalUnits unit di rak gudang",
                        icon = ImageVector.vectorResource(R.drawable.ic_medication),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricHighlightCard(
                        title = "Nilai Aset Gudang",
                        value = Formatters.formatCompactRupiah(totalValuation),
                        subtitle = "$lowStockCount item perlu restok",
                        icon = ImageVector.vectorResource(R.drawable.ic_inventory),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (lowStockCount > 0) {
                item(key = "low_stock_banner", contentType = "low_stock_banner") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = ApotekStatusColors.WarningBg
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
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
                                    tint = ApotekStatusColors.Warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "$lowStockCount obat mencapai batas minimum",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ApotekStatusColors.Warning,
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
                                    modifier = Modifier.testTag("banner_open_restock_button")
                                ) {
                                    Text("Lihat", color = ApotekStatusColors.Warning, fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = onCheckAlertsNow) {
                                    Text("Notif", color = ApotekStatusColors.Warning, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Search & Single-Row Quick Actions + Tools Menu
            item(key = "search_and_scan", contentType = "search_and_scan") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IosSearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Cari obat, pabrik, batch, PBF, barcode...",
                        modifier = Modifier.testTag("inventory_search_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = { showInvoiceSheet = true },
                            shape = MaterialTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("warehouse_invoice_photo_button")
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_receipt), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when (invoiceScanState) {
                                    is InvoiceScanUiState.Review -> "Faktur (${invoiceScanState.lines.size})"
                                    is InvoiceScanUiState.Analyzing -> "Memindai..."
                                    else -> "Foto Faktur"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = { showWarehouseScanner = true },
                            shape = MaterialTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("warehouse_scan_button")
                        ) {
                            Icon(painter = painterResource(R.drawable.ic_qr_scanner), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Scan Barcode",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box {
                            FilledTonalIconButton(
                                onClick = { showWarehouseToolsMenu = true },
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.testTag("warehouse_more_actions_button")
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
                            }
                        }
                    }
                }
            }

            // Stock Filter Chips
            item(key = "stock_filters", contentType = "filter_row") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text("${filter.label} ($count)") }
                        )
                    }
                }
            }

            // Category Filter Chips
            item(key = "category_filters", contentType = "filter_row") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = categories,
                        key = { it },
                        contentType = { "inventory_category_chip" }
                    ) { category ->
                        FilterChip(
                            selected = selectedCategory == category,
                            onClick = { selectedCategory = category },
                            label = { Text(category) }
                        )
                    }
                }
            }

            if (filteredItems.isEmpty()) {
                item(key = "empty_state", contentType = "empty_state") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Obat tidak ditemukan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Gunakan kata kunci lain atau scan barcode untuk menambah obat baru",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
    val disabledBg = colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val disabledFg = colorScheme.onSurface.copy(alpha = 0.38f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.surfaceContainerLowest, InventoryCardShape)
            .border(
                0.75.dp,
                colorScheme.outlineVariant.copy(alpha = 0.55f),
                InventoryCardShape
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = medicine.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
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
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = item.formattedPrice,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                    maxLines = 1
                )
                Text(
                    text = "Aset: ${item.formattedTotalValue}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Text(
            text = item.metaLine,
            style = MonoLabelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (item.batchCount > 1) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(InventoryActionShape)
                    .background(colorScheme.primaryContainer.copy(alpha = 0.42f))
                    .clickable { onViewBatches(item) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("view_batches_${medicine.id}"),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "FEFO Aktif: ${item.batchCount} Batch • Terdekat ${medicine.batchNumber} (Ketuk untuk rincian)",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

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
                        modifier = Modifier.size(20.dp)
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
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        val cashierPackPrice = cashierProduct?.effectiveUnitPrice
            ?: CashierCalculations.suggestSellPrice(medicine.buyPrice)
        val cashierUnitLabel = medicine.unit.ifBlank { "Box" }
        val retailSummary = if (cashierProduct?.hasRetailOption == true) {
            " • Eceran ${Formatters.formatRupiah(cashierProduct.effectiveRetailPrice)}/${cashierProduct.retailUnitName}"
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
            shape = RoundedCornerShape(10.dp),
            color = colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .minimumInteractiveComponentSize()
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
                            "Kasir: ${Formatters.formatRupiah(cashierPackPrice)}/$cashierUnitLabel$retailSummary"
                        } else {
                            "Kasir: Harga jual belum diatur"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Atur Harga",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.primary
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

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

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
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = true,
                modifier = Modifier
                    .defaultMinSize(minWidth = 50.dp, minHeight = 48.dp)
                    .testTag("quick_minus_one_${medicine.id}"),
                onClick = { onQuickAdjust(medicine.id, -1, "Pengeluaran Cepat Gudang (-1)") }
            )
            QuickStockActionButton(
                label = "-5",
                enabled = medicine.stock >= 5,
                containerColor = ApotekStatusColors.DangerBg,
                contentColor = ApotekStatusColors.Danger,
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = true,
                modifier = Modifier
                    .defaultMinSize(minWidth = 50.dp, minHeight = 48.dp)
                    .testTag("quick_minus_five_${medicine.id}"),
                onClick = { onQuickAdjust(medicine.id, -5, "Pengeluaran Cepat Gudang (-5)") }
            )
            QuickStockActionButton(
                label = "- Keluar",
                enabled = medicine.stock > 0,
                containerColor = ApotekStatusColors.DangerBg,
                contentColor = ApotekStatusColors.Danger,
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
                containerColor = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                disabledContainerColor = disabledBg,
                disabledContentColor = disabledFg,
                bold = false,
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
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = if (enabled) contentColor else disabledContentColor,
            maxLines = 1
        )
    }
}
