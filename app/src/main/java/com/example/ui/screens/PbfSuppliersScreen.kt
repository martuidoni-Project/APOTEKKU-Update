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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.ui.MedicinePbfGroup
import com.example.ui.PbfFilterOption
import com.example.ui.PbfSourceBreakdown
import com.example.ui.components.ExpiryStatusPill
import com.example.ui.components.InvoiceArchiveAndPriceSheet
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosSearchBar
import com.example.ui.components.IosSheetDragHandle
import com.example.ui.components.IosSheetHeader
import com.example.ui.components.IosSheetShape
import com.example.ui.components.MetricHighlightCard
import com.example.ui.components.PurchaseOrderSheet
import com.example.ui.components.ScrollToTopButton
import com.example.ui.components.StockStatusPill
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import com.example.util.PbfPriceComparisonRow
import kotlinx.coroutines.delay

private val PbfCardShape = RoundedCornerShape(18.dp)
private val PbfRowShape = RoundedCornerShape(14.dp)
private val PbfBadgeShape = RoundedCornerShape(999.dp)

private sealed interface PbfFilterMode {
    data object All : PbfFilterMode
    data object MultiPbfOnly : PbfFilterMode
    data class SpecificSupplier(val supplierName: String) : PbfFilterMode
}

internal fun filterPbfGroupsForDisplay(
    pbfGroups: List<MedicinePbfGroup>,
    selectedSupplierName: String?,
    multiPbfOnly: Boolean,
    searchQuery: String
): List<MedicinePbfGroup> {
    val preparedQuery = MedicineMatcher.prepareSearchQuery(searchQuery)
    val targetSupplierKey = selectedSupplierName
        ?.let { MedicineMatcher.normalizeSupplierKey(it).ifBlank { it.trim().lowercase() } }
        ?.takeIf { it.isNotBlank() }

    return pbfGroups.mapNotNull { group ->
        if (multiPbfOnly && group.pbfCount <= 1) return@mapNotNull null

        val visibleSources = if (targetSupplierKey != null) {
            group.pbfSources.filter { src ->
                val srcKey = MedicineMatcher.normalizeSupplierKey(src.supplierName)
                    .ifBlank { src.supplierName.trim().lowercase() }
                srcKey == targetSupplierKey
            }
        } else {
            group.pbfSources
        }

        if (visibleSources.isEmpty()) return@mapNotNull null

        val matchesQuery = if (preparedQuery.isEmpty) {
            true
        } else if (targetSupplierKey == null) {
            MedicineMatcher.matchesPreparedQuery(group.searchKey, preparedQuery)
        } else {
            val scopedSearchText = buildString {
                append(group.medicineName)
                append(' ')
                append(group.genericName)
                append(' ')
                append(group.category)
                for (src in visibleSources) {
                    append(' ')
                    if (src.searchText.isNotEmpty()) {
                        append(src.searchText)
                    } else {
                        append(src.supplierName)
                        append(' ')
                        append(src.manufacturer)
                        append(' ')
                        append(src.batchesSummary)
                        append(' ')
                        append(src.rackLocation)
                    }
                }
            }
            MedicineMatcher.matchesPreparedQuery(scopedSearchText, preparedQuery)
        }
        if (!matchesQuery) return@mapNotNull null

        if (targetSupplierKey != null) {
            group.copy(
                pbfSources = visibleSources,
                totalStock = visibleSources.sumOf { it.totalStock }
            )
        } else {
            group
        }
    }
}

/**
 * Tab khusus untuk melihat rincian sumber PBF (distributor) dari setiap obat
 * beserta stok, harga beli, dan batch masing-masing PBF tanpa membuat halaman
 * Stok Gudang menjadi penuh.
 */
