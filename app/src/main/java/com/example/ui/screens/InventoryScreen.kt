package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.InvoiceIntelligenceHelper
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.InvoicePbfDiscountMeta
import com.example.data.local.cashier.PbfDiscountStatus
import kotlin.math.roundToLong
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
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosPillShape
import com.example.ui.components.IosSearchBar
import com.example.ui.components.IosSheetDragHandle
import com.example.ui.components.IosSheetHeader
import com.example.ui.components.IosSheetShape
import com.example.ui.components.MedicinePhotoSheet
import com.example.ui.components.MetricHighlightCard
import com.example.ui.components.MultiItemScanOutSheet
import com.example.ui.components.PackageInlineCaptureStrip
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.SearchableOptionDialog
import com.example.ui.components.SearchableOptionItem
import com.example.ui.components.StockOpnameSheet
import com.example.ui.components.StockStatusPill
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import android.net.Uri
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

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
    onConfirmInvoiceIntake: (invoiceNumber: String, supplierName: String, lines: List<ReviewInvoiceLine>) -> Unit,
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
                    items(InventoryFilter.entries, key = { it.name }) { filter ->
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
                    items(categories, key = { it }) { category ->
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
            onConfirmIntake = { inv, sup, lines ->
                onConfirmInvoiceIntake(inv, sup, lines)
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

internal data class DuplicateMedicineMatch(
    val medicine: Medicine,
    val reason: String
)

internal enum class ManualPriceBasis(
    val label: String,
    val testTag: String,
    val hint: String,
    val addPpnToStoredPrice: Boolean,
    val cashierIncludeTax11: Boolean
) {
    NETTO(
        label = "Netto (Setelah Diskon)",
        testTag = "manual_price_mode_netto",
        hint = "Modal disimpan netto. Kasir otomatis menghitung +PPN 11% + Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = true
    ),
    INCLUDED_PPN(
        label = "Sudah Ada PPN",
        testTag = "manual_price_mode_ppn_included",
        hint = "Modal sudah termasuk PPN dari PBF (tanpa +PPN lagi). Kasir hanya menambahkan Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = false
    ),
    ADD_PPN_11(
        label = "+ PPN 11%",
        testTag = "manual_price_mode_ppn",
        hint = "Modal gudang ditambah PPN 11%. Kasir hanya menambahkan Laba 10% (tanpa PPN ganda).",
        addPpnToStoredPrice = true,
        cashierIncludeTax11 = false
    )
}

internal object MedicineFormHelper {
    val COMMON_UNITS = listOf("Box", "Strip", "Botol", "Tube", "Vial", "Sachet", "Pcs")
    val RETAIL_UNIT_CHOICES = listOf("Strip", "Lembar", "Tablet", "Kapsul", "Sachet", "Botol", "Ampul", "Pcs")
    val MIN_STOCK_PRESETS = listOf(5, 10, 20, 50)
    val DEFAULT_RACK_PRESETS = listOf("Rak A-01", "Rak A-02", "Rak B-01", "Etalase", "Kulkas")

    fun maxDayOfMonth(year: Int, month1Based: Int): Int {
        val safeMonth = month1Based.coerceIn(1, 12)
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth - 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun parseValidatedExpiryMillis(dayText: String, monthText: String, yearText: String): Long? {
        val d = dayText.trim().toIntOrNull() ?: return null
        val m = monthText.trim().toIntOrNull() ?: return null
        val y = yearText.trim().toIntOrNull() ?: return null
        if (y !in 2024..2040) return null
        if (m !in 1..12) return null
        val maxDay = maxDayOfMonth(y, m)
        if (d !in 1..maxDay) return null
        return Formatters.parseInputDateToMillis(y, m, d)
    }

    fun defaultAutoBatchCode(nowMillis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val yy = (cal.get(Calendar.YEAR) % 100).toString().padStart(2, '0')
        val mm = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        return "BCH-$yy$mm"
    }

    fun generateInternalBarcode(nowMillis: Long = System.currentTimeMillis()): String {
        return "899${(nowMillis % 1_000_000_000L).toString().padStart(9, '0')}"
    }

    fun localYmdToUtcPickerMillis(year: Int, month1Based: Int, day: Int): Long {
        val safeMonth = month1Based.coerceIn(1, 12)
        val safeDay = day.coerceIn(1, maxDayOfMonth(year, safeMonth))
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth - 1)
            set(Calendar.DAY_OF_MONTH, safeDay)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun utcPickerMillisToYmd(utcMillis: Long): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcMillis
        }
        return Triple(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun expiryPresetYmd(monthsAhead: Int, nowMillis: Long = System.currentTimeMillis()): Triple<Int, Int, Int> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, monthsAhead)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        return Triple(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun findDuplicateMedicine(
        nameInput: String,
        barcodeInput: String,
        catalog: List<Medicine>,
        excludeId: String? = null
    ): DuplicateMedicineMatch? {
        if (catalog.isEmpty()) return null
        val filtered = if (excludeId.isNullOrBlank()) catalog else catalog.filterNot { it.id == excludeId }
        if (filtered.isEmpty()) return null

        val trimmedBarcode = barcodeInput.trim()
        if (trimmedBarcode.length >= 4) {
            val barcodeMatch = filtered.firstOrNull {
                it.barcode.trim().equals(trimmedBarcode, ignoreCase = true)
            }
            if (barcodeMatch != null) {
                return DuplicateMedicineMatch(barcodeMatch, "Barcode sudah terdaftar")
            }
        }

        val trimmedName = nameInput.trim()
        if (trimmedName.length < 3) return null
        val normalizedQuery = trimmedName.lowercase()
        val exactMatch = filtered.firstOrNull {
            it.name.trim().equals(trimmedName, ignoreCase = true)
        }
        if (exactMatch != null) {
            return DuplicateMedicineMatch(exactMatch, "Nama sudah ada di gudang")
        }

        val fuzzyMatch = MedicineMatcher.findBestMatch(trimmedName, "", filtered)
        if (fuzzyMatch != null) {
            return DuplicateMedicineMatch(fuzzyMatch, "Mirip dengan obat terdaftar")
        }

        if (normalizedQuery.length >= 4) {
            val containsMatch = filtered.firstOrNull {
                it.name.trim().lowercase().contains(normalizedQuery)
            }
            if (containsMatch != null) {
                return DuplicateMedicineMatch(containsMatch, "Mirip dengan obat terdaftar")
            }
        }
        return null
    }

    fun missingFieldHints(
        name: String,
        stock: String,
        validatedExpiryMillis: Long?
    ): List<String> {
        val missing = mutableListOf<String>()
        if (name.isBlank()) missing.add("Nama Obat")
        if (stock.toIntOrNull() == null) missing.add("Stok Total")
        if (validatedExpiryMillis == null) missing.add("Tanggal ED valid")
        return missing
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun MedicineFormDialog(
    initial: Medicine?,
    initialCashierProduct: CashierProduct? = null,
    initialDiscountStatus: PbfDiscountStatus = PbfDiscountStatus.UNRECORDED,
    initialDiscountPercent: Double = 0.0,
    prefillBarcode: String?,
    prefillPackage: DetectedPackageInfo? = null,
    catalogMedicines: List<Medicine> = emptyList(),
    availableSuppliers: List<String>,
    defaultSupplier: String? = null,
    defaultRack: String? = null,
    packageScanState: PackageScanUiState = PackageScanUiState.Idle,
    onAnalyzePackagePhoto: (Uri) -> Unit = {},
    onAnalyzeSecondPackageSide: (Uri) -> Unit = {},
    onResetPackageScan: () -> Unit = {},
    onSave: (Medicine, InvoicePbfDiscountMeta?) -> Unit,
    onSaveAndContinue: ((Medicine, InvoicePbfDiscountMeta?) -> Unit)? = null,
    onSwitchToRestock: ((Medicine, batch: String?, expiryMillis: Long?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isNew = initial == null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val nameFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    val initialSupplier = remember(initial, availableSuppliers, defaultSupplier) {
        initial?.supplierName?.takeIf { it.isNotBlank() }
            ?: defaultSupplier?.takeIf { it.isNotBlank() }
            ?: availableSuppliers.firstOrNull()
            ?: "PBF Umum"
    }
    val initialPreferredSuppliers = remember(initial) {
        if (initial == null) emptyList()
        else (initial.batches.map { it.supplierName } + initial.supplierName)
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }
    var barcode by remember {
        mutableStateOf(
            initial?.barcode
                ?: prefillPackage?.barcode?.takeIf { it.isNotBlank() }
                ?: prefillBarcode
                ?: ""
        )
    }
    var name by remember { mutableStateOf(initial?.name ?: prefillPackage?.name ?: "") }
    var genericName by remember { mutableStateOf(initial?.genericName ?: prefillPackage?.genericName ?: "") }
    var category by remember {
        mutableStateOf(
            BatchFefoHelper.normalizeCategory(
                rawCategory = initial?.category ?: prefillPackage?.category,
                fallbackName = initial?.name ?: prefillPackage?.name.orEmpty()
            )
        )
    }
    var categoryEditedManually by remember {
        mutableStateOf(!isNew || prefillPackage != null)
    }
    var unit by remember { mutableStateOf(initial?.unit ?: prefillPackage?.unit ?: "Box") }
    var rackLocation by remember {
        mutableStateOf(
            initial?.rackLocation?.takeIf { it.isNotBlank() }
                ?: defaultRack?.takeIf { it.isNotBlank() }
                ?: "Rak A-01"
        )
    }
    var supplierName by remember { mutableStateOf(initialSupplier) }
    val initialManufacturer = remember(initial, prefillPackage, catalogMedicines) {
        val seed = initial?.manufacturer?.takeIf { it.isNotBlank() }
            ?: prefillPackage?.manufacturer?.takeIf { it.isNotBlank() }
            .orEmpty()
        if (seed.isNotBlank()) seed
        else {
            val seedName = initial?.name ?: prefillPackage?.name.orEmpty()
            val seedGeneric = initial?.genericName ?: prefillPackage?.genericName.orEmpty()
            MedicineMatcher.inferManufacturer(seedName, seedGeneric, catalogMedicines)
        }
    }
    var manufacturer by remember { mutableStateOf(initialManufacturer) }
    var manufacturerEditedManually by remember {
        mutableStateOf(!isNew && !initial?.manufacturer.isNullOrBlank())
    }
    var autoDetectedManufacturer by remember {
        mutableStateOf(
            if (isNew && initial?.manufacturer.isNullOrBlank() && prefillPackage?.manufacturer.isNullOrBlank()) {
                initialManufacturer
            } else ""
        )
    }
    var showManufacturerMenu by remember { mutableStateOf(false) }

    val manufacturerOptions = remember(catalogMedicines, manufacturer) {
        val seenKeys = LinkedHashMap<String, String>()
        val candidates = catalogMedicines.map { it.manufacturer } +
            listOfNotNull(manufacturer.takeIf { it.isNotBlank() }) +
            MedicineMatcher.COMMON_MANUFACTURERS
        for (raw in candidates) {
            val cleaned = MedicineMatcher.formatCleanSupplierName(raw)
            val key = MedicineMatcher.normalizeSupplierKey(cleaned)
            if (key.isNotBlank() && !seenKeys.containsKey(key)) {
                seenKeys[key] = cleaned
            }
        }
        seenKeys.values.toList()
    }

    val rackOptions = remember(catalogMedicines, rackLocation) {
        val seen = LinkedHashSet<String>()
        if (rackLocation.isNotBlank()) seen.add(rackLocation.trim())
        catalogMedicines.map { it.rackLocation.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(6)
            .forEach { seen.add(it) }
        MedicineFormHelper.DEFAULT_RACK_PRESETS.forEach { seen.add(it) }
        seen.toList().take(8)
    }

    var buyPrice by remember { mutableStateOf(initial?.buyPrice?.takeIf { it > 0L }?.toString() ?: "") }
    var discountStatus by remember { mutableStateOf(initialDiscountStatus) }
    var discountPercentText by remember {
        mutableStateOf(
            if (initialDiscountStatus == PbfDiscountStatus.DISCOUNTED && initialDiscountPercent > 0.0) {
                if (initialDiscountPercent % 1.0 == 0.0) {
                    initialDiscountPercent.toInt().toString()
                } else {
                    initialDiscountPercent.toString()
                }
            } else ""
        )
    }
    var applyDiscountToBuyPrice by remember {
        // Default to already-net when editing an item already flagged as DISCOUNTED to avoid double-deducting
        mutableStateOf(!(initial != null && initialDiscountStatus == PbfDiscountStatus.DISCOUNTED))
    }
    val initialPriceBasis = remember(initial, initialCashierProduct) {
        val includeTax = initialCashierProduct?.includeTax11 ?: initial?.includeTax11 ?: true
        if (includeTax) ManualPriceBasis.NETTO else ManualPriceBasis.INCLUDED_PPN
    }
    var priceBasis by remember { mutableStateOf(initialPriceBasis) }
    val initialRetailCount = remember(initial, initialCashierProduct) {
        (initialCashierProduct?.unitsPerPack ?: initial?.unitsPerPack ?: 1).coerceAtLeast(1)
    }
    val initialRetailUnit = remember(initial, initialCashierProduct) {
        (initialCashierProduct?.retailUnitName ?: initial?.retailUnitName).orEmpty().trim().ifBlank { "Strip" }
    }
    var retailUnitsPerPackText by remember {
        mutableStateOf(if (initialRetailCount > 1) initialRetailCount.toString() else "")
    }
    var retailUnitName by remember { mutableStateOf(initialRetailUnit) }
    var retailUnitEditedManually by remember {
        mutableStateOf(initialRetailCount > 1)
    }
    var showRetailUnitMenu by remember { mutableStateOf(false) }
    var conversionApplied by remember { mutableStateOf(false) }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "") }
    var minStock by remember { mutableStateOf(initial?.minStock?.toString() ?: "10") }
    var batchNumber by remember {
        mutableStateOf(
            initial?.batchNumber
                ?: prefillPackage?.batchNumber?.takeIf { it.isNotBlank() }
                ?: ""
        )
    }

    val existingBatches = remember(initial) {
        if (initial != null) BatchFefoHelper.normalizeBatches(initial).filter { it.stock > 0 } else emptyList()
    }

    val seedExpiryMillis = initial?.expiryDateMillis ?: prefillPackage?.expiryDateMillis
    val initCal = remember(seedExpiryMillis) {
        if (seedExpiryMillis != null && seedExpiryMillis > 0L) {
            Calendar.getInstance().apply { timeInMillis = seedExpiryMillis }
        } else null
    }
    var expDay by remember { mutableStateOf(initCal?.get(Calendar.DAY_OF_MONTH)?.toString() ?: "") }
    var expMonth by remember { mutableStateOf(initCal?.let { (it.get(Calendar.MONTH) + 1).toString() } ?: "") }
    var expYear by remember { mutableStateOf(initCal?.get(Calendar.YEAR)?.toString() ?: "") }
    var showExpiryDatePicker by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showOptionalDetails by remember {
        mutableStateOf(
            !isNew || !prefillBarcode.isNullOrBlank() || prefillPackage != null
        )
    }
    var savedCountThisSession by remember { mutableIntStateOf(0) }
    var lastSavedName by remember { mutableStateOf<String?>(null) }

    val validatedExpiryMillis = remember(expDay, expMonth, expYear) {
        MedicineFormHelper.parseValidatedExpiryMillis(expDay, expMonth, expYear)
    }
    val hasAnyExpiryInput = expDay.isNotBlank() || expMonth.isNotBlank() || expYear.isNotBlank()
    val duplicateMatch = remember(isNew, name, barcode, catalogMedicines) {
        if (!isNew) null
        else MedicineFormHelper.findDuplicateMedicine(name, barcode, catalogMedicines)
    }
    val missingHints = remember(name, stock, validatedExpiryMillis) {
        MedicineFormHelper.missingFieldHints(name, stock, validatedExpiryMillis)
    }
    val valid = missingHints.isEmpty()

    LaunchedEffect(packageScanState) {
        val detected = (packageScanState as? PackageScanUiState.Result)?.info ?: return@LaunchedEffect
        if (detected.name.isNotBlank()) name = detected.name
        if (detected.genericName.isNotBlank()) genericName = detected.genericName
        val detectedMfg = detected.manufacturer.ifBlank {
            MedicineMatcher.inferManufacturer(detected.name, detected.genericName, catalogMedicines)
        }
        if (detectedMfg.isNotBlank()) {
            manufacturer = detectedMfg
            autoDetectedManufacturer = if (detected.manufacturer.isBlank()) detectedMfg else ""
            manufacturerEditedManually = detected.manufacturer.isNotBlank()
        }
        if (detected.category.isNotBlank()) category = detected.category
        if (detected.unit.isNotBlank()) unit = detected.unit
        if (detected.barcode.isNotBlank() && barcode.isBlank()) barcode = detected.barcode
        if (detected.batchNumber.isNotBlank()) batchNumber = detected.batchNumber
        val expiryMillis = detected.expiryDateMillis
        if (expiryMillis != null && expiryMillis > 0L) {
            val cal = Calendar.getInstance().apply { timeInMillis = expiryMillis }
            expDay = cal.get(Calendar.DAY_OF_MONTH).toString()
            expMonth = (cal.get(Calendar.MONTH) + 1).toString()
            expYear = cal.get(Calendar.YEAR).toString()
        }
        showOptionalDetails = true
    }

    fun parseManualDiscountPercent(): Double {
        return discountPercentText
            .replace(',', '.')
            .toDoubleOrNull()
            ?.coerceIn(0.0, 95.0)
            ?: 0.0
    }

    fun formatPercentLabel(value: Double): String {
        return if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
    }

    fun parseRetailUnitsPerPack(): Int {
        return retailUnitsPerPackText.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 5000) ?: 1
    }

    fun resolveFinalBuyPriceAndMeta(savedMedicine: Medicine): Pair<Long, InvoicePbfDiscountMeta?> {
        val rawPrice = buyPrice.toLongOrNull() ?: 0L
        val pct = parseManualDiscountPercent()
        val resolvedName = MedicineMatcher.formatCleanDisplayName(savedMedicine.name)
        val retailCount = parseRetailUnitsPerPack()
        val safeRetailUnit = retailUnitName.trim().ifBlank { "Strip" }.take(24)
        val shouldConvertPack = isNew && conversionApplied && retailCount > 1

        val (netBasePrice, hnaBaseForMeta) = when (discountStatus) {
            PbfDiscountStatus.DISCOUNTED -> {
                if (pct > 0.0 && rawPrice > 0L) {
                    if (applyDiscountToBuyPrice) {
                        val net = (rawPrice * (1.0 - pct / 100.0)).roundToLong().coerceAtLeast(0L)
                        net to rawPrice
                    } else {
                        val estHna = if (pct < 95.0) {
                            (rawPrice / (1.0 - pct / 100.0)).roundToLong().coerceAtLeast(0L)
                        } else 0L
                        rawPrice to estHna
                    }
                } else {
                    rawPrice to 0L
                }
            }
            PbfDiscountStatus.NO_DISCOUNT -> rawPrice to rawPrice
            PbfDiscountStatus.UNRECORDED -> rawPrice to 0L
        }

        val priceWithPpn = InvoiceIntelligenceHelper.applyPpnToUnitPrice(
            baseUnitPrice = netBasePrice,
            includePpn = priceBasis.addPpnToStoredPrice
        )
        val finalUnitPrice = if (shouldConvertPack && priceWithPpn > 0L) {
            (priceWithPpn.toDouble() / retailCount.toDouble()).roundToLong().coerceAtLeast(0L)
        } else {
            priceWithPpn
        }
        val finalHnaForMeta = if (shouldConvertPack && hnaBaseForMeta > 0L) {
            (hnaBaseForMeta.toDouble() / retailCount.toDouble()).roundToLong().coerceAtLeast(0L)
        } else {
            hnaBaseForMeta
        }

        val effectiveRetailCountForMeta = if (!shouldConvertPack && retailCount > 1) retailCount else 1
        val meta = when (discountStatus) {
            PbfDiscountStatus.DISCOUNTED -> InvoicePbfDiscountMeta(
                medicineId = savedMedicine.id.takeIf { it.isNotBlank() },
                medicineName = resolvedName,
                hnaPerUnit = finalHnaForMeta,
                discountPercent = pct,
                supplierName = savedMedicine.supplierName,
                status = PbfDiscountStatus.DISCOUNTED,
                retailUnitsPerPack = effectiveRetailCountForMeta,
                retailUnitName = safeRetailUnit,
                updateDiscountMeta = true
            )
            PbfDiscountStatus.NO_DISCOUNT -> InvoicePbfDiscountMeta(
                medicineId = savedMedicine.id.takeIf { it.isNotBlank() },
                medicineName = resolvedName,
                hnaPerUnit = finalUnitPrice,
                discountPercent = 0.0,
                supplierName = savedMedicine.supplierName,
                status = PbfDiscountStatus.NO_DISCOUNT,
                retailUnitsPerPack = effectiveRetailCountForMeta,
                retailUnitName = safeRetailUnit,
                updateDiscountMeta = true
            )
            PbfDiscountStatus.UNRECORDED -> {
                val clearingExistingDiscount = initial != null && initialDiscountStatus != PbfDiscountStatus.UNRECORDED
                if (clearingExistingDiscount || effectiveRetailCountForMeta > 1) {
                    InvoicePbfDiscountMeta(
                        medicineId = savedMedicine.id.takeIf { it.isNotBlank() },
                        medicineName = resolvedName,
                        hnaPerUnit = 0L,
                        discountPercent = 0.0,
                        supplierName = savedMedicine.supplierName,
                        status = PbfDiscountStatus.UNRECORDED,
                        retailUnitsPerPack = effectiveRetailCountForMeta,
                        retailUnitName = safeRetailUnit,
                        updateDiscountMeta = clearingExistingDiscount
                    )
                } else null
            }
        }
        return finalUnitPrice to meta
    }

    fun buildMedicineFromForm(): Pair<Medicine, InvoicePbfDiscountMeta?> {
        val resolvedExpiry = validatedExpiryMillis
            ?: Formatters.parseInputDateToMillis(2027, 12, 31)
        val resolvedBarcode = barcode.trim().ifBlank {
            MedicineFormHelper.generateInternalBarcode()
        }
        val resolvedBatch = batchNumber.trim().ifBlank {
            MedicineFormHelper.defaultAutoBatchCode()
        }
        val resolvedName = name.trim()
        val rawStock = stock.toIntOrNull() ?: 0
        val retailCount = parseRetailUnitsPerPack()
        val safeRetailUnit = retailUnitName.trim().ifBlank { "Strip" }.take(24)
        val shouldConvertPack = isNew && conversionApplied && retailCount > 1
        val resolvedStock = if (shouldConvertPack) rawStock * retailCount else rawStock
        val resolvedUnit = if (shouldConvertPack) safeRetailUnit else unit.trim().ifBlank { "Box" }
        val resolvedUnitsPerPack = if (shouldConvertPack) 1 else retailCount

        val draft = Medicine(
            id = initial?.id ?: "",
            warehouseId = initial?.warehouseId ?: "",
            memberUids = initial?.memberUids ?: emptyList(),
            barcode = resolvedBarcode,
            name = resolvedName,
            genericName = genericName.trim().ifBlank { resolvedName },
            category = category.trim().ifBlank { BatchFefoHelper.CATEGORY_TABLET_KAPSUL },
            unit = resolvedUnit,
            rackLocation = rackLocation.trim().ifBlank { "Rak A-01" },
            supplierName = supplierName.trim().ifBlank { "PBF Umum" },
            manufacturer = manufacturer.trim(),
            buyPrice = buyPrice.toLongOrNull() ?: 0L,
            stock = resolvedStock,
            minStock = minStock.toIntOrNull() ?: 10,
            batchNumber = resolvedBatch,
            expiryDateMillis = resolvedExpiry,
            batches = initial?.batches ?: emptyList(),
            unitsPerPack = resolvedUnitsPerPack,
            retailUnitName = safeRetailUnit,
            includeTax11 = priceBasis.cashierIncludeTax11,
            updatedByUid = initial?.updatedByUid ?: "",
            createdAt = initial?.createdAt
        )
        val (finalBuyPrice, discountMeta) = resolveFinalBuyPriceAndMeta(draft)
        val baseMargin = initialCashierProduct?.marginPercent
            ?: initial?.marginPercent?.takeIf { it > 0.0 }
            ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
        val includeTaxForSell = priceBasis.cashierIncludeTax11
        val taxOrPricingChanged = priceBasis != initialPriceBasis ||
            resolvedUnitsPerPack != initialRetailCount ||
            (resolvedUnitsPerPack > 1 && !safeRetailUnit.equals(initialRetailUnit, ignoreCase = true)) ||
            (isNew && (priceBasis != ManualPriceBasis.NETTO || resolvedUnitsPerPack > 1))
        val keepCustomSell = initialCashierProduct?.hasCustomSellPrice == true &&
            priceBasis == initialPriceBasis
        val computedSellPrice = if (keepCustomSell) {
            initialCashierProduct?.sellPrice ?: 0L
        } else if (finalBuyPrice > 0L) {
            CashierCalculations.suggestSellPrice(
                buyPrice = finalBuyPrice,
                discountPercent = if (initialCashierProduct != null && priceBasis == initialPriceBasis) {
                    initialCashierProduct.buyDiscountPercent
                } else 0.0,
                includeTax11 = includeTaxForSell,
                marginPercent = baseMargin
            )
        } else {
            initial?.sellPrice ?: 0L
        }
        val keepCustomRetail = initialCashierProduct?.hasCustomRetailPrice == true &&
            resolvedUnitsPerPack == initialRetailCount &&
            priceBasis == initialPriceBasis
        val computedRetailPrice = if (keepCustomRetail) {
            initialCashierProduct?.retailSellPrice ?: 0L
        } else if (resolvedUnitsPerPack > 1 && computedSellPrice > 0L) {
            CashierCalculations.suggestRetailPrice(computedSellPrice, resolvedUnitsPerPack)
        } else {
            0L
        }
        val resolvedPricingUpdatedAt = if (taxOrPricingChanged) {
            System.currentTimeMillis()
        } else {
            initial?.pricingUpdatedAtMillis ?: 0L
        }
        return draft.copy(
            buyPrice = finalBuyPrice,
            sellPrice = computedSellPrice,
            hasCustomSellPrice = keepCustomSell,
            buyDiscountPercent = if (initialCashierProduct != null && priceBasis == initialPriceBasis) {
                initialCashierProduct.buyDiscountPercent
            } else 0.0,
            includeTax11 = includeTaxForSell,
            marginPercent = baseMargin,
            unitsPerPack = resolvedUnitsPerPack,
            retailUnitName = safeRetailUnit,
            retailSellPrice = computedRetailPrice,
            hasCustomRetailPrice = keepCustomRetail,
            pricingUpdatedAtMillis = resolvedPricingUpdatedAt
        ) to discountMeta
    }

    fun resetForNextEntry(savedMedicine: Medicine) {
        savedCountThisSession += 1
        lastSavedName = savedMedicine.name
        barcode = ""
        name = ""
        genericName = ""
        manufacturer = ""
        autoDetectedManufacturer = ""
        manufacturerEditedManually = false
        categoryEditedManually = false
        buyPrice = ""
        discountStatus = PbfDiscountStatus.UNRECORDED
        discountPercentText = ""
        applyDiscountToBuyPrice = true
        priceBasis = ManualPriceBasis.NETTO
        retailUnitsPerPackText = ""
        retailUnitName = "Strip"
        retailUnitEditedManually = false
        conversionApplied = false
        stock = ""
        batchNumber = ""
        expDay = ""
        expMonth = ""
        expYear = ""
        // Keep supplierName, rackLocation, minStock, category, unit ready for rapid batch entry
        coroutineScope.launch {
            scrollState.animateScrollTo(0)
            nameFocusRequester.requestFocus()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IosSheetHeader(
                title = if (isNew) "Tambah Obat Gudang" else "Edit Data Obat",
                subtitle = if (isNew) {
                    "Cukup isi nama, stok, dan tanggal ED — barcode dibuat otomatis"
                } else {
                    "Perbarui identitas obat, PBF pemasok, dan batch kadaluarsa"
                },
                onDismiss = onDismiss
            )

            AnimatedVisibility(
                visible = lastSavedName != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ApotekStatusColors.SafeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ApotekStatusColors.Safe,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tersimpan: ${lastSavedName.orEmpty()} ($savedCountThisSession barang sesi ini)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ApotekStatusColors.Safe,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isNew) {
                    PackageInlineCaptureStrip(
                        title = "Foto Box / Botol Sirup",
                        subtitle = "Isi otomatis nama, kandungan, pabrik, kategori, batch & ED",
                        scanState = packageScanState,
                        onAnalyzePrimary = onAnalyzePackagePhoto,
                        onAnalyzeSecondary = onAnalyzeSecondPackageSide,
                        onReset = onResetPackageScan,
                        cameraTestTag = "form_package_camera_button",
                        galleryTestTag = "form_package_gallery_button"
                    )
                }

                // SECTION 1: Core fast-entry fields
                IosGroupedSection(header = "Data Utama") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { updatedName ->
                                name = updatedName
                                if (!categoryEditedManually) {
                                    category = BatchFefoHelper.inferCategory(updatedName, null)
                                }
                                if (!manufacturerEditedManually || manufacturer.isBlank()) {
                                    val inferred = MedicineMatcher.inferManufacturer(updatedName, genericName, catalogMedicines)
                                    if (inferred.isNotBlank()) {
                                        manufacturer = inferred
                                        autoDetectedManufacturer = inferred
                                        manufacturerEditedManually = false
                                    } else if (manufacturer == autoDetectedManufacturer) {
                                        manufacturer = ""
                                        autoDetectedManufacturer = ""
                                    }
                                }
                            },
                            label = { Text("Nama Obat *") },
                            placeholder = { Text("Contoh: Amoxicillin 500mg") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(nameFocusRequester)
                                .testTag("medicine_form_name_input")
                        )
                        FilledTonalIconButton(
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .testTag("medicine_form_quick_barcode_scan")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_qr_scanner),
                                contentDescription = "Scan barcode kemasan",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = duplicateMatch != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        duplicateMatch?.let { match ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ApotekStatusColors.WarningBg,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.75.dp,
                                    ApotekStatusColors.Warning.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = ApotekStatusColors.Warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = match.reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ApotekStatusColors.Warning
                                        )
                                        Text(
                                            text = "${match.medicine.name} • Stok ${match.medicine.stock} ${match.medicine.unit}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (onSwitchToRestock != null) {
                                        TextButton(
                                            onClick = {
                                                onSwitchToRestock(
                                                    match.medicine,
                                                    batchNumber.takeIf { it.isNotBlank() },
                                                    validatedExpiryMillis
                                                )
                                            },
                                            modifier = Modifier.testTag("medicine_form_duplicate_restock_button")
                                        ) {
                                            Text(
                                                text = "+ Stok",
                                                fontWeight = FontWeight.Bold,
                                                color = ApotekStatusColors.Warning
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = stock,
                            onValueChange = { stock = it.filter { c -> c.isDigit() } },
                            label = { Text("Stok Total *") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Right) }
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("medicine_form_stock_input")
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Satuan") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("medicine_form_unit_input")
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MedicineFormHelper.COMMON_UNITS) { unitPreset ->
                            FilterChip(
                                selected = unit.equals(unitPreset, ignoreCase = true),
                                onClick = { unit = unitPreset },
                                label = {
                                    Text(
                                        text = unitPreset,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Tanggal Kadaluarsa *",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = expDay,
                                onValueChange = { expDay = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Tgl") },
                                placeholder = { Text("31") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Right) }
                                ),
                                singleLine = true,
                                isError = hasAnyExpiryInput && validatedExpiryMillis == null && expYear.length == 4,
                                modifier = Modifier.weight(0.9f)
                            )
                            OutlinedTextField(
                                value = expMonth,
                                onValueChange = { expMonth = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Bln") },
                                placeholder = { Text("12") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Right) }
                                ),
                                singleLine = true,
                                isError = hasAnyExpiryInput && validatedExpiryMillis == null && expYear.length == 4,
                                modifier = Modifier.weight(0.9f)
                            )
                            OutlinedTextField(
                                value = expYear,
                                onValueChange = { expYear = it.filter { c -> c.isDigit() }.take(4) },
                                label = { Text("Thn") },
                                placeholder = { Text("2027") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                ),
                                singleLine = true,
                                isError = hasAnyExpiryInput && validatedExpiryMillis == null && expYear.length == 4,
                                modifier = Modifier.weight(1.25f)
                            )
                            FilledTonalIconButton(
                                onClick = { showExpiryDatePicker = true },
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .testTag("medicine_form_expiry_picker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = "Pilih tanggal kadaluarsa dari kalender",
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        when {
                            validatedExpiryMillis != null -> {
                                val status = Formatters.getExpiryStatus(validatedExpiryMillis)
                                val days = Formatters.daysUntilExpiry(validatedExpiryMillis)
                                val statusColor = when (status) {
                                    ExpiryStatus.EXPIRED -> ApotekStatusColors.Danger
                                    ExpiryStatus.CRITICAL_30 -> ApotekStatusColors.Danger
                                    ExpiryStatus.WARNING_90 -> ApotekStatusColors.Warning
                                    ExpiryStatus.SAFE -> ApotekStatusColors.Safe
                                }
                                val daySuffix = if (days < 0) "sudah lewat ${-days} hari" else "$days hari lagi"
                                Text(
                                    text = "ED: ${Formatters.formatDateShort(validatedExpiryMillis)} • $daySuffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = statusColor
                                )
                            }
                            hasAnyExpiryInput -> {
                                val m = expMonth.toIntOrNull()
                                val y = expYear.toIntOrNull()
                                val maxDayHint = if (m != null && m in 1..12 && y != null && y in 2024..2040) {
                                    " (maks. tgl ${MedicineFormHelper.maxDayOfMonth(y, m)})"
                                } else ""
                                Text(
                                    text = "Tanggal belum valid$maxDayHint",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ApotekStatusColors.Danger
                                )
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val presets = listOf(
                                "+6 Bln" to 6,
                                "+1 Thn" to 12,
                                "+2 Thn" to 24,
                                "+3 Thn" to 36
                            )
                            items(presets) { (label, monthsAhead) ->
                                AssistChip(
                                    onClick = {
                                        val (y, m, d) = MedicineFormHelper.expiryPresetYmd(monthsAhead)
                                        expYear = y.toString()
                                        expMonth = m.toString()
                                        expDay = d.toString()
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = batchNumber,
                        onValueChange = { batchNumber = it.take(40) },
                        label = { Text("No. Batch") },
                        placeholder = { Text("Otomatis (${MedicineFormHelper.defaultAutoBatchCode()}) jika kosong") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // SECTION 2: Supplier, category & manufacturer
                IosGroupedSection(header = "Sumber PBF & Kategori") {
                    PbfSelectorField(
                        label = "PBF / Distributor *",
                        selectedSupplier = supplierName,
                        preferredMedicineSuppliers = initialPreferredSuppliers,
                        catalogSuppliers = availableSuppliers,
                        onSupplierChange = { supplierName = it },
                        selectorTestTag = "medicine_form_pbf_selector",
                        customInputTestTag = "medicine_form_pbf_custom_input"
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = {
                            category = it
                            categoryEditedManually = it.isNotBlank()
                        },
                        label = { Text("Kategori") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BatchFefoHelper.PHARMACY_CATEGORIES.forEach { presetCategory ->
                            FilterChip(
                                selected = category.equals(presetCategory, ignoreCase = true),
                                onClick = {
                                    category = presetCategory
                                    categoryEditedManually = true
                                },
                                label = { Text(presetCategory) }
                            )
                        }
                    }
                    val suggestedFromName = remember(name, genericName, catalogMedicines) {
                        MedicineMatcher.inferManufacturer(name, genericName, catalogMedicines)
                    }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = manufacturer,
                            onValueChange = { updatedMfg ->
                                manufacturer = updatedMfg.take(100)
                                manufacturerEditedManually = updatedMfg.isNotBlank()
                                if (updatedMfg != autoDetectedManufacturer) {
                                    autoDetectedManufacturer = ""
                                }
                            },
                            label = { Text("Nama Pabrik / Prinsipal") },
                            placeholder = { Text("Otomatis dari nama obat atau pilih pabrik") },
                            supportingText = when {
                                autoDetectedManufacturer.isNotBlank() && manufacturer == autoDetectedManufacturer -> {
                                    { Text("Terdeteksi otomatis dari nama obat") }
                                }
                                manufacturer.isBlank() && suggestedFromName.isBlank() -> {
                                    { Text("Pilih dari panah kanan atau ketik manual") }
                                }
                                else -> null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showManufacturerMenu = true },
                                    modifier = Modifier.testTag("medicine_form_manufacturer_picker")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Pilih pabrik dari daftar"
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("medicine_form_manufacturer_input")
                        )

                        if (showManufacturerMenu) {
                            val selectedMfgKey = MedicineMatcher.normalizeSupplierKey(manufacturer)
                            val mfgPickerItems = remember(manufacturerOptions) {
                                manufacturerOptions.map { factoryOption ->
                                    SearchableOptionItem(
                                        key = MedicineMatcher.normalizeSupplierKey(factoryOption),
                                        label = factoryOption,
                                        value = factoryOption
                                    )
                                }
                            }
                            SearchableOptionDialog(
                                title = "Pilih Pabrik / Prinsipal",
                                searchPlaceholder = "Cari nama pabrik...",
                                options = mfgPickerItems,
                                selectedKey = selectedMfgKey.takeIf { it.isNotBlank() },
                                pinnedActions = {
                                    if (suggestedFromName.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    manufacturer = suggestedFromName
                                                    autoDetectedManufacturer = suggestedFromName
                                                    manufacturerEditedManually = false
                                                    showManufacturerMenu = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Otomatis: $suggestedFromName",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                manufacturer = ""
                                                autoDetectedManufacturer = ""
                                                manufacturerEditedManually = true
                                                showManufacturerMenu = false
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Tulis Manual...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                },
                                onSelect = { option ->
                                    manufacturer = option.value
                                    autoDetectedManufacturer = ""
                                    manufacturerEditedManually = true
                                    showManufacturerMenu = false
                                },
                                onDismiss = { showManufacturerMenu = false }
                            )
                        }
                    }
                    if (manufacturer.isBlank()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(manufacturerOptions.take(8)) { quickFactory ->
                                AssistChip(
                                    onClick = {
                                        manufacturer = quickFactory
                                        autoDetectedManufacturer = ""
                                        manufacturerEditedManually = true
                                    },
                                    label = {
                                        Text(
                                            text = quickFactory.removePrefix("PT ").trim(),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (existingBatches.size > 1) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = "Obat ini memiliki ${existingBatches.size} batch aktif (FEFO). Gunakan tombol + Masuk / - Keluar untuk menambah batch baru atau mengurangi stok secara FEFO.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // SECTION 2B: Buy price, PPN basis & PBF discount status (Foto Faktur parity)
                IosGroupedSection(header = "Harga Beli, PPN & Diskon PBF") {
                    val rawPriceForPreview = buyPrice.toLongOrNull() ?: 0L
                    val parsedPctForPreview = parseManualDiscountPercent()
                    val stockQtyForPreview = stock.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val retailCountForPreview = parseRetailUnitsPerPack()
                    val netUnitPreview = if (discountStatus == PbfDiscountStatus.DISCOUNTED &&
                        parsedPctForPreview > 0.0 &&
                        applyDiscountToBuyPrice &&
                        rawPriceForPreview > 0L
                    ) {
                        (rawPriceForPreview * (1.0 - parsedPctForPreview / 100.0))
                            .roundToLong()
                            .coerceAtLeast(0L)
                    } else {
                        rawPriceForPreview
                    }
                    val finalUnitPreview = InvoiceIntelligenceHelper.applyPpnToUnitPrice(
                        baseUnitPrice = netUnitPreview,
                        includePpn = priceBasis.addPpnToStoredPrice
                    )
                    val safeRetailUnitPreview = retailUnitName.trim().ifBlank { "Strip" }
                    val effectiveUnitLabel = unit.trim().ifBlank { "Box" }

                    OutlinedTextField(
                        value = buyPrice,
                        onValueChange = { buyPrice = it.filter { c -> c.isDigit() } },
                        label = {
                            Text(
                                if (discountStatus == PbfDiscountStatus.DISCOUNTED &&
                                    parsedPctForPreview > 0.0 &&
                                    applyDiscountToBuyPrice
                                ) {
                                    "Harga Beli / HNA per $effectiveUnitLabel (Rp)"
                                } else {
                                    "Harga Beli per $effectiveUnitLabel (Rp)"
                                }
                            )
                        },
                        placeholder = { Text("Contoh: 15000") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("medicine_form_buy_price_input")
                    )

                    // Dasar harga simpan (PPN 11%) — sama seperti Foto Faktur
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Dasar harga simpan ke gudang:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ManualPriceBasis.entries.forEach { basis ->
                                    val isSelected = priceBasis == basis
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { priceBasis = basis },
                                        label = { Text(basis.label, maxLines = 1) },
                                        leadingIcon = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        modifier = Modifier.testTag(basis.testTag)
                                    )
                                }
                            }
                            Text(
                                text = priceBasis.hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (priceBasis == ManualPriceBasis.INCLUDED_PPN) {
                                    ApotekStatusColors.Safe
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    Text(
                        text = "Status Diskon dari PBF",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = discountStatus == PbfDiscountStatus.DISCOUNTED,
                            onClick = {
                                discountStatus = if (discountStatus == PbfDiscountStatus.DISCOUNTED) {
                                    PbfDiscountStatus.UNRECORDED
                                } else {
                                    if (!(initial != null && initialDiscountStatus == PbfDiscountStatus.DISCOUNTED)) {
                                        applyDiscountToBuyPrice = true
                                    }
                                    PbfDiscountStatus.DISCOUNTED
                                }
                            },
                            label = {
                                Text(
                                    text = "Sudah Diskon",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_discount_yes_chip")
                        )
                        FilterChip(
                            selected = discountStatus == PbfDiscountStatus.NO_DISCOUNT,
                            onClick = {
                                discountStatus = if (discountStatus == PbfDiscountStatus.NO_DISCOUNT) {
                                    PbfDiscountStatus.UNRECORDED
                                } else {
                                    discountPercentText = ""
                                    PbfDiscountStatus.NO_DISCOUNT
                                }
                            },
                            label = {
                                Text(
                                    text = "Tanpa Diskon (0%)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_discount_no_chip")
                        )
                    }

                    AnimatedVisibility(
                        visible = discountStatus == PbfDiscountStatus.DISCOUNTED,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = discountPercentText,
                                onValueChange = { raw ->
                                    val filtered = raw.filter { it.isDigit() || it == '.' || it == ',' }
                                    val separators = filtered.count { it == '.' || it == ',' }
                                    if (separators <= 1 && filtered.length <= 5) {
                                        discountPercentText = filtered
                                    }
                                },
                                label = { Text("Persen Diskon PBF (%, opsional)") },
                                placeholder = { Text("Contoh: 5 atau 10") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("manual_discount_percent_input")
                            )

                            if (parsedPctForPreview > 0.0 && rawPriceForPreview > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = applyDiscountToBuyPrice,
                                        onClick = { applyDiscountToBuyPrice = true },
                                        label = {
                                            Text(
                                                text = "Potong otomatis",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("manual_discount_apply_auto_chip")
                                    )
                                    FilterChip(
                                        selected = !applyDiscountToBuyPrice,
                                        onClick = { applyDiscountToBuyPrice = false },
                                        label = {
                                            Text(
                                                text = "Harga sudah netto",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("manual_discount_already_net_chip")
                                    )
                                }
                                val pctLabel = formatPercentLabel(parsedPctForPreview)
                                if (applyDiscountToBuyPrice) {
                                    Text(
                                        text = "Disimpan netto: ${Formatters.formatRupiah(netUnitPreview)} (HNA ${Formatters.formatRupiah(rawPriceForPreview)} - $pctLabel%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = ApotekStatusColors.Safe
                                    )
                                } else {
                                    Text(
                                        text = "Disimpan apa adanya: ${Formatters.formatRupiah(rawPriceForPreview)} (sudah netto setelah diskon $pctLabel%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    text = "Akan ditandai label 'Sudah Diskon' di stok gudang.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ApotekStatusColors.Safe
                                )
                            }
                        }
                    }

                    if (discountStatus == PbfDiscountStatus.NO_DISCOUNT) {
                        Text(
                            text = "Akan ditandai label 'Tanpa Diskon (0%)' di stok gudang.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (discountStatus == PbfDiscountStatus.UNRECORDED) {
                        Text(
                            text = "Belum dipilih — tampil sebagai 'Diskon: Belum Tercatat' di stok gudang.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Live ringkasan modal + PPN + subtotal (sama seperti Foto Faktur)
                    if (finalUnitPreview > 0L) {
                        val summaryParts = buildList {
                            if (discountStatus == PbfDiscountStatus.DISCOUNTED && parsedPctForPreview > 0.0) {
                                add("HNA ${Formatters.formatRupiah(rawPriceForPreview)}")
                                add("Disc ${formatPercentLabel(parsedPctForPreview)}%")
                            }
                            when (priceBasis) {
                                ManualPriceBasis.INCLUDED_PPN -> add("Sudah ada PPN (+Laba 10%)")
                                ManualPriceBasis.ADD_PPN_11 -> add("+PPN 11% (dasar ${Formatters.formatRupiah(netUnitPreview)})")
                                ManualPriceBasis.NETTO -> add("Modal ${Formatters.formatRupiah(finalUnitPreview)}")
                            }
                            if (stockQtyForPreview > 0) {
                                add("Total ${Formatters.formatRupiah(finalUnitPreview * stockQtyForPreview.toLong())}")
                            }
                        }.joinToString(" • ")
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when (priceBasis) {
                                ManualPriceBasis.INCLUDED_PPN -> ApotekStatusColors.SafeBg
                                ManualPriceBasis.ADD_PPN_11 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                ManualPriceBasis.NETTO -> MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_price_summary_banner")
                        ) {
                            Text(
                                text = summaryParts,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = when (priceBasis) {
                                    ManualPriceBasis.INCLUDED_PPN -> ApotekStatusColors.Safe
                                    ManualPriceBasis.ADD_PPN_11 -> MaterialTheme.colorScheme.primary
                                    ManualPriceBasis.NETTO -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // SECTION 2C: Eceran & Konversi Kemasan (sama seperti Foto Faktur)
                IosGroupedSection(header = "Eceran & Konversi Kemasan") {
                    val retailCount = parseRetailUnitsPerPack()
                    val safeRetailUnit = retailUnitName.trim().ifBlank { "Strip" }
                    val effectiveUnit = unit.trim().ifBlank { "Box" }
                    val rawPrice = buyPrice.toLongOrNull() ?: 0L
                    val pct = parseManualDiscountPercent()
                    val netBase = if (discountStatus == PbfDiscountStatus.DISCOUNTED &&
                        pct > 0.0 && applyDiscountToBuyPrice && rawPrice > 0L
                    ) {
                        (rawPrice * (1.0 - pct / 100.0)).roundToLong().coerceAtLeast(0L)
                    } else rawPrice
                    val modalWithPpn = InvoiceIntelligenceHelper.applyPpnToUnitPrice(
                        baseUnitPrice = netBase,
                        includePpn = priceBasis.addPpnToStoredPrice
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = retailUnitsPerPackText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(4)
                                retailUnitsPerPackText = digits
                                val parsed = digits.toIntOrNull() ?: 1
                                if (parsed <= 1) {
                                    conversionApplied = false
                                }
                            },
                            label = { Text("Isi Eceran/$effectiveUnit") },
                            placeholder = { Text("Cth: 10") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.95f)
                                .testTag("medicine_form_retail_count_input")
                        )
                        Box(modifier = Modifier.weight(1.05f)) {
                            OutlinedTextField(
                                value = if (retailCount > 1 || retailUnitEditedManually) retailUnitName else "",
                                onValueChange = { raw ->
                                    retailUnitEditedManually = raw.isNotBlank()
                                    retailUnitName = raw.take(24)
                                },
                                label = { Text("Satuan Eceran") },
                                placeholder = { Text("Strip / Lembar") },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showRetailUnitMenu = true },
                                        modifier = Modifier.testTag("medicine_form_retail_unit_picker")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Pilih satuan eceran"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("medicine_form_retail_unit_input")
                            )
                            DropdownMenu(
                                expanded = showRetailUnitMenu,
                                onDismissRequest = { showRetailUnitMenu = false }
                            ) {
                                MedicineFormHelper.RETAIL_UNIT_CHOICES.forEach { presetUnit ->
                                    DropdownMenuItem(
                                        text = { Text(presetUnit) },
                                        onClick = {
                                            retailUnitEditedManually = true
                                            retailUnitName = presetUnit
                                            showRetailUnitMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (retailCount > 1) {
                        val estimatedPackSell = if (modalWithPpn > 0L) {
                            val includeTax = priceBasis.cashierIncludeTax11
                            val marginPct = if (includeTax) {
                                initialCashierProduct?.marginPercent ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
                            } else {
                                CashierCalculations.DEFAULT_MARGIN_PERCENT
                            }
                            CashierCalculations.suggestSellPrice(
                                buyPrice = modalWithPpn,
                                discountPercent = 0.0,
                                includeTax11 = includeTax,
                                marginPercent = marginPct
                            )
                        } else 0L
                        val estimatedRetailSell = if (estimatedPackSell > 0L) {
                            CashierCalculations.suggestRetailPrice(estimatedPackSell, retailCount)
                        } else 0L

                        if (!conversionApplied) {
                            val previewText = if (estimatedRetailSell > 0L) {
                                "Kasir otomatis: 1 $effectiveUnit = $retailCount $safeRetailUnit (≈ ${Formatters.formatRupiah(estimatedRetailSell)}/$safeRetailUnit)"
                            } else {
                                "Kasir otomatis: 1 $effectiveUnit = $retailCount $safeRetailUnit"
                            }
                            Text(
                                text = previewText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.testTag("medicine_form_retail_preview")
                            )
                        }

                        if (isNew) {
                            val packQty = stock.toIntOrNull()?.coerceAtLeast(0) ?: 0
                            val convertedQty = packQty * retailCount
                            val convertedUnitModal = if (modalWithPpn > 0L) {
                                (modalWithPpn.toDouble() / retailCount.toDouble()).roundToLong().coerceAtLeast(0L)
                            } else 0L
                            Surface(
                                onClick = { conversionApplied = !conversionApplied },
                                shape = RoundedCornerShape(10.dp),
                                color = if (conversionApplied) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("medicine_form_pack_convert_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val labelText = if (conversionApplied) {
                                        val modalNote = if (convertedUnitModal > 0L) {
                                            " (${Formatters.formatRupiah(convertedUnitModal)}/$safeRetailUnit)"
                                        } else ""
                                        "Konversi aktif: $packQty $effectiveUnit -> +$convertedQty $safeRetailUnit$modalNote"
                                    } else {
                                        "Ubah stok gudang langsung ke $safeRetailUnit? ($packQty $effectiveUnit × $retailCount)"
                                    }
                                    Text(
                                        text = labelText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (conversionApplied) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (conversionApplied) "Pakai $effectiveUnit" else "Konversi",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    } else if (retailUnitEditedManually) {
                        Text(
                            text = "Isi jumlah eceran (> 1) agar satuan \"$safeRetailUnit\" aktif di kasir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ApotekStatusColors.Warning
                        )
                    } else {
                        Text(
                            text = "Opsional: isi jika 1 $effectiveUnit bisa dijual eceran di Kasir (contoh: 1 Box = 10 Strip).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // SECTION 3: Collapsible optional details
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable { showOptionalDetails = !showOptionalDetails }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("medicine_form_optional_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Detail Tambahan (Opsional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val barcodeSummary = if (barcode.isBlank()) "Otomatis" else barcode.take(14)
                                val minSummary = minStock.ifBlank { "10" }
                                Text(
                                    text = "Barcode: $barcodeSummary • $rackLocation • Min. $minSummary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (showOptionalDetails) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (showOptionalDetails) "Tutup detail tambahan" else "Buka detail tambahan",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(
                            visible = showOptionalDetails,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .padding(bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = barcode,
                                        onValueChange = { barcode = it },
                                        label = { Text("Barcode (opsional)") },
                                        placeholder = { Text("Otomatis dibuat jika kosong") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        ),
                                        trailingIcon = {
                                            if (barcode.isBlank()) {
                                                TextButton(
                                                    onClick = {
                                                        barcode = MedicineFormHelper.generateInternalBarcode()
                                                    }
                                                ) {
                                                    Text("Auto")
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { showBarcodeScanner = true }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_qr_scanner),
                                            contentDescription = "Scan barcode"
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = genericName,
                                    onValueChange = { updatedGeneric ->
                                        genericName = updatedGeneric
                                        if (!manufacturerEditedManually || manufacturer.isBlank()) {
                                            val inferred = MedicineMatcher.inferManufacturer(name, updatedGeneric, catalogMedicines)
                                            if (inferred.isNotBlank()) {
                                                manufacturer = inferred
                                                autoDetectedManufacturer = inferred
                                                manufacturerEditedManually = false
                                            }
                                        }
                                    },
                                    label = { Text("Kandungan / Generik") },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(
                                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                OutlinedTextField(
                                    value = rackLocation,
                                    onValueChange = { rackLocation = it },
                                    label = { Text("Lokasi Rak") },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(
                                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(rackOptions) { rackPreset ->
                                        FilterChip(
                                            selected = rackLocation.equals(rackPreset, ignoreCase = true),
                                            onClick = { rackLocation = rackPreset },
                                            label = {
                                                Text(
                                                    text = rackPreset,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = minStock,
                                    onValueChange = { minStock = it.filter { c -> c.isDigit() } },
                                    label = { Text("Min. Stok") },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { focusManager.clearFocus() }
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Preset min:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    MedicineFormHelper.MIN_STOCK_PRESETS.forEach { preset ->
                                        FilterChip(
                                            selected = minStock == preset.toString(),
                                            onClick = { minStock = preset.toString() },
                                            label = {
                                                Text(
                                                    text = preset.toString(),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!valid) {
                Text(
                    text = "Lengkapi: ${missingHints.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isNew && onSaveAndContinue != null) {
                    OutlinedButton(
                        enabled = valid,
                        shape = IosPillShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("medicine_form_save_and_next_button"),
                        onClick = {
                            val (med, discountMeta) = buildMedicineFromForm()
                            onSaveAndContinue(med, discountMeta)
                            resetForNextEntry(med)
                        }
                    ) {
                        Text(
                            text = "Simpan & Lagi",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                } else {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(50.dp)
                    ) {
                        Text("Batal")
                    }
                }
                Button(
                    enabled = valid,
                    shape = IosPillShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("medicine_form_save_button"),
                    onClick = {
                        val (med, discountMeta) = buildMedicineFromForm()
                        onSave(med, discountMeta)
                    }
                ) {
                    Text("Simpan Obat", fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }

    if (showExpiryDatePicker) {
        val seedUtc = remember(expYear, expMonth, expDay) {
            val y = expYear.toIntOrNull()?.takeIf { it in 2024..2040 }
            val m = expMonth.toIntOrNull()?.takeIf { it in 1..12 }
            val d = expDay.toIntOrNull()?.takeIf { it in 1..31 }
            if (y != null && m != null && d != null) {
                MedicineFormHelper.localYmdToUtcPickerMillis(y, m, d)
            } else {
                val (py, pm, pd) = MedicineFormHelper.expiryPresetYmd(12)
                MedicineFormHelper.localYmdToUtcPickerMillis(py, pm, pd)
            }
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = seedUtc)
        DatePickerDialog(
            onDismissRequest = { showExpiryDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = datePickerState.selectedDateMillis
                        if (selected != null) {
                            val (y, m, d) = MedicineFormHelper.utcPickerMillisToYmd(selected)
                            expYear = y.toString()
                            expMonth = m.toString()
                            expDay = d.toString()
                        }
                        showExpiryDatePicker = false
                    }
                ) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExpiryDatePicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerSheet(
            title = "Scan Barcode Kemasan",
            onBarcodeDetected = { code ->
                barcode = code
                showOptionalDetails = true
            },
            onDismiss = { showBarcodeScanner = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BatchBreakdownDialog(
    item: MedicineDisplayItem,
    onDismiss: () -> Unit,
    onAddNewBatch: () -> Unit,
    onDeductFefo: () -> Unit
) {
    val medicine = item.medicine
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = medicine.name,
                subtitle = "Urutan Pengeluaran FEFO (${item.batchCount} Batch • Total ${medicine.stock} ${medicine.unit})",
                onDismiss = onDismiss
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.activeBatches.forEachIndexed { idx, batch ->
                    val status = Formatters.getExpiryStatus(batch.expiryDateMillis)
                    val days = Formatters.daysUntilExpiry(batch.expiryDateMillis)
                    val expFormatted = Formatters.formatDateShort(batch.expiryDateMillis)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(16.dp))
                            .border(
                                0.75.dp,
                                if (idx == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (idx == 0) "#1 (FEFO Terdekat) • ${batch.batchNumber}" else "#${idx + 1} • ${batch.batchNumber}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (idx == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            ExpiryStatusPill(status = status, daysRemaining = days)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "ED: $expFormatted",
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Stok: ${batch.stock} ${medicine.unit}",
                                style = MonoLabelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (batch.supplierName.isNotBlank()) {
                            Text(
                                text = "PBF: ${batch.supplierName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (medicine.stock > 0) {
                    FilledTonalButton(
                        onClick = onDeductFefo,
                        shape = IosPillShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("- Keluar FEFO")
                    }
                }
                Button(
                    onClick = onAddNewBatch,
                    shape = IosPillShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("batch_dialog_add_button")
                ) {
                    Text("+ Tambah Batch", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun RestockDialog(
    medicine: Medicine,
    availableSuppliers: List<String>,
    initialAddMode: Boolean = true,
    initialBatchNumber: String? = null,
    initialExpiryMillis: Long? = null,
    packageScanState: PackageScanUiState = PackageScanUiState.Idle,
    onAnalyzePackagePhoto: (Uri) -> Unit = {},
    onAnalyzeSecondPackageSide: (Uri) -> Unit = {},
    onResetPackageScan: () -> Unit = {},
    onConfirm: (delta: Int, reason: String, newBatch: String?, newExpiry: Long?, newSupplier: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val medicinePreferredSuppliers = remember(medicine) {
        (medicine.batches.map { it.supplierName } + medicine.supplierName)
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }
    var isAddMode by remember(medicine.id, initialAddMode) { mutableStateOf(initialAddMode) }
    var qtyText by remember(medicine.id, initialAddMode) {
        mutableStateOf(if (initialAddMode) "20" else "1")
    }
    var supplierInput by remember(medicine.id) { mutableStateOf(medicine.supplierName.ifBlank { availableSuppliers.firstOrNull() ?: "PBF Umum" }) }
    var reason by remember(medicine.id, initialAddMode) {
        mutableStateOf(
            if (initialAddMode) "Stok Masuk Supplier (${medicine.supplierName})"
            else "Distribusi Etalase / Barang Keluar"
        )
    }
    var batch by remember(medicine.id, initialBatchNumber) {
        mutableStateOf(initialBatchNumber?.takeIf { it.isNotBlank() } ?: medicine.batchNumber)
    }

    val initExpCal = remember(medicine.id, initialExpiryMillis) {
        Calendar.getInstance().apply {
            timeInMillis = initialExpiryMillis?.takeIf { it > 0L } ?: medicine.expiryDateMillis
        }
    }
    var expDay by remember(medicine.id, initialExpiryMillis) { mutableStateOf(initExpCal.get(Calendar.DAY_OF_MONTH).toString()) }
    var expMonth by remember(medicine.id, initialExpiryMillis) { mutableStateOf((initExpCal.get(Calendar.MONTH) + 1).toString()) }
    var expYear by remember(medicine.id, initialExpiryMillis) { mutableStateOf(initExpCal.get(Calendar.YEAR).toString()) }

    LaunchedEffect(packageScanState) {
        val detected = (packageScanState as? PackageScanUiState.Result)?.info ?: return@LaunchedEffect
        if (detected.batchNumber.isNotBlank()) batch = detected.batchNumber
        val expiryMillis = detected.expiryDateMillis
        if (expiryMillis != null && expiryMillis > 0L) {
            val cal = Calendar.getInstance().apply { timeInMillis = expiryMillis }
            expDay = cal.get(Calendar.DAY_OF_MONTH).toString()
            expMonth = (cal.get(Calendar.MONTH) + 1).toString()
            expYear = cal.get(Calendar.YEAR).toString()
        }
    }

    val qty = qtyText.toIntOrNull() ?: 0
    val validOut = !isAddMode && qty > 0 && qty <= medicine.stock
    val validIn = isAddMode && qty > 0
    val canSubmit = validIn || validOut
    val resultingStock = if (isAddMode) medicine.stock + qty else (medicine.stock - qty).coerceAtLeast(0)

    val fefoPreview = remember(medicine, isAddMode, qty) {
        if (!isAddMode && qty > 0 && medicine.stock > 0) {
            BatchFefoHelper.previewFefoDeduction(medicine, qty)
        } else {
            emptyList()
        }
    }

    fun submitCurrent() {
        if (!canSubmit) return
        val delta = if (isAddMode) qty else -qty
        val incomingExpiry = if (isAddMode) {
            val d = (expDay.toIntOrNull() ?: 1).coerceIn(1, 28)
            val m = (expMonth.toIntOrNull() ?: 12).coerceIn(1, 12)
            val y = (expYear.toIntOrNull() ?: 2027).coerceIn(2024, 2035)
            Formatters.parseInputDateToMillis(y, m, d)
        } else null
        val cleanSup = if (isAddMode) supplierInput.trim().takeIf { it.isNotBlank() } else null
        onConfirm(
            delta,
            reason.ifBlank { if (isAddMode) "Stok Masuk Gudang" else "Barang Keluar Gudang" },
            if (isAddMode) batch else null,
            incomingExpiry,
            cleanSup
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = if (isAddMode) "Stok Masuk: ${medicine.name}" else "Kurangi Stok: ${medicine.name}",
                subtitle = "Stok: ${medicine.stock} -> $resultingStock ${medicine.unit} (Min: ${medicine.minStock})",
                onDismiss = onDismiss
            )

            // iOS-style Segmented Mode Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (!isAddMode) MaterialTheme.colorScheme.surfaceContainerLowest
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .then(
                            if (!isAddMode) {
                                Modifier.border(
                                    0.75.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    RoundedCornerShape(11.dp)
                                )
                            } else Modifier
                        )
                        .clickable {
                            if (isAddMode) {
                                isAddMode = false
                                qtyText = "1"
                                reason = "Distribusi Etalase / Barang Keluar"
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "- Barang Keluar",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (!isAddMode) FontWeight.Bold else FontWeight.Medium,
                        color = if (!isAddMode) ApotekStatusColors.Danger else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 42.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (isAddMode) MaterialTheme.colorScheme.surfaceContainerLowest
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .then(
                            if (isAddMode) {
                                Modifier.border(
                                    0.75.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    RoundedCornerShape(11.dp)
                                )
                            } else Modifier
                        )
                        .clickable {
                            if (!isAddMode) {
                                isAddMode = true
                                qtyText = "20"
                                reason = "Stok Masuk Supplier (${medicine.supplierName})"
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+ Stok Masuk",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isAddMode) FontWeight.Bold else FontWeight.Medium,
                        color = if (isAddMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IosGroupedSection(header = "Jumlah Unit") {
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { c -> c.isDigit() } },
                        label = { Text("Jumlah (${medicine.unit})") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitCurrent() }),
                        isError = !isAddMode && qty > medicine.stock,
                        supportingText = if (!isAddMode && qty > medicine.stock) {
                            { Text("Melebihi stok tersedia (${medicine.stock} ${medicine.unit})") }
                        } else null,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("restock_qty_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Pilih cepat jumlah:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(1, 2, 5, 10, 20).forEach { preset ->
                                val enabled = isAddMode || preset <= medicine.stock
                                AssistChip(
                                    onClick = { qtyText = preset.toString() },
                                    enabled = enabled,
                                    label = {
                                        Text(
                                            text = if (isAddMode) "+$preset" else "-$preset",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                )
                            }
                            if (!isAddMode && medicine.stock > 0) {
                                AssistChip(
                                    onClick = { qtyText = medicine.stock.toString() },
                                    label = {
                                        Text(
                                            text = "Semua (${medicine.stock})",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (!isAddMode) {
                    if (fefoPreview.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Urutan Ambil Otomatis (FEFO):",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                fefoPreview.take(3).forEach { slice ->
                                    Text(
                                        text = "• Batch ${slice.batchNumber} (ED ${Formatters.formatDateShort(slice.expiryDateMillis)}): ambil ${slice.deductedQty}, sisa ${slice.remainingQty}",
                                        style = MonoLabelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    IosGroupedSection(header = "Alasan Pengeluaran") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "Etalase" to "Distribusi Etalase / Barang Keluar",
                                "Resep" to "Pengambilan Resep Pasien",
                                "Cabang" to "Kirim ke Cabang / Unit Lain",
                                "Rusak/ED" to "Penarikan Barang Rusak / ED"
                            ).forEach { (shortLabel, fullReason) ->
                                FilterChip(
                                    selected = reason == fullReason,
                                    onClick = { reason = fullReason },
                                    label = { Text(shortLabel) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Keterangan") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    PackageInlineCaptureStrip(
                        title = "Foto Box / Botol untuk Batch & ED",
                        subtitle = "Baca nomor batch dan tanggal kadaluarsa langsung dari kemasan",
                        scanState = packageScanState,
                        onAnalyzePrimary = onAnalyzePackagePhoto,
                        onAnalyzeSecondary = onAnalyzeSecondPackageSide,
                        onReset = onResetPackageScan,
                        cameraTestTag = "restock_package_camera_button",
                        galleryTestTag = "restock_package_gallery_button"
                    )

                    IosGroupedSection(header = "PBF & Detail Batch Masuk") {
                        PbfSelectorField(
                            label = "Pilih PBF / Distributor Masuk",
                            selectedSupplier = supplierInput,
                            preferredMedicineSuppliers = medicinePreferredSuppliers,
                            catalogSuppliers = availableSuppliers,
                            onSupplierChange = { updatedSup ->
                                val prevAutoReason = "Stok Masuk Supplier ($supplierInput)"
                                supplierInput = updatedSup
                                if (reason == prevAutoReason || reason.startsWith("Stok Masuk Supplier (")) {
                                    reason = if (updatedSup.isNotBlank()) "Stok Masuk Supplier ($updatedSup)" else "Stok Masuk Gudang"
                                }
                            },
                            selectorTestTag = "restock_supplier_selector",
                            customInputTestTag = "restock_supplier_custom_input"
                        )
                        OutlinedTextField(
                            value = batch,
                            onValueChange = { batch = it },
                            label = { Text("Nomor Batch Masuk") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restock_batch_input")
                        )
                        Text(
                            text = "Kadaluarsa Batch Ini (Tgl / Bln / Thn)",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = expDay,
                                onValueChange = { expDay = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Tgl") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = expMonth,
                                onValueChange = { expMonth = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Bln") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = expYear,
                                onValueChange = { expYear = it.filter { c -> c.isDigit() }.take(4) },
                                label = { Text("Thn") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                        }
                        Text(
                            text = "Jika nomor batch atau ED berbeda, otomatis dicatat sebagai batch baru (FEFO).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Keterangan") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("Batal")
                }
                Button(
                    enabled = canSubmit,
                    shape = IosPillShape,
                    colors = if (!isAddMode) {
                        ButtonDefaults.buttonColors(
                            containerColor = ApotekStatusColors.Danger,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    onClick = { submitCurrent() },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("restock_confirm_button")
                ) {
                    Text(
                        text = if (isAddMode) "Tambah Stok" else "Kurangi Stok",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PbfSelectorField(
    label: String,
    selectedSupplier: String,
    preferredMedicineSuppliers: List<String>,
    catalogSuppliers: List<String>,
    onSupplierChange: (String) -> Unit,
    selectorTestTag: String,
    customInputTestTag: String
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var isCustomNewPbf by remember { mutableStateOf(false) }
    var customDraft by remember { mutableStateOf("") }

    val nonCustomSelected = if (isCustomNewPbf) "" else selectedSupplier
    val pbfOptions = remember(preferredMedicineSuppliers, catalogSuppliers, nonCustomSelected) {
        val seenKeys = LinkedHashMap<String, String>()
        val candidates = preferredMedicineSuppliers +
            catalogSuppliers +
            listOfNotNull(nonCustomSelected.takeIf { it.isNotBlank() }) +
            listOf("PBF Umum")
        for (raw in candidates) {
            val clean = MedicineMatcher.formatCleanSupplierName(raw)
            val key = MedicineMatcher.normalizeSupplierKey(clean)
            if (key.isNotBlank() && !seenKeys.containsKey(key)) {
                seenKeys[key] = clean
            }
        }
        seenKeys.values.toList()
    }

    val selectedKey = MedicineMatcher.normalizeSupplierKey(selectedSupplier)
    val matchedDisplay = pbfOptions.firstOrNull {
        MedicineMatcher.normalizeSupplierKey(it) == selectedKey
    } ?: selectedSupplier.ifBlank { pbfOptions.firstOrNull() ?: "PBF Umum" }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(
                        width = 1.dp,
                        color = if (menuExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { menuExpanded = true }
                    .testTag(selectorTestTag),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isCustomNewPbf) {
                            customDraft.ifBlank { "Ketik nama PBF baru..." }
                        } else {
                            matchedDisplay
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Pilih PBF dari daftar",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                pbfOptions.forEach { option ->
                    val isCurrent = !isCustomNewPbf &&
                        MedicineMatcher.normalizeSupplierKey(option) == selectedKey
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            isCustomNewPbf = false
                            menuExpanded = false
                            onSupplierChange(option)
                        }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "+ Tambah PBF Baru...",
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    onClick = {
                        isCustomNewPbf = true
                        customDraft = ""
                        menuExpanded = false
                    }
                )
            }
        }

        val quickChips = remember(pbfOptions) { pbfOptions.take(4) }
        if (quickChips.size > 1 && !isCustomNewPbf) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                quickChips.forEach { chipPbf ->
                    FilterChip(
                        selected = MedicineMatcher.normalizeSupplierKey(chipPbf) == selectedKey,
                        onClick = {
                            isCustomNewPbf = false
                            onSupplierChange(chipPbf)
                        },
                        label = {
                            Text(
                                text = chipPbf,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        if (isCustomNewPbf) {
            OutlinedTextField(
                value = customDraft,
                onValueChange = { typed ->
                    customDraft = typed
                    if (typed.isNotBlank()) {
                        onSupplierChange(typed)
                    }
                },
                label = { Text("Nama PBF Baru") },
                placeholder = { Text("Contoh: PT Permata Dewata Agung") },
                singleLine = true,
                trailingIcon = {
                    TextButton(
                        onClick = {
                            isCustomNewPbf = false
                            val fallback = pbfOptions.firstOrNull() ?: "PBF Umum"
                            onSupplierChange(fallback)
                        }
                    ) {
                        Text("Pilih")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(customInputTestTag)
            )
        }
    }
}

