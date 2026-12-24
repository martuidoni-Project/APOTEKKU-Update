package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.remote.Medicine
import com.example.data.remote.StockMovement
import com.example.ui.BatchExpiryItem
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WarehouseReportType(
    val title: String,
    val subtitle: String,
    val filePrefix: String
) {
    STOCK_CATALOG(
        title = "Laporan Stok Gudang Obat",
        subtitle = "Daftar lengkap SKU, stok fisik, rak, PBF, harga beli, dan nilai aset",
        filePrefix = "laporan_stok_apotek_firdaus_farma"
    ),
    EXPIRY_MONITOR(
        title = "Laporan Kadaluarsa & Batch FEFO",
        subtitle = "Daftar batch aktif terurut FEFO beserta status kadaluarsa & PBF",
        filePrefix = "laporan_kadaluarsa_apotek_firdaus_farma"
    ),
    STOCK_MOVEMENTS(
        title = "Laporan Mutasi Barang Gudang",
        subtitle = "Rekap riwayat barang masuk, keluar, penarikan batch, dan stock opname",
        filePrefix = "laporan_mutasi_apotek_firdaus_farma"
    )
}

enum class ExportFileFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF(label = "PDF (Siap Cetak A4)", extension = "pdf", mimeType = "application/pdf"),
    CSV(label = "CSV (Excel / Spreadsheet)", extension = "csv", mimeType = "text/csv")
}

object ReportExportHelper {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 32f
    private const val MARGIN_TOP = 34f
    private const val MARGIN_BOTTOM = 36f

