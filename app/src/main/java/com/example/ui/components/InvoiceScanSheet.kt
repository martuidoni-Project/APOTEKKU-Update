package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.ai.InvoiceAnalyzer
import com.example.data.ai.InvoiceBuyPriceStrategy
import com.example.data.ai.InvoiceIntelligenceHelper
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.remote.Medicine
import com.example.ui.InvoiceScanUiState
import com.example.ui.ReviewInvoiceLine
import com.example.ui.theme.ApotekStatusColors
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun InvoiceScanSheet(
    scanState: InvoiceScanUiState,
    catalogMedicines: List<Medicine>,
    cashierProductsById: Map<String, CashierProduct> = emptyMap(),
    onPhotoSelected: (Uri) -> Unit,
    onPhotosSelected: (List<Uri>) -> Unit = { uris -> uris.firstOrNull()?.let(onPhotoSelected) },
    onAppendInvoicePhotos: (List<Uri>) -> Unit = {},
    onRetryAnalyze: () -> Unit = {},
    onConfirmIntake: (invoiceNumber: String, supplierName: String, lines: List<ReviewInvoiceLine>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var appendCameraMode by remember { mutableStateOf(false) }
    var showCloseConfirm by remember { mutableStateOf(false) }

    val isIdle = scanState is InvoiceScanUiState.Idle
    val isReview = scanState is InvoiceScanUiState.Review

    fun handleCloseAction() {
        when (scanState) {
            is InvoiceScanUiState.Idle -> onDismiss()
            is InvoiceScanUiState.Analyzing -> onDismiss()
            is InvoiceScanUiState.Review -> showCloseConfirm = true
            is InvoiceScanUiState.Error -> {
                onReset()
                onDismiss()
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        val isAppend = appendCameraMode
        appendCameraMode = false
        if (success && uri != null) {
            if (isAppend) {
                onAppendInvoicePhotos(listOf(uri))
            } else {
                onPhotoSelected(uri)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempInvoiceUri(context, cleanExisting = !appendCameraMode)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            appendCameraMode = false
        }
    }

    val pickMultiMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onPhotosSelected(uris)
        }
    }

    val appendMultiMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 4)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAppendInvoicePhotos(uris)
        }
    }

    fun launchCameraCapture(appendPage: Boolean = false) {
        appendCameraMode = appendPage
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempInvoiceUri(context, cleanExisting = !appendPage)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = { if (isIdle) onDismiss() else handleCloseAction() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            handleCloseAction()
        }

        val backdropInteraction = remember { MutableInteractionSource() }
        val sheetInteraction = remember { MutableInteractionSource() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .statusBarsPadding()
                .clickable(
                    interactionSource = backdropInteraction,
                    indication = null,
                    enabled = isIdle
                ) {
                    onDismiss()
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isReview) Modifier.fillMaxHeight(0.97f) else Modifier)
                    .clickable(
                        interactionSource = sheetInteraction,
                        indication = null
                    ) { /* Consume taps inside sheet so backdrop is never triggered */ }
                    .testTag("invoice_scan_sheet_container"),
                shape = IosSheetShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isReview) Modifier.fillMaxHeight() else Modifier)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = if (isReview) 16.dp else 20.dp)
                        .padding(
                            top = if (isReview) 12.dp else 16.dp,
                            bottom = if (isReview) 12.dp else 20.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isReview) 8.dp else 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_receipt),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = if (isReview) "Hasil Scan Faktur" else "Tambah Stok dari Foto Faktur",
                                    style = if (isReview) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (isReview) {
                                        val review = scanState as InvoiceScanUiState.Review
                                        "${review.pageCount} hal. • ${review.lines.size} barang terbaca • Gulir untuk cek"
                                    } else {
                                        "Foto faktur PBF untuk baca obat & tambah stok otomatis"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = { handleCloseAction() },
                            modifier = Modifier.testTag("invoice_sheet_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                        }
                    }
                    if (isReview) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }

            when (scanState) {
                is InvoiceScanUiState.Idle -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_auto_awesome),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            Text(
                                text = "Pembacaan Faktur Cerdas",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Ambil foto atau pilih 1–5 lembar faktur PBF. AI membaca nama obat, konversi kemasan, HNA/diskon/PPN, batch, ED, serta belajar dari arsip faktur sebelumnya.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { launchCameraCapture(appendPage = false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("invoice_take_photo_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_camera), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Foto Faktur", fontWeight = FontWeight.Bold)
                    }

                    FilledTonalButton(
                        onClick = {
                            pickMultiMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("invoice_pick_gallery_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_photo_library), contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Galeri (1–5)", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }

            is InvoiceScanUiState.Analyzing -> {
                scanState.previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Pratinjau faktur",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Column {
                            Text(
                                text = if (scanState.pageCount > 1) {
                                    "Menganalisis ${scanState.pageCount} halaman faktur..."
                                } else {
                                    "Menganalisis isi faktur..."
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = scanState.statusMessage
                                    ?: "Membaca obat, harga HNA/diskon, batch, ED & verifikasi total",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

                is InvoiceScanUiState.Error -> {
                    scanState.previewBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Foto faktur",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = ApotekStatusColors.DangerBg
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = ApotekStatusColors.Danger
                            )
                            Text(
                                text = scanState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = ApotekStatusColors.Danger
                            )
                        }
                    }
                    if (scanState.previewBitmap != null) {
                        Button(
                            onClick = onRetryAnalyze,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("invoice_retry_analyze_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Text("Coba Analisis Lagi", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onReset,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Pilih Foto Lain")
                        }
                        OutlinedButton(
                            onClick = { launchCameraCapture() },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Foto Ulang")
                        }
                    }
                }

                is InvoiceScanUiState.Review -> {
                    InvoiceReviewContent(
                        scanState = scanState,
                        catalogMedicines = catalogMedicines,
                        cashierProductsById = cashierProductsById,
                        onAppendCameraPage = { launchCameraCapture(appendPage = true) },
                        onAppendGalleryPages = {
                            appendMultiMediaLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onRetake = onReset,
                        onConfirmIntake = onConfirmIntake
                    )
                }
                    }
                }
            }
        }
    }

    if (showCloseConfirm) {
        IosAlertPopup(
            title = "Tutup Panel Faktur?",
            message = "Hasil pembacaan faktur belum disimpan ke gudang. Pilih Tutup Sementara untuk melanjutkan nanti tanpa memotret ulang.",
            confirmLabel = "Tutup Sementara",
            dismissLabel = "Lanjut Cek",
            onConfirm = {
                showCloseConfirm = false
                onDismiss()
            },
            onDismiss = { showCloseConfirm = false }
        )
    }
}

