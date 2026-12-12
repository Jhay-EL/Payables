package com.app.payables.data

import android.util.Log
import com.app.payables.BuildConfig
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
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
 * Typed result for remote quota status lookups via FreecurrencyAPI /v1/status.
 */
sealed class CurrencyQuotaResult {
    data class Success(val snapshot: RemoteQuotaSnapshot) : CurrencyQuotaResult()
    data object MissingApiKey : CurrencyQuotaResult()
    data object InvalidApiKey : CurrencyQuotaResult()
    data class HttpError(val statusCode: Int) : CurrencyQuotaResult()
    data class NetworkError(val message: String?) : CurrencyQuotaResult()
}

/**
 * Service for fetching exchange rates from FreecurrencyAPI.
 *
 * API Documentation: https://freecurrencyapi.com/docs
 */
class CurrencyApiService internal constructor(
    private val baseUrl: String,
    private val statusUrl: String,
    private val defaultFallbackKey: String,
    private val usageTracker: ApiUsageTracker? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    internal constructor(
        baseUrl: String,
        defaultFallbackKey: String,
    ) : this(baseUrl, DEFAULT_STATUS_URL, defaultFallbackKey, null)

    constructor(usageTracker: ApiUsageTracker? = null) : this(
        baseUrl = BASE_URL,
        statusUrl = DEFAULT_STATUS_URL,
        defaultFallbackKey = BuildConfig.FREECURRENCY_API_KEY,
        usageTracker = usageTracker,
    )

    companion object {
        private const val TAG = "CurrencyApiService"
        private const val BASE_URL = "https://api.freecurrencyapi.com/v1/latest"
        private const val DEFAULT_STATUS_URL = "https://api.freecurrencyapi.com/v1/status"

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
            json(
                Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                },
            )
        }
    }

    /**
     * Fetch latest exchange rates from the API with explicit outcome classification.
     * Uses [apiKey] when non-blank, otherwise falls back to the built-in BuildConfig key.
     */
    suspend fun fetchLatestRatesResult(
        baseCurrency: String,
        apiKey: String? = null,
    ): CurrencyFetchResult {
        val customSanitized = sanitizeApiKey(apiKey)
        val isCustomKey = customSanitized.isNotEmpty()
        val effectiveKey = if (isCustomKey) customSanitized else sanitizeApiKey(defaultFallbackKey)
        if (effectiveKey.isEmpty()) {
            safeLogWarn("No FreecurrencyAPI key configured; skipping rate fetch")
            return CurrencyFetchResult.MissingApiKey
        }
        return requestRates(baseCurrency = baseCurrency, key = effectiveKey, isCustomKey = isCustomKey)
    }

    /**
     * Validate a user-supplied custom FreecurrencyAPI key directly without falling back
     * to the built-in default key. Returns [CurrencyFetchResult.Success] with fresh rates on 200 OK.
     */
    suspend fun validateApiKey(
        apiKey: String,
        baseCurrency: String = "EUR",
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
        return requestRates(baseCurrency = probeCurrency, key = sanitized, isCustomKey = true)
    }

    /**
     * Queries FreecurrencyAPI's zero-cost `/v1/status` endpoint for live monthly quota & plan info.
     */
    suspend fun fetchQuotaStatus(apiKey: String? = null): CurrencyQuotaResult {
        val customSanitized = sanitizeApiKey(apiKey)
        val isCustomKey = customSanitized.isNotEmpty()
        val effectiveKey = if (isCustomKey) customSanitized else sanitizeApiKey(defaultFallbackKey)
        if (effectiveKey.isEmpty()) {
            return CurrencyQuotaResult.MissingApiKey
        }

        return try {
            val response = client.get(statusUrl) {
                header("apikey", effectiveKey)
            }
            when (response.status) {
                HttpStatusCode.OK -> {
                    val statusDto: FreecurrencyStatusResponseDto = response.body()
                    val month = statusDto.quotas?.month
                    val limit = month?.total
                    val used = month?.used
                    val remaining = month?.remaining ?: if (limit != null && used != null) {
                        (limit - used).coerceAtLeast(0L)
                    } else {
                        null
                    }
                    val snapshot = RemoteQuotaSnapshot(
                        used = used,
                        limit = limit,
                        remaining = remaining,
                        planName = statusDto.plan?.name,
                        renewsAt = statusDto.plan?.renewsAt,
                        isApproximate = false,
                        isCustomKey = isCustomKey,
                        keyFingerprint = ApiUsageTracker.keyFingerprint(effectiveKey),
                        fetchedAtMs = clock(),
                    )
                    usageTracker?.updateRemoteQuota(ApiProvider.FREECURRENCY, snapshot)
                    CurrencyQuotaResult.Success(snapshot)
                }
                HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> {
                    CurrencyQuotaResult.InvalidApiKey
                }
                else -> {
                    CurrencyQuotaResult.HttpError(response.status.value)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Failed to fetch FreecurrencyAPI status: ${e.message}")
            CurrencyQuotaResult.NetworkError(e.message)
        }
    }

    private suspend fun requestRates(
        baseCurrency: String,
        key: String,
        isCustomKey: Boolean,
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

            captureQuotaHeaders(response = response, key = key, isCustomKey = isCustomKey)

            when (response.status) {
                HttpStatusCode.OK -> {
                    val apiResponse: ExchangeRateApiResponse = response.body()
                    if (apiResponse.data.isEmpty()) {
                        safeLogWarn("FreecurrencyAPI returned empty rates map")
                        usageTracker?.recordRequest(
                            provider = ApiProvider.FREECURRENCY,
                            status = ApiCallStatus.ERROR,
                            errorDetail = "Empty rates response",
                        )
                        CurrencyFetchResult.HttpError(HttpStatusCode.OK.value)
                    } else {
                        safeLogDebug("Successfully fetched ${apiResponse.data.size} exchange rates")
                        usageTracker?.recordRequest(
                            provider = ApiProvider.FREECURRENCY,
                            status = ApiCallStatus.OK,
                        )
                        CurrencyFetchResult.Success(apiResponse)
                    }
                }
                HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden -> {
                    safeLogError("API authentication failed (${response.status.value})")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.FREECURRENCY,
                        status = ApiCallStatus.INVALID_KEY,
                        errorDetail = "HTTP ${response.status.value}",
                    )
                    CurrencyFetchResult.InvalidApiKey
                }
                HttpStatusCode.TooManyRequests -> {
                    safeLogError("Rate limit exceeded (429)")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.FREECURRENCY,
                        status = ApiCallStatus.RATE_LIMITED,
                        errorDetail = "HTTP 429",
                    )
                    CurrencyFetchResult.RateLimitExceeded
                }
                HttpStatusCode.UnprocessableEntity -> {
                    safeLogError("Unsupported currency (422) for $normalizedBase")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.FREECURRENCY,
                        status = ApiCallStatus.ERROR,
                        errorDetail = "Unsupported currency $normalizedBase",
                    )
                    CurrencyFetchResult.UnsupportedCurrency(normalizedBase)
                }
                else -> {
                    safeLogError("API request failed with status: ${response.status}")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.FREECURRENCY,
                        status = ApiCallStatus.ERROR,
                        errorDetail = "HTTP ${response.status.value}",
                    )
                    CurrencyFetchResult.HttpError(response.status.value)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Failed to fetch exchange rates", e)
            usageTracker?.recordRequest(
                provider = ApiProvider.FREECURRENCY,
                status = ApiCallStatus.ERROR,
                errorDetail = e.message ?: "Network error",
            )
            CurrencyFetchResult.NetworkError(e.message)
        }
    }

    private fun captureQuotaHeaders(
        response: HttpResponse,
        key: String,
        isCustomKey: Boolean,
    ) {
        val limit = response.headers["x-ratelimit-limit-quota-month"]?.trim()?.toLongOrNull()
        val remaining = response.headers["x-ratelimit-remaining-quota-month"]?.trim()?.toLongOrNull()
        if (limit != null || remaining != null) {
            val used = if (limit != null && remaining != null) {
                (limit - remaining).coerceAtLeast(0L)
            } else {
                null
            }
            val existing = usageTracker?.getStats(ApiProvider.FREECURRENCY)?.remoteQuota
            val fp = ApiUsageTracker.keyFingerprint(key)
            val preserved = existing?.takeIf { it.keyFingerprint == fp }
            usageTracker?.updateRemoteQuota(
                ApiProvider.FREECURRENCY,
                RemoteQuotaSnapshot(
                    used = used,
                    limit = limit,
                    remaining = remaining,
                    planName = preserved?.planName,
                    renewsAt = preserved?.renewsAt,
                    isApproximate = false,
                    isCustomKey = isCustomKey,
                    keyFingerprint = fp,
                    fetchedAtMs = clock(),
                ),
            )
        }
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
    val data: Map<String, Double> = emptyMap(),
)

@Serializable
data class ExchangeRateMeta(
    @SerialName("last_updated_at")
    val lastUpdatedAt: String? = null,
)

@Serializable
private data class FreecurrencyStatusResponseDto(
    val quotas: FreecurrencyQuotasDto? = null,
    val plan: FreecurrencyPlanDto? = null,
)

@Serializable
private data class FreecurrencyQuotasDto(
    val month: FreecurrencyMonthQuotaDto? = null,
)

@Serializable
private data class FreecurrencyMonthQuotaDto(
    val total: Long? = null,
    val used: Long? = null,
    val remaining: Long? = null,
)

@Serializable
private data class FreecurrencyPlanDto(
    val name: String? = null,
    val status: String? = null,
    @SerialName("renews_at")
    val renewsAt: String? = null,
)
