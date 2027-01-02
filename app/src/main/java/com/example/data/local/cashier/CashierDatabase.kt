package com.example.data.local.cashier

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

const val SYNC_STATUS_PENDING = "PENDING"
const val SYNC_STATUS_SYNCED = "SYNCED"

@Entity(
    tableName = "cashier_catalog_cache",
    indices = [
        Index(name = "idx_cashier_catalog_warehouse", value = ["warehouseId"]),
        Index(name = "idx_cashier_catalog_warehouse_barcode", value = ["warehouseId", "barcode"])
    ]
)
data class CashierCatalogCacheEntity(
    @PrimaryKey val medicineId: String,
    val warehouseId: String,
    val barcode: String,
    val name: String,
    val genericName: String,
    val category: String,
    val unit: String,
    val buyPrice: Long,
    val sellPrice: Long,
    val hasCustomSellPrice: Boolean,
    val warehouseStock: Int,
    val manufacturer: String,
    val rackLocation: String,
    val updatedAtMillis: Long,
    val buyDiscountPercent: Double = 0.0,
    val includeTax11: Boolean = true,
    val marginPercent: Double = CashierCalculations.DEFAULT_MARGIN_PERCENT,
    val unitsPerPack: Int = 1,
    val retailUnitName: String = "Strip",
    val retailSellPrice: Long = 0L,
    val hasCustomRetailPrice: Boolean = false,
    val pbfDiscountStatus: String = "UNRECORDED",
    val pbfDiscountPercent: Double = 0.0,
    val pbfHnaPerUnit: Long = 0L,
    val pbfDiscountSupplier: String = "",
    val pbfDiscountUpdatedAtMillis: Long = 0L
)

@Entity(
    tableName = "cashier_sales",
    indices = [
        Index(name = "idx_cashier_sales_warehouse_created", value = ["warehouseId", "createdAtMillis"]),
        Index(name = "idx_cashier_sales_warehouse_sync_created", value = ["warehouseId", "syncStatus", "createdAtMillis"])
    ]
)
data class CashierSaleEntity(
    @PrimaryKey val id: String,
    val warehouseId: String,
    val receiptNumber: String,
    val createdAtMillis: Long,
    val paymentMethod: String,
    val subtotal: Long,
    val discountAmount: Long,
    val totalAmount: Long,
    val amountPaid: Long,
    val changeAmount: Long,
    val note: String,
    val cashierName: String,
    val itemsJson: String,
    val syncStatus: String,
    val syncedAtMillis: Long?
)

@Entity(
    tableName = "cashier_shift_history",
    indices = [
        Index(name = "idx_cashier_shift_warehouse_closed", value = ["warehouseId", "closedAtMillis"])
    ]
)
data class CashierCloseShiftEntity(
    @PrimaryKey val id: String,
    val warehouseId: String,
    val closedAtMillis: Long,
    val cashierName: String,
    val transactionCount: Int,
    val totalUnitsSold: Int,
    val totalRevenue: Long,
    val cashRevenue: Long,
    val nonCashRevenue: Long,
    val syncMessage: String
)

@Dao
interface CashierDao {

    @Query("SELECT * FROM cashier_catalog_cache WHERE warehouseId = :warehouseId ORDER BY name COLLATE NOCASE ASC")
    fun observeCatalog(warehouseId: String): Flow<List<CashierCatalogCacheEntity>>

    @Query("SELECT * FROM cashier_catalog_cache WHERE warehouseId = :warehouseId")
    suspend fun getCatalogSnapshot(warehouseId: String): List<CashierCatalogCacheEntity>

    @Query("SELECT * FROM cashier_catalog_cache WHERE medicineId = :medicineId LIMIT 1")
    suspend fun getCatalogItemById(medicineId: String): CashierCatalogCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogItems(items: List<CashierCatalogCacheEntity>)

    @Query("DELETE FROM cashier_catalog_cache WHERE warehouseId = :warehouseId AND medicineId NOT IN (:activeIds)")
    suspend fun pruneDeletedCatalogItems(warehouseId: String, activeIds: List<String>)

    @Query("DELETE FROM cashier_catalog_cache WHERE warehouseId = :warehouseId")
    suspend fun clearCatalogForWarehouse(warehouseId: String)

    @Query("UPDATE cashier_catalog_cache SET sellPrice = :sellPrice, hasCustomSellPrice = 1, updatedAtMillis = :updatedAt WHERE medicineId = :medicineId")
    suspend fun updateCustomSellPrice(medicineId: String, sellPrice: Long, updatedAt: Long)

    @Query(
        """
        UPDATE cashier_catalog_cache
        SET buyDiscountPercent = :buyDiscountPercent,
            includeTax11 = :includeTax11,
            marginPercent = :marginPercent,
            sellPrice = :sellPrice,
            hasCustomSellPrice = :hasCustomSellPrice,
            unitsPerPack = :unitsPerPack,
            retailUnitName = :retailUnitName,
            retailSellPrice = :retailSellPrice,
            hasCustomRetailPrice = :hasCustomRetailPrice,
            updatedAtMillis = :updatedAt
        WHERE medicineId = :medicineId
        """
    )
    suspend fun updateProductPricingAndRetail(
        medicineId: String,
        buyDiscountPercent: Double,
        includeTax11: Boolean,
        marginPercent: Double,
        sellPrice: Long,
        hasCustomSellPrice: Boolean,
        unitsPerPack: Int,
        retailUnitName: String,
        retailSellPrice: Long,
        hasCustomRetailPrice: Boolean,
        updatedAt: Long
    ): Int

