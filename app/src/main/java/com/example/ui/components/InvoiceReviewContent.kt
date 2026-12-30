package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.InvoiceAnalyzer
import com.example.data.ai.InvoiceBuyPriceStrategy
import com.example.data.ai.InvoiceIntelligenceHelper
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.remote.Medicine
import com.example.ui.InvoiceIntakeMetadata
import com.example.ui.InvoiceScanUiState
import com.example.ui.ReviewInvoiceLine
import com.example.ui.theme.ApotekStatusColors
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlin.math.abs
import kotlin.math.roundToLong

internal enum class InvoicePriceBasis(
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
internal fun ColumnScope.InvoiceReviewContent(
    scanState: InvoiceScanUiState.Review,
    catalogMedicines: List<Medicine>,
    cashierProductsById: Map<String, CashierProduct>,
    onAppendCameraPage: () -> Unit,
    onAppendGalleryPages: () -> Unit,
    onRetake: () -> Unit,
    onConfirmIntake: (
        invoiceNumber: String,
        supplierName: String,
        lines: List<ReviewInvoiceLine>,
        metadata: InvoiceIntakeMetadata
    ) -> Unit
) {
    var invoiceNumber by remember(scanState) { mutableStateOf(scanState.invoiceNumber) }
    var supplierName by remember(scanState) { mutableStateOf(scanState.supplierName) }
    var invoiceDateInput by remember(scanState) {
        mutableStateOf(InvoiceAnalyzer.formatIsoToDisplayInput(scanState.invoiceDateIso))
    }
    var dueDateInput by remember(scanState) {
        mutableStateOf(InvoiceAnalyzer.formatIsoToDisplayInput(scanState.dueDateIso))
    }
    var showInvoiceDatePicker by remember { mutableStateOf(false) }
    var showDueDatePicker by remember { mutableStateOf(false) }
    var showRetakeConfirm by remember { mutableStateOf(false) }
    var pendingConfirmation by remember(scanState) { mutableStateOf<PendingInvoiceIntakeConfirmation?>(null) }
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = invoiceDateInput,
                        onValueChange = { invoiceDateInput = it.take(20) },
                        label = { Text("Tgl. Faktur") },
                        placeholder = { Text("DD/MM/YYYY") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showInvoiceDatePicker = true },
                                modifier = Modifier.testTag("invoice_date_picker_button")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_schedule),
                                    contentDescription = "Pilih tanggal faktur"
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("invoice_date_input")
                    )
                    OutlinedTextField(
                        value = dueDateInput,
                        onValueChange = { dueDateInput = it.take(20) },
                        label = { Text("Jatuh Tempo (TOP)") },
                        placeholder = { Text("DD/MM/YYYY") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showDueDatePicker = true },
                                modifier = Modifier.testTag("invoice_due_date_picker_button")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_schedule),
                                    contentDescription = "Pilih tanggal jatuh tempo"
                                )
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("invoice_due_date_input")
                    )
                }

                // Multi-page status & append photo controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val headerMetaText = buildString {
                        append("${scanState.pageCount} hal.")
                        scanState.statedTaxAmount?.takeIf { it > 0L }?.let { tax ->
                            append(" • PPN ${Formatters.formatRupiah(tax)}")
                        }
                        scanState.statedGrandTotal?.takeIf { it > 0L }?.let { grand ->
                            append(" • Total ${Formatters.formatRupiah(grand)}")
                        }
                    }
                    Text(
                        text = headerMetaText,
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
            InvoiceReviewLineCard(
                index = index,
                line = line,
                priceBasis = priceBasis,
                buyPriceStrategy = buyPriceStrategy,
                catalogMedicines = catalogMedicines,
                catalogById = catalogById,
                cashierProductsById = cashierProductsById,
                catalogPickerOptions = catalogPickerOptions,
                baseManufacturerOptions = baseManufacturerOptions,
                onUpdateLine = { updated -> editableLines[index] = updated }
            )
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
                val resolvedInvoiceDateIso = InvoiceAnalyzer.normalizeFlexibleExpiryToIso(invoiceDateInput)
                    ?: scanState.invoiceDateIso
                val resolvedDueDateIso = InvoiceAnalyzer.normalizeFlexibleExpiryToIso(dueDateInput)
                    ?: scanState.dueDateIso
                val metadata = InvoiceIntakeMetadata(
                    invoiceDateIso = resolvedInvoiceDateIso,
                    dueDateIso = resolvedDueDateIso,
                    statedTaxAmount = scanState.statedTaxAmount ?: scanState.crossCheckReport?.statedTaxAmount,
                    statedGrandTotal = scanState.statedGrandTotal ?: scanState.crossCheckReport?.statedGrandTotal,
                    ppnIncludedInLinePrices = allLinesAlreadyIncludePpn ||
                        priceBasis == InvoicePriceBasis.INCLUDED_PPN ||
                        priceBasis == InvoicePriceBasis.ADD_PPN_11,
                    pageCount = scanState.pageCount
                )
                pendingConfirmation = PendingInvoiceIntakeConfirmation(
                    invoiceNumber = invoiceNumber,
                    supplierName = supplierName,
                    resolvedLines = resolvedLines,
                    metadata = metadata,
                    priceBasisLabel = if (allLinesAlreadyIncludePpn) {
                        "Sudah Termasuk PPN"
                    } else {
                        priceBasis.label
                    },
                    hasMathDiscrepancy = scanState.crossCheckReport?.hasSignificantDiscrepancy == true,
                    mathDiscrepancySummary = scanState.crossCheckReport?.summaryLabel
                )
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

    if (showInvoiceDatePicker) {
        InvoiceExpiryDatePickerDialog(
            initialUtcMillis = InvoiceAnalyzer.isoToUtcPickerMillis(invoiceDateInput)
                ?: InvoiceAnalyzer.isoToUtcPickerMillis(scanState.invoiceDateIso),
            onConfirmUtcMillis = { utcMillis ->
                val iso = InvoiceAnalyzer.utcPickerMillisToIso(utcMillis)
                invoiceDateInput = InvoiceAnalyzer.formatIsoToDisplayInput(iso)
                showInvoiceDatePicker = false
            },
            onDismiss = { showInvoiceDatePicker = false }
        )
    }

    if (showDueDatePicker) {
        InvoiceExpiryDatePickerDialog(
            initialUtcMillis = InvoiceAnalyzer.isoToUtcPickerMillis(dueDateInput)
                ?: InvoiceAnalyzer.isoToUtcPickerMillis(scanState.dueDateIso),
            onConfirmUtcMillis = { utcMillis ->
                val iso = InvoiceAnalyzer.utcPickerMillisToIso(utcMillis)
                dueDateInput = InvoiceAnalyzer.formatIsoToDisplayInput(iso)
                showDueDatePicker = false
            },
            onDismiss = { showDueDatePicker = false }
        )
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

    pendingConfirmation?.let { payload ->
        InvoiceConfirmTwoStepDialog(
            payload = payload,
            catalogById = catalogById,
            onConfirmFinal = {
                pendingConfirmation = null
                onConfirmIntake(
                    payload.invoiceNumber,
                    payload.supplierName,
                    payload.resolvedLines,
                    payload.metadata
                )
            },
            onDismiss = { pendingConfirmation = null }
        )
    }
}
