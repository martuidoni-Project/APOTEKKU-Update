package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BluetoothPrinterManager
import com.example.util.EscPosReceiptBuilder
import com.example.util.PairedPrinterDevice
import com.example.util.ThermalPaperWidth
import com.example.util.ThermalPrinterConfig
import com.example.util.ThermalPrinterPreferences
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BluetoothPrinterSheet(
    pharmacyName: String,
    printerConfig: ThermalPrinterConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasPermission by remember { mutableStateOf(BluetoothPrinterManager.hasConnectPermission(context)) }
    val isSupported = remember { BluetoothPrinterManager.isBluetoothSupported(context) }
    var isBtEnabled by remember { mutableStateOf(BluetoothPrinterManager.isBluetoothEnabled(context)) }
    var pairedDevices by remember { mutableStateOf<List<PairedPrinterDevice>>(emptyList()) }
    var listError by remember { mutableStateOf<String?>(null) }

    var isTestingPrint by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }

    fun refreshDevices() {
        hasPermission = BluetoothPrinterManager.hasConnectPermission(context)
        isBtEnabled = BluetoothPrinterManager.isBluetoothEnabled(context)
        if (!isSupported) {
            listError = "Perangkat ini tidak mendukung Bluetooth."
            pairedDevices = emptyList()
            return
        }
        if (!hasPermission) {
            listError = null
            pairedDevices = emptyList()
            return
        }
        if (!isBtEnabled) {
            listError = null
            pairedDevices = emptyList()
            return
        }
        BluetoothPrinterManager.getPairedPrinters(context)
            .onSuccess {
                pairedDevices = it
                listError = null
            }
            .onFailure { err ->
                pairedDevices = emptyList()
                listError = err.message ?: "Gagal memuat daftar printer."
            }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            refreshDevices()
        } else {
            feedbackIsError = true
            feedbackMessage = "Izin Bluetooth diperlukan untuk menampilkan dan menghubungkan printer VSC."
        }
    }

    LaunchedEffect(Unit) {
        refreshDevices()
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
                .padding(horizontal = 18.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = "Printer Struk Bluetooth",
                subtitle = "Hubungkan printer thermal VSC / ESC-POS (58 mm atau 80 mm)",
                onDismiss = onDismiss
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Active printer summary card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (printerConfig.isConfigured) ApotekStatusColors.SafeBg else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        0.75.dp,
                        if (printerConfig.isConfigured) ApotekStatusColors.Safe.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (printerConfig.isConfigured) R.drawable.ic_print else R.drawable.ic_bluetooth
                                ),
                                contentDescription = null,
                                tint = if (printerConfig.isConfigured) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (printerConfig.isConfigured) printerConfig.name.ifBlank { "Printer Tersimpan" } else "Belum ada printer dipilih",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (printerConfig.isConfigured) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (printerConfig.isConfigured) {
                                        "${printerConfig.address} • Kertas ${printerConfig.paperWidth.label}"
                                    } else {
                                        "Pilih printer Bluetooth yang sudah dipasangkan di bawah."
                                    },
                                    style = if (printerConfig.isConfigured) MonoLabelSmall else MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (printerConfig.isConfigured) {
                                TextButton(
                                    onClick = {
                                        ThermalPrinterPreferences.clearPrinter(context)
                                        feedbackMessage = null
                                    },
                                    modifier = Modifier.testTag("printer_clear_button")
                                ) {
                                    Text("Lepas", color = ApotekStatusColors.Danger)
                                }
                            }
                        }

                        if (printerConfig.isConfigured) {
                            OutlinedButton(
                                enabled = !isTestingPrint,
                                shape = IosPillShape,
                                onClick = {
                                    if (BluetoothPrinterManager.requiresRuntimeConnectPermission() &&
                                        !BluetoothPrinterManager.hasConnectPermission(context)
                                    ) {
                                        permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                        return@OutlinedButton
                                    }
                                    scope.launch {
                                        isTestingPrint = true
                                        feedbackMessage = null
                                        val bytes = EscPosReceiptBuilder.buildTestPrintBytes(
                                            pharmacyName = pharmacyName,
                                            printerName = printerConfig.name,
                                            paperWidth = printerConfig.paperWidth,
                                            autoCut = printerConfig.autoCutEnabled
                                        )
                                        BluetoothPrinterManager.printBytes(
                                            context = context,
                                            printerAddress = printerConfig.address,
                                            bytes = bytes,
                                            onReconnecting = { attempt, maxAttempts ->
                                                feedbackIsError = false
                                                feedbackMessage = "Menghubungkan ulang printer ($attempt/$maxAttempts)..."
                                            }
                                        )
                                            .onSuccess {
                                                feedbackIsError = false
                                                feedbackMessage = "Tes cetak terkirim ke ${printerConfig.name}."
                                            }
                                            .onFailure { err ->
                                                feedbackIsError = true
                                                feedbackMessage = err.message ?: "Gagal mengirim tes cetak."
                                            }
                                        isTestingPrint = false
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("printer_test_print_button")
                            ) {
                                if (isTestingPrint) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Mengirim Tes Cetak...")
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_print),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Cetak Tes", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Feedback banner
                if (!feedbackMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (feedbackIsError) ApotekStatusColors.DangerBg else ApotekStatusColors.SafeBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (feedbackIsError) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (feedbackIsError) ApotekStatusColors.Danger else ApotekStatusColors.Safe,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = feedbackMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (feedbackIsError) ApotekStatusColors.Danger else ApotekStatusColors.Safe
                            )
                        }
                    }
                }

                // Print settings
                IosGroupedSection(header = "Pengaturan Cetak") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Ukuran Kertas",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThermalPaperWidth.entries.forEach { width ->
                                FilterChip(
                                    selected = printerConfig.paperWidth == width,
                                    onClick = { ThermalPrinterPreferences.setPaperWidth(context, width) },
                                    label = { Text("${width.label} (${width.charsPerLine} kol)") },
                                    modifier = Modifier.testTag("printer_paper_${width.storageKey}")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Otomatis cetak setelah bayar",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Langsung kirim struk saat transaksi selesai.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = printerConfig.autoPrintEnabled,
                            onCheckedChange = { ThermalPrinterPreferences.setAutoPrintEnabled(context, it) },
                            enabled = printerConfig.isConfigured,
                            modifier = Modifier.testTag("printer_auto_print_switch")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "Potong kertas otomatis",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Khusus printer yang punya auto-cutter (umumnya 80 mm).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = printerConfig.autoCutEnabled,
                            onCheckedChange = { ThermalPrinterPreferences.setAutoCutEnabled(context, it) },
                            modifier = Modifier.testTag("printer_auto_cut_switch")
                        )
                    }
                }

                // Paired Bluetooth Devices Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Perangkat Bluetooth Terpasang",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = {
                            feedbackMessage = null
                            refreshDevices()
                        },
                        modifier = Modifier.testTag("printer_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Muat ulang daftar printer",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                when {
                    !isSupported -> {
                        PrinterNoticeCard(
                            title = "Bluetooth tidak tersedia",
                            body = "Perangkat ini tidak memiliki dukungan Bluetooth untuk terhubung ke printer thermal.",
                            actionLabel = null,
                            onAction = null
                        )
                    }

                    !hasPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                        PrinterNoticeCard(
                            title = "Izin Bluetooth diperlukan",
                            body = "Berikan izin Perangkat Sekitar agar ApotekKu dapat membaca daftar printer VSC yang sudah dipasangkan.",
                            actionLabel = "Izinkan Bluetooth",
                            onAction = { permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                            actionTestTag = "printer_grant_permission_button"
                        )
                    }

                    !isBtEnabled -> {
                        PrinterNoticeCard(
                            title = "Bluetooth sedang mati",
                            body = "Aktifkan Bluetooth lalu pasangkan printer VSC Anda (PIN umum: 0000 atau 1234).",
                            actionLabel = "Buka Pengaturan Bluetooth",
                            onAction = { BluetoothPrinterManager.openBluetoothSettings(context) },
                            actionTestTag = "printer_open_bt_settings_button"
                        )
                    }

                    !listError.isNullOrBlank() -> {
                        PrinterNoticeCard(
                            title = "Gagal memuat perangkat",
                            body = listError.orEmpty(),
                            actionLabel = "Coba Lagi",
                            onAction = { refreshDevices() }
                        )
                    }

                    pairedDevices.isEmpty() -> {
                        PrinterNoticeCard(
                            title = "Belum ada perangkat terpasang",
                            body = "Nyalakan printer VSC Anda lalu pasangkan dulu di Pengaturan Bluetooth HP (PIN umum: 0000 atau 1234), kemudian tekan Muat Ulang.",
                            actionLabel = "Buka Pengaturan Bluetooth",
                            onAction = { BluetoothPrinterManager.openBluetoothSettings(context) },
                            actionTestTag = "printer_open_bt_settings_button"
                        )
                    }

                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            pairedDevices.forEach { device ->
                                val isSelected = device.address.equals(printerConfig.address, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        if (isSelected) 1.2.dp else 0.6.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .clickable {
                                            ThermalPrinterPreferences.selectPrinter(context, device)
                                            feedbackIsError = false
                                            feedbackMessage = "Printer dipilih: ${device.name}. Tekan Cetak Tes untuk memastikan koneksi."
                                        }
                                        .testTag("printer_device_${device.address.replace(":", "_")}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (isSelected) R.drawable.ic_print else R.drawable.ic_bluetooth
                                            ),
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = device.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = device.address,
                                                style = MonoLabelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = "Printer terpilih",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Printer baru belum muncul? Pasangkan dulu di Pengaturan Bluetooth HP (PIN umum VSC: 0000 atau 1234).",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            TextButton(
                                onClick = { BluetoothPrinterManager.openBluetoothSettings(context) },
                                modifier = Modifier.testTag("printer_open_bt_settings_link")
                            ) {
                                Text("Buka Pengaturan Bluetooth")
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = IosPillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("printer_done_button")
            ) {
                Text("Selesai", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PrinterNoticeCard(
    title: String,
    body: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    actionTestTag: String? = null
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ApotekStatusColors.WarningBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = ApotekStatusColors.Warning,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = ApotekStatusColors.Warning
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (actionLabel != null && onAction != null) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onAction,
                        shape = IosPillShape,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .then(if (actionTestTag != null) Modifier.testTag(actionTestTag) else Modifier)
                    ) {
                        Text(actionLabel, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
