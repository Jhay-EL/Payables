package com.app.payables.data

import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Availability state of on-device Gemini Nano via Android AICore (ML Kit GenAI Prompt API).
 */
sealed class NanoAvailability {
    data object Available : NanoAvailability()
    data object Downloadable : NanoAvailability()
    data object Downloading : NanoAvailability()
    data class Unavailable(val reason: String) : NanoAvailability()
}

/**
 * On-device subscription extractor powered by Gemini Nano (ML Kit GenAI Prompt API + AICore).
 * Runs 100% locally with no API key required — email snippets never leave the device.
 */
class GeminiNanoSubscriptionService {

    companion object {
        private const val TAG = "GeminiNanoSubService"
        private const val MAX_SNIPPET_CHARS = 900

        /**
         * Defensively extracts the outermost JSON object from model output in case
         * Gemini Nano includes Markdown code fences or brief surrounding prose.
         */
        internal fun extractFirstJsonObject(raw: String): String {
            val unfenced = GeminiSubscriptionService.stripMarkdownCodeFences(raw)
            val start = unfenced.indexOf('{')
            val end = unfenced.lastIndexOf('}')
            return if (start in 0 until end) {
                unfenced.substring(start, end + 1)
            } else {
                unfenced
            }
        }

        internal fun buildSingleEmailPrompt(
            email: FilteredEmailMessage,
            allowedCategories: String,
            knownMethods: String,
            defaultCurrency: String,
        ): String {
            val compactSnippet = email.bodySnippet.take(MAX_SNIPPET_CHARS)
            return buildString {
                appendLine("Extract a paid subscription or bill from this email. Return ONLY valid JSON matching:")
                appendLine("""{"subscriptions":[{"title":"","description":"","amount":"9.99","currency":"$defaultCurrency","billingCycle":"Monthly","billingDate":"${email.dateIso}","isRecurring":true,"suggestedCategory":"Not set","paymentMethod":"Not set","website":"","notes":"","brandColorHex":"#2196F3","confidence":0.85}]}""")
                appendLine("If this email is NOT a real payment receipt/invoice/renewal, return {\"subscriptions\":[]}.")
                appendLine("billingCycle must be Weekly, Monthly, Quarterly, or Yearly.")
                appendLine("suggestedCategory must be one of: [$allowedCategories].")
                appendLine("paymentMethod: match [$knownMethods] or detected card/provider, else 'Not set'.")
                appendLine("website: merchant domain (e.g. netflix.com). brandColorHex: #RRGGBB.")
                appendLine()
                appendLine("From: ${email.sender}")
                appendLine("Date: ${email.dateIso}")
                appendLine("Subject: ${email.subject}")
                appendLine("Body: $compactSnippet")
            }
        }

        internal suspend fun extractSubscriptionsOneByOne(
            emails: List<FilteredEmailMessage>,
            existingCategoryNames: List<String>,
            existingPaymentMethods: List<String>,
            defaultCurrency: String,
            logLabel: String,
            onEmailProgress: (emailIndex: Int, totalEmails: Int) -> Unit,
            generateRawText: suspend (prompt: String) -> String?,
        ): GeminiResult<List<DetectedSubscription>> {
            val collected = mutableListOf<DetectedSubscription>()
            val allowedCategories = if (existingCategoryNames.isEmpty()) {
                "Not set"
            } else {
                (existingCategoryNames + "Not set").distinct().joinToString(", ")
            }
            val knownMethods = if (existingPaymentMethods.isEmpty()) {
                "PayPal, Apple Pay, Google Pay, Credit Card, Debit Card"
            } else {
                existingPaymentMethods.distinct().take(10).joinToString(", ")
            }

            for ((index, email) in emails.withIndex()) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                onEmailProgress(index + 1, emails.size)

                val prompt = buildSingleEmailPrompt(
                    email = email,
                    allowedCategories = allowedCategories,
                    knownMethods = knownMethods,
                    defaultCurrency = defaultCurrency,
                )

                try {
                    val rawText = generateRawText(prompt).orEmpty()
                    if (rawText.isBlank()) continue

                    val jsonPayload = extractFirstJsonObject(rawText)
                    val parsed = GeminiSubscriptionService.parseExtractionJson(
                        rawJson = jsonPayload,
                        existingCategoryNames = existingCategoryNames,
                        existingPaymentMethods = existingPaymentMethods,
                        defaultCurrency = defaultCurrency,
                    ).map { detected ->
                        detected.copy(
                            sourceSubject = detected.sourceSubject.ifBlank { email.subject },
                            sourceSender = detected.sourceSender.ifBlank { email.sender },
                            sourceDate = detected.sourceDate.ifBlank { email.dateIso },
                        )
                    }
                    collected.addAll(parsed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    try {
                        Log.w(TAG, "$logLabel failed on email ${index + 1}/${emails.size}: ${e.message}")
                    } catch (_: Throwable) {
                        // Safe no-op in pure JVM unit tests
                    }
                }
            }

            return GeminiResult.Success(collected)
        }
    }

