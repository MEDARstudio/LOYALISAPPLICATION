package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.AgencyConfig
import com.example.data.model.AgentProfile
import com.example.data.model.DeliveryGroup
import com.example.data.model.DepartureGroup
import com.example.data.model.NationalTransfer
import com.example.data.model.SavedCarrier
import com.example.data.model.SavedCity
import com.example.data.model.Voucher

@Database(
    entities = [
        Voucher::class,
        AgentProfile::class,
        AgencyConfig::class,
        SavedCity::class,
        DeliveryGroup::class,
        SavedCarrier::class,
        DepartureGroup::class,
        NationalTransfer::class
    ],
    version = 16,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun voucherDao(): VoucherDao
    abstract fun agentProfileDao(): AgentProfileDao
    abstract fun agencyConfigDao(): AgencyConfigDao
    abstract fun savedCityDao(): SavedCityDao
    abstract fun deliveryGroupDao(): DeliveryGroupDao
    abstract fun savedCarrierDao(): SavedCarrierDao
    abstract fun departureGroupDao(): DepartureGroupDao
    abstract fun nationalTransferDao(): NationalTransferDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vouchers ADD COLUMN userId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN serverCreatedAt TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN serverUpdatedAt TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN updatedByUserId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN version INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN syncStatus TEXT NOT NULL DEFAULT 'PENDING_CREATE'")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN pendingRequestId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN syncError TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE agency_config ADD COLUMN googleSheetsUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE agency_config ADD COLUMN lastSheetsSyncAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vouchers ADD COLUMN pickupCin TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Les anciens bons (avant la colonne Devise) étaient saisis en DH (10 DH = 1 €)
                db.execSQL("ALTER TABLE vouchers ADD COLUMN currency TEXT NOT NULL DEFAULT 'DH'")
                db.execSQL("UPDATE agency_config SET currency = 'EUR' WHERE currency = 'DH'")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vouchers ADD COLUMN amountsHidden INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agent_profiles ADD COLUMN canCreateGroup INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS delivery_groups (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        ownerUserId TEXT NOT NULL,
                        voucherIdsJson TEXT NOT NULL,
                        trackingNumbersJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE delivery_groups ADD COLUMN sentByName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE delivery_groups ADD COLUMN sharedToUserId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE delivery_groups ADD COLUMN sharedToName TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_carriers (
                        name TEXT NOT NULL PRIMARY KEY,
                        phone TEXT NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS departure_groups (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        originCountry TEXT NOT NULL,
                        startDate TEXT NOT NULL,
                        endDate TEXT NOT NULL,
                        status TEXT NOT NULL,
                        voucherIdsJson TEXT NOT NULL,
                        trackingNumbersJson TEXT NOT NULL,
                        createdBy TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        closedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN carrierName TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN carrierTotalEur REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN carrierPaidEur REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN hasStatsOverride INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideVoucherCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideTotalPackages INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideTotalWeightKg REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideRevenueEur REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideCollectedEur REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideRemainingEur REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideExternalCostEur REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE departure_groups ADD COLUMN overrideNetMarginEur REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vouchers ADD COLUMN nationalTransferId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN nationalCarrierName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN nationalDestinationCity TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vouchers ADD COLUMN nationalTransferCost REAL NOT NULL DEFAULT 0.0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS national_transfers (
                        id TEXT NOT NULL PRIMARY KEY,
                        transferCode TEXT NOT NULL,
                        carrierName TEXT NOT NULL,
                        destinationCity TEXT NOT NULL,
                        transferDate TEXT NOT NULL,
                        status TEXT NOT NULL,
                        totalCostEur REAL NOT NULL,
                        voucherCount INTEGER NOT NULL,
                        totalColis INTEGER NOT NULL,
                        totalWeightKg REAL NOT NULL,
                        voucherIdsJson TEXT NOT NULL,
                        trackingNumbersJson TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        createdByUserId TEXT NOT NULL,
                        createdByName TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        validatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loyalis_trans_master.db"
                )
                    .addMigrations(
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16
                    )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
