package com.shelfguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.shelfguard.app.data.local.converter.Converters
import com.shelfguard.app.data.local.dao.BatchDao
import com.shelfguard.app.data.local.dao.ProductDao
import com.shelfguard.app.data.local.dao.SyncMutationDao
import com.shelfguard.app.data.local.entity.BatchEntity
import com.shelfguard.app.data.local.entity.ProductEntity
import com.shelfguard.app.data.local.entity.SyncMutationEntity

@Database(
    entities = [
        ProductEntity::class,
        BatchEntity::class,
        SyncMutationEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun productDao(): ProductDao
    abstract fun batchDao(): BatchDao
    abstract fun syncMutationDao(): SyncMutationDao

    companion object {
        const val DATABASE_NAME = "shelfguard_db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN image_path TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN store_id TEXT NOT NULL DEFAULT 'DEFAULT_STORE'")
                db.execSQL("ALTER TABLE inventory_batches ADD COLUMN store_id TEXT NOT NULL DEFAULT 'DEFAULT_STORE'")
                db.execSQL("ALTER TABLE inventory_batches ADD COLUMN user_id TEXT NOT NULL DEFAULT 'DEFAULT_USER'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_products_store_id ON products(store_id)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS inventory_batches_new (
                        batch_id TEXT NOT NULL PRIMARY KEY,
                        barcode TEXT NOT NULL,
                        production_date TEXT,
                        expiry_date TEXT NOT NULL,
                        warning_trigger_date TEXT NOT NULL,
                        discount_trigger_date TEXT NOT NULL,
                        status TEXT NOT NULL,
                        created_at INTEGER NOT NULL,
                        handled_at INTEGER,
                        store_id TEXT NOT NULL,
                        user_id TEXT NOT NULL,
                        shelf_note TEXT NOT NULL DEFAULT '',
                        sync_status INTEGER NOT NULL,
                        FOREIGN KEY(barcode) REFERENCES products(barcode) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO inventory_batches_new (
                        batch_id, barcode, production_date, expiry_date,
                        warning_trigger_date, discount_trigger_date, status,
                        created_at, handled_at, store_id, user_id, shelf_note, sync_status
                    )
                    SELECT
                        batch_id, barcode, production_date, expiry_date,
                        warning_trigger_date, discount_trigger_date, status,
                        created_at, handled_at, store_id, user_id, '', sync_status
                    FROM inventory_batches
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE inventory_batches")
                db.execSQL("ALTER TABLE inventory_batches_new RENAME TO inventory_batches")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_batches_barcode ON inventory_batches(barcode)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_batches_store_id_user_id_barcode_expiry_date ON inventory_batches(store_id, user_id, barcode, expiry_date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_batches_store_id_user_id_status_warning_trigger_date_expiry_date ON inventory_batches(store_id, user_id, status, warning_trigger_date, expiry_date)")
            }
        }

        fun buildDatabase(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }
    }
}
