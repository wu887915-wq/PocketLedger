package com.example.pocketledger

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

enum class TransactionType {
    EXPENSE, INCOME
}

enum class RateStatus {
    LOCKED,
    ESTIMATED
}

enum class Currency(
    val code: String,
    val symbol: String,
    val defaultRateToBase: Double
) {
    CNY("CNY", "¥", 1.0),
    HKD("HKD", "HK$", 0.92),
    USD("USD", "$", 7.25),
    JPY("JPY", "JP¥", 0.048)
}

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val type: TransactionType,
    val amountInCents: Long,
    val currency: Currency,
    val exchangeRateToBase: Double,
    val rateStatus: RateStatus = RateStatus.LOCKED,
    val category: String,
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
) {
    fun effectiveRate(latestRates: Map< Currency, Double >): Double {
        if (currency == Currency.CNY) return 1.0
        return if (rateStatus == RateStatus.ESTIMATED) {
            latestRates[currency] ?: exchangeRateToBase
        } else {
            exchangeRateToBase
        }
    }

    fun effectiveBaseAmountInCents(latestRates: Map< Currency, Double >): Long {
        if (currency == Currency.CNY) return amountInCents
        return (amountInCents * effectiveRate(latestRates)).roundToLong()
    }
}

fun isFutureDate(timestamp: Long): Boolean {
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    val today = Calendar.getInstance()
    val targetDay = target.get(Calendar.YEAR) * 10000 +
            (target.get(Calendar.MONTH) + 1) * 100 +
            target.get(Calendar.DAY_OF_MONTH)
    val todayDay = today.get(Calendar.YEAR) * 10000 +
            (today.get(Calendar.MONTH) + 1) * 100 +
            today.get(Calendar.DAY_OF_MONTH)
    return targetDay > todayDay
}

fun formatDateKey(timestamp: Long): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    return sdf.format(Date(timestamp))
}