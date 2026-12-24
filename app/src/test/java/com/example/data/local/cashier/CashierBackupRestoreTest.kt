package com.example.data.local.cashier

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.Medicine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CashierBackupRestoreTest {

    private lateinit var context: Context
    private lateinit var db: CashierDatabase
    private lateinit var repository: CashierLocalRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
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
    fun updateProductPricingAndRetail_uncachedMedicine_insertsAndSurvivesSync() = runTest {
        val med = Medicine(
            id = "med_uncached",
            warehouseId = "wh_1",
            barcode = "8990001",
            name = "Paracetamol 500mg",
            genericName = "Paracetamol",
            category = "Bebas",
            unit = "Box",
            buyPrice = 20000L,
            stock = 15,
            manufacturer = "Kimia Farma",
            rackLocation = "A-01"
        )

        repository.updateProductPricingAndRetail(
            medicineId = med.id,
            buyDiscountPercent = 5.0,
            includeTax11 = true,
            marginPercent = 20.0,
            sellPrice = 26000L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 3000L,
            hasCustomRetailPrice = true,
            warehouseId = "wh_1",
            fallbackMedicine = med
        )

        val beforeSync = db.cashierDao().getCatalogSnapshot("wh_1")
        assertEquals(1, beforeSync.size)
        assertEquals(10, beforeSync[0].unitsPerPack)
        assertEquals(3000L, beforeSync[0].retailSellPrice)
        assertTrue(beforeSync[0].hasCustomRetailPrice)

        // Subsequent warehouse sync updates stock/buyPrice without erasing retail config
        repository.syncCatalogFromWarehouse(
            warehouseId = "wh_1",
            medicines = listOf(med.copy(stock = 12, buyPrice = 21000L))
        )

        val afterSync = db.cashierDao().getCatalogSnapshot("wh_1")
        assertEquals(1, afterSync.size)
        assertEquals(12, afterSync[0].warehouseStock)
        assertEquals(21000L, afterSync[0].buyPrice)
        assertEquals(10, afterSync[0].unitsPerPack)
        assertEquals("Strip", afterSync[0].retailUnitName)
        assertEquals(3000L, afterSync[0].retailSellPrice)
        assertTrue(afterSync[0].hasCustomRetailPrice)
        assertEquals(26000L, afterSync[0].sellPrice)
        assertEquals(5.0, afterSync[0].buyDiscountPercent, 0.001)
    }

    @Test
    fun exportAndImportBackupJson_matchesByNormalizedNameAfterReinstall() = runTest {
        val originalMed = Medicine(
            id = "med_old_id",
            warehouseId = "wh_1",
            barcode = "",
            name = "Amoxicillin 500mg",
            unit = "Box",
            buyPrice = 50000L,
            stock = 10
        )

        repository.syncCatalogFromWarehouse("wh_1", listOf(originalMed))
        repository.updateProductPricingAndRetail(
            medicineId = originalMed.id,
            buyDiscountPercent = 7.5,
            includeTax11 = true,
            marginPercent = 15.0,
            sellPrice = 60000L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 6500L,
            hasCustomRetailPrice = true,
            warehouseId = "wh_1",
            fallbackMedicine = originalMed
        )
        repository.updatePbfDiscountStatus(
            medicineId = originalMed.id,
            status = PbfDiscountStatus.DISCOUNTED,
            discountPercent = 7.5
        )

        val backupJson = repository.exportPricingBackupJson("wh_1")

        // Simulate fresh install with cleared local DB and a new medicine ID but same normalized name
        db.clearAllTables()
        val reinstalledMed = originalMed.copy(id = "med_new_id", name = "  amoxicillin   500mg ")
        repository.syncCatalogFromWarehouse("wh_1", listOf(reinstalledMed))

        val restoredCount = repository.importPricingBackupJson("wh_1", backupJson)
        assertEquals(1, restoredCount)

        val rows = db.cashierDao().getCatalogSnapshot("wh_1")
        assertEquals(1, rows.size)
        val restored = rows[0]
        assertEquals("med_new_id", restored.medicineId)
        assertEquals(10, restored.unitsPerPack)
        assertEquals("Strip", restored.retailUnitName)
        assertEquals(6500L, restored.retailSellPrice)
        assertTrue(restored.hasCustomRetailPrice)
        assertEquals(60000L, restored.sellPrice)
        assertTrue(restored.hasCustomSellPrice)
        assertEquals(7.5, restored.buyDiscountPercent, 0.001)
        assertEquals(PbfDiscountStatus.DISCOUNTED.storageKey, restored.pbfDiscountStatus)
        assertEquals(7.5, restored.pbfDiscountPercent, 0.001)
    }

    @Test
    fun importBackupJson_beforeCatalogSync_appliesWhenCatalogArrives() = runTest {
        val med = Medicine(
            id = "med_delayed",
            warehouseId = "wh_1",
            barcode = "8999999",
            name = "OBH Combi 100ml",
            unit = "Botol",
            buyPrice = 15000L,
            stock = 8
        )

        repository.syncCatalogFromWarehouse("wh_1", listOf(med))
        repository.updateProductPricingAndRetail(
            medicineId = med.id,
            buyDiscountPercent = 0.0,
            includeTax11 = false,
            marginPercent = 25.0,
            sellPrice = 19000L,
            hasCustomSellPrice = true,
            unitsPerPack = 1,
            retailUnitName = "Botol",
            retailSellPrice = 0L,
            hasCustomRetailPrice = false,
            warehouseId = "wh_1",
            fallbackMedicine = med
        )
        val backupJson = repository.exportPricingBackupJson("wh_1")

        // Wipe and import BEFORE syncing catalog
        db.clearAllTables()
        val immediateCount = repository.importPricingBackupJson("wh_1", backupJson)
        assertEquals(0, immediateCount)

        // Now catalog arrives from Firestore
        repository.syncCatalogFromWarehouse("wh_1", listOf(med))

        val rows = db.cashierDao().getCatalogSnapshot("wh_1")
        assertEquals(1, rows.size)
        assertEquals(19000L, rows[0].sellPrice)
        assertTrue(rows[0].hasCustomSellPrice)
        assertEquals(false, rows[0].includeTax11)
        assertEquals(25.0, rows[0].marginPercent, 0.001)
    }
}
