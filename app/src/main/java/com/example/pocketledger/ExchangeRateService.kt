package com.example.pocketledger

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ExchangeRateService {
    private const val BASE_URL = "https://api.frankfurter.dev/v1"

    suspend fun fetchLatestRatesToCny(): Pair< Map< Currency, Double >, String >? =
        withContext(Dispatchers.IO) {
            val foreignCodes = Currency.entries
                .filter { it != Currency.CNY }
                .joinToString(",") { it.code }
            val url = "$BASE_URL/latest?base=CNY&symbols=$foreignCodes"
            val json = requestJson(url) ?: return@withContext null

            val rateDate = json.optString("date", "")
            val ratesObj = json.optJSONObject("rates") ?: return@withContext null

            val result = mutableMapOf(Currency.CNY to 1.0)
            Currency.entries.filter { it != Currency.CNY }.forEach { currency ->
                val cnyToForeign = ratesObj.optDouble(currency.code, -1.0)
                if (cnyToForeign > 0.0) {
                    result[currency] = 1.0 / cnyToForeign
                }
            }
            result to rateDate
        }

    suspend fun fetchRateToCnyForDate(
        currency: Currency,
        timestamp: Long
    ): Pair< Double, String >? = withContext(Dispatchers.IO) {
        if (currency == Currency.CNY) return@withContext (1.0 to "基准币种")

        val dateSegment = if (isFutureDate(timestamp)) {
            "latest"
        } else {
            formatDateKey(timestamp)
        }
        val url = "$BASE_URL/$dateSegment?base=${currency.code}&symbols=CNY"
        val json = requestJson(url) ?: return@withContext null

        val actualDate = json.optString("date", dateSegment)
        val rate = json.optJSONObject("rates")?.optDouble("CNY", -1.0) ?: -1.0
        if (rate > 0.0) rate to actualDate else null
    }

    private fun requestJson(urlString: String): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}