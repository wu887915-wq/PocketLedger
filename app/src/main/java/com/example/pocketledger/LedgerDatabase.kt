package com.example.pocketledger

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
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

    @TypeConverter
    fun fromCurrency(value: Currency): String = value.name

    @TypeConverter
    fun toCurrency(value: String): Currency =
        Currency.entries.find { it.name == value } ?: Currency.CNY
}

@Dao
interface TransactionDao {
    // 返回 Flow：数据库里有任何增删改，首页列表和汇总会自动刷新
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun observeAll(): Flow< List< Transaction > >

    @Query("SELECT * FROM transactions WHERE timestamp >= :startMillis AND timestamp < :endMillis ORDER BY timestamp DESC")
    fun observeByDateRange(startMillis: Long, endMillis: Long): Flow< List< Transaction > >

    @Query("SELECT * FROM transactions WHERE rateStatus = 'ESTIMATED'")
    suspend fun getEstimatedTransactions(): List< Transaction >

    // id = 0 时自动新增，id > 0 时自动更新原记录
    @Upsert
    suspend fun upsert(transaction: Transaction)

    @Delete
    suspend fun delete(transaction: Transaction)
}

@Database(
    entities = [Transaction::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(LedgerConverters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao

    companion object {
        @Volatile
        private var INSTANCE: LedgerDatabase? = null

        fun getInstance(context: Context): LedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LedgerDatabase::class.java,
                    "pocket_ledger.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}