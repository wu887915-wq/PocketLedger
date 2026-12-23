package com.example.pocketledger

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "currencies")
data class CurrencyEntity(
    @PrimaryKey
    val code: String,
    val name: String,
    val symbol: String,
    val defaultRateToBase: Double,
    val isCustom: Boolean = false,
    val usageCount: Int = 0,
    val lastUsedAt: Long = 0L
)

@Entity(
    tableName = "categories",
    indices = [Index(value = ["type", "name"], unique = true, name = "index_categories_type_name")]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: TransactionType,
    val sortOrder: Int = 0,
    @ColumnInfo(defaultValue = "''")
    val icon: String = ""
)

@Entity(tableName = "templates")
data class TransactionTemplateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: TransactionType,
    val amountInCents: Long,
    val currency: String,
    val category: String,
    val note: String = "",
    val sortOrder: Int = 0
)

object DefaultLedgerSeed {
    val currencies: List<CurrencyEntity> = listOf(
        CurrencyEntity("CNY", "人民币", "¥", 1.0, isCustom = false, usageCount = 3, lastUsedAt = 3L),
        CurrencyEntity("HKD", "港币", "HK$", 0.92, isCustom = false, usageCount = 2, lastUsedAt = 2L),
        CurrencyEntity("USD", "美元", "$", 7.25, isCustom = false, usageCount = 1, lastUsedAt = 1L),
        CurrencyEntity("JPY", "日元", "JP¥", 0.048, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("EUR", "欧元", "€", 7.85, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("GBP", "英镑", "£", 9.20, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("SGD", "新加坡元", "S$", 5.40, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("AUD", "澳元", "A$", 4.75, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("CAD", "加元", "C$", 5.25, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("KRW", "韩元", "₩", 0.0052, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("CHF", "瑞士法郎", "CHF ", 8.15, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("THB", "泰铢", "฿", 0.21, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("MYR", "马来西亚林吉特", "RM", 1.62, isCustom = false, usageCount = 0, lastUsedAt = 0L),
        CurrencyEntity("NZD", "新西兰元", "NZ$", 4.35, isCustom = false, usageCount = 0, lastUsedAt = 0L)
    )

    val expenseCategorySeeds: List<Pair<String, String>> = listOf(
        "餐饮" to "🍜",
        "交通" to "🚇",
        "购物" to "🛍️",
        "娱乐" to "🎮",
        "学习" to "📚",
        "其他" to "📌"
    )

    val incomeCategorySeeds: List<Pair<String, String>> = listOf(
        "工资" to "💼",
        "奖金" to "🎁",
        "兼职" to "💻",
        "理财" to "📈",
        "报销" to "🧾",
        "其他" to "📌"
    )

    val expenseCategories: List<String> = expenseCategorySeeds.map { it.first }
    val incomeCategories: List<String> = incomeCategorySeeds.map { it.first }

    val emojiPresets: List<String> = listOf(
        "🍜", "☕", "🧋", "🍔", "🚇", "🚕", "✈️", "🛍️",
        "👕", "🏠", "💡", "💊", "🎮", "🎬", "📚", "🏋️",
        "🐾", "🎵", "💼", "🎁", "💻", "📈", "🧾", "📌",
        "🏷️", "🎉", "🌸", "💳"
    )

    const val FALLBACK_CATEGORY_EMOJI = "🏷️"
    const val AUTO_BOOKKEEPING_CATEGORY = "自动记账"
    const val AUTO_BOOKKEEPING_EMOJI = "🤖"

    private val defaultEmojiByName: Map<String, String> =
        (expenseCategorySeeds + incomeCategorySeeds + listOf(AUTO_BOOKKEEPING_CATEGORY to AUTO_BOOKKEEPING_EMOJI)).toMap()

    fun defaultEmojiFor(categoryName: String): String {
        return defaultEmojiByName[categoryName] ?: FALLBACK_CATEGORY_EMOJI
    }

    fun emojiFor(
        type: TransactionType,
        categoryName: String,
        categories: List<CategoryEntity>
    ): String {
        val exact = categories.firstOrNull { it.type == type && it.name == categoryName }?.icon
        if (!exact.isNullOrBlank()) return exact
        val anyType = categories.firstOrNull { it.name == categoryName }?.icon
        if (!anyType.isNullOrBlank()) return anyType
        return defaultEmojiFor(categoryName)
    }

    fun emojiForName(
        categoryName: String,
        categories: List<CategoryEntity>
    ): String {
        val matched = categories.firstOrNull { it.name == categoryName }?.icon
        if (!matched.isNullOrBlank()) return matched
        return defaultEmojiFor(categoryName)
    }

    fun symbolFor(code: String, currencyMap: Map<String, CurrencyEntity>): String {
        return currencyMap[code]?.symbol
            ?: currencies.find { it.code == code }?.symbol
            ?: "$code "
    }
}

object CurrencySelectorLogic {
    fun topCurrencies(
        allCurrencies: List<CurrencyEntity>,
        selectedCode: String? = null,
        topCount: Int = 3
    ): List<CurrencyEntity> {
        if (allCurrencies.isEmpty()) return emptyList()
        val sorted = allCurrencies.sortedWith(
            compareByDescending<CurrencyEntity> { it.usageCount }
                .thenByDescending { it.lastUsedAt }
                .thenBy { it.code }
        )
        val top = sorted.take(topCount).toMutableList()
        if (selectedCode != null && top.none { it.code == selectedCode }) {
            allCurrencies.find { it.code == selectedCode }?.let { top.add(it) }
        }
        return top
    }

    fun normalizeCurrencyCode(raw: String): String =
        raw.trim().uppercase()

    fun isValidCurrencyCode(code: String): Boolean =
        code.matches(Regex("^[A-Z]{2,6}$"))
}

object TemplateTransactionBuilder {
    fun resolveNote(template: TransactionTemplateEntity): String {
        val name = template.name.trim()
        val note = template.note.trim()
        return when {
            note.isEmpty() -> name
            name.isEmpty() -> note
            note.contains(name, ignoreCase = true) -> note
            else -> "$name · $note"
        }
    }

    fun buildFromTemplate(
        template: TransactionTemplateEntity,
        latestRates: Map<String, Double>,
        currencyMap: Map<String, CurrencyEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Transaction {
        val resolvedRate = if (template.currency == BASE_CURRENCY_CODE) {
            1.0
        } else {
            latestRates[template.currency]
                ?: currencyMap[template.currency]?.defaultRateToBase
                ?: DefaultLedgerSeed.currencies.find { it.code == template.currency }?.defaultRateToBase
                ?: 1.0
        }
        return Transaction(
            id = 0L,
            type = template.type,
            amountInCents = template.amountInCents,
            currency = template.currency,
            exchangeRateToBase = resolvedRate,
            rateStatus = RateStatus.LOCKED,
            category = template.category,
            note = resolveNote(template),
            timestamp = nowMillis
        )
    }
}
