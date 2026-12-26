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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.Medicine
import com.example.ui.BatchExpiryItem
import com.example.ui.MedicinePbfGroup
import com.example.ui.components.ExpiryStatusPill
import com.example.ui.components.IosGroupedSection
import com.example.ui.components.IosPillShape
import com.example.ui.components.IosSheetDragHandle
import com.example.ui.components.IosSheetHeader
import com.example.ui.components.IosSheetShape
import com.example.ui.components.MetricHighlightCard
import com.example.ui.components.ScrollToTopButton
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoBodySmall
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher

private val ExpiryCardShape = RoundedCornerShape(18.dp)
private val ExpiryDetailSummaryShape = RoundedCornerShape(14.dp)

private enum class ExpiryFilter(val label: String) {
    ATTENTION("Perlu Tindakan"),
    EXPIRED("Kadaluarsa"),
    CRITICAL("<= 30 Hari"),
    WARNING("<= 90 Hari"),
    ALL("Semua Batch (FEFO)")
}

@Composable
fun ExpiryMonitorScreen(
    batchItems: List<BatchExpiryItem>,
    expiredCount: Int,
    criticalCount: Int,
    warningCount: Int,
    safeCount: Int,
    pbfGroups: List<MedicinePbfGroup> = emptyList(),
    onWithdrawBatch: (medicine: Medicine, batchNumber: String, expiryDateMillis: Long) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(ExpiryFilter.ATTENTION) }
    var selectedBatchKey by remember { mutableStateOf<String?>(null) }

    val sortedList by remember(batchItems, selectedFilter) {
        derivedStateOf {
            val activeOnly = batchItems.filter { it.stock > 0 }
            when (selectedFilter) {
                ExpiryFilter.ATTENTION -> activeOnly.filter {
                    it.expiryStatus == ExpiryStatus.EXPIRED ||
                        it.expiryStatus == ExpiryStatus.CRITICAL_30 ||
                        it.expiryStatus == ExpiryStatus.WARNING_90
                }
                ExpiryFilter.EXPIRED -> activeOnly.filter { it.expiryStatus == ExpiryStatus.EXPIRED }
                ExpiryFilter.CRITICAL -> activeOnly.filter { it.expiryStatus == ExpiryStatus.CRITICAL_30 }
                ExpiryFilter.WARNING -> activeOnly.filter { it.expiryStatus == ExpiryStatus.WARNING_90 }
                ExpiryFilter.ALL -> activeOnly
            }
        }
    }

    val pbfGroupsByKey = remember(pbfGroups) {
        pbfGroups.associateBy { it.key }
    }

    val activeBatchItem = selectedBatchKey?.let { key ->
        batchItems.firstOrNull { it.key == key }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricHighlightCard(
                title = "Kadaluarsa",
                value = "$expiredCount Batch",
                subtitle = "Segera tarik dari rak",
                icon = ImageVector.vectorResource(R.drawable.ic_event_busy),
                accentColor = ApotekStatusColors.Danger,
                modifier = Modifier.weight(1f)
            )
            MetricHighlightCard(
                title = "Kritis <= 30h",
                value = "$criticalCount Batch",
                subtitle = "Prioritas FEFO ($warningCount dlm 90h)",
                icon = Icons.Rounded.Warning,
                accentColor = ApotekStatusColors.Warning,
                modifier = Modifier.weight(1f)
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = ExpiryFilter.entries,
                key = { it.name },
                contentType = { "expiry_filter_chip" }
            ) { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter.label) }
                )
            }
        }

        val listState = rememberLazyListState()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("expiry_monitor_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            if (sortedList.isEmpty()) {
                item(key = "expiry_empty", contentType = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = ApotekStatusColors.SafeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = ApotekStatusColors.Safe
                            )
                            Column {
                                Text(
                                    text = "Tidak ada batch pada kategori ini",
                                    fontWeight = FontWeight.Bold,
                                    color = ApotekStatusColors.Safe
                                )
                                Text(
                                    text = "$safeCount batch lainnya memiliki masa simpan > 90 hari.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ApotekStatusColors.Safe
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = sortedList,
                    key = { it.key },
                    contentType = { "expiry_batch_card" }
                ) { item ->
                    val med = item.medicine
                    val status = item.expiryStatus
                    val fefoSuffix = if (item.totalBatchesForMedicine > 1) {
                        "  •  Urutan FEFO #${item.batchOrder}/${item.totalBatchesForMedicine}"
                    } else {
                        ""
                    }
                    val resolvedBatchPbf = item.supplierName.ifBlank {
                        MedicineMatcher.formatCleanSupplierName(med.supplierName).ifBlank { "PBF Umum" }
                    }
                    val resolvedManufacturer = med.manufacturer.trim().ifBlank { "Belum tercatat" }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(ExpiryCardShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, ExpiryCardShape)
                            .border(
                                0.75.dp,
                                if (status == ExpiryStatus.EXPIRED) ApotekStatusColors.Danger.copy(alpha = 0.5f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                ExpiryCardShape
                            )
                            .clickable { selectedBatchKey = item.key }
                            .padding(14.dp)
                            .testTag("expiry_card_${item.key}"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = med.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Batch ${item.batchNumber} • ${med.rackLocation} • Sisa ${item.stock} ${med.unit}$fefoSuffix",
                                    style = MonoBodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            ExpiryStatusPill(status = status, daysRemaining = item.daysLeft)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PBF: $resolvedBatchPbf • Pabrik: $resolvedManufacturer",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Text(
                                    text = "Detail PBF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Lihat detail PBF dan pabrik",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_schedule),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Kadaluarsa: ${item.formattedExpiry}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if ((status == ExpiryStatus.EXPIRED || status == ExpiryStatus.CRITICAL_30) && item.stock > 0) {
                                FilledTonalButton(
                                    onClick = { onWithdrawBatch(med, item.batchNumber, item.expiryDateMillis) },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = ApotekStatusColors.DangerBg,
                                        contentColor = ApotekStatusColors.Danger
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("withdraw_batch_${med.id}_${item.batchNumber}")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete_sweep),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Tarik Batch")
                                }
                            }
                        }
                    }
                }
            }
            }
            ScrollToTopButton(
                listState = listState,
                showAfterItemIndex = 2,
                testTag = "expiry_scroll_to_top_button",
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
            )
        }
    }

    if (activeBatchItem != null) {
        val med = activeBatchItem.medicine
        val normalizedCat = BatchFefoHelper.normalizeCategory(med.category, med.name)
        val groupKey = MedicineMatcher.canonicalGroupKey(med.name, normalizedCat)
        ExpiryBatchDetailSheet(
            item = activeBatchItem,
            relatedPbfGroup = pbfGroupsByKey[groupKey],
            onWithdrawBatch = {
                onWithdrawBatch(med, activeBatchItem.batchNumber, activeBatchItem.expiryDateMillis)
                selectedBatchKey = null
            },
            onDismiss = { selectedBatchKey = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpiryBatchDetailSheet(
    item: BatchExpiryItem,
    relatedPbfGroup: MedicinePbfGroup?,
    onWithdrawBatch: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val med = item.medicine
    val status = item.expiryStatus
    val isUrgent = status == ExpiryStatus.EXPIRED || status == ExpiryStatus.CRITICAL_30

    val batchPbf = item.supplierName.ifBlank {
        MedicineMatcher.formatCleanSupplierName(med.supplierName).ifBlank { "PBF Umum" }
    }
    val primaryPbf = MedicineMatcher.formatCleanSupplierName(med.supplierName).ifBlank { "Belum tercatat" }
    val manufacturer = med.manufacturer.trim().ifBlank { "Belum tercatat" }
    val effectiveUnitPrice = if (item.buyPrice > 0L) item.buyPrice else med.buyPrice

    val remainingAfterWithdraw = if (status == ExpiryStatus.EXPIRED || status == ExpiryStatus.CRITICAL_30) {
        (med.stock - item.stock).coerceAtLeast(0)
    } else {
        med.stock
    }
    val needsRestock = remainingAfterWithdraw <= med.minStock
    val suggestedReplenish = if (needsRestock) {
        ((med.minStock * 2) - remainingAfterWithdraw).coerceAtLeast(item.stock.coerceAtLeast(1))
    } else {
        0
    }
    val estimatedReplenishCost = suggestedReplenish.toLong() * effectiveUnitPrice.coerceAtLeast(0L)

    val activeBatches = remember(med) {
        val raw = BatchFefoHelper.normalizeBatches(med)
        raw.filter { it.stock > 0 }.ifEmpty { raw }
    }

    val batchPbfKey = MedicineMatcher.normalizeSupplierKey(batchPbf)
    val manufacturerKey = MedicineMatcher.normalizeManufacturer(manufacturer)
    val alternativeSources = remember(relatedPbfGroup, batchPbfKey, manufacturerKey) {
        relatedPbfGroup?.pbfSources.orEmpty().filter { src ->
            val srcPbfKey = MedicineMatcher.normalizeSupplierKey(src.supplierName)
            val srcMfgKey = MedicineMatcher.normalizeManufacturer(src.manufacturer)
            !(srcPbfKey == batchPbfKey && srcMfgKey == manufacturerKey)
        }
    }

    val (bannerBg, bannerFg, bannerTitle) = when (status) {
        ExpiryStatus.EXPIRED -> Triple(ApotekStatusColors.DangerBg, ApotekStatusColors.Danger, "BATCH SUDAH KADALUARSA")
        ExpiryStatus.CRITICAL_30 -> Triple(ApotekStatusColors.DangerBg, ApotekStatusColors.Danger, "BATCH KRITIS (<= 30 HARI)")
        ExpiryStatus.WARNING_90 -> Triple(ApotekStatusColors.WarningBg, ApotekStatusColors.Warning, "MENDEKATI KADALUARSA (<= 90 HARI)")
        ExpiryStatus.SAFE -> Triple(ApotekStatusColors.SafeBg, ApotekStatusColors.Safe, "MASA SIMPAN AMAN")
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
                .testTag("expiry_batch_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = med.name,
                subtitle = "${med.genericName} • ${BatchFefoHelper.normalizeCategory(med.category, med.name)}",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_event_busy),
                        contentDescription = null,
                        tint = bannerFg
                    )
                }
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = ExpiryDetailSummaryShape,
                color = bannerBg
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
                            text = bannerTitle,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = bannerFg,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        ExpiryStatusPill(status = status, daysRemaining = item.daysLeft)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Batch ${item.batchNumber} (${item.stock} ${med.unit})",
                            style = MonoLabelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "ED ${item.formattedExpiry}",
                            style = MonoLabelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = bannerFg
                        )
                    }
                    Text(
                        text = buildString {
                            append("Total stok gudang: ${med.stock} ${med.unit} (Min ${med.minStock})")
                            if (status == ExpiryStatus.EXPIRED || status == ExpiryStatus.CRITICAL_30) {
                                append(" • Sisa sehat setelah ditarik: $remainingAfterWithdraw ${med.unit}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (needsRestock) {
                        Text(
                            text = buildString {
                                append("Perlu tambah stok: saran order +$suggestedReplenish ${med.unit}")
                                if (estimatedReplenishCost > 0L) {
                                    append(" (~${Formatters.formatRupiah(estimatedReplenishCost)})")
                                }
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = bannerFg
                        )
                    }
                }
            }

            IosGroupedSection(header = "PBF & Pabrik yang Harus Ditambah") {
                ExpiryDetailInfoRow(
                    label = "Pabrik / Prinsipal",
                    value = manufacturer,
                    emphasize = true
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ExpiryDetailInfoRow(
                    label = "PBF Sumber Batch Ini",
                    value = batchPbf,
                    emphasize = true
                )
                if (!MedicineMatcher.normalizeSupplierKey(primaryPbf)
                        .equals(MedicineMatcher.normalizeSupplierKey(batchPbf), ignoreCase = true)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ExpiryDetailInfoRow(
                        label = "PBF Utama Obat",
                        value = primaryPbf
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ExpiryDetailInfoRow(
                    label = "Lokasi Rak",
                    value = med.rackLocation.ifBlank { "-" }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                ExpiryDetailInfoRow(
                    label = "Harga Beli Batch",
                    value = if (effectiveUnitPrice > 0L) {
                        "${Formatters.formatRupiah(effectiveUnitPrice)} / ${med.unit}"
                    } else {
                        "Belum tercatat"
                    }
                )
                if (med.barcode.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ExpiryDetailInfoRow(
                        label = "Barcode",
                        value = med.barcode
                    )
                }
            }

            IosGroupedSection(header = "Semua Batch Aktif Obat Ini (${activeBatches.size})") {
                activeBatches.forEachIndexed { idx, batch ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                    val bDays = Formatters.daysUntilExpiry(batch.expiryDateMillis)
                    val bStatus = Formatters.getExpiryStatus(batch.expiryDateMillis)
                    val bPbf = MedicineMatcher.formatCleanSupplierName(
                        batch.supplierName.ifBlank { med.supplierName }.ifBlank { "PBF Umum" }
                    ).ifBlank { "PBF Umum" }
                    val isCurrent = batch.batchNumber.equals(item.batchNumber, ignoreCase = true) &&
                        batch.expiryDateMillis == item.expiryDateMillis

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                else Color.Transparent,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = if (isCurrent) 8.dp else 0.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Batch ${batch.batchNumber} • ${batch.stock} ${med.unit}",
                                    style = MonoLabelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isCurrent) {
                                    Surface(
                                        shape = IosPillShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = "Dipilih",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "PBF: $bPbf • ED ${Formatters.formatDateShort(batch.expiryDateMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ExpiryStatusPill(status = bStatus, daysRemaining = bDays)
                    }
                }
            }

            if (alternativeSources.isNotEmpty()) {
                IosGroupedSection(header = "PBF / Pabrik Alternatif Obat Serupa (${alternativeSources.size})") {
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
                            Spacer(Modifier.width(8.dp))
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isUrgent && item.stock > 0) {
                    FilledTonalButton(
                        onClick = onWithdrawBatch,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ApotekStatusColors.DangerBg,
                            contentColor = ApotekStatusColors.Danger
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("expiry_detail_withdraw_button"),
                        shape = IosPillShape
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_sweep),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Tarik Batch Ini (${item.stock} ${med.unit})",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("expiry_detail_close_button"),
                    shape = IosPillShape
                ) {
                    Text("Tutup Detail", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ExpiryDetailInfoRow(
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
            modifier = Modifier
                .weight(0.42f)
                .padding(end = 10.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.58f)
        )
    }
}
