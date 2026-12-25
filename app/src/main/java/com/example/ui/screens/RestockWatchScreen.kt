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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.ui.MedicinePbfGroup
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosPillShape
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
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlinx.coroutines.delay

private val RestockCardShape = RoundedCornerShape(18.dp)
private val RestockSummaryShape = RoundedCornerShape(14.dp)

private enum class RestockWatchFilter(val label: String, val tag: String) {
    ALL("Semua", "restock_filter_all"),
    OUT_OF_STOCK("Stok Habis (0)", "restock_filter_out"),
    LOW_STOCK("Hampir Habis", "restock_filter_low")
}

private data class RestockPbfRow(
    val supplierKey: String,
    val supplierName: String,
    val totalStock: Int,
    val latestBuyPrice: Long,
    val batches: List<MedicineBatch>
)

/**
 * Panel khusus (strictly read-only) untuk melihat daftar obat yang stoknya
 * sudah habis atau mencapai batas minimum sehingga perlu segera ditambah.
 * Tidak menyediakan kontrol ubah/hapus/mutasi stok agar aman saat dicek.
 */
@Composable
fun RestockWatchScreen(
    medicines: List<Medicine>,
    pbfGroups: List<MedicinePbfGroup> = emptyList(),
    allMedicines: List<Medicine> = medicines,
    warehouseName: String = "",
    onShowMessage: (String) -> Unit = {}
) {
    var selectedFilter by remember { mutableStateOf(RestockWatchFilter.ALL) }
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
    var selectedMedicine by remember { mutableStateOf<Medicine?>(null) }
    var showPurchaseOrderSheet by remember { mutableStateOf(false) }

    val (outOfStockCount, lowOnlyCount) = remember(medicines) {
        var out = 0
        var low = 0
        for (med in medicines) {
            if (med.stock <= 0) out++
            else if (med.stock <= med.minStock) low++
        }
        out to low
    }

    val filteredMedicines by remember(medicines, selectedFilter, debouncedSearchQuery) {
        derivedStateOf {
            val preparedQuery = MedicineMatcher.prepareSearchQuery(debouncedSearchQuery)
            medicines.filter { med ->
                val matchesFilter = when (selectedFilter) {
                    RestockWatchFilter.ALL -> med.stock <= med.minStock
                    RestockWatchFilter.OUT_OF_STOCK -> med.stock <= 0
                    RestockWatchFilter.LOW_STOCK -> med.stock in 1..med.minStock
                }
                val matchesQuery = if (preparedQuery.isEmpty) {
                    true
                } else {
                    val batchTokens = med.batches.joinToString(" ") { "${it.supplierName} ${it.batchNumber}" }
                    val searchable = "${med.name} ${med.genericName} ${med.category} ${med.manufacturer} ${med.supplierName} ${med.rackLocation} ${med.barcode} ${med.batchNumber} $batchTokens"
                    MedicineMatcher.matchesPreparedQuery(searchable, preparedQuery)
                }
                matchesFilter && matchesQuery
            }
        }
    }

    val pbfGroupsByKey = remember(pbfGroups) {
        pbfGroups.associateBy { it.key }
    }

    val listState = rememberLazyListState()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("restock_readonly_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        item(key = "readonly_notice", contentType = "readonly_notice") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("restock_readonly_banner"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Mode hanya lihat",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Perlu Tambah Stok",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "Hanya Lihat",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        Text(
                            text = "Ketuk kartu obat untuk cek pabrik & PBF asal.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item(key = "restock_metrics", contentType = "restock_metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricHighlightCard(
                    title = "Stok Habis (0)",
                    value = "$outOfStockCount Item",
                    subtitle = "Segera pesan ke PBF",
                    icon = Icons.Rounded.Warning,
                    accentColor = ApotekStatusColors.Danger,
                    modifier = Modifier.weight(1f)
                )
                MetricHighlightCard(
                    title = "Stok Menipis",
                    value = "$lowOnlyCount Item",
                    subtitle = "Mencapai batas minimum",
                    icon = ImageVector.vectorResource(R.drawable.ic_restock_list),
                    accentColor = ApotekStatusColors.Warning,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item(key = "restock_po_action", contentType = "restock_po_action") {
            Button(
                onClick = { showPurchaseOrderSheet = true },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("restock_open_po_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_receipt),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Buat Surat Pesanan (SP) • Apotek Firdaus Farma",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        item(key = "restock_search", contentType = "restock_search") {
            IosSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Cari nama obat, pabrik, PBF, rak...",
                modifier = Modifier.testTag("restock_search_input")
            )
        }

        item(key = "restock_filters", contentType = "restock_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    items = RestockWatchFilter.entries,
                    key = { it.name },
                    contentType = { "restock_filter_chip" }
                ) { filter ->
                    val count = when (filter) {
                        RestockWatchFilter.ALL -> medicines.size
                        RestockWatchFilter.OUT_OF_STOCK -> outOfStockCount
                        RestockWatchFilter.LOW_STOCK -> lowOnlyCount
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text("${filter.label} ($count)") },
                        modifier = Modifier.testTag(filter.tag)
                    )
                }
            }
        }

        if (filteredMedicines.isEmpty()) {
            item(key = "restock_empty", contentType = "restock_empty") {
                val allSafe = medicines.isEmpty()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = if (allSafe) ApotekStatusColors.SafeBg else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (allSafe) Icons.Rounded.CheckCircle else Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (allSafe) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(
                                text = if (allSafe) {
                                    "Semua stok obat gudang aman"
                                } else {
                                    "Tidak ada item pada filter ini"
                                },
                                fontWeight = FontWeight.Bold,
                                color = if (allSafe) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (allSafe) {
                                    "Belum ada obat yang habis atau mencapai batas minimum."
                                } else {
                                    "Coba ganti filter status atau kata kunci pencarian."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (allSafe) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(
                items = filteredMedicines,
                key = { it.id },
                contentType = { "restock_readonly_card" }
            ) { med ->
                ReadOnlyRestockCard(
                    medicine = med,
                    onClick = { selectedMedicine = med }
                )
            }
        }
        }
        ScrollToTopButton(
            listState = listState,
            showAfterItemIndex = 3,
            testTag = "restock_scroll_to_top_button",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        )
    }

    selectedMedicine?.let { activeMed ->
        val groupKey = remember(activeMed.id, activeMed.name, activeMed.category) {
            MedicineMatcher.canonicalGroupKey(activeMed.name, activeMed.category)
        }
        RestockDetailSheet(
            medicine = activeMed,
            relatedPbfGroup = pbfGroupsByKey[groupKey],
            onDismiss = { selectedMedicine = null }
        )
    }

    if (showPurchaseOrderSheet) {
        PurchaseOrderSheet(
            allMedicines = allMedicines,
            warehouseName = warehouseName,
            onShowMessage = onShowMessage,
            onDismiss = { showPurchaseOrderSheet = false }
        )
    }
}

@Composable
private fun ReadOnlyRestockCard(
    medicine: Medicine,
    onClick: () -> Unit
) {
    val isOut = medicine.stock <= 0
    val shortageToMin = (medicine.minStock - medicine.stock).coerceAtLeast(0)
    val suggestedOrder = ((medicine.minStock * 2) - medicine.stock).coerceAtLeast(1)
    val formattedPrice = remember(medicine.buyPrice) {
        Formatters.formatRupiah(medicine.buyPrice)
    }
    val borderColor = if (isOut) {
        ApotekStatusColors.Danger.copy(alpha = 0.55f)
    } else {
        ApotekStatusColors.Warning.copy(alpha = 0.45f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RestockCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RestockCardShape)
            .border(1.dp, borderColor, RestockCardShape)
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("restock_card_${medicine.id}"),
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
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${medicine.genericName} • ${medicine.category}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StockStatusPill(
                stock = medicine.stock,
                minStock = medicine.minStock,
                unit = medicine.unit
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (isOut) ApotekStatusColors.DangerBg.copy(alpha = 0.65f)
                    else ApotekStatusColors.WarningBg.copy(alpha = 0.65f),
                    RestockSummaryShape
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Stok: ${medicine.stock} / Min: ${medicine.minStock} ${medicine.unit}",
                style = MonoLabelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isOut) ApotekStatusColors.Danger else ApotekStatusColors.Warning
            )
            Text(
                text = if (isOut) {
                    "Saran order +$suggestedOrder ${medicine.unit}"
                } else {
                    "Kurang $shortageToMin • Order +$suggestedOrder"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (isOut) ApotekStatusColors.Danger else ApotekStatusColors.Warning
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (medicine.manufacturer.isNotBlank()) {
                    Text(
                        text = "Pabrik: ${medicine.manufacturer}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "PBF Terakhir: ${medicine.supplierName.ifBlank { "Belum tercatat" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Lokasi: ${medicine.rackLocation}  •  Harga Beli: $formattedPrice / ${medicine.unit}",
                    style = MonoLabelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Text(
                    text = "Detail",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Lihat detail pabrik dan PBF",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RestockDetailSheet(
    medicine: Medicine,
    relatedPbfGroup: MedicinePbfGroup?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isOut = medicine.stock <= 0
    val shortageToMin = (medicine.minStock - medicine.stock).coerceAtLeast(0)
    val suggestedOrder = ((medicine.minStock * 2) - medicine.stock).coerceAtLeast(1)
    val estimatedCost = suggestedOrder.toLong() * medicine.buyPrice.coerceAtLeast(0L)

    val displayManufacturer = medicine.manufacturer.trim().ifBlank { "Belum tercatat" }
    val displayPrimaryPbf = MedicineMatcher.formatCleanSupplierName(medicine.supplierName)
        .ifBlank { "Belum tercatat" }

    val skuPbfRows = remember(medicine) {
        val normalized = BatchFefoHelper.normalizeBatches(medicine)
        val grouped = LinkedHashMap<String, MutableList<MedicineBatch>>()
        for (batch in normalized) {
            val rawSup = batch.supplierName.trim().ifBlank { medicine.supplierName.trim() }.ifBlank { "PBF Umum" }
            val supKey = MedicineMatcher.normalizeSupplierKey(rawSup).ifBlank { "pbf umum" }
            grouped.getOrPut(supKey) { mutableListOf() }.add(batch)
        }
        grouped.entries.map { (supKey, batches) ->
            val cleanName = MedicineMatcher.formatCleanSupplierName(
                batches.firstOrNull { it.supplierName.isNotBlank() }?.supplierName
                    ?: medicine.supplierName.ifBlank { "PBF Umum" }
            ).ifBlank { "PBF Umum" }
            val sortedBatches = batches.sortedBy { it.expiryDateMillis }
            val latestPrice = sortedBatches.lastOrNull { it.buyPrice > 0L }?.buyPrice ?: medicine.buyPrice
            RestockPbfRow(
                supplierKey = supKey,
                supplierName = cleanName,
                totalStock = sortedBatches.sumOf { it.stock },
                latestBuyPrice = latestPrice,
                batches = sortedBatches
            )
        }.sortedWith(compareBy<RestockPbfRow> { it.totalStock }.thenBy { it.supplierName.lowercase() })
    }

    val skuSupplierKeys = remember(skuPbfRows, medicine.supplierName) {
        val keys = skuPbfRows.mapTo(HashSet()) { it.supplierKey }
        val primaryKey = MedicineMatcher.normalizeSupplierKey(medicine.supplierName)
        if (primaryKey.isNotBlank()) keys.add(primaryKey)
        keys
    }

    val alternativeSources = remember(relatedPbfGroup, skuSupplierKeys, displayManufacturer) {
        relatedPbfGroup?.pbfSources.orEmpty().filter { src ->
            val srcKey = MedicineMatcher.normalizeSupplierKey(src.supplierName)
            val samePbf = srcKey in skuSupplierKeys
            val sameFactory = MedicineMatcher.normalizeManufacturer(src.manufacturer) ==
                MedicineMatcher.normalizeManufacturer(displayManufacturer)
            !(samePbf && sameFactory)
        }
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
                .testTag("restock_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = medicine.name,
                subtitle = "${medicine.genericName} • ${medicine.category}",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_restock_list),
                        contentDescription = null,
                        tint = if (isOut) ApotekStatusColors.Danger else ApotekStatusColors.Warning
                    )
                }
            )

            // Banner status restock & rekomendasi order
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RestockSummaryShape,
                color = if (isOut) ApotekStatusColors.DangerBg else ApotekStatusColors.WarningBg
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
                            text = if (isOut) "STOK HABIS" else "STOK MENIPIS",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isOut) ApotekStatusColors.Danger else ApotekStatusColors.Warning
                        )
                        StockStatusPill(
                            stock = medicine.stock,
                            minStock = medicine.minStock,
                            unit = medicine.unit
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Sisa: ${medicine.stock} ${medicine.unit} (Min ${medicine.minStock})",
                            style = MonoLabelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isOut) {
                                "Saran order +$suggestedOrder ${medicine.unit}"
                            } else {
                                "Kurang $shortageToMin • Order +$suggestedOrder"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isOut) ApotekStatusColors.Danger else ApotekStatusColors.Warning
                        )
                    }
                    if (estimatedCost > 0L) {
                        Text(
                            text = "Perkiraan biaya order: ${Formatters.formatRupiah(estimatedCost)} (${Formatters.formatRupiah(medicine.buyPrice)} / ${medicine.unit})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Info utama Pabrik & PBF yang butuh restock
            IosGroupedSection(header = "Pabrik & PBF Yang Perlu Di-Restock") {
                DetailInfoRow(label = "Pabrik / Prinsipal", value = displayManufacturer, emphasize = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                DetailInfoRow(label = "PBF / Distributor Utama", value = displayPrimaryPbf, emphasize = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                DetailInfoRow(label = "Lokasi Rak", value = medicine.rackLocation.ifBlank { "-" })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                DetailInfoRow(
                    label = "Harga Beli Terakhir",
                    value = if (medicine.buyPrice > 0L) {
                        "${Formatters.formatRupiah(medicine.buyPrice)} / ${medicine.unit}"
                    } else {
                        "Belum tercatat"
                    }
                )
                if (medicine.barcode.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    DetailInfoRow(label = "Barcode", value = medicine.barcode)
                }
            }

            // Rincian per PBF & Batch untuk item ini
            IosGroupedSection(header = "Rincian PBF & Batch Pada Obat Ini (${skuPbfRows.size})") {
                skuPbfRows.forEachIndexed { idx, row ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.supplierName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Pabrik: $displayManufacturer",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = IosPillShape,
                                color = if (row.totalStock <= 0) ApotekStatusColors.DangerBg else ApotekStatusColors.WarningBg
                            ) {
                                Text(
                                    text = "${row.totalStock} ${medicine.unit}",
                                    style = MonoLabelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (row.totalStock <= 0) ApotekStatusColors.Danger else ApotekStatusColors.Warning,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (row.latestBuyPrice > 0L) {
                            Text(
                                text = "Harga Beli: ${Formatters.formatRupiah(row.latestBuyPrice)} / ${medicine.unit}",
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val batchText = row.batches.joinToString(" • ") { b ->
                            "Batch ${b.batchNumber} (${b.stock}) ED ${Formatters.formatDateShort(b.expiryDateMillis)}"
                        }
                        if (batchText.isNotBlank()) {
                            Text(
                                text = batchText,
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Jika obat serupa (nama & dosis sama) juga dipasok PBF/pabrik lain di gudang
            if (alternativeSources.isNotEmpty()) {
                IosGroupedSection(header = "PBF / Pabrik Lain Untuk Obat Serupa") {
                    alternativeSources.forEachIndexed { idx, src ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = src.supplierName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (src.manufacturer.isNotBlank()) {
                                    Text(
                                        text = "Pabrik: ${src.manufacturer}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${src.formattedBuyPrice} / ${src.unit} • ${src.batchesSummary}",
                                    style = MonoLabelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.size(8.dp))
                            Surface(
                                shape = IosPillShape,
                                color = if (src.totalStock <= 0) ApotekStatusColors.DangerBg else ApotekStatusColors.SafeBg
                            ) {
                                Text(
                                    text = "${src.totalStock} ${src.unit}",
                                    style = MonoLabelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (src.totalStock <= 0) ApotekStatusColors.Danger else ApotekStatusColors.Safe,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("restock_detail_close_button"),
                shape = IosPillShape
            ) {
                Text("Tutup Detail", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DetailInfoRow(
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
            modifier = Modifier.padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

