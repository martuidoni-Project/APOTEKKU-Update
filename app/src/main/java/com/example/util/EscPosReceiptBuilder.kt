package com.example.util

import com.example.data.local.cashier.CashierSaleRecord
import java.io.ByteArrayOutputStream

enum class ThermalPaperWidth(
    val storageKey: String,
    val label: String,
    val charsPerLine: Int
) {
    MM_58("58mm", "58 mm", 32),
    MM_80("80mm", "80 mm", 48);

    companion object {
        fun fromStorageKey(raw: String?): ThermalPaperWidth =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: MM_58
    }
}

/**
 * Pure Kotlin ESC/POS receipt command builder compatible with Classic Bluetooth
 * thermal printers such as VSC (58 mm / 80 mm), RPP02N, MPT-II, and Epson-compatible models.
 */
object EscPosReceiptBuilder {

    // Standard ESC/POS command sequences
    private val CMD_INIT = byteArrayOf(0x1B, 0x40)
    private val CMD_ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val CMD_ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    private val CMD_BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    private val CMD_BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    private val CMD_DOUBLE_HEIGHT = byteArrayOf(0x1D, 0x21, 0x01)
    private val CMD_NORMAL_SIZE = byteArrayOf(0x1D, 0x21, 0x00)
    private val CMD_PARTIAL_CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

    private const val DEFAULT_PHARMACY_NAME = "Apotek Firdaus Farma"

    fun buildReceiptBytes(
        pharmacyName: String,
        sale: CashierSaleRecord,
        paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
        feedLines: Int = 4,
        autoCut: Boolean = false
    ): ByteArray {
        val width = paperWidth.charsPerLine
        val divider = "-".repeat(width)
        val safePharmacy = sanitizeAscii(pharmacyName.ifBlank { DEFAULT_PHARMACY_NAME })

        return ByteArrayOutputStream().apply {
            write(CMD_INIT)

            // Header (centered, bold, double height)
            write(CMD_ALIGN_CENTER)
            write(CMD_BOLD_ON)
            write(CMD_DOUBLE_HEIGHT)
            wrapText(safePharmacy, width).forEach { writeLine(it) }
            write(CMD_NORMAL_SIZE)
            write(CMD_BOLD_OFF)
            writeLine("Struk Penjualan")
            writeLine(divider)

            // Transaction metadata
            write(CMD_ALIGN_LEFT)
            writeLine(twoColumnLine("No. Struk", sanitizeAscii(sale.receiptNumber), width))
            writeLine(twoColumnLine("Tanggal", sanitizeAscii(Formatters.formatDateTime(sale.createdAtMillis)), width))
            writeLine(twoColumnLine("Kasir", sanitizeAscii(sale.cashierName.ifBlank { "-" }), width))
            writeLine(twoColumnLine("Metode", sanitizeAscii(sale.paymentMethod.label), width))
            writeLine(divider)

            // Items
            sale.items.forEach { item ->
                val itemName = sanitizeAscii(item.name.ifBlank { "Obat" })
                wrapText(itemName, width).forEach { writeLine(it) }

                val modeSuffix = if (item.isRetail) " (eceran)" else ""
                val unitLabel = sanitizeAscii(item.unit.ifBlank { "Unit" })
                val leftExpr = "  ${item.quantity} $unitLabel$modeSuffix x ${Formatters.formatRupiah(item.unitPrice)}"
                val rightTotal = sanitizeAscii(Formatters.formatRupiah(item.lineTotal))
                formatItemAmountLines(leftExpr, rightTotal, width).forEach { writeLine(it) }
            }
            writeLine(divider)

            // Totals
            writeLine(twoColumnLine("Subtotal", sanitizeAscii(Formatters.formatRupiah(sale.subtotal)), width))
            if (sale.discountAmount > 0L) {
                writeLine(twoColumnLine("Diskon", "-" + sanitizeAscii(Formatters.formatRupiah(sale.discountAmount)), width))
            }

            write(CMD_BOLD_ON)
            writeLine(twoColumnLine("TOTAL", sanitizeAscii(Formatters.formatRupiah(sale.totalAmount)), width))
            write(CMD_BOLD_OFF)

            if (sale.paymentMethod.isCash) {
                writeLine(twoColumnLine("Bayar", sanitizeAscii(Formatters.formatRupiah(sale.amountPaid)), width))
                writeLine(twoColumnLine("Kembali", sanitizeAscii(Formatters.formatRupiah(sale.changeAmount)), width))
            }

            if (sale.note.isNotBlank()) {
                writeLine(divider)
                wrapText("Catatan: ${sanitizeAscii(sale.note)}", width).forEach { writeLine(it) }
            }

            val statusText = if (sale.synced) "Terkirim ke gudang" else "Offline (tunggu tutup kasir)"
            writeLine(divider)
            write(CMD_ALIGN_CENTER)
            wrapText("Status: $statusText", width).forEach { writeLine(it) }
            writeLine("Terima kasih,")
            writeLine("semoga lekas sembuh.")

            repeat(feedLines.coerceIn(1, 8)) { write('\n'.code) }
            if (autoCut) {
                write(CMD_PARTIAL_CUT)
            }
        }.toByteArray()
    }

