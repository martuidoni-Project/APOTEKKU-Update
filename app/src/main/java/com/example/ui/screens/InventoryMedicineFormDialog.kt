package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.data.remote.Medicine
import com.example.ui.DetectedPackageInfo
import com.example.ui.PackageScanUiState
import com.example.ui.components.BarcodeScannerSheet
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosPillShape
import com.example.ui.components.IosSheetDragHandle
import com.example.ui.components.IosSheetHeader
import com.example.ui.components.IosSheetShape
import com.example.ui.components.PackageInlineCaptureStrip
import com.example.ui.components.SearchableOptionDialog
import com.example.ui.components.SearchableOptionItem
import com.example.ui.theme.ApotekStatusColors
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun MedicineFormDialog(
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
        mutableStateOf(!isNew && !initial.manufacturer.isNullOrBlank())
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
            initialCashierProduct.sellPrice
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
            initialCashierProduct.retailSellPrice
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
                                border = BorderStroke(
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
                        items(
                            items = MedicineFormHelper.COMMON_UNITS,
                            key = { it },
                            contentType = { "unit_preset" }
                        ) { unitPreset ->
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
                            items(
                                items = presets,
                                key = { it.second },
                                contentType = { "expiry_preset" }
                            ) { (label, monthsAhead) ->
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
                            items(
                                items = manufacturerOptions.take(8),
                                key = { it },
                                contentType = { "manufacturer_preset" }
                            ) { quickFactory ->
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
                    border = BorderStroke(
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
                                    items(
                                        items = rackOptions,
                                        key = { it },
                                        contentType = { "rack_preset" }
                                    ) { rackPreset ->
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
