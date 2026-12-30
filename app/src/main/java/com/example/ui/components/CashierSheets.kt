package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.cashier.CashierCalculations
import com.example.data.local.cashier.CashierCartItem
import com.example.data.local.cashier.CashierPaymentMethod
import com.example.data.local.cashier.CashierProduct
import com.example.data.local.cashier.PbfDiscountStatus
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.Formatters

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashierPriceEditDialog(
    product: CashierProduct,
    onSave: (
        buyDiscountPercent: Double,
        includeTax11: Boolean,
        marginPercent: Double,
        sellPrice: Long,
        hasCustomSellPrice: Boolean,
        unitsPerPack: Int,
        retailUnitName: String,
        retailSellPrice: Long,
        hasCustomRetailPrice: Boolean
    ) -> Unit,
    onUpdatePbfDiscountStatus: (status: PbfDiscountStatus, discountPercent: Double) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    var discountText by remember(product.medicineId) {
        mutableStateOf(
            if (product.buyDiscountPercent > 0.0) {
                if (product.buyDiscountPercent % 1.0 == 0.0) product.buyDiscountPercent.toInt().toString()
                else product.buyDiscountPercent.toString()
            } else ""
        )
    }
    var includeTax11 by remember(product.medicineId) { mutableStateOf(product.includeTax11) }
    var marginText by remember(product.medicineId) {
        mutableStateOf(
            if (product.marginPercent % 1.0 == 0.0) product.marginPercent.toInt().toString()
            else product.marginPercent.toString()
        )
    }
    var manualPackOverride by remember(product.medicineId) { mutableStateOf(product.hasCustomSellPrice) }
    var priceText by remember(product.medicineId) {
        mutableStateOf(product.effectiveUnitPrice.takeIf { it > 0L }?.toString() ?: "")
    }

    var retailUnitText by remember(product.medicineId) {
        mutableStateOf(product.retailUnitName.ifBlank { "Strip" })
    }
    var unitsPerPackText by remember(product.medicineId) {
        mutableStateOf(if (product.unitsPerPack > 1) product.unitsPerPack.toString() else "")
    }
    var manualRetailOverride by remember(product.medicineId) { mutableStateOf(product.hasCustomRetailPrice) }
    var retailPriceText by remember(product.medicineId) {
        mutableStateOf(
            if (product.hasRetailOption && product.effectiveRetailPrice > 0L) product.effectiveRetailPrice.toString() else ""
        )
    }

    val discountPct = discountText.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 95.0) ?: 0.0
    val marginPct = marginText.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 500.0) ?: CashierCalculations.DEFAULT_MARGIN_PERCENT
    val breakdown = remember(product.buyPrice, discountPct, includeTax11, marginPct) {
        CashierCalculations.computePriceBreakdown(
            buyPrice = product.buyPrice,
            discountPercent = discountPct,
            includeTax11 = includeTax11,
            marginPercent = marginPct
        )
    }

    val effectivePackPrice = if (manualPackOverride) {
        priceText.toLongOrNull() ?: 0L
    } else {
        breakdown.finalPrice
    }
    val unitsPerPack = (unitsPerPackText.toIntOrNull() ?: 1).coerceAtLeast(1)
    val suggestedRetailPrice = CashierCalculations.suggestRetailPrice(effectivePackPrice, unitsPerPack)
    val effectiveRetailPrice = if (manualRetailOverride) {
        retailPriceText.toLongOrNull() ?: 0L
    } else {
        suggestedRetailPrice
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Harga & Eceran",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${product.name} (${product.unit})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (product.buyPrice > 0L) {
                        "Harga awal / faktur: ${Formatters.formatRupiah(product.buyPrice)} / ${product.unit}"
                    } else {
                        "Harga beli gudang belum diisi — masukkan harga jual manual."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                var selectedPbfStatus by remember(product.medicineId, product.pbfDiscountStatus) {
                    mutableStateOf(product.pbfDiscountStatus)
                }
                val (statusBg, statusFg) = when (selectedPbfStatus) {
                    PbfDiscountStatus.DISCOUNTED -> ApotekStatusColors.SafeBg to ApotekStatusColors.Safe
                    PbfDiscountStatus.NO_DISCOUNT -> ApotekStatusColors.InfoBg to ApotekStatusColors.Info
                    PbfDiscountStatus.UNRECORDED -> ApotekStatusColors.WarningBg to ApotekStatusColors.Warning
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = statusBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = selectedPbfStatus.badgeText(product.pbfDiscountPercent),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = statusFg
                        )
                        val metaLine = buildList {
                            if (selectedPbfStatus == PbfDiscountStatus.DISCOUNTED && product.pbfHnaPerUnit > 0L) {
                                add("HNA ${Formatters.formatRupiah(product.pbfHnaPerUnit)}")
                            }
                            if (product.pbfDiscountSupplier.isNotBlank()) {
                                add(product.pbfDiscountSupplier)
                            }
                            if (product.pbfDiscountUpdatedAtMillis > 0L) {
                                add(Formatters.formatDateShort(product.pbfDiscountUpdatedAtMillis))
                            }
                        }.joinToString(" • ")
                        Text(
                            text = if (metaLine.isNotBlank()) {
                                metaLine
                            } else if (selectedPbfStatus == PbfDiscountStatus.UNRECORDED) {
                                "Stok lama belum punya catatan diskon. Tandai manual jika sudah cek faktur fisik:"
                            } else {
                                "Ditandai manual"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FilterChip(
                                selected = selectedPbfStatus == PbfDiscountStatus.DISCOUNTED,
                                onClick = {
                                    selectedPbfStatus = PbfDiscountStatus.DISCOUNTED
                                    val discToSave = if (discountPct > 0.0) discountPct else product.pbfDiscountPercent
                                    onUpdatePbfDiscountStatus(PbfDiscountStatus.DISCOUNTED, discToSave)
                                },
                                label = { Text("Sudah Diskon", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("pbf_status_discounted_chip")
                            )
                            FilterChip(
                                selected = selectedPbfStatus == PbfDiscountStatus.NO_DISCOUNT,
                                onClick = {
                                    selectedPbfStatus = PbfDiscountStatus.NO_DISCOUNT
                                    onUpdatePbfDiscountStatus(PbfDiscountStatus.NO_DISCOUNT, 0.0)
                                },
                                label = { Text("Tanpa Diskon (0%)", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("pbf_status_no_discount_chip")
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { raw ->
                            discountText = raw.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5)
                            manualPackOverride = false
                        },
                        label = { Text("Diskon (%)") },
                        placeholder = { Text("0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cashier_price_discount_input")
                    )
                    OutlinedTextField(
                        value = marginText,
                        onValueChange = { raw ->
                            marginText = raw.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5)
                            manualPackOverride = false
                        },
                        label = { Text("Untung (%)") },
                        placeholder = { Text("10") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cashier_price_margin_input")
                    )
                }

                FilterChip(
                    selected = includeTax11,
                    onClick = {
                        includeTax11 = !includeTax11
                        manualPackOverride = false
                    },
                    label = { Text("+ Pajak PPN 11%") },
                    leadingIcon = if (includeTax11) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    modifier = Modifier.testTag("cashier_price_tax_toggle")
                )

                if (product.buyPrice > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Harga awal: ${Formatters.formatRupiah(breakdown.baseBuyPrice)}",
                                style = MonoLabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (discountPct > 0.0) {
                                Text(
                                    text = "− Diskon ${discountText}%: ${Formatters.formatRupiah(breakdown.afterDiscount)}",
                                    style = MonoLabelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (includeTax11) {
                                Text(
                                    text = "+ PPN 11%: ${Formatters.formatRupiah(breakdown.afterTax)}",
                                    style = MonoLabelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "+ Untung ${if (marginPct % 1.0 == 0.0) marginPct.toInt() else marginPct}%: ${Formatters.formatRupiah(breakdown.rawFinalPrice)}",
                                style = MonoLabelSmall,
                                fontWeight = if (breakdown.roundingAdjustment > 0L) FontWeight.Normal else FontWeight.Bold,
                                color = if (breakdown.roundingAdjustment > 0L) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            if (breakdown.roundingAdjustment > 0L) {
                                Text(
                                    text = "Pembulatan kasir: ${Formatters.formatRupiah(breakdown.finalPrice)} (+${Formatters.formatRupiah(breakdown.roundingAdjustment)})",
                                    style = MonoLabelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Jika harga faktur sudah netto setelah diskon, biarkan Diskon 0%.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = if (manualPackOverride) priceText else breakdown.finalPrice.takeIf { it > 0L }?.toString() ?: "",
                    onValueChange = { raw ->
                        manualPackOverride = true
                        priceText = raw.filter { c -> c.isDigit() }.take(10)
                    },
                    label = { Text("Harga Jual / ${product.unit} (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    trailingIcon = if (manualPackOverride && product.buyPrice > 0L) {
                        {
                            TextButton(
                                onClick = {
                                    manualPackOverride = false
                                    priceText = breakdown.finalPrice.toString()
                                }
                            ) {
                                Text("Hitung", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cashier_price_edit_input")
                )
                val roundedManualPack = CashierCalculations.roundUpToCashStep(effectivePackPrice)
                if (manualPackOverride && effectivePackPrice > 0L && roundedManualPack != effectivePackPrice) {
                    Text(
                        text = "Dibulatkan otomatis di kasir menjadi ${Formatters.formatRupiah(roundedManualPack)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Text(
                    text = "Penjualan Eceran (Opsional)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Isi jumlah satuan kecil dalam 1 ${product.unit} agar kasir bisa memilih jual ${product.unit} atau Eceran.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CashierCalculations.COMMON_RETAIL_UNITS.take(6).forEach { unitName ->
                        FilterChip(
                            selected = retailUnitText.equals(unitName, ignoreCase = true),
                            onClick = { retailUnitText = unitName },
                            label = { Text(unitName, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = retailUnitText,
                        onValueChange = { retailUnitText = it.take(18) },
                        label = { Text("Satuan Eceran") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unitsPerPackText,
                        onValueChange = { raw ->
                            unitsPerPackText = raw.filter { c -> c.isDigit() }.take(4)
                            manualRetailOverride = false
                        },
                        label = { Text("Isi / ${product.unit}") },
                        placeholder = { Text("mis. 10") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("cashier_retail_pack_count_input")
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        items = CashierCalculations.QUICK_PACK_COUNTS,
                        key = { it },
                        contentType = { "pack_count_preset" }
                    ) { count ->
                        AssistChip(
                            onClick = {
                                unitsPerPackText = count.toString()
                                manualRetailOverride = false
                            },
                            label = { Text("Isi $count", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (unitsPerPack > 1) {
                    OutlinedTextField(
                        value = if (manualRetailOverride) retailPriceText else suggestedRetailPrice.takeIf { it > 0L }?.toString() ?: "",
                        onValueChange = { raw ->
                            manualRetailOverride = true
                            retailPriceText = raw.filter { c -> c.isDigit() }.take(10)
                        },
                        label = { Text("Harga Eceran / ${retailUnitText.ifBlank { "Strip" }} (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        trailingIcon = if (manualRetailOverride && suggestedRetailPrice > 0L) {
                            {
                                TextButton(
                                    onClick = {
                                        manualRetailOverride = false
                                        retailPriceText = suggestedRetailPrice.toString()
                                    }
                                ) {
                                    Text("Bagi", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cashier_retail_price_input")
                    )
                    val roundedManualRetail = CashierCalculations.roundUpToCashStep(effectiveRetailPrice)
                    if (manualRetailOverride && effectiveRetailPrice > 0L && roundedManualRetail != effectiveRetailPrice) {
                        Text(
                            text = "Dibulatkan otomatis di kasir menjadi ${Formatters.formatRupiah(roundedManualRetail)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = "Otomatis tersinkron ke semua HP di gudang ini (dan tetap tersimpan offline).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = effectivePackPrice >= 0L,
                onClick = {
                    onSave(
                        discountPct,
                        includeTax11,
                        marginPct,
                        effectivePackPrice,
                        manualPackOverride,
                        unitsPerPack,
                        retailUnitText.trim().ifBlank { "Strip" },
                        if (unitsPerPack > 1) effectiveRetailPrice else 0L,
                        unitsPerPack > 1 && manualRetailOverride
                    )
                },
                modifier = Modifier.testTag("cashier_price_edit_save_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashierCheckoutSheet(
    cart: List<CashierCartItem>,
    isCheckingOut: Boolean,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearCart: () -> Unit,
    onConfirmSale: (CashierPaymentMethod, discount: Long, paid: Long, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 560.dp,
        shape = IosSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.36f),
        dragHandle = { IosSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .displayCutoutPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IosSheetHeader(
                title = "Pembayaran Kasir Offline",
                subtitle = "${cart.sumOf { it.quantity }} item • tersimpan lokal, kirim saat tutup apotek",
                onDismiss = onDismiss
            )
            CashierCartAndPaymentPanel(
                cart = cart,
                isCheckingOut = isCheckingOut,
                onIncrement = onIncrement,
                onDecrement = onDecrement,
                onRemove = onRemove,
                onClearCart = onClearCart,
                onConfirmSale = { method, disc, paid, note ->
                    onConfirmSale(method, disc, paid, note)
                    onDismiss()
                },
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashierCartAndPaymentPanel(
    cart: List<CashierCartItem>,
    isCheckingOut: Boolean,
    isCompactHeight: Boolean = false,
    onIncrement: (String) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearCart: () -> Unit,
    onConfirmSale: (CashierPaymentMethod, discount: Long, paid: Long, note: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var paymentMethod by remember { mutableStateOf(CashierPaymentMethod.CASH) }
    var discountText by remember { mutableStateOf("") }
    var paidText by remember(cart) { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }

    val subtotal = CashierCalculations.calculateSubtotal(cart)
    val discount = discountText.toLongOrNull() ?: 0L
    val total = CashierCalculations.calculateTotal(subtotal, discount)
    val effectivePaid = if (paymentMethod.isCash) {
        paidText.toLongOrNull() ?: 0L
    } else {
        total
    }
    val change = CashierCalculations.calculateChange(total, effectivePaid)
    val cashEnough = !paymentMethod.isCash || (effectivePaid >= total && total >= 0L)
    val canSubmit = cart.isNotEmpty() && !isCheckingOut && cashEnough
    val quickCashOptions = remember(total) { CashierCalculations.quickCashSuggestions(total) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 6.dp else 10.dp)
    ) {
        if (cart.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Keranjang masih kosong",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Ketuk obat atau scan barcode untuk menambahkan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Item Belanja (${cart.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = onClearCart,
                        modifier = Modifier.testTag("cashier_clear_cart_button")
                    ) {
                        Text("Kosongkan", color = ApotekStatusColors.Danger)
                    }
                }

                cart.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(
                            0.6.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (item.isRetail) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = ApotekStatusColors.InfoBg,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = "Eceran",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ApotekStatusColors.Info,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = { onRemove(item.cartKey) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Hapus ${item.name}",
                                        tint = ApotekStatusColors.Danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${Formatters.formatRupiah(item.unitPrice)} / ${item.unit}",
                                        style = MonoLabelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .clickable { onDecrement(item.cartKey) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("−", fontWeight = FontWeight.Bold)
                                    }
                                    Text(
                                        text = item.quantity.toString(),
                                        style = MonoLabelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer)
                                            .clickable { onIncrement(item.cartKey) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Tambah ${item.name}",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Text(
                                    text = Formatters.formatRupiah(item.lineTotal),
                                    style = MonoLabelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Text(
                    text = "Metode Pembayaran",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CashierPaymentMethod.entries.forEach { method ->
                        FilterChip(
                            selected = paymentMethod == method,
                            onClick = { paymentMethod = method },
                            label = { Text(method.label) },
                            modifier = Modifier.testTag("cashier_payment_${method.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = discountText,
                    onValueChange = { discountText = it.filter { c -> c.isDigit() }.take(9) },
                    label = { Text("Diskon (Rp, opsional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (paymentMethod.isCash) {
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = it.filter { c -> c.isDigit() }.take(10) },
                        label = { Text("Uang Diterima (Rp)") },
                        placeholder = { Text(Formatters.formatRupiah(total)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = paidText.isNotBlank() && effectivePaid < total,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cashier_paid_input")
                    )
                    if (quickCashOptions.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(
                                items = quickCashOptions,
                                key = { it },
                                contentType = { "quick_cash_preset" }
                            ) { amount ->
                                AssistChip(
                                    onClick = { paidText = amount.toString() },
                                    label = {
                                        Text(
                                            text = if (amount == total) "Uang Pas" else Formatters.formatCompactRupiah(amount),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(120) },
                    label = { Text("Catatan Pembeli / Resep (opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Adaptive summary footer: compact single-row bar on short landscape screens
            if (isCompactHeight) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            0.75.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = Formatters.formatRupiah(total),
                                style = MonoLabelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (paymentMethod.isCash && paidText.isNotBlank()) {
                                    if (effectivePaid >= total) {
                                        "Kembali ${Formatters.formatRupiah(change)}"
                                    } else {
                                        "Kurang ${Formatters.formatRupiah(total - effectivePaid)}"
                                    }
                                } else {
                                    "Total Tagihan"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    paymentMethod.isCash && paidText.isNotBlank() && effectivePaid >= total -> ApotekStatusColors.Safe
                                    paymentMethod.isCash && paidText.isNotBlank() -> ApotekStatusColors.Danger
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            enabled = canSubmit,
                            shape = IosPillShape,
                            onClick = {
                                val paidValue = if (paymentMethod.isCash) effectivePaid else total
                                onConfirmSale(paymentMethod, discount, paidValue, noteText)
                                discountText = ""
                                paidText = ""
                                noteText = ""
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("cashier_confirm_sale_button")
                        ) {
                            if (isCheckingOut) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text(
                                    text = if (paymentMethod.isCash && paidText.isBlank()) "Isi Tunai" else "Bayar",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            0.75.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Tagihan", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(
                                Formatters.formatRupiah(total),
                                style = MonoLabelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (paymentMethod.isCash && paidText.isNotBlank()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (effectivePaid >= total) "Kembalian" else "Kurang",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (effectivePaid >= total) ApotekStatusColors.Safe else ApotekStatusColors.Danger
                                )
                                Text(
                                    text = Formatters.formatRupiah(
                                        if (effectivePaid >= total) change else (total - effectivePaid)
                                    ),
                                    style = MonoLabelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (effectivePaid >= total) ApotekStatusColors.Safe else ApotekStatusColors.Danger
                                )
                            }
                        }
                    }
                }

                Button(
                    enabled = canSubmit,
                    shape = IosPillShape,
                    onClick = {
                        val paidValue = if (paymentMethod.isCash) effectivePaid else total
                        onConfirmSale(paymentMethod, discount, paidValue, noteText)
                        discountText = ""
                        paidText = ""
                        noteText = ""
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("cashier_confirm_sale_button")
                ) {
                    if (isCheckingOut) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = if (paymentMethod.isCash && paidText.isBlank()) {
                                "Masukkan Uang Diterima"
                            } else {
                                "Selesaikan • ${Formatters.formatRupiah(total)}"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
