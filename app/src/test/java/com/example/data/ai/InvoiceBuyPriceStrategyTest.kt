package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceBuyPriceStrategyTest {

    @Test
    fun resolveMergedBuyPrice_handlesZeroAndAllStrategies() {
        // New medicine with no previous price always takes incoming
        assertEquals(
            12_000L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(0L, 0, 12_000L, 10, InvoiceBuyPriceStrategy.HIGHEST)
        )
        // Missing incoming price preserves existing
        assertEquals(
            15_000L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(15_000L, 5, 0L, 10, InvoiceBuyPriceStrategy.LATEST)
        )

        // Promo PBF discount lowers incoming price from 15_000 to 12_000
        assertEquals(
            12_000L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(15_000L, 10, 12_000L, 10, InvoiceBuyPriceStrategy.LATEST)
        )
        assertEquals(
            15_000L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(15_000L, 10, 12_000L, 10, InvoiceBuyPriceStrategy.HIGHEST)
        )
        // Weighted average: (15_000 * 10 + 12_000 * 20) / 30 = 390_000 / 30 = 13_000
        assertEquals(
            13_000L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(15_000L, 10, 12_000L, 20, InvoiceBuyPriceStrategy.WEIGHTED_AVERAGE)
        )
        // When both stock counts are zero, falls back to simple midpoint
        assertEquals(
            13_500L,
            InvoiceIntelligenceHelper.resolveMergedBuyPrice(15_000L, 0, 12_000L, 0, InvoiceBuyPriceStrategy.WEIGHTED_AVERAGE)
        )
    }

    @Test
    fun compareBuyPrices_flagsLowerPromoAndSignificantRise() {
        assertNull(
            InvoiceIntelligenceHelper.compareBuyPrices(0L, 5, 10_000L, 5, InvoiceBuyPriceStrategy.HIGHEST)
        )

        val lower = InvoiceIntelligenceHelper.compareBuyPrices(
            existingBuyPrice = 20_000L,
            existingStock = 10,
            incomingBuyPrice = 16_000L,
            incomingQty = 10,
            strategy = InvoiceBuyPriceStrategy.HIGHEST
        )
        assertNotNull(lower)
        assertTrue(lower!!.hasDifference)
        assertTrue(lower.isLowerThanExisting)
        assertFalse(lower.isSignificantRise)
        assertEquals(20_000L, lower.resolvedPrice)
        assertEquals(-20.0, lower.deltaPercent, 0.01)

        val rise = InvoiceIntelligenceHelper.compareBuyPrices(
            existingBuyPrice = 10_000L,
            existingStock = 10,
            incomingBuyPrice = 12_000L,
            incomingQty = 10,
            strategy = InvoiceBuyPriceStrategy.HIGHEST
        )
        assertNotNull(rise)
        assertTrue(rise!!.hasDifference)
        assertFalse(rise.isLowerThanExisting)
        assertTrue(rise.isSignificantRise)
        assertEquals(12_000L, rise.resolvedPrice)
        assertEquals(20.0, rise.deltaPercent, 0.01)

        val unchanged = InvoiceIntelligenceHelper.compareBuyPrices(
            existingBuyPrice = 10_000L,
            existingStock = 10,
            incomingBuyPrice = 10_010L,
            incomingQty = 10,
            strategy = InvoiceBuyPriceStrategy.LATEST
        )
        assertNotNull(unchanged)
        assertFalse(unchanged!!.hasDifference)
    }
}
