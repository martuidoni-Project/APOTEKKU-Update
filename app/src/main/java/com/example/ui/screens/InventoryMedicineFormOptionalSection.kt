package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * Collapsible optional fields section extracted from [MedicineFormDialog] to keep
 * the primary form file smaller and easier to maintain.
 */
@Composable
internal fun MedicineFormOptionalDetailsSection(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    barcode: String,
    onBarcodeChange: (String) -> Unit,
    onOpenBarcodeScanner: () -> Unit,
    genericName: String,
    onGenericNameChange: (String) -> Unit,
    rackLocation: String,
    onRackLocationChange: (String) -> Unit,
    rackOptions: List<String>,
    minStock: String,
    onMinStockChange: (String) -> Unit,
    focusManager: FocusManager
) {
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
                    .clickable(onClick = onToggleExpanded)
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
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Tutup detail tambahan" else "Buka detail tambahan",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = expanded,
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
                            onValueChange = onBarcodeChange,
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
                                            onBarcodeChange(MedicineFormHelper.generateInternalBarcode())
                                        }
                                    ) {
                                        Text("Auto")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onOpenBarcodeScanner) {
                            Icon(
                                painter = painterResource(R.drawable.ic_qr_scanner),
                                contentDescription = "Scan barcode"
                            )
                        }
                    }

                    OutlinedTextField(
                        value = genericName,
                        onValueChange = onGenericNameChange,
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
                        onValueChange = onRackLocationChange,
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
                                onClick = { onRackLocationChange(rackPreset) },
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
                        onValueChange = { onMinStockChange(it.filter { c -> c.isDigit() }) },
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
                                onClick = { onMinStockChange(preset.toString()) },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MedicineExpiryDatePickerDialog(
    expYear: String,
    expMonth: String,
    expDay: String,
    onDatePicked: (year: Int, month: Int, day: Int) -> Unit,
    onDismiss: () -> Unit
) {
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
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = datePickerState.selectedDateMillis
                    if (selected != null) {
                        val (y, m, d) = MedicineFormHelper.utcPickerMillisToYmd(selected)
                        onDatePicked(y, m, d)
                    }
                    onDismiss()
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
