package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.Medicine
import com.example.data.remote.StockOpnameEntry
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.MedicineMatcher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockOpnameSheet(
    medicines: List<Medicine>,
    isSaving: Boolean = false,
    onCommitOpname: (entries: List<StockOpnameEntry>, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val rackOptions = remember(medicines) {
        val racks = medicines.mapNotNull { it.rackLocation.trim().takeIf { r -> r.isNotBlank() } }
            .distinct()
            .sorted()
        listOf("Semua Rak") + racks
    }
    var selectedRack by remember { mutableStateOf("Semua Rak") }
    var searchQuery by remember { mutableStateOf("") }
    var onlyChanged by remember { mutableStateOf(false) }
    var opnameNote by remember { mutableStateOf("Stock Opname Rak Rutin") }

    val physicalCountMap = remember { mutableStateMapOf<String, Int>() }

    val changedEntries by remember(medicines, physicalCountMap.toMap()) {
        derivedStateOf {
            medicines.mapNotNull { med ->
                val physical = physicalCountMap[med.id] ?: return@mapNotNull null
                if (physical != med.stock) {
                    StockOpnameEntry(medicineId = med.id, physicalStock = physical.coerceAtLeast(0))
                } else {
                    null
                }
            }
        }
    }

    val filteredMedicines by remember(medicines, selectedRack, searchQuery, onlyChanged, physicalCountMap.toMap()) {
        derivedStateOf {
            val prepared = MedicineMatcher.prepareSearchQuery(searchQuery)
            medicines
                .filter { med ->
                    val matchRack = selectedRack == "Semua Rak" ||
                        med.rackLocation.trim().equals(selectedRack, ignoreCase = true)
                    val matchQuery = prepared.isEmpty || MedicineMatcher.matchesPreparedQuery(
                        "${med.name} ${med.genericName} ${med.rackLocation} ${med.batchNumber} ${med.barcode}",
                        prepared
                    )
                    val physical = physicalCountMap[med.id] ?: med.stock
                    val matchChanged = !onlyChanged || physical != med.stock
                    matchRack && matchQuery && matchChanged
                }
                .sortedWith(compareBy<Medicine>({ it.rackLocation.lowercase() }, { it.name.lowercase() }))
        }
    }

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
                .testTag("stock_opname_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IosSheetHeader(
                title = "Mode Stock Opname Rak",
                subtitle = "Hitung stok fisik per rak & sinkronkan selisih otomatis ke log mutasi",
                onDismiss = { if (!isSaving) onDismiss() },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_inventory),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rackOptions, key = { it }) { rack ->
                    FilterChip(
                        selected = selectedRack == rack,
                        onClick = { selectedRack = rack },
                        label = { Text(rack) },
                        modifier = Modifier.testTag("opname_rack_chip_${rack.lowercase().replace(" ", "_")}")
                    )
                }
            }

            IosSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Cari obat, batch, atau rak...",
                modifier = Modifier.testTag("opname_search_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = onlyChanged,
                    onClick = { onlyChanged = !onlyChanged },
                    label = { Text("Hanya yang selisih (${changedEntries.size})") },
                    modifier = Modifier.testTag("opname_only_changed_chip")
                )
                if (changedEntries.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { physicalCountMap.clear() },
                        enabled = !isSaving,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Reset")
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filteredMedicines.isEmpty()) {
                    item(key = "opname_empty") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Text(
                                text = "Tidak ada obat pada rak atau filter ini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(filteredMedicines, key = { it.id }) { med ->
                        val physicalVal = physicalCountMap[med.id] ?: med.stock
                        val diff = physicalVal - med.stock
                        StockOpnameItemRow(
                            medicine = med,
                            physicalStock = physicalVal,
                            diff = diff,
                            enabled = !isSaving,
                            onPhysicalStockChange = { nextQty ->
                                val clamped = nextQty.coerceIn(0, 10_000_000)
                                if (clamped == med.stock) {
                                    physicalCountMap.remove(med.id)
                                } else {
                                    physicalCountMap[med.id] = clamped
                                }
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

            OutlinedTextField(
                value = opnameNote,
                onValueChange = { opnameNote = it.take(100) },
                label = { Text("Catatan Stock Opname") },
                singleLine = true,
                enabled = !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("opname_note_input")
            )

            Button(
                onClick = { onCommitOpname(changedEntries, opnameNote) },
                enabled = !isSaving && changedEntries.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("opname_commit_button"),
                shape = IosPillShape
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Menyimpan Opname...")
                } else {
                    Text(
                        text = if (changedEntries.isEmpty()) {
                            "Ubah Stok Fisik Untuk Menyimpan"
                        } else {
                            "Simpan Penyesuaian (${changedEntries.size} Item)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun StockOpnameItemRow(
    medicine: Medicine,
    physicalStock: Int,
    diff: Int,
    enabled: Boolean,
    onPhysicalStockChange: (Int) -> Unit
) {
    val diffBadgeColor = when {
        diff > 0 -> ApotekStatusColors.SafeBg to ApotekStatusColors.Safe
        diff < 0 -> ApotekStatusColors.DangerBg to ApotekStatusColors.Danger
        else -> MaterialTheme.colorScheme.surfaceContainerLow to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val diffLabel = when {
        diff > 0 -> "+$diff Lebih"
        diff < 0 -> "$diff Kurang"
        else -> "Sesuai"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = if (diff != 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = medicine.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${medicine.rackLocation.ifBlank { "-" }} • Batch ${medicine.batchNumber}",
                    style = MonoLabelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(shape = IosPillShape, color = diffBadgeColor.first) {
                Text(
                    text = diffLabel,
                    style = MonoLabelSmall,
                    fontWeight = FontWeight.Bold,
                    color = diffBadgeColor.second,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sistem: ${medicine.stock} ${medicine.unit}",
                style = MonoLabelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { onPhysicalStockChange((physicalStock - 1).coerceAtLeast(0)) },
                    enabled = enabled && physicalStock > 0
                ) {
                    Text(
                        text = "-",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedTextField(
                    value = physicalStock.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter { it.isDigit() }.toIntOrNull() ?: 0
                        onPhysicalStockChange(parsed)
                    },
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MonoLabelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .width(78.dp)
                        .testTag("opname_qty_input_${medicine.id}")
                )
                IconButton(
                    onClick = { onPhysicalStockChange(physicalStock + 1) },
                    enabled = enabled
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Tambah stok fisik",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
