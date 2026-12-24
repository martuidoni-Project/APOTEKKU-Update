package com.example.data.local.cashier

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.Medicine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CashierCloudSyncMergeTest {

    private lateinit var db: CashierDatabase
    private lateinit var repository: CashierLocalRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CashierDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CashierLocalRepository(db.cashierDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun syncCatalog_cloudPricingAndDiscountTimestamped_overridesLocalCache() = runTest {
        val initial = Medicine(
            id = "med_sync_1",
            warehouseId = "wh_shared",
            name = "Paracetamol 500mg",
            unit = "Box",
            buyPrice = 20000L,
            stock = 10
        )
        repository.syncCatalogFromWarehouse("wh_shared", listOf(initial))
        repository.updateProductPricingAndRetail(
            medicineId = initial.id,
            buyDiscountPercent = 0.0,
            includeTax11 = true,
            marginPercent = 10.0,
            sellPrice = 25000L,
            hasCustomSellPrice = true,
            unitsPerPack = 1,
            retailUnitName = "Strip",
            retailSellPrice = 0L,
            hasCustomRetailPrice = false,
            warehouseId = "wh_shared",
            fallbackMedicine = initial
        )

        // Another phone in the same warehouse updates pricing, retail, and PBF discount on Firestore
        val syncedFromOtherPhone = initial.copy(
            buyPrice = 22000L,
            sellPrice = 32000L,
            hasCustomSellPrice = true,
            buyDiscountPercent = 5.0,
            includeTax11 = true,
            marginPercent = 20.0,
            unitsPerPack = 10,
            retailUnitName = "Lembar",
            retailSellPrice = 3500L,
            hasCustomRetailPrice = true,
            pbfDiscountStatus = "DISCOUNTED",
            pbfDiscountPercent = 5.0,
            pbfHnaPerUnit = 23158L,
            pbfDiscountSupplier = "PT Kimia Farma",
            pbfDiscountUpdatedAtMillis = 1_700_000_001_000L,
            pricingUpdatedAtMillis = 1_700_000_002_000L
        )
        repository.syncCatalogFromWarehouse("wh_shared", listOf(syncedFromOtherPhone))

        val row = db.cashierDao().getCatalogSnapshot("wh_shared").single()
        assertEquals(32000L, row.sellPrice)
        assertTrue(row.hasCustomSellPrice)
        assertEquals(5.0, row.buyDiscountPercent, 0.001)
        assertEquals(20.0, row.marginPercent, 0.001)
        assertEquals(10, row.unitsPerPack)
        assertEquals("Lembar", row.retailUnitName)
        assertEquals(3500L, row.retailSellPrice)
        assertTrue(row.hasCustomRetailPrice)
        assertEquals("DISCOUNTED", row.pbfDiscountStatus)
        assertEquals(5.0, row.pbfDiscountPercent, 0.001)
        assertEquals(23158L, row.pbfHnaPerUnit)
        assertEquals("PT Kimia Farma", row.pbfDiscountSupplier)
    }

    @Test
    fun syncCatalog_legacyCloudDocWithZeroTimestamps_preservesLocalCache() = runTest {
        val med = Medicine(
            id = "med_legacy_1",
            warehouseId = "wh_shared",
            name = "Amoxicillin 500mg",
            unit = "Box",
            buyPrice = 40000L,
            stock = 5
        )
        repository.syncCatalogFromWarehouse("wh_shared", listOf(med))
        repository.updateProductPricingAndRetail(
            medicineId = med.id,
            buyDiscountPercent = 4.0,
            includeTax11 = true,
            marginPercent = 18.0,
            sellPrice = 55000L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 6000L,
            hasCustomRetailPrice = true,
            warehouseId = "wh_shared",
            fallbackMedicine = med
        )
        repository.updatePbfDiscountStatus(med.id, PbfDiscountStatus.NO_DISCOUNT, 0.0)

        // Incoming legacy doc (no pricingUpdatedAtMillis / pbfDiscountUpdatedAtMillis) only changed stock
        repository.syncCatalogFromWarehouse("wh_shared", listOf(med.copy(stock = 12)))

        val row = db.cashierDao().getCatalogSnapshot("wh_shared").single()
        assertEquals(12, row.warehouseStock)
        assertEquals(55000L, row.sellPrice)
        assertTrue(row.hasCustomSellPrice)
        assertEquals(4.0, row.buyDiscountPercent, 0.001)
        assertEquals(18.0, row.marginPercent, 0.001)
        assertEquals(10, row.unitsPerPack)
        assertEquals("Strip", row.retailUnitName)
        assertEquals(6000L, row.retailSellPrice)
        assertTrue(row.hasCustomRetailPrice)
        assertEquals("NO_DISCOUNT", row.pbfDiscountStatus)
    }

    @Test
    fun syncCatalog_legacyCloudDocWithInvoiceRetailCount_updatesRetailAndHandlesCustomPrice() = runTest {
        val med = Medicine(
            id = "med_inv_retail",
            warehouseId = "wh_shared",
            name = "Ibuprofen 400mg",
            unit = "Box",
            buyPrice = 30000L,
            stock = 8
        )
        repository.syncCatalogFromWarehouse("wh_shared", listOf(med))
        repository.updateProductPricingAndRetail(
            medicineId = med.id,
            buyDiscountPercent = 0.0,
            includeTax11 = true,
            marginPercent = 15.0,
            sellPrice = 40000L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 4500L,
            hasCustomRetailPrice = true,
            warehouseId = "wh_shared",
            fallbackMedicine = med
        )

        // Same pack count from cloud invoice -> keeps local custom sellPrice (40000) and custom retailSellPrice (4500)
        repository.syncCatalogFromWarehouse(
            "wh_shared",
            listOf(med.copy(unitsPerPack = 10, retailUnitName = "Strip"))
        )
        val samePack = db.cashierDao().getCatalogSnapshot("wh_shared").single()
        assertEquals(40000L, samePack.sellPrice)
        assertEquals(4500L, samePack.retailSellPrice)
        assertTrue(samePack.hasCustomRetailPrice)

        // Changed pack count (10 -> 20 Lembar) from cloud invoice -> keeps box price, resets retail to auto
        repository.syncCatalogFromWarehouse(
            "wh_shared",
            listOf(med.copy(unitsPerPack = 20, retailUnitName = "Lembar"))
        )
        val changedPack = db.cashierDao().getCatalogSnapshot("wh_shared").single()
        assertEquals(40000L, changedPack.sellPrice)
        assertEquals(20, changedPack.unitsPerPack)
        assertEquals("Lembar", changedPack.retailUnitName)
        assertFalse(changedPack.hasCustomRetailPrice)
        assertEquals(CashierCalculations.suggestRetailPrice(40000L, 20), changedPack.retailSellPrice)
    }

    @Test
    fun syncCatalog_ppnIncludedMarginOnly_skipsDoublePpnAndPreservesRetail() = runTest {
        val med = Medicine(
            id = "med_ppn_incl",
            warehouseId = "wh_shared",
            name = "Cefixime 100mg",
            unit = "Box",
            buyPrice = 100000L,
            stock = 5,
            includeTax11 = true,
            marginPercent = 10.0,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            pricingUpdatedAtMillis = 1_700_000_000_000L
        )
        repository.syncCatalogFromWarehouse("wh_shared", listOf(med))

        // Invoice saved with "Sudah Ada PPN" -> includeTax11 = false, margin = 10%, retail preserved
        repository.syncCatalogFromWarehouse(
            "wh_shared",
            listOf(
                med.copy(
                    buyPrice = 100000L,
                    includeTax11 = false,
                    marginPercent = 10.0,
                    hasCustomSellPrice = false,
                    sellPrice = 0L,
                    buyDiscountPercent = 0.0,
                    unitsPerPack = 10,
                    retailUnitName = "Strip",
                    pricingUpdatedAtMillis = 1_700_000_005_000L
                )
            )
        )

        val row = db.cashierDao().getCatalogSnapshot("wh_shared").single()
        assertFalse(row.includeTax11)
        assertEquals(10.0, row.marginPercent, 0.001)
        assertFalse(row.hasCustomSellPrice)
        // 100,000 + 10% = 110,000 (NOT 100,000 * 1.11 * 1.10 = 122,500)
        assertEquals(110000L, row.sellPrice)
        assertEquals(10, row.unitsPerPack)
        assertEquals("Strip", row.retailUnitName)
        assertEquals(11000L, row.retailSellPrice)
    }
}
