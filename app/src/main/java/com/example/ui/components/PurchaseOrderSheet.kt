package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.Medicine
import com.example.ui.theme.ApotekStatusColors
import com.example.ui.theme.MonoLabelMedium
import com.example.ui.theme.MonoLabelSmall
import com.example.util.Formatters
import com.example.util.PHARMACY_BRAND_NAME
import com.example.util.PurchaseOrderHelper
import com.example.util.ReportExportHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseOrderSheet(
    allMedicines: List<Medicine>,
    preferredSupplier: String? = null,
    warehouseName: String = "",
    onShowMessage: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var lowStockOnly by remember {
        mutableStateOf(allMedicines.any { it.stock <= 0 || it.stock <= it.minStock })
    }
    var poNumber by remember { mutableStateOf(PurchaseOrderHelper.generatePurchaseOrderNumber()) }
    var note by remember { mutableStateOf("") }

    val groups = remember(allMedicines, lowStockOnly, preferredSupplier) {
        PurchaseOrderHelper.buildDefaultOrderGroups(
            medicines = allMedicines,
            lowStockOnly = lowStockOnly,
            preferredSupplier = preferredSupplier
        )
    }

    var selectedSupplierKey by remember(groups) {
        mutableStateOf(groups.firstOrNull()?.supplierKey.orEmpty())
    }
    val activeGroup = groups.firstOrNull { it.supplierKey == selectedSupplierKey } ?: groups.firstOrNull()

    val qtyOverrides = remember { mutableStateMapOf<String, Int>() }
    val includedOverrides = remember { mutableStateMapOf<String, Boolean>() }

    val resolvedItems = remember(activeGroup, qtyOverrides.toMap(), includedOverrides.toMap()) {
        activeGroup?.items.orEmpty().map { item ->
            item.copy(
                orderQty = qtyOverrides[item.key] ?: item.orderQty,
                included = includedOverrides[item.key] ?: item.included
            )
        }
    }

    val selectedCount = resolvedItems.count { it.included && it.orderQty > 0 }
    val totalOrderUnits = resolvedItems.filter { it.included }.sumOf { it.orderQty }
    val estimatedTotal = resolvedItems.filter { it.included }.sumOf {
        it.orderQty.toLong() * it.buyPrice.coerceAtLeast(0L)
    }

    val orderDateText = remember { Formatters.formatDateShort(System.currentTimeMillis()) }
    val spMessageText = remember(activeGroup, poNumber, orderDateText, resolvedItems, note, warehouseName) {
        if (activeGroup == null) {
            ""
        } else {
            PurchaseOrderHelper.formatPurchaseOrderText(
                pharmacyName = PHARMACY_BRAND_NAME,
                supplierName = activeGroup.supplierName,
                poNumber = poNumber,
                orderDateText = orderDateText,
                items = resolvedItems,
                note = note,
                warehouseSubtitle = warehouseName
            )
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
                .testTag("purchase_order_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IosSheetHeader(
                title = "Surat Pesanan (SP) ke PBF",
                subtitle = "$PHARMACY_BRAND_NAME • Kirim ke WhatsApp atau PDF",
                onDismiss = onDismiss,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_restock_list),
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
                    selected = lowStockOnly,
                    onClick = { lowStockOnly = true },
                    label = { Text("Stok Habis / Menipis") },
                    modifier = Modifier.testTag("po_scope_low_chip")
                )
                FilterChip(
                    selected = !lowStockOnly,
                    onClick = { lowStockOnly = false },
                    label = { Text("Semua Katalog (${allMedicines.size})") },
                    modifier = Modifier.testTag("po_scope_all_chip")
                )
            }

            if (groups.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = ApotekStatusColors.SafeBg
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Tidak ada obat menipis untuk dipesan",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = ApotekStatusColors.Safe
                        )
                        Text(
                            text = "Pilih \"Semua Katalog\" di atas jika ingin membuat SP stok reguler ke PBF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ApotekStatusColors.Safe
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PILIH PBF TUJUAN (${groups.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(groups, key = { it.supplierKey }) { group ->
                            FilterChip(
                                selected = activeGroup?.supplierKey == group.supplierKey,
                                onClick = { selectedSupplierKey = group.supplierKey },
                                label = { Text("${group.supplierName} (${group.items.size})") },
                                modifier = Modifier.testTag("po_supplier_chip_${group.supplierKey}")
                            )
                        }
                    }
                }

                if (activeGroup != null) {
                    IosGroupedSection(header = "Detail Surat Pesanan • $PHARMACY_BRAND_NAME") {
                        OutlinedTextField(
                            value = poNumber,
                            onValueChange = { poNumber = it.take(40) },
                            label = { Text("Nomor SP") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("po_number_input")
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it.take(160) },
                            label = { Text("Catatan untuk PBF (opsional)") },
                            placeholder = { Text("Contoh: Mohon kirim hari ini / faktur tempo 30 hari") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("po_note_input")
                        )
                    }

                    IosGroupedSection(header = "Daftar Item Pesanan ($selectedCount terpilih)") {
                        resolvedItems.forEachIndexed { idx, item ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Checkbox(
                                    checked = item.included,
                                    onCheckedChange = { checked ->
                                        includedOverrides[item.key] = checked
                                    },
                                    modifier = Modifier.testTag("po_item_check_${item.key}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.medicineName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildString {
                                        append("Sisa ${item.currentStock}/${item.minStock} ${item.unit}")
                                        if (item.buyPrice > 0L) {
                                            append(" • ${Formatters.formatRupiah(item.buyPrice)}")
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MonoLabelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            qtyOverrides[item.key] = (item.orderQty - 1).coerceAtLeast(1)
                                        },
                                        enabled = item.included && item.orderQty > 1
                                    ) {
                                        Text(
                                            text = "-",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        text = "${item.orderQty}",
                                        style = MonoLabelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            qtyOverrides[item.key] = (item.orderQty + 1).coerceAtMost(99_999)
                                        },
                                        enabled = item.included
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Tambah jumlah pesanan",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                RoundedCornerShape(14.dp)
                            ),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Pratinjau Pesan SP",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (estimatedTotal > 0L) {
                                        "Est. ${Formatters.formatRupiah(estimatedTotal)}"
                                    } else {
                                        "$totalOrderUnits unit"
                                    },
                                    style = MonoLabelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = spMessageText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Button(
                        onClick = {
                            sendOrderToWhatsApp(
                                context = context,
                                message = spMessageText,
                                onFallbackMessage = onShowMessage
                            )
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("po_send_whatsapp_button"),
                        shape = IosPillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF128C7E),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Kirim SP ke WhatsApp ($selectedCount item)", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Surat Pesanan $PHARMACY_BRAND_NAME", spMessageText))
                                onShowMessage("Teks SP $PHARMACY_BRAND_NAME disalin ke clipboard")
                            },
                            enabled = selectedCount > 0,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("po_copy_text_button"),
                            shape = IosPillShape
                        ) {
                            Text("Salin Teks")
                        }
                        OutlinedButton(
                            onClick = {
                                try {
                                    val pdfFile = ReportExportHelper.exportPurchaseOrderPdf(
                                        context = context,
                                        supplierName = activeGroup.supplierName,
                                        poNumber = poNumber,
                                        items = resolvedItems,
                                        note = note,
                                        warehouseName = warehouseName
                                    )
                                    val shareIntent = ReportExportHelper.createShareFileIntent(
                                        context = context,
                                        file = pdfFile,
                                        mimeType = "application/pdf",
                                        chooserTitle = "Bagikan PDF SP $PHARMACY_BRAND_NAME"
                                    )
                                    context.startActivity(shareIntent)
                                } catch (e: Exception) {
                                    onShowMessage("Gagal membuat PDF SP: ${e.localizedMessage}")
                                }
                            },
                            enabled = selectedCount > 0,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("po_export_pdf_button"),
                            shape = IosPillShape
                        ) {
                            Text("Bagikan PDF SP")
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun sendOrderToWhatsApp(
    context: Context,
    message: String,
    onFallbackMessage: (String) -> Unit
) {
    val encoded = Uri.encode(message)
    val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=$encoded"))
    try {
        context.startActivity(waIntent)
    } catch (_: Exception) {
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        try {
            context.startActivity(Intent.createChooser(fallback, "Kirim Surat Pesanan ($PHARMACY_BRAND_NAME)"))
        } catch (_: Exception) {
            onFallbackMessage("Tidak ada aplikasi WhatsApp atau aplikasi berbagi teks terpasang.")
        }
    }
}
