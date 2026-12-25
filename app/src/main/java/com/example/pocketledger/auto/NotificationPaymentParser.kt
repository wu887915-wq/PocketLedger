package com.example.pocketledger.auto

import com.example.pocketledger.BASE_CURRENCY_CODE
import com.example.pocketledger.TransactionType

data class ParsedPaymentNotification(
    val sourcePackage: String,
    val sourceLabel: String,
    val type: TransactionType,
    val amountInCents: Long,
    val currencyCode: String,
    val note: String,
    val fingerprint: String,
    val isSimulator: Boolean = false
)

sealed class ParseOutcome {
    data class Matched(val payment: ParsedPaymentNotification) : ParseOutcome()
    data class Ignored(val reason: String) : ParseOutcome()
}

object NotificationPaymentParser {
    const val PACKAGE_WECHAT = "com.tencent.mm"
    const val PACKAGE_ALIPAY = "com.eg.android.AlipayGphone"
    const val PACKAGE_SELF_SIMULATOR = "com.example.pocketledger"
    const val TEST_NOTIFICATION_CHANNEL_ID = "pocket_ledger_auto_test"

    private val rejectKeywords = listOf(
        "验证码", "动态码", "校验码", "优惠券", "代金券", "红包封面",
        "支付失败", "扣款失败", "扣费失败", "余额不足", "账单已出",
        "还款提醒", "即将到期", "好友申请", "请求添加", "退款申请中",
        "待付款", "未支付", "登录提醒", "异地登录", "立减金即将过期"
    )

    private val wechatPaymentContextKeywords = listOf(
        "微信支付", "微信收款", "收款到账", "付款成功", "支付成功",
        "扣费成功", "扣款成功", "已支付", "已付款", "二维码收款",
        "赞赏码", "免密支付", "转账收款", "零钱支付", "消费成功",
        "收到一笔", "微信转账"
    )

    private val alipayPaymentContextKeywords = listOf(
        "支付宝", "支付成功", "付款成功", "扣款成功", "扣费成功",
        "已支付", "已付款", "消费", "支出", "收款", "到账",
        "花呗", "余额宝", "转账", "免密", "成功向"
    )

    private val incomeSignals = listOf(
        "收款", "到账", "收钱", "收到转账", "收到一笔",
        "转入", "退款成功", "已退回", "退回零钱", "收入"
    )

    private val expenseSignals = listOf(
        "支付", "付款", "扣款", "扣费", "消费",
        "支出", "转出", "已付", "免密", "花呗"
    )

    private const val NUMBER_PATTERN = "(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?"

    private val foldedCountPrefixRegex = Regex("^\\[\\d+条]\\s*")

    private val explicitCnyRegex = Regex(
        "(?:实扣|实付|实际扣款|扣除|折合|人民币|RMB|CNY)\\s*[¥￥]?\\s*($NUMBER_PATTERN)\\s*元?",
        RegexOption.IGNORE_CASE
    )

    private val prefixCurrencyRegex = Regex(
        "(HK\\$|US\\$|JP¥|S\\$|A\\$|C\\$|NZ\\$|MOP\\$|RM|CHF|HKD|USD|JPY|EUR|GBP|SGD|AUD|CAD|KRW|THB|MYR|NZD|CNY|RMB|¥|￥|\\$|€|£|₩|฿)\\s*($NUMBER_PATTERN)",
        RegexOption.IGNORE_CASE
    )

    private val suffixCurrencyRegex = Regex(
        "($NUMBER_PATTERN)\\s*(元|人民币|港币|港元|美元|美金|日元|欧元|英镑|新币|新加坡元|澳元|加元|韩元|泰铢|林吉特|澳门元|HKD|USD|JPY|EUR|GBP|SGD|AUD|CAD|KRW|THB|MYR|NZD|CNY|RMB)",
        RegexOption.IGNORE_CASE
    )

    // 兜底匹配无货币符号/无“元”的真实通知，例如：微信支付 / 已支付28.50
    private val actionBareAmountRegex = Regex(
        "(?:已支付|支付成功|已付款|付款成功|付款|扣费成功|扣费|扣款成功|扣款|消费|支出|收款到账|收款|到账|金额|支付)\\s*[:：]?\\s*($NUMBER_PATTERN)"
    )

