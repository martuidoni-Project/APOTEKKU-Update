package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.AppThemeMode
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.data.remote.StockMovement
import com.example.data.repository.MovementCleanupMode
import com.example.ui.BatchExpiryItem
import com.example.ui.CategoryStockStat
import com.example.ui.components.CategoryStockChart
import com.example.ui.components.InvoiceArchiveAndPriceSheet
import com.example.ui.components.IosPopupCardShape
import com.example.ui.components.ReportExportSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelSmall
import com.example.util.Formatters
import com.example.util.PbfPriceComparisonRow

private val MovementCardShape = RoundedCornerShape(18.dp)

private enum class MovementFilter(val label: String) {
    ALL("Semua Mutasi"),
    IN("Stok Masuk (+)"),
    OUT("Barang Keluar (-)")
}

@Composable
fun WarehouseLogScreen(
    categoryStats: List<CategoryStockStat>,
    movements: List<StockMovement>,
    autoNotifyEnabled: Boolean,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    warehouseName: String?,
    memberCount: Int,
    isCleaningMovements: Boolean = false,
    onToggleAutoNotify: (Boolean) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onTriggerAlertCheck: () -> Unit,
    onOpenShareAndSync: () -> Unit,
    onCleanupOldMovements: (MovementCleanupMode) -> Unit = {},
    medicines: List<Medicine> = emptyList(),
    batchExpiryItems: List<BatchExpiryItem> = emptyList(),
    invoiceArchives: List<InvoiceArchiveRecord> = emptyList(),
    priceComparisons: List<PbfPriceComparisonRow> = emptyList(),
    hasMoreMovements: Boolean = false,
    isLoadingMoreMovements: Boolean = false,
    onLoadMoreMovements: () -> Unit = {},
    hasMoreInvoices: Boolean = false,
    isLoadingMoreInvoices: Boolean = false,
    onLoadMoreInvoices: () -> Unit = {},
    onToggleInvoicePaid: ((InvoiceArchiveRecord) -> Unit)? = null,
    onShowMessage: (String) -> Unit = {}
) {
    var filter by remember { mutableStateOf(MovementFilter.ALL) }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showArchiveSheet by remember { mutableStateOf(false) }

    val filteredMovements by remember(movements, filter) {
        derivedStateOf {
            when (filter) {
                MovementFilter.ALL -> movements
                MovementFilter.IN -> movements.filter { it.delta > 0 }
                MovementFilter.OUT -> movements.filter { it.delta < 0 }
            }
        }
    }

    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        item(key = "report_archive_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, MovementCardShape)
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        MovementCardShape
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Laporan & Arsip Faktur",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Apotek Firdaus Farma • PDF/CSV, arsip faktur & harga PBF",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showExportSheet = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_open_export_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_receipt),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Ekspor PDF/CSV",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { showArchiveSheet = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_open_invoice_archive_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap_vert),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Arsip (${invoiceArchives.size}) & Harga",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "category_stock_chart") {
            CategoryStockChart(stats = categoryStats)
        }

        item(key = "warehouse_preferences_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, MovementCardShape)
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        MovementCardShape
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = warehouseName ?: "Gudang Realtime",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$memberCount perangkat tersinkronisasi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = onOpenShareAndSync,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("log_share_sync_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan", maxLines = 1)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Notifikasi Stok Menipis",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Peringatan otomatis stok & kadaluarsa",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = autoNotifyEnabled,
                        onCheckedChange = onToggleAutoNotify,
                        modifier = Modifier.testTag("auto_notify_switch")
                    )
                }

                OutlinedButton(
                    onClick = onTriggerAlertCheck,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("trigger_alert_check_button")
                ) {
                    Text("Periksa Stok & ED Sekarang")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tampilan Tema Aplikasi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            val selected = themeMode == mode
                            val chipShape = RoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(chipShape)
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        }
                                    )
                                    .border(
                                        width = if (selected) 1.dp else 0.75.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                        },
                                        shape = chipShape
                                    )
                                    .clickable { onSelectThemeMode(mode) }
                                    .padding(horizontal = 6.dp)
                                    .testTag("theme_chip_${mode.storageKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Riwayat Mutasi (${filteredMovements.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Dibatasi maks. 150 terbaru dari server",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = { showCleanupDialog = true },
                        enabled = !isCleaningMovements && movements.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("cleanup_old_movements_button")
                    ) {
                        if (isCleaningMovements) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(16.dp)
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete_sweep),
                                contentDescription = null,
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(16.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Bersihkan", style = MaterialTheme.typography.labelMedium)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        items = MovementFilter.entries,
                        key = { it.name },
                        contentType = { "movement_filter_chip" }
                    ) { itemFilter ->
                        FilterChip(
                            selected = filter == itemFilter,
                            onClick = { filter = itemFilter },
                            label = { Text(itemFilter.label) }
                        )
                    }
                }
            }
        }

        if (filteredMovements.isEmpty()) {
            item {
                Text(
                    text = "Belum ada riwayat mutasi pada filter ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(
                items = filteredMovements,
                key = { it.id },
                contentType = { "movement_card" }
            ) { mv ->
                val formattedTime = remember(mv.timestampMillis) {
                    Formatters.formatDateTime(mv.timestampMillis)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, MovementCardShape)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            MovementCardShape
                        )
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mv.medicineName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${mv.reason} • ${mv.actorName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Batch ${mv.batchNumber} • $formattedTime",
                            style = MonoLabelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (mv.delta > 0) "+${mv.delta}" else mv.delta.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (mv.delta > 0) ApotekStatusColors.Safe else ApotekStatusColors.Danger
                    )
                }
            }
        }

        if (hasMoreMovements) {
            item(key = "load_more_movements", contentType = "load_more_button") {
                OutlinedButton(
                    onClick = onLoadMoreMovements,
                    enabled = !isLoadingMoreMovements,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("load_more_movements_button")
                ) {
                    if (isLoadingMoreMovements) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Memuat mutasi lama...")
                    } else {
                        Text(
                            text = "Muat Mutasi Lebih Lama",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
        }
        ScrollToTopButton(
            listState = listState,
            showAfterItemIndex = 3,
            testTag = "log_scroll_to_top_button",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        )
    }

    if (showCleanupDialog) {
        Dialog(
            onDismissRequest = { showCleanupDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .border(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        IosPopupCardShape
                    ),
                shape = IosPopupCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 0.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Bersihkan Riwayat Mutasi Lama",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Hapus catatan riwayat lama di Firebase agar tetap hemat kuota dan ringan. Jumlah stok obat saat ini tidak berubah.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .clickable {
                                showCleanupDialog = false
                                onCleanupOldMovements(MovementCleanupMode.OLDER_THAN_30_DAYS)
                            }
                            .testTag("cleanup_older_30_days_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Hapus Riwayat > 30 Hari",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .clickable {
                                showCleanupDialog = false
                                onCleanupOldMovements(MovementCleanupMode.KEEP_LATEST_50)
                            }
                            .testTag("cleanup_keep_50_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Sisakan 50 Riwayat Terbaru",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp)
                            .clickable { showCleanupDialog = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Batal",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showExportSheet) {
        ReportExportSheet(
            medicines = medicines,
            batchItems = batchExpiryItems,
            movements = movements,
            warehouseName = warehouseName.orEmpty(),
            onShowMessage = onShowMessage,
            onDismiss = { showExportSheet = false }
        )
    }

    if (showArchiveSheet) {
        InvoiceArchiveAndPriceSheet(
            invoices = invoiceArchives,
            priceComparisons = priceComparisons,
            initialShowPriceCompare = false,
            hasMoreInvoices = hasMoreInvoices,
            isLoadingMoreInvoices = isLoadingMoreInvoices,
            onLoadMoreInvoices = onLoadMoreInvoices,
            onToggleInvoicePaid = onToggleInvoicePaid,
            onDismiss = { showArchiveSheet = false }
        )
    }
}
