package com.example.pocketledger

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction as RoomTransaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

class LedgerConverters {
    @TypeConverter
    fun fromTransactionType(value: TransactionType): String = value.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType =
        TransactionType.entries.find { it.name == value } ?: TransactionType.EXPENSE

    @TypeConverter
    fun fromRateStatus(value: RateStatus): String = value.name

    @TypeConverter
    fun toRateStatus(value: String): RateStatus =
        RateStatus.entries.find { it.name == value } ?: RateStatus.LOCKED
}

@Dao
interface TransactionDao {
    // 返回 Flow：数据库里有任何增删改，首页列表和汇总会自动刷新
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE timestamp >= :startMillis AND timestamp < :endMillis ORDER BY timestamp DESC")
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE timestamp >= :startMillis AND timestamp < :endMillis ORDER BY timestamp DESC")
    suspend fun getByDateRange(startMillis: Long, endMillis: Long): List<Transaction>

    @Query("SELECT * FROM transactions WHERE rateStatus = 'ESTIMATED'")
    suspend fun getEstimatedTransactions(): List<Transaction>

    // id = 0 时自动新增，id > 0 时自动更新原记录
    @Upsert
    suspend fun upsert(transaction: Transaction)

    @Delete
    suspend fun delete(transaction: Transaction)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY sortOrder ASC, id ASC")
    fun observeByType(type: TransactionType): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE type = :type AND name = :name LIMIT 1")
    suspend fun findByTypeAndName(type: TransactionType, name: String): CategoryEntity?

    @Upsert
    suspend fun upsert(category: CategoryEntity)

    @Delete
    suspend fun delete(category: CategoryEntity)

    @Query("UPDATE transactions SET category = :newName WHERE type = :type AND category = :oldName")
    suspend fun updateTransactionCategoryName(type: TransactionType, oldName: String, newName: String)

    @Query("UPDATE templates SET category = :newName WHERE type = :type AND category = :oldName")
    suspend fun updateTemplateCategoryName(type: TransactionType, oldName: String, newName: String)

    @RoomTransaction
    suspend fun updateCategory(category: CategoryEntity, newName: String, newIcon: String) {
        upsert(category.copy(name = newName, icon = newIcon))
        if (category.name != newName) {
            updateTransactionCategoryName(category.type, category.name, newName)
            updateTemplateCategoryName(category.type, category.name, newName)
        }
    }
}

@Dao
interface CurrencyDao {
    @Query("SELECT * FROM currencies ORDER BY usageCount DESC, lastUsedAt DESC, code ASC")
    fun observeAll(): Flow<List<CurrencyEntity>>

    @Query("SELECT * FROM currencies ORDER BY usageCount DESC, lastUsedAt DESC, code ASC")
    suspend fun getAll(): List<CurrencyEntity>

    @Upsert
    suspend fun upsert(currency: CurrencyEntity)

    @Delete
    suspend fun delete(currency: CurrencyEntity)

    @Query("UPDATE currencies SET usageCount = usageCount + 1, lastUsedAt = :usedAt WHERE code = :code")
    suspend fun recordUsage(code: String, usedAt: Long)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY sortOrder ASC, id DESC")
    fun observeAll(): Flow<List<TransactionTemplateEntity>>

    @Query("SELECT * FROM templates ORDER BY sortOrder ASC, id DESC LIMIT :limit")
    suspend fun getTopTemplates(limit: Int): List<TransactionTemplateEntity>

    @Query("SELECT * FROM templates WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionTemplateEntity?

    @Upsert
    suspend fun upsert(template: TransactionTemplateEntity)

    @Delete
    suspend fun delete(template: TransactionTemplateEntity)
}

@Database(
    entities = [
        Transaction::class,
        CategoryEntity::class,
        CurrencyEntity::class,
        TransactionTemplateEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(LedgerConverters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun templateDao(): TemplateDao

    companion object {
        @Volatile
        private var INSTANCE: LedgerDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `currencies` (
                        `code` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `symbol` TEXT NOT NULL,
                        `defaultRateToBase` REAL NOT NULL,
                        `isCustom` INTEGER NOT NULL,
                        `usageCount` INTEGER NOT NULL,
                        `lastUsedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`code`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_type_name`
                    ON `categories` (`type`, `name`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `templates` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amountInCents` INTEGER NOT NULL,
                        `currency` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                seedCurrencies(db)
                DefaultLedgerSeed.expenseCategories.forEachIndexed { index, name ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO `categories` (`name`, `type`, `sortOrder`) VALUES (?, ?, ?)",
                        arrayOf<Any>(name, TransactionType.EXPENSE.name, index)
                    )
                }
                DefaultLedgerSeed.incomeCategories.forEachIndexed { index, name ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO `categories` (`name`, `type`, `sortOrder`) VALUES (?, ?, ?)",
                        arrayOf<Any>(name, TransactionType.INCOME.name, index)
                    )
                }

                // 兼容历史账单中已使用的分类名
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `categories` (`name`, `type`, `sortOrder`)
                    SELECT DISTINCT `category`, `type`, 100
                    FROM `transactions`
                    WHERE `category` != ''
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `icon` TEXT NOT NULL DEFAULT ''")
                for ((name, emoji) in DefaultLedgerSeed.expenseCategorySeeds) {
                    db.execSQL(
                        "UPDATE `categories` SET `icon` = ? WHERE `type` = ? AND `name` = ? AND `icon` = ''",
                        arrayOf<Any>(emoji, TransactionType.EXPENSE.name, name)
                    )
                }
                for ((name, emoji) in DefaultLedgerSeed.incomeCategorySeeds) {
                    db.execSQL(
                        "UPDATE `categories` SET `icon` = ? WHERE `type` = ? AND `name` = ? AND `icon` = ''",
                        arrayOf<Any>(emoji, TransactionType.INCOME.name, name)
                    )
                }
                db.execSQL(
                    "UPDATE `categories` SET `icon` = ? WHERE `icon` = ''",
                    arrayOf<Any>(DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI)
                )
            }
        }

        private val seedCallback = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                seedCurrencies(db)
                DefaultLedgerSeed.expenseCategorySeeds.forEachIndexed { index, (name, emoji) ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO `categories` (`name`, `type`, `sortOrder`, `icon`) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(name, TransactionType.EXPENSE.name, index, emoji)
                    )
                }
                DefaultLedgerSeed.incomeCategorySeeds.forEachIndexed { index, (name, emoji) ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO `categories` (`name`, `type`, `sortOrder`, `icon`) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(name, TransactionType.INCOME.name, index, emoji)
                    )
                }
            }
        }

        private fun seedCurrencies(db: SupportSQLiteDatabase) {
            for (c in DefaultLedgerSeed.currencies) {
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `currencies`
                    (`code`, `name`, `symbol`, `defaultRateToBase`, `isCustom`, `usageCount`, `lastUsedAt`)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any>(
                        c.code,
                        c.name,
                        c.symbol,
                        c.defaultRateToBase,
                        if (c.isCustom) 1 else 0,
                        c.usageCount,
                        c.lastUsedAt
                    )
                )
            }
        }

        fun getInstance(context: Context): LedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LedgerDatabase::class.java,
                    "pocket_ledger.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .addCallback(seedCallback)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
