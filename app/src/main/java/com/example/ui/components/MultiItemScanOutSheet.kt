package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.remote.Medicine
import com.example.data.remote.MultiScanOutItem
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiItemScanOutSheet(
    medicines: List<Medicine>,
    isSaving: Boolean = false,
    onCommitMultiOut: (items: List<MultiScanOutItem>, reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var torchEnabled by remember { mutableStateOf(false) }
    var manualBarcode by remember { mutableStateOf("") }
    var reasonText by remember { mutableStateOf("Distribusi Resep & Etalase") }
    var lastScanNotice by remember { mutableStateOf("Scan beberapa obat berurutan tanpa menutup kamera") }
    var lastScanError by remember { mutableStateOf(false) }
    var showManualPicker by remember { mutableStateOf(false) }

    val cartQtyMap = remember { mutableStateMapOf<String, Int>() }

    fun addMedicineToCart(med: Medicine) {
        if (med.stock <= 0) {
            lastScanNotice = "Stok ${med.name} kosong (0)"
            lastScanError = true
            return
        }
        val current = cartQtyMap[med.id] ?: 0
        if (current >= med.stock) {
            lastScanNotice = "Maksimum stok ${med.name} (${med.stock} ${med.unit}) sudah tercapai"
            lastScanError = true
            return
        }
        cartQtyMap[med.id] = current + 1
        lastScanNotice = "+1 ${med.name} (Total keluar: ${current + 1} ${med.unit})"
        lastScanError = false
    }

    fun handleBarcodeScanned(rawCode: String) {
        val clean = rawCode.trim()
        if (clean.isEmpty()) return
        val matched = medicines.firstOrNull { it.barcode.equals(clean, ignoreCase = true) }
        if (matched == null) {
            lastScanNotice = "Barcode $clean belum terdaftar di katalog gudang"
            lastScanError = true
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            addMedicineToCart(matched)
        }
    }

    val medicinesById = remember(medicines) { medicines.associateBy { it.id } }
    val cartLines = remember(cartQtyMap.toMap(), medicinesById) {
        cartQtyMap.entries.mapNotNull { (id, qty) ->
            val med = medicinesById[id] ?: return@mapNotNull null
            if (qty <= 0 || med.stock <= 0) return@mapNotNull null
            med to qty.coerceAtMost(med.stock)
        }
    }
    val totalUnitsOut = cartLines.sumOf { it.second }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
                .testTag("multi_scan_out_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IosSheetHeader(
                title = "Scan Pengeluaran Multi-Item",
                subtitle = "Scan berurutan & potong stok otomatis secara FEFO",
                onDismiss = { if (!isSaving) onDismiss() },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_qr_scanner),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            )

            if (hasCameraPermission) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(Color.Black)
                ) {
                    CameraBarcodePreview(
                        torchEnabled = torchEnabled,
                        singleScan = false,
                        scanCooldownMs = 1500L,
                        onBarcodeFound = { code -> handleBarcodeScanned(code) }
                    )

                    val reticleColor = MaterialTheme.colorScheme.primaryContainer
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val boxW = size.width * 0.72f
                        val boxH = size.height * 0.6f
                        val left = (size.width - boxW) / 2f
                        val top = (size.height - boxH) / 2f
                        drawRoundRect(
                            color = reticleColor,
                            topLeft = Offset(left, top),
                            size = androidx.compose.ui.geometry.Size(boxW, boxH),
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                        drawLine(
                            color = Color(0xFF34D399),
                            start = Offset(left + 12.dp.toPx(), size.height / 2f),
                            end = Offset(left + boxW - 12.dp.toPx(), size.height / 2f),
                            strokeWidth = 2.dp.toPx()
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { torchEnabled = !torchEnabled },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                if (torchEnabled) R.drawable.ic_flash_on else R.drawable.ic_flash_off
                            ),
                            contentDescription = "Lampu kilat"
                        )
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Izinkan kamera untuk scan barcode berurutan, atau pilih obat manual di bawah.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Izinkan")
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = if (lastScanError) ApotekStatusColors.DangerBg else ApotekStatusColors.SafeBg
            ) {
                Text(
                    text = lastScanNotice,
                    style = MonoLabelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (lastScanError) ApotekStatusColors.Danger else ApotekStatusColors.Safe,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = manualBarcode,
                    onValueChange = { manualBarcode = it },
                    label = { Text("Input barcode") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (manualBarcode.isNotBlank()) {
                                handleBarcodeScanned(manualBarcode)
                                manualBarcode = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("multi_out_manual_barcode")
                )
                OutlinedButton(
                    onClick = { showManualPicker = true },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("multi_out_pick_medicine_button")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pilih")
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (cartLines.isEmpty()) {
                    item(key = "cart_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = "Daftar pengeluaran masih kosong. Arahkan kamera ke barcode atau ketuk \"Pilih\" untuk menambahkan obat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(cartLines, key = { it.first.id }) { (med, qty) ->
                        val fefoSlices = remember(med, qty) {
                            BatchFefoHelper.previewFefoDeduction(med, qty)
                        }
                        val fefoPreviewText = remember(fefoSlices) {
                            fefoSlices.joinToString(", ") { "${it.batchNumber} (-${it.deductedQty})" }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(14.dp))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = med.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${med.rackLocation} • Sisa ${med.stock} ${med.unit}",
                                        style = MonoLabelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (qty <= 1) cartQtyMap.remove(med.id) else cartQtyMap[med.id] = qty - 1
                                        },
                                        enabled = !isSaving
                                    ) {
                                        Text("-", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = "$qty",
                                        style = MonoLabelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            if (qty < med.stock) cartQtyMap[med.id] = qty + 1
                                        },
                                        enabled = !isSaving && qty < med.stock
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Tambah", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { cartQtyMap.remove(med.id) },
                                        enabled = !isSaving
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Hapus dari daftar",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            if (fefoPreviewText.isNotBlank()) {
                                Text(
                                    text = "FEFO: $fefoPreviewText",
                                    style = MonoLabelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            OutlinedTextField(
                value = reasonText,
                onValueChange = { reasonText = it.take(120) },
                label = { Text("Keterangan Pengeluaran") },
                singleLine = true,
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("multi_out_reason_input")
            )

            Button(
                onClick = {
                    val req = cartLines.map { (med, qty) ->
                        MultiScanOutItem(medicineId = med.id, quantity = qty)
                    }
                    onCommitMultiOut(req, reasonText)
                },
                enabled = !isSaving && cartLines.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("multi_out_commit_button"),
                shape = IosPillShape
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Memproses Pengeluaran...")
                } else {
                    Text(
                        text = if (cartLines.isEmpty()) {
                            "Scan / Pilih Obat Terlebih Dahulu"
                        } else {
                            "Keluarkan Total $totalUnitsOut Unit (${cartLines.size} Obat)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showManualPicker) {
        val availableMeds = remember(medicines) {
            medicines.filter { it.stock > 0 }
                .sortedBy { it.name.lowercase() }
                .map { med ->
                    SearchableOptionItem(
                        key = med.id,
                        label = med.name,
                        subtitle = "Stok ${med.stock} ${med.unit} • ${med.rackLocation} • ${med.barcode}",
                        value = med
                    )
                }
        }
        SearchableOptionDialog(
            title = "Pilih Obat Keluar",
            searchPlaceholder = "Cari nama obat, rak, atau barcode...",
            options = availableMeds,
            onSelect = { opt ->
                addMedicineToCart(opt.value)
                showManualPicker = false
            },
            onDismiss = { showManualPicker = false }
        )
    }
}