    fun buildTestPrintBytes(
        pharmacyName: String,
        printerName: String,
        paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
        feedLines: Int = 3,
        autoCut: Boolean = false
    ): ByteArray {
        val width = paperWidth.charsPerLine
        val divider = "-".repeat(width)
        val safePharmacy = sanitizeAscii(pharmacyName.ifBlank { DEFAULT_PHARMACY_NAME })
        val safePrinter = sanitizeAscii(printerName.ifBlank { "Printer Bluetooth" })

        return ByteArrayOutputStream().apply {
            write(CMD_INIT)
            write(CMD_ALIGN_CENTER)
            write(CMD_BOLD_ON)
            write(CMD_DOUBLE_HEIGHT)
            wrapText(safePharmacy, width).forEach { writeLine(it) }
            write(CMD_NORMAL_SIZE)
            write(CMD_BOLD_OFF)
            writeLine("TES CETAK PRINTER")
            writeLine(divider)

            write(CMD_ALIGN_LEFT)
            writeLine(twoColumnLine("Printer", safePrinter, width))
            writeLine(twoColumnLine("Kertas", paperWidth.label, width))
            writeLine(twoColumnLine("Lebar", "$width karakter", width))
            writeLine(divider)
            write(CMD_ALIGN_CENTER)
            writeLine("Koneksi Bluetooth berhasil!")
            writeLine("Printer siap mencetak struk.")

            repeat(feedLines.coerceIn(1, 8)) { write('\n'.code) }
            if (autoCut) {
                write(CMD_PARTIAL_CUT)
            }
        }.toByteArray()
    }

    /**
     * Generates plain ASCII receipt lines matching the exact thermal paper column width.
     * Useful for testing layout wrapping without parsing raw ESC/POS control bytes.
     */
    fun buildReceiptTextLines(
        pharmacyName: String,
        sale: CashierSaleRecord,
        paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58
    ): List<String> {
        val width = paperWidth.charsPerLine
        val divider = "-".repeat(width)
        val lines = mutableListOf<String>()

        lines.addAll(wrapText(sanitizeAscii(pharmacyName.ifBlank { DEFAULT_PHARMACY_NAME }), width))
        lines.add("Struk Penjualan")
        lines.add(divider)
        lines.add(twoColumnLine("No. Struk", sanitizeAscii(sale.receiptNumber), width))
        lines.add(twoColumnLine("Tanggal", sanitizeAscii(Formatters.formatDateTime(sale.createdAtMillis)), width))
        lines.add(twoColumnLine("Kasir", sanitizeAscii(sale.cashierName.ifBlank { "-" }), width))
        lines.add(twoColumnLine("Metode", sanitizeAscii(sale.paymentMethod.label), width))
        lines.add(divider)

        sale.items.forEach { item ->
            val itemName = sanitizeAscii(item.name.ifBlank { "Obat" })
            lines.addAll(wrapText(itemName, width))
            val modeSuffix = if (item.isRetail) " (eceran)" else ""
            val unitLabel = sanitizeAscii(item.unit.ifBlank { "Unit" })
            val leftExpr = "  ${item.quantity} $unitLabel$modeSuffix x ${Formatters.formatRupiah(item.unitPrice)}"
            val rightTotal = sanitizeAscii(Formatters.formatRupiah(item.lineTotal))
            lines.addAll(formatItemAmountLines(leftExpr, rightTotal, width))
        }

        lines.add(divider)
        lines.add(twoColumnLine("Subtotal", sanitizeAscii(Formatters.formatRupiah(sale.subtotal)), width))
        if (sale.discountAmount > 0L) {
            lines.add(twoColumnLine("Diskon", "-" + sanitizeAscii(Formatters.formatRupiah(sale.discountAmount)), width))
        }
        lines.add(twoColumnLine("TOTAL", sanitizeAscii(Formatters.formatRupiah(sale.totalAmount)), width))
        if (sale.paymentMethod.isCash) {
            lines.add(twoColumnLine("Bayar", sanitizeAscii(Formatters.formatRupiah(sale.amountPaid)), width))
            lines.add(twoColumnLine("Kembali", sanitizeAscii(Formatters.formatRupiah(sale.changeAmount)), width))
        }
        if (sale.note.isNotBlank()) {
            lines.add(divider)
            lines.addAll(wrapText("Catatan: ${sanitizeAscii(sale.note)}", width))
        }
        lines.add(divider)
        val statusText = if (sale.synced) "Terkirim ke gudang" else "Offline (tunggu tutup kasir)"
        lines.addAll(wrapText("Status: $statusText", width))
        lines.add("Terima kasih,")
        lines.add("semoga lekas sembuh.")
        return lines
    }

