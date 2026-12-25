package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.InvoiceArchiveRecord
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import com.example.util.PbfPriceComparisonRow

private enum class ArchiveSheetTab(val label: String) {
    INVOICES("Arsip Faktur"),
    PRICE_COMPARE("Banding Harga PBF")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceArchiveAndPriceSheet(
    invoices: List<InvoiceArchiveRecord>,
    priceComparisons: List<PbfPriceComparisonRow>,
    initialShowPriceCompare: Boolean = false,
    hasMoreInvoices: Boolean = false,
    isLoadingMoreInvoices: Boolean = false,
    onLoadMoreInvoices: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember {
        mutableStateOf(
            if (initialShowPriceCompare) ArchiveSheetTab.PRICE_COMPARE else ArchiveSheetTab.INVOICES
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var multiOnly by remember { mutableStateOf(false) }
    var expandedInvoiceId by remember { mutableStateOf<String?>(null) }

    val filteredInvoices by remember(invoices, searchQuery) {
        derivedStateOf {
            val prepared = MedicineMatcher.prepareSearchQuery(searchQuery)
            if (prepared.isEmpty) invoices
            else invoices.filter { inv ->
                val itemsText = inv.items.joinToString(" ") { "${it.medicineName} ${it.batchNumber} ${it.manufacturer}" }
                MedicineMatcher.matchesPreparedQuery(
                    "${inv.invoiceNumber} ${inv.supplierName} ${inv.actorName} $itemsText",
                    prepared
                )
            }
        }
    }

    val filteredComparisons by remember(priceComparisons, searchQuery, multiOnly) {
        derivedStateOf {
            val prepared = MedicineMatcher.prepareSearchQuery(searchQuery)
            priceComparisons.filter { row ->
                val matchesMulti = !multiOnly || row.offers.size > 1
                val offersText = row.offers.joinToString(" ") { "${it.supplierName} ${it.manufacturer} ${it.sourceLabel}" }
                val matchesQuery = prepared.isEmpty || MedicineMatcher.matchesPreparedQuery(
                    "${row.medicineName} ${row.category} $offersText",
                    prepared
                )
                matchesMulti && matchesQuery
            }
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .testTag("invoice_archive_price_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IosSheetHeader(
                title = "Arsip Faktur & Harga PBF",
                subtitle = "${invoices.size} faktur tersimpan • ${priceComparisons.count { it.offers.size > 1 }} obat multi-PBF",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_receipt),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = activeTab == ArchiveSheetTab.INVOICES,
                    onClick = { activeTab = ArchiveSheetTab.INVOICES },
                    label = { Text("${ArchiveSheetTab.INVOICES.label} (${invoices.size})") },
                    modifier = Modifier.testTag("archive_tab_invoices")
                )
                FilterChip(
                    selected = activeTab == ArchiveSheetTab.PRICE_COMPARE,
                    onClick = { activeTab = ArchiveSheetTab.PRICE_COMPARE },
                    label = { Text("${ArchiveSheetTab.PRICE_COMPARE.label} (${priceComparisons.size})") },
                    modifier = Modifier.testTag("archive_tab_price_compare")
                )
            }

            IosSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = if (activeTab == ArchiveSheetTab.INVOICES) {
                    "Cari no. faktur, nama PBF, obat, batch..."
                } else {
                    "Cari nama obat atau PBF untuk banding harga..."
                },
                modifier = Modifier.testTag("archive_search_input")
            )

            if (activeTab == ArchiveSheetTab.PRICE_COMPARE) {
                FilterChip(
                    selected = multiOnly,
                    onClick = { multiOnly = !multiOnly },
                    label = { Text("Tampilkan hanya obat 2+ PBF (${priceComparisons.count { it.offers.size > 1 }})") },
                    modifier = Modifier.testTag("price_compare_multi_only_chip")
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeTab == ArchiveSheetTab.INVOICES) {
                    if (filteredInvoices.isEmpty()) {
                        item(key = "empty_invoices") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Belum ada arsip faktur tersimpan",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Setiap kali Anda menyimpan hasil scan Foto Faktur Masuk di tab Stok Gudang, riwayat faktur lengkap akan otomatis tersimpan di sini.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredInvoices, key = { it.id }) { inv ->
                            val isExpanded = expandedInvoiceId == inv.id
                            InvoiceArchiveCard(
                                invoice = inv,
                                expanded = isExpanded,
                                onToggleExpand = {
                                    expandedInvoiceId = if (isExpanded) null else inv.id
                                }
                            )
                        }
                        if (hasMoreInvoices) {
                            item(key = "load_more_invoices") {
                                OutlinedButton(
                                    onClick = onLoadMoreInvoices,
                                    enabled = !isLoadingMoreInvoices,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("load_more_invoices_button")
                                ) {
                                    if (isLoadingMoreInvoices) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Memuat faktur lama...")
                                    } else {
                                        Text(
                                            text = "Muat Faktur Lebih Lama",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (filteredComparisons.isEmpty()) {
                        item(key = "empty_price_compare") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = "Belum ada data perbandingan harga PBF pada filter ini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredComparisons, key = { it.key }) { row ->
                            PbfPriceComparisonCard(row = row)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceArchiveCard(
    invoice: InvoiceArchiveRecord,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onToggleExpand)
            .padding(14.dp)
            .testTag("invoice_archive_card_${invoice.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Faktur ${invoice.invoiceNumber}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = invoice.supplierName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatDateTime(invoice.timestampMillis)} • ${invoice.actorName}",
                    style = MonoLabelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Formatters.formatRupiah(invoice.totalAmount),
                    style = MonoLabelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${invoice.totalItems} item • ${invoice.totalUnits} unit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                invoice.items.forEach { line ->
                    val subtotal = line.buyPrice * line.quantity.toLong()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = line.medicineName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = buildString {
                                    append("${line.quantity} ${line.unit}")
                                    if (line.batchNumber.isNotBlank()) append(" • Batch ${line.batchNumber}")
                                    if (line.expiryDateMillis > 0L) append(" • ED ${Formatters.formatDateShort(line.expiryDateMillis)}")
                                },
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.formatRupiah(line.buyPrice),
                                style = MonoLabelSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (subtotal > 0L) {
                                Text(
                                    text = "Sub ${Formatters.formatRupiah(subtotal)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = "Ketuk untuk melihat ${invoice.items.size} rincian barang",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PbfPriceComparisonCard(row: PbfPriceComparisonRow) {
    val isMulti = row.offers.size > 1
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                1.dp,
                if (isMulti && row.savingsPerUnit > 0L) {
                    ApotekStatusColors.Safe.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                },
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.medicineName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${row.category} • Satuan ${row.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isMulti && row.savingsPerUnit > 0L) {
                Surface(
                    shape = IosPillShape,
                    color = ApotekStatusColors.SafeBg
                ) {
                    Text(
                        text = "Hemat ${Formatters.formatRupiah(row.savingsPerUnit)}/${row.unit}",
                        style = MonoLabelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ApotekStatusColors.Safe,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            row.offers.forEachIndexed { idx, offer ->
                val isCheapest = isMulti && idx == 0 && row.savingsPerUnit > 0L
                val isHighest = isMulti && idx == row.offers.lastIndex && row.savingsPerUnit > 0L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isCheapest) ApotekStatusColors.SafeBg.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = offer.supplierName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isCheapest) {
                                Surface(shape = IosPillShape, color = ApotekStatusColors.Safe) {
                                    Text(
                                        text = "TERMURAH",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            } else if (isHighest) {
                                Surface(shape = IosPillShape, color = ApotekStatusColors.WarningBg) {
                                    Text(
                                        text = "TERMAHAL",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ApotekStatusColors.Warning,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        val meta = buildString {
                            if (offer.manufacturer.isNotBlank()) append("Pabrik: ${offer.manufacturer} • ")
                            append(offer.sourceLabel)
                        }
                        Text(
                            text = meta,
                            style = MonoLabelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = Formatters.formatRupiah(offer.price),
                        style = MonoLabelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isCheapest) ApotekStatusColors.Safe else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
