package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.InvoiceAnalyzer
import com.example.data.ai.InvoiceBuyPriceStrategy
import com.example.data.ai.InvoiceIntelligenceHelper
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierProduct
import com.example.data.remote.Medicine
import com.example.ui.ReviewInvoiceLine
import com.example.ui.theme.ApotekStatusColors
import com.example.util.BatchFefoHelper
import com.example.util.ExpiryStatus
import com.example.util.Formatters
import com.example.util.MedicineMatcher
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InvoiceReviewLineCard(
    index: Int,
    line: ReviewInvoiceLine,
    priceBasis: InvoicePriceBasis,
    buyPriceStrategy: InvoiceBuyPriceStrategy,
    catalogMedicines: List<Medicine>,
    catalogById: Map<String, Medicine>,
    cashierProductsById: Map<String, CashierProduct>,
    catalogPickerOptions: List<SearchableOptionItem<Medicine>>,
    baseManufacturerOptions: List<SearchableOptionItem<String>>,
    onUpdateLine: (ReviewInvoiceLine) -> Unit
) {
    val includePpnInPrices = priceBasis.addPpnToStoredPrice
    var showCatalogMenu by remember { mutableStateOf(false) }
    var showManufacturerMenu by remember { mutableStateOf(false) }
    var showExpiryPicker by remember { mutableStateOf(false) }
    var showRetailUnitMenu by remember { mutableStateOf(false) }
    var retailUnitEditedManually by remember(line.localId) { mutableStateOf(false) }
    var categoryEditedManually by remember(line.localId) { mutableStateOf(false) }
    var retailCountInput by remember(line.localId) {
        mutableStateOf(if (line.retailUnitsPerPack > 1) line.retailUnitsPerPack.toString() else "")
    }
    LaunchedEffect(line.retailUnitsPerPack) {
        val parsedCurrent = retailCountInput.toIntOrNull()?.coerceIn(1, 5000) ?: 1
        if (parsedCurrent != line.retailUnitsPerPack) {
            retailCountInput = if (line.retailUnitsPerPack > 1) line.retailUnitsPerPack.toString() else ""
        }
    }
    var expiryInput by remember(line.localId) {
        mutableStateOf(InvoiceAnalyzer.formatIsoToDisplayInput(line.expiryDateIso))
    }
    var discountInput by remember(line.localId) {
        mutableStateOf(
            when {
                line.discountPercent <= 0.0 -> ""
                line.discountPercent % 1.0 == 0.0 -> line.discountPercent.toInt().toString()
                else -> line.discountPercent.toString()
            }
        )
    }
    var grossPackHna by remember(line.localId) {
        mutableStateOf(
            when {
                line.discountPercent > 0.0 && line.hnaPerUnit > 0L -> line.hnaPerUnit
                line.discountPercent in 0.01..94.99 && line.basePackBuyPricePerUnit > 0L ->
                    (line.basePackBuyPricePerUnit.toDouble() / (1.0 - line.discountPercent / 100.0)).roundToLong()
                else -> line.basePackBuyPricePerUnit
            }
        )
    }
    var preDiscountBasePack by remember(line.localId) {
        mutableStateOf(line.basePackBuyPricePerUnit)
    }
    var applyDiscountToPrice by remember(line.localId) {
        mutableStateOf(true)
    }
    val manufacturerFocusRequester = remember { FocusRequester() }
    val matchedMed = catalogById[line.matchedMedicineId]
    val selectedMfgKey = MedicineMatcher.normalizeSupplierKey(line.manufacturer)
    val effectiveCategory = BatchFefoHelper.inferCategory(line.invoiceItemName, line.category)
    val parsedExpiryMillis = InvoiceAnalyzer.parseIsoDateToMillis(expiryInput)
    val hasExpirySyntaxError = expiryInput.isNotBlank() && parsedExpiryMillis == null
    val expiryStatus = parsedExpiryMillis?.let { Formatters.getExpiryStatus(it) }

    fun applyDiscountState(rawDiscPct: Double, cutFromGross: Boolean) {
        val clampedDisc = rawDiscPct.coerceIn(0.0, 95.0)
        val applyPpn = includePpnInPrices && !line.priceAlreadyIncludesPpn
        val nextPackBase = if (cutFromGross && grossPackHna > 0L) {
            (grossPackHna.toDouble() * (1.0 - clampedDisc / 100.0)).roundToLong().coerceAtLeast(0L)
        } else {
            preDiscountBasePack
        }
        val nextUnitBase = if (line.conversionApplied && line.packContentsCount > 1) {
            (nextPackBase.toDouble() / line.packContentsCount.toDouble()).roundToLong().coerceAtLeast(0L)
        } else {
            nextPackBase
        }
        onUpdateLine(
            line.copy(
                discountPercent = clampedDisc,
                hnaPerUnit = when {
                    clampedDisc > 0.0 && grossPackHna > 0L -> grossPackHna
                    else -> line.hnaPerUnit
                },
                basePackBuyPricePerUnit = nextPackBase,
                baseBuyPricePerUnit = nextUnitBase,
                packBuyPricePerUnit = InvoiceIntelligenceHelper.applyPpnToUnitPrice(nextPackBase, applyPpn),
                buyPricePerUnit = InvoiceIntelligenceHelper.applyPpnToUnitPrice(nextUnitBase, applyPpn)
            )
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                0.75.dp,
                if (line.included) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                IosGroupedCardShape
            ),
        shape = IosGroupedCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = line.included,
                    onCheckedChange = { checked ->
                        onUpdateLine(line.copy(included = checked))
                    }
                )
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { showCatalogMenu = true },
                        shape = RoundedCornerShape(8.dp),
                        color = if (matchedMed != null) ApotekStatusColors.SafeBg else ApotekStatusColors.InfoBg
                    ) {
                        val mfgInfo = matchedMed?.manufacturer?.takeIf { it.isNotBlank() }
                            ?: line.manufacturer.takeIf { it.isNotBlank() }
                        val needsMfgVerify = line.manufacturerInferred && line.manufacturer.isNotBlank() && matchedMed == null
                        Text(
                            text = if (matchedMed != null) {
                                val mfgSuffix = mfgInfo?.let { " • $it" } ?: ""
                                "Cocok -> ${matchedMed.name}$mfgSuffix (Stok ${matchedMed.stock} -> ${matchedMed.stock + line.quantity})"
                            } else {
                                val mfgSuffix = line.manufacturer.takeIf { it.isNotBlank() }?.let {
                                    if (needsMfgVerify) " • Pabrik: $it (cek)" else " • Pabrik: $it"
                                } ?: ""
                                "Obat Baru • $effectiveCategory$mfgSuffix (Ketuk untuk kaitkan)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (matchedMed != null) ApotekStatusColors.Safe else ApotekStatusColors.Info,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    if (showCatalogMenu) {
                        SearchableOptionDialog(
                            title = "Kaitkan dengan Stok Gudang",
                            searchPlaceholder = "Cari obat, pabrik, atau barcode...",
                            options = catalogPickerOptions,
                            selectedKey = line.matchedMedicineId,
                            pinnedActions = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onUpdateLine(
                                                line.copy(
                                                    matchedMedicineId = null,
                                                    forceCreateNew = true
                                                )
                                            )
                                            showCatalogMenu = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "+ Buat Sebagai Obat Baru",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            onSelect = { option ->
                                onUpdateLine(
                                    line.copy(
                                        matchedMedicineId = option.value.id,
                                        forceCreateNew = false
                                    )
                                )
                                showCatalogMenu = false
                            },
                            onDismiss = { showCatalogMenu = false }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = line.invoiceItemName,
                onValueChange = { updatedName ->
                    val clipped = updatedName.take(120)
                    val inferredMfg = if (line.manufacturer.isBlank()) {
                        MedicineMatcher.inferManufacturerWithSource(clipped, "", catalogMedicines)
                    } else {
                        null
                    }
                    val autoCategory = if (!categoryEditedManually) {
                        BatchFefoHelper.inferCategory(clipped, null)
                    } else {
                        line.category
                    }
                    onUpdateLine(
                        line.copy(
                            invoiceItemName = clipped,
                            manufacturer = inferredMfg?.name?.takeIf { it.isNotBlank() } ?: line.manufacturer,
                            manufacturerInferred = if (inferredMfg != null && inferredMfg.name.isNotBlank()) {
                                inferredMfg.source in setOf("brand", "catalog")
                            } else {
                                line.manufacturerInferred
                            },
                            manufacturerSource = if (inferredMfg != null && inferredMfg.name.isNotBlank()) {
                                inferredMfg.source
                            } else {
                                line.manufacturerSource
                            },
                            category = autoCategory
                        )
                    )
                },
                label = { Text("Nama Obat") },
                placeholder = { Text("Contoh: Amoxicillin 500mg Kaplet") },
                isError = line.included && line.invoiceItemName.isBlank(),
                supportingText = if (line.included && line.invoiceItemName.isBlank()) {
                    { Text("Nama obat tidak boleh kosong") }
                } else null,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("invoice_item_name_input_$index")
            )

            if (line.mathWarning != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invoice_item_math_warning_$index"),
                    shape = RoundedCornerShape(8.dp),
                    color = ApotekStatusColors.WarningBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = ApotekStatusColors.Warning,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = line.mathWarning,
                            style = MaterialTheme.typography.labelSmall,
                            color = ApotekStatusColors.Warning,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = line.quantity.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter { it.isDigit() }.toIntOrNull() ?: 0
                        onUpdateLine(line.copy(quantity = parsed))
                    },
                    label = { Text("+Jumlah (${line.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.9f)
                )
                OutlinedTextField(
                    value = if (line.buyPricePerUnit > 0L) line.buyPricePerUnit.toString() else "",
                    onValueChange = { raw ->
                        val parsed = raw.filter { it.isDigit() }.toLongOrNull() ?: 0L
                        val nextBase = if (includePpnInPrices && !line.priceAlreadyIncludesPpn) {
                            InvoiceIntelligenceHelper.stripPpnFromUnitPrice(parsed)
                        } else {
                            parsed
                        }
                        val nextPackBase = if (line.conversionApplied && line.packContentsCount > 1) {
                            nextBase * line.packContentsCount
                        } else {
                            nextBase
                        }
                        preDiscountBasePack = nextPackBase
                        grossPackHna = nextPackBase
                        if (line.discountPercent > 0.0 && applyDiscountToPrice) {
                            // User typed the final price directly -> treat it as netto so we don't double-cut or jump back
                            applyDiscountToPrice = false
                        }
                        onUpdateLine(
                            line.copy(
                                buyPricePerUnit = parsed,
                                baseBuyPricePerUnit = nextBase,
                                packBuyPricePerUnit = if (!line.conversionApplied) parsed else line.packBuyPricePerUnit,
                                basePackBuyPricePerUnit = nextPackBase
                            )
                        )
                    },
                    label = { Text("Harga/${line.unit} (Rp)") },
                    placeholder = { Text("0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("invoice_item_price_input_$index")
                )
            }

            // Manual PBF discount (%) column with 1-tap auto-cut vs already-netto toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = discountInput,
                    onValueChange = { raw ->
                        val filtered = raw.replace(',', '.')
                            .filter { it.isDigit() || it == '.' }
                            .let { txt ->
                                val firstDot = txt.indexOf('.')
                                if (firstDot >= 0) {
                                    txt.substring(0, firstDot + 1) +
                                        txt.substring(firstDot + 1).replace(".", "").take(2)
                                } else {
                                    txt
                                }
                            }
                            .take(5)
                        discountInput = filtered
                        val parsed = filtered.toDoubleOrNull()?.coerceIn(0.0, 95.0) ?: 0.0
                        applyDiscountState(parsed, applyDiscountToPrice)
                    },
                    label = { Text("Diskon PBF (%)") },
                    placeholder = { Text("0") },
                    suffix = { Text("%") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("invoice_item_discount_input_$index")
                )
                if (line.discountPercent > 0.0) {
                    val modeHintText = if (applyDiscountToPrice) {
                        "Dipotong dari ${Formatters.formatRupiah(grossPackHna)}"
                    } else {
                        "Diskon hanya dicatat, harga tetap"
                    }
                    Text(
                        text = modeHintText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (applyDiscountToPrice) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1.1f)
                    )
                } else {
                    Text(
                        text = "Isi manual jika diskon di faktur belum terbaca AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1.1f)
                    )
                }
            }
            if (line.discountPercent > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = applyDiscountToPrice,
                        onClick = {
                            if (!applyDiscountToPrice) {
                                applyDiscountToPrice = true
                                applyDiscountState(line.discountPercent, true)
                            }
                        },
                        label = {
                            Text(
                                text = "Potong otomatis",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = if (applyDiscountToPrice) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("invoice_item_discount_cut_$index")
                    )
                    FilterChip(
                        selected = !applyDiscountToPrice,
                        onClick = {
                            if (applyDiscountToPrice) {
                                applyDiscountToPrice = false
                                applyDiscountState(line.discountPercent, false)
                            }
                        },
                        label = {
                            Text(
                                text = "Sudah netto",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = if (!applyDiscountToPrice) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("invoice_item_discount_netto_$index")
                    )
                }
                val discDisplay = if (line.discountPercent % 1.0 == 0.0) {
                    line.discountPercent.toInt().toString()
                } else {
                    line.discountPercent.toString()
                }
                val calcPreview = if (applyDiscountToPrice && grossPackHna > 0L) {
                    val cutPack = (grossPackHna.toDouble() * (1.0 - line.discountPercent.coerceIn(0.0, 95.0) / 100.0))
                        .roundToLong()
                        .coerceAtLeast(0L)
                    "Aktif: ${Formatters.formatRupiah(grossPackHna)} − $discDisplay% = ${Formatters.formatRupiah(cutPack)}"
                } else {
                    "Aktif: harga tetap ${Formatters.formatRupiah(preDiscountBasePack)} (label diskon $discDisplay%)"
                }
                Text(
                    text = calcPreview,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (applyDiscountToPrice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("invoice_item_discount_preview_$index")
                )
            }

            // Retail / Eceran configuration — flows automatically into Kasir on save
            if (!line.conversionApplied) {
                val existingCashierProduct = matchedMed?.let { cashierProductsById[it.id] }
                val effectiveRetailCount = line.retailUnitsPerPack
                val retailUnitLabel = line.retailUnitName.trim().ifBlank { "Strip" }
                val retailUnitChoices = remember {
                    listOf("Strip", "Lembar", "Tablet", "Kapsul", "Sachet", "Botol", "Ampul", "Pcs")
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = retailCountInput,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(4)
                                val parsed = digits.toIntOrNull()?.coerceIn(1, 5000) ?: 1
                                retailCountInput = if ((digits.toIntOrNull() ?: 0) > 5000) {
                                    "5000"
                                } else {
                                    digits
                                }
                                onUpdateLine(
                                    line.copy(
                                        retailUnitsPerPack = parsed
                                    )
                                )
                            },
                            label = { Text("Isi Eceran/${line.unit}") },
                            placeholder = {
                                val existingCount = existingCashierProduct?.unitsPerPack?.takeIf { it > 1 }
                                Text(existingCount?.toString() ?: "Cth: 10")
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.95f)
                                .testTag("invoice_item_retail_count_$index")
                        )
                        Box(modifier = Modifier.weight(1.05f)) {
                            OutlinedTextField(
                                value = if (effectiveRetailCount > 1 || retailUnitEditedManually) {
                                    line.retailUnitName
                                } else {
                                    ""
                                },
                                onValueChange = { raw ->
                                    retailUnitEditedManually = raw.isNotBlank()
                                    onUpdateLine(
                                        line.copy(
                                            retailUnitName = raw.take(24)
                                        )
                                    )
                                },
                                label = { Text("Satuan Eceran") },
                                placeholder = {
                                    val existingUnit = existingCashierProduct
                                        ?.takeIf { it.hasRetailOption }
                                        ?.retailUnitName
                                    Text(existingUnit ?: "Strip / Lembar")
                                },
                                singleLine = true,
                                trailingIcon = {
                                    IconButton(
                                        onClick = { showRetailUnitMenu = true },
                                        modifier = Modifier.testTag("invoice_item_retail_unit_picker_$index")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Pilih satuan eceran"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_item_retail_unit_$index")
                            )
                            DropdownMenu(
                                expanded = showRetailUnitMenu,
                                onDismissRequest = { showRetailUnitMenu = false }
                            ) {
                                retailUnitChoices.forEach { presetUnit ->
                                    DropdownMenuItem(
                                        text = { Text(presetUnit) },
                                        onClick = {
                                            retailUnitEditedManually = true
                                            onUpdateLine(line.copy(retailUnitName = presetUnit))
                                            showRetailUnitMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    if (effectiveRetailCount > 1) {
                        val estimatedPackSell = if (line.buyPricePerUnit > 0L) {
                            val includeTax = priceBasis.cashierIncludeTax11 && !line.priceAlreadyIncludesPpn
                            val previewMargin = if (includeTax) {
                                existingCashierProduct?.marginPercent
                                    ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
                            } else {
                                CashierCalculations.DEFAULT_MARGIN_PERCENT
                            }
                            CashierCalculations.suggestSellPrice(
                                buyPrice = line.buyPricePerUnit,
                                discountPercent = 0.0,
                                includeTax11 = includeTax,
                                marginPercent = previewMargin
                            )
                        } else {
                            0L
                        }
                        val estimatedRetailSell = if (estimatedPackSell > 0L) {
                            CashierCalculations.suggestRetailPrice(estimatedPackSell, effectiveRetailCount)
                        } else {
                            0L
                        }
                        val previewText = if (estimatedRetailSell > 0L) {
                            "Kasir otomatis: 1 ${line.unit} = $effectiveRetailCount $retailUnitLabel (≈ ${Formatters.formatRupiah(estimatedRetailSell)}/$retailUnitLabel)"
                        } else {
                            "Kasir otomatis: 1 ${line.unit} = $effectiveRetailCount $retailUnitLabel"
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("invoice_item_retail_preview_$index")
                        )
                    } else if (retailUnitEditedManually) {
                        Text(
                            text = "Isi jumlah eceran (> 1) agar satuan \"$retailUnitLabel\" aktif di kasir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ApotekStatusColors.Warning
                        )
                    } else if (existingCashierProduct != null && existingCashierProduct.hasRetailOption) {
                        Text(
                            text = "Di kasir saat ini: 1 ${existingCashierProduct.unit} = ${existingCashierProduct.unitsPerPack} ${existingCashierProduct.retailUnitName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val isLinePpnIncludedOnly = priceBasis == InvoicePriceBasis.INCLUDED_PPN && !line.priceAlreadyIncludesPpn
            val showPpnBadge = (includePpnInPrices && !line.priceAlreadyIncludesPpn && line.buyPricePerUnit > 0L) ||
                (line.priceAlreadyIncludesPpn && line.buyPricePerUnit > 0L) ||
                (isLinePpnIncludedOnly && line.buyPricePerUnit > 0L)
            if (line.hnaPerUnit > 0L || line.discountPercent > 0.0 || line.bonusQuantity > 0 || showPpnBadge) {
                val pricingDetail = buildList {
                    if (line.hnaPerUnit > 0L) add("HNA ${Formatters.formatRupiah(line.hnaPerUnit)}")
                    if (line.discountPercent > 0.0) {
                        val discText = if (line.discountPercent % 1.0 == 0.0) {
                            "${line.discountPercent.toInt()}%"
                        } else {
                            "${line.discountPercent}%"
                        }
                        add("Disc $discText")
                    }
                    if ((line.priceAlreadyIncludesPpn || isLinePpnIncludedOnly) && line.buyPricePerUnit > 0L) {
                        add("Sudah ada PPN (+Laba 10%)")
                    } else if (includePpnInPrices && line.buyPricePerUnit > 0L) {
                        add("+PPN 11% (dasar ${Formatters.formatRupiah(line.baseBuyPricePerUnit)})")
                    }
                    if (line.bonusQuantity > 0) add("Bonus +${line.bonusQuantity}")
                    if (line.lineTotalPrinted > 0L) add("Tercetak ${Formatters.formatRupiah(line.lineTotalPrinted)}")
                }.joinToString(" • ")
                Text(
                    text = pricingDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        isLinePpnIncludedOnly || line.priceAlreadyIncludesPpn -> ApotekStatusColors.Safe
                        includePpnInPrices -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (matchedMed != null && !line.forceCreateNew) {
                val comparison = InvoiceIntelligenceHelper.compareBuyPrices(
                    existingBuyPrice = matchedMed.buyPrice,
                    existingStock = matchedMed.stock,
                    incomingBuyPrice = line.buyPricePerUnit,
                    incomingQty = line.quantity,
                    strategy = buyPriceStrategy
                )
                if (comparison != null && comparison.hasDifference) {
                    val pctInt = abs(comparison.deltaPercent).roundToLong()
                    val isWarn = comparison.isLowerThanExisting || comparison.isSignificantRise
                    val bg = if (isWarn) ApotekStatusColors.WarningBg else ApotekStatusColors.InfoBg
                    val fg = if (isWarn) ApotekStatusColors.Warning else ApotekStatusColors.Info
                    val arrowText = if (comparison.isLowerThanExisting) "Modal turun $pctInt%" else "Modal naik $pctInt%"
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = bg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_price_compare_badge_$index")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isWarn) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.size(14.dp)
                            )
                            val keptOlderHighest = buyPriceStrategy == InvoiceBuyPriceStrategy.HIGHEST &&
                                comparison.isLowerThanExisting
                            val discountNote = if (keptOlderHighest) {
                                " Label diskon lama tetap dipertahankan."
                            } else {
                                ""
                            }
                            Text(
                                text = "$arrowText (${Formatters.formatRupiah(comparison.existingPrice)} -> ${Formatters.formatRupiah(comparison.incomingPrice)}). Disimpan (${buyPriceStrategy.label}): ${Formatters.formatRupiah(comparison.resolvedPrice)}.$discountNote",
                                style = MaterialTheme.typography.labelSmall,
                                color = fg,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                val cashierProduct = cashierProductsById[matchedMed.id]
                if (cashierProduct != null && cashierProduct.buyDiscountPercent > 0.0) {
                    val oldDisc = if (cashierProduct.buyDiscountPercent % 1.0 == 0.0) {
                        "${cashierProduct.buyDiscountPercent.toInt()}%"
                    } else {
                        "${cashierProduct.buyDiscountPercent}%"
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ApotekStatusColors.WarningBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_discount_reset_notice_$index")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = ApotekStatusColors.Warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Diskon manual lama ($oldDisc) di Atur Harga otomatis direset ke 0% saat simpan agar tidak dobel diskon.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ApotekStatusColors.Warning
                            )
                        }
                    }
                } else if (cashierProduct != null && cashierProduct.hasCustomSellPrice) {
                    Text(
                        text = "Harga jual kasir dikunci manual (${Formatters.formatRupiah(cashierProduct.effectiveUnitPrice)}). Cek Atur Harga bila perlu disesuaikan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (line.packContentsCount > 1 && line.packContentsUnit.isNotBlank()) {
                val convertedQty = (line.packQuantity * line.packContentsCount).coerceAtLeast(1)
                val convertedBasePrice = if (line.basePackBuyPricePerUnit > 0L) {
                    (line.basePackBuyPricePerUnit.toDouble() / line.packContentsCount.toDouble()).roundToLong()
                } else {
                    0L
                }
                val applyPpn = includePpnInPrices && !line.priceAlreadyIncludesPpn
                val convertedPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(convertedBasePrice, applyPpn)
                val restoredPackPrice = InvoiceIntelligenceHelper.applyPpnToUnitPrice(line.basePackBuyPricePerUnit, applyPpn)
                Surface(
                    onClick = {
                        val nextApplied = !line.conversionApplied
                        onUpdateLine(
                            if (nextApplied) {
                                line.copy(
                                    conversionApplied = true,
                                    quantity = convertedQty,
                                    unit = line.packContentsUnit,
                                    baseBuyPricePerUnit = convertedBasePrice,
                                    buyPricePerUnit = convertedPrice
                                )
                            } else {
                                line.copy(
                                    conversionApplied = false,
                                    quantity = line.packQuantity,
                                    unit = line.packUnit,
                                    baseBuyPricePerUnit = line.basePackBuyPricePerUnit,
                                    buyPricePerUnit = restoredPackPrice
                                )
                            }
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    color = if (line.conversionApplied) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("invoice_item_pack_convert_$index")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (line.conversionApplied) {
                                "Konversi aktif: ${line.packQuantity} ${line.packUnit} -> +$convertedQty ${line.packContentsUnit}"
                            } else {
                                "Isi kemasan: ${line.packQuantity} ${line.packUnit} x ${line.packContentsCount} ${line.packContentsUnit}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (line.conversionApplied) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (line.conversionApplied) "Pakai ${line.packUnit}" else "Konversi",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = line.batchNumber,
                onValueChange = { onUpdateLine(line.copy(batchNumber = it)) },
                label = { Text("Nomor Batch") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = expiryInput,
                onValueChange = { raw ->
                    val clipped = raw.take(30)
                    expiryInput = clipped
                    onUpdateLine(
                        line.copy(
                            expiryDateIso = clipped.trim().takeIf { it.isNotBlank() }
                        )
                    )
                },
                label = { Text("Expired Date (ED)") },
                placeholder = { Text("DD/MM/YYYY atau MM/YYYY") },
                isError = line.included && hasExpirySyntaxError,
                singleLine = true,
                trailingIcon = {
                    IconButton(
                        onClick = { showExpiryPicker = true },
                        modifier = Modifier.testTag("invoice_item_expiry_picker_$index")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_schedule),
                            contentDescription = "Pilih tanggal kadaluarsa"
                        )
                    }
                },
                supportingText = {
                    when {
                        hasExpirySyntaxError -> {
                            Text("Format tidak valid. Contoh: 15/08/2028 atau 08/2028")
                        }
                        parsedExpiryMillis != null -> {
                            val formattedDate = Formatters.formatDateShort(parsedExpiryMillis)
                            val (hintText, hintColor) = when (expiryStatus) {
                                ExpiryStatus.EXPIRED ->
                                    "Terbaca: $formattedDate • Sudah Kadaluarsa!" to ApotekStatusColors.Danger
                                ExpiryStatus.CRITICAL_30 ->
                                    "Terbaca: $formattedDate • Kritis (< 30 hari)!" to ApotekStatusColors.Danger
                                ExpiryStatus.WARNING_90 ->
                                    "Terbaca: $formattedDate • Mendekati ED (< 90 hari)" to ApotekStatusColors.Warning
                                else ->
                                    "Terbaca: $formattedDate" to ApotekStatusColors.Safe
                            }
                            Text(text = hintText, color = hintColor)
                        }
                        else -> {
                            Text(
                                text = "Tidak terbaca di faktur (jika kosong, otomatis +1 tahun saat disimpan)",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("invoice_item_expiry_input_$index")
            )

            if (showExpiryPicker) {
                InvoiceExpiryDatePickerDialog(
                    initialUtcMillis = InvoiceAnalyzer.isoToUtcPickerMillis(expiryInput),
                    onConfirmUtcMillis = { utcMillis ->
                        val iso = InvoiceAnalyzer.utcPickerMillisToIso(utcMillis)
                        expiryInput = InvoiceAnalyzer.formatIsoToDisplayInput(iso)
                        onUpdateLine(line.copy(expiryDateIso = iso))
                        showExpiryPicker = false
                    },
                    onDismiss = { showExpiryPicker = false }
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = line.manufacturer,
                        onValueChange = {
                            onUpdateLine(
                                line.copy(
                                    manufacturer = it.take(100),
                                    manufacturerInferred = false,
                                    manufacturerSource = if (it.isBlank()) "" else "manual"
                                )
                            )
                        },
                        label = { Text("Nama Pabrik / Prinsipal") },
                        placeholder = { Text("Pilih dari daftar atau ketik manual") },
                        supportingText = when {
                            line.manufacturer.isBlank() -> {
                                { Text("Belum terbaca — pilih pabrik atau ketik manual") }
                            }
                            line.manufacturerInferred -> null
                            else -> null
                        },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(
                                onClick = { showManufacturerMenu = true },
                                modifier = Modifier.testTag("invoice_manufacturer_picker_$index")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = "Pilih pabrik dari daftar"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(manufacturerFocusRequester)
                            .testTag("invoice_manufacturer_input_$index")
                    )

                    if (showManufacturerMenu) {
                        val lineMfgOptions = remember(baseManufacturerOptions, line.manufacturer) {
                            val cleanedCurrent = MedicineMatcher.formatCleanSupplierName(line.manufacturer)
                            val currentKey = MedicineMatcher.normalizeSupplierKey(cleanedCurrent)
                            if (currentKey.isNotBlank() && baseManufacturerOptions.none { it.key == currentKey }) {
                                listOf(
                                    SearchableOptionItem(
                                        key = currentKey,
                                        label = cleanedCurrent,
                                        value = cleanedCurrent
                                    )
                                ) + baseManufacturerOptions
                            } else {
                                baseManufacturerOptions
                            }
                        }
                        SearchableOptionDialog(
                            title = "Pilih Pabrik / Prinsipal",
                            searchPlaceholder = "Cari nama pabrik...",
                            options = lineMfgOptions,
                            selectedKey = selectedMfgKey.takeIf { it.isNotBlank() },
                            pinnedActions = {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            showManufacturerMenu = false
                                            onUpdateLine(
                                                line.copy(
                                                    manufacturer = "",
                                                    manufacturerInferred = false,
                                                    manufacturerSource = ""
                                                )
                                            )
                                            manufacturerFocusRequester.requestFocus()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Tulis Manual...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            onSelect = { option ->
                                onUpdateLine(
                                    line.copy(
                                        manufacturer = option.value,
                                        manufacturerInferred = false,
                                        manufacturerSource = "manual"
                                    )
                                )
                                showManufacturerMenu = false
                            },
                            onDismiss = { showManufacturerMenu = false }
                        )
                    }
                }

                if (line.manufacturerInferred && line.manufacturer.isNotBlank()) {
                    val badgeHint = when (line.manufacturerSource) {
                        "ai_recognized" -> "Pabrik dikenali AI dari merek — cek sebelum simpan"
                        "catalog" -> "Disamakan dari riwayat gudang — cek sebelum simpan"
                        else -> "Ditebak otomatis dari merek obat — cek sebelum simpan"
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ApotekStatusColors.WarningBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invoice_manufacturer_verify_badge_$index")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = ApotekStatusColors.Warning,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = badgeHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = ApotekStatusColors.Warning,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onUpdateLine(
                                        line.copy(
                                            manufacturerInferred = false,
                                            manufacturerSource = "verified"
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("invoice_manufacturer_confirm_button_$index")
                            ) {
                                Text(
                                    text = "Sesuai",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ApotekStatusColors.Warning
                                )
                            }
                        }
                    }
                }
            }

            if (matchedMed == null || line.forceCreateNew) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Kategori stok gudang:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        BatchFefoHelper.PHARMACY_CATEGORIES.forEach { presetCat ->
                            FilterChip(
                                selected = effectiveCategory.equals(presetCat, ignoreCase = true),
                                onClick = {
                                    categoryEditedManually = true
                                    onUpdateLine(line.copy(category = presetCat))
                                },
                                label = { Text(presetCat) },
                                modifier = Modifier.testTag("invoice_item_category_${index}_$presetCat")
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
internal fun InvoiceExpiryDatePickerDialog(
    initialUtcMillis: Long?,
    onConfirmUtcMillis: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialUtcMillis
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = datePickerState.selectedDateMillis
                    if (selected != null) {
                        onConfirmUtcMillis(selected)
                    } else {
                        onDismiss()
                    }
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
