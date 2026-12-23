package com.example.pocketledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomConfigAndTemplateTest {

    @Test
    fun topCurrencies_picksTop3ByUsageAndPreservesSelected() {
        val list = listOf(
            CurrencyEntity("CNY", "人民币", "¥", 1.0, usageCount = 5, lastUsedAt = 100L),
            CurrencyEntity("HKD", "港币", "HK$", 0.92, usageCount = 10, lastUsedAt = 200L),
            CurrencyEntity("USD", "美元", "$", 7.25, usageCount = 3, lastUsedAt = 150L),
            CurrencyEntity("EUR", "欧元", "€", 7.85, usageCount = 5, lastUsedAt = 300L),
            CurrencyEntity("MOP", "澳门元", "MOP$", 0.89, isCustom = true, usageCount = 0, lastUsedAt = 0L)
        )

        // Top 3 should be HKD (10), EUR (5, lastUsed 300), CNY (5, lastUsed 100)
        val top3 = CurrencySelectorLogic.topCurrencies(list, selectedCode = "HKD", topCount = 3)
        assertEquals(listOf("HKD", "EUR", "CNY"), top3.map { it.code })

        // Selecting MOP outside top 3 appends MOP so user still sees selected currency
        val withSelected = CurrencySelectorLogic.topCurrencies(list, selectedCode = "MOP", topCount = 3)
        assertEquals(listOf("HKD", "EUR", "CNY", "MOP"), withSelected.map { it.code })
    }

    @Test
    fun currencyCodeValidationAndFrankfurterFilter() {
        assertEquals("MOP", CurrencySelectorLogic.normalizeCurrencyCode(" mop "))
        assertTrue(CurrencySelectorLogic.isValidCurrencyCode("MOP"))
        assertTrue(CurrencySelectorLogic.isValidCurrencyCode("USDT"))
        assertFalse(CurrencySelectorLogic.isValidCurrencyCode("A"))
        assertFalse(CurrencySelectorLogic.isValidCurrencyCode("123"))

        val filtered = ExchangeRateService.filterFrankfurterForeignCodes(
            listOf("CNY", "HKD", "USD", "MOP", "TWD", "eur", "HKD")
        )
        assertEquals(listOf("EUR", "HKD", "USD"), filtered)
        assertTrue(ExchangeRateService.isSupportedOnline("CNY"))
        assertTrue(ExchangeRateService.isSupportedOnline("EUR"))
        assertFalse(ExchangeRateService.isSupportedOnline("MOP"))
    }

    @Test
    fun templateBuilder_createsLockedTransactionWithProperRates() {
        val now = 1_798_000_000_000L
        val currencyMap = mapOf(
            "CNY" to CurrencyEntity("CNY", "人民币", "¥", 1.0),
            "HKD" to CurrencyEntity("HKD", "港币", "HK$", 0.92),
            "MOP" to CurrencyEntity("MOP", "澳门元", "MOP$", 0.89, isCustom = true)
        )
        val latestRates = mapOf(
            "CNY" to 1.0,
            "HKD" to 0.945
        )

        val hkdCommute = TransactionTemplateEntity(
            id = 1L,
            name = "每日通勤",
            type = TransactionType.EXPENSE,
            amountInCents = 1250L,
            currency = "HKD",
            category = "交通",
            note = "地铁往返"
        )
        val txHkd = TemplateTransactionBuilder.buildFromTemplate(hkdCommute, latestRates, currencyMap, now)
        assertEquals(0L, txHkd.id)
        assertEquals(1250L, txHkd.amountInCents)
        assertEquals("HKD", txHkd.currency)
        assertEquals(0.945, txHkd.exchangeRateToBase, 1e-6)
        assertEquals(RateStatus.LOCKED, txHkd.rateStatus)
        assertEquals("交通", txHkd.category)
        assertEquals("每日通勤 · 地铁往返", txHkd.note)
        assertEquals(now, txHkd.timestamp)

        // Custom currency not in latestRates falls back to CurrencyEntity.defaultRateToBase
        // Blank template note falls back to template name so search can find it
        val mopSnack = TransactionTemplateEntity(
            id = 2L,
            name = "下午茶",
            type = TransactionType.EXPENSE,
            amountInCents = 3000L,
            currency = "MOP",
            category = "餐饮"
        )
        val txMop = TemplateTransactionBuilder.buildFromTemplate(mopSnack, latestRates, currencyMap, now)
        assertEquals(0.89, txMop.exchangeRateToBase, 1e-6)
        assertEquals(RateStatus.LOCKED, txMop.rateStatus)
        assertEquals("下午茶", txMop.note)

        // Base currency always uses 1.0; note already containing template name does not duplicate
        val cnySalary = TransactionTemplateEntity(
            id = 3L,
            name = "补贴",
            type = TransactionType.INCOME,
            amountInCents = 50000L,
            currency = "CNY",
            category = "其他",
            note = "交通补贴"
        )
        val txCny = TemplateTransactionBuilder.buildFromTemplate(cnySalary, latestRates, currencyMap, now)
        assertEquals(1.0, txCny.exchangeRateToBase, 1e-6)
        assertEquals(TransactionType.INCOME, txCny.type)
        assertEquals("交通补贴", txCny.note)
    }

    @Test
    fun categoryEmojiLookup_prefersCustomEmojiWithFallbacks() {
        val categories = listOf(
            CategoryEntity(id = 1L, name = "餐饮", type = TransactionType.EXPENSE, icon = "🍣"),
            CategoryEntity(id = 2L, name = "咖啡", type = TransactionType.EXPENSE, icon = "☕"),
            CategoryEntity(id = 3L, name = "空图标", type = TransactionType.EXPENSE, icon = "")
        )

        // Custom overridden emoji on built-in category
        assertEquals("🍣", DefaultLedgerSeed.emojiFor(TransactionType.EXPENSE, "餐饮", categories))
        // Custom category emoji
        assertEquals("☕", DefaultLedgerSeed.emojiFor(TransactionType.EXPENSE, "咖啡", categories))
        // Blank icon falls back to default or generic tag
        assertEquals(DefaultLedgerSeed.FALLBACK_CATEGORY_EMOJI, DefaultLedgerSeed.emojiFor(TransactionType.EXPENSE, "空图标", categories))
        // Built-in category not in list falls back to seed emoji
        assertEquals("🚇", DefaultLedgerSeed.emojiFor(TransactionType.EXPENSE, "交通", categories))
    }
}
