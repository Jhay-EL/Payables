package com.app.payables.data

import android.util.Log
import com.app.payables.util.SettingsManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

/**
 * Typed result for Gemini REST API operations (key validation & subscription extraction).
 */
sealed class GeminiResult<out T> {
    data class Success<T>(val value: T) : GeminiResult<T>()
    data object MissingApiKey : GeminiResult<Nothing>()
    data class InvalidApiKey(val detail: String? = null) : GeminiResult<Nothing>()
    data object RateLimitExceeded : GeminiResult<Nothing>()
    data class HttpError(val statusCode: Int, val detail: String? = null) : GeminiResult<Nothing>()
    data class NetworkError(val message: String?) : GeminiResult<Nothing>()
    data class ParseError(val message: String?) : GeminiResult<Nothing>()
}

/**
 * Direct on-device client for the Gemini REST API using the user's own API key (BYOK).
 */
class GeminiSubscriptionService internal constructor(
    private val baseUrl: String,
    private val usageTracker: ApiUsageTracker? = null,
) {
    constructor(usageTracker: ApiUsageTracker? = null) : this(DEFAULT_BASE_URL, usageTracker)

    companion object {
        private const val TAG = "GeminiSubService"
        private const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

        internal val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }

        internal fun sanitizeApiKey(raw: String?): String =
            raw?.replace(Regex("\\s+"), "") ?: ""

        internal fun normalizeModel(raw: String?): String {
            val cleaned = raw?.trim().orEmpty()
            return cleaned.ifEmpty { SettingsManager.DEFAULT_GEMINI_MODEL }
        }

        internal fun normalizeBillingCycle(raw: String?): String {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "weekly", "week", "every week" -> "Weekly"
                "quarterly", "quarter", "every 3 months", "3 months" -> "Quarterly"
                "yearly", "annual", "annually", "year", "every year" -> "Yearly"
                else -> "Monthly"
            }
        }

        internal fun normalizeAmount(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim()
                .replace(Regex("""[^\d.,]"""), "")
            if (cleaned.isEmpty()) return null

            // Handle European comma decimal (e.g. "12,99" or "1.234,56") vs dot decimal ("12.99")
            val canonical = when {
                cleaned.contains(',') && cleaned.contains('.') -> {
                    if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                        cleaned.replace(".", "").replace(',', '.')
                    } else {
                        cleaned.replace(",", "")
                    }
                }
                cleaned.contains(',') -> {
                    val parts = cleaned.split(',')
                    if ((parts.size == 2) && (parts[1].length <= 2)) {
                        cleaned.replace(',', '.')
                    } else {
                        cleaned.replace(",", "")
                    }
                }
                else -> cleaned
            }

            val parsed = canonical.toDoubleOrNull() ?: return null
            if (parsed <= 0.0 || !parsed.isFinite()) return null
            return String.format(Locale.US, "%.2f", parsed)
        }

        internal fun normalizeCurrency(raw: String?, fallback: String = "EUR"): String {
            val mapped = when (val upper = raw?.trim()?.uppercase(Locale.ROOT).orEmpty()) {
                "€" -> "EUR"
                "$" -> "USD"
                "£" -> "GBP"
                "₱" -> "PHP"
                "¥" -> "JPY"
                else -> upper
            }
            return if (mapped.length == 3 && mapped.all { it.isLetter() }) mapped else fallback
        }

        internal fun normalizeDateIso(raw: String?, fallback: String): String {
            val candidate = raw?.trim().orEmpty().take(10)
            return try {
                LocalDate.parse(candidate).toString()
            } catch (_: Exception) {
                try {
                    LocalDate.parse(fallback.take(10)).toString()
                } catch (_: Exception) {
                    LocalDate.now().toString()
                }
            }
        }

        internal fun resolveCategory(raw: String?, existingCategoryNames: List<String>): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.equals("Not set", ignoreCase = true)) {
                return "Not set"
            }
            return existingCategoryNames.firstOrNull { it.equals(trimmed, ignoreCase = true) }
                ?: "Not set"
        }

        internal fun normalizeHexColor(raw: String?): String {
            val cleaned = raw?.trim().orEmpty()
            val match = Regex("""#?[0-9A-Fa-f]{6}""").find(cleaned)?.value ?: return ""
            return if (match.startsWith("#")) match.uppercase(Locale.ROOT) else "#${match.uppercase(Locale.ROOT)}"
        }

        internal fun resolvePaymentMethod(
            raw: String?,
            existingPaymentMethods: List<String>,
        ): String {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty() ||
                trimmed.equals("Not set", ignoreCase = true) ||
                trimmed.equals("Unknown", ignoreCase = true) ||
                trimmed.equals("N/A", ignoreCase = true)
            ) {
                return "Not set"
            }
            // Prefer exact match with user's saved custom/standard payment methods
            existingPaymentMethods.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }

            // Match by last-4 card digits if present in both detected text and a saved payment method
            val last4 = Regex("""\b(\d{4})\b""").find(trimmed)?.groupValues?.getOrNull(1)
            if (last4 != null) {
                existingPaymentMethods.firstOrNull { it.contains(last4) }?.let { return it }
            }

            // Match well-known payment method names
            val lower = trimmed.lowercase(Locale.ROOT)
            existingPaymentMethods.firstOrNull { saved ->
                val savedLower = saved.lowercase(Locale.ROOT)
                savedLower.contains(lower) || lower.contains(savedLower)
            }?.let { return it }

            return trimmed.take(40)
        }

        /**
         * Parses Gemini's structured JSON payload into validated [DetectedSubscription] items.
         */
        internal fun parseExtractionJson(
            rawJson: String,
            existingCategoryNames: List<String>,
            existingPaymentMethods: List<String> = emptyList(),
            defaultCurrency: String = "EUR",
        ): List<DetectedSubscription> {
            val cleaned = stripMarkdownCodeFences(rawJson)
            if (cleaned.isBlank()) return emptyList()

            val (subscriptions) = json.decodeFromString<GeminiExtractionEnvelope>(cleaned)
            return subscriptions.mapNotNull { dto ->
                val title = dto.title?.trim().orEmpty()
                val amount = normalizeAmount(dto.amount)
                if (title.isEmpty() || amount == null) return@mapNotNull null

                val sourceDate = dto.sourceDate?.trim().orEmpty()
                val billingDate = normalizeDateIso(dto.billingDate, fallback = sourceDate)
                val confidence = (dto.confidence ?: 0.75).coerceIn(0.0, 1.0)
                val website = dto.website?.trim().orEmpty()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .trimEnd('/')
                val brandColorHex = normalizeHexColor(dto.brandColorHex)
                val notes = dto.notes?.trim().orEmpty()

                DetectedSubscription(
                    title = title,
                    amount = amount,
                    currency = normalizeCurrency(dto.currency, fallback = defaultCurrency),
                    billingCycle = normalizeBillingCycle(dto.billingCycle),
                    billingDate = billingDate,
                    isRecurring = dto.isRecurring ?: true,
                    suggestedCategory = resolveCategory(dto.suggestedCategory, existingCategoryNames),
                    paymentMethod = resolvePaymentMethod(dto.paymentMethod, existingPaymentMethods),
                    website = website,
                    description = dto.description?.trim().orEmpty(),
                    notes = notes,
                    brandColorHex = brandColorHex,
                    confidence = confidence,
                    sourceSubject = dto.sourceSubject?.trim().orEmpty(),
                    sourceSender = dto.sourceSender?.trim().orEmpty(),
                    sourceDate = sourceDate.ifEmpty { billingDate },
                )
            }
        }

        internal fun buildDefaultSafetySettings(): JsonArray = buildJsonArray {
            listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT",
            ).forEach { category ->
                add(
                    buildJsonObject {
                        put("category", category)
                        put("threshold", "BLOCK_MEDIUM_AND_ABOVE")
                    },
                )
            }
        }

        internal fun buildGenerateContentPayload(
            prompt: String,
            temperature: Double,
            responseSchema: JsonElement? = null,
            maxOutputTokens: Int? = null,
        ): JsonObject = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", prompt) })
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("temperature", temperature)
                if (maxOutputTokens != null) {
                    put("maxOutputTokens", maxOutputTokens)
                }
                if (responseSchema != null) {
                    put("responseMimeType", "application/json")
                    put("responseSchema", responseSchema)
                }
            }
            put("safetySettings", buildDefaultSafetySettings())
        }

        internal fun isSafetyBlockedFinishReason(reason: String?): Boolean {
            return reason?.uppercase(Locale.ROOT) in setOf(
                "SAFETY",
                "RECITATION",
                "PROHIBITED_CONTENT",
                "BLOCKLIST",
                "SPII",
            )
        }

        internal fun stripMarkdownCodeFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            val firstNewline = trimmed.indexOf('\n')
            val withoutOpening = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
            return withoutOpening.removeSuffix("```").trim()
        }
    }

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 45_000
            socketTimeoutMillis = 45_000
        }
    }

    /**
     * Validates a user-provided Gemini API key with a minimal generateContent request.
     */
    suspend fun validateApiKey(
        apiKey: String,
        model: String = SettingsManager.DEFAULT_GEMINI_MODEL,
    ): GeminiResult<Unit> {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) return GeminiResult.MissingApiKey

        val effectiveModel = normalizeModel(model)
        val payload = buildGenerateContentPayload(
            prompt = "Reply with OK",
            temperature = 0.0,
            maxOutputTokens = 64,
        )

        return when (
            val result = postGenerateContent(
                model = effectiveModel,
                apiKey = sanitizedKey,
                body = payload,
                feature = GeminiUsageFeature.KEY_VALIDATION,
            )
        ) {
            is GeminiResult.Success -> GeminiResult.Success(Unit)
            is GeminiResult.MissingApiKey -> result
            is GeminiResult.InvalidApiKey -> result
            is GeminiResult.RateLimitExceeded -> result
            is GeminiResult.HttpError -> result
            is GeminiResult.NetworkError -> result
            is GeminiResult.ParseError -> result
        }
    }

    /**
     * General-purpose structured JSON prompt helper shared across AI features
     * (reuses timeouts, key sanitization, and 503 retry backoff).
     */
    suspend fun generateStructuredJson(
        prompt: String,
        responseSchema: JsonElement,
        apiKey: String,
        model: String = SettingsManager.DEFAULT_GEMINI_MODEL,
        temperature: Double = 0.2,
        feature: GeminiUsageFeature = GeminiUsageFeature.OTHER,
    ): GeminiResult<String> {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) return GeminiResult.MissingApiKey
        val effectiveModel = normalizeModel(model)
        val payload = buildGenerateContentPayload(
            prompt = prompt,
            temperature = temperature,
            responseSchema = responseSchema,
        )
        return postGenerateContent(effectiveModel, sanitizedKey, payload, feature)
    }

    /**
     * General-purpose concise text Q&A helper for Cloud Gemini.
     */
    suspend fun generateText(
        prompt: String,
        apiKey: String,
        model: String = SettingsManager.DEFAULT_GEMINI_MODEL,
        temperature: Double = 0.3,
        feature: GeminiUsageFeature = GeminiUsageFeature.OTHER,
    ): GeminiResult<String> {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) return GeminiResult.MissingApiKey
        val effectiveModel = normalizeModel(model)
        val payload = buildGenerateContentPayload(
            prompt = prompt,
            temperature = temperature,
        )
        return postGenerateContent(effectiveModel, sanitizedKey, payload, feature)
    }

    private suspend fun postGenerateContent(
        model: String,
        apiKey: String,
        body: JsonObject,
        feature: GeminiUsageFeature,
    ): GeminiResult<String> {
        val endpoint = "$baseUrl/$model:generateContent"
        val maxAttempts = 3
        for (attempt in 1..maxAttempts) {
            try {
                val response = client.post(endpoint) {
                    header("x-goog-api-key", apiKey)
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(JsonObject.serializer(), body))
                }
                val rawBody = response.bodyAsText()

                when (response.status) {
                    HttpStatusCode.OK -> {
                        val parsed = json.decodeFromString<GeminiGenerateContentResponse>(rawBody)
                        val usage = parsed.usageMetadata
                        val promptTokens = usage?.promptTokenCount ?: 0L
                        val outputTokens = usage?.candidatesTokenCount ?: 0L
                        val thoughtTokens = usage?.thoughtsTokenCount ?: 0L
                        val totalTokens = usage?.totalTokenCount ?: (promptTokens + outputTokens + thoughtTokens)

                        val blockReason = parsed.promptFeedback?.blockReason
                        if (!blockReason.isNullOrBlank()) {
                            usageTracker?.recordRequest(
                                provider = ApiProvider.GEMINI,
                                status = ApiCallStatus.ERROR,
                                errorDetail = "Prompt blocked ($blockReason)",
                                promptTokens = promptTokens,
                                outputTokens = outputTokens,
                                thoughtTokens = thoughtTokens,
                                totalTokens = totalTokens,
                                geminiFeature = feature,
                            )
                            return GeminiResult.ParseError("Prompt blocked by AI safety filters.")
                        }
                        val firstCandidate = parsed.candidates?.firstOrNull()
                        if (isSafetyBlockedFinishReason(firstCandidate?.finishReason)) {
                            usageTracker?.recordRequest(
                                provider = ApiProvider.GEMINI,
                                status = ApiCallStatus.ERROR,
                                errorDetail = "Response blocked (${firstCandidate?.finishReason})",
                                promptTokens = promptTokens,
                                outputTokens = outputTokens,
                                thoughtTokens = thoughtTokens,
                                totalTokens = totalTokens,
                                geminiFeature = feature,
                            )
                            return GeminiResult.ParseError("Response blocked by AI safety filters.")
                        }
                        val parts = firstCandidate?.content?.parts.orEmpty()
                        val answerText = parts
                            .filter { it.thought != true && !it.text.isNullOrBlank() }
                            .joinToString(separator = "") { it.text.orEmpty() }
                            .ifBlank {
                                parts.firstOrNull { !it.text.isNullOrBlank() }?.text.orEmpty()
                            }
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = ApiCallStatus.OK,
                            promptTokens = promptTokens,
                            outputTokens = outputTokens,
                            thoughtTokens = thoughtTokens,
                            totalTokens = totalTokens,
                            geminiFeature = feature,
                        )
                        return GeminiResult.Success(answerText)
                    }
                    HttpStatusCode.Unauthorized,
                    HttpStatusCode.Forbidden,
                    -> {
                        val detail = extractErrorMessage(rawBody)
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = ApiCallStatus.INVALID_KEY,
                            errorDetail = detail ?: "HTTP ${response.status.value}",
                            geminiFeature = feature,
                        )
                        return GeminiResult.InvalidApiKey(detail)
                    }

                    HttpStatusCode.BadRequest -> {
                        val detail = extractErrorMessage(rawBody)
                        val isInvalidKey = detail?.contains("API key", ignoreCase = true) == true ||
                            detail?.contains("API_KEY", ignoreCase = true) == true
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = if (isInvalidKey) ApiCallStatus.INVALID_KEY else ApiCallStatus.ERROR,
                            errorDetail = detail ?: "HTTP 400",
                            geminiFeature = feature,
                        )
                        return if (isInvalidKey) {
                            GeminiResult.InvalidApiKey(detail)
                        } else {
                            GeminiResult.HttpError(response.status.value, detail)
                        }
                    }
                    HttpStatusCode.TooManyRequests -> {
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = ApiCallStatus.RATE_LIMITED,
                            errorDetail = "HTTP 429",
                            geminiFeature = feature,
                        )
                        return GeminiResult.RateLimitExceeded
                    }
                    HttpStatusCode.ServiceUnavailable -> {
                        val detail = extractErrorMessage(rawBody)
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = ApiCallStatus.ERROR,
                            errorDetail = detail ?: "HTTP 503",
                            geminiFeature = feature,
                        )
                        if (attempt < maxAttempts) {
                            delay((attempt * 1_500L).milliseconds)
                            continue
                        }
                        return GeminiResult.HttpError(response.status.value, detail)
                    }
                    else -> {
                        val detail = extractErrorMessage(rawBody)
                        usageTracker?.recordRequest(
                            provider = ApiProvider.GEMINI,
                            status = ApiCallStatus.ERROR,
                            errorDetail = detail ?: "HTTP ${response.status.value}",
                            geminiFeature = feature,
                        )
                        return GeminiResult.HttpError(response.status.value, detail)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogWarn("Gemini network error: ${e.message}")
                usageTracker?.recordRequest(
                    provider = ApiProvider.GEMINI,
                    status = ApiCallStatus.ERROR,
                    errorDetail = e.message ?: "Network error",
                    geminiFeature = feature,
                )
                return GeminiResult.NetworkError(e.message)
            }
        }
        return GeminiResult.HttpError(503, "Service temporarily unavailable.")
    }

    private fun extractErrorMessage(rawBody: String): String? {
        return try {
            json.decodeFromString<GeminiErrorEnvelope>(rawBody).error?.message
        } catch (_: Exception) {
            rawBody.take(200).takeIf { it.isNotBlank() }
        }
    }

    private fun safeLogWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests where android.util.Log is unmocked
        }
    }
}

