package com.example.pocketledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class MonthlyStatsAndCsvTest {

    @Test
    fun yearMonthKey_navigationAndBoundaries() {
        val utc = TimeZone.getTimeZone("UTC")

        assertEquals(YearMonthKey(2025, 12), YearMonthKey(2026, 1).previous())
        assertEquals(YearMonthKey(2027, 1), YearMonthKey(2026, 12).next())
        assertEquals("2026年03月", YearMonthKey(2026, 3).displayLabel())
        assertEquals("2026-03", YearMonthKey(2026, 3).fileKey())

        // 2024 is a leap year -> 29 days in February
        val (feb2024Start, feb2024End) = YearMonthKey(2024, 2).toMillisRange(utc)
        assertEquals(29L * 24L * 60L * 60L * 1000L, feb2024End - feb2024Start)

        // 2026 is not a leap year -> 28 days in February
        val (feb2026Start, feb2026End) = YearMonthKey(2026, 2).toMillisRange(utc)
        assertEquals(28L * 24L * 60L * 60L * 1000L, feb2026End - feb2026Start)

        // December rollover -> 31 days
        val (dec2026Start, dec2026End) = YearMonthKey(2026, 12).toMillisRange(utc)
        val (jan2027Start, _) = YearMonthKey(2027, 1).toMillisRange(utc)
        assertEquals(jan2027Start, dec2026End)
        assertEquals(31L * 24L * 60L * 60L * 1000L, dec2026End - dec2026Start)
    }

    @Test
    fun calculate_respectsLockedAndEstimatedRates() {
        val ym = YearMonthKey(2026, 12)
        val latestRates = mapOf(
            Currency.CNY to 1.0,
            Currency.USD to 7.30,
            Currency.HKD to 0.95
            // Intentionally omit JPY to verify fallback to exchangeRateToBase
        )

        val transactions = listOf(
            // 100.00 CNY -> 10000 cents
            Transaction(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = Currency.CNY,
                exchangeRateToBase = 1.0,
                rateStatus = RateStatus.LOCKED,
                category = "餐饮",
                timestamp = 1_796_000_000_000L
            ),
            // 10.00 USD LOCKED at 7.10 (must NOT use latestRates 7.30) -> 7100 cents
            Transaction(
                id = 2L,
                type = TransactionType.EXPENSE,
                amountInCents = 1000L,
                currency = Currency.USD,
                exchangeRateToBase = 7.10,
                rateStatus = RateStatus.LOCKED,
                category = "购物",
                timestamp = 1_796_100_000_000L
            ),
            // 100.00 HKD ESTIMATED (stored 0.90, must use latestRates 0.95) -> 9500 cents
            Transaction(
                id = 3L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = Currency.HKD,
                exchangeRateToBase = 0.90,
                rateStatus = RateStatus.ESTIMATED,
                category = "餐饮",
                timestamp = 1_796_200_000_000L
            ),
            // 10000.00 JPY ESTIMATED (fallback to 0.048) -> 48000 cents
            Transaction(
                id = 4L,
                type = TransactionType.INCOME,
                amountInCents = 1_000_000L,
                currency = Currency.JPY,
                exchangeRateToBase = 0.048,
                rateStatus = RateStatus.ESTIMATED,
                category = "其他",
                timestamp = 1_796_300_000_000L
            )
        )

        val report = MonthlyStatsCalculator.calculate(ym, transactions, latestRates)

        // Expense: 10000 + 7100 + 9500 = 26600 cents
        assertEquals(26600L, report.totalExpenseCents)
        // Income: 48000 cents
        assertEquals(48000L, report.totalIncomeCents)
        // Balance: 48000 - 26600 = 21400 cents
        assertEquals(21400L, report.balanceCents)
        // Estimated foreign transactions: HKD + JPY = 2
        assertEquals(2, report.estimatedCount)

        // Expense categories sorted descending: 餐饮 (19500) then 购物 (7100)
        assertEquals(2, report.expenseCategories.size)
        assertEquals("餐饮", report.expenseCategories[0].category)
        assertEquals(19500L, report.expenseCategories[0].amountInCents)
        assertEquals(2, report.expenseCategories[0].count)
        assertEquals(19500.0 / 26600.0, report.expenseCategories[0].ratio, 1e-6)

        assertEquals("购物", report.expenseCategories[1].category)
        assertEquals(7100L, report.expenseCategories[1].amountInCents)
        assertEquals(1, report.expenseCategories[1].count)
        assertEquals(7100.0 / 26600.0, report.expenseCategories[1].ratio, 1e-6)

        // Income category: 其他 (100%)
        assertEquals(1, report.incomeCategories.size)
        assertEquals("其他", report.incomeCategories[0].category)
        assertEquals(48000L, report.incomeCategories[0].amountInCents)
        assertEquals(1.0, report.incomeCategories[0].ratio, 1e-6)
    }

    @Test
    fun calculate_emptyMonthReturnsZeroes() {
        val report = MonthlyStatsCalculator.calculate(
            yearMonth = YearMonthKey(2026, 5),
            transactions = emptyList(),
            latestRates = mapOf(Currency.CNY to 1.0)
        )

        assertEquals(0L, report.totalExpenseCents)
        assertEquals(0L, report.totalIncomeCents)
        assertEquals(0L, report.balanceCents)
        assertEquals(0, report.estimatedCount)
        assertTrue(report.expenseCategories.isEmpty())
        assertTrue(report.incomeCategories.isEmpty())
    }

    @Test
    fun csvExporter_formatsAndEscapesCorrectly() {
        val utc = TimeZone.getTimeZone("UTC")
        val ym = YearMonthKey(2026, 12)
        val latestRates = mapOf(
            Currency.CNY to 1.0,
            Currency.USD to 7.25,
            Currency.HKD to 0.94
        )

        assertEquals("PocketLedger_2026-12.csv", CsvReportExporter.defaultFileName(ym))
        assertEquals("0.05", CsvReportExporter.formatCentsPlain(5L))
        assertEquals("-12.50", CsvReportExporter.formatCentsPlain(-1250L))
        assertEquals("\"午饭, \"\"双拼\"\"\"", CsvReportExporter.escapeCsvField("午饭, \"双拼\""))

        val (startMillis, _) = ym.toMillisRange(utc)
        val txs = listOf(
            Transaction(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountInCents = 1000L,
                currency = Currency.USD,
                exchangeRateToBase = 7.10,
                rateStatus = RateStatus.LOCKED,
                category = "购物",
                note = "耳机, \"限定版\"",
                timestamp = startMillis + 3_600_000L
            ),
            Transaction(
                id = 2L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = Currency.HKD,
                exchangeRateToBase = 0.90,
                rateStatus = RateStatus.ESTIMATED,
                category = "交通",
                note = "机场快线",
                timestamp = startMillis + 7_200_000L
            )
        )

        val report = MonthlyStatsCalculator.calculate(ym, txs, latestRates)
        val csv = CsvReportExporter.buildMonthlyCsv(report, latestRates, utc)

        assertTrue(csv.startsWith("\uFEFF日期时间,类型,分类,原币种,原币种金额,折算汇率(->CNY),汇率状态,折合人民币(CNY),备注\r\n"))
        // Locked USD uses 7.10 -> 71.00, with properly escaped note
        assertTrue(csv.contains("2026-12-01 01:00,支出,购物,USD,10.00,7.1000,已锁定,71.00,\"耳机, \"\"限定版\"\"\"\r\n"))
        // Estimated HKD uses latestRates 0.94 -> 94.00
        assertTrue(csv.contains("2026-12-01 02:00,支出,交通,HKD,100.00,0.9400,实时预估,94.00,机场快线\r\n"))
        // Monthly summary & category breakdown
        assertTrue(csv.contains("总支出(CNY),165.00\r\n"))
        assertTrue(csv.contains("总收入(CNY),0.00\r\n"))
        assertTrue(csv.contains("月度结余(CNY),-165.00\r\n"))
        assertTrue(csv.contains("支出分类统计,笔数,折合人民币(CNY),占比\r\n"))
        assertTrue(csv.contains("交通,1,94.00,57.0%\r\n"))
        assertTrue(csv.contains("购物,1,71.00,43.0%\r\n"))
    }
}