    internal fun formatItemAmountLines(left: String, right: String, width: Int): List<String> {
        val safeLeft = sanitizeAscii(left)
        val safeRight = sanitizeAscii(right)
        if (safeLeft.length + 1 + safeRight.length <= width) {
            return listOf(twoColumnLine(safeLeft, safeRight, width))
        }
        val wrappedLeft = wrapText(safeLeft, width)
        val rightAligned = if (safeRight.length >= width) safeRight.take(width) else safeRight.padStart(width)
        return wrappedLeft + rightAligned
    }

    internal fun twoColumnLine(left: String, right: String, width: Int): String {
        val safeLeft = sanitizeAscii(left)
        val safeRight = sanitizeAscii(right)
        if (width <= 0) return ""
        if (safeRight.length >= width) {
            return safeRight.take(width)
        }
        val maxLeft = (width - safeRight.length - 1).coerceAtLeast(0)
        val clippedLeft = if (safeLeft.length > maxLeft) safeLeft.take(maxLeft) else safeLeft
        val spaces = (width - clippedLeft.length - safeRight.length).coerceAtLeast(1)
        return clippedLeft + " ".repeat(spaces) + safeRight
    }

    internal fun wrapText(text: String, width: Int): List<String> {
        val cleaned = sanitizeAscii(text).trim()
        if (cleaned.isEmpty()) return listOf("")
        if (width <= 0) return listOf(cleaned)

        val result = mutableListOf<String>()
        val words = cleaned.split(Regex("\\s+"))
        var current = StringBuilder()

        for (word in words) {
            if (word.length > width) {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current = StringBuilder()
                }
                var index = 0
                while (index < word.length) {
                    val end = (index + width).coerceAtMost(word.length)
                    result.add(word.substring(index, end))
                    index = end
                }
            } else if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= width) {
                current.append(' ').append(word)
            } else {
                result.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }

    internal fun sanitizeAscii(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '\u2022', '\u00B7' -> sb.append('-') // bullet -> dash
                '\u2013', '\u2014', '\u2212' -> sb.append('-') // en/em/minus -> dash
                '\u00D7' -> sb.append('x') // multiplication sign -> x
                '\u2018', '\u2019' -> sb.append('\'')
                '\u201C', '\u201D' -> sb.append('"')
                '\u2026' -> sb.append("...")
                '\u00A0' -> sb.append(' ')
                '\r', '\n', '\t' -> sb.append(' ')
                else -> {
                    if (ch.code in 32..126) {
                        sb.append(ch)
                    } else if (ch.code > 127) {
                        sb.append('?')
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun ByteArrayOutputStream.writeLine(text: String) {
        write(sanitizeAscii(text).toByteArray(Charsets.US_ASCII))
        write('\n'.code)
    }
}