    private val merchantPatterns = listOf(
        Regex("向([^，。,：:；;\\s]{1,20}?)(?:付款|支付|转账)"),
        Regex("在([^，。,：:；;\\s]{1,20}?)(?:消费|支付|付款)"),
        Regex("(?:商户|收款方|付款方|来自|商家)[:：]\\s*([^，。,；;\\n]{1,24})")
    )

    private data class AmountCandidate(
        val currencyCode: String,
        val amountInCents: Long,
        val isExplicitCnySettlement: Boolean
    )

    fun parse(
        packageName: String,
        title: String,
        text: String,
        channelId: String? = null,
        wechatEnabled: Boolean = true,
        alipayEnabled: Boolean = true
    ): ParsedPaymentNotification? {
        return when (val outcome = parseWithReason(packageName, title, text, channelId, wechatEnabled, alipayEnabled)) {
            is ParseOutcome.Matched -> outcome.payment
            is ParseOutcome.Ignored -> null
        }
    }

    fun parseWithReason(
        packageName: String,
        title: String,
        text: String,
        channelId: String? = null,
        wechatEnabled: Boolean = true,
        alipayEnabled: Boolean = true
    ): ParseOutcome {
        val isSimulator = packageName == PACKAGE_SELF_SIMULATOR &&
                channelId == TEST_NOTIFICATION_CHANNEL_ID

        val effectivePackage = when {
            isSimulator -> if (title.contains("支付宝") || text.contains("支付宝")) {
                PACKAGE_ALIPAY
            } else {
                PACKAGE_WECHAT
            }
            packageName == PACKAGE_WECHAT && wechatEnabled -> PACKAGE_WECHAT
            packageName == PACKAGE_ALIPAY && alipayEnabled -> PACKAGE_ALIPAY
            else -> return ParseOutcome.Ignored("非监听目标或开关未开启")
        }

        val cleanTitle = foldedCountPrefixRegex.replace(title.trim(), "").trim()
        val cleanText = foldedCountPrefixRegex.replace(text.trim(), "").trim()
        val fullText = "$cleanTitle $cleanText".trim()
        if (fullText.isEmpty()) return ParseOutcome.Ignored("通知内容为空")

        // 1. 排除明确的非交易通知
        val rejected = rejectKeywords.firstOrNull { fullText.contains(it, ignoreCase = true) }
        if (rejected != null) {
            return ParseOutcome.Ignored("已过滤非交易词($rejected)")
        }

        // 2. 校验来源支付上下文，过滤普通聊天和营销消息
        val hasContext = when (effectivePackage) {
            PACKAGE_WECHAT -> wechatPaymentContextKeywords.any { fullText.contains(it) }
            PACKAGE_ALIPAY -> alipayPaymentContextKeywords.any { fullText.contains(it) }
            else -> false
        }
        if (!hasContext) return ParseOutcome.Ignored("未命中支付上下文")

        // 3. 判定收支类型（优先匹配明确收入词，避免「微信支付：收款到账」误判为支出）
        val type = when {
            incomeSignals.any { fullText.contains(it) } -> TransactionType.INCOME
            expenseSignals.any { fullText.contains(it) } -> TransactionType.EXPENSE
            else -> return ParseOutcome.Ignored("未识别收支方向")
        }

        // 4. 提取币种与整数分值（优先人民币实扣价，其次外币原价，最后裸数字金额）
        val chosen = pickBestAmount(fullText) ?: return ParseOutcome.Ignored("未识别有效金额")
        if (chosen.amountInCents <= 0L) return ParseOutcome.Ignored("金额无效")

        val sourceLabel = if (effectivePackage == PACKAGE_ALIPAY) "支付宝" else "微信支付"
        val note = buildNote(sourceLabel, cleanTitle, cleanText)
        val normalizedSnippet = fullText.replace(Regex("\\s+"), " ").take(48)
        val fingerprint = "$effectivePackage|${type.name}|${chosen.currencyCode}|${chosen.amountInCents}|$normalizedSnippet"

        return ParseOutcome.Matched(
            ParsedPaymentNotification(
                sourcePackage = effectivePackage,
                sourceLabel = sourceLabel,
                type = type,
                amountInCents = chosen.amountInCents,
                currencyCode = chosen.currencyCode,
                note = note,
                fingerprint = fingerprint,
                isSimulator = isSimulator
            )
        )
    }

