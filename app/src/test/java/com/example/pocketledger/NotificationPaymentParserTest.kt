package com.example.pocketledger

import com.example.pocketledger.auto.NotificationPaymentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationPaymentParserTest {

    @Test
    fun parse_wechatExpenseAndIncome() {
        val expense = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "微信支付：向星巴克付款¥18.50，已支付成功"
        )
        assertNotNull(expense)
        assertEquals(TransactionType.EXPENSE, expense!!.type)
        assertEquals(1850L, expense.amountInCents)
        assertEquals("CNY", expense.currencyCode)
        assertEquals("微信支付 · 星巴克", expense.note)

        val income = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "微信支付：收款到账66.00元"
        )
        assertNotNull(income)
        assertEquals(TransactionType.INCOME, income!!.type)
        assertEquals(6600L, income.amountInCents)
        assertEquals("CNY", income.currencyCode)
    }

    @Test
    fun parse_alipayThousandSeparatorAndForeignCurrencies() {
        val largeCny = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_ALIPAY,
            title = "支付宝",
            text = "在山姆超市消费1,280.50元，付款成功"
        )
        assertNotNull(largeCny)
        assertEquals(TransactionType.EXPENSE, largeCny!!.type)
        assertEquals(128050L, largeCny.amountInCents)
        assertEquals("CNY", largeCny.currencyCode)
        assertEquals("支付宝 · 山姆超市", largeCny.note)

        val hkd = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_ALIPAY,
            title = "支付宝",
            text = "在港铁站消费HK$45.00，付款成功"
        )
        assertNotNull(hkd)
        assertEquals("HKD", hkd!!.currencyCode)
        assertEquals(4500L, hkd.amountInCents)

        val usd = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "微信支付：已支付USD 12.50"
        )
        assertNotNull(usd)
        assertEquals("USD", usd!!.currencyCode)
        assertEquals(1250L, usd.amountInCents)

        val jpy = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_ALIPAY,
            title = "支付宝",
            text = "付款成功 JP¥1500"
        )
        assertNotNull(jpy)
        assertEquals("JPY", jpy!!.currencyCode)
        assertEquals(150000L, jpy.amountInCents)

        val eur = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_ALIPAY,
            title = "支付宝",
            text = "消费€9.90，已付款"
        )
        assertNotNull(eur)
        assertEquals("EUR", eur!!.currencyCode)
        assertEquals(990L, eur.amountInCents)
    }

    @Test
    fun parse_dualCurrencyPrefersActualCnyDeduction() {
        val fxCard = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "微信支付：消费HK$50.00，已从零钱扣除人民币46.00元"
        )
        assertNotNull(fxCard)
        assertEquals(TransactionType.EXPENSE, fxCard!!.type)
        assertEquals("CNY", fxCard.currencyCode)
        assertEquals(4600L, fxCard.amountInCents)
    }

    @Test
    fun parse_rejectsChatNoiseFailuresAndUnknownApps() {
        // Normal WeChat friend chat mentioning money -> MUST ignore
        assertNull(
            NotificationPaymentParser.parse(
                packageName = NotificationPaymentParser.PACKAGE_WECHAT,
                title = "小明",
                text = "我刚花了50元买了午饭"
            )
        )

        // Verification code -> MUST ignore
        assertNull(
            NotificationPaymentParser.parse(
                packageName = NotificationPaymentParser.PACKAGE_ALIPAY,
                title = "支付宝",
                text = "您的支付验证码为123456，请勿泄露"
            )
        )

        // Failed payment -> MUST ignore
        assertNull(
            NotificationPaymentParser.parse(
                packageName = NotificationPaymentParser.PACKAGE_WECHAT,
                title = "微信支付",
                text = "微信支付：扣款失败，余额不足¥18.50"
            )
        )

        // Bank app not in whitelist -> MUST ignore (avoids duplicates)
        assertNull(
            NotificationPaymentParser.parse(
                packageName = "com.icbc",
                title = "工商银行",
                text = "您尾号1234的银行卡消费支出人民币18.50元"
            )
        )

        // Self simulator only accepted on dedicated test channel
        assertNull(
            NotificationPaymentParser.parse(
                packageName = NotificationPaymentParser.PACKAGE_SELF_SIMULATOR,
                title = "微信支付",
                text = "微信支付：付款¥18.50",
                channelId = "other_channel"
            )
        )
        val simOk = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_SELF_SIMULATOR,
            title = "微信支付",
            text = "微信支付：付款¥18.50",
            channelId = NotificationPaymentParser.TEST_NOTIFICATION_CHANNEL_ID
        )
        assertNotNull(simOk)
        assertEquals(1850L, simOk!!.amountInCents)
    }

    @Test
    fun parse_realWechatBareAmountAndFoldedPrefix() {
        // Real WeChat format: title="微信支付", text="已支付28.50" (no ¥ and no 元)
        val bare = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "已支付28.50"
        )
        assertNotNull(bare)
        assertEquals(TransactionType.EXPENSE, bare!!.type)
        assertEquals("CNY", bare.currencyCode)
        assertEquals(2850L, bare.amountInCents)

        // Folded notification prefix: "[2条]微信支付: 已支付 35.80元"
        val folded = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "[2条]微信支付: 已支付 35.80元"
        )
        assertNotNull(folded)
        assertEquals(TransactionType.EXPENSE, folded!!.type)
        assertEquals("CNY", folded.currencyCode)
        assertEquals(3580L, folded.amountInCents)

        // Real WeChat format with ¥: title="微信支付", text="已支付¥19.90"
        val withSymbol = NotificationPaymentParser.parse(
            packageName = NotificationPaymentParser.PACKAGE_WECHAT,
            title = "微信支付",
            text = "已支付¥19.90"
        )
        assertNotNull(withSymbol)
        assertEquals(1990L, withSymbol!!.amountInCents)
    }
}
