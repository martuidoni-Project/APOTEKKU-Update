package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.PbfDiscountStatus
import com.example.data.remote.InvoiceArchiveLine
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import com.example.ui.MedicinePbfGroup
import com.example.ui.PbfSourceBreakdown
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MatchedInvoiceSourceEntry
import com.example.util.MedicineMatcher
import com.example.util.PbfInvoiceProvenanceHelper
import com.example.util.ResolvedBatchProvenance
import java.util.Locale

private val DetailRowShape = RoundedCornerShape(14.dp)
private val DetailBadgeShape = RoundedCornerShape(999.dp)
private const val INITIAL_VISIBLE_INVOICES = 10
private const val INVOICE_PAGE_STEP = 15
private const val INITIAL_VISIBLE_BATCHES = 12
private const val BATCH_PAGE_STEP = 20

private data class PbfDetailedBatchEntry(
    val batch: MedicineBatch,
    val medicineName: String,
    val manufacturer: String,
    val barcode: String,
    val rackLocation: String,
    val unit: String,
    val unitPrice: Long
) {
    val subtotal: Long
        get() = batch.stock.coerceAtLeast(0).toLong() * unitPrice.coerceAtLeast(0L)
}

private data class PbfResolvedPricingInfo(
    val medicineId: String,
    val medicineName: String,
    val unit: String,
    val buyPrice: Long,
    val buyDiscountPercent: Double,
    val includeTax11: Boolean,
    val marginPercent: Double,
    val effectiveUnitPrice: Long,
    val hasCustomSellPrice: Boolean,
    val unitsPerPack: Int,
    val retailUnitName: String,
    val effectiveRetailPrice: Long,
    val hasCustomRetailPrice: Boolean,
    val pbfDiscountStatus: PbfDiscountStatus,
    val pbfDiscountPercent: Double,
    val pbfHnaPerUnit: Long,
    val pbfDiscountSupplier: String,
    val pbfDiscountUpdatedAtMillis: Long,
    val stockLabel: String?
) {
    val hasRetailOption: Boolean
        get() = unitsPerPack > 1 && retailUnitName.isNotBlank()
}

private data class PbfMatchedInvoiceLine(
    val archive: InvoiceArchiveRecord,
    val line: InvoiceArchiveLine
) {
    val archiveId: String get() = archive.id
    val invoiceNumber: String get() = archive.invoiceNumber.trim()
    val supplierName: String get() = archive.supplierName.trim().ifBlank { "PBF Umum" }
    val actorName: String get() = archive.actorName.trim()
    val timestampMillis: Long get() = archive.timestampMillis
}

private fun formatPercentLabel(value: Double): String {
    val clean = if (value < 0.0) 0.0 else value
    return if (clean % 1.0 == 0.0) {
        "${clean.toInt()}%"
    } else {
        "${String.format(Locale.forLanguageTag("id-ID"), "%.2f", clean).trimEnd('0').trimEnd(',')}%"
    }
}

private fun formatDaysRemainingText(daysLeft: Long): String = when {
    daysLeft < 0L -> "lewat ${-daysLeft} hari"
    daysLeft == 0L -> "hari ini"
    else -> "$daysLeft hari lagi"
}

