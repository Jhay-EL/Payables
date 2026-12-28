@file:Suppress("ReplaceIsEmptyWithIfEmpty")

package com.app.payables.util

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.app.payables.BuildConfig
import com.app.payables.PayablesApplication
import com.app.payables.data.ApiCallStatus
import com.app.payables.data.ApiProvider
import com.app.payables.data.ApiUsageTracker
import com.app.payables.data.RemoteQuotaSnapshot
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Represents a single logo format variation
 */
data class LogoFormat(
    val src: String,
    val format: String, // png, svg, webp
)

/**
 * Represents a logo with all its variations
 */
data class BrandLogo(
    val type: String,       // icon, logo, symbol
    val theme: String,      // light, dark
    val formats: List<LogoFormat>,
)

/**
 * Represents a single brand color from the BrandFetch API
 */
data class BrandColor(
    val hex: String,        // #RRGGBB format
    val type: String,       // accent, dark, light, primary, etc.
)

/**
 * Data class representing a brand's complete logo collection from BrandFetch API
 */
data class BrandSearchResult(
    val name: String,
    val domain: String,
    val logos: List<BrandLogo>,
    val colors: List<BrandColor> = emptyList(),
)

/**
 * Typed outcome for Brandfetch Brand API search and key validation requests.
 */
sealed class BrandSearchOutcome {
    data class Success(val results: List<BrandSearchResult>) : BrandSearchOutcome()
    data class NotFound(val domain: String) : BrandSearchOutcome()
    data object MissingApiKey : BrandSearchOutcome()
    data object InvalidApiKey : BrandSearchOutcome()
    data object RateLimitExceeded : BrandSearchOutcome()
    data class HttpError(val statusCode: Int) : BrandSearchOutcome()
    data class NetworkError(val message: String?) : BrandSearchOutcome()
}

/**
 * Typed outcome for Brandfetch /v2/viewer quota status requests.
 */
sealed class BrandfetchQuotaResult {
    data class Success(val snapshot: RemoteQuotaSnapshot) : BrandfetchQuotaResult()
    data object MissingApiKey : BrandfetchQuotaResult()
    data object InvalidApiKey : BrandfetchQuotaResult()
    data class HttpError(val statusCode: Int) : BrandfetchQuotaResult()
    data class NetworkError(val message: String?) : BrandfetchQuotaResult()
}

@Suppress("unused")
object LogoKitService {
    // BrandFetch Brand API - Set brandfetch.api.key in local.properties or configure in App API settings
    // Documentation: https://docs.brandfetch.io/
    private const val BRAND_API_BASE = "https://api.brandfetch.io/v2/brands/"
    private const val VIEWER_API_URL = "https://api.brandfetch.io/v2/viewer"
    private const val VALIDATION_TEST_DOMAIN = "brandfetch.com"
    private const val HTTP_TOO_MANY_REQUESTS = 429

    private const val TAG = "LogoKitService"
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class BrandfetchFormatDto(
        val src: String? = null,
        val format: String? = null,
    )

    @Serializable
    private data class BrandfetchLogoDto(
        val type: String? = null,
        val theme: String? = null,
        val formats: List<BrandfetchFormatDto>? = null,
    )

    @Serializable
    private data class BrandfetchColorDto(
        val hex: String? = null,
        val type: String? = null,
    )

    @Serializable
    private data class BrandfetchResponseDto(
        val name: String? = null,
        val domain: String? = null,
        val logos: List<BrandfetchLogoDto>? = null,
        val colors: List<BrandfetchColorDto>? = null,
    )

    @Serializable
    private data class BrandfetchViewerResponseDto(
        val name: String? = null,
        val type: String? = null,
        val usage: BrandfetchViewerUsageDto? = null,
        val used: Long? = null,
        val quota: Long? = null,
    )

    @Serializable
    private data class BrandfetchViewerUsageDto(
        val used: Long? = null,
        val quota: Long? = null,
    )

    internal fun sanitizeApiKey(raw: String?): String =
        raw?.replace(Regex("\\s+"), "") ?: ""

