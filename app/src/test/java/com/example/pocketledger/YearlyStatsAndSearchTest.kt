package com.example.pocketledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class YearlyStatsAndSearchTest {

    private fun utcTimestamp(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, 12, 0, 0)
        }.timeInMillis
    }

    @Test
    fun yearKey_navigationAndLeapYearBoundaries() {
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals(YearKey(2025), YearKey(2026).previous())
        assertEquals(YearKey(2027), YearKey(2026).next())
        assertEquals("2026年", YearKey(2026).displayLabel())
        assertEquals("2026", YearKey(2026).fileKey())

        val (start2024, end2024) = YearKey(2024).toMillisRange(utc)
        assertEquals(366L * 24L * 60L * 60L * 1000L, end2024 - start2024)

        val (start2026, end2026) = YearKey(2026).toMillisRange(utc)
        assertEquals(365L * 24L * 60L * 60L * 1000L, end2026 - start2026)
    }

    @Test
    fun yearlyStatsAndCsv_aggregatesMonthlyTrendsAndRates() {
        val utc = TimeZone.getTimeZone("UTC")
        val year = YearKey(2026)
        val latestRates = mapOf(
            "CNY" to 1.0,
            "USD" to 7.30,
            "HKD" to 0.95
        )

        val txs = listOf(
            Transaction(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                rateStatus = RateStatus.LOCKED,
                category = "餐饮",
                note = "新年聚餐",
                timestamp = utcTimestamp(2026, 1, 15)
            ),
            Transaction(
                id = 2L,
                type = TransactionType.INCOME,
                amountInCents = 50000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                rateStatus = RateStatus.LOCKED,
                category = "工资",
                note = "一月工资",
                timestamp = utcTimestamp(2026, 1, 25)
            ),
            // Locked USD at 7.10 -> 7100 cents in March
            Transaction(
                id = 3L,
                type = TransactionType.EXPENSE,
                amountInCents = 1000L,
                currency = "USD",
                exchangeRateToBase = 7.10,
                rateStatus = RateStatus.LOCKED,
                category = "购物",
                note = "耳机",
                timestamp = utcTimestamp(2026, 3, 10)
            ),
            // Estimated HKD uses latestRates 0.95 -> 9500 cents in December
            Transaction(
                id = 4L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = "HKD",
                exchangeRateToBase = 0.90,
                rateStatus = RateStatus.ESTIMATED,
                category = "餐饮",
                note = "圣诞晚餐",
                timestamp = utcTimestamp(2026, 12, 24)
            )
        )

        val report = YearlyStatsCalculator.calculate(year, txs, latestRates, utc)

        assertEquals(26600L, report.totalExpenseCents)
        assertEquals(50000L, report.totalIncomeCents)
        assertEquals(23400L, report.balanceCents)
        assertEquals(1, report.estimatedCount)
        assertEquals(12, report.monthlyTrends.size)

        // Check specific month points
        assertEquals(MonthlyTrendPoint(1, 10000L, 50000L), report.monthlyTrends[0])
        assertEquals(MonthlyTrendPoint(2, 0L, 0L), report.monthlyTrends[1])
        assertEquals(MonthlyTrendPoint(3, 7100L, 0L), report.monthlyTrends[2])
        assertEquals(MonthlyTrendPoint(12, 9500L, 0L), report.monthlyTrends[11])

        // Categories: 餐饮 (19500) then 购物 (7100)
        assertEquals("餐饮", report.expenseCategories[0].category)
        assertEquals(19500L, report.expenseCategories[0].amountInCents)
        assertEquals("购物", report.expenseCategories[1].category)
        assertEquals(7100L, report.expenseCategories[1].amountInCents)

        // Yearly CSV
        assertEquals("PocketLedger_2026.csv", CsvReportExporter.defaultYearlyFileName(year))
        val csv = CsvReportExporter.buildYearlyCsv(report, latestRates, utc)
        assertTrue(csv.startsWith("\uFEFF日期时间,类型,分类"))
        assertTrue(csv.contains("年度汇总,2026年\r\n"))
        assertTrue(csv.contains("月度收支趋势,支出(CNY),收入(CNY),结余(CNY)\r\n"))
        assertTrue(csv.contains("1月,100.00,500.00,400.00\r\n"))
        assertTrue(csv.contains("2月,0.00,0.00,0.00\r\n"))
        assertTrue(csv.contains("3月,71.00,0.00,-71.00\r\n"))
        assertTrue(csv.contains("12月,95.00,0.00,-95.00\r\n"))
    }

    @Test
    fun transactionSearch_filtersByCategoryNoteMultiTokenAndType() {
        val latestRates = mapOf("CNY" to 1.0, "HKD" to 0.92)
        val txs = listOf(
            Transaction(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountInCents = 3500L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "餐饮",
                note = "Starbucks Coffee"
            ),
            Transaction(
                id = 2L,
                type = TransactionType.EXPENSE,
                amountInCents = 1000L,
                currency = "HKD",
                exchangeRateToBase = 0.92,
                rateStatus = RateStatus.LOCKED,
                category = "交通",
                note = "地铁每日通勤"
            ),
            Transaction(
                id = 3L,
                type = TransactionType.INCOME,
                amountInCents = 20000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "报销",
                note = "通勤交通补贴"
            )
        )

        // Empty query + ALL -> idle state
        val idle = TransactionSearchLogic.search(txs, "   ", SearchTypeFilter.ALL, latestRates)
        assertFalse(idle.hasActiveQuery)
        assertTrue(idle.matches.isEmpty())

        // Case-insensitive note search
        val coffee = TransactionSearchLogic.search(txs, "coffee", SearchTypeFilter.ALL, latestRates)
        assertTrue(coffee.hasActiveQuery)
        assertEquals(listOf(1L), coffee.matches.map { it.id })
        assertEquals(3500L, coffee.totalExpenseCents)
        assertEquals(0L, coffee.totalIncomeCents)

        // Keyword matching both category & note across types
        val commute = TransactionSearchLogic.search(txs, "通勤", SearchTypeFilter.ALL, latestRates)
        assertEquals(listOf(2L, 3L), commute.matches.map { it.id })
        assertEquals(920L, commute.totalExpenseCents)
        assertEquals(20000L, commute.totalIncomeCents)

        // Multi-token search (category + note)
        val multi = TransactionSearchLogic.search(txs, "交通 地铁", SearchTypeFilter.ALL, latestRates)
        assertEquals(listOf(2L), multi.matches.map { it.id })

        // Type-only filter
        val incomeOnly = TransactionSearchLogic.search(txs, "", SearchTypeFilter.INCOME, latestRates)
        assertTrue(incomeOnly.hasActiveQuery)
        assertEquals(listOf(3L), incomeOnly.matches.map { it.id })
        assertEquals(20000L, incomeOnly.totalIncomeCents)
    }
}
