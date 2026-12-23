package com.example.pocketledger

enum class SearchTypeFilter(val label: String) {
    ALL("全部"),
    EXPENSE("支出"),
    INCOME("收入")
}

data class SearchResult(
    val matches: List<Transaction>,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long,
    val hasActiveQuery: Boolean
)

object TransactionSearchLogic {
    fun search(
        transactions: List<Transaction>,
        query: String,
        typeFilter: SearchTypeFilter,
        latestRates: Map<String, Double>
    ): SearchResult {
        val tokens = query.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        val hasActiveQuery = tokens.isNotEmpty() || typeFilter != SearchTypeFilter.ALL
        if (!hasActiveQuery) {
            return SearchResult(
                matches = emptyList(),
                totalExpenseCents = 0L,
                totalIncomeCents = 0L,
                hasActiveQuery = false
            )
        }

        val matches = transactions.filter { tx ->
            val typeMatched = when (typeFilter) {
                SearchTypeFilter.ALL -> true
                SearchTypeFilter.EXPENSE -> tx.type == TransactionType.EXPENSE
                SearchTypeFilter.INCOME -> tx.type == TransactionType.INCOME
            }
            if (!typeMatched) return@filter false

            tokens.all { token ->
                tx.category.contains(token, ignoreCase = true) ||
                        tx.note.contains(token, ignoreCase = true)
            }
        }

        var expenseCents = 0L
        var incomeCents = 0L
        for (tx in matches) {
            val baseCents = tx.effectiveBaseAmountInCents(latestRates)
            when (tx.type) {
                TransactionType.EXPENSE -> expenseCents += baseCents
                TransactionType.INCOME -> incomeCents += baseCents
            }
        }

        return SearchResult(
            matches = matches,
            totalExpenseCents = expenseCents,
            totalIncomeCents = incomeCents,
            hasActiveQuery = true
        )
    }
}
