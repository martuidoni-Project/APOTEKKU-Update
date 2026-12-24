package com.example.util

import com.example.data.local.cashier.CashierPaymentMethod
import com.example.data.local.cashier.CashierSaleItem
import com.example.data.local.cashier.CashierSaleRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EscPosReceiptBuilderTest {

    private fun sampleCashSale(
        discount: Long = 0L,
        note: String = "",
        synced: Boolean = false
    ) = CashierSaleRecord(
        id = "sale-1",
        warehouseId = "wh-1",
        receiptNumber = "KSR-20261221-001",
        createdAtMillis = 1797849600000L,
        paymentMethod = CashierPaymentMethod.CASH,
        subtotal = 28_500L,
        discountAmount = discount,
        totalAmount = 28_500L - discount,
        amountPaid = 50_000L,
        changeAmount = 50_000L - (28_500L - discount),
        note = note,
        cashierName = "Budi",
        items = listOf(
            CashierSaleItem(
                medicineId = "m-1",
                name = "Paracetamol 500mg Kaplet Generik",
                unit = "Strip",
                unitPrice = 6_000L,
                quantity = 2,
                isRetail = true,
                unitsPerPack = 10
            ),
            CashierSaleItem(
                medicineId = "m-2",
                name = "Vitamin C 500mg",
                unit = "Box",
                unitPrice = 16_500L,
                quantity = 1,
                isRetail = false,
                unitsPerPack = 1
            )
        ),
        synced = synced,
        syncedAtMillis = null
    )

    @Test
    fun receiptBytesStartWithEscInitAndContainAsciiContent() {
        val sale = sampleCashSale(discount = 1_500L, note = "Diminum 3x1 • sesudah makan")
        val bytes = EscPosReceiptBuilder.buildReceiptBytes(
            pharmacyName = "Apotek Firdaus Farma",
            sale = sale,
            paperWidth = ThermalPaperWidth.MM_58,
            feedLines = 3,
            autoCut = false
        )

        assertTrue(bytes.size > 50)
        // ESC @ initialization sequence
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])

        val decoded = String(bytes, Charsets.US_ASCII)
        assertTrue(decoded.contains("Apotek Firdaus Farma"))
        assertTrue(decoded.contains("KSR-20261221-001"))
        assertTrue(decoded.contains("(eceran)"))
        assertTrue(decoded.contains("Diskon"))
        assertTrue(decoded.contains("TOTAL"))
        assertTrue(decoded.contains("Bayar"))
        assertTrue(decoded.contains("Kembali"))
        val normalized = decoded.replace('\n', ' ')
        assertTrue(normalized.contains("Diminum 3x1 - sesudah makan"))
    }

    @Test
    fun all58mmReceiptLinesFitWithin32Columns() {
        val sale = sampleCashSale(
            discount = 2_000L,
            note = "Catatan panjang untuk memastikan pembungkusan kata bekerja dengan rapi di kertas thermal 58mm."
        )
        val lines = EscPosReceiptBuilder.buildReceiptTextLines(
            pharmacyName = "Apotek Firdaus Farma Cabang Utama Selatan",
            sale = sale,
            paperWidth = ThermalPaperWidth.MM_58
        )

        assertTrue(lines.isNotEmpty())
        lines.forEach { line ->
            assertTrue(
                "Line exceeded 32 columns (${line.length}): '$line'",
                line.length <= 32
            )
        }
        assertTrue(lines.any { it.contains("(eceran)") })
        assertTrue(lines.any { it.startsWith("TOTAL") })
        assertTrue(lines.any { it.startsWith("Bayar") })
        assertTrue(lines.any { it.startsWith("Kembali") })
    }

    @Test
    fun all80mmReceiptLinesFitWithin48ColumnsForNonCash() {
        val qrisSale = sampleCashSale(synced = true).copy(
            paymentMethod = CashierPaymentMethod.QRIS,
            amountPaid = 28_500L,
            changeAmount = 0L
        )
        val lines = EscPosReceiptBuilder.buildReceiptTextLines(
            pharmacyName = "Apotek Firdaus Farma",
            sale = qrisSale,
            paperWidth = ThermalPaperWidth.MM_80
        )

        lines.forEach { line ->
            assertTrue(
                "Line exceeded 48 columns (${line.length}): '$line'",
                line.length <= 48
            )
        }
        assertTrue(lines.any { it.contains("QRIS") })
        assertTrue(lines.any { it.contains("Terkirim ke gudang") })
        assertFalse(lines.any { it.startsWith("Kembali") })
    }

    @Test
    fun autoCutAppendsPartialCutCommandAndTestPrintWorks() {
        val bytes = EscPosReceiptBuilder.buildTestPrintBytes(
            pharmacyName = "Apotek Firdaus Farma",
            printerName = "VSC TM-58V",
            paperWidth = ThermalPaperWidth.MM_58,
            feedLines = 3,
            autoCut = true
        )

        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])
        // Ends with GS V 66 0 (partial cut)
        val n = bytes.size
        assertEquals(0x1D.toByte(), bytes[n - 4])
        assertEquals(0x56.toByte(), bytes[n - 3])
        assertEquals(0x42.toByte(), bytes[n - 2])
        assertEquals(0x00.toByte(), bytes[n - 1])

        val decoded = String(bytes, Charsets.US_ASCII)
        assertTrue(decoded.contains("TES CETAK PRINTER"))
        assertTrue(decoded.contains("VSC TM-58V"))
        assertTrue(decoded.contains("58 mm"))
    }
}