@Composable
fun PbfSuppliersScreen(
    pbfGroups: List<MedicinePbfGroup>,
    pbfOptions: List<PbfFilterOption>,
    distinctPbfCount: Int,
    multiPbfMedicineCount: Int,
    medicines: List<Medicine> = emptyList(),
    invoiceArchives: List<InvoiceArchiveRecord> = emptyList(),
    priceComparisons: List<PbfPriceComparisonRow> = emptyList(),
    warehouseName: String = "",
    onShowMessage: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var debouncedSearchQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedSearchQuery = ""
        } else {
            delay(120)
            debouncedSearchQuery = searchQuery
        }
    }
    var filterMode by remember { mutableStateOf<PbfFilterMode>(PbfFilterMode.All) }
    var selectedGroupKey by remember { mutableStateOf<String?>(null) }
    var showPurchaseOrderSheet by remember { mutableStateOf(false) }
    var showArchivePriceSheet by remember { mutableStateOf(false) }

    val selectedSupplierName = (filterMode as? PbfFilterMode.SpecificSupplier)?.supplierName

    val filteredGroups by remember(pbfGroups, debouncedSearchQuery, filterMode) {
        derivedStateOf {
            filterPbfGroupsForDisplay(
                pbfGroups = pbfGroups,
                selectedSupplierName = selectedSupplierName,
                multiPbfOnly = filterMode == PbfFilterMode.MultiPbfOnly,
                searchQuery = debouncedSearchQuery
            )
        }
    }

    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("pbf_suppliers_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        item(key = "pbf_info_banner", contentType = "pbf_info_banner") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pbf_info_banner"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pbf_sources),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (selectedSupplierName != null) {
                                "Filter PBF: $selectedSupplierName"
                            } else {
                                "Rincian Stok per PBF"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedSupplierName != null) {
                                "Menampilkan stok & batch khusus dari PBF ini."
                            } else {
                                "Ketuk obat untuk rincian batch, pabrik, dan harga beli."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "pbf_metrics", contentType = "pbf_metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricHighlightCard(
                    title = "Total PBF Aktif",
                    value = "$distinctPbfCount PBF",
                    subtitle = "${pbfGroups.size} jenis obat tercatat",
                    icon = ImageVector.vectorResource(R.drawable.ic_pbf_sources),
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricHighlightCard(
                    title = "Obat Multi-PBF",
                    value = "$multiPbfMedicineCount Item",
                    subtitle = "Dipasok 2+ PBF berbeda",
                    icon = ImageVector.vectorResource(R.drawable.ic_medication),
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "pbf_quick_actions", contentType = "pbf_quick_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { showPurchaseOrderSheet = true },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pbf_open_po_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_receipt),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Buat SP PBF",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    onClick = { showArchivePriceSheet = true },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pbf_open_archive_price_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap_vert),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Banding Harga",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item(key = "pbf_search", contentType = "pbf_search") {
            IosSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Cari nama obat, PBF, pabrik, batch...",
                modifier = Modifier.testTag("pbf_search_input")
            )
        }

        item(key = "pbf_filters", contentType = "pbf_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "filter_all") {
                    FilterChip(
                        selected = filterMode == PbfFilterMode.All,
                        onClick = { filterMode = PbfFilterMode.All },
                        label = { Text("Semua (${pbfGroups.size})") },
                        modifier = Modifier.testTag("pbf_filter_all")
                    )
                }
                item(key = "filter_multi") {
                    FilterChip(
                        selected = filterMode == PbfFilterMode.MultiPbfOnly,
                        onClick = { filterMode = PbfFilterMode.MultiPbfOnly },
                        label = { Text("Multi-PBF ($multiPbfMedicineCount)") },
                        modifier = Modifier.testTag("pbf_filter_multi")
                    )
                }
                items(
                    items = pbfOptions,
                    key = { "sup_${it.supplierName.lowercase()}" }
                ) { option ->
                    val optionKey = MedicineMatcher.normalizeSupplierKey(option.supplierName)
                    val selectedKey = selectedSupplierName?.let { MedicineMatcher.normalizeSupplierKey(it) }
                    val isSelected = selectedKey != null && optionKey == selectedKey
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            filterMode = if (isSelected) {
                                PbfFilterMode.All
                            } else {
                                PbfFilterMode.SpecificSupplier(option.supplierName)
                            }
                        },
                        label = { Text("${option.supplierName} (${option.medicineCount})") },
                        modifier = Modifier.testTag("pbf_filter_chip_$optionKey")
                    )
                }
            }
        }

        if (filteredGroups.isEmpty()) {
            item(key = "pbf_empty", contentType = "pbf_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = if (pbfGroups.isEmpty()) {
                                "Belum ada data obat"
                            } else {
                                "Data PBF tidak ditemukan"
                            },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (filterMode == PbfFilterMode.MultiPbfOnly && multiPbfMedicineCount == 0) {
                                "Saat ini belum ada obat dengan 2 atau lebih PBF berbeda. Saat faktur dari PBF baru masuk, otomatis tampil di sini."
                            } else {
                                "Ubah filter PBF atau kata kunci pencarian."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = filteredGroups,
                key = { it.key },
                contentType = { "pbf_medicine_card" }
            ) { group ->
                MedicinePbfCard(
                    group = group,
                    selectedSupplier = selectedSupplierName,
                    onClick = { selectedGroupKey = group.key }
                )
            }
        }
        }
        ScrollToTopButton(
            listState = listState,
            showAfterItemIndex = 3,
            testTag = "pbf_scroll_to_top_button",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        )
    }

    val activeFullGroup = selectedGroupKey?.let { key ->
        pbfGroups.firstOrNull { it.key == key }
            ?: filteredGroups.firstOrNull { it.key == key }
    }
    if (activeFullGroup != null) {
        PbfMedicineDetailSheet(
            group = activeFullGroup,
            selectedSupplierName = selectedSupplierName,
            medicines = medicines,
            onDismiss = { selectedGroupKey = null }
        )
    }

    if (showPurchaseOrderSheet) {
        PurchaseOrderSheet(
            allMedicines = medicines,
            preferredSupplier = selectedSupplierName,
            warehouseName = warehouseName,
            onShowMessage = onShowMessage,
            onDismiss = { showPurchaseOrderSheet = false }
        )
    }

    if (showArchivePriceSheet) {
        InvoiceArchiveAndPriceSheet(
            invoices = invoiceArchives,
            priceComparisons = priceComparisons,
            initialShowPriceCompare = true,
            onDismiss = { showArchivePriceSheet = false }
        )
    }
}