    @Query("UPDATE cashier_catalog_cache SET buyDiscountPercent = 0.0, updatedAtMillis = :updatedAt WHERE medicineId IN (:medicineIds) AND buyDiscountPercent > 0.0")
    suspend fun resetBuyDiscounts(medicineIds: List<String>, updatedAt: Long)

    @Query(
        """
        UPDATE cashier_catalog_cache
        SET buyDiscountPercent = 0.0,
            pbfDiscountStatus = :status,
            pbfDiscountPercent = :discountPercent,
            pbfHnaPerUnit = :hnaPerUnit,
            pbfDiscountSupplier = :supplierName,
            pbfDiscountUpdatedAtMillis = :recordedAt,
            updatedAtMillis = :recordedAt
        WHERE medicineId = :medicineId
        """
    )
    suspend fun recordInvoicePbfDiscount(
        medicineId: String,
        status: String,
        discountPercent: Double,
        hnaPerUnit: Long,
        supplierName: String,
        recordedAt: Long
    )

    @Query(
        """
        UPDATE cashier_catalog_cache
        SET unitsPerPack = :unitsPerPack,
            retailUnitName = :retailUnitName,
            retailSellPrice = CASE
                WHEN unitsPerPack = :unitsPerPack AND hasCustomRetailPrice = 1 THEN retailSellPrice
                ELSE 0
            END,
            hasCustomRetailPrice = CASE
                WHEN unitsPerPack = :unitsPerPack AND hasCustomRetailPrice = 1 THEN 1
                ELSE 0
            END,
            updatedAtMillis = :recordedAt
        WHERE medicineId = :medicineId
        """
    )
    suspend fun updateRetailFromInvoice(
        medicineId: String,
        unitsPerPack: Int,
        retailUnitName: String,
        recordedAt: Long
    )

    @Query(
        """
        UPDATE cashier_catalog_cache
        SET pbfDiscountStatus = :status,
            pbfDiscountPercent = :discountPercent,
            pbfDiscountUpdatedAtMillis = :recordedAt,
            updatedAtMillis = :recordedAt
        WHERE medicineId = :medicineId
        """
    )
    suspend fun updatePbfDiscountStatus(
        medicineId: String,
        status: String,
        discountPercent: Double,
        recordedAt: Long
    )

    @Query("SELECT * FROM cashier_sales WHERE warehouseId = :warehouseId ORDER BY createdAtMillis DESC LIMIT 200")
    fun observeSales(warehouseId: String): Flow<List<CashierSaleEntity>>

    @Query("SELECT * FROM cashier_sales WHERE warehouseId = :warehouseId AND syncStatus = '$SYNC_STATUS_PENDING' ORDER BY createdAtMillis ASC")
    fun observePendingSales(warehouseId: String): Flow<List<CashierSaleEntity>>

    @Query("SELECT COUNT(*) FROM cashier_sales WHERE warehouseId = :warehouseId AND createdAtMillis >= :startOfDayMillis")
    suspend fun countSalesSince(warehouseId: String, startOfDayMillis: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSale(sale: CashierSaleEntity)

    @Query("UPDATE cashier_sales SET syncStatus = '$SYNC_STATUS_SYNCED', syncedAtMillis = :syncedAtMillis WHERE id IN (:saleIds)")
    suspend fun markSalesSynced(saleIds: List<String>, syncedAtMillis: Long)

    @Query("DELETE FROM cashier_sales WHERE id = :saleId AND syncStatus = '$SYNC_STATUS_PENDING'")
    suspend fun deletePendingSaleById(saleId: String)

    @Query("DELETE FROM cashier_sales WHERE warehouseId = :warehouseId AND syncStatus = '$SYNC_STATUS_SYNCED' AND createdAtMillis < :cutoffMillis")
    suspend fun pruneOldSyncedSales(warehouseId: String, cutoffMillis: Long): Int

    @Query("SELECT * FROM cashier_shift_history WHERE warehouseId = :warehouseId ORDER BY closedAtMillis DESC LIMIT 30")
    fun observeShiftHistory(warehouseId: String): Flow<List<CashierCloseShiftEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShiftRecord(record: CashierCloseShiftEntity)
}

@Database(
    entities = [
        CashierCatalogCacheEntity::class,
        CashierSaleEntity::class,
        CashierCloseShiftEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class CashierDatabase : RoomDatabase() {
    abstract fun cashierDao(): CashierDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN buyDiscountPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN includeTax11 INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN marginPercent REAL NOT NULL DEFAULT 10.0")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN unitsPerPack INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN retailUnitName TEXT NOT NULL DEFAULT 'Strip'")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN retailSellPrice INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN hasCustomRetailPrice INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN pbfDiscountStatus TEXT NOT NULL DEFAULT 'UNRECORDED'")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN pbfDiscountPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN pbfHnaPerUnit INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN pbfDiscountSupplier TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cashier_catalog_cache ADD COLUMN pbfDiscountUpdatedAtMillis INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_cashier_catalog_warehouse` ON `cashier_catalog_cache` (`warehouseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_cashier_catalog_warehouse_barcode` ON `cashier_catalog_cache` (`warehouseId`, `barcode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_cashier_sales_warehouse_created` ON `cashier_sales` (`warehouseId`, `createdAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_cashier_sales_warehouse_sync_created` ON `cashier_sales` (`warehouseId`, `syncStatus`, `createdAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_cashier_shift_warehouse_closed` ON `cashier_shift_history` (`warehouseId`, `closedAtMillis`)")
            }
        }

        @Volatile
        private var instance: CashierDatabase? = null

        fun getInstance(context: Context): CashierDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CashierDatabase::class.java,
                    "apotekku_cashier_offline.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