private enum class InvoicePriceBasis(
    val label: String,
    val testTag: String,
    val hint: String,
    val addPpnToStoredPrice: Boolean,
    val cashierIncludeTax11: Boolean
) {
    NETTO(
        label = "Netto (Setelah Diskon)",
        testTag = "invoice_price_mode_netto",
        hint = "Modal disimpan netto. Kasir otomatis menghitung +PPN 11% + Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = true
    ),
    INCLUDED_PPN(
        label = "Sudah Ada PPN",
        testTag = "invoice_price_mode_ppn_included",
        hint = "Modal sudah termasuk PPN dari PBF (tanpa +PPN lagi). Kasir hanya menambahkan Laba 10%.",
        addPpnToStoredPrice = false,
        cashierIncludeTax11 = false
    ),
    ADD_PPN_11(
        label = "+ PPN 11%",
        testTag = "invoice_price_mode_ppn",
        hint = "Modal gudang ditambah PPN 11%. Kasir hanya menambahkan Laba 10% (tanpa PPN ganda).",
        addPpnToStoredPrice = true,
        cashierIncludeTax11 = false
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.InvoiceReviewContent(
    scanState: InvoiceScanUiState.Review,
    catalogMedicines: List<Medicine>,
    cashierProductsById: Map<String, CashierProduct>,
    onAppendCameraPage: () -> Unit,
    onAppendGalleryPages: () -> Unit,
    onRetake: () -> Unit,
    onConfirmIntake: (invoiceNumber: String, supplierName: String, lines: List<ReviewInvoiceLine>) -> Unit
) {
    var invoiceNumber by remember(scanState) { mutableStateOf(scanState.invoiceNumber) }
    var supplierName by remember(scanState) { mutableStateOf(scanState.supplierName) }
    var showRetakeConfirm by remember { mutableStateOf(false) }
    var priceBasis by remember(scanState) { mutableStateOf(InvoicePriceBasis.NETTO) }
    val includePpnInPrices = priceBasis.addPpnToStoredPrice
    var buyPriceStrategy by remember(scanState) { mutableStateOf(InvoiceBuyPriceStrategy.HIGHEST) }
    val allLinesAlreadyIncludePpn = remember(scanState) {
        scanState.ppnIncludedInLinePrices == true ||
            (scanState.lines.isNotEmpty() && scanState.lines.all { it.priceAlreadyIncludesPpn })
    }
    val editableLines = remember(scanState) {
        mutableStateListOf<ReviewInvoiceLine>().apply { addAll(scanState.lines) }
    }
    val applyPriceBasis: (InvoicePriceBasis) -> Unit = { nextBasis ->
        priceBasis = nextBasis
        val nextIncludePpn = nextBasis.addPpnToStoredPrice
        for (i in editableLines.indices) {
            val item = editableLines[i]
            if (item.priceAlreadyIncludesPpn) continue
            val nextUnitPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(
                baseUnitPrice = item.baseBuyPricePerUnit,
                includePpn = nextIncludePpn
            )
            val nextPackPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(
                baseUnitPrice = item.basePackBuyPricePerUnit,
                includePpn = nextIncludePpn
            )
            editableLines[i] = item.copy(
                buyPricePerUnit = nextUnitPrice,
                packBuyPricePerUnit = nextPackPrice
            )
        }
    }
    val catalogById = remember(catalogMedicines) {
        catalogMedicines.associateBy { it.id }
    }
    val catalogPickerOptions = remember(catalogMedicines) {
        catalogMedicines.map { med ->
            val mfgPart = med.manufacturer.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
            SearchableOptionItem(
                key = med.id,
                label = "${med.name}$mfgPart",
                subtitle = "Stok ${med.stock} ${med.unit} • ${med.supplierName}",
                searchText = "${med.name} ${med.genericName} ${med.manufacturer} ${med.supplierName} ${med.barcode}",
                value = med
            )
        }
    }
    val baseManufacturerOptions = remember(catalogMedicines) {
        val seenKeys = LinkedHashMap<String, String>()
        val rawCandidates = catalogMedicines.map { it.manufacturer } + MedicineMatcher.COMMON_MANUFACTURERS
        for (raw in rawCandidates) {
            val cleaned = MedicineMatcher.formatCleanSupplierName(raw)
            val key = MedicineMatcher.normalizeSupplierKey(cleaned)
            if (key.isNotBlank() && !seenKeys.containsKey(key)) {
                seenKeys[key] = cleaned
            }
        }
        seenKeys.values.map { factoryOption ->
            SearchableOptionItem(
                key = MedicineMatcher.normalizeSupplierKey(factoryOption),
                label = factoryOption,
                value = factoryOption
            )
        }
    }
    val selectedCount by remember {
        derivedStateOf { editableLines.count { it.included } }
    }
    val selectedTotalValue by remember {
        derivedStateOf {
            editableLines
                .filter { it.included }
                .sumOf { it.buyPricePerUnit.coerceAtLeast(0L) * it.quantity.coerceAtLeast(0).toLong() }
        }
    }
    val hasPriceDifferenceAgainstCatalog by remember(catalogById) {
        derivedStateOf {
            editableLines.any { item ->
                if (!item.included || item.forceCreateNew) return@any false
                val existing = catalogById[item.matchedMedicineId] ?: return@any false
                val cmp = InvoiceIntelligenceHelper.compareBuyPrices(
                    existingBuyPrice = existing.buyPrice,
                    existingStock = existing.stock,
                    incomingBuyPrice = item.buyPricePerUnit,
                    incomingQty = item.quantity,
                    strategy = buyPriceStrategy
                )
                cmp?.hasDifference == true
            }
        }
    }
    val canConfirm by remember {
        derivedStateOf {
            val selected = editableLines.filter { it.included }
            selected.isNotEmpty() && selected.all {
                it.quantity > 0 &&
                    it.invoiceItemName.isNotBlank() &&
                    InvoiceAnalyzer.isValidOrBlankExpiry(it.expiryDateIso)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .testTag("invoice_review_list"),
        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "invoice_review_header_meta", contentType = "invoice_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = invoiceNumber,
                        onValueChange = { invoiceNumber = it },
                        label = { Text("No. Faktur") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = supplierName,
                        onValueChange = { supplierName = it },
                        label = { Text("Supplier / PBF") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }

                // Multi-page status & append photo controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dateText = buildString {
                        append("${scanState.pageCount} hal.")
                        scanState.invoiceDateIso?.let { iso ->
                            append(" • Tgl ${InvoiceAnalyzer.formatIsoToDisplayInput(iso)}")
                        }
                        scanState.dueDateIso?.let { iso ->
                            append(" • TOP ${InvoiceAnalyzer.formatIsoToDisplayInput(iso)}")
                        }
                    }
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (scanState.pageCount < 5) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = onAppendCameraPage,
                                modifier = Modifier.testTag("invoice_append_camera_button")
                            ) {
                                Text("+ Foto Hal.", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = onAppendGalleryPages,
                                modifier = Modifier.testTag("invoice_append_gallery_button")
                            ) {
                                Text("+ Galeri", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                scanState.crossCheckReport?.let { report ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_math_crosscheck_banner"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (report.hasSignificantDiscrepancy) ApotekStatusColors.WarningBg else ApotekStatusColors.SafeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (report.hasSignificantDiscrepancy) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (report.hasSignificantDiscrepancy) ApotekStatusColors.Warning else ApotekStatusColors.Safe,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = report.summaryLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (report.hasSignificantDiscrepancy) ApotekStatusColors.Warning else ApotekStatusColors.Safe
                                )
                                val taxHint = if (report.ppnApplied) {
                                    "Termasuk penyesuaian PPN${report.statedTaxAmount?.let { " (${Formatters.formatRupiah(it)})" } ?: " 11%"}"
                                } else {
                                    "Subtotal item netto: ${Formatters.formatRupiah(report.computedItemsSubtotal)}"
                                }
                                Text(
                                    text = taxHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = (if (report.hasSignificantDiscrepancy) ApotekStatusColors.Warning else ApotekStatusColors.Safe).copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "invoice_review_pricing_settings", contentType = "invoice_pricing") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (allLinesAlreadyIncludePpn) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ApotekStatusColors.SafeBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_ppn_already_included_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = ApotekStatusColors.Safe,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Harga satuan faktur sudah termasuk PPN (setelah diskon). Kasir otomatis hanya menambahkan Laba 10%.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ApotekStatusColors.Safe,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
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
                                InvoicePriceBasis.entries.forEach { basis ->
                                    val isSelected = priceBasis == basis
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { applyPriceBasis(basis) },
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
                                color = if (priceBasis == InvoicePriceBasis.INCLUDED_PPN) {
                                    ApotekStatusColors.Safe
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                if (hasPriceDifferenceAgainstCatalog) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_buy_price_strategy_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Pengaman harga modal (beda PBF / diskon):",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                InvoiceBuyPriceStrategy.entries.forEach { strategy ->
                                    FilterChip(
                                        selected = buyPriceStrategy == strategy,
                                        onClick = { buyPriceStrategy = strategy },
                                        label = { Text(strategy.label, maxLines = 1) },
                                        leadingIcon = if (buyPriceStrategy == strategy) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        modifier = Modifier.testTag("invoice_price_strategy_${strategy.name.lowercase()}")
                                    )
                                }
                            }
                            Text(
                                text = buyPriceStrategy.shortHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item(key = "invoice_review_section_header", contentType = "section_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Daftar Obat Terdeteksi ($selectedCount/${editableLines.size} dipilih)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (selectedTotalValue > 0L) {
                    Text(
                        text = Formatters.formatRupiah(selectedTotalValue),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        itemsIndexed(
            items = editableLines,
            key = { _, item -> item.localId },
            contentType = { _, _ -> "invoice_review_line" }
        ) { index, line ->
            var showCatalogMenu by remember { mutableStateOf(false) }
            var showManufacturerMenu by remember { mutableStateOf(false) }
            var showExpiryPicker by remember { mutableStateOf(false) }
            var showRetailUnitMenu by remember { mutableStateOf(false) }
            var retailUnitEditedManually by remember(line.localId) { mutableStateOf(false) }
            var categoryEditedManually by remember(line.localId) { mutableStateOf(false) }
            var expiryInput by remember(line.localId) {
                mutableStateOf(InvoiceAnalyzer.formatIsoToDisplayInput(line.expiryDateIso))
            }
            var discountInput by remember(line.localId) {
                mutableStateOf(
                    when {
                        line.discountPercent <= 0.0 -> ""
                        line.discountPercent % 1.0 == 0.0 -> line.discountPercent.toInt().toString()
                        else -> line.discountPercent.toString()
                    }
                )
            }
            var grossPackHna by remember(line.localId) {
                mutableStateOf(
                    when {
                        line.discountPercent > 0.0 && line.hnaPerUnit > 0L -> line.hnaPerUnit
                        line.discountPercent in 0.01..94.99 && line.basePackBuyPricePerUnit > 0L ->
                            (line.basePackBuyPricePerUnit.toDouble() / (1.0 - line.discountPercent / 100.0)).roundToLong()
                        else -> line.basePackBuyPricePerUnit
                    }
                )
            }
            var preDiscountBasePack by remember(line.localId) {
                mutableStateOf(line.basePackBuyPricePerUnit)
            }
            var applyDiscountToPrice by remember(line.localId) {
                mutableStateOf(true)
            }
            val manufacturerFocusRequester = remember { FocusRequester() }
            val matchedMed = catalogById[line.matchedMedicineId]
            val selectedMfgKey = MedicineMatcher.normalizeSupplierKey(line.manufacturer)
            val effectiveCategory = BatchFefoHelper.inferCategory(line.invoiceItemName, line.category)
            val parsedExpiryMillis = InvoiceAnalyzer.parseIsoDateToMillis(expiryInput)
            val hasExpirySyntaxError = expiryInput.isNotBlank() && parsedExpiryMillis == null
            val expiryStatus = parsedExpiryMillis?.let { Formatters.getExpiryStatus(it) }

            fun applyDiscountState(rawDiscPct: Double, cutFromGross: Boolean) {
                val clampedDisc = rawDiscPct.coerceIn(0.0, 95.0)
                val applyPpn = includePpnInPrices && !line.priceAlreadyIncludesPpn
                val nextPackBase = if (cutFromGross && grossPackHna > 0L) {
                    (grossPackHna.toDouble() * (1.0 - clampedDisc / 100.0)).roundToLong().coerceAtLeast(0L)
                } else {
                    preDiscountBasePack
                }
                val nextUnitBase = if (line.conversionApplied && line.packContentsCount > 1) {
                    (nextPackBase.toDouble() / line.packContentsCount.toDouble()).roundToLong().coerceAtLeast(0L)
                } else {
                    nextPackBase
                }
                editableLines[index] = line.copy(
                    discountPercent = clampedDisc,
                    hnaPerUnit = when {
                        clampedDisc > 0.0 && grossPackHna > 0L -> grossPackHna
                        else -> line.hnaPerUnit
                    },
                    basePackBuyPricePerUnit = nextPackBase,
                    baseBuyPricePerUnit = nextUnitBase,
                    packBuyPricePerUnit = InvoiceIntelligenceHelper.applyPpnToUnitPrice(nextPackBase, applyPpn),
                    buyPricePerUnit = InvoiceIntelligenceHelper.applyPpnToUnitPrice(nextUnitBase, applyPpn)
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        0.75.dp,
                        if (line.included) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        IosGroupedCardShape
                    ),
                shape = IosGroupedCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(
                            checked = line.included,
                            onCheckedChange = { checked ->
                                editableLines[index] = line.copy(included = checked)
                            }
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                onClick = { showCatalogMenu = true },
                                shape = RoundedCornerShape(8.dp),
                                color = if (matchedMed != null) ApotekStatusColors.SafeBg else ApotekStatusColors.InfoBg
                            ) {
                                val mfgInfo = matchedMed?.manufacturer?.takeIf { it.isNotBlank() }
                                    ?: line.manufacturer.takeIf { it.isNotBlank() }
                                val needsMfgVerify = line.manufacturerInferred && line.manufacturer.isNotBlank() && matchedMed == null
                                Text(
                                    text = if (matchedMed != null) {
                                        val mfgSuffix = mfgInfo?.let { " • $it" } ?: ""
                                        "Cocok -> ${matchedMed.name}$mfgSuffix (Stok ${matchedMed.stock} -> ${matchedMed.stock + line.quantity})"
                                    } else {
                                        val mfgSuffix = line.manufacturer.takeIf { it.isNotBlank() }?.let {
                                            if (needsMfgVerify) " • Pabrik: $it (cek)" else " • Pabrik: $it"
                                        } ?: ""
                                        "Obat Baru • $effectiveCategory$mfgSuffix (Ketuk untuk kaitkan)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (matchedMed != null) ApotekStatusColors.Safe else ApotekStatusColors.Info,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            if (showCatalogMenu) {
                                SearchableOptionDialog(
                                    title = "Kaitkan dengan Stok Gudang",
                                    searchPlaceholder = "Cari obat, pabrik, atau barcode...",
                                    options = catalogPickerOptions,
                                    selectedKey = line.matchedMedicineId,
                                    pinnedActions = {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    editableLines[index] = line.copy(
                                                        matchedMedicineId = null,
                                                        forceCreateNew = true
                                                    )
                                                    showCatalogMenu = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "+ Buat Sebagai Obat Baru",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    },
                                    onSelect = { option ->
                                        editableLines[index] = line.copy(
                                            matchedMedicineId = option.value.id,
                                            forceCreateNew = false
                                        )
                                        showCatalogMenu = false
                                    },
                                    onDismiss = { showCatalogMenu = false }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = line.invoiceItemName,
                        onValueChange = { updatedName ->
                            val clipped = updatedName.take(120)
                            val inferredMfg = if (line.manufacturer.isBlank()) {
                                MedicineMatcher.inferManufacturerWithSource(clipped, "", catalogMedicines)
                            } else {
                                null
                            }
                            val autoCategory = if (!categoryEditedManually) {
                                BatchFefoHelper.inferCategory(clipped, null)
                            } else {
                                line.category
                            }
                            editableLines[index] = line.copy(
                                invoiceItemName = clipped,
                                manufacturer = inferredMfg?.name?.takeIf { it.isNotBlank() } ?: line.manufacturer,
                                manufacturerInferred = if (inferredMfg != null && inferredMfg.name.isNotBlank()) {
                                    inferredMfg.source in setOf("brand", "catalog")
                                } else {
                                    line.manufacturerInferred
                                },
                                manufacturerSource = if (inferredMfg != null && inferredMfg.name.isNotBlank()) {
                                    inferredMfg.source
                                } else {
                                    line.manufacturerSource
                                },
                                category = autoCategory
                            )
                        },
                        label = { Text("Nama Obat") },
                        placeholder = { Text("Contoh: Amoxicillin 500mg Kaplet") },
                        isError = line.included && line.invoiceItemName.isBlank(),
                        supportingText = if (line.included && line.invoiceItemName.isBlank()) {
                            { Text("Nama obat tidak boleh kosong") }
                        } else null,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_item_name_input_$index")
                    )

                    if (line.mathWarning != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("invoice_item_math_warning_$index"),
                            shape = RoundedCornerShape(8.dp),
                            color = ApotekStatusColors.WarningBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = ApotekStatusColors.Warning,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = line.mathWarning,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ApotekStatusColors.Warning,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = line.quantity.toString(),
                            onValueChange = { raw ->
                                val parsed = raw.filter { it.isDigit() }.toIntOrNull() ?: 0
                                editableLines[index] = line.copy(quantity = parsed)
                            },
                            label = { Text("+Jumlah (${line.unit})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.9f)
                        )
                        OutlinedTextField(
                            value = if (line.buyPricePerUnit > 0L) line.buyPricePerUnit.toString() else "",
                            onValueChange = { raw ->
                                val parsed = raw.filter { it.isDigit() }.toLongOrNull() ?: 0L
                                val nextBase = if (includePpnInPrices && !line.priceAlreadyIncludesPpn) {
                                    InvoiceIntelligenceHelper.stripPpnFromUnitPrice(parsed)
                                } else {
                                    parsed
                                }
                                val nextPackBase = if (line.conversionApplied && line.packContentsCount > 1) {
                                    nextBase * line.packContentsCount
                                } else {
                                    nextBase
                                }
                                preDiscountBasePack = nextPackBase
                                grossPackHna = nextPackBase
                                if (line.discountPercent > 0.0 && applyDiscountToPrice) {
                                    // User typed the final price directly -> treat it as netto so we don't double-cut or jump back
                                    applyDiscountToPrice = false
                                }
                                editableLines[index] = line.copy(
                                    buyPricePerUnit = parsed,
                                    baseBuyPricePerUnit = nextBase,
                                    packBuyPricePerUnit = if (!line.conversionApplied) parsed else line.packBuyPricePerUnit,
                                    basePackBuyPricePerUnit = nextPackBase
                                )
                            },
                            label = { Text("Harga/${line.unit} (Rp)") },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("invoice_item_price_input_$index")
                        )
                    }

                    // Manual PBF discount (%) column with 1-tap auto-cut vs already-netto toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = discountInput,
                            onValueChange = { raw ->
                                val filtered = raw.replace(',', '.')
                                    .filter { it.isDigit() || it == '.' }
                                    .let { txt ->
                                        val firstDot = txt.indexOf('.')
                                        if (firstDot >= 0) {
                                            txt.substring(0, firstDot + 1) +
                                                txt.substring(firstDot + 1).replace(".", "").take(2)
                                        } else {
                                            txt
                                        }
                                    }
                                    .take(5)
                                discountInput = filtered
                                val parsed = filtered.toDoubleOrNull()?.coerceIn(0.0, 95.0) ?: 0.0
                                applyDiscountState(parsed, applyDiscountToPrice)
                            },
                            label = { Text("Diskon PBF (%)") },
                            placeholder = { Text("0") },
                            suffix = { Text("%") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("invoice_item_discount_input_$index")
                        )
                        if (line.discountPercent > 0.0) {
                            val modeHintText = if (applyDiscountToPrice) {
                                "Dipotong dari ${Formatters.formatRupiah(grossPackHna)}"
                            } else {
                                "Diskon hanya dicatat, harga tetap"
                            }
                            Text(
                                text = modeHintText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (applyDiscountToPrice) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1.1f)
                            )
                        } else {
                            Text(
                                text = "Isi manual jika diskon di faktur belum terbaca AI",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1.1f)
                            )
                        }
                    }
                    if (line.discountPercent > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = applyDiscountToPrice,
                                onClick = {
                                    if (!applyDiscountToPrice) {
                                        applyDiscountToPrice = true
                                        applyDiscountState(line.discountPercent, true)
                                    }
                                },
                                label = {
                                    Text(
                                        text = "Potong otomatis",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = if (applyDiscountToPrice) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("invoice_item_discount_cut_$index")
                            )
                            FilterChip(
                                selected = !applyDiscountToPrice,
                                onClick = {
                                    if (applyDiscountToPrice) {
                                        applyDiscountToPrice = false
                                        applyDiscountState(line.discountPercent, false)
                                    }
                                },
                                label = {
                                    Text(
                                        text = "Sudah netto",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = if (!applyDiscountToPrice) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("invoice_item_discount_netto_$index")
                            )
                        }
                        val discDisplay = if (line.discountPercent % 1.0 == 0.0) {
                            line.discountPercent.toInt().toString()
                        } else {
                            line.discountPercent.toString()
                        }
                        val calcPreview = if (applyDiscountToPrice && grossPackHna > 0L) {
                            val cutPack = (grossPackHna.toDouble() * (1.0 - line.discountPercent.coerceIn(0.0, 95.0) / 100.0))
                                .roundToLong()
                                .coerceAtLeast(0L)
                            "Aktif: ${Formatters.formatRupiah(grossPackHna)} − $discDisplay% = ${Formatters.formatRupiah(cutPack)}"
                        } else {
                            "Aktif: harga tetap ${Formatters.formatRupiah(preDiscountBasePack)} (label diskon $discDisplay%)"
                        }
                        Text(
                            text = calcPreview,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (applyDiscountToPrice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("invoice_item_discount_preview_$index")
                        )
                    }

                    // Retail / Eceran configuration — flows automatically into Kasir on save
                    if (!line.conversionApplied) {
                        val existingCashierProduct = matchedMed?.let { cashierProductsById[it.id] }
                        val effectiveRetailCount = line.retailUnitsPerPack
                        val retailUnitLabel = line.retailUnitName.trim().ifBlank { "Strip" }
                        val retailUnitChoices = remember {
                            listOf("Strip", "Lembar", "Tablet", "Kapsul", "Sachet", "Botol", "Ampul", "Pcs")
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = if (effectiveRetailCount > 1) effectiveRetailCount.toString() else "",
                                    onValueChange = { raw ->
                                        val parsed = raw.filter { it.isDigit() }.take(4).toIntOrNull() ?: 1
                                        editableLines[index] = line.copy(
                                            retailUnitsPerPack = parsed.coerceIn(1, 5000)
                                        )
                                    },
                                    label = { Text("Isi Eceran/${line.unit}") },
                                    placeholder = {
                                        val existingCount = existingCashierProduct?.unitsPerPack?.takeIf { it > 1 }
                                        Text(existingCount?.toString() ?: "Cth: 10")
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .testTag("invoice_item_retail_count_$index")
                                )
                                Box(modifier = Modifier.weight(1.05f)) {
                                    OutlinedTextField(
                                        value = if (effectiveRetailCount > 1 || retailUnitEditedManually) {
                                            line.retailUnitName
                                        } else {
                                            ""
                                        },
                                        onValueChange = { raw ->
                                            retailUnitEditedManually = raw.isNotBlank()
                                            editableLines[index] = line.copy(
                                                retailUnitName = raw.take(24)
                                            )
                                        },
                                        label = { Text("Satuan Eceran") },
                                        placeholder = {
                                            val existingUnit = existingCashierProduct
                                                ?.takeIf { it.hasRetailOption }
                                                ?.retailUnitName
                                            Text(existingUnit ?: "Strip / Lembar")
                                        },
                                        singleLine = true,
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { showRetailUnitMenu = true },
                                                modifier = Modifier.testTag("invoice_item_retail_unit_picker_$index")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ArrowDropDown,
                                                    contentDescription = "Pilih satuan eceran"
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("invoice_item_retail_unit_$index")
                                    )
                                    DropdownMenu(
                                        expanded = showRetailUnitMenu,
                                        onDismissRequest = { showRetailUnitMenu = false }
                                    ) {
                                        retailUnitChoices.forEach { presetUnit ->
                                            DropdownMenuItem(
                                                text = { Text(presetUnit) },
                                                onClick = {
                                                    retailUnitEditedManually = true
                                                    editableLines[index] = line.copy(retailUnitName = presetUnit)
                                                    showRetailUnitMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            if (effectiveRetailCount > 1) {
                                val estimatedPackSell = if (line.buyPricePerUnit > 0L) {
                                    val includeTax = priceBasis.cashierIncludeTax11 && !line.priceAlreadyIncludesPpn
                                    val previewMargin = if (includeTax) {
                                        existingCashierProduct?.marginPercent
                                            ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
                                    } else {
                                        CashierCalculations.DEFAULT_MARGIN_PERCENT
                                    }
                                    CashierCalculations.suggestSellPrice(
                                        buyPrice = line.buyPricePerUnit,
                                        discountPercent = 0.0,
                                        includeTax11 = includeTax,
                                        marginPercent = previewMargin
                                    )
                                } else {
                                    0L
                                }
                                val estimatedRetailSell = if (estimatedPackSell > 0L) {
                                    CashierCalculations.suggestRetailPrice(estimatedPackSell, effectiveRetailCount)
                                } else {
                                    0L
                                }
                                val previewText = if (estimatedRetailSell > 0L) {
                                    "Kasir otomatis: 1 ${line.unit} = $effectiveRetailCount $retailUnitLabel (≈ ${Formatters.formatRupiah(estimatedRetailSell)}/$retailUnitLabel)"
                                } else {
                                    "Kasir otomatis: 1 ${line.unit} = $effectiveRetailCount $retailUnitLabel"
                                }
                                Text(
                                    text = previewText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.testTag("invoice_item_retail_preview_$index")
                                )
                            } else if (retailUnitEditedManually) {
                                Text(
                                    text = "Isi jumlah eceran (> 1) agar satuan \"$retailUnitLabel\" aktif di kasir.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ApotekStatusColors.Warning
                                )
                            } else if (existingCashierProduct != null && existingCashierProduct.hasRetailOption) {
                                Text(
                                    text = "Di kasir saat ini: 1 ${existingCashierProduct.unit} = ${existingCashierProduct.unitsPerPack} ${existingCashierProduct.retailUnitName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    val isLinePpnIncludedOnly = priceBasis == InvoicePriceBasis.INCLUDED_PPN && !line.priceAlreadyIncludesPpn
                    val showPpnBadge = (includePpnInPrices && !line.priceAlreadyIncludesPpn && line.buyPricePerUnit > 0L) ||
                        (line.priceAlreadyIncludesPpn && line.buyPricePerUnit > 0L) ||
                        (isLinePpnIncludedOnly && line.buyPricePerUnit > 0L)
                    if (line.hnaPerUnit > 0L || line.discountPercent > 0.0 || line.bonusQuantity > 0 || showPpnBadge) {
                        val pricingDetail = buildList {
                            if (line.hnaPerUnit > 0L) add("HNA ${Formatters.formatRupiah(line.hnaPerUnit)}")
                            if (line.discountPercent > 0.0) {
                                val discText = if (line.discountPercent % 1.0 == 0.0) {
                                    "${line.discountPercent.toInt()}%"
                                } else {
                                    "${line.discountPercent}%"
                                }
                                add("Disc $discText")
                            }
                            if ((line.priceAlreadyIncludesPpn || isLinePpnIncludedOnly) && line.buyPricePerUnit > 0L) {
                                add("Sudah ada PPN (+Laba 10%)")
                            } else if (includePpnInPrices && line.buyPricePerUnit > 0L) {
                                add("+PPN 11% (dasar ${Formatters.formatRupiah(line.baseBuyPricePerUnit)})")
                            }
                            if (line.bonusQuantity > 0) add("Bonus +${line.bonusQuantity}")
                            if (line.lineTotalPrinted > 0L) add("Tercetak ${Formatters.formatRupiah(line.lineTotalPrinted)}")
                        }.joinToString(" • ")
                        Text(
                            text = pricingDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                isLinePpnIncludedOnly || line.priceAlreadyIncludesPpn -> ApotekStatusColors.Safe
                                includePpnInPrices -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    if (matchedMed != null && !line.forceCreateNew) {
                        val comparison = InvoiceIntelligenceHelper.compareBuyPrices(
                            existingBuyPrice = matchedMed.buyPrice,
                            existingStock = matchedMed.stock,
                            incomingBuyPrice = line.buyPricePerUnit,
                            incomingQty = line.quantity,
                            strategy = buyPriceStrategy
                        )
                        if (comparison != null && comparison.hasDifference) {
                            val pctInt = abs(comparison.deltaPercent).roundToLong()
                            val isWarn = comparison.isLowerThanExisting || comparison.isSignificantRise
                            val bg = if (isWarn) ApotekStatusColors.WarningBg else ApotekStatusColors.InfoBg
                            val fg = if (isWarn) ApotekStatusColors.Warning else ApotekStatusColors.Info
                            val arrowText = if (comparison.isLowerThanExisting) "Modal turun $pctInt%" else "Modal naik $pctInt%"
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = bg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_price_compare_badge_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isWarn) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    val keptOlderHighest = buyPriceStrategy == InvoiceBuyPriceStrategy.HIGHEST &&
                                        comparison.isLowerThanExisting
                                    val discountNote = if (keptOlderHighest) {
                                        " Label diskon lama tetap dipertahankan."
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = "$arrowText (${Formatters.formatRupiah(comparison.existingPrice)} -> ${Formatters.formatRupiah(comparison.incomingPrice)}). Disimpan (${buyPriceStrategy.label}): ${Formatters.formatRupiah(comparison.resolvedPrice)}.$discountNote",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        val cashierProduct = cashierProductsById[matchedMed.id]
                        if (cashierProduct != null && cashierProduct.buyDiscountPercent > 0.0) {
                            val oldDisc = if (cashierProduct.buyDiscountPercent % 1.0 == 0.0) {
                                "${cashierProduct.buyDiscountPercent.toInt()}%"
                            } else {
                                "${cashierProduct.buyDiscountPercent}%"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ApotekStatusColors.WarningBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_discount_reset_notice_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = ApotekStatusColors.Warning,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Diskon manual lama ($oldDisc) di Atur Harga otomatis direset ke 0% saat simpan agar tidak dobel diskon.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApotekStatusColors.Warning
                                    )
                                }
                            }
                        } else if (cashierProduct != null && cashierProduct.hasCustomSellPrice) {
                            Text(
                                text = "Harga jual kasir dikunci manual (${Formatters.formatRupiah(cashierProduct.effectiveUnitPrice)}). Cek Atur Harga bila perlu disesuaikan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (line.packContentsCount > 1 && line.packContentsUnit.isNotBlank()) {
                        val convertedQty = (line.packQuantity * line.packContentsCount).coerceAtLeast(1)
                        val convertedBasePrice = if (line.basePackBuyPricePerUnit > 0L) {
                            (line.basePackBuyPricePerUnit.toDouble() / line.packContentsCount.toDouble()).roundToLong()
                        } else {
                            0L
                        }
                        val applyPpn = includePpnInPrices && !line.priceAlreadyIncludesPpn
                        val convertedPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(convertedBasePrice, applyPpn)
                        val restoredPackPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(line.basePackBuyPricePerUnit, applyPpn)
                        Surface(
                            onClick = {
                                val nextApplied = !line.conversionApplied
                                editableLines[index] = if (nextApplied) {
                                    line.copy(
                                        conversionApplied = true,
                                        quantity = convertedQty,
                                        unit = line.packContentsUnit,
                                        baseBuyPricePerUnit = convertedBasePrice,
                                        buyPricePerUnit = convertedPrice
                                    )
                                } else {
                                    line.copy(
                                        conversionApplied = false,
                                        quantity = line.packQuantity,
                                        unit = line.packUnit,
                                        baseBuyPricePerUnit = line.basePackBuyPricePerUnit,
                                        buyPricePerUnit = restoredPackPrice
                                    )
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (line.conversionApplied) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("invoice_item_pack_convert_$index")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (line.conversionApplied) {
                                        "Konversi aktif: ${line.packQuantity} ${line.packUnit} -> +$convertedQty ${line.packContentsUnit}"
                                    } else {
                                        "Isi kemasan: ${line.packQuantity} ${line.packUnit} x ${line.packContentsCount} ${line.packContentsUnit}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (line.conversionApplied) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (line.conversionApplied) "Pakai ${line.packUnit}" else "Konversi",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = line.batchNumber,
                        onValueChange = { editableLines[index] = line.copy(batchNumber = it) },
                        label = { Text("Nomor Batch") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = expiryInput,
                        onValueChange = { raw ->
                            val clipped = raw.take(30)
                            expiryInput = clipped
                            editableLines[index] = line.copy(
                                expiryDateIso = clipped.trim().takeIf { it.isNotBlank() }
                            )
                        },
                        label = { Text("Expired Date (ED)") },
                        placeholder = { Text("DD/MM/YYYY atau MM/YYYY") },
                        isError = line.included && hasExpirySyntaxError,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showExpiryPicker = true },
                                modifier = Modifier.testTag("invoice_item_expiry_picker_$index")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_schedule),
                                    contentDescription = "Pilih tanggal kadaluarsa"
                                )
                            }
                        },
                        supportingText = {
                            when {
                                hasExpirySyntaxError -> {
                                    Text("Format tidak valid. Contoh: 15/08/2028 atau 08/2028")
                                }
                                parsedExpiryMillis != null -> {
                                    val formattedDate = Formatters.formatDateShort(parsedExpiryMillis)
                                    val (hintText, hintColor) = when (expiryStatus) {
                                        ExpiryStatus.EXPIRED ->
                                            "Terbaca: $formattedDate • Sudah Kadaluarsa!" to ApotekStatusColors.Danger
                                        ExpiryStatus.CRITICAL_30 ->
                                            "Terbaca: $formattedDate • Kritis (< 30 hari)!" to ApotekStatusColors.Danger
                                        ExpiryStatus.WARNING_90 ->
                                            "Terbaca: $formattedDate • Mendekati ED (< 90 hari)" to ApotekStatusColors.Warning
                                        else ->
                                            "Terbaca: $formattedDate" to ApotekStatusColors.Safe
                                    }
                                    Text(text = hintText, color = hintColor)
                                }
                                else -> {
                                    Text(
                                        text = "Tidak terbaca di faktur (jika kosong, otomatis +1 tahun saat disimpan)",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_item_expiry_input_$index")
                    )

                    if (showExpiryPicker) {
                        InvoiceExpiryDatePickerDialog(
                            initialUtcMillis = InvoiceAnalyzer.isoToUtcPickerMillis(expiryInput),
                            onConfirmUtcMillis = { utcMillis ->
                                val iso = InvoiceAnalyzer.utcPickerMillisToIso(utcMillis)
                                expiryInput = InvoiceAnalyzer.formatIsoToDisplayInput(iso)
                                editableLines[index] = line.copy(expiryDateIso = iso)
                                showExpiryPicker = false
                            },
                            onDismiss = { showExpiryPicker = false }
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = line.manufacturer,
                                onValueChange = {
                                    editableLines[index] = line.copy(
                                        manufacturer = it.take(100),
                                        manufacturerInferred = false,
                                        manufacturerSource = if (it.isBlank()) "" else "manual"
                                    )
                                },
                                label = { Text("Nama Pabrik / Prinsipal") },
                                placeholder = { Text("Pilih dari daftar atau ketik manual") },
                                supportingText = when {
                                    line.manufacturer.isBlank() -> {
                                        { Text("Belum terbaca — pilih pabrik atau ketik manual") }
                                    }
                                    line.manufacturerInferred -> null
                                    else -> null
                                },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showManufacturerMenu = true },
                                        modifier = Modifier.testTag("invoice_manufacturer_picker_$index")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Pilih pabrik dari daftar"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(manufacturerFocusRequester)
                                    .testTag("invoice_manufacturer_input_$index")
                            )

                            if (showManufacturerMenu) {
                                val lineMfgOptions = remember(baseManufacturerOptions, line.manufacturer) {
                                    val cleanedCurrent = MedicineMatcher.formatCleanSupplierName(line.manufacturer)
                                    val currentKey = MedicineMatcher.normalizeSupplierKey(cleanedCurrent)
                                    if (currentKey.isNotBlank() && baseManufacturerOptions.none { it.key == currentKey }) {
                                        listOf(
                                            SearchableOptionItem(
                                                key = currentKey,
                                                label = cleanedCurrent,
                                                value = cleanedCurrent
                                            )
                                        ) + baseManufacturerOptions
                                    } else {
                                        baseManufacturerOptions
                                    }
                                }
                                SearchableOptionDialog(
                                    title = "Pilih Pabrik / Prinsipal",
                                    searchPlaceholder = "Cari nama pabrik...",
                                    options = lineMfgOptions,
                                    selectedKey = selectedMfgKey.takeIf { it.isNotBlank() },
                                    pinnedActions = {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    showManufacturerMenu = false
                                                    editableLines[index] = line.copy(
                                                        manufacturer = "",
                                                        manufacturerInferred = false,
                                                        manufacturerSource = ""
                                                    )
                                                    manufacturerFocusRequester.requestFocus()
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
                                        editableLines[index] = line.copy(
                                            manufacturer = option.value,
                                            manufacturerInferred = false,
                                            manufacturerSource = "manual"
                                        )
                                        showManufacturerMenu = false
                                    },
                                    onDismiss = { showManufacturerMenu = false }
                                )
                            }
                        }

                        if (line.manufacturerInferred && line.manufacturer.isNotBlank()) {
                            val badgeHint = when (line.manufacturerSource) {
                                "ai_recognized" -> "Pabrik dikenali AI dari merek — cek sebelum simpan"
                                "catalog" -> "Disamakan dari riwayat gudang — cek sebelum simpan"
                                else -> "Ditebak otomatis dari merek obat — cek sebelum simpan"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ApotekStatusColors.WarningBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_manufacturer_verify_badge_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = ApotekStatusColors.Warning,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = badgeHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ApotekStatusColors.Warning,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            editableLines[index] = line.copy(
                                                manufacturerInferred = false,
                                                manufacturerSource = "verified"
                                            )
                                        },
                                        modifier = Modifier.testTag("invoice_manufacturer_confirm_button_$index")
                                    ) {
                                        Text(
                                            text = "Sesuai",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ApotekStatusColors.Warning
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (matchedMed == null || line.forceCreateNew) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Kategori stok gudang:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                BatchFefoHelper.PHARMACY_CATEGORIES.forEach { presetCat ->
                                    FilterChip(
                                        selected = effectiveCategory.equals(presetCat, ignoreCase = true),
                                        onClick = {
                                            categoryEditedManually = true
                                            editableLines[index] = line.copy(category = presetCat)
                                        },
                                        label = { Text(presetCat) },
                                        modifier = Modifier.testTag("invoice_item_category_${index}_$presetCat")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    if (selectedTotalValue > 0L) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$selectedCount item dipilih",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Total: ${Formatters.formatRupiah(selectedTotalValue)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("invoice_review_total_value")
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = { showRetakeConfirm = true },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text("Foto Ulang")
        }
        Button(
            onClick = {
                val resolvedLines = editableLines.map { line ->
                    val lineIncludeTax11 = priceBasis.cashierIncludeTax11 && !line.priceAlreadyIncludesPpn
                    val existing = if (line.included && !line.forceCreateNew) {
                        catalogById[line.matchedMedicineId]
                    } else {
                        null
                    }
                    if (existing != null) {
                        val mergedPrice = InvoiceIntelligenceHelper.resolveMergedBuyPrice(
                            existingBuyPrice = existing.buyPrice,
                            existingStock = existing.stock,
                            incomingBuyPrice = line.buyPricePerUnit,
                            incomingQty = line.quantity,
                            strategy = buyPriceStrategy
                        )
                        val keptOlderHigherPrice =
                            buyPriceStrategy == InvoiceBuyPriceStrategy.HIGHEST &&
                                existing.buyPrice > line.buyPricePerUnit
                        line.copy(
                            buyPricePerUnit = mergedPrice,
                            skipPbfDiscountUpdate = keptOlderHigherPrice,
                            updateCashierTaxMode = !lineIncludeTax11 && !keptOlderHigherPrice,
                            cashierIncludeTax11 = lineIncludeTax11
                        )
                    } else {
                        line.copy(
                            updateCashierTaxMode = !lineIncludeTax11,
                            cashierIncludeTax11 = lineIncludeTax11
                        )
                    }
                }
                onConfirmIntake(invoiceNumber, supplierName, resolvedLines)
            },
            enabled = canConfirm,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("confirm_invoice_intake_button"),
            shape = IosPillShape
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Tambah Stok ($selectedCount)",
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showRetakeConfirm) {
        IosAlertPopup(
            title = "Foto Ulang Faktur?",
            message = "Hasil pembacaan faktur yang sekarang akan diganti dengan foto faktur baru.",
            confirmLabel = "Ya, Foto Ulang",
            dismissLabel = "Batal",
            isDestructive = true,
            onConfirm = {
                showRetakeConfirm = false
                onRetake()
            },
            onDismiss = { showRetakeConfirm = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InvoiceExpiryDatePickerDialog(
    initialUtcMillis: Long?,
    onConfirmUtcMillis: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMillis
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = datePickerState.selectedDateMillis
                    if (selected != null) {
                        onConfirmUtcMillis(selected)
                    } else {
                        onDismiss()
                    }
                }
            ) {
                Text("Pilih")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}

private fun createTempInvoiceUri(context: Context, cleanExisting: Boolean = true): Uri {
    val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
    val staleCutoff = System.currentTimeMillis() - 30L * 60L * 1000L
    dir.listFiles()?.forEach { file ->
        if (cleanExisting || file.lastModified() < staleCutoff) {
            file.delete()
        }
    }
    val file = File(dir, "faktur_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}