@Composable
private fun MedicinePbfCard(
    group: MedicinePbfGroup,
    selectedSupplier: String?,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isSinglePbfFiltered = selectedSupplier != null
    val isMultiPbf = !isSinglePbfFiltered && group.pbfCount > 1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(PbfCardShape)
            .background(colorScheme.surfaceContainerLowest, PbfCardShape)
            .border(
                width = 1.dp,
                color = if (isMultiPbf) {
                    colorScheme.primary.copy(alpha = 0.4f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.5f)
                },
                shape = PbfCardShape
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("pbf_card_${group.key}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = group.medicineName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMultiPbf) {
                        Surface(
                            shape = PbfBadgeShape,
                            color = colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "${group.pbfCount} PBF",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${group.genericName} • ${group.category}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isSinglePbfFiltered) {
                Surface(
                    shape = PbfBadgeShape,
                    color = if (group.totalStock > 0) ApotekStatusColors.SafeBg else ApotekStatusColors.DangerBg
                ) {
                    Text(
                        text = "${group.totalStock} ${group.unit}",
                        style = MonoLabelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (group.totalStock > 0) ApotekStatusColors.Safe else ApotekStatusColors.Danger,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            } else {
                StockStatusPill(
                    stock = group.totalStock,
                    minStock = group.minStock,
                    unit = group.unit
                )
            }
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            group.pbfSources.forEach { source ->
                PbfSourceRow(
                    source = source,
                    isHighlighted = isSinglePbfFiltered
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Ketuk untuk lihat rincian barang",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.primary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Lihat rincian barang",
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun PbfSourceRow(
    source: PbfSourceBreakdown,
    isHighlighted: Boolean
) {
    val colorScheme = MaterialTheme.colorScheme
    val bgColor = if (isHighlighted) {
        colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        colorScheme.surfaceContainerLow
    }
    val borderColor = if (isHighlighted) {
        colorScheme.primary.copy(alpha = 0.45f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.3f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor, PbfRowShape)
            .border(1.dp, borderColor, PbfRowShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_pbf_sources),
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = source.supplierName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = PbfBadgeShape,
                color = if (source.totalStock > 0) {
                    ApotekStatusColors.SafeBg
                } else {
                    ApotekStatusColors.DangerBg
                }
            ) {
                Text(
                    text = "${source.totalStock} ${source.unit}",
                    style = MonoLabelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (source.totalStock > 0) {
                        ApotekStatusColors.Safe
                    } else {
                        ApotekStatusColors.Danger
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val subInfo = buildString {
                if (source.manufacturer.isNotBlank()) {
                    append("Pabrik: ")
                    append(source.manufacturer)
                    append(" • ")
                }
                append("Harga Beli: ")
                append(source.formattedBuyPrice)
            }
            Text(
                text = subInfo,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (source.earliestExpiryStatus != ExpiryStatus.SAFE) {
                Spacer(Modifier.width(6.dp))
                ExpiryStatusPill(
                    status = source.earliestExpiryStatus,
                    daysRemaining = source.earliestDaysLeft
                )
            }
        }

        Text(
            text = source.batchesSummary,
            style = MonoLabelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class PbfDetailedBatchEntry(
    val batch: MedicineBatch,
    val medicineName: String,
    val manufacturer: String,
    val barcode: String,
    val rackLocation: String,
    val unit: String,
    val unitPrice: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PbfMedicineDetailSheet(
    group: MedicinePbfGroup,
    selectedSupplierName: String?,
    medicines: List<Medicine>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val selectedSupKey = remember(selectedSupplierName) {
        selectedSupplierName?.let { MedicineMatcher.normalizeSupplierKey(it).ifBlank { it.trim().lowercase() } }
    }

    val matchingMedicines = remember(group.key, medicines) {
        medicines.filter { med ->
            val cat = BatchFefoHelper.normalizeCategory(med.category, med.name)
            MedicineMatcher.canonicalGroupKey(med.name, cat) == group.key
        }
    }

    val batchesBySupplierKey = remember(matchingMedicines) {
        val map = LinkedHashMap<String, MutableList<PbfDetailedBatchEntry>>()
        for (med in matchingMedicines) {
            val activeBatches = BatchFefoHelper.normalizeBatches(med)
            for (batch in activeBatches) {
                val rawSup = batch.supplierName.trim()
                    .ifBlank { med.supplierName.trim() }
                    .ifBlank { "PBF Umum" }
                val supKey = MedicineMatcher.normalizeSupplierKey(rawSup).ifBlank { "pbf umum" }
                val price = if (batch.buyPrice > 0L) batch.buyPrice else med.buyPrice
                map.getOrPut(supKey) { mutableListOf() }.add(
                    PbfDetailedBatchEntry(
                        batch = batch,
                        medicineName = med.name,
                        manufacturer = med.manufacturer.trim(),
                        barcode = med.barcode.trim(),
                        rackLocation = med.rackLocation.trim(),
                        unit = med.unit.ifBlank { group.unit },
                        unitPrice = price
                    )
                )
            }
        }
        map.values.forEach { entries ->
            entries.sortBy { it.batch.expiryDateMillis }
        }
        map
    }

    val (primarySources, otherSources) = remember(group.pbfSources, selectedSupKey) {
        if (selectedSupKey == null) {
            group.pbfSources to emptyList()
        } else {
            val matching = group.pbfSources.filter {
                MedicineMatcher.normalizeSupplierKey(it.supplierName).ifBlank { it.supplierName.trim().lowercase() } == selectedSupKey
            }
            val others = group.pbfSources.filter {
                MedicineMatcher.normalizeSupplierKey(it.supplierName).ifBlank { it.supplierName.trim().lowercase() } != selectedSupKey
            }
            matching to others
        }
    }

    val displayedStock = if (selectedSupKey != null) {
        primarySources.sumOf { it.totalStock }
    } else {
        group.totalStock
    }

    val totalValuation = remember(primarySources, batchesBySupplierKey) {
        primarySources.sumOf { src ->
            val supKey = MedicineMatcher.normalizeSupplierKey(src.supplierName).ifBlank { src.supplierName.trim().lowercase() }
            val entries = batchesBySupplierKey[supKey].orEmpty()
            if (entries.isNotEmpty()) {
                entries.sumOf { it.batch.stock.toLong() * it.unitPrice.coerceAtLeast(0L) }
            } else {
                src.totalStock.toLong() * src.latestBuyPrice.coerceAtLeast(0L)
            }
        }
    }

    val uniqueManufacturers = remember(primarySources, matchingMedicines) {
        val set = LinkedHashSet<String>()
        primarySources.mapNotNull { it.manufacturer.takeIf { m -> m.isNotBlank() } }.forEach { m ->
            m.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { set.add(it) }
        }
        if (set.isEmpty()) {
            matchingMedicines.mapNotNull { it.manufacturer.trim().takeIf { m -> m.isNotBlank() } }.forEach { set.add(it) }
        }
        set.joinToString(", ").ifBlank { "Belum tercatat" }
    }

    val uniqueRacks = remember(primarySources, matchingMedicines) {
        val set = LinkedHashSet<String>()
        primarySources.mapNotNull { it.rackLocation.takeIf { r -> r.isNotBlank() } }.forEach { r ->
            r.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { set.add(it) }
        }
        if (set.isEmpty()) {
            matchingMedicines.mapNotNull { it.rackLocation.trim().takeIf { r -> r.isNotBlank() } }.forEach { set.add(it) }
        }
        set.joinToString(", ").ifBlank { "-" }
    }

    val uniqueBarcodes = remember(matchingMedicines) {
        matchingMedicines.mapNotNull { it.barcode.trim().takeIf { b -> b.isNotBlank() } }
            .distinct()
            .joinToString(", ")
            .ifBlank { "-" }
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
                .testTag("pbf_medicine_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = group.medicineName,
                subtitle = "${group.genericName} • ${group.category}",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_medication),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = PbfRowShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedSupplierName != null) {
                                "STOK DARI $selectedSupplierName".uppercase()
                            } else {
                                "TOTAL STOK GUDANG (${group.pbfCount} PBF)"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        StockStatusPill(
                            stock = displayedStock,
                            minStock = if (selectedSupplierName != null) 0 else group.minStock,
                            unit = group.unit
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Stok: $displayedStock ${group.unit}",
                            style = MonoLabelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Min. Gudang: ${group.minStock} ${group.unit}",
                            style = MonoLabelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (totalValuation > 0L) {
                        Text(
                            text = "Estimasi nilai stok: ${Formatters.formatRupiah(totalValuation)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            IosGroupedSection(header = "Identitas & Lokasi Barang") {
                PbfDetailInfoRow(label = "Pabrik / Prinsipal", value = uniqueManufacturers, emphasize = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Kategori & Satuan", value = "${group.category} • ${group.unit}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Lokasi Rak", value = uniqueRacks)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Barcode SKU", value = uniqueBarcodes)
            }

            IosGroupedSection(
                header = if (selectedSupplierName != null) {
                    "Rincian Batch & Harga dari $selectedSupplierName"
                } else {
                    "Rincian per PBF & Batch FEFO"
                }
            ) {
                primarySources.forEachIndexed { idx, source ->
                    val supKey = MedicineMatcher.normalizeSupplierKey(source.supplierName)
                        .ifBlank { source.supplierName.trim().lowercase() }
                    val entries = batchesBySupplierKey[supKey].orEmpty()
                    PbfDetailSourceBlock(
                        source = source,
                        batchEntries = entries
                    )
                    if (idx < primarySources.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }
            }

            if (otherSources.isNotEmpty()) {
                IosGroupedSection(header = "PBF Lain untuk Obat Ini (${otherSources.size})") {
                    otherSources.forEachIndexed { idx, source ->
                        val supKey = MedicineMatcher.normalizeSupplierKey(source.supplierName)
                            .ifBlank { source.supplierName.trim().lowercase() }
                        PbfDetailSourceBlock(
                            source = source,
                            batchEntries = batchesBySupplierKey[supKey].orEmpty()
                        )
                        if (idx < otherSources.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PbfDetailInfoRow(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun PbfDetailSourceBlock(
    source: PbfSourceBreakdown,
    batchEntries: List<PbfDetailedBatchEntry>
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.supplierName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val meta = buildString {
                    if (source.manufacturer.isNotBlank()) {
                        append("Pabrik: ${source.manufacturer} • ")
                    }
                    append("Harga Beli: ${source.formattedBuyPrice}")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = PbfBadgeShape,
                color = if (source.totalStock > 0) ApotekStatusColors.SafeBg else ApotekStatusColors.DangerBg
            ) {
                Text(
                    text = "${source.totalStock} ${source.unit}",
                    style = MonoLabelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (source.totalStock > 0) ApotekStatusColors.Safe else ApotekStatusColors.Danger,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        if (batchEntries.isEmpty()) {
            Text(
                text = source.batchesSummary,
                style = MonoLabelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            batchEntries.forEach { entry ->
                val dLeft = Formatters.daysUntilExpiry(entry.batch.expiryDateMillis)
                val eStatus = Formatters.getExpiryStatus(entry.batch.expiryDateMillis)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Batch ${entry.batch.batchNumber} • ${entry.batch.stock} ${entry.unit}",
                            style = MonoLabelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = buildString {
                                append("ED ${Formatters.formatDateShort(entry.batch.expiryDateMillis)}")
                                if (entry.unitPrice > 0L) {
                                    append(" • ${Formatters.formatRupiah(entry.unitPrice)}")
                                }
                                if (entry.rackLocation.isNotBlank()) {
                                    append(" • ${entry.rackLocation}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (eStatus != ExpiryStatus.SAFE) {
                        Spacer(Modifier.width(6.dp))
                        ExpiryStatusPill(status = eStatus, daysRemaining = dLeft)
                    }
                }
            }
        }
    }
}
