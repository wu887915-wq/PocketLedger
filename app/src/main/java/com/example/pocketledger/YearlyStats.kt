package com.example.pocketledger

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class YearKey(
    val year: Int
) {
    fun previous(): YearKey = YearKey(year - 1)

    fun next(): YearKey = YearKey(year + 1)

    fun toMillisRange(timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val startCal = Calendar.getInstance(timeZone).apply {
            clear()
            set(year, Calendar.JANUARY, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = (startCal.clone() as Calendar).apply {
            add(Calendar.YEAR, 1)
        }
        return startCal.timeInMillis to endCal.timeInMillis
    }

    fun displayLabel(): String = String.format(Locale.US, "%04d年", year)

    fun fileKey(): String = String.format(Locale.US, "%04d", year)

    companion object {
        fun current(timeZone: TimeZone = TimeZone.getDefault()): YearKey {
            val cal = Calendar.getInstance(timeZone)
            return YearKey(cal.get(Calendar.YEAR))
        }
    }
}

data class MonthlyTrendPoint(
    val month: Int,
    val expenseCents: Long,
    val incomeCents: Long
) {
    val balanceCents: Long
        get() = incomeCents - expenseCents
}

data class YearlyReport(
    val year: YearKey,
    val transactions: List<Transaction>,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val balanceCents: Long,
    val expenseCategories: List<CategoryStat>,
    val incomeCategories: List<CategoryStat>,
    val monthlyTrends: List<MonthlyTrendPoint>,
    val estimatedCount: Int
)

object YearlyStatsCalculator {
    private class CategoryAccumulator(
        var totalCents: Long = 0L,
        var count: Int = 0
    )

    fun calculate(
        year: YearKey,
        transactions: List<Transaction>,
        latestRates: Map<String, Double>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): YearlyReport {
        var totalExpenseCents = 0L
        var totalIncomeCents = 0L
        var estimatedCount = 0

        val monthlyExpense = LongArray(12)
        val monthlyIncome = LongArray(12)
        val expenseMap = LinkedHashMap<String, CategoryAccumulator>()
        val incomeMap = LinkedHashMap<String, CategoryAccumulator>()
        val cal = Calendar.getInstance(timeZone)

        for (tx in transactions) {
            val baseCents = tx.effectiveBaseAmountInCents(latestRates)
            if (tx.currency != BASE_CURRENCY_CODE && tx.rateStatus == RateStatus.ESTIMATED) {
                estimatedCount++
            }
            cal.timeInMillis = tx.timestamp
            val monthIndex = cal.get(Calendar.MONTH).coerceIn(0, 11)

            when (tx.type) {
                TransactionType.EXPENSE -> {
                    totalExpenseCents += baseCents
                    monthlyExpense[monthIndex] += baseCents
                    val acc = expenseMap.getOrPut(tx.category) { CategoryAccumulator() }
                    acc.totalCents += baseCents
                    acc.count += 1
                }
                TransactionType.INCOME -> {
                    totalIncomeCents += baseCents
                    monthlyIncome[monthIndex] += baseCents
                    val acc = incomeMap.getOrPut(tx.category) { CategoryAccumulator() }
                    acc.totalCents += baseCents
                    acc.count += 1
                }
            }
        }

        val trends = (0 until 12).map { idx ->
            MonthlyTrendPoint(
                month = idx + 1,
                expenseCents = monthlyExpense[idx],
                incomeCents = monthlyIncome[idx]
            )
        }

        return YearlyReport(
            year = year,
            transactions = transactions,
            totalExpenseCents = totalExpenseCents,
            totalIncomeCents = totalIncomeCents,
            balanceCents = totalIncomeCents - totalExpenseCents,
            expenseCategories = buildCategoryStats(expenseMap, totalExpenseCents),
            incomeCategories = buildCategoryStats(incomeMap, totalIncomeCents),
            monthlyTrends = trends,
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
