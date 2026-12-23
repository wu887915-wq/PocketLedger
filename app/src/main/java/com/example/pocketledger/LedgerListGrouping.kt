package com.example.pocketledger

import java.net.URI
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class DayTransactionGroup(
    val dayKey: String,
    val title: String,
    val transactions: List<Transaction>,
    val totalExpenseCents: Long,
    val totalIncomeCents: Long
)

object LedgerListGrouping {
    fun groupByDay(
        transactions: List<Transaction>,
        latestRates: Map<String, Double>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<DayTransactionGroup> {
        if (transactions.isEmpty()) return emptyList()

        val todayCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val todayYear = todayCal.get(Calendar.YEAR)
        val todayKey = dayKeyFor(todayCal)

        val yesterdayCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = dayKeyFor(yesterdayCal)

        val buckets = LinkedHashMap<String, MutableList<Transaction>>()
        val labelByKey = LinkedHashMap<String, String>()
        val txCal = Calendar.getInstance(timeZone)

        for (tx in transactions) {
            txCal.timeInMillis = tx.timestamp
            val key = dayKeyFor(txCal)
            buckets.getOrPut(key) { mutableListOf() }.add(tx)
            if (key !in labelByKey) {
                val txYear = txCal.get(Calendar.YEAR)
                val txMonth = txCal.get(Calendar.MONTH) + 1
                val txDay = txCal.get(Calendar.DAY_OF_MONTH)
                labelByKey[key] = when {
                    key == todayKey -> "今天"
                    key == yesterdayKey -> "昨天"
                    txYear == todayYear -> String.format(Locale.US, "%d月%d日", txMonth, txDay)
                    else -> String.format(Locale.US, "%04d年%d月%d日", txYear, txMonth, txDay)
                }
            }
        }

        return buckets.entries.map { (key, list) ->
            var expenseCents = 0L
            var incomeCents = 0L
            for (tx in list) {
                val baseCents = tx.effectiveBaseAmountInCents(latestRates)
                when (tx.type) {
                    TransactionType.EXPENSE -> expenseCents += baseCents
                    TransactionType.INCOME -> incomeCents += baseCents
                }
            }
            DayTransactionGroup(
                dayKey = key,
                title = labelByKey[key] ?: key,
                transactions = list,
                totalExpenseCents = expenseCents,
                totalIncomeCents = incomeCents
            )
        }
    }

    private fun dayKeyFor(cal: Calendar): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}

data class QuickAddRequest(
    val templateId: Long? = null
)

object QuickAddDeepLink {
    const val SCHEME = "pocketledger"
    const val HOST = "quick-add"
    const val QUERY_TEMPLATE_ID = "templateId"

    fun buildUriString(templateId: Long? = null): String {
        return if (templateId != null && templateId > 0L) {
            "$SCHEME://$HOST?$QUERY_TEMPLATE_ID=$templateId"
        } else {
            "$SCHEME://$HOST"
        }
    }

    fun parseUriString(uriString: String?): QuickAddRequest? {
        if (uriString.isNullOrBlank()) return null
        val uri = runCatching { URI(uriString) }.getOrNull() ?: return null
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        if (!HOST.equals(uri.host, ignoreCase = true)) return null

        val templateId = uri.rawQuery
            ?.split('&')
            ?.mapNotNull { pair ->
                val parts = pair.split('=', limit = 2)
                if (parts.size == 2 && parts[0] == QUERY_TEMPLATE_ID) {
                    parts[1].toLongOrNull()
                } else {
                    null
                }
            }
            ?.firstOrNull { it > 0L }

        return QuickAddRequest(templateId = templateId)
    }
}
