package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ai.InvoiceAnalyzer
import com.example.data.remote.Medicine
import com.example.ui.InvoiceIntakeMetadata
import com.example.ui.ReviewInvoiceLine
import com.example.ui.theme.ApotekStatusColors
import com.example.util.Formatters

internal data class PendingInvoiceIntakeConfirmation(
    val invoiceNumber: String,
    val supplierName: String,
    val resolvedLines: List<ReviewInvoiceLine>,
    val metadata: InvoiceIntakeMetadata,
    val priceBasisLabel: String,
    val hasMathDiscrepancy: Boolean,
    val mathDiscrepancySummary: String?
)

@Composable
internal fun InvoiceConfirmTwoStepDialog(
    payload: PendingInvoiceIntakeConfirmation,
    catalogById: Map<String, Medicine>,
    onConfirmFinal: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var step1Checked by remember(payload) { mutableStateOf(false) }

    val selectedLines = remember(payload) {
        payload.resolvedLines.filter { it.included && it.quantity > 0 && it.invoiceItemName.isNotBlank() }
    }
    val matchedExistingCount = remember(selectedLines, catalogById) {
        selectedLines.count { !it.forceCreateNew && it.matchedMedicineId != null && catalogById.containsKey(it.matchedMedicineId) }
    }
    val createNewCount = selectedLines.size - matchedExistingCount
    val totalUnits = remember(selectedLines) {
        selectedLines.sumOf { it.quantity.coerceAtLeast(0) }
    }
    val totalValue = remember(selectedLines) {
        selectedLines.sumOf { it.buyPricePerUnit.coerceAtLeast(0L) * it.quantity.coerceAtLeast(0).toLong() }
    }
    val warnings = remember(payload, selectedLines) {
        buildList {
            if (payload.hasMathDiscrepancy) {
                add(payload.mathDiscrepancySummary ?: "Total hitung item berbeda dari total faktur.")
            }
            if (payload.invoiceNumber.trim().isBlank()) {
                add("Nomor faktur masih kosong.")
            }
            if (payload.supplierName.trim().isBlank()) {
                add("Nama supplier / PBF masih kosong.")
            }
            val missingExpiryCount = selectedLines.count { it.expiryDateIso.isNullOrBlank() }
            if (missingExpiryCount > 0) {
                add("$missingExpiryCount item belum memiliki tanggal kadaluarsa.")
            }
            val zeroPriceCount = selectedLines.count { it.buyPricePerUnit <= 0L }
            if (zeroPriceCount > 0) {
                add("$zeroPriceCount item memiliki harga beli Rp 0.")
            }
        }
    }

    val checkBgColor by animateColorAsState(
        targetValue = if (step1Checked) colorScheme.primaryContainer.copy(alpha = 0.65f) else colorScheme.surfaceContainerLow,
        animationSpec = spring(),
        label = "step1_bg"
    )
    val checkBorderColor by animateColorAsState(
        targetValue = if (step1Checked) colorScheme.primary.copy(alpha = 0.7f) else colorScheme.outlineVariant.copy(alpha = 0.6f),
        animationSpec = spring(),
        label = "step1_border"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 20.dp)
                .border(
                    width = 0.75.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.6f),
                    shape = IosPopupCardShape
                )
                .testTag("invoice_two_step_confirm_dialog"),
            shape = IosPopupCardShape,
            color = colorScheme.surfaceContainerLowest,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Surface(
                            shape = IosPillShape,
                            color = colorScheme.secondaryContainer,
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Text(
                                text = "Verifikasi 2 Langkah",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = "Konfirmasi Tambah Stok Gudang",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Periksa kembali ringkasan faktur berikut sebelum stok gudang diperbarui otomatis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f)
                )

                // Scrollable Summary & Item Preview
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Invoice metadata summary card
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 0.75.dp,
                                color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp)
                            ),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SummaryInfoRow(
                                label = "No. Faktur",
                                value = payload.invoiceNumber.trim().ifBlank { "Belum diisi" }
                            )
                            SummaryInfoRow(
                                label = "Supplier / PBF",
                                value = payload.supplierName.trim().ifBlank { "Belum diisi" }
                            )
                            val invDateDisplay = InvoiceAnalyzer.formatIsoToDisplayInput(payload.metadata.invoiceDateIso)
                            val dueDateDisplay = InvoiceAnalyzer.formatIsoToDisplayInput(payload.metadata.dueDateIso)
                            if (invDateDisplay.isNotBlank() || dueDateDisplay.isNotBlank()) {
                                val datePair = buildString {
                                    if (invDateDisplay.isNotBlank()) append(invDateDisplay)
                                    if (dueDateDisplay.isNotBlank()) {
                                        if (isNotEmpty()) append(" • JT ") else append("JT ")
                                        append(dueDateDisplay)
                                    }
                                }
                                SummaryInfoRow(label = "Tanggal Faktur", value = datePair)
                            }
                            SummaryInfoRow(label = "Dasar Harga", value = payload.priceBasisLabel)

                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )

                            SummaryInfoRow(
                                label = "Jenis Obat",
                                value = "${selectedLines.size} item ($matchedExistingCount lama, $createNewCount baru)"
                            )
                            SummaryInfoRow(
                                label = "Total Unit Masuk",
                                value = "+$totalUnits unit",
                                emphasize = true
                            )
                            SummaryInfoRow(
                                label = "Estimasi Total",
                                value = Formatters.formatRupiah(totalValue),
                                emphasize = true
                            )
                        }
                    }

                    // Dynamic warning banner when potential input risks exist
                    if (warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ApotekStatusColors.WarningBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 0.75.dp,
                                    color = ApotekStatusColors.Warning.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .testTag("invoice_confirm_warning_banner"),
                            tonalElevation = 0.dp,
                            shadowElevation = 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = "Peringatan verifikasi",
                                    tint = ApotekStatusColors.Warning,
                                    modifier = Modifier
                                        .padding(top = 1.dp)
                                        .size(16.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Perlu dicek ulang:",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ApotekStatusColors.Warning
                                    )
                                    warnings.forEach { warnText ->
                                        Text(
                                            text = "• $warnText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ApotekStatusColors.Warning
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Preview list of selected items
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = "Daftar barang yang akan masuk (${selectedLines.size}):",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurfaceVariant
                        )
                        selectedLines.forEach { line ->
                            val isExisting = !line.forceCreateNew &&
                                line.matchedMedicineId != null &&
                                catalogById.containsKey(line.matchedMedicineId)
                            val targetName = if (isExisting) {
                                catalogById[line.matchedMedicineId]?.name ?: line.invoiceItemName
                            } else {
                                line.invoiceItemName
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.surfaceContainerLow.copy(alpha = 0.7f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = targetName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subMeta = buildString {
                                        append(if (isExisting) "Tambah stok" else "Obat baru")
                                        if (line.batchNumber.isNotBlank()) append(" • Batch ${line.batchNumber}")
                                        line.expiryDateIso?.takeIf { it.isNotBlank() }?.let { expIso ->
                                            append(" • ED ${InvoiceAnalyzer.formatIsoToDisplayInput(expIso)}")
                                        }
                                    }
                                    Text(
                                        text = subMeta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "+${line.quantity} ${line.unit.ifBlank { "Box" }}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.55f)
                )

                // Step 1 verification checkbox + Step 2 final confirmation buttons
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(checkBgColor)
                            .border(
                                width = 1.dp,
                                color = checkBorderColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable(
                                role = Role.Checkbox,
                                onClick = { step1Checked = !step1Checked }
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("invoice_confirm_step1_checkbox"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Checkbox(
                            checked = step1Checked,
                            onCheckedChange = null
                        )
                        Text(
                            text = "Langkah 1: Saya sudah memastikan nama obat, jumlah unit, harga, dan tanggal kadaluarsa sesuai faktur fisik.",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (step1Checked) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (step1Checked) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("invoice_confirm_cancel_button")
                        ) {
                            Text("Periksa Lagi", maxLines = 1)
                        }
                        Button(
                            onClick = onConfirmFinal,
                            enabled = step1Checked && selectedLines.isNotEmpty(),
                            shape = IosPillShape,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("invoice_confirm_step2_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Simpan ke Gudang",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!step1Checked) {
                        Text(
                            text = "Langkah 2: Centang kotak verifikasi di atas untuk mengaktifkan tombol simpan.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryInfoRow(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = if (emphasize) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.SemiBold,
            color = if (emphasize) colorScheme.primary else colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
