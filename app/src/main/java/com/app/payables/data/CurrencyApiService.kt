package com.app.payables.data

import android.util.Log
import com.app.payables.BuildConfig
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Typed result for exchange rate fetches and API key validation against FreecurrencyAPI.
 */
sealed class CurrencyFetchResult {
    data class Success(val response: ExchangeRateApiResponse) : CurrencyFetchResult()
    data object MissingApiKey : CurrencyFetchResult()
    data object InvalidApiKey : CurrencyFetchResult()
    data object RateLimitExceeded : CurrencyFetchResult()
    data class UnsupportedCurrency(val currencyCode: String) : CurrencyFetchResult()
    data class HttpError(val statusCode: Int) : CurrencyFetchResult()
    data class NetworkError(val message: String?) : CurrencyFetchResult()
}

/**
 * Service for fetching exchange rates from FreecurrencyAPI.
 *
 * API Documentation: https://freecurrencyapi.com/docs
 */
class CurrencyApiService internal constructor(
    private val baseUrl: String,
    private val defaultFallbackKey: String
) {
    constructor() : this(BASE_URL, BuildConfig.FREECURRENCY_API_KEY)

    companion object {
        private const val TAG = "CurrencyApiService"
        private const val BASE_URL = "https://api.freecurrencyapi.com/v1/latest"

        internal fun sanitizeApiKey(raw: String?): String =
            raw?.replace(Regex("\\s+"), "") ?: ""
    }

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 8_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 8_000
        }
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }

    /**
     * Fetch latest exchange rates from the API with explicit outcome classification.
     * Uses [apiKey] when non-blank, otherwise falls back to the built-in BuildConfig key.
     */
    suspend fun fetchLatestRatesResult(
        baseCurrency: String,
        apiKey: String? = null
    ): CurrencyFetchResult {
        val effectiveKey = sanitizeApiKey(apiKey).ifEmpty { sanitizeApiKey(defaultFallbackKey) }
        if (effectiveKey.isEmpty()) {
            safeLogWarn("No FreecurrencyAPI key configured; skipping rate fetch")
            return CurrencyFetchResult.MissingApiKey
        }
        return requestRates(baseCurrency = baseCurrency, key = effectiveKey)
    }

    /**
     * Validate a user-supplied custom FreecurrencyAPI key directly without falling back
     * to the built-in default key. Returns [CurrencyFetchResult.Success] with fresh rates on 200 OK.
     */
    suspend fun validateApiKey(
        apiKey: String,
        baseCurrency: String = "EUR"
    ): CurrencyFetchResult {
        val sanitized = sanitizeApiKey(apiKey)
        if (sanitized.isEmpty()) {
            return CurrencyFetchResult.MissingApiKey
        }
        val probeCurrency = if (CurrencyList.isSupported(baseCurrency)) {
            baseCurrency.trim().uppercase()
        } else {
            "EUR"
        }
        return requestRates(baseCurrency = probeCurrency, key = sanitized)
    }

    private suspend fun requestRates(
        baseCurrency: String,
        key: String
    ): CurrencyFetchResult {
        val normalizedBase = baseCurrency.trim().uppercase()
        if (!CurrencyList.isSupported(normalizedBase)) {
            safeLogWarn("Unsupported FreecurrencyAPI base currency: $normalizedBase")
            return CurrencyFetchResult.UnsupportedCurrency(normalizedBase)
        }

        return try {
            safeLogDebug("Fetching exchange rates for base currency: $normalizedBase")

            val response = client.get(baseUrl) {
                header("apikey", key)
                parameter("base_currency", normalizedBase)
            }

            when (response.status) {
                HttpStatusCode.OK -> {
                    val apiResponse: ExchangeRateApiResponse = response.body()
                    if (apiResponse.data.isEmpty()) {
                        safeLogWarn("FreecurrencyAPI returned empty rates map")
                        CurrencyFetchResult.HttpError(HttpStatusCode.OK.value)
                    } else {
                        safeLogDebug("Successfully fetched ${apiResponse.data.size} exchange rates")
                        CurrencyFetchResult.Success(apiResponse)
                    }
                }
                HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> {
                    safeLogError("API authentication failed (${response.status.value})")
                    CurrencyFetchResult.InvalidApiKey
                }
                HttpStatusCode.TooManyRequests -> {
                    safeLogError("Rate limit exceeded (429)")
                    CurrencyFetchResult.RateLimitExceeded
                }
                HttpStatusCode.UnprocessableEntity -> {
                    safeLogError("Unsupported currency (422) for $normalizedBase")
                    CurrencyFetchResult.UnsupportedCurrency(normalizedBase)
                }
                else -> {
                    safeLogError("API request failed with status: ${response.status}")
                    CurrencyFetchResult.HttpError(response.status.value)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Failed to fetch exchange rates", e)
            CurrencyFetchResult.NetworkError(e.message)
        }
    }

    /**
     * Fetch latest exchange rates from the API.
     *
     * @param baseCurrency The base currency to get rates relative to (e.g., "EUR")
     * @return ExchangeRateApiResponse containing all rates, or null on error
     */
    suspend fun fetchLatestRates(baseCurrency: String, apiKey: String? = null): ExchangeRateApiResponse? {
        return (fetchLatestRatesResult(baseCurrency, apiKey) as? CurrencyFetchResult.Success)?.response
    }

    /**
     * Close the HTTP client when no longer needed.
     */
    fun close() {
        client.close()
    }

    private fun safeLogDebug(msg: String) {
        try { Log.d(TAG, msg) } catch (_: Throwable) {}
    }

    private fun safeLogWarn(msg: String) {
        try { Log.w(TAG, msg) } catch (_: Throwable) {}
    }

    private fun safeLogError(msg: String, error: Throwable? = null) {
        try {
            if (error != null) Log.e(TAG, msg, error) else Log.e(TAG, msg)
        } catch (_: Throwable) {}
    }
}

/**
 * Response from the FreecurrencyAPI /latest endpoint.
 */
@Serializable
data class ExchangeRateApiResponse(
    val meta: ExchangeRateMeta? = null,
    val data: Map<String, Double> = emptyMap()
)

@Serializable
data class ExchangeRateMeta(
    @SerialName("last_updated_at")
    val lastUpdatedAt: String? = null
)
