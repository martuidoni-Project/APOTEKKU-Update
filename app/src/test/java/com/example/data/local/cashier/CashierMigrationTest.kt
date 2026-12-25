package com.example.data.local.cashier

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CashierMigrationTest {

    @Test
    fun migrate1To3_preservesRetailPricingAndSalesRows() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_cashier_migration_1_3.db"
        context.deleteDatabase(dbName)

        // Create schema v1 manually (matching original table before MIGRATION_1_2)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_catalog_cache` (
                            `medicineId` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `barcode` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `genericName` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `unit` TEXT NOT NULL,
                            `buyPrice` INTEGER NOT NULL,
                            `sellPrice` INTEGER NOT NULL,
                            `hasCustomSellPrice` INTEGER NOT NULL,
                            `warehouseStock` INTEGER NOT NULL,
                            `manufacturer` TEXT NOT NULL,
                            `rackLocation` TEXT NOT NULL,
                            `updatedAtMillis` INTEGER NOT NULL,
                            PRIMARY KEY(`medicineId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_sales` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `receiptNumber` TEXT NOT NULL,
                            `createdAtMillis` INTEGER NOT NULL,
                            `paymentMethod` TEXT NOT NULL,
                            `subtotal` INTEGER NOT NULL,
                            `discountAmount` INTEGER NOT NULL,
                            `totalAmount` INTEGER NOT NULL,
                            `amountPaid` INTEGER NOT NULL,
                            `changeAmount` INTEGER NOT NULL,
                            `note` TEXT NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `itemsJson` TEXT NOT NULL,
                            `syncStatus` TEXT NOT NULL,
                            `syncedAtMillis` INTEGER,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_shift_history` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `closedAtMillis` INTEGER NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `transactionCount` INTEGER NOT NULL,
                            `totalUnitsSold` INTEGER NOT NULL,
                            `totalRevenue` INTEGER NOT NULL,
                            `cashRevenue` INTEGER NOT NULL,
                            `nonCashRevenue` INTEGER NOT NULL,
                            `syncMessage` TEXT NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `cashier_catalog_cache` VALUES (
                            'med_1', 'wh_1', '8991234', 'Paracetamol', 'Paracetamol', 'Bebas',
                            'Box', 10000, 12500, 1, 20, 'Kimia Farma', 'Rak A-01', 1000
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, CashierDatabase::class.java, dbName)
            .addMigrations(
                CashierDatabase.MIGRATION_1_2,
                CashierDatabase.MIGRATION_2_3,
                CashierDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val rows = migratedDb.cashierDao().getCatalogSnapshot("wh_1")
            assertEquals("Expected v1 row to survive MIGRATION_1_2, 2_3, and 3_4", 1, rows.size)
            assertEquals(12500L, rows[0].sellPrice)
            assertEquals("Strip", rows[0].retailUnitName)
            assertEquals("UNRECORDED", rows[0].pbfDiscountStatus)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migrate2To3_preservesRetailPricingColumns() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_cashier_migration_2_3.db"
        context.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_catalog_cache` (
                            `medicineId` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `barcode` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `genericName` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `unit` TEXT NOT NULL,
                            `buyPrice` INTEGER NOT NULL,
                            `sellPrice` INTEGER NOT NULL,
                            `hasCustomSellPrice` INTEGER NOT NULL,
                            `warehouseStock` INTEGER NOT NULL,
                            `manufacturer` TEXT NOT NULL,
                            `rackLocation` TEXT NOT NULL,
                            `updatedAtMillis` INTEGER NOT NULL,
                            `buyDiscountPercent` REAL NOT NULL,
                            `includeTax11` INTEGER NOT NULL,
                            `marginPercent` REAL NOT NULL,
                            `unitsPerPack` INTEGER NOT NULL,
                            `retailUnitName` TEXT NOT NULL,
                            `retailSellPrice` INTEGER NOT NULL,
                            `hasCustomRetailPrice` INTEGER NOT NULL,
                            PRIMARY KEY(`medicineId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_sales` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `receiptNumber` TEXT NOT NULL,
                            `createdAtMillis` INTEGER NOT NULL,
                            `paymentMethod` TEXT NOT NULL,
                            `subtotal` INTEGER NOT NULL,
                            `discountAmount` INTEGER NOT NULL,
                            `totalAmount` INTEGER NOT NULL,
                            `amountPaid` INTEGER NOT NULL,
                            `changeAmount` INTEGER NOT NULL,
                            `note` TEXT NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `itemsJson` TEXT NOT NULL,
                            `syncStatus` TEXT NOT NULL,
                            `syncedAtMillis` INTEGER,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_shift_history` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `closedAtMillis` INTEGER NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `transactionCount` INTEGER NOT NULL,
                            `totalUnitsSold` INTEGER NOT NULL,
                            `totalRevenue` INTEGER NOT NULL,
                            `cashRevenue` INTEGER NOT NULL,
                            `nonCashRevenue` INTEGER NOT NULL,
                            `syncMessage` TEXT NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `cashier_catalog_cache` VALUES (
                            'med_2', 'wh_1', '8995678', 'Amoxicillin', 'Amoxicillin', 'Keras',
                            'Box', 50000, 62000, 1, 10, 'Sanbe', 'Rak B-02', 2000,
                            5.0, 1, 10.0, 10, 'Strip', 6500, 1
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, CashierDatabase::class.java, dbName)
            .addMigrations(
                CashierDatabase.MIGRATION_1_2,
                CashierDatabase.MIGRATION_2_3,
                CashierDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val rows = migratedDb.cashierDao().getCatalogSnapshot("wh_1")
            assertEquals("Expected v2 retail row to survive MIGRATION_2_3 and MIGRATION_3_4", 1, rows.size)
            assertEquals(10, rows[0].unitsPerPack)
            assertEquals("Strip", rows[0].retailUnitName)
            assertEquals(6500L, rows[0].retailSellPrice)
            assertEquals(true, rows[0].hasCustomRetailPrice)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migrate3To4_createsIndexesAndPrunesOnlySyncedOldSales() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_cashier_migration_3_4.db"
        context.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_catalog_cache` (
                            `medicineId` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `barcode` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `genericName` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `unit` TEXT NOT NULL,
                            `buyPrice` INTEGER NOT NULL,
                            `sellPrice` INTEGER NOT NULL,
                            `hasCustomSellPrice` INTEGER NOT NULL,
                            `warehouseStock` INTEGER NOT NULL,
                            `manufacturer` TEXT NOT NULL,
                            `rackLocation` TEXT NOT NULL,
                            `updatedAtMillis` INTEGER NOT NULL,
                            `buyDiscountPercent` REAL NOT NULL,
                            `includeTax11` INTEGER NOT NULL,
                            `marginPercent` REAL NOT NULL,
                            `unitsPerPack` INTEGER NOT NULL,
                            `retailUnitName` TEXT NOT NULL,
                            `retailSellPrice` INTEGER NOT NULL,
                            `hasCustomRetailPrice` INTEGER NOT NULL,
                            `pbfDiscountStatus` TEXT NOT NULL,
                            `pbfDiscountPercent` REAL NOT NULL,
                            `pbfHnaPerUnit` INTEGER NOT NULL,
                            `pbfDiscountSupplier` TEXT NOT NULL,
                            `pbfDiscountUpdatedAtMillis` INTEGER NOT NULL,
                            PRIMARY KEY(`medicineId`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_sales` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `receiptNumber` TEXT NOT NULL,
                            `createdAtMillis` INTEGER NOT NULL,
                            `paymentMethod` TEXT NOT NULL,
                            `subtotal` INTEGER NOT NULL,
                            `discountAmount` INTEGER NOT NULL,
                            `totalAmount` INTEGER NOT NULL,
                            `amountPaid` INTEGER NOT NULL,
                            `changeAmount` INTEGER NOT NULL,
                            `note` TEXT NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `itemsJson` TEXT NOT NULL,
                            `syncStatus` TEXT NOT NULL,
                            `syncedAtMillis` INTEGER,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cashier_shift_history` (
                            `id` TEXT NOT NULL,
                            `warehouseId` TEXT NOT NULL,
                            `closedAtMillis` INTEGER NOT NULL,
                            `cashierName` TEXT NOT NULL,
                            `transactionCount` INTEGER NOT NULL,
                            `totalUnitsSold` INTEGER NOT NULL,
                            `totalRevenue` INTEGER NOT NULL,
                            `cashRevenue` INTEGER NOT NULL,
                            `nonCashRevenue` INTEGER NOT NULL,
                            `syncMessage` TEXT NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent()
                    )
                    // Old synced sale (should be pruned)
                    db.execSQL(
                        """
                        INSERT INTO `cashier_sales` VALUES (
                            'sale_old_synced', 'wh_1', 'R-001', 1000, 'TUNAI',
                            10000, 0, 10000, 10000, 0, '', 'Kasir A', '[]', 'SYNCED', 2000
                        )
                        """.trimIndent()
                    )
                    // Old pending sale (MUST survive pruning)
                    db.execSQL(
                        """
                        INSERT INTO `cashier_sales` VALUES (
                            'sale_old_pending', 'wh_1', 'R-002', 1500, 'TUNAI',
                            20000, 0, 20000, 20000, 0, '', 'Kasir A', '[]', 'PENDING', NULL
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, CashierDatabase::class.java, dbName)
            .addMigrations(
                CashierDatabase.MIGRATION_1_2,
                CashierDatabase.MIGRATION_2_3,
                CashierDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()

        try {
            val pruned = migratedDb.cashierDao().pruneOldSyncedSales("wh_1", cutoffMillis = 5000L)
            assertEquals("Only old SYNCED sale should be pruned", 1, pruned)
            val remainingPendingCount = migratedDb.openHelper.readableDatabase
                .query("SELECT id FROM cashier_sales").use { cursor ->
                    cursor.count
                }
            assertEquals("Old PENDING sale must never be pruned", 1, remainingPendingCount)

            val indexNames = mutableSetOf<String>()
            migratedDb.openHelper.readableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'idx_cashier_%'")
                .use { cursor ->
                    while (cursor.moveToNext()) {
                        indexNames.add(cursor.getString(0))
                    }
                }
            assertEquals(
                setOf(
                    "idx_cashier_catalog_warehouse",
                    "idx_cashier_catalog_warehouse_barcode",
                    "idx_cashier_sales_warehouse_created",
                    "idx_cashier_sales_warehouse_sync_created",
                    "idx_cashier_shift_warehouse_closed"
                ),
                indexNames
            )
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
