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
class CashierInvoiceRetailTest {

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
    fun invoiceRetailMetadata_newMedicine_appliesAutomaticallyOnSync() = runTest {
        repository.recordInvoicePbfDiscountMetadata(
            listOf(
                InvoicePbfDiscountMeta(
                    medicineId = null,
                    medicineName = "Cetirizine 10mg",
                    hnaPerUnit = 50000L,
                    discountPercent = 5.0,
                    supplierName = "PBF Maju",
                    retailUnitsPerPack = 10,
                    retailUnitName = "Lembar"
                )
            )
        )

        repository.syncCatalogFromWarehouse(
            warehouseId = "wh_1",
            medicines = listOf(
                Medicine(
                    id = "med_new_cet",
                    warehouseId = "wh_1",
                    name = "Cetirizine 10mg",
                    unit = "Box",
                    buyPrice = 47500L,
                    stock = 4
                )
            )
        )

        val rows = db.cashierDao().getCatalogSnapshot("wh_1")
        assertEquals(1, rows.size)
        assertEquals(10, rows[0].unitsPerPack)
        assertEquals("Lembar", rows[0].retailUnitName)
        assertFalse(rows[0].hasCustomRetailPrice)
        assertTrue(rows[0].retailSellPrice > 0L)
        assertEquals(PbfDiscountStatus.DISCOUNTED.storageKey, rows[0].pbfDiscountStatus)
        assertEquals(5.0, rows[0].pbfDiscountPercent, 0.001)
    }

    @Test
    fun invoiceRetailMetadata_existingMedicine_preservesCustomIfUnchanged_resetsIfChanged() = runTest {
        val med = Medicine(
            id = "med_exist",
            warehouseId = "wh_1",
            name = "Paracetamol 500mg",
            unit = "Box",
            buyPrice = 20000L,
            stock = 10
        )
        repository.syncCatalogFromWarehouse("wh_1", listOf(med))
        repository.updateProductPricingAndRetail(
            medicineId = med.id,
            buyDiscountPercent = 0.0,
            includeTax11 = true,
            marginPercent = 15.0,
            sellPrice = 26000L,
            hasCustomSellPrice = true,
            unitsPerPack = 10,
            retailUnitName = "Strip",
            retailSellPrice = 3000L,
            hasCustomRetailPrice = true,
            warehouseId = "wh_1",
            fallbackMedicine = med
        )

        // Same pack count (10) -> keep custom retail price 3000
        repository.recordInvoicePbfDiscountMetadata(
            listOf(
                InvoicePbfDiscountMeta(
                    medicineId = med.id,
                    medicineName = med.name,
                    hnaPerUnit = 20000L,
                    discountPercent = 0.0,
                    supplierName = "PBF A",
                    retailUnitsPerPack = 10,
                    retailUnitName = "Strip"
                )
            )
        )
        val afterSame = db.cashierDao().getCatalogSnapshot("wh_1").first()
        assertEquals(10, afterSame.unitsPerPack)
        assertEquals(3000L, afterSame.retailSellPrice)
        assertTrue(afterSame.hasCustomRetailPrice)

        // Different pack count (12 Lembar) -> update unit count and clear stale custom price
        repository.recordInvoicePbfDiscountMetadata(
            listOf(
                InvoicePbfDiscountMeta(
                    medicineId = med.id,
                    medicineName = med.name,
                    hnaPerUnit = 24000L,
                    discountPercent = 0.0,
                    supplierName = "PBF B",
                    retailUnitsPerPack = 12,
                    retailUnitName = "Lembar"
                )
            )
        )
        val afterChanged = db.cashierDao().getCatalogSnapshot("wh_1").first()
        assertEquals(12, afterChanged.unitsPerPack)
        assertEquals("Lembar", afterChanged.retailUnitName)
        assertFalse(afterChanged.hasCustomRetailPrice)
        assertEquals(0L, afterChanged.retailSellPrice)
    }

    @Test
    fun pendingQueue_survivesRepositoryRestartBeforeCatalogSync() = runTest {
        val store = SharedPreferencesPendingQueueStore(context)
        val repoBeforeKill = CashierLocalRepository(db.cashierDao(), store)

        repoBeforeKill.recordInvoicePbfDiscountMetadata(
            listOf(
                InvoicePbfDiscountMeta(
                    medicineId = null,
                    medicineName = "Ibuprofen 400mg",
                    hnaPerUnit = 30000L,
                    discountPercent = 8.0,
                    supplierName = "PBF Sehat",
                    retailUnitsPerPack = 10,
                    retailUnitName = "Strip"
                )
            )
        )

        // Simulate app restart with a fresh repository instance reading from SharedPreferences
        val repoAfterRestart = CashierLocalRepository(db.cashierDao(), store)
        repoAfterRestart.syncCatalogFromWarehouse(
            warehouseId = "wh_1",
            medicines = listOf(
                Medicine(
                    id = "med_ibu_after_restart",
                    warehouseId = "wh_1",
                    name = "Ibuprofen 400mg",
                    unit = "Box",
                    buyPrice = 27600L,
                    stock = 5
                )
            )
        )

        val row = db.cashierDao().getCatalogSnapshot("wh_1").first()
        assertEquals(10, row.unitsPerPack)
        assertEquals("Strip", row.retailUnitName)
        assertEquals(PbfDiscountStatus.DISCOUNTED.storageKey, row.pbfDiscountStatus)
        assertEquals(8.0, row.pbfDiscountPercent, 0.001)
    }

    @Test
    fun invoiceMeta_withUpdateDiscountFalse_keepsOldDiscountLabelWhileUpdatingRetail() = runTest {
        val med = Medicine(
            id = "med_guard",
            warehouseId = "wh_1",
            name = "Loratadine 10mg",
            unit = "Box",
            buyPrice = 40000L,
            stock = 10
        )
        repository.syncCatalogFromWarehouse("wh_1", listOf(med))
        repository.updatePbfDiscountStatus(
            medicineId = med.id,
            status = PbfDiscountStatus.NO_DISCOUNT,
            discountPercent = 0.0
        )

        // Lower promo invoice arrived while HIGHEST strategy kept the older 40.000 price
        repository.recordInvoicePbfDiscountMetadata(
            listOf(
                InvoicePbfDiscountMeta(
                    medicineId = med.id,
                    medicineName = med.name,
                    hnaPerUnit = 40000L,
                    discountPercent = 15.0,
                    supplierName = "PBF Promo",
                    retailUnitsPerPack = 10,
                    retailUnitName = "Lembar",
                    updateDiscountMeta = false
                )
            )
        )

        val row = db.cashierDao().getCatalogSnapshot("wh_1").first()
        assertEquals(PbfDiscountStatus.NO_DISCOUNT.storageKey, row.pbfDiscountStatus)
        assertEquals(0.0, row.pbfDiscountPercent, 0.001)
        assertEquals(10, row.unitsPerPack)
        assertEquals("Lembar", row.retailUnitName)
    }
}
