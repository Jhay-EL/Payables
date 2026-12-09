package com.app.payables.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
class Migration5To6 : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // No schema changes needed, just removing destructive migration fallback
        // This migration preserves all existing data
    }
}

class Migration6To7 : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Create a new table with the desired schema (without cardName)
        db.execSQL(
            """
            CREATE TABLE new_custom_payment_methods (
                id TEXT NOT NULL,
                name TEXT NOT NULL,
                lastFourDigits TEXT NOT NULL,
                iconName TEXT NOT NULL,
                customIconUri TEXT,
                colorValue INTEGER NOT NULL,
                createdAt INTEGER NOT NULL,
                updatedAt INTEGER NOT NULL,
                PRIMARY KEY(id)
            )
        """.trimIndent(),
        )

        // Copy data from the old table to the new table
        db.execSQL(
            """
            INSERT INTO new_custom_payment_methods (id, name, lastFourDigits, iconName, customIconUri, colorValue, createdAt, updatedAt)
            SELECT id, name, lastFourDigits, iconName, customIconUri, colorValue, createdAt, updatedAt FROM custom_payment_methods
        """.trimIndent(),
        )

        // Drop the old table
        db.execSQL("DROP TABLE custom_payment_methods")

        // Rename the new table to the original table name
        db.execSQL("ALTER TABLE new_custom_payment_methods RENAME TO custom_payment_methods")
    }
}

class Migration7To8 : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Add indices for performance optimization
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_currency_isRecurring_billingCycle ON payables(currency, isRecurring, billingCycle)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_category ON payables(category)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_isPaused_isFinished ON payables(isPaused, isFinished)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_payables_billingDateMillis ON payables(billingDateMillis)")
    }
}

class Migration8To9 : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Create exchange_rates table for currency conversion caching
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS exchange_rates (
                currencyCode TEXT NOT NULL,
                rate REAL NOT NULL,
                baseCurrency TEXT NOT NULL,
                lastUpdatedAt INTEGER NOT NULL,
                PRIMARY KEY(currencyCode)
            )
        """.trimIndent(),
        )
    }
}

class Migration9To10 : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Add pausedAtMillis column to track when a payable was paused
        db.execSQL("ALTER TABLE payables ADD COLUMN pausedAtMillis INTEGER DEFAULT NULL")
    }
}

class Migration10To11 : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Add finishedAtMillis column to track when a payable was finished
        db.execSQL("ALTER TABLE payables ADD COLUMN finishedAtMillis INTEGER DEFAULT NULL")
    }
}

class Migration11To12 : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Add sortOrder column and seed deterministic initial indices matching prior sort order
        db.execSQL("ALTER TABLE categories ADD COLUMN sortOrder INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            UPDATE categories SET sortOrder = (
                SELECT COUNT(*)
                FROM categories AS other
                WHERE other.isDefault > categories.isDefault
                   OR (other.isDefault = categories.isDefault AND other.name < categories.name)
                   OR (other.isDefault = categories.isDefault AND other.name = categories.name AND other.id < categories.id)
            )
        """.trimIndent(),
        )
    }
}

class Migration12To13 : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE payables ADD COLUMN priceHistory TEXT NOT NULL DEFAULT '[]'")
    }
}

class Migration13To14 : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE payables ADD COLUMN paidThroughMillis INTEGER DEFAULT NULL")
    }
}

class Migration14To15 : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE payables ADD COLUMN duplicateSourceSignature TEXT DEFAULT NULL")
    }
}

class PayableTypeConverters {
    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    @TypeConverter
    fun fromPriceHistoryList(value: List<PriceHistoryEntry>?): String {
        return jsonCodec.encodeToString(value ?: emptyList())
    }

    @TypeConverter
    fun toPriceHistoryList(raw: String?): List<PriceHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            jsonCodec.decodeFromString<List<PriceHistoryEntry>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

@Database(
    entities = [Category::class, Payable::class, CustomPaymentMethod::class, ExchangeRate::class],
    version = 15,
    exportSchema = false,
)
@TypeConverters(PayableTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun payableDao(): PayableDao
    abstract fun customPaymentMethodDao(): CustomPaymentMethodDao
    abstract fun exchangeRateDao(): ExchangeRateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "payables_database",
                )
                .addCallback(DatabaseCallback())
                .addMigrations(Migration5To6(), Migration6To7(), Migration7To8(), Migration8To9(), Migration9To10(), Migration10To11(), Migration11To12(), Migration12To13(), Migration13To14(), Migration14To15()) // Add new migration
                .build() // Removed fallbackToDestructiveMigration for production stability
                INSTANCE = instance
                instance
            }
        }

        private class DatabaseCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        populateDatabase(database.categoryDao())
                    }
                }
            }
        }

        private suspend fun populateDatabase(categoryDao: CategoryDao) {
            // Create default categories that will always be present
            val defaultCategories = listOf(
                Category(id = "default_entertainment", name = "Entertainment", colorValue = Color(0xFFff6859).value.toLong(), iconName = "PlayArrow", count = "0", isDefault = true, sortOrder = 0),
                Category(id = "default_food_drink", name = "Food & Drink", colorValue = Color(0xFF72deff).value.toLong(), iconName = "Restaurant", count = "0", isDefault = true, sortOrder = 1),
                Category(id = "default_health_wellness", name = "Health & Wellness", colorValue = Color(0xFF1eb980).value.toLong(), iconName = "FitnessCenter", count = "0", isDefault = true, sortOrder = 2),
                Category(id = "default_retail_ecommerce", name = "Retail and E-commerce", colorValue = Color(0xFFffcf44).value.toLong(), iconName = "ShoppingCart", count = "0", isDefault = true, sortOrder = 3),
                Category(id = "default_software_productivity", name = "Software & Productivity", colorValue = Color(0xFFb15dff).value.toLong(), iconName = "Work", count = "0", isDefault = true, sortOrder = 4),
            )
            categoryDao.insertCategories(defaultCategories)
        }
    }
}
