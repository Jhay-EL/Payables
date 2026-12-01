package com.app.payables.data

import android.util.Log
import com.app.payables.BuildConfig
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Service for fetching exchange rates from FreecurrencyAPI.
 * 
 * API Documentation: https://freecurrencyapi.com/docs
 */
class CurrencyApiService {
    
    companion object {
        private const val TAG = "CurrencyApiService"
        private const val BASE_URL = "https://api.freecurrencyapi.com/v1/latest"
    }
    
    private val client = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(Json {
                ignoreUnknownKeys = true
                isLenient = true
            })
        }
    }
    
    /**
     * Fetch latest exchange rates from the API.
     * 
     * @param baseCurrency The base currency to get rates relative to (e.g., "EUR")
     * @return ExchangeRateApiResponse containing all rates, or null on error
     */
    suspend fun fetchLatestRates(baseCurrency: String, apiKey: String? = null): ExchangeRateApiResponse? {
        return try {
            Log.d(TAG, "Fetching exchange rates for base currency: $baseCurrency")
            
            // Use custom key if provided, otherwise fallback to BuildConfig key
            val effectiveKey = if (!apiKey.isNullOrBlank()) apiKey.trim() else BuildConfig.FREECURRENCY_API_KEY
            if (effectiveKey.isBlank()) {
                Log.w(TAG, "No FreecurrencyAPI key configured; skipping rate fetch")
                return null
            }
            
            val response = client.get(BASE_URL) {
                header("apikey", effectiveKey)
                parameter("base_currency", baseCurrency)
            }
            
            when (response.status) {
                HttpStatusCode.OK -> {
                    val apiResponse: ExchangeRateApiResponse = response.body()
                    Log.d(TAG, "Successfully fetched ${apiResponse.data.size} exchange rates")
                    apiResponse
                }
                HttpStatusCode.Unauthorized -> {
                    Log.e(TAG, "API authentication failed (401)")
                    null
                }
                HttpStatusCode.TooManyRequests -> {
                    Log.e(TAG, "Rate limit exceeded (429)")
                    null
                }
                else -> {
                    Log.e(TAG, "API request failed with status: ${response.status}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch exchange rates", e)
            null
        }
    }
    
    /**
     * Close the HTTP client when no longer needed.
     */
    fun close() {
        client.close()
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