    @Volatile
    private var cachedModel: GenerativeModel? = null

    private fun getOrCreateModel(): GenerativeModel {
        return cachedModel ?: synchronized(this) {
            cachedModel ?: Generation.getClient().also { cachedModel = it }
        }
    }

    /**
     * Checks whether Gemini Nano is ready, downloadable, downloading, or unsupported on this device.
     */
    suspend fun checkAvailability(): NanoAvailability = withContext(Dispatchers.IO) {
        try {
            val model = getOrCreateModel()
            when (model.checkStatus()) {
                FeatureStatus.AVAILABLE -> NanoAvailability.Available
                FeatureStatus.DOWNLOADABLE -> NanoAvailability.Downloadable
                FeatureStatus.DOWNLOADING -> NanoAvailability.Downloading
                FeatureStatus.UNAVAILABLE -> NanoAvailability.Unavailable(
                    "Gemini Nano (Android AICore) is not supported on this device. Switch to Cloud (API Key) instead.",
                )
                else -> NanoAvailability.Unavailable("Gemini Nano is currently unavailable on this device.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            safeLogWarn("Gemini Nano availability check failed: ${e.message}")
            NanoAvailability.Unavailable(
                e.message?.takeIf { it.isNotBlank() }
                    ?: "Android AICore / Gemini Nano is unavailable on this device.",
            )
        }
    }

    /**
     * Initiates on-device Gemini Nano model download via Android AICore.
     */
    suspend fun downloadModel(
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val model = getOrCreateModel()
            var totalBytes = 0L
            var completed = false
            var failureMessage: String? = null

            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload
                        onProgress(0L, totalBytes)
                    }
                    is DownloadStatus.DownloadProgress -> {
                        onProgress(status.totalBytesDownloaded, totalBytes)
                    }
                    is DownloadStatus.DownloadCompleted -> {
                        completed = true
                    }
                    is DownloadStatus.DownloadFailed -> {
                        failureMessage = status.e.message ?: "Gemini Nano download failed."
                    }
                }
            }

            if (completed) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException(failureMessage ?: "Gemini Nano download did not complete."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    /**
     * Analyzes pre-filtered billing emails locally one-by-one using Gemini Nano.
     */
    suspend fun extractSubscriptions(
        emails: List<FilteredEmailMessage>,
        existingCategoryNames: List<String>,
        existingPaymentMethods: List<String> = emptyList(),
        defaultCurrency: String = "EUR",
        onEmailProgress: (emailIndex: Int, totalEmails: Int) -> Unit = { _, _ -> },
    ): GeminiResult<List<DetectedSubscription>> = withContext(Dispatchers.IO) {
        if (emails.isEmpty()) return@withContext GeminiResult.Success(emptyList())

        when (val availability = checkAvailability()) {
            is NanoAvailability.Available -> Unit
            is NanoAvailability.Downloadable -> {
                return@withContext GeminiResult.NetworkError(
                    "Gemini Nano needs to be downloaded first in Settings → AI Engine.",
                )
            }
            is NanoAvailability.Downloading -> {
                return@withContext GeminiResult.NetworkError(
                    "Gemini Nano is still downloading. Try again once it finishes.",
                )
            }
            is NanoAvailability.Unavailable -> {
                return@withContext GeminiResult.NetworkError(availability.reason)
            }
        }

        val model = getOrCreateModel()
        extractSubscriptionsOneByOne(
            emails = emails,
            existingCategoryNames = existingCategoryNames,
            existingPaymentMethods = existingPaymentMethods,
            defaultCurrency = defaultCurrency,
            logLabel = "Gemini Nano",
            onEmailProgress = onEmailProgress,
        ) { prompt ->
            model.generateContent(prompt).candidates.firstOrNull()?.text
        }
    }

    /**
     * General-purpose on-device prompt helper for AI Subscription Advisor & Q&A.
     */
    suspend fun generateText(prompt: String): GeminiResult<String> = withContext(Dispatchers.IO) {
        when (val availability = checkAvailability()) {
            is NanoAvailability.Available -> Unit
            is NanoAvailability.Downloadable -> {
                return@withContext GeminiResult.NetworkError(
                    "Gemini Nano needs to be downloaded first in Settings -> AI Engine.",
                )
            }
            is NanoAvailability.Downloading -> {
                return@withContext GeminiResult.NetworkError(
                    "Gemini Nano is still downloading. Try again once it finishes.",
                )
            }
            is NanoAvailability.Unavailable -> {
                return@withContext GeminiResult.NetworkError(availability.reason)
            }
        }
        return@withContext try {
            val response = getOrCreateModel().generateContent(prompt)
            val text = response.candidates.firstOrNull()?.text.orEmpty().trim()
            if (text.isEmpty()) {
                GeminiResult.ParseError("Gemini Nano returned an empty response.")
            } else {
                GeminiResult.Success(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Gemini Nano prompt error: ${e.message}")
            GeminiResult.NetworkError(e.message ?: "Gemini Nano inference failed.")
        }
    }

    private fun safeLogWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests
        }
    }
}
