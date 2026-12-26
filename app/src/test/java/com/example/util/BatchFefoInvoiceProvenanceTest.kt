package com.example.util

import com.example.data.remote.InvoiceArchiveLine
import com.example.data.remote.InvoiceArchiveRecord
import com.example.data.remote.Medicine
import com.example.data.remote.MedicineBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchFefoInvoiceProvenanceTest {

    @Test
    fun addStockToBatches_preservesInvoiceProvenanceAndOmitsBlankKeys() {
        val med = Medicine(
            id = "m1",
            name = "Paracetamol 500mg",
            supplierName = "PT Kimia Farma Trading",
            buyPrice = 25000L,
            stock = 5,
            batchNumber = "PCM-01",
            expiryDateMillis = 1_800_000_000_000L,
            batches = listOf(
                MedicineBatch(
                    batchNumber = "PCM-01",
                    expiryDateMillis = 1_800_000_000_000L,
                    stock = 5,
                    supplierName = "PT Kimia Farma Trading",
                    buyPrice = 25000L
                )
            )
        )

        val updated = BatchFefoHelper.addStockToBatches(
            medicine = med,
            addQty = 10,
            incomingBatchNumber = "PCM-02",
            incomingExpiryMillis = 1_820_000_000_000L,
            incomingSupplierName = "PT Enseval Putera",
            incomingBuyPrice = 26500L,
            incomingInvoiceNumber = "INV-2026-088",
            incomingInvoiceDateIso = "2026-11-15",
            incomingDueDateIso = "2026-12-15"
        )

        val mapList = BatchFefoHelper.toFirestoreBatchList(updated.batches)
        assertEquals(2, mapList.size)

        // Legacy batch without invoice fields omits optional keys
        val legacyMap = mapList.first { it["batchNumber"] == "PCM-01" }
        assertFalse(legacyMap.containsKey("invoiceNumber"))
        assertFalse(legacyMap.containsKey("invoiceDateIso"))
        assertFalse(legacyMap.containsKey("dueDateIso"))

        // New batch stores full invoice provenance
        val newMap = mapList.first { it["batchNumber"] == "PCM-02" }
        assertEquals("INV-2026-088", newMap["invoiceNumber"])
        assertEquals("2026-11-15", newMap["invoiceDateIso"])
        assertEquals("2026-12-15", newMap["dueDateIso"])
    }

    @Test
    fun provenanceHelper_prefersBatchFieldsAndFallsBackToArchive() {
        val batchWithFields = MedicineBatch(
            batchNumber = "B-NEW",
            expiryDateMillis = 1_820_000_000_000L,
            stock = 4,
            supplierName = "PT Enseval",
            invoiceNumber = "INV-NEW",
            invoiceDateIso = "2026-12-01",
            dueDateIso = "2026-12-31"
        )
        val legacyBatch = MedicineBatch(
            batchNumber = "B-OLD",
            expiryDateMillis = 1_800_000_000_000L,
            stock = 3,
            supplierName = "PT Enseval"
        )
        val archive = InvoiceArchiveRecord(
            id = "arc1",
            invoiceNumber = "INV-OLD-ARCHIVE",
            supplierName = "PT Enseval",
            invoiceDateIso = "2026-10-05",
            dueDateIso = "2026-11-04",
            items = listOf(
                InvoiceArchiveLine(
                    medicineName = "Amoxicillin 500mg",
                    batchNumber = "B-OLD",
                    quantity = 3,
                    buyPrice = 30000L,
                    hnaPerUnit = 33000L,
                    discountPercent = 10.0
                )
            )
        )
        val entries = listOf(MatchedInvoiceSourceEntry(archive = archive, line = archive.items.first()))

        val direct = PbfInvoiceProvenanceHelper.resolveForBatch(batchWithFields, entries)
        assertNotNull(direct)
        assertEquals("INV-NEW", direct!!.invoiceNumber)
        assertEquals("2026-12-01", direct.invoiceDateIso)
        assertTrue(direct.formattedCompactBadge().contains("INV-NEW"))

        val fallback = PbfInvoiceProvenanceHelper.resolveForBatch(legacyBatch, entries)
        assertNotNull(fallback)
        assertEquals("INV-OLD-ARCHIVE", fallback!!.invoiceNumber)
        assertEquals("2026-10-05", fallback.invoiceDateIso)
        assertEquals("2026-11-04", fallback.dueDateIso)
    }

    @Test
    fun formatIsoDateShort_formatsIndonesianShortDate() {
        val formatted = Formatters.formatIsoDateShort("2026-12-05")
        assertTrue("Expected 05 Des 2026, got $formatted", formatted.startsWith("05") && formatted.endsWith("2026"))
        assertEquals("", Formatters.formatIsoDateShort(""))
        assertEquals("", Formatters.formatIsoDateShort("null"))
    }
}
