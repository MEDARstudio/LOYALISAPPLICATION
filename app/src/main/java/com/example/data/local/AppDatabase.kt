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
import com.example.data.model.SavedCity
import com.example.data.model.Voucher

@Database(
    entities = [Voucher::class, AgentProfile::class, AgencyConfig::class, SavedCity::class, DeliveryGroup::class],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun voucherDao(): VoucherDao
    abstract fun agentProfileDao(): AgentProfileDao
    abstract fun agencyConfigDao(): AgencyConfigDao
    abstract fun savedCityDao(): SavedCityDao
    abstract fun deliveryGroupDao(): DeliveryGroupDao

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

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loyalis_trans_master.db"
                )
                    .addMigrations(MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