    private fun pickBestAmount(fullText: String): AmountCandidate? {
        val candidates = mutableListOf<AmountCandidate>()

        explicitCnyRegex.findAll(fullText).forEach { match ->
            val cents = parseDecimalToCents(match.groupValues[1])
            if (cents != null && cents > 0L) {
                candidates.add(AmountCandidate(BASE_CURRENCY_CODE, cents, isExplicitCnySettlement = true))
            }
        }

        prefixCurrencyRegex.findAll(fullText).forEach { match ->
            val code = mapTokenToCurrencyCode(match.groupValues[1])
            val cents = parseDecimalToCents(match.groupValues[2])
            if (code != null && cents != null && cents > 0L) {
                candidates.add(AmountCandidate(code, cents, isExplicitCnySettlement = false))
            }
        }

        suffixCurrencyRegex.findAll(fullText).forEach { match ->
            val cents = parseDecimalToCents(match.groupValues[1])
            val code = mapTokenToCurrencyCode(match.groupValues[2])
            if (code != null && cents != null && cents > 0L) {
                candidates.add(AmountCandidate(code, cents, isExplicitCnySettlement = false))
            }
        }

        if (candidates.isEmpty()) {
            actionBareAmountRegex.findAll(fullText).forEach { match ->
                val cents = parseDecimalToCents(match.groupValues[1])
                if (cents != null && cents > 0L) {
                    candidates.add(AmountCandidate(BASE_CURRENCY_CODE, cents, isExplicitCnySettlement = false))
                }
            }
        }

        if (candidates.isEmpty()) return null

        // 若通知同时列出外币和人民币实扣（如微信汇率卡），优先按人民币实扣金额入账
        candidates.firstOrNull { it.isExplicitCnySettlement }?.let { return it }
        // 否则若有明确外币，按外币入账
        candidates.firstOrNull { it.currencyCode != BASE_CURRENCY_CODE }?.let { return it }
        // 默认人民币
        return candidates.first()
    }

    fun parseDecimalToCents(rawNumber: String): Long? {
        val cleaned = rawNumber.replace(",", "").trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.')
        if (parts.size > 2) return null
        val whole = parts[0].toLongOrNull() ?: return null
        if (whole < 0L || whole > 100_000_000L) return null
        val fracCents = when {
            parts.size == 1 -> 0L
            parts[1].isEmpty() -> 0L
            parts[1].length == 1 -> (parts[1].toLongOrNull() ?: return null) * 10L
            parts[1].length == 2 -> parts[1].toLongOrNull() ?: return null
            else -> return null
        }
        return whole * 100L + fracCents
    }

    private fun mapTokenToCurrencyCode(rawToken: String): String? {
        return when (rawToken.trim().uppercase()) {
            "¥", "￥", "元", "人民币", "CNY", "RMB" -> BASE_CURRENCY_CODE
            "HK$", "HKD", "港币", "港元" -> "HKD"
            "US$", "$", "USD", "美元", "美金" -> "USD"
            "JP¥", "JPY", "日元" -> "JPY"
            "€", "EUR", "欧元" -> "EUR"
            "£", "GBP", "英镑" -> "GBP"
            "S$", "SGD", "新币", "新加坡元" -> "SGD"
            "A$", "AUD", "澳元" -> "AUD"
            "C$", "CAD", "加元" -> "CAD"
            "₩", "KRW", "韩元" -> "KRW"
            "CHF" -> "CHF"
            "฿", "THB", "泰铢" -> "THB"
            "RM", "MYR", "林吉特" -> "MYR"
            "NZ$", "NZD" -> "NZD"
            "MOP$", "澳门元" -> "MOP"
            else -> null
        }
    }

    private fun buildNote(sourceLabel: String, title: String, text: String): String {
        val combined = "$title $text"
        for (pattern in merchantPatterns) {
            val found = pattern.find(combined)?.groupValues?.getOrNull(1)?.trim()
            if (!found.isNullOrBlank()) {
                return "$sourceLabel · $found"
            }
        }
        val snippet = text.ifBlank { title }
            .replace(Regex("\\s+"), " ")
            .removePrefix("$sourceLabel：")
            .removePrefix("$sourceLabel:")
            .trim()
            .take(36)
        return if (snippet.isNotBlank()) "$sourceLabel · $snippet" else sourceLabel
    }
}