private fun resolvePricingInfo(
    medicine: Medicine,
    cashierProduct: CashierProduct?
): PbfResolvedPricingInfo {
    val buyPrice = if ((cashierProduct?.buyPrice ?: 0L) > 0L) {
        cashierProduct?.buyPrice ?: medicine.buyPrice
    } else {
        medicine.buyPrice
    }
    val buyDiscountPercent = cashierProduct?.buyDiscountPercent ?: medicine.buyDiscountPercent
    val includeTax11 = cashierProduct?.includeTax11 ?: medicine.includeTax11
    val marginPercent = cashierProduct?.marginPercent ?: medicine.marginPercent
    val hasCustomSellPrice = cashierProduct?.hasCustomSellPrice ?: medicine.hasCustomSellPrice
    val rawSellPrice = cashierProduct?.sellPrice ?: medicine.sellPrice
    val effectiveUnitPrice = cashierProduct?.effectiveUnitPrice ?: if (hasCustomSellPrice && rawSellPrice >= 0L) {
        CashierCalculations.roundUpToCashStep(rawSellPrice)
    } else {
        CashierCalculations.suggestSellPrice(
            buyPrice = buyPrice,
            discountPercent = buyDiscountPercent,
            includeTax11 = includeTax11,
            marginPercent = marginPercent
        )
    }

    val unitsPerPack = (cashierProduct?.unitsPerPack ?: medicine.unitsPerPack).coerceAtLeast(1)
    val retailUnitName = (cashierProduct?.retailUnitName ?: medicine.retailUnitName)
        .trim()
        .ifBlank { "Strip" }
    val hasCustomRetailPrice = cashierProduct?.hasCustomRetailPrice ?: medicine.hasCustomRetailPrice
    val rawRetailPrice = cashierProduct?.retailSellPrice ?: medicine.retailSellPrice
    val effectiveRetailPrice = cashierProduct?.effectiveRetailPrice ?: if (unitsPerPack <= 1) {
        effectiveUnitPrice
    } else if (hasCustomRetailPrice && rawRetailPrice >= 0L) {
        CashierCalculations.roundUpToCashStep(rawRetailPrice)
    } else {
        CashierCalculations.suggestRetailPrice(effectiveUnitPrice, unitsPerPack)
    }

    val prodDiscountUpdatedAt = cashierProduct?.pbfDiscountUpdatedAtMillis ?: 0L
    val medDiscountUpdatedAt = medicine.pbfDiscountUpdatedAtMillis
    val useMedicineDiscountMeta = cashierProduct == null ||
        (medDiscountUpdatedAt > 0L && medDiscountUpdatedAt >= prodDiscountUpdatedAt) ||
        (cashierProduct.pbfDiscountStatus == PbfDiscountStatus.UNRECORDED &&
            PbfDiscountStatus.fromStorageKey(medicine.pbfDiscountStatus) != PbfDiscountStatus.UNRECORDED)

    val pbfDiscountStatus = if (useMedicineDiscountMeta) {
        PbfDiscountStatus.fromStorageKey(medicine.pbfDiscountStatus)
    } else {
        cashierProduct?.pbfDiscountStatus ?: PbfDiscountStatus.fromStorageKey(medicine.pbfDiscountStatus)
    }
    val rawPbfDiscountPercent = if (useMedicineDiscountMeta) {
        medicine.pbfDiscountPercent
    } else {
        cashierProduct?.pbfDiscountPercent ?: medicine.pbfDiscountPercent
    }
    val pbfDiscountPercent = if (pbfDiscountStatus == PbfDiscountStatus.DISCOUNTED) {
        rawPbfDiscountPercent.coerceIn(0.0, 95.0)
    } else {
        0.0
    }
    val pbfHnaPerUnit = if (useMedicineDiscountMeta) {
        medicine.pbfHnaPerUnit.takeIf { it > 0L } ?: (cashierProduct?.pbfHnaPerUnit ?: 0L)
    } else {
        (cashierProduct?.pbfHnaPerUnit ?: 0L).takeIf { it > 0L } ?: medicine.pbfHnaPerUnit
    }
    val pbfDiscountSupplier = if (useMedicineDiscountMeta) {
        medicine.pbfDiscountSupplier.takeIf { it.isNotBlank() }
            ?: cashierProduct?.pbfDiscountSupplier.orEmpty()
    } else {
        cashierProduct?.pbfDiscountSupplier?.takeIf { it.isNotBlank() }
            ?: medicine.pbfDiscountSupplier
    }.trim()
    val pbfDiscountUpdatedAtMillis = maxOf(prodDiscountUpdatedAt, medDiscountUpdatedAt)

    val stockLabel = if (cashierProduct != null && cashierProduct.hasRetailOption) {
        if (cashierProduct.availableLooseRetailUnits > 0) {
            "${cashierProduct.availableStock} ${medicine.unit} + ${cashierProduct.availableLooseRetailUnits} $retailUnitName (${cashierProduct.totalRetailUnitsAvailable} $retailUnitName)"
        } else {
            "${cashierProduct.availableStock} ${medicine.unit} (${cashierProduct.totalRetailUnitsAvailable} $retailUnitName)"
        }
    } else null

    return PbfResolvedPricingInfo(
        medicineId = medicine.id,
        medicineName = medicine.name,
        unit = medicine.unit.ifBlank { "Box" },
        buyPrice = buyPrice,
        buyDiscountPercent = buyDiscountPercent,
        includeTax11 = includeTax11,
        marginPercent = marginPercent,
        effectiveUnitPrice = effectiveUnitPrice,
        hasCustomSellPrice = hasCustomSellPrice,
        unitsPerPack = unitsPerPack,
        retailUnitName = retailUnitName,
        effectiveRetailPrice = effectiveRetailPrice,
        hasCustomRetailPrice = hasCustomRetailPrice,
        pbfDiscountStatus = pbfDiscountStatus,
        pbfDiscountPercent = pbfDiscountPercent,
        pbfHnaPerUnit = pbfHnaPerUnit,
        pbfDiscountSupplier = pbfDiscountSupplier,
        pbfDiscountUpdatedAtMillis = pbfDiscountUpdatedAtMillis,
        stockLabel = stockLabel
    )
}