    private fun csvEscape(raw: String): String {
        val clean = raw.replace("\r\n", " ").replace("\n", " ").replace("\r", " ")
        val trimmed = clean.trimStart()
        val neutralized = if (
            trimmed.startsWith('=') ||
            trimmed.startsWith('+') ||
            trimmed.startsWith('@') ||
            (trimmed.startsWith('-') && trimmed.length > 1)
        ) {
            "'$clean"
        } else {
            clean
        }
        return if (neutralized.contains(',') || neutralized.contains('"') || neutralized.contains(';')) {
            "\"${neutralized.replace("\"", "\"\"")}\""
        } else {
            neutralized
        }
    }

    fun generateStockCsv(
        medicines: List<Medicine>,
        warehouseName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# $PHARMACY_BRAND_NAME — Laporan Stok Gudang ($warehouseName)")
        sb.appendLine("# Diekspor pada: ${Formatters.formatDateTime(nowMillis)}")
        sb.appendLine("No,Nama Obat,Generik,Kategori,Stok,Min Stok,Satuan,Lokasi Rak,Batch Utama,Tanggal ED,PBF Distributor,Pabrik,Harga Beli,Nilai Aset")
        medicines.sortedBy { it.name.lowercase() }.forEachIndexed { idx, med ->
            val valuation = med.stock.toLong().coerceAtLeast(0L) * med.buyPrice.coerceAtLeast(0L)
            sb.appendLine(
                listOf(
                    (idx + 1).toString(),
                    csvEscape(med.name),
                    csvEscape(med.genericName),
                    csvEscape(med.category),
                    med.stock.toString(),
                    med.minStock.toString(),
                    csvEscape(med.unit),
                    csvEscape(med.rackLocation),
                    csvEscape(med.batchNumber),
                    csvEscape(Formatters.formatDateShort(med.expiryDateMillis)),
                    csvEscape(med.supplierName),
                    csvEscape(med.manufacturer),
                    med.buyPrice.toString(),
                    valuation.toString()
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun generateExpiryCsv(
        batchItems: List<BatchExpiryItem>,
        warehouseName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# $PHARMACY_BRAND_NAME — Laporan Kadaluarsa & Batch FEFO ($warehouseName)")
        sb.appendLine("# Diekspor pada: ${Formatters.formatDateTime(nowMillis)}")
        sb.appendLine("No,Nama Obat,No Batch,Tanggal ED,Sisa Hari,Status ED,Stok Batch,Satuan,PBF Distributor,Pabrik,Lokasi Rak")
        batchItems.forEachIndexed { idx, item ->
            sb.appendLine(
                listOf(
                    (idx + 1).toString(),
                    csvEscape(item.medicine.name),
                    csvEscape(item.batchNumber),
                    csvEscape(item.formattedExpiry),
                    item.daysLeft.toString(),
                    csvEscape(item.expiryStatus.label),
                    item.stock.toString(),
                    csvEscape(item.medicine.unit),
                    csvEscape(item.supplierName),
                    csvEscape(item.medicine.manufacturer),
                    csvEscape(item.medicine.rackLocation)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun generateMovementsCsv(
        movements: List<StockMovement>,
        warehouseName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        sb.appendLine("# $PHARMACY_BRAND_NAME — Laporan Mutasi Barang ($warehouseName)")
        sb.appendLine("# Diekspor pada: ${Formatters.formatDateTime(nowMillis)}")
        sb.appendLine("No,Waktu,Nama Obat,Perubahan,Batch,Keterangan,Petugas")
        movements.forEachIndexed { idx, mv ->
            sb.appendLine(
                listOf(
                    (idx + 1).toString(),
                    csvEscape(Formatters.formatDateTime(mv.timestampMillis)),
                    csvEscape(mv.medicineName),
                    if (mv.delta > 0) "+${mv.delta}" else mv.delta.toString(),
                    csvEscape(mv.batchNumber),
                    csvEscape(mv.reason),
                    csvEscape(mv.actorName)
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    fun exportReportFile(
        context: Context,
        reportType: WarehouseReportType,
        format: ExportFileFormat,
        warehouseName: String,
        medicines: List<Medicine>,
        batchItems: List<BatchExpiryItem>,
        movements: List<StockMovement>,
        nowMillis: Long = System.currentTimeMillis()
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(nowMillis))
        val file = File(dir, "${reportType.filePrefix}_$stamp.${format.extension}")

        when (format) {
            ExportFileFormat.CSV -> {
                val csv = when (reportType) {
                    WarehouseReportType.STOCK_CATALOG -> generateStockCsv(medicines, warehouseName, nowMillis)
                    WarehouseReportType.EXPIRY_MONITOR -> generateExpiryCsv(batchItems, warehouseName, nowMillis)
                    WarehouseReportType.STOCK_MOVEMENTS -> generateMovementsCsv(movements, warehouseName, nowMillis)
                }
                FileOutputStream(file).use { out ->
                    // UTF-8 BOM for clean Excel opening
                    out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
            }
            ExportFileFormat.PDF -> {
                val rows = when (reportType) {
                    WarehouseReportType.STOCK_CATALOG -> medicines.sortedBy { it.name.lowercase() }.mapIndexed { idx, med ->
                        listOf(
                            (idx + 1).toString(),
                            med.name,
                            "${med.stock} ${med.unit} (min ${med.minStock})",
                            med.rackLocation.ifBlank { "-" },
                            med.supplierName.ifBlank { "-" },
                            Formatters.formatRupiah(med.buyPrice)
                        )
                    }
                    WarehouseReportType.EXPIRY_MONITOR -> batchItems.mapIndexed { idx, item ->
                        listOf(
                            (idx + 1).toString(),
                            item.medicine.name,
                            item.batchNumber,
                            "${item.formattedExpiry} (${item.expiryStatus.label})",
                            "${item.stock} ${item.medicine.unit}",
                            item.supplierName.ifBlank { "-" }
                        )
                    }
                    WarehouseReportType.STOCK_MOVEMENTS -> movements.mapIndexed { idx, mv ->
                        listOf(
                            (idx + 1).toString(),
                            Formatters.formatDateTime(mv.timestampMillis),
                            mv.medicineName,
                            if (mv.delta > 0) "+${mv.delta}" else mv.delta.toString(),
                            mv.reason,
                            mv.actorName
                        )
                    }
                }
                val columns = when (reportType) {
                    WarehouseReportType.STOCK_CATALOG -> listOf(
                        PdfColumn("No", 26f),
                        PdfColumn("Nama Obat", 160f),
                        PdfColumn("Stok", 95f),
                        PdfColumn("Rak", 68f),
                        PdfColumn("PBF", 108f),
                        PdfColumn("Harga Beli", 74f)
                    )
                    WarehouseReportType.EXPIRY_MONITOR -> listOf(
                        PdfColumn("No", 26f),
                        PdfColumn("Nama Obat", 150f),
                        PdfColumn("Batch", 78f),
                        PdfColumn("Kadaluarsa", 112f),
                        PdfColumn("Stok", 65f),
                        PdfColumn("PBF", 100f)
                    )
                    WarehouseReportType.STOCK_MOVEMENTS -> listOf(
                        PdfColumn("No", 26f),
                        PdfColumn("Waktu", 90f),
                        PdfColumn("Obat", 132f),
                        PdfColumn("Qty", 42f),
                        PdfColumn("Keterangan", 165f),
                        PdfColumn("Petugas", 76f)
                    )
                }
                val summaryLine = when (reportType) {
                    WarehouseReportType.STOCK_CATALOG -> {
                        val totalVal = medicines.sumOf { it.stock.toLong().coerceAtLeast(0L) * it.buyPrice.coerceAtLeast(0L) }
                        "Total ${medicines.size} SKU • ${medicines.sumOf { it.stock }} unit • Nilai Aset ${Formatters.formatRupiah(totalVal)}"
                    }
                    WarehouseReportType.EXPIRY_MONITOR -> {
                        "Total ${batchItems.size} batch aktif FEFO terpantau"
                    }
                    WarehouseReportType.STOCK_MOVEMENTS -> {
                        "Menampilkan ${movements.size} riwayat mutasi terbaru"
                    }
                }
                writeTabularPdf(
                    file = file,
                    title = reportType.title,
                    warehouseName = warehouseName,
                    summaryLine = summaryLine,
                    columns = columns,
                    rows = rows,
                    nowMillis = nowMillis
                )
            }
        }
        return file
    }

    fun exportPurchaseOrderPdf(
        context: Context,
        supplierName: String,
        poNumber: String,
        items: List<PurchaseOrderDraftItem>,
        note: String,
        warehouseName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safePo = poNumber.replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        val file = File(dir, "SP_${safePo}.pdf")
        val selected = items.filter { it.included && it.orderQty > 0 }
        val rows = selected.mapIndexed { idx, item ->
            val est = item.orderQty.toLong() * item.buyPrice.coerceAtLeast(0L)
            listOf(
                (idx + 1).toString(),
                item.medicineName,
                item.manufacturer.ifBlank { "-" },
                "${item.orderQty} ${item.unit}",
                if (item.buyPrice > 0L) Formatters.formatRupiah(item.buyPrice) else "-",
                if (est > 0L) Formatters.formatRupiah(est) else "-"
            )
        }
        val totalEst = selected.sumOf { it.orderQty.toLong() * it.buyPrice.coerceAtLeast(0L) }
        val summary = buildString {
            append("No. SP: $poNumber • Kepada: $supplierName • ${selected.size} item (${selected.sumOf { it.orderQty }} unit)")
            if (totalEst > 0L) append(" • Est. ${Formatters.formatRupiah(totalEst)}")
            if (note.isNotBlank()) append(" • Catatan: $note")
        }
        writeTabularPdf(
            file = file,
            title = "Surat Pesanan Obat (SP)",
            warehouseName = warehouseName,
            summaryLine = summary,
            columns = listOf(
                PdfColumn("No", 26f),
                PdfColumn("Nama Obat", 164f),
                PdfColumn("Pabrik", 104f),
                PdfColumn("Jumlah", 72f),
                PdfColumn("Harga Sat.", 80f),
                PdfColumn("Subtotal", 85f)
            ),
            rows = rows,
            nowMillis = nowMillis
        )
        return file
    }

    private data class PdfColumn(val title: String, val width: Float)

    private fun writeTabularPdf(
        file: File,
        title: String,
        warehouseName: String,
        summaryLine: String,
        columns: List<PdfColumn>,
        rows: List<List<String>>,
        nowMillis: Long
    ) {
        val document = PdfDocument()
        val headerBgPaint = Paint().apply { color = Color.rgb(15, 118, 110) }
        val stripePaint = Paint().apply { color = Color.rgb(244, 247, 249) }
        val tableHeaderPaint = Paint().apply { color = Color.rgb(230, 242, 240) }
        val linePaint = Paint().apply {
            color = Color.rgb(210, 218, 224)
            strokeWidth = 0.8f
        }
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titleWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 248, 245)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(65, 75, 85)
            textSize = 8.5f
        }
        val colHeaderTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 75, 70)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 34, 40)
            textSize = 8.2f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(115, 125, 135)
            textSize = 8f
        }

        val contentWidth = PAGE_WIDTH - (MARGIN_X * 2f)
        val rowHeight = 20f
        var pageNumber = 1
        var rowIndex = 0

        fun trimTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
            val clean = text.replace("\n", " ").trim()
            if (paint.measureText(clean) <= maxWidth) return clean
            var len = paint.breakText(clean, true, maxWidth - 8f, null)
            if (len < 1) len = 1
            return clean.take(len.coerceAtMost(clean.length)) + "…"
        }

        do {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas

            // Top pharmacy header banner
            canvas.drawRoundRect(
                MARGIN_X,
                MARGIN_TOP,
                PAGE_WIDTH - MARGIN_X,
                MARGIN_TOP + 52f,
                8f,
                8f,
                headerBgPaint
            )
            canvas.drawText(PHARMACY_BRAND_NAME, MARGIN_X + 12f, MARGIN_TOP + 21f, brandPaint)
            canvas.drawText(title, MARGIN_X + 12f, MARGIN_TOP + 39f, titleWhitePaint)

            var y = MARGIN_TOP + 68f
            val metaText = "Gudang: ${warehouseName.ifBlank { PHARMACY_BRAND_NAME }}  •  Tanggal: ${Formatters.formatDateTime(nowMillis)}"
            canvas.drawText(trimTextToWidth(metaText, subPaint, contentWidth), MARGIN_X, y, subPaint)
            y += 13f
            canvas.drawText(trimTextToWidth(summaryLine, subPaint, contentWidth), MARGIN_X, y, subPaint)
            y += 12f

            // Table header
            canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 20f, tableHeaderPaint)
            var x = MARGIN_X + 4f
            columns.forEach { col ->
                canvas.drawText(
                    trimTextToWidth(col.title, colHeaderTextPaint, col.width - 6f),
                    x,
                    y + 13.5f,
                    colHeaderTextPaint
                )
                x += col.width
            }
            y += 20f

            if (rows.isEmpty()) {
                canvas.drawText("Tidak ada data untuk dilaporkan.", MARGIN_X + 6f, y + 16f, cellPaint)
            } else {
                var stripe = false
                while (rowIndex < rows.size && y + rowHeight <= PAGE_HEIGHT - MARGIN_BOTTOM - 14f) {
                    if (stripe) {
                        canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + rowHeight, stripePaint)
                    }
                    val row = rows[rowIndex]
                    var cellX = MARGIN_X + 4f
                    columns.forEachIndexed { colIdx, col ->
                        val valText = row.getOrNull(colIdx).orEmpty()
                        canvas.drawText(
                            trimTextToWidth(valText, cellPaint, col.width - 6f),
                            cellX,
                            y + 13.5f,
                            cellPaint
                        )
                        cellX += col.width
                    }
                    canvas.drawLine(MARGIN_X, y + rowHeight, PAGE_WIDTH - MARGIN_X, y + rowHeight, linePaint)
                    y += rowHeight
                    stripe = !stripe
                    rowIndex++
                }
            }

            canvas.drawText(
                "$PHARMACY_BRAND_NAME • Halaman $pageNumber",
                MARGIN_X,
                PAGE_HEIGHT - 18f,
                footerPaint
            )

            document.finishPage(page)
            pageNumber++
        } while (rowIndex < rows.size)

        FileOutputStream(file).use { out ->
            document.writeTo(out)
        }
        document.close()
    }

    fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun createShareFileIntent(context: Context, file: File, mimeType: String, chooserTitle: String): Intent {
        val uri = getShareUri(context, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$PHARMACY_BRAND_NAME — ${file.name}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle)
    }

    fun copyFileToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean {
        return try {
            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } != null
        } catch (_: Exception) {
            false
        }
    }
}
