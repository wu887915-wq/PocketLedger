package com.example.pocketledger

import android.content.Context

object RateCache {
    private const val PREF_NAME = "pocket_ledger_rate_cache"
    private const val KEY_SYNC_DATE = "last_sync_date"

    fun saveRates(
        context: Context,
        rates: Map< Currency, Double >,
        dateLabel: String
    ) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            rates.forEach { (currency, rate) ->
                putString("rate_${currency.code}", rate.toString())
            }
            putString(KEY_SYNC_DATE, dateLabel)
            apply()
        }
    }

    fun loadRates(context: Context): Map< Currency, Double > {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return Currency.entries.associateWith { currency ->
            prefs.getString("rate_${currency.code}", null)?.toDoubleOrNull()
                ?: currency.defaultRateToBase
        }
    }

    fun loadSyncDate(context: Context): String? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_SYNC_DATE, null)
    }
}