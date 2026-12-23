package com.example.pocketledger

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ExchangeRateService {
    private const val BASE_URL = "https://api.frankfurter.dev/v1"

    val FRANKFURTER_SUPPORTED_CODES: Set<String> = setOf(
        "AUD", "BGN", "BRL", "CAD", "CHF", "CNY", "CZK", "DKK",
        "EUR", "GBP", "HKD", "HUF", "IDR", "ILS", "INR", "ISK",
        "JPY", "KRW", "MXN", "MYR", "NOK", "NZD", "PHP", "PLN",
        "RON", "SEK", "SGD", "THB", "TRY", "USD", "ZAR"
    )

    fun filterFrankfurterForeignCodes(currencyCodes: Collection<String>): List<String> =
        currencyCodes
            .map { it.trim().uppercase() }
            .filter { it != BASE_CURRENCY_CODE && it in FRANKFURTER_SUPPORTED_CODES }
            .distinct()
            .sorted()

    fun isSupportedOnline(currencyCode: String): Boolean {
        val normalized = currencyCode.trim().uppercase()
        return normalized == BASE_CURRENCY_CODE || normalized in FRANKFURTER_SUPPORTED_CODES
    }

    suspend fun fetchLatestRatesToCny(
        currencyCodes: Collection<String> = DefaultLedgerSeed.currencies.map { it.code }
    ): Pair<Map<String, Double>, String>? = withContext(Dispatchers.IO) {
        val foreignCodes = filterFrankfurterForeignCodes(currencyCodes)
        if (foreignCodes.isEmpty()) {
            return@withContext mapOf(BASE_CURRENCY_CODE to 1.0) to ""
        }

        val url = "$BASE_URL/latest?base=$BASE_CURRENCY_CODE&symbols=${foreignCodes.joinToString(",")}"
        val json = requestJson(url) ?: return@withContext null

        val rateDate = json.optString("date", "")
        val ratesObj = json.optJSONObject("rates") ?: return@withContext null

        val result = mutableMapOf(BASE_CURRENCY_CODE to 1.0)
        foreignCodes.forEach { code ->
            val cnyToForeign = ratesObj.optDouble(code, -1.0)
            if (cnyToForeign > 0.0) {
                result[code] = 1.0 / cnyToForeign
            }
        }
        result to rateDate
    }

    suspend fun fetchRateToCnyForDate(
        currencyCode: String,
        timestamp: Long
    ): Pair<Double, String>? = withContext(Dispatchers.IO) {
        val normalized = currencyCode.trim().uppercase()
        if (normalized == BASE_CURRENCY_CODE) return@withContext (1.0 to "基准币种")
        if (normalized !in FRANKFURTER_SUPPORTED_CODES) return@withContext null

        val dateSegment = if (isFutureDate(timestamp)) {
            "latest"
        } else {
            formatDateKey(timestamp)
        }
        val url = "$BASE_URL/$dateSegment?base=$normalized&symbols=$BASE_CURRENCY_CODE"
        val json = requestJson(url) ?: return@withContext null

        val actualDate = json.optString("date", dateSegment)
        val rate = json.optJSONObject("rates")?.optDouble(BASE_CURRENCY_CODE, -1.0) ?: -1.0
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
