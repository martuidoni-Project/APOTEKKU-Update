package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierPaymentMethod
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.CashierSaleRecord
import com.example.ui.CashierUiState
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.BluetoothPrinterSheet
import com.example.ui.components.CashierCartAndPaymentPanel
import com.example.ui.components.CashierCheckoutSheet
import com.example.ui.components.CashierCloseShiftSheet
import com.example.ui.components.CashierRecapAndPrinterPane
import com.example.ui.components.CashierReceiptSheet
import com.example.ui.components.IosPillShape
import com.example.ui.components.IosSearchBar
import com.example.ui.components.ScrollToTopButton
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.BluetoothPrinterManager
import com.example.util.EscPosReceiptBuilder
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import com.example.util.ThermalPrinterPreferences

private const val FILTER_ALL = "Semua"
private const val FILTER_IN_CART = "Keranjang"

@Composable
fun CashierScreen(
    uiState: CashierUiState,
    onBack: () -> Unit,
    onAddProduct: (CashierProduct, Boolean) -> Unit,
    onScanBarcode: (String) -> Boolean,
    onIncrementCartItem: (String) -> Unit,
    onDecrementCartItem: (String) -> Unit,
    onRemoveCartItem: (String) -> Unit,
    onClearCart: () -> Unit,
    onCompleteSale: (CashierPaymentMethod, discount: Long, paid: Long, note: String) -> Unit,
    onDismissReceipt: () -> Unit,
    onVoidPendingSale: (String) -> Unit,
    onSyncCloseShift: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val printerConfig by remember(context) {
        ThermalPrinterPreferences.ensureLoaded(context)
    }.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedSearchQuery = ""
        } else {
            kotlinx.coroutines.delay(120)
            debouncedSearchQuery = searchQuery
        }
    }
    var selectedCategory by remember { mutableStateOf(FILTER_ALL) }
    var activeSubTab by remember { mutableIntStateOf(0) } // 0 = Kasir, 1 = Riwayat, 2 = Rekap & Printer
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showCheckoutSheet by remember { mutableStateOf(false) }
    var showCloseShiftSheet by remember { mutableStateOf(false) }
    var showPrinterSheet by remember { mutableStateOf(false) }
    var viewingReceipt by remember { mutableStateOf<CashierSaleRecord?>(null) }

    var lastAutoPrintedReceiptId by remember { mutableStateOf<String?>(null) }
    var autoPrintReceiptId by remember { mutableStateOf<String?>(null) }
    var autoPrintMessage by remember { mutableStateOf<String?>(null) }
    var autoPrintIsError by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.lastReceipt?.id) {
        val sale = uiState.lastReceipt ?: return@LaunchedEffect
        if (sale.id == lastAutoPrintedReceiptId) return@LaunchedEffect
        if (!printerConfig.autoPrintEnabled || !printerConfig.isConfigured) return@LaunchedEffect

        lastAutoPrintedReceiptId = sale.id
        autoPrintReceiptId = sale.id
        if (!BluetoothPrinterManager.hasConnectPermission(context)) {
            autoPrintIsError = true
            autoPrintMessage = "Auto-cetak dilewati: izin Bluetooth belum diberikan."
            return@LaunchedEffect
        }
        if (!BluetoothPrinterManager.isBluetoothEnabled(context)) {
            autoPrintIsError = true
            autoPrintMessage = "Auto-cetak dilewati: Bluetooth sedang mati."
            return@LaunchedEffect
        }
        val bytes = EscPosReceiptBuilder.buildReceiptBytes(
            pharmacyName = uiState.warehouseName,
            sale = sale,
            paperWidth = printerConfig.paperWidth,
            autoCut = printerConfig.autoCutEnabled
        )
        autoPrintIsError = false
        autoPrintMessage = "Mengirim struk ke ${printerConfig.name.ifBlank { "printer" }}..."
        BluetoothPrinterManager.printBytes(
            context = context,
            printerAddress = printerConfig.address,
            bytes = bytes,
            onReconnecting = { attempt, maxAttempts ->
                autoPrintIsError = false
                autoPrintMessage = "Koneksi printer terputus, mencoba ulang ($attempt/$maxAttempts)..."
            }
        )
            .onSuccess {
                autoPrintIsError = false
                autoPrintMessage = "Struk otomatis tercetak di ${printerConfig.name.ifBlank { "printer" }}."
            }
            .onFailure { err ->
                autoPrintIsError = true
                autoPrintMessage = err.message ?: "Gagal auto-cetak struk."
            }
    }

    val catalogListState = rememberLazyListState()

    val productsById = remember(uiState.products) {
        uiState.products.associateBy { it.medicineId }
    }
    val cartQtyByKey = remember(uiState.cart) {
        uiState.cart.associate { it.cartKey to it.quantity }
    }
    val cartMedicineIds = remember(uiState.cart) {
        uiState.cart.map { it.medicineId }.toSet()
    }

    LaunchedEffect(cartMedicineIds.isEmpty()) {
        if (cartMedicineIds.isEmpty() && selectedCategory == FILTER_IN_CART) {
            selectedCategory = FILTER_ALL
        }
    }

    val categories = remember(uiState.products, cartMedicineIds.size) {
        val set = LinkedHashSet<String>()
        set.add(FILTER_ALL)
        if (cartMedicineIds.isNotEmpty()) {
            set.add(FILTER_IN_CART)
        }
        BatchFefoHelper.PHARMACY_CATEGORIES.forEach { set.add(it) }
        uiState.products.forEach { p ->
            val cat = p.category.trim()
            if (cat.isNotBlank()) set.add(cat)
        }
        set.toList()
    }

    val filteredProducts by remember(uiState.products, debouncedSearchQuery, selectedCategory, cartMedicineIds) {
        derivedStateOf {
            val prepared = MedicineMatcher.prepareSearchQuery(debouncedSearchQuery)
            uiState.products.filter { product ->
                val catOk = when (selectedCategory) {
                    FILTER_ALL -> true
                    FILTER_IN_CART -> product.medicineId in cartMedicineIds
                    else -> BatchFefoHelper.normalizeCategory(product.category, product.name)
                        .equals(selectedCategory, ignoreCase = true)
                }
                val queryOk = prepared.isEmpty || MedicineMatcher.matchesPreparedQuery(
                    "${product.name} ${product.genericName} ${product.barcode} ${product.manufacturer} ${product.rackLocation}",
                    prepared
                )
                catOk && queryOk
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 680.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Compact 3-segment switcher: keeps Kasir 100% dedicated to fast product selection
            // while giving Rekap Shift & Printer Bluetooth their own dedicated space.
            CashierSegmentedTabs(
                activeTab = activeSubTab,
                salesCount = uiState.allSales.size,
                pendingSyncCount = uiState.shiftSummary.pendingCount,
                onSelectTab = { activeSubTab = it }
            )

            when (activeSubTab) {
                0 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        // Left / Main High-Density Product Picker
                        Box(
                            modifier = Modifier
                                .weight(if (isTwoPane) 1.3f else 1f)
                                .fillMaxHeight()
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IosSearchBar(
                                        query = searchQuery,
                                        onQueryChange = { searchQuery = it },
                                        placeholder = "Cari obat, generik, barcode...",
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("cashier_search_input")
                                    )
                                    FilledTonalIconButton(
                                        onClick = { showBarcodeScanner = true },
                                        modifier = Modifier.testTag("cashier_barcode_scan_button")
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_qr_scanner),
                                            contentDescription = "Scan barcode kasir",
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(
                                        items = categories,
                                        key = { it },
                                        contentType = { "cashier_category_chip" }
                                    ) { cat ->
                                        val label = if (cat == FILTER_IN_CART) {
                                            "Keranjang (${uiState.cartItemCount})"
                                        } else {
                                            cat
                                        }
                                        FilterChip(
                                            selected = selectedCategory == cat,
                                            onClick = { selectedCategory = cat },
                                            label = {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1
                                                )
                                            }
                                        )
                                    }
                                }

                                if (filteredProducts.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_medication),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(40.dp)
                                            )
                                            Text(
                                                text = if (uiState.products.isEmpty()) {
                                                    "Katalog offline belum tersimpan"
                                                } else {
                                                    "Obat tidak ditemukan"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (uiState.products.isEmpty()) {
                                                    "Buka aplikasi saat online sekali untuk menyalin stok gudang ke kasir."
                                                } else {
                                                    "Coba kata kunci atau kategori lain."
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        state = catalogListState,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 2.dp,
                                            bottom = if (!isTwoPane && uiState.cart.isNotEmpty()) 96.dp else 20.dp
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        items(
                                            items = filteredProducts,
                                            key = { it.medicineId },
                                            contentType = { "cashier_product_card" }
                                        ) { product ->
                                            val packKey = CashierCalculations.cartKeyFor(product.medicineId, isRetail = false)
                                            val retailKey = CashierCalculations.cartKeyFor(product.medicineId, isRetail = true)
                                            CashierProductRow(
                                                product = product,
                                                packQtyInCart = cartQtyByKey[packKey] ?: 0,
                                                retailQtyInCart = cartQtyByKey[retailKey] ?: 0,
                                                onAdd = { isRetail -> onAddProduct(product, isRetail) },
                                                onIncrement = { isRetail ->
                                                    onIncrementCartItem(CashierCalculations.cartKeyFor(product.medicineId, isRetail))
                                                },
                                                onDecrement = { isRetail ->
                                                    onDecrementCartItem(CashierCalculations.cartKeyFor(product.medicineId, isRetail))
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            ScrollToTopButton(
                                listState = catalogListState,
                                testTag = "cashier_scroll_to_top",
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(
                                        end = 16.dp,
                                        bottom = if (!isTwoPane && uiState.cart.isNotEmpty()) 88.dp else 16.dp
                                    )
                            )

                            // Floating Cart Bar on Compact Phones
                            if (!isTwoPane && uiState.cart.isNotEmpty()) {
                                Surface(
                                    shape = IosPillShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    shadowElevation = 0.dp,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    ),
                                    onClick = { showCheckoutSheet = true },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("cashier_open_cart_bar")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ShoppingCart,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = "${uiState.cartItemCount} item",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                        Text(
                                            text = "Bayar • ${Formatters.formatRupiah(uiState.cartSubtotal)}",
                                            style = MonoLabelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Right Persistent POS Pane on Tablets / Foldables
                        if (isTwoPane) {
                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(1.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .weight(0.95f)
                                    .fillMaxHeight()
                            ) {
                                CashierCartAndPaymentPanel(
                                    cart = uiState.cart,
                                    isCheckingOut = uiState.isCheckingOut,
                                    onIncrement = onIncrementCartItem,
                                    onDecrement = onDecrementCartItem,
                                    onRemove = onRemoveCartItem,
                                    onClearCart = onClearCart,
                                    onConfirmSale = onCompleteSale,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                        .padding(14.dp)
                                )
                            }
                        }
                    }
                }

                1 -> {
                    // History Sub-Tab (Offline & Synced Sales)
                    if (uiState.allSales.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_receipt),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    "Belum ada transaksi kasir",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Semua transaksi offline akan tercatat di sini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = uiState.allSales,
                                key = { it.id },
                                contentType = { "cashier_sale_row" }
                            ) { sale ->
                                CashierHistoryRow(
                                    sale = sale,
                                    onOpenReceipt = { viewingReceipt = sale },
                                    onVoidPending = { onVoidPendingSale(sale.id) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    // Dedicated Rekap Shift & Bluetooth Printer Tab
                    CashierRecapAndPrinterPane(
                        summary = uiState.shiftSummary,
                        printerConfig = printerConfig,
                        shiftHistory = uiState.shiftHistory,
                        isSyncing = uiState.isSyncingShift,
                        onOpenCloseShift = { showCloseShiftSheet = true },
                        onOpenPrinterSettings = { showPrinterSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .navigationBarsPadding()
                    )
                }
            }
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerSheet(
            title = "Scan Barcode Kasir",
            onBarcodeDetected = { code -> onScanBarcode(code) },
            onDismiss = { showBarcodeScanner = false }
        )
    }

    if (showCheckoutSheet) {
        CashierCheckoutSheet(
            cart = uiState.cart,
            isCheckingOut = uiState.isCheckingOut,
            onIncrement = onIncrementCartItem,
            onDecrement = onDecrementCartItem,
            onRemove = onRemoveCartItem,
            onClearCart = onClearCart,
            onConfirmSale = onCompleteSale,
            onDismiss = { showCheckoutSheet = false }
        )
    }

    if (showCloseShiftSheet) {
        CashierCloseShiftSheet(
            summary = uiState.shiftSummary,
            pendingSales = uiState.pendingSales,
            productsById = productsById,
            shiftHistory = uiState.shiftHistory,
            isSyncing = uiState.isSyncingShift,
            onVoidPendingSale = onVoidPendingSale,
            onConfirmSync = onSyncCloseShift,
            onDismiss = { showCloseShiftSheet = false }
        )
    }

    val receiptToShow = uiState.lastReceipt ?: viewingReceipt
    if (receiptToShow != null) {
        val showAutoMsg = autoPrintReceiptId == receiptToShow.id
        CashierReceiptSheet(
            pharmacyName = uiState.warehouseName,
            sale = receiptToShow,
            printerConfig = printerConfig,
            autoPrintMessage = if (showAutoMsg) autoPrintMessage else null,
            autoPrintIsError = if (showAutoMsg) autoPrintIsError else false,
            onOpenPrinterSettings = { showPrinterSheet = true },
            onDismiss = {
                if (uiState.lastReceipt != null) onDismissReceipt()
                viewingReceipt = null
            }
        )
    }

    if (showPrinterSheet) {
        BluetoothPrinterSheet(
            pharmacyName = uiState.warehouseName,
            printerConfig = printerConfig,
            onDismiss = { showPrinterSheet = false }
        )
    }
}

@Composable
private fun CashierSegmentedTabs(
    activeTab: Int,
    salesCount: Int,
    pendingSyncCount: Int,
    onSelectTab: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .border(
                0.6.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CashierTabItem(
                label = "Kasir",
                badgeCount = 0,
                badgeIsWarning = false,
                selected = activeTab == 0,
                onClick = { onSelectTab(0) },
                testTag = "cashier_subtab_pos",
                modifier = Modifier.weight(1f)
            )
            CashierTabItem(
                label = "Riwayat",
                badgeCount = salesCount,
                badgeIsWarning = false,
                selected = activeTab == 1,
                onClick = { onSelectTab(1) },
                testTag = "cashier_subtab_history",
                modifier = Modifier.weight(1f)
            )
            CashierTabItem(
                label = "Rekap & Printer",
                badgeCount = pendingSyncCount,
                badgeIsWarning = true,
                selected = activeTab == 2,
                onClick = { onSelectTab(2) },
                testTag = "cashier_subtab_tools",
                modifier = Modifier.weight(1.25f)
            )
        }
    }
}

@Composable
private fun CashierTabItem(
    label: String,
    badgeCount: Int,
    badgeIsWarning: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainerLowest
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shadowElevation = 0.dp,
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        } else {
            null
        },
        modifier = modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badgeCount > 0) {
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = CircleShape,
                    color = when {
                        badgeIsWarning -> ApotekStatusColors.Warning
                        selected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            badgeIsWarning -> MaterialTheme.colorScheme.surface
                            selected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CashierProductRow(
    product: CashierProduct,
    packQtyInCart: Int,
    retailQtyInCart: Int,
    onAdd: (Boolean) -> Unit,
    onIncrement: (Boolean) -> Unit,
    onDecrement: (Boolean) -> Unit
) {
    val hasAnyInCart = packQtyInCart > 0 || retailQtyInCart > 0
    val outOfStockCompletely = product.totalRetailUnitsAvailable <= 0
    val packOutOfStock = if (product.hasRetailOption) product.availableStock <= 0 else outOfStockCompletely
    val retailOutOfStock = product.totalRetailUnitsAvailable <= 0
    val packPrice = product.effectiveUnitPrice
    val retailPrice = product.effectiveRetailPrice

    val stockColor = when {
        outOfStockCompletely -> ApotekStatusColors.Danger
        product.availableStock <= 5 && product.availableLooseRetailUnits == 0 -> ApotekStatusColors.Warning
        else -> ApotekStatusColors.Safe
    }
    val stockBg = when {
        outOfStockCompletely -> ApotekStatusColors.DangerBg
        product.availableStock <= 5 && product.availableLooseRetailUnits == 0 -> ApotekStatusColors.WarningBg
        else -> ApotekStatusColors.SafeBg
    }
    val compactStock = when {
        outOfStockCompletely -> "Habis"
        product.hasRetailOption && product.availableLooseRetailUnits > 0 ->
            "${product.availableStock} ${product.unit} + ${product.availableLooseRetailUnits} ${product.retailUnitName}"
        else ->
            "${product.availableStock} ${product.unit}"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (hasAnyInCart) 1.25.dp else 0.6.dp,
                color = if (hasAnyInCart) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp)
            )
            .then(
                if (!product.hasRetailOption) {
                    Modifier.clickable(enabled = !packOutOfStock, onClick = { onAdd(false) })
                } else {
                    Modifier
                }
            )
            .testTag("cashier_product_${product.medicineId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = product.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = stockBg
                        ) {
                            Text(
                                text = compactStock,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = stockColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                        if (product.rackLocation.isNotBlank()) {
                            Text(
                                text = product.rackLocation,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!product.hasRetailOption) {
                            Text(
                                text = "• ${Formatters.formatRupiah(packPrice)}",
                                style = MonoLabelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (!product.hasRetailOption) {
                    if (packQtyInCart > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { onDecrement(false) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("−", fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = packQtyInCart.toString(),
                                style = MonoLabelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .clickable { onIncrement(false) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Tambah ${product.unit}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        FilledTonalIconButton(
                            enabled = !packOutOfStock,
                            onClick = { onAdd(false) }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Tambah ${product.unit} ke keranjang",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Ultra-fast 1-tap add buttons for both Box and Eceran (configured in Gudang)
            if (product.hasRetailOption) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CashierQuickAddPill(
                        label = product.unit,
                        price = packPrice,
                        qtyInCart = packQtyInCart,
                        enabled = !packOutOfStock,
                        onAdd = { if (packQtyInCart > 0) onIncrement(false) else onAdd(false) },
                        onDecrement = { onDecrement(false) },
                        testTag = "cashier_quick_add_pack_${product.medicineId}",
                        modifier = Modifier.weight(1f)
                    )
                    CashierQuickAddPill(
                        label = product.retailUnitName,
                        price = retailPrice,
                        qtyInCart = retailQtyInCart,
                        enabled = !retailOutOfStock,
                        onAdd = { if (retailQtyInCart > 0) onIncrement(true) else onAdd(true) },
                        onDecrement = { onDecrement(true) },
                        testTag = "cashier_quick_add_retail_${product.medicineId}",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CashierQuickAddPill(
    label: String,
    price: Long,
    qtyInCart: Int,
    enabled: Boolean,
    onAdd: () -> Unit,
    onDecrement: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val active = qtyInCart > 0
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        active -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        !enabled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(if (active) 1.dp else 0.6.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onAdd)
            .padding(start = 10.dp, end = if (active) 2.dp else 10.dp, top = 4.dp, bottom = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (active) "$label ($qtyInCart)" else "+ $label",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    active -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = Formatters.formatRupiah(price),
                style = MonoLabelSmall,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
        if (active) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onDecrement),
                contentAlignment = Alignment.Center
            ) {
                Text("−", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun CashierHistoryRow(
    sale: CashierSaleRecord,
    onOpenReceipt: () -> Unit,
    onVoidPending: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        onClick = onOpenReceipt,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                0.6.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = sale.receiptNumber,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (sale.synced) ApotekStatusColors.SafeBg else ApotekStatusColors.WarningBg
                    ) {
                        Text(
                            text = if (sale.synced) "Terkirim" else "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sale.synced) ApotekStatusColors.Safe else ApotekStatusColors.Warning,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${Formatters.formatDateTime(sale.createdAtMillis)} • ${sale.totalUnits} unit • ${sale.paymentMethod.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = Formatters.formatRupiah(sale.totalAmount),
                style = MonoLabelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (!sale.synced) {
                IconButton(onClick = onVoidPending) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Batalkan ${sale.receiptNumber}",
                        tint = ApotekStatusColors.Danger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
