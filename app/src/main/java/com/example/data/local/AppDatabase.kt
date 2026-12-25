package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.ActivationCodeDao
import com.example.data.local.dao.AdminDao
import com.example.data.local.dao.AdminSettingsDao
import com.example.data.local.dao.BarangayDao
import com.example.data.local.dao.ResellerDao
import com.example.data.local.dao.TicketPromoDao
import com.example.data.local.dao.VoucherCodeDao
import com.example.data.local.dao.VoucherOrderDao
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherCodeEntity
import com.example.data.local.entity.VoucherOrderEntity

@Database(
    entities = [
        AdminEntity::class,
        ResellerEntity::class,
        ActivationCodeEntity::class,
        AdminSettingsEntity::class,
        TicketPromoEntity::class,
        VoucherOrderEntity::class,
        VoucherCodeEntity::class,
        BarangayEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun adminDao(): AdminDao
    abstract fun resellerDao(): ResellerDao
    abstract fun activationCodeDao(): ActivationCodeDao
    abstract fun adminSettingsDao(): AdminSettingsDao
    abstract fun ticketPromoDao(): TicketPromoDao
    abstract fun voucherOrderDao(): VoucherOrderDao
    abstract fun voucherCodeDao(): VoucherCodeDao
    abstract fun barangayDao(): BarangayDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `activation_codes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `code` TEXT NOT NULL,
                        `isUsed` INTEGER NOT NULL,
                        `presetCommissionRate` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `usedByResellerId` INTEGER,
                        `usedByResellerName` TEXT,
                        `usedByMobileNumber` TEXT,
                        `usedAt` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_activation_codes_code` ON `activation_codes` (`code`)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `admin_settings` (
                        `id` INTEGER NOT NULL,
                        `gcashAccountName` TEXT NOT NULL,
                        `gcashNumber` TEXT NOT NULL,
                        `gcashQrImagePath` TEXT,
                        `defaultPromosSeeded` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ticket_promos` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `price` REAL NOT NULL,
                        `mikrotikProfile` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `voucher_orders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `resellerId` INTEGER NOT NULL,
                        `resellerName` TEXT NOT NULL,
                        `resellerMobileNumber` TEXT NOT NULL,
                        `promoId` INTEGER NOT NULL,
                        `promoTitle` TEXT NOT NULL,
                        `mikrotikProfile` TEXT NOT NULL,
                        `unitPrice` REAL NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `totalPrice` REAL NOT NULL,
                        `commissionPercent` REAL NOT NULL,
                        `discountAmount` REAL NOT NULL,
                        `netAmountToPay` REAL NOT NULL,
                        `gcashRefNumber` TEXT NOT NULL,
                        `receiptImagePath` TEXT,
                        `status` TEXT NOT NULL,
                        `generatedCodes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `approvedAt` INTEGER
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `mikrotikIp` TEXT NOT NULL DEFAULT '192.168.88.1'")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `mikrotikUsername` TEXT NOT NULL DEFAULT 'admin'")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `mikrotikPassword` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `hotspotHeaderName` TEXT NOT NULL DEFAULT 'SanRamon'")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `hotspotServer` TEXT NOT NULL DEFAULT 'all'")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `voucherCodeLength` INTEGER NOT NULL DEFAULT 6")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `voucherCodeCharset` TEXT NOT NULL DEFAULT 'UPPER_ALPHANUMERIC'")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `mikrotikComment` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `hotspotHeaderName` TEXT NOT NULL DEFAULT 'SanRamon'")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `barangays` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `originLabel` TEXT NOT NULL,
                        `remoteHostPort` TEXT NOT NULL,
                        `apiMode` TEXT NOT NULL,
                        `apiUsername` TEXT NOT NULL,
                        `apiPassword` TEXT NOT NULL,
                        `hotspotServer` TEXT NOT NULL,
                        `hotspotHeaderName` TEXT NOT NULL,
                        `voucherCodeLength` INTEGER NOT NULL,
                        `voucherCodeCharset` TEXT NOT NULL,
                        `connectionStatus` TEXT NOT NULL,
                        `lastConnectionMessage` TEXT NOT NULL,
                        `lastTestedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `resellers` ADD COLUMN `barangayId` INTEGER")
                db.execSQL("ALTER TABLE `resellers` ADD COLUMN `originBarangay` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `activation_codes` ADD COLUMN `barangayId` INTEGER")
                db.execSQL("ALTER TABLE `activation_codes` ADD COLUMN `originBarangay` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `activation_codes` ADD COLUMN `createdBy` TEXT NOT NULL DEFAULT 'Admin'")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `barangayId` INTEGER")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `originBarangay` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `redeemedCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `rejectionReason` TEXT")
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `rejectedAt` INTEGER")
                db.execSQL("ALTER TABLE `admin_settings` ADD COLUMN `sampleBarangaysSeeded` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ticket_promos` ADD COLUMN `barangayId` INTEGER")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `batchItemsJson` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `voucher_orders` ADD COLUMN `purgedCodesCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `voucher_codes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orderId` INTEGER NOT NULL,
                        `resellerId` INTEGER NOT NULL,
                        `resellerMobileNumber` TEXT NOT NULL,
                        `barangayId` INTEGER,
                        `originBarangay` TEXT NOT NULL,
                        `code` TEXT NOT NULL,
                        `unitPrice` REAL NOT NULL,
                        `promoTitle` TEXT NOT NULL,
                        `mikrotikProfile` TEXT NOT NULL,
                        `hotspotHeaderName` TEXT NOT NULL,
                        `mikrotikComment` TEXT NOT NULL,
                        `uptimeSeconds` INTEGER NOT NULL,
                        `uptimeRaw` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `usageReason` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `used_at` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_voucher_codes_orderId_code` ON `voucher_codes` (`orderId`, `code`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_voucher_codes_status_used_at` ON `voucher_codes` (`status`, `used_at`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_voucher_codes_barangayId_status` ON `voucher_codes` (`barangayId`, `status`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_voucher_codes_resellerId_status` ON `voucher_codes` (`resellerId`, `status`)"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hotspot_voucher_db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
