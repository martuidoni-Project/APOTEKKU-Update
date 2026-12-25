package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.remote.Medicine
import com.example.ui.MedicineDisplayItem
import com.example.ui.PackageScanUiState
import com.example.ui.components.ExpiryStatusPill
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosPillShape
import com.example.ui.components.IosSheetDragHandle
import com.example.ui.components.IosSheetHeader
import com.example.ui.components.IosSheetShape
import com.example.ui.components.PackageInlineCaptureStrip
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BatchBreakdownDialog(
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
internal fun RestockDialog(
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
internal fun PbfSelectorField(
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
