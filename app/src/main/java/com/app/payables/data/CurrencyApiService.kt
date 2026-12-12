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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

enum class CurrencyRateSource(val storageKey: String) {
    FREECURRENCY("freecurrency"),
    FAWAZAHMED0("fawazahmed0"),
    FRANKFURTER("frankfurter"),
    ;

    companion object {
        fun fromStorageKey(key: String?): CurrencyRateSource? =
            entries.firstOrNull { it.storageKey.equals(key?.trim(), ignoreCase = true) }
    }
}

/**
 * Typed result for exchange rate fetches and API key validation against FreecurrencyAPI
 * or keyless public fallback FX endpoints.
 */
sealed class CurrencyFetchResult {
    data class Success(
        val response: ExchangeRateApiResponse,
        val source: CurrencyRateSource = CurrencyRateSource.FREECURRENCY,
    ) : CurrencyFetchResult()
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
 * Service for fetching exchange rates from FreecurrencyAPI, with automatic fallback to
 * keyless public FX endpoints (fawazahmed0/currency-api CC0 1.0 and Frankfurter / ECB).
 *
 * API Documentation: https://freecurrencyapi.com/docs
 */
class CurrencyApiService internal constructor(
    private val baseUrl: String,
    private val statusUrl: String,
    private val defaultFallbackKey: String,
    private val usageTracker: ApiUsageTracker? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fawazahmed0PrimaryBaseUrl: String = DEFAULT_FAWAZAHMED0_CDN_BASE,
    private val fawazahmed0MirrorBaseUrl: String = DEFAULT_FAWAZAHMED0_PAGES_BASE,
    private val frankfurterLatestUrl: String = DEFAULT_FRANKFURTER_LATEST_URL,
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
        internal const val DEFAULT_FAWAZAHMED0_CDN_BASE =
            "https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies"
        internal const val DEFAULT_FAWAZAHMED0_PAGES_BASE =
            "https://latest.currency-api.pages.dev/v1/currencies"
        internal const val DEFAULT_FRANKFURTER_LATEST_URL =
            "https://api.frankfurter.dev/v1/latest"
        private const val EUR_TO_HRK_FIXED_PEG = 7.53450

        internal fun sanitizeApiKey(raw: String?): String =
            raw?.replace(Regex("\\s+"), "") ?: ""
    }

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = 8_000
            connectTimeoutMillis = 5_000
            socketTimeoutMillis = 8_000
        }
        install(ContentNegotiation) {
            json(jsonParser)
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
     * Fetches exchange rates from keyless public FX APIs without an API key or FreecurrencyAPI quota:
     * 1. `fawazahmed0/currency-api` (CC0 1.0 Public Domain, jsDelivr CDN -> Cloudflare Pages mirror)
     * 2. `frankfurter.dev` (ECB / central bank reference rates, MIT)
     * Sends only the 3-letter base currency code over HTTPS.
     */
    suspend fun fetchPublicFallbackRates(baseCurrency: String): CurrencyFetchResult {
        val normalizedBase = baseCurrency.trim().uppercase(Locale.ROOT)
        if (!CurrencyList.isSupported(normalizedBase)) {
            return CurrencyFetchResult.UnsupportedCurrency(normalizedBase)
        }

        val fawazEndpoints = listOf(fawazahmed0PrimaryBaseUrl, fawazahmed0MirrorBaseUrl)
            .map { it.trimEnd('/') }
            .filter { it.isNotEmpty() }
            .distinct()

        var lastFailure: CurrencyFetchResult? = null
        for (baseEndpoint in fawazEndpoints) {
            when (val res = fetchFromFawazahmed0(baseEndpoint, normalizedBase)) {
                is CurrencyFetchResult.Success -> return res
                else -> lastFailure = res
            }
        }

        if (frankfurterLatestUrl.isNotBlank()) {
            when (val res = fetchFromFrankfurter(frankfurterLatestUrl, normalizedBase)) {
                is CurrencyFetchResult.Success -> return res
                else -> lastFailure = res
            }
        }

        return lastFailure ?: CurrencyFetchResult.NetworkError("Public FX fallback unavailable")
    }

    private suspend fun fetchFromFawazahmed0(
        baseEndpoint: String,
        normalizedBase: String,
    ): CurrencyFetchResult {
        val baseLower = normalizedBase.lowercase(Locale.ROOT)
        val url = "$baseEndpoint/$baseLower.json"
        return try {
            val response = client.get(url)
            if (response.status != HttpStatusCode.OK) {
                return CurrencyFetchResult.HttpError(response.status.value)
            }
            val rawBody: String = response.body()
            val rootObj = jsonParser.parseToJsonElement(rawBody).jsonObject
            val date = rootObj["date"]?.jsonPrimitive?.contentOrNull
            val ratesObj = rootObj[baseLower]?.jsonObject
                ?: return CurrencyFetchResult.HttpError(HttpStatusCode.OK.value)

            val filtered = LinkedHashMap<String, Double>()
            for ((rawCode, elem) in ratesObj) {
                val code = rawCode.trim().uppercase(Locale.ROOT)
                if (code !in CurrencyList.supportedCodes) continue
                val value = elem.jsonPrimitive.doubleOrNull ?: continue
                if (value.isFinite() && value > 0.0) {
                    filtered[code] = value
                }
            }
            filtered[normalizedBase] = 1.0
            if (filtered.size <= 1) {
                CurrencyFetchResult.HttpError(HttpStatusCode.OK.value)
            } else {
                safeLogDebug("Fetched ${filtered.size} fallback rates for $normalizedBase via fawazahmed0")
                CurrencyFetchResult.Success(
                    response = ExchangeRateApiResponse(
                        meta = ExchangeRateMeta(lastUpdatedAt = date),
                        data = filtered,
                    ),
                    source = CurrencyRateSource.FAWAZAHMED0,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("fawazahmed0 fallback failed ($url): ${e.message}")
            CurrencyFetchResult.NetworkError(e.message)
        }
    }

    private suspend fun fetchFromFrankfurter(
        endpoint: String,
        normalizedBase: String,
    ): CurrencyFetchResult {
        // Croatia adopted EUR on Jan 1, 2023; ECB/Frankfurter no longer lists HRK directly.
        val queryBase = if (normalizedBase == "HRK") "EUR" else normalizedBase
        return try {
            val response = client.get(endpoint) {
                parameter("base", queryBase)
            }
            if (response.status != HttpStatusCode.OK) {
                return CurrencyFetchResult.HttpError(response.status.value)
            }
            val dto: FrankfurterLatestResponseDto = response.body()
            val filtered = LinkedHashMap<String, Double>()
            for ((rawCode, value) in dto.rates) {
                val code = rawCode.trim().uppercase(Locale.ROOT)
                if (code in CurrencyList.supportedCodes && value.isFinite() && value > 0.0) {
                    filtered[code] = value
                }
            }
            filtered[queryBase] = 1.0
            if ("HRK" !in filtered) {
                val eurRate = filtered["EUR"]
                if (eurRate != null && eurRate > 0.0) {
                    filtered["HRK"] = eurRate * EUR_TO_HRK_FIXED_PEG
                }
            }

            val finalRates = if (normalizedBase == "HRK") {
                val hrkPerEur = filtered["HRK"] ?: EUR_TO_HRK_FIXED_PEG
                filtered.mapValuesTo(LinkedHashMap()) { (code, rate) ->
                    if (code == "HRK") 1.0 else rate / hrkPerEur
                }
            } else {
                filtered[normalizedBase] = 1.0
                filtered
            }

            if (finalRates.size <= 1) {
                CurrencyFetchResult.HttpError(HttpStatusCode.OK.value)
            } else {
                safeLogDebug("Fetched ${finalRates.size} fallback rates for $normalizedBase via Frankfurter")
                CurrencyFetchResult.Success(
                    response = ExchangeRateApiResponse(
                        meta = ExchangeRateMeta(lastUpdatedAt = dto.date),
                        data = finalRates,
                    ),
                    source = CurrencyRateSource.FRANKFURTER,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Frankfurter fallback failed: ${e.message}")
            CurrencyFetchResult.NetworkError(e.message)
        }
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

@Serializable
private data class FrankfurterLatestResponseDto(
    val amount: Double? = null,
    val base: String? = null,
    val date: String? = null,
    val rates: Map<String, Double> = emptyMap(),
)