    fun isBrandfetchConfigured(context: Context): Boolean {
        val app = context.applicationContext as? PayablesApplication
        val settings = app?.settingsManager ?: SettingsManager(context)
        val customKey = sanitizeApiKey(settings.getCustomBrandfetchKey())
        if (customKey.isNotEmpty()) return true
        return sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY).isNotEmpty()
    }

    fun pickBestLogoUrl(logos: List<BrandLogo>): String? {
        if (logos.isEmpty()) return null
        val rankedLogos = logos.sortedBy { (type) ->
            when (type.lowercase()) {
                "icon" -> 0
                "symbol" -> 1
                "logo" -> 2
                else -> 3
            }
        }
        for ((_, _, formats) in rankedLogos) {
            val rankedFormats = formats.sortedBy { (_, format) ->
                when (format.lowercase()) {
                    "png" -> 0
                    "webp" -> 1
                    "svg" -> 2
                    "jpeg", "jpg" -> 3
                    else -> 4
                }
            }
            val url = rankedFormats.firstOrNull()?.src
            if (!url.isNullOrBlank()) return url
        }
        return null
    }

    fun normalizeBrandColorHexes(colors: List<BrandColor>): List<String> =
        colors.asSequence()
            .mapNotNull { (hex) ->
                val h = hex.trim()
                if (Regex("^#[0-9A-Fa-f]{6}$").matches(h)) h.uppercase() else null
            }
            .distinct()
            .toList()

    fun pickPreferredBrandColorHex(colors: List<BrandColor>): String? =
        colors.firstOrNull { (_, type) ->
            type.equals("accent", ignoreCase = true) || type.equals("primary", ignoreCase = true)
        }
            ?.hex
            ?.trim()
            ?.takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) }
            ?.uppercase()
            ?: normalizeBrandColorHexes(colors).firstOrNull()

    internal fun normalizeDomain(brandInput: String): String {
        var domain = brandInput.trim().lowercase()
        domain = domain.replace(Regex("^https?://"), "")
        domain = domain.replace(Regex("^www\\."), "")
        domain = domain.substringBefore("/").substringBefore("?").substringBefore("#")
        domain = domain.replace(Regex("\\s+"), "")
        if (domain.isEmpty()) return ""
        if (!domain.contains(".")) {
            domain += ".com"
        }
        return domain
    }

    /**
     * Search for a brand by name or domain, returning an explicit outcome for UI error reporting.
     */
    suspend fun searchBrandsResult(context: Context, brandInput: String): BrandSearchOutcome = withContext(Dispatchers.IO) {
        if (brandInput.isBlank()) return@withContext BrandSearchOutcome.Success(emptyList())

        val app = context.applicationContext as? PayablesApplication
        val settings = app?.settingsManager ?: SettingsManager(context)
        val customKey = sanitizeApiKey(settings.getCustomBrandfetchKey())
        val isCustomKey = customKey.isNotEmpty()
        val effectiveKey = if (isCustomKey) customKey else sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY)

        if (effectiveKey.isEmpty()) {
            safeLogWarn("No Brandfetch API key configured; skipping brand search")
            return@withContext BrandSearchOutcome.MissingApiKey
        }

        searchBrandsWithKey(
            brandInput = brandInput,
            apiKey = effectiveKey,
            isCustomKey = isCustomKey,
            usageTracker = app?.apiUsageTracker,
        )
    }

    internal suspend fun searchBrandsWithKey(
        brandInput: String,
        apiKey: String,
        apiBase: String = BRAND_API_BASE,
        isCustomKey: Boolean = true,
        usageTracker: ApiUsageTracker? = null,
    ): BrandSearchOutcome = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) {
            return@withContext BrandSearchOutcome.MissingApiKey
        }
        val domain = normalizeDomain(brandInput)
        if (domain.isEmpty()) {
            return@withContext BrandSearchOutcome.Success(emptyList())
        }
        val url = "$apiBase${java.net.URLEncoder.encode(domain, "UTF-8")}"
        executeBrandRequest(
            urlString = url,
            domainLabel = domain,
            bearerKey = sanitizedKey,
            isCustomKey = isCustomKey,
            usageTracker = usageTracker,
        )
    }

    /**
     * Validate a user-supplied Brandfetch API key against the baseline brandfetch.com domain
     * without falling back to the built-in BuildConfig key.
     */
    suspend fun validateApiKey(
        apiKey: String,
        apiBase: String = BRAND_API_BASE,
        usageTracker: ApiUsageTracker? = null,
    ): BrandSearchOutcome = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) {
            return@withContext BrandSearchOutcome.MissingApiKey
        }
        val url = "$apiBase$VALIDATION_TEST_DOMAIN"
        executeBrandRequest(
            urlString = url,
            domainLabel = VALIDATION_TEST_DOMAIN,
            bearerKey = sanitizedKey,
            isCustomKey = true,
            usageTracker = usageTracker,
        )
    }

    /**
     * Queries Brandfetch's free `/v2/viewer` endpoint for account/key credit usage and quota.
     */
    suspend fun fetchQuotaStatus(context: Context): BrandfetchQuotaResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? PayablesApplication
        val settings = app?.settingsManager ?: SettingsManager(context)
        val customKey = sanitizeApiKey(settings.getCustomBrandfetchKey())
        val isCustomKey = customKey.isNotEmpty()
        val effectiveKey = if (isCustomKey) customKey else sanitizeApiKey(BuildConfig.BRANDFETCH_API_KEY)
        if (effectiveKey.isEmpty()) {
            return@withContext BrandfetchQuotaResult.MissingApiKey
        }
        fetchQuotaStatusWithKey(
            apiKey = effectiveKey,
            isCustomKey = isCustomKey,
            usageTracker = app?.apiUsageTracker,
        )
    }

    internal suspend fun fetchQuotaStatusWithKey(
        apiKey: String,
        isCustomKey: Boolean = true,
        viewerUrl: String = VIEWER_API_URL,
        usageTracker: ApiUsageTracker? = null,
        clock: () -> Long = System::currentTimeMillis,
    ): BrandfetchQuotaResult = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizeApiKey(apiKey)
        if (sanitizedKey.isEmpty()) {
            return@withContext BrandfetchQuotaResult.MissingApiKey
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(viewerUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $sanitizedKey")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10000
                readTimeout = 10000
            }

            when (val responseCode = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val dto = jsonParser.decodeFromString<BrandfetchViewerResponseDto>(response)
                    val used = dto.usage?.used ?: dto.used
                    val quota = dto.usage?.quota ?: dto.quota
                    val remaining = if (quota != null && used != null) {
                        (quota - used).coerceAtLeast(0L)
                    } else {
                        null
                    }
                    val snapshot = RemoteQuotaSnapshot(
                        used = used,
                        limit = quota,
                        remaining = remaining,
                        planName = dto.name,
                        isApproximate = false,
                        isCustomKey = isCustomKey,
                        keyFingerprint = ApiUsageTracker.keyFingerprint(sanitizedKey),
                        fetchedAtMs = clock(),
                    )
                    usageTracker?.updateRemoteQuota(ApiProvider.BRANDFETCH, snapshot)
                    BrandfetchQuotaResult.Success(snapshot)
                }
                HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> {
                    BrandfetchQuotaResult.InvalidApiKey
                }
                else -> {
                    BrandfetchQuotaResult.HttpError(responseCode)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Failed to fetch Brandfetch viewer quota: ${e.message}")
            BrandfetchQuotaResult.NetworkError(e.message)
        } finally {
            connection?.disconnect()
        }
    }

    private fun executeBrandRequest(
        urlString: String,
        domainLabel: String,
        bearerKey: String,
        isCustomKey: Boolean,
        usageTracker: ApiUsageTracker?,
        clock: () -> Long = System::currentTimeMillis,
    ): BrandSearchOutcome {
        var connection: HttpURLConnection? = null
        return try {
            safeLogDebug("Fetching brand: $urlString")
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $bearerKey")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10000
                readTimeout = 10000
            }

            val responseCode = connection.responseCode
            captureQuotaHeaders(
                connection = connection,
                bearerKey = bearerKey,
                isCustomKey = isCustomKey,
                usageTracker = usageTracker,
                clock = clock,
            )

            when (responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val result = parseBrandData(response)
                    usageTracker?.recordRequest(
                        provider = ApiProvider.BRANDFETCH,
                        status = if (result != null) ApiCallStatus.OK else ApiCallStatus.NOT_FOUND,
                    )
                    if (result != null) {
                        BrandSearchOutcome.Success(listOf(result))
                    } else {
                        BrandSearchOutcome.NotFound(domainLabel)
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    safeLogWarn("Brand not found for domain: $domainLabel")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.BRANDFETCH,
                        status = ApiCallStatus.NOT_FOUND,
                    )
                    BrandSearchOutcome.NotFound(domainLabel)
                }
                HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> {
                    safeLogWarn("Brandfetch authentication failed ($responseCode)")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.BRANDFETCH,
                        status = ApiCallStatus.INVALID_KEY,
                        errorDetail = "HTTP $responseCode",
                    )
                    BrandSearchOutcome.InvalidApiKey
                }
                HTTP_TOO_MANY_REQUESTS -> {
                    safeLogWarn("Brandfetch rate limit exceeded (429)")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.BRANDFETCH,
                        status = ApiCallStatus.RATE_LIMITED,
                        errorDetail = "HTTP 429",
                    )
                    BrandSearchOutcome.RateLimitExceeded
                }
                else -> {
                    safeLogWarn("Search failed with code: $responseCode")
                    usageTracker?.recordRequest(
                        provider = ApiProvider.BRANDFETCH,
                        status = ApiCallStatus.ERROR,
                        errorDetail = "HTTP $responseCode",
                    )
                    BrandSearchOutcome.HttpError(responseCode)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Error searching brand for '$domainLabel': ${e.message}", e)
            usageTracker?.recordRequest(
                provider = ApiProvider.BRANDFETCH,
                status = ApiCallStatus.ERROR,
                errorDetail = e.message ?: "Network error",
            )
            BrandSearchOutcome.NetworkError(e.message)
        } finally {
            connection?.disconnect()
        }
    }

    private fun captureQuotaHeaders(
        connection: HttpURLConnection,
        bearerKey: String,
        isCustomKey: Boolean,
        usageTracker: ApiUsageTracker?,
        clock: () -> Long,
    ) {
        if (usageTracker == null) return
        val quota = connection.getHeaderField("x-api-key-quota")?.trim()?.toLongOrNull()
        val approxUsed = connection.getHeaderField("x-api-key-approximate-usage")?.trim()?.toLongOrNull()
        if (quota != null || approxUsed != null) {
            val remaining = if (quota != null && approxUsed != null) {
                (quota - approxUsed).coerceAtLeast(0L)
            } else {
                null
            }
            usageTracker.updateRemoteQuota(
                ApiProvider.BRANDFETCH,
                RemoteQuotaSnapshot(
                    used = approxUsed,
                    limit = quota,
                    remaining = remaining,
                    isApproximate = true,
                    isCustomKey = isCustomKey,
                    keyFingerprint = ApiUsageTracker.keyFingerprint(bearerKey),
                    fetchedAtMs = clock(),
                ),
            )
        }
    }

    /**
     * Search for a brand by name or domain
     * Normalizes input: "Apple" -> "apple.com", "nike.com" -> "nike.com"
     * Returns brand with all logo variations
     */
    suspend fun searchBrands(context: Context, brandInput: String): List<BrandSearchResult> {
        return (searchBrandsResult(context, brandInput) as? BrandSearchOutcome.Success)?.results ?: emptyList()
    }

    /**
     * Parse JSON response from BrandFetch Brand API
     */
    internal fun parseBrandData(jsonResponse: String): BrandSearchResult? {
        return try {
            val (rawName, rawDomain, rawLogos, rawColors) = jsonParser.decodeFromString<BrandfetchResponseDto>(jsonResponse)
            val name = rawName.orEmpty()
            val domain = rawDomain.orEmpty()
            if (name.isEmpty()) return null

            val brandLogos = rawLogos.orEmpty().mapNotNull { (rawType, rawTheme, rawLogoFormats) ->
                val formats = rawLogoFormats.orEmpty().mapNotNull { (rawSrc, rawFormat) ->
                    val src = rawSrc.orEmpty()
                    if (src.isNotEmpty()) {
                        LogoFormat(
                            src = src,
                            format = rawFormat.orEmpty().ifEmpty { "png" },
                        )
                    } else null
                }
                if (formats.isNotEmpty()) {
                    BrandLogo(
                        type = rawType.orEmpty().ifEmpty { "logo" },
                        theme = rawTheme.orEmpty().ifEmpty { "light" },
                        formats = formats,
                    )
                } else null
            }

            if (brandLogos.isEmpty()) return null

            val brandColors = rawColors.orEmpty().mapNotNull { (rawHex, rawType) ->
                val hex = rawHex.orEmpty()
                if (hex.isNotEmpty()) {
                    BrandColor(
                        hex = hex,
                        type = rawType.orEmpty().ifEmpty { "unknown" },
                    )
                } else null
            }

            safeLogDebug("Parsed brand '$name' with ${brandLogos.size} logo variations and ${brandColors.size} colors")
            BrandSearchResult(name, domain, brandLogos, brandColors)
        } catch (e: Exception) {
            safeLogError("Error parsing brand data: ${e.message}", e)
            null
        }
    }

    /**
     * Download and cache a logo from URL to persistent internal storage
     * Returns the local file path
     * Preserves original aspect ratio
     */
    suspend fun downloadAndCacheLogo(context: Context, logoUrl: String, brandName: String): String? = withContext(Dispatchers.IO) {
        try {
            safeLogDebug("Downloading logo from: $logoUrl")

            val request = ImageRequest.Builder(context)
                .data(logoUrl)
                .allowHardware(enable = false)
                .build()

            val result = context.imageLoader.execute(request)

            if (result is SuccessResult) {
                val drawable = result.drawable
                val originalWidth = drawable.intrinsicWidth
                val originalHeight = drawable.intrinsicHeight

                // Preserve aspect ratio: scale down if larger than 512px on either dimension,
                // and guard against SVGs/vectors reporting -1 or 0 intrinsic bounds.
                val maxDimension = 512
                val safeWidth = if (originalWidth > 0) originalWidth else maxDimension
                val safeHeight = if (originalHeight > 0) originalHeight else maxDimension
                val scale = if ((safeWidth > maxDimension) || (safeHeight > maxDimension)) {
                    minOf(maxDimension.toFloat() / safeWidth, maxDimension.toFloat() / safeHeight)
                } else {
                    1f
                }

                val targetWidth = (safeWidth * scale).toInt().coerceAtLeast(1)
                val targetHeight = (safeHeight * scale).toInt().coerceAtLeast(1)

                safeLogDebug("Original: ${originalWidth}x$originalHeight, Target: ${targetWidth}x$targetHeight")

                val bitmap = drawable.toBitmap(
                    width = targetWidth,
                    height = targetHeight,
                    config = Bitmap.Config.ARGB_8888,
                )

                // Use FILES directory (persistent) instead of cache directory
                val fileName = "${brandName.trim().lowercase().replace(" ", "_").replace(Regex("[^a-z0-9_]"), "")}_${System.currentTimeMillis()}.png"
                val iconsDir = File(context.filesDir, "brand_logos")
                iconsDir.mkdirs()
                val file = File(iconsDir, fileName)

                FileOutputStream(file).use { out ->
                    // Use PNG format to preserve quality and transparency
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }

                safeLogDebug("Logo cached at: ${file.absolutePath}")
                return@withContext file.absolutePath
            } else {
                safeLogWarn("Failed to download logo from: $logoUrl")
                return@withContext null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogError("Exception while downloading logo: ${e.message}", e)
            return@withContext null
        }
    }

    // Legacy method kept for compatibility
    @Deprecated("Use searchBrands() instead", ReplaceWith("searchBrands(context, domain)"))
    suspend fun fetchAndCacheLogo(context: Context, domain: String): String? {
        val results = searchBrands(context, domain)
        if (results.isEmpty()) return null

        val (brandName, _, logos) = results.first()
        val (_, _, formats) = logos.firstOrNull() ?: return null
        val (firstFormatSrc) = formats.firstOrNull() ?: return null

        return downloadAndCacheLogo(context, firstFormatSrc, brandName)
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









