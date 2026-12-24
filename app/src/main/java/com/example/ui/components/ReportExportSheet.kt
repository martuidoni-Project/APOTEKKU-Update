package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.Medicine
import com.example.data.remote.StockMovement
import com.example.ui.BatchExpiryItem
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.util.ExportFileFormat
import com.example.util.PHARMACY_BRAND_NAME
import com.example.util.ReportExportHelper
import com.example.util.WarehouseReportType
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportExportSheet(
    medicines: List<Medicine>,
    batchItems: List<BatchExpiryItem>,
    movements: List<StockMovement>,
    warehouseName: String,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedType by remember { mutableStateOf(WarehouseReportType.STOCK_CATALOG) }
    var selectedFormat by remember { mutableStateOf(ExportFileFormat.PDF) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { targetUri ->
        val src = pendingSaveFile
        pendingSaveFile = null
        if (targetUri != null && src != null) {
            val saved = ReportExportHelper.copyFileToUri(context, src, targetUri)
            onShowMessage(
                if (saved) "Laporan berhasil disimpan ke perangkat (${src.name})"
                else "Gagal menyimpan file laporan ke lokasi tujuan"
            )
        }
    }

    fun generateCurrentReport(): File {
        return ReportExportHelper.exportReportFile(
            context = context,
            reportType = selectedType,
            format = selectedFormat,
            warehouseName = warehouseName.ifBlank { PHARMACY_BRAND_NAME },
            medicines = medicines,
            batchItems = batchItems,
            movements = movements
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("report_export_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = "Ekspor Laporan Gudang",
                subtitle = "$PHARMACY_BRAND_NAME • Format PDF A4 & Excel CSV",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_receipt),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            )

            IosGroupedSection(header = "1. Pilih Jenis Laporan") {
                WarehouseReportType.entries.forEach { reportType ->
                    val selected = selectedType == reportType
                    val rowCountText = when (reportType) {
                        WarehouseReportType.STOCK_CATALOG -> "${medicines.size} SKU obat"
                        WarehouseReportType.EXPIRY_MONITOR -> "${batchItems.size} batch aktif"
                        WarehouseReportType.STOCK_MOVEMENTS -> "${movements.size} riwayat mutasi"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedType = reportType }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("export_type_${reportType.name.lowercase()}"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = reportType.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$rowCountText • ${reportType.subtitle}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Terpilih",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            IosGroupedSection(header = "2. Pilih Format File") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportFileFormat.entries.forEach { format ->
                        FilterChip(
                            selected = selectedFormat == format,
                            onClick = { selectedFormat = format },
                            label = { Text(format.label) },
                            modifier = Modifier.testTag("export_format_${format.extension}")
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ApotekStatusColors.SafeBg
                ) {
                    Text(
                        text = "Tanpa izin penyimpanan berlebih — file dikirim langsung lewat Share WhatsApp/Email atau Simpan ke folder pilihan Anda.",
                        style = MonoLabelSmall,
                        color = ApotekStatusColors.Safe,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            Button(
                onClick = {
                    try {
                        val file = generateCurrentReport()
                        val intent = ReportExportHelper.createShareFileIntent(
                            context = context,
                            file = file,
                            mimeType = selectedFormat.mimeType,
                            chooserTitle = "Bagikan ${selectedType.title}"
                        )
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        onShowMessage("Gagal mengekspor laporan: ${e.localizedMessage}")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("export_share_button"),
                shape = IosPillShape
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Bagikan Laporan ${selectedFormat.extension.uppercase()}", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = {
                    try {
                        val file = generateCurrentReport()
                        pendingSaveFile = file
                        saveDocumentLauncher.launch(file.name)
                    } catch (e: Exception) {
                        onShowMessage("Gagal menyiapkan file: ${e.localizedMessage}")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("export_save_device_button"),
                shape = IosPillShape
            ) {
                Text("Simpan ke Folder Perangkat (${selectedFormat.extension.uppercase()})")
            }

            Spacer(Modifier.height(2.dp))
        }
    }
}
