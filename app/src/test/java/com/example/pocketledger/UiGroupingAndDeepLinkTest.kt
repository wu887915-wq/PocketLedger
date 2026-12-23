package com.example.pocketledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class UiGroupingAndDeepLinkTest {

    private fun utcTime(year: Int, month: Int, day: Int, hour: Int = 10): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis
    }

    @Test
    fun groupByDay_labelsTodayYesterdayAndOlderDatesWithSubtotals() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = utcTime(2026, 12, 23, 18)
        val latestRates = mapOf("CNY" to 1.0, "HKD" to 0.92)

        val txs = listOf(
            Transaction(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountInCents = 10000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "餐饮",
                timestamp = utcTime(2026, 12, 23, 12)
            ),
            Transaction(
                id = 2L,
                type = TransactionType.EXPENSE,
                amountInCents = 1000L,
                currency = "HKD",
                exchangeRateToBase = 0.92,
                category = "交通",
                timestamp = utcTime(2026, 12, 23, 8)
            ),
            Transaction(
                id = 3L,
                type = TransactionType.INCOME,
                amountInCents = 50000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "工资",
                timestamp = utcTime(2026, 12, 22, 15)
            ),
            Transaction(
                id = 4L,
                type = TransactionType.EXPENSE,
                amountInCents = 2500L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "学习",
                timestamp = utcTime(2026, 11, 5, 9)
            ),
            Transaction(
                id = 5L,
                type = TransactionType.EXPENSE,
                amountInCents = 4000L,
                currency = "CNY",
                exchangeRateToBase = 1.0,
                category = "购物",
                timestamp = utcTime(2025, 12, 31, 20)
            )
        )

        val groups = LedgerListGrouping.groupByDay(txs, latestRates, nowMillis = now, timeZone = utc)

        assertEquals(4, groups.size)

        assertEquals("今天", groups[0].title)
        assertEquals(2, groups[0].transactions.size)
        assertEquals(10920L, groups[0].totalExpenseCents)
        assertEquals(0L, groups[0].totalIncomeCents)

        assertEquals("昨天", groups[1].title)
        assertEquals(0L, groups[1].totalExpenseCents)
        assertEquals(50000L, groups[1].totalIncomeCents)

        assertEquals("11月5日", groups[2].title)
        assertEquals(2500L, groups[2].totalExpenseCents)

        assertEquals("2025年12月31日", groups[3].title)
        assertEquals(4000L, groups[3].totalExpenseCents)
    }

    @Test
    fun quickAddDeepLink_buildsAndParsesUrisCorrectly() {
        val plainUri = QuickAddDeepLink.buildUriString()
        assertEquals("pocketledger://quick-add", plainUri)
        assertEquals(QuickAddRequest(templateId = null), QuickAddDeepLink.parseUriString(plainUri))

        val templateUri = QuickAddDeepLink.buildUriString(templateId = 42L)
        assertEquals("pocketledger://quick-add?templateId=42", templateUri)
        assertEquals(QuickAddRequest(templateId = 42L), QuickAddDeepLink.parseUriString(templateUri))

        assertNull(QuickAddDeepLink.parseUriString(null))
        assertNull(QuickAddDeepLink.parseUriString("https://example.com/quick-add"))
        assertNull(QuickAddDeepLink.parseUriString("pocketledger://other"))
    }
}
