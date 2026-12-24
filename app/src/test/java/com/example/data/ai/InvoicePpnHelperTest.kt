package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoicePpnHelperTest {

    @Test
    fun applyAndStripPpn_roundTripsAccurately() {
        assertEquals(0L, InvoiceIntelligenceHelper.applyPpnToUnitPrice(0L, includePpn = true))
        assertEquals(10_000L, InvoiceIntelligenceHelper.applyPpnToUnitPrice(10_000L, includePpn = false))
        val withPpn = InvoiceIntelligenceHelper.applyPpnToUnitPrice(10_000L, includePpn = true)
        assertEquals(11_100L, withPpn)
        assertEquals(10_000L, InvoiceIntelligenceHelper.stripPpnFromUnitPrice(withPpn))
    }

    @Test
    fun resolveNetUnitPriceWithMeta_appliesDiscountAndFlagsPrePpnLines() {
        // HNA 10.000, Disc 10% -> Netto 9.000, printed total 18.000 (qty 2, pre-PPN)
        val prePpn = InvoiceIntelligenceHelper.resolveNetUnitPriceWithMeta(
            quantity = 2,
            buyPricePerUnit = 10_000L, // simulates AI copying HNA
            hnaPerUnit = 10_000L,
            discountPercent = 10.0,
            lineTotalPrinted = 18_000L,
            ppnIncludedInLinePrices = false
        )
        assertEquals(9_000L, prePpn.unitPrice)
        assertFalse(prePpn.includesPpn)
    }

    @Test
    fun resolveNetUnitPriceWithMeta_flagsWhenPrintedTotalAlreadyIncludesPpn() {
        // HNA 10.000, Disc 10% -> 9.000, printed total incl. 11% PPN = 19.980 (qty 2 -> 9.990/unit)
        val inclPpn = InvoiceIntelligenceHelper.resolveNetUnitPriceWithMeta(
            quantity = 2,
            buyPricePerUnit = 9_000L,
            hnaPerUnit = 10_000L,
            discountPercent = 10.0,
            lineTotalPrinted = 19_980L,
            ppnIncludedInLinePrices = false
        )
        assertEquals(9_990L, inclPpn.unitPrice)
        assertTrue(inclPpn.includesPpn)

        val explicitlyIncluded = InvoiceIntelligenceHelper.resolveNetUnitPriceWithMeta(
            quantity = 1,
            buyPricePerUnit = 9_990L,
            hnaPerUnit = 10_000L,
            discountPercent = 10.0,
            lineTotalPrinted = 9_990L,
            ppnIncludedInLinePrices = true
        )
        assertEquals(9_990L, explicitlyIncluded.unitPrice)
        assertTrue(explicitlyIncluded.includesPpn)
    }
}
