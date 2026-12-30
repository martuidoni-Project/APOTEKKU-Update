package com.example.ui.components

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.CashierSaleRecord
import com.example.data.local.cashier.CashierShiftReport
import com.example.data.local.cashier.CashierShiftSummary
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BluetoothPrinterManager
import com.example.util.EscPosReceiptBuilder
import com.example.util.Formatters
import com.example.util.ThermalPrinterConfig
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashierReceiptSheet(
    pharmacyName: String,
    sale: CashierSaleRecord,
    printerConfig: ThermalPrinterConfig = ThermalPrinterConfig(),
    autoPrintMessage: String? = null,
    autoPrintIsError: Boolean = false,
    onOpenPrinterSettings: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val receiptText = remember(pharmacyName, sale) {
        CashierCalculations.formatReceiptText(pharmacyName, sale)
    }

    var isPrinting by remember { mutableStateOf(false) }
    var printFeedback by remember(sale.id) { mutableStateOf<String?>(null) }
    var printFeedbackIsError by remember(sale.id) { mutableStateOf(false) }

    val displayMessage = printFeedback ?: autoPrintMessage
    val displayIsError = if (printFeedback != null) printFeedbackIsError else autoPrintIsError

    fun executePrint() {
        if (!printerConfig.isConfigured) {
            onOpenPrinterSettings()
            return
        }
        scope.launch {
            isPrinting = true
            printFeedback = null
            val bytes = EscPosReceiptBuilder.buildReceiptBytes(
                pharmacyName = pharmacyName,
                sale = sale,
                paperWidth = printerConfig.paperWidth,
                autoCut = printerConfig.autoCutEnabled
            )
            BluetoothPrinterManager.printBytes(
                context = context,
                printerAddress = printerConfig.address,
                bytes = bytes,
                onReconnecting = { attempt, maxAttempts ->
                    printFeedbackIsError = false
                    printFeedback = "Koneksi printer terputus, mencoba ulang ($attempt/$maxAttempts)..."
                }
            )
                .onSuccess {
                    printFeedbackIsError = false
                    printFeedback = "Struk terkirim ke ${printerConfig.name.ifBlank { "printer" }}."
                }
                .onFailure { err ->
                    printFeedbackIsError = true
                    printFeedback = err.message ?: "Gagal mencetak struk."
                }
            isPrinting = false
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            executePrint()
        } else {
            printFeedbackIsError = true
            printFeedback = "Izin Bluetooth diperlukan untuk mencetak struk."
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 560.dp,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = "Struk ${sale.receiptNumber}",
                subtitle = if (sale.synced) "Sudah dikirim ke stok gudang online" else "Tersimpan offline • kirim saat tutup apotek",
                onDismiss = onDismiss
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pharmacyName.ifBlank { "Apotek Firdaus Farma" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sale.synced) ApotekStatusColors.SafeBg else ApotekStatusColors.WarningBg
                        ) {
                            Text(
                                text = if (sale.synced) "Terkirim" else "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (sale.synced) ApotekStatusColors.Safe else ApotekStatusColors.Warning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = "${Formatters.formatDateTime(sale.createdAtMillis)} • ${sale.paymentMethod.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    sale.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${item.quantity} ${item.unit}${if (item.isRetail) " (eceran)" else ""} × ${Formatters.formatRupiah(item.unitPrice)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                Formatters.formatRupiah(item.lineTotal),
                                style = MonoLabelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    if (sale.discountAmount > 0L) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Diskon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("-${Formatters.formatRupiah(sale.discountAmount)}", style = MonoLabelSmall, color = ApotekStatusColors.Danger)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("TOTAL", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            Formatters.formatRupiah(sale.totalAmount),
                            style = MonoLabelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (sale.paymentMethod.isCash) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Bayar / Kembali", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${Formatters.formatRupiah(sale.amountPaid)} / ${Formatters.formatRupiah(sale.changeAmount)}",
                                style = MonoLabelSmall
                            )
                        }
                    }
                }
            }

            // Bluetooth printer status row
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            if (printerConfig.isConfigured) R.drawable.ic_print else R.drawable.ic_bluetooth
                        ),
                        contentDescription = null,
                        tint = if (printerConfig.isConfigured) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (printerConfig.isConfigured) {
                            "${printerConfig.name.ifBlank { "Printer Bluetooth" }} • ${printerConfig.paperWidth.label}"
                        } else {
                            "Printer Bluetooth belum dipilih"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenPrinterSettings,
                        modifier = Modifier.testTag("cashier_select_printer_button")
                    ) {
                        Text(if (printerConfig.isConfigured) "Ganti" else "Pilih Printer")
                    }
                }
            }

            if (!displayMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (displayIsError) ApotekStatusColors.DangerBg else ApotekStatusColors.SafeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (displayIsError) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (displayIsError) ApotekStatusColors.Danger else ApotekStatusColors.Safe,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = displayMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (displayIsError) ApotekStatusColors.Danger else ApotekStatusColors.Safe
                        )
                    }
                }
            }

            // Primary action: Print via Bluetooth thermal printer
            Button(
                enabled = !isPrinting,
                shape = IosPillShape,
                onClick = {
                    if (!printerConfig.isConfigured) {
                        onOpenPrinterSettings()
                    } else if (BluetoothPrinterManager.requiresRuntimeConnectPermission() &&
                        !BluetoothPrinterManager.hasConnectPermission(context)
                    ) {
                        btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        executePrint()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("cashier_print_receipt_button")
            ) {
                if (isPrinting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Mencetak Struk...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_print),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (printerConfig.isConfigured) "Cetak Struk" else "Hubungkan Printer & Cetak",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    shape = IosPillShape,
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Struk ${sale.receiptNumber}")
                            putExtra(Intent.EXTRA_TEXT, receiptText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Bagikan Struk"))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cashier_share_receipt_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bagikan")
                }
                OutlinedButton(
                    shape = IosPillShape,
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cashier_new_sale_button")
                ) {
                    Text("Transaksi Baru", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashierCloseShiftSheet(
    summary: CashierShiftSummary,
    pendingSales: List<CashierSaleRecord>,
    productsById: Map<String, CashierProduct>,
    shiftHistory: List<CashierShiftReport>,
    isSyncing: Boolean,
    onVoidPendingSale: (String) -> Unit,
    onConfirmSync: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val deductionPreviews = remember(pendingSales, productsById) {
        CashierCalculations.buildDeductionPreviews(pendingSales, productsById)
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSyncing) onDismiss() },
        sheetState = sheetState,
        sheetMaxWidth = 560.dp,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = "Tutup Kasir & Kirim ke Gudang",
                subtitle = "Rekap semua penjualan offline lalu potong stok gudang online secara FEFO",
                onDismiss = { if (!isSyncing) onDismiss() }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (summary.pendingCount > 0) ApotekStatusColors.WarningBg else ApotekStatusColors.SafeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (summary.pendingCount > 0) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (summary.pendingCount > 0) ApotekStatusColors.Warning else ApotekStatusColors.Safe,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (summary.pendingCount > 0) {
                                    "${summary.pendingCount} transaksi offline siap dikirim"
                                } else {
                                    "Semua transaksi sudah terkirim ke gudang"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (summary.pendingCount > 0) ApotekStatusColors.Warning else ApotekStatusColors.Safe
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Omzet Shift", style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.formatRupiah(summary.pendingRevenue), style = MonoLabelMedium, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Tunai / Non-Tunai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${Formatters.formatRupiah(summary.cashRevenue)} / ${Formatters.formatRupiah(summary.nonCashRevenue)}",
                                style = MonoLabelSmall
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Unit Terjual", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${summary.pendingUnits} unit (${summary.distinctSkuCount} jenis obat)", style = MonoLabelSmall)
                        }
                    }
                }

                if (deductionPreviews.isNotEmpty()) {
                    IosGroupedSection(header = "Ringkasan Pemotongan Stok Gudang") {
                        deductionPreviews.forEach { preview ->
                            val product = productsById[preview.medicineId]
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = product?.name ?: preview.medicineId,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "-${preview.warehouseUnitsToDeduct} ${preview.packUnitName}",
                                        style = MonoLabelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ApotekStatusColors.Danger
                                    )
                                }
                                if (preview.soldRetailCount > 0) {
                                    val detailText = buildString {
                                        append("Terjual ")
                                        if (preview.soldPackCount > 0) {
                                            append("${preview.soldPackCount} ${preview.packUnitName} + ")
                                        }
                                        append("${preview.soldRetailCount} ${preview.retailUnitName}")
                                        if (preview.openedBoxRemainder > 0) {
                                            append(" (sisa ${preview.openedBoxRemainder} ${preview.retailUnitName} terbuka)")
                                        }
                                    }
                                    Text(
                                        text = detailText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (pendingSales.isNotEmpty()) {
                    IosGroupedSection(header = "Daftar Struk Belum Terkirim") {
                        pendingSales.forEach { sale ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${sale.receiptNumber} • ${sale.paymentMethod.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "${sale.totalUnits} unit • ${Formatters.formatRupiah(sale.totalAmount)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    enabled = !isSyncing,
                                    onClick = { onVoidPendingSale(sale.id) }
                                ) {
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

                if (shiftHistory.isNotEmpty()) {
                    IosGroupedSection(header = "Riwayat Tutup Kasir Terakhir") {
                        shiftHistory.take(5).forEach { shift ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        Formatters.formatDateTime(shift.closedAtMillis),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        Formatters.formatRupiah(shift.totalRevenue),
                                        style = MonoLabelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ApotekStatusColors.Safe
                                    )
                                }
                                Text(
                                    "${shift.transactionCount} struk • ${shift.totalUnitsSold} unit • ${shift.cashierName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Button(
                enabled = summary.pendingCount > 0 && !isSyncing,
                shape = IosPillShape,
                onClick = onConfirmSync,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("cashier_sync_shift_confirm_button")
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Mengirim ke Gudang Online...")
                } else {
                    Text(
                        text = if (summary.pendingCount > 0) {
                            "Kirim ${summary.pendingCount} Struk ke Gudang Online"
                        } else {
                            "Tidak Ada Data Belum Terkirim"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
