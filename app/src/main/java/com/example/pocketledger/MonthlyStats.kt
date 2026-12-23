package com.example.pocketledger

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class YearMonthKey(
    val year: Int,
    val month: Int
) {
    init {
        require(month in 1..12) { "month must be in 1..12, got $month" }
    }

    fun previous(): YearMonthKey = if (month == 1) {
        YearMonthKey(year - 1, 12)
    } else {
        YearMonthKey(year, month - 1)
    }

    fun next(): YearMonthKey = if (month == 12) {
        YearMonthKey(year + 1, 1)
    } else {
        YearMonthKey(year, month + 1)
    }

    fun toMillisRange(timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val startCal = Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month - 1, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            add(Calendar.MONTH, 1)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun displayLabel(): String = String.format(Locale.US, "%04d年%02d月", year, month)

    fun fileKey(): String = String.format(Locale.US, "%04d-%02d", year, month)

    companion object {
        fun current(timeZone: TimeZone = TimeZone.getDefault()): YearMonthKey {
            val cal = Calendar.getInstance(timeZone)
            return YearMonthKey(
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1
            )
        }
    }
}

data class CategoryStat(
    val category: String,
    val amountInCents: Long,
    val count: Int,
    val ratio: Double
) {
    val percentage: Double
        get() = ratio * 100.0
}

data class MonthlyReport(
    val yearMonth: YearMonthKey,
    val transactions: List<Transaction>,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val balanceCents: Long,
    val expenseCategories: List<CategoryStat>,
    val incomeCategories: List<CategoryStat>,
    val estimatedCount: Int
)

object MonthlyStatsCalculator {
    private class CategoryAccumulator(
        var totalCents: Long = 0L,
        var count: Int = 0
    )

    fun calculate(
        yearMonth: YearMonthKey,
        transactions: List<Transaction>,
        latestRates: Map<String, Double>
    ): MonthlyReport {
        var totalExpenseCents = 0L
        var totalIncomeCents = 0L
        var estimatedCount = 0

        val expenseMap = LinkedHashMap<String, CategoryAccumulator>()
        val incomeMap = LinkedHashMap<String, CategoryAccumulator>()

        for (tx in transactions) {
            val baseCents = tx.effectiveBaseAmountInCents(latestRates)
            if (tx.currency != BASE_CURRENCY_CODE && tx.rateStatus == RateStatus.ESTIMATED) {
                estimatedCount++
            }
            when (tx.type) {
                TransactionType.EXPENSE -> {
                    totalExpenseCents += baseCents
                    val acc = expenseMap.getOrPut(tx.category) { CategoryAccumulator() }
                    acc.totalCents += baseCents
                    acc.count += 1
                }
                TransactionType.INCOME -> {
                    totalIncomeCents += baseCents
                    val acc = incomeMap.getOrPut(tx.category) { CategoryAccumulator() }
                    acc.totalCents += baseCents
                    acc.count += 1
                }
            }
        }

        val expenseCategories = buildCategoryStats(expenseMap, totalExpenseCents)
        val incomeCategories = buildCategoryStats(incomeMap, totalIncomeCents)

        return MonthlyReport(
            yearMonth = yearMonth,
            transactions = transactions,
            totalExpenseCents = totalExpenseCents,
            totalIncomeCents = totalIncomeCents,
            balanceCents = totalIncomeCents - totalExpenseCents,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            estimatedCount = estimatedCount
        )
    }

    private fun buildCategoryStats(
        buckets: Map<String, CategoryAccumulator>,
        typeTotalCents: Long
    ): List<CategoryStat> {
        return buckets.entries
            .map { (category, acc) ->
                val ratio = if (typeTotalCents > 0L) {
                    acc.totalCents.toDouble() / typeTotalCents.toDouble()
                } else {
                    0.0
                }
                CategoryStat(
                    category = category,
                    amountInCents = acc.totalCents,
                    count = acc.count,
                    ratio = ratio
                )
            }
            .sortedWith(
                compareByDescending<CategoryStat> { it.amountInCents }
                    .thenBy { it.category }
            )
    }
}