@Composable
private fun PbfDiscountStatusBadge(
    status: PbfDiscountStatus,
    discountPercent: Double
) {
    val (bgColor, textColor) = when (status) {
        PbfDiscountStatus.DISCOUNTED -> ApotekStatusColors.SafeBg to ApotekStatusColors.Safe
        PbfDiscountStatus.NO_DISCOUNT -> ApotekStatusColors.WarningBg to ApotekStatusColors.Warning
        PbfDiscountStatus.UNRECORDED -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = DetailBadgeShape,
        color = bgColor
    ) {
        Text(
            text = status.badgeText(discountPercent),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Lembar rincian lengkap obat dari tab Per PBF: harga, diskon PBF, HNA, PPN 11%,
 * konversi eceran kasir, identitas & lokasi, rincian batch FEFO per PBF, dan
 * riwayat faktur masuk (dimuat bertahap agar ringan di RAM kecil).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PbfMedicineDetailSheet(
    group: MedicinePbfGroup,
    selectedSupplierName: String?,
    medicines: List<Medicine>,
    invoiceArchives: List<InvoiceArchiveRecord>,
    cashierProductsById: Map<String, CashierProduct>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var visibleInvoiceCount by remember(group.key) { mutableIntStateOf(INITIAL_VISIBLE_INVOICES) }

    val selectedSupKey = remember(selectedSupplierName) {
        selectedSupplierName?.let { MedicineMatcher.normalizeSupplierKey(it).ifBlank { it.trim().lowercase() } }
    }

    val matchingMedicines = remember(group.key, medicines) {
        medicines.filter { med ->
            val cat = BatchFefoHelper.normalizeCategory(med.category, med.name)
            MedicineMatcher.canonicalGroupKey(med.name, cat) == group.key
        }
    }

    val matchingMedicineIds = remember(matchingMedicines) {
        matchingMedicines.mapNotNull { it.id.takeIf { id -> id.isNotBlank() } }.toSet()
    }

    val pricingInfos = remember(matchingMedicines, cashierProductsById) {
        matchingMedicines.map { med ->
            resolvePricingInfo(
                medicine = med,
                cashierProduct = cashierProductsById[med.id]
            )
        }
    }

    val matchingMedicineCanonicalKeys = remember(matchingMedicines, group.medicineName, group.key) {
        buildSet<String> {
            add(group.key)
            val groupNoCat = MedicineMatcher.canonicalGroupKey(group.medicineName)
            if (groupNoCat.isNotBlank()) add(groupNoCat)
            matchingMedicines.forEach { med ->
                val noCat = MedicineMatcher.canonicalGroupKey(med.name)
                if (noCat.isNotBlank()) add(noCat)
                val cat = BatchFefoHelper.normalizeCategory(med.category, med.name)
                val withCat = MedicineMatcher.canonicalGroupKey(med.name, cat)
                if (withCat.isNotBlank()) add(withCat)
            }
        }
    }

    val matchedInvoiceLines = remember(
        invoiceArchives,
        matchingMedicineIds,
        matchingMedicineCanonicalKeys,
        matchingMedicines,
        group.key
    ) {
        val list = mutableListOf<PbfMatchedInvoiceLine>()
        val knownCategories = matchingMedicines
            .map { BatchFefoHelper.normalizeCategory(it.category, it.name) }
            .distinct()
        for (archive in invoiceArchives) {
            for (line in archive.items) {
                val matchesById = line.medicineId.isNotBlank() && line.medicineId in matchingMedicineIds
                val matchesByName = if (!matchesById && line.medicineName.isNotBlank()) {
                    val lineNoCat = MedicineMatcher.canonicalGroupKey(line.medicineName)
                    val guessedCat = BatchFefoHelper.normalizeCategory(null, line.medicineName)
                    (lineNoCat.isNotBlank() && lineNoCat in matchingMedicineCanonicalKeys) ||
                        MedicineMatcher.canonicalGroupKey(line.medicineName, guessedCat) == group.key ||
                        knownCategories.any { cat -> MedicineMatcher.canonicalGroupKey(line.medicineName, cat) == group.key }
                } else false
                if (matchesById || matchesByName) {
                    list.add(
                        PbfMatchedInvoiceLine(
                            archive = archive,
                            line = line
                        )
                    )
                }
            }
        }
        list.sortByDescending { it.timestampMillis }
        list
    }

    val matchedArchiveEntries = remember(matchedInvoiceLines) {
        matchedInvoiceLines.map { MatchedInvoiceSourceEntry(archive = it.archive, line = it.line) }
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
                entries.sumOf { it.subtotal }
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

    val retailSummaryLabel = remember(pricingInfos, selectedSupKey) {
        if (selectedSupKey != null) null
        else pricingInfos.firstOrNull { it.stockLabel != null }?.stockLabel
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
                shape = DetailRowShape,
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
                    if (retailSummaryLabel != null) {
                        Text(
                            text = "Stok Kasir (Eceran): $retailSummaryLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (totalValuation > 0L) {
                        Text(
                            text = "Estimasi nilai stok: ${Formatters.formatRupiah(totalValuation)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (pricingInfos.isNotEmpty()) {
                IosGroupedSection(
                    header = "Harga, Diskon PBF & PPN",
                    modifier = Modifier.testTag("pbf_detail_pricing_section")
                ) {
                    pricingInfos.forEachIndexed { idx, info ->
                        if (pricingInfos.size > 1) {
                            Text(
                                text = "${info.medicineName} (${info.unit})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        PbfDetailInfoRow(
                            label = "Harga Beli / Modal",
                            value = if (info.buyPrice > 0L) {
                                "${Formatters.formatRupiah(info.buyPrice)} / ${info.unit}"
                            } else {
                                "Belum tercatat"
                            },
                            emphasize = true
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Diskon PBF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(0.42f)
                            )
                            Column(
                                modifier = Modifier.weight(0.58f),
                                horizontalAlignment = Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                PbfDiscountStatusBadge(
                                    status = info.pbfDiscountStatus,
                                    discountPercent = info.pbfDiscountPercent
                                )
                                if (info.pbfDiscountSupplier.isNotBlank()) {
                                    Text(
                                        text = "Dari PBF: ${info.pbfDiscountSupplier}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (info.pbfDiscountUpdatedAtMillis > 0L) {
                                    Text(
                                        text = "Update: ${Formatters.formatDateShort(info.pbfDiscountUpdatedAtMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (info.pbfHnaPerUnit > 0L) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            val saving = (info.pbfHnaPerUnit - info.buyPrice).takeIf { info.buyPrice > 0L && it > 0L }
                            val hnaValue = if (saving != null) {
                                "${Formatters.formatRupiah(info.pbfHnaPerUnit)} (hemat ${Formatters.formatRupiah(saving)})"
                            } else {
                                Formatters.formatRupiah(info.pbfHnaPerUnit)
                            }
                            PbfDetailInfoRow(label = "HNA Sebelum Diskon", value = hnaValue)
                        }
                        if (info.buyDiscountPercent > 0.0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            val netPrice = CashierCalculations.computePriceBreakdown(
                                buyPrice = info.buyPrice,
                                discountPercent = info.buyDiscountPercent,
                                includeTax11 = false,
                                marginPercent = 0.0
                            ).afterDiscount
                            val discText = if (info.buyPrice > 0L) {
                                "${formatPercentLabel(info.buyDiscountPercent)} (netto ${Formatters.formatRupiah(netPrice)})"
                            } else {
                                formatPercentLabel(info.buyDiscountPercent)
                            }
                            PbfDetailInfoRow(label = "Diskon Beli Manual", value = discText)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val taxModeText = if (info.includeTax11) {
                            "Netto (belum PPN) • Kasir +PPN 11% + Laba ${formatPercentLabel(info.marginPercent)}"
                        } else {
                            "Sudah Ada PPN • Kasir +Laba ${formatPercentLabel(info.marginPercent)}"
                        }
                        PbfDetailInfoRow(label = "Basis PPN 11%", value = taxModeText)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val sellMode = if (info.hasCustomSellPrice) "Manual" else "Otomatis"
                        PbfDetailInfoRow(
                            label = "Harga Jual Kasir",
                            value = if (info.effectiveUnitPrice > 0L) {
                                "${Formatters.formatRupiah(info.effectiveUnitPrice)} / ${info.unit} ($sellMode)"
                            } else {
                                "Belum dihitung"
                            },
                            emphasize = true
                        )
                        if (info.hasRetailOption) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            val retailMode = if (info.hasCustomRetailPrice) "Manual" else "Otomatis"
                            PbfDetailInfoRow(
                                label = "Konversi Eceran",
                                value = "1 ${info.unit} = ${info.unitsPerPack} ${info.retailUnitName}"
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            PbfDetailInfoRow(
                                label = "Harga Jual Eceran",
                                value = "${Formatters.formatRupiah(info.effectiveRetailPrice)} / ${info.retailUnitName} ($retailMode)",
                                emphasize = true
                            )
                        }
                        if (idx < pricingInfos.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                thickness = 1.5.dp
                            )
                        }
                    }
                }
            }

            IosGroupedSection(header = "Identitas & Lokasi Barang") {
                PbfDetailInfoRow(label = "Pabrik / Prinsipal", value = uniqueManufacturers, emphasize = true)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Kandungan / Generik", value = group.genericName.ifBlank { "-" })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Kategori & Satuan", value = "${group.category} • ${group.unit}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Lokasi Rak", value = uniqueRacks)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Barcode SKU", value = uniqueBarcodes)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PbfDetailInfoRow(label = "Batas Stok Min.", value = "${group.minStock} ${group.unit}")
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
                    val matchedDiscountInfo = pricingInfos.firstOrNull { info ->
                        val discSupKey = MedicineMatcher.normalizeSupplierKey(info.pbfDiscountSupplier)
                        (discSupKey.isNotBlank() && discSupKey == supKey) ||
                            (group.pbfCount == 1 && info.pbfDiscountStatus != PbfDiscountStatus.UNRECORDED)
                    }
                    PbfDetailSourceBlock(
                        source = source,
                        batchEntries = entries,
                        matchedArchiveEntries = matchedArchiveEntries,
                        discountInfo = matchedDiscountInfo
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
                        val matchedDiscountInfo = pricingInfos.firstOrNull { info ->
                            val discSupKey = MedicineMatcher.normalizeSupplierKey(info.pbfDiscountSupplier)
                            discSupKey.isNotBlank() && discSupKey == supKey
                        }
                        PbfDetailSourceBlock(
                            source = source,
                            batchEntries = batchesBySupplierKey[supKey].orEmpty(),
                            matchedArchiveEntries = matchedArchiveEntries,
                            discountInfo = matchedDiscountInfo
                        )
                        if (idx < otherSources.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }
            }

            IosGroupedSection(
                header = "Riwayat Faktur Masuk (${matchedInvoiceLines.size})",
                modifier = Modifier.testTag("pbf_detail_invoice_history_section")
            ) {
                if (matchedInvoiceLines.isEmpty()) {
                    Text(
                        text = "Belum ada arsip faktur untuk barang ini (mungkin diinput manual atau belum difoto faktur).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val displayedLines = remember(matchedInvoiceLines, visibleInvoiceCount) {
                        matchedInvoiceLines.take(visibleInvoiceCount)
                    }
                    val remaining = (matchedInvoiceLines.size - displayedLines.size).coerceAtLeast(0)
                    displayedLines.forEachIndexed { idx, matched ->
                        PbfInvoiceHistoryRow(matched = matched, fallbackUnit = group.unit)
                        if (idx < displayedLines.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                    if (remaining > 0) {
                        TextButton(
                            onClick = { visibleInvoiceCount += INVOICE_PAGE_STEP },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("pbf_detail_show_more_invoices")
                        ) {
                            Text("Tampilkan $remaining faktur lainnya")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PbfDetailSourceBlock(
    source: PbfSourceBreakdown,
    batchEntries: List<PbfDetailedBatchEntry>,
    matchedArchiveEntries: List<MatchedInvoiceSourceEntry>,
    discountInfo: PbfResolvedPricingInfo? = null
) {
    var visibleBatchCount by remember(source.supplierName) { mutableIntStateOf(INITIAL_VISIBLE_BATCHES) }

    val sourceSubtotal = remember(source, batchEntries) {
        if (batchEntries.isNotEmpty()) {
            batchEntries.sumOf { it.subtotal }
        } else {
            source.totalStock.coerceAtLeast(0).toLong() * source.latestBuyPrice.coerceAtLeast(0L)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (sourceSubtotal > 0L) {
                        Surface(
                            shape = DetailBadgeShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "Subtotal: ${Formatters.formatRupiah(sourceSubtotal)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (discountInfo != null && discountInfo.pbfDiscountStatus != PbfDiscountStatus.UNRECORDED) {
                        PbfDiscountStatusBadge(
                            status = discountInfo.pbfDiscountStatus,
                            discountPercent = discountInfo.pbfDiscountPercent
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = DetailBadgeShape,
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
            val shownBatches = remember(batchEntries, visibleBatchCount) {
                batchEntries.take(visibleBatchCount)
            }
            val remainingBatches = (batchEntries.size - shownBatches.size).coerceAtLeast(0)
            shownBatches.forEach { entry ->
                val dLeft = Formatters.daysUntilExpiry(entry.batch.expiryDateMillis)
                val eStatus = Formatters.getExpiryStatus(entry.batch.expiryDateMillis)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Batch ${entry.batch.batchNumber.ifBlank { "-" }} • ${entry.batch.stock} ${entry.unit}",
                            style = MonoLabelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (entry.subtotal > 0L) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = Formatters.formatRupiah(entry.subtotal),
                                style = MonoLabelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append("ED ${Formatters.formatDateShort(entry.batch.expiryDateMillis)}")
                                append(" (${formatDaysRemainingText(dLeft)})")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (eStatus != ExpiryStatus.SAFE) {
                            Spacer(Modifier.width(6.dp))
                            ExpiryStatusPill(status = eStatus, daysRemaining = dLeft)
                        }
                    }
                    val detailLine = buildString {
                        if (entry.unitPrice > 0L) {
                            append("Modal: ${Formatters.formatRupiah(entry.unitPrice)}/${entry.unit}")
                        }
                        if (entry.manufacturer.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append("Pabrik: ${entry.manufacturer}")
                        }
                        if (entry.rackLocation.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append("Rak: ${entry.rackLocation}")
                        }
                    }
                    if (detailLine.isNotEmpty()) {
                        Text(
                            text = detailLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val provenance = remember(entry.batch, matchedArchiveEntries) {
                        PbfInvoiceProvenanceHelper.resolveForBatch(entry.batch, matchedArchiveEntries)
                    }
                    if (provenance != null && provenance.hasInvoiceInfo) {
                        BatchInvoiceProvenanceChip(provenance = provenance)
                    }
                }
            }
            if (remainingBatches > 0) {
                TextButton(
                    onClick = { visibleBatchCount += BATCH_PAGE_STEP },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pbf_detail_show_more_batches")
                ) {
                    Text("Tampilkan $remainingBatches batch lainnya")
                }
            }
        }
    }
}

@Composable
private fun BatchInvoiceProvenanceChip(provenance: ResolvedBatchProvenance) {
    val dueShort = Formatters.formatIsoDateShort(provenance.dueDateIso)
    val badgeText = buildString {
        append(provenance.formattedCompactBadge())
        if (dueShort.isNotEmpty()) {
            append(" • TOP ")
            append(dueShort)
        }
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier
            .padding(top = 2.dp)
            .testTag("pbf_batch_invoice_provenance")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_receipt),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = badgeText,
                style = MonoLabelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PbfInvoiceHistoryRow(
    matched: PbfMatchedInvoiceLine,
    fallbackUnit: String
) {
    val archive = matched.archive
    val line = matched.line
    val unitLabel = line.unit.ifBlank { fallbackUnit }
    val lineSubtotal = line.quantity.coerceAtLeast(0).toLong() * line.buyPrice.coerceAtLeast(0L)
    val invoiceDateShort = Formatters.formatIsoDateShort(archive.invoiceDateIso)
    val dueDateShort = Formatters.formatIsoDateShort(archive.dueDateIso)
    val inputDateShort = Formatters.formatDateShort(matched.timestampMillis)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (matched.invoiceNumber.isNotBlank()) {
                        "Faktur ${matched.invoiceNumber}"
                    } else {
                        "Faktur Masuk"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = matched.supplierName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Surface(
                    shape = DetailBadgeShape,
                    color = ApotekStatusColors.SafeBg
                ) {
                    Text(
                        text = "+${line.quantity} $unitLabel",
                        style = MonoLabelSmall,
                        fontWeight = FontWeight.Bold,
                        color = ApotekStatusColors.Safe,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                if (line.bonusQuantity > 0) {
                    Surface(
                        shape = DetailBadgeShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "+${line.bonusQuantity} bonus",
                            style = MonoLabelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        // Invoice dates & page count row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (invoiceDateShort.isNotEmpty()) {
                Text(
                    text = "Tgl Faktur: $invoiceDateShort",
                    style = MonoLabelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (dueDateShort.isNotEmpty()) {
                Text(
                    text = "Jatuh Tempo: $dueDateShort",
                    style = MonoLabelSmall,
                    color = ApotekStatusColors.Warning
                )
            }
            Text(
                text = "Input: $inputDateShort",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (archive.pageCount > 1) {
                Text(
                    text = "${archive.pageCount} halaman",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Line pricing, HNA, discount, PPN, batch & ED
        val priceAndBatch = buildString {
            if (line.buyPrice > 0L) {
                append("Harga Beli: ${Formatters.formatRupiah(line.buyPrice)}/$unitLabel")
            }
            if (line.hnaPerUnit > 0L) {
                if (isNotEmpty()) append(" • ")
                append("HNA: ${Formatters.formatRupiah(line.hnaPerUnit)}")
            }
            if (line.discountPercent > 0.0) {
                if (isNotEmpty()) append(" • ")
                append("Diskon: ${formatPercentLabel(line.discountPercent)}")
            }
            if (line.priceIncludesPpn || archive.ppnIncludedInLinePrices) {
                if (isNotEmpty()) append(" • ")
                append("Sudah PPN")
            }
        }
        if (priceAndBatch.isNotEmpty()) {
            Text(
                text = priceAndBatch,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        val batchAndExpiry = buildString {
            if (line.batchNumber.isNotBlank()) {
                append("Batch: ${line.batchNumber}")
            }
            if (line.expiryDateMillis > 0L) {
                if (isNotEmpty()) append(" • ")
                append("ED: ${Formatters.formatDateShort(line.expiryDateMillis)}")
            }
            if (line.manufacturer.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append("Pabrik: ${line.manufacturer}")
            }
        }
        if (batchAndExpiry.isNotEmpty()) {
            Text(
                text = batchAndExpiry,
                style = MonoLabelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val totalsFooter = buildString {
            if (line.lineTotalPrinted > 0L) {
                append("Total Tercetak: ${Formatters.formatRupiah(line.lineTotalPrinted)}")
            } else if (lineSubtotal > 0L) {
                append("Subtotal: ${Formatters.formatRupiah(lineSubtotal)}")
            }
            if (archive.statedTaxAmount > 0L) {
                if (isNotEmpty()) append(" • ")
                append("PPN Faktur: ${Formatters.formatRupiah(archive.statedTaxAmount)}")
            }
            if (archive.statedGrandTotal > 0L) {
                if (isNotEmpty()) append(" • ")
                append("Total Faktur: ${Formatters.formatRupiah(archive.statedGrandTotal)}")
            }
            if (matched.actorName.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append("Oleh: ${matched.actorName}")
            }
        }
        if (totalsFooter.isNotEmpty()) {
            Text(
                text = totalsFooter,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
