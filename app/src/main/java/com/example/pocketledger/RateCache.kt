package com.example.pocketledger

import android.content.Context

object RateCache {
    private const val PREF_NAME = "pocket_ledger_rate_cache"
    private const val KEY_SYNC_DATE = "last_sync_date"

    fun saveRates(
        context: Context,
        rates: Map<String, Double>,
        dateLabel: String
    ) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            rates.forEach { (code, rate) ->
                putString("rate_$code", rate.toString())
            }
            if (dateLabel.isNotBlank()) {
                putString(KEY_SYNC_DATE, dateLabel)
            }
            apply()
        }
    }

    fun loadRates(
        context: Context,
        currencies: List<CurrencyEntity> = DefaultLedgerSeed.currencies
    ): Map<String, Double> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val result = mutableMapOf(BASE_CURRENCY_CODE to 1.0)
        currencies.forEach { currency ->
            val rate = if (currency.code == BASE_CURRENCY_CODE) {
                1.0
            } else {
                prefs.getString("rate_${currency.code}", null)?.toDoubleOrNull()
                    ?: currency.defaultRateToBase
            }
            result[currency.code] = rate
        }
        return result
    }

    fun loadSyncDate(context: Context): String? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SYNC_DATE, null)
    }
}
