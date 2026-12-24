package com.example.data.local.cashier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CashierCalculationsTest {

    @Test
    fun suggestSellPrice_appliesDiscountThenTax11ThenMargin10AndRoundsUpTo500() {
        assertEquals(0L, CashierCalculations.suggestSellPrice(0L))
        assertEquals(0L, CashierCalculations.suggestSellPrice(-1_000L))

        // Direct cash rounding examples (nearest Rp 500 up)
        assertEquals(0L, CashierCalculations.roundUpToCashStep(0L))
        assertEquals(15_000L, CashierCalculations.roundUpToCashStep(14_855L))
        assertEquals(14_500L, CashierCalculations.roundUpToCashStep(14_210L))
        assertEquals(14_500L, CashierCalculations.roundUpToCashStep(14_500L))
        assertEquals(15_000L, CashierCalculations.roundUpToCashStep(15_000L))
        assertEquals(500L, CashierCalculations.roundUpToCashStep(120L))

        // Default: 10_000 -> +11% PPN (11_100) -> +10% margin (12_210 raw) -> rounded to 12_500
        assertEquals(12_500L, CashierCalculations.suggestSellPrice(10_000L))

        // With 10% discount: 10_000 -> 9_000 -> +11% PPN (9_990) -> +10% margin (10_989 raw) -> rounded to 11_000
        val discountedBreakdown = CashierCalculations.computePriceBreakdown(
            buyPrice = 10_000L,
            discountPercent = 10.0,
            includeTax11 = true,
            marginPercent = 10.0
        )
        assertEquals(10_000L, discountedBreakdown.baseBuyPrice)
        assertEquals(1_000L, discountedBreakdown.discountAmount)
        assertEquals(9_000L, discountedBreakdown.afterDiscount)
        assertEquals(990L, discountedBreakdown.taxAmount)
        assertEquals(9_990L, discountedBreakdown.afterTax)
        assertEquals(999L, discountedBreakdown.marginAmount)
        assertEquals(10_989L, discountedBreakdown.rawFinalPrice)
        assertEquals(11L, discountedBreakdown.roundingAdjustment)
        assertEquals(11_000L, discountedBreakdown.finalPrice)

        // Without PPN: 10_000 -> +10% margin (11_000 exact, no rounding needed)
        assertEquals(
            11_000L,
            CashierCalculations.suggestSellPrice(10_000L, discountPercent = 0.0, includeTax11 = false, marginPercent = 10.0)
        )

        // Retail unit price split (12_500 / 10 = 1_250 raw -> 1_500 rounded)
        assertEquals(1_500L, CashierCalculations.suggestRetailPrice(12_500L, 10))
        assertEquals(0L, CashierCalculations.suggestRetailPrice(0L, 10))

        // Custom/legacy warehouse price 14_855 automatically displays as 15_000 in Kasir
        val product = CashierProduct(
            medicineId = "m_round",
            barcode = "",
            name = "Obat Uji",
            genericName = "",
            category = "Bebas",
            unit = "Box",
            buyPrice = 12_000L,
            sellPrice = 14_855L,
            hasCustomSellPrice = true,
            warehouseStock = 10,
            pendingSoldQty = 0,
            manufacturer = "",
            rackLocation = "",
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 1_485L,
            hasCustomRetailPrice = true
        )
        assertEquals(15_000L, product.effectiveUnitPrice)
        assertEquals(1_500L, product.effectiveRetailPrice)
    }

    @Test
    fun subtotalTotalAndChange_clampNegativeValuesSafely() {
        val cart = listOf(
            CashierCartItem("m1", "111", "Paracetamol", "Strip", 5_000L, 3, 10, isRetail = true, unitsPerPack = 10),
            CashierCartItem("m2", "222", "Amoxicillin", "Box", 12_000L, 2, 5, isRetail = false, unitsPerPack = 1)
        )
        val subtotal = CashierCalculations.calculateSubtotal(cart)
        assertEquals(39_000L, subtotal)
        assertEquals(34_000L, CashierCalculations.calculateTotal(subtotal, 5_000L))
        assertEquals(0L, CashierCalculations.calculateTotal(subtotal, 99_000L))
        assertEquals(subtotal, CashierCalculations.calculateTotal(subtotal, -1_000L))
        assertEquals(16_000L, CashierCalculations.calculateChange(34_000L, 50_000L))
        assertEquals(0L, CashierCalculations.calculateChange(34_000L, 20_000L))
    }

    @Test
    fun pendingSoldByMedicine_ignoresSyncedSalesAndAggregatesQuantities() {
        val sales = listOf(
            sampleSale(
                id = "s1",
                synced = false,
                method = CashierPaymentMethod.CASH,
                total = 25_000L,
                items = listOf(
                    CashierSaleItem("med_a", "Obat A", "Box", 10_000L, 2),
                    CashierSaleItem("med_b", "Obat B", "Botol", 5_000L, 1)
                )
            ),
            sampleSale(
                id = "s2",
                synced = false,
                method = CashierPaymentMethod.QRIS,
                total = 30_000L,
                items = listOf(
                    CashierSaleItem("med_a", "Obat A", "Box", 10_000L, 3)
                )
            ),
            sampleSale(
                id = "s3",
                synced = true,
                method = CashierPaymentMethod.CASH,
                total = 50_000L,
                items = listOf(
                    CashierSaleItem("med_a", "Obat A", "Box", 10_000L, 5)
                )
            )
        )
        val aggregated = CashierCalculations.pendingSoldByMedicine(sales)
        assertEquals(mapOf("med_a" to 5, "med_b" to 1), aggregated)

        val summary = CashierCalculations.buildShiftSummary(sales)
        assertEquals(2, summary.pendingCount)
        assertEquals(6, summary.pendingUnits)
        assertEquals(55_000L, summary.pendingRevenue)
        assertEquals(25_000L, summary.cashRevenue)
        assertEquals(30_000L, summary.nonCashRevenue)
        assertEquals(2, summary.distinctSkuCount)
    }

    @Test
    fun retailAndBoxMixedSales_deductWholeBoxesWithRemainder() {
        val sales = listOf(
            sampleSale(
                id = "s1",
                synced = false,
                method = CashierPaymentMethod.CASH,
                total = 20_000L,
                items = listOf(
                    CashierSaleItem("med_a", "Paracetamol", "Box", 12_210L, 1, isRetail = false, unitsPerPack = 10),
                    CashierSaleItem("med_a", "Paracetamol", "Strip", 1_221L, 3, isRetail = true, unitsPerPack = 10)
                )
            ),
            sampleSale(
                id = "s2",
                synced = false,
                method = CashierPaymentMethod.QRIS,
                total = 4_884L,
                items = listOf(
                    CashierSaleItem("med_a", "Paracetamol", "Strip", 1_221L, 4, isRetail = true, unitsPerPack = 10)
                )
            )
        )
        // 1 Box (10) + 3 Strip + 4 Strip = 17 Strip -> ceil(17 / 10) = 2 Box, remainder 3 Strip
        val previews = CashierCalculations.buildDeductionPreviews(sales)
        assertEquals(1, previews.size)
        val preview = previews.first()
        assertEquals("med_a", preview.medicineId)
        assertEquals(2, preview.warehouseUnitsToDeduct)
        assertEquals(1, preview.soldPackCount)
        assertEquals(7, preview.soldRetailCount)
        assertEquals(3, preview.openedBoxRemainder)

        assertEquals(mapOf("med_a" to 2), CashierCalculations.pendingSoldByMedicine(sales))
        assertEquals(mapOf("med_a" to 17), CashierCalculations.pendingSoldBaseUnitsByMedicine(sales))
    }

    @Test
    fun aggregateDeductionsForSync_chunksOver70DistinctSkus() {
        val items = (1..155).map { idx ->
            CashierSaleItem("med_$idx", "Obat $idx", "Strip", 1_000L, 1)
        }
        val sales = listOf(
            sampleSale("s1", synced = false, method = CashierPaymentMethod.CASH, total = 155_000L, items = items)
        )
        val chunks = CashierCalculations.aggregateDeductionsForSync(sales)
        assertEquals(3, chunks.size)
        assertEquals(70, chunks[0].size)
        assertEquals(70, chunks[1].size)
        assertEquals(15, chunks[2].size)
        assertTrue(CashierCalculations.aggregateDeductionsForSync(emptyList()).isEmpty())
    }

    @Test
    fun quickCashSuggestions_alwaysIncludesExactAmountAndAtMostFourOptions() {
        assertTrue(CashierCalculations.quickCashSuggestions(0L).isEmpty())
        val suggestions = CashierCalculations.quickCashSuggestions(17_500L)
        assertEquals(17_500L, suggestions.first())
        assertTrue(suggestions.size in 2..4)
        assertTrue(suggestions.contains(20_000L))
        assertTrue(suggestions.contains(50_000L))
        assertTrue(suggestions.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun formatReceiptText_includesRetailLabelAndOfflineStatus() {
        val sale = sampleSale(
            id = "s1",
            synced = false,
            method = CashierPaymentMethod.CASH,
            total = 22_000L,
            discount = 3_000L,
            paid = 50_000L,
            change = 28_000L,
            note = "Resep dokter",
            items = listOf(
                CashierSaleItem("m1", "Paracetamol 500mg", "Strip", 1_221L, 2, isRetail = true, unitsPerPack = 10)
            )
        )
        val text = CashierCalculations.formatReceiptText("Apotek Firdaus Farma", sale)
        assertTrue(text.contains("Apotek Firdaus Farma"))
        assertTrue(text.contains("KSR-001"))
        assertTrue(text.contains("Paracetamol 500mg"))
        assertTrue(text.contains("(eceran)"))
        assertTrue(text.contains("Diskon"))
        assertTrue(text.contains("Kembali"))
        assertTrue(text.contains("Resep dokter"))
        assertTrue(text.contains("Offline (menunggu tutup kasir)"))

        val syncedText = CashierCalculations.formatReceiptText("Apotek Firdaus Farma", sale.copy(synced = true))
        assertTrue(syncedText.contains("Terkirim ke gudang"))
    }

    @Test
    fun pbfDiscountStatus_formatsAllThreeBadgeLabels() {
        assertEquals("Sudah Diskon 10%", PbfDiscountStatus.DISCOUNTED.badgeText(10.0))
        assertEquals("Sudah Diskon 7.5%", PbfDiscountStatus.DISCOUNTED.badgeText(7.5))
        assertEquals("Sudah Diskon", PbfDiscountStatus.DISCOUNTED.badgeText(0.0))
        assertEquals("Tanpa Diskon (0%)", PbfDiscountStatus.NO_DISCOUNT.badgeText(0.0))
        assertEquals("Diskon: Belum Tercatat", PbfDiscountStatus.UNRECORDED.badgeText(0.0))
        assertEquals(PbfDiscountStatus.DISCOUNTED, PbfDiscountStatus.fromStorageKey("DISCOUNTED"))
        assertEquals(PbfDiscountStatus.NO_DISCOUNT, PbfDiscountStatus.fromStorageKey("NO_DISCOUNT"))
        assertEquals(PbfDiscountStatus.UNRECORDED, PbfDiscountStatus.fromStorageKey("UNKNOWN"))
    }

    private fun sampleSale(
        id: String,
        synced: Boolean,
        method: CashierPaymentMethod,
        total: Long,
        discount: Long = 0L,
        paid: Long = total,
        change: Long = 0L,
        note: String = "",
        items: List<CashierSaleItem>
    ) = CashierSaleRecord(
        id = id,
        warehouseId = "wh_1",
        receiptNumber = "KSR-001",
        createdAtMillis = 1_760_000_000_000L,
        paymentMethod = method,
        subtotal = total + discount,
        discountAmount = discount,
        totalAmount = total,
        amountPaid = paid,
        changeAmount = change,
        note = note,
        cashierName = "Budi",
        items = items,
        synced = synced,
        syncedAtMillis = if (synced) 1_760_000_050_000L else null
    )
}