@Serializable
private data class GeminiGenerateContentResponse(
    val candidates: List<GeminiCandidate>? = null,
    val promptFeedback: GeminiPromptFeedback? = null,
    val usageMetadata: GeminiUsageMetadata? = null,
)

@Serializable
private data class GeminiUsageMetadata(
    val promptTokenCount: Long? = null,
    val candidatesTokenCount: Long? = null,
    val thoughtsTokenCount: Long? = null,
    val totalTokenCount: Long? = null,
)

@Serializable
private data class GeminiPromptFeedback(
    val blockReason: String? = null,
)

@Serializable
private data class GeminiCandidate(
    val content: GeminiContent? = null,
    val finishReason: String? = null,
)

@Serializable
private data class GeminiContent(
    val parts: List<GeminiPart>? = null,
)

@Serializable
private data class GeminiPart(
    val text: String? = null,
    val thought: Boolean? = null,
)

@Serializable
private data class GeminiErrorEnvelope(
    val error: GeminiErrorDetail? = null,
)

@Serializable
private data class GeminiErrorDetail(
    val message: String? = null,
)

@Serializable
internal data class GeminiExtractionEnvelope(
    val subscriptions: List<GeminiSubscriptionDto> = emptyList(),
)

@Serializable
internal data class GeminiSubscriptionDto(
    val title: String? = null,
    val description: String? = null,
    val amount: String? = null,
    val currency: String? = null,
    val billingCycle: String? = null,
    val billingDate: String? = null,
    val isRecurring: Boolean? = null,
    val suggestedCategory: String? = null,
    val paymentMethod: String? = null,
    val website: String? = null,
    val notes: String? = null,
    val brandColorHex: String? = null,
    val confidence: Double? = null,
    val sourceSubject: String? = null,
    val sourceSender: String? = null,
    val sourceDate: String? = null,
)
