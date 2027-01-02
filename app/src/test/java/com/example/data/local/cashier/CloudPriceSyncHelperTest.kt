package com.example.data.local.cashier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudPriceSyncHelperTest {

    private fun sampleProduct(
        medicineId: String = "med_001",
        name: String = "Paracetamol 500mg",
        buyPrice: Long = 10_000L,
        sellPrice: Long = 0L,
        hasCustomSellPrice: Boolean = false,
        buyDiscountPercent: Double = 0.0,
        includeTax11: Boolean = true,
        marginPercent: Double = 10.0,
        unitsPerPack: Int = 1,
        retailUnitName: String = "Strip",
        retailSellPrice: Long = 0L,
        hasCustomRetailPrice: Boolean = false
    ) = CashierProduct(
        medicineId = medicineId,
        barcode = "8991234567890",
        name = name,
        genericName = "Paracetamol",
        category = "Analgesik",
        unit = "Box",
        buyPrice = buyPrice,
        sellPrice = sellPrice,
        hasCustomSellPrice = hasCustomSellPrice,
        warehouseStock = 25,
        pendingSoldQty = 0,
        manufacturer = "Kimia Farma",
        rackLocation = "A1",
        buyDiscountPercent = buyDiscountPercent,
        includeTax11 = includeTax11,
        marginPercent = marginPercent,
        unitsPerPack = unitsPerPack,
        retailUnitName = retailUnitName,
        retailSellPrice = retailSellPrice,
        hasCustomRetailPrice = hasCustomRetailPrice
    )

    @Test
    fun batchSize_isWithinFirestoreLimitAndExactly400() {
        assertEquals(400, CashierCalculations.PRICE_SYNC_BATCH_SIZE)
        assertTrue(CashierCalculations.PRICE_SYNC_BATCH_SIZE < 500)
    }

    @Test
    fun resolveFinalPricing_formulaWithDiscountTaxMarginAndRounding() {
        // 10,000 - 10% = 9,000; +11% PPN = 9,990; +10% margin = 10,989 -> round up Rp 500 = 11,000
        val product = sampleProduct(
            buyPrice = 10_000L,
            sellPrice = 0L,
            hasCustomSellPrice = false,
            buyDiscountPercent = 10.0,
            includeTax11 = true,
            marginPercent = 10.0,
            unitsPerPack = 10,
            retailUnitName = "Strip"
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        assertEquals("med_001", resolved.medicineId)
        assertEquals(11_000L, resolved.sellPrice)
        // 11,000 / 10 = 1,100 -> round up Rp 500 = 1,500
        assertEquals(1_500L, resolved.retailSellPrice)
        assertEquals(10.0, resolved.marginPercent, 0.0001)
    }

    @Test
    fun resolveFinalPricing_customPackAndRetailPricesAreRoundedUpTo500() {
        val product = sampleProduct(
            buyPrice = 10_000L,
            sellPrice = 14_210L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 1_610L,
            hasCustomRetailPrice = true,
            marginPercent = 15.0
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        assertEquals(14_500L, resolved.sellPrice)
        assertEquals(2_000L, resolved.retailSellPrice)
        assertEquals(15.0, resolved.marginPercent, 0.0001)
    }

    @Test
    fun resolveFinalPricing_noRetailOptionFallsBackToPackPrice() {
        val product = sampleProduct(
            buyPrice = 20_000L,
            includeTax11 = false,
            marginPercent = 20.0,
            unitsPerPack = 1,
            retailSellPrice = 0L
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        // 20,000 + 20% = 24,000 (already multiple of 500)
        assertEquals(24_000L, resolved.sellPrice)
        assertEquals(24_000L, resolved.retailSellPrice)
    }

    @Test
    fun resolveFinalPricing_nonZeroPackNeverSendsZeroRetailWhenAutoCalculated() {
        val product = sampleProduct(
            buyPrice = 15_000L,
            sellPrice = 0L,
            hasCustomSellPrice = false,
            includeTax11 = true,
            marginPercent = 10.0,
            unitsPerPack = 5,
            retailUnitName = "Strip",
            retailSellPrice = 0L,
            hasCustomRetailPrice = false
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        assertTrue(resolved.sellPrice > 0L)
        assertTrue(resolved.retailSellPrice > 0L)
        assertEquals(0L, resolved.sellPrice % 500L)
        assertEquals(0L, resolved.retailSellPrice % 500L)
    }

    @Test
    fun resolveFinalPricing_matchesCashierProductEffectivePrices100Percent() {
        val product = sampleProduct(
            buyPrice = 37_500L,
            buyDiscountPercent = 7.5,
            includeTax11 = true,
            marginPercent = 12.5,
            unitsPerPack = 12,
            retailUnitName = "Tablet"
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        assertEquals(product.effectiveUnitPrice, resolved.sellPrice)
        assertEquals(product.effectiveRetailPrice, resolved.retailSellPrice)
    }

    @Test
    fun resolveFinalPricing_nonFiniteMarginFallsBackToDefault() {
        val product = sampleProduct(
            buyPrice = 10_000L,
            includeTax11 = false,
            marginPercent = Double.NaN
        )

        val resolved = CashierCalculations.resolveFinalPricingForCloud(product)

        assertEquals(CashierCalculations.DEFAULT_MARGIN_PERCENT, resolved.marginPercent, 0.0001)
        assertEquals(11_000L, resolved.sellPrice)
    }
}
