@file:Suppress("ReplaceIsEmptyWithIfEmpty")

package com.app.payables.util

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.app.payables.BuildConfig
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Represents a single logo format variation
 */
data class LogoFormat(
    val src: String,
    val format: String  // png, svg, webp
)

/**
 * Represents a logo with all its variations
 */
data class BrandLogo(
    val type: String,       // icon, logo, symbol
    val theme: String,      // light, dark
    val formats: List<LogoFormat>
)

/**
 * Represents a single brand color from the BrandFetch API
 */
data class BrandColor(
    val hex: String,        // #RRGGBB format
    val type: String        // accent, dark, light, primary, etc.
)

/**
 * Data class representing a brand's complete logo collection from BrandFetch API
 */
data class BrandSearchResult(
    val name: String,
    val domain: String,
    val logos: List<BrandLogo>,
    val colors: List<BrandColor> = emptyList()
)

@Suppress("unused")
object LogoKitService {
    // BrandFetch Brand API - Set brandfetch.api.key in local.properties or configure in App API settings
    // Documentation: https://docs.brandfetch.io/
    private const val BRAND_API_BASE = "https://api.brandfetch.io/v2/brands/"

    
    private const val TAG = "LogoKitService"

    /**
     * Search for a brand by name or domain
     * Normalizes input: "Apple" -> "apple.com", "nike.com" -> "nike.com"
     * Returns brand with all logo variations
     */
    suspend fun searchBrands(context: Context, brandInput: String): List<BrandSearchResult> = withContext(Dispatchers.IO) {
        if (brandInput.isBlank()) return@withContext emptyList()
        
        val settings = SettingsManager(context)
        val customKey = settings.getCustomBrandfetchKey()
        val effectiveKey = if (customKey.isNotBlank()) customKey.trim() else BuildConfig.BRANDFETCH_API_KEY
        if (effectiveKey.isBlank()) {
            Log.w(TAG, "No Brandfetch API key configured; skipping brand search")
            return@withContext emptyList()
        }

        try {
            // Normalize domain input (same logic as HTML template)
            var domain = brandInput.lowercase().trim()
            
            domain = if (!domain.contains(".")) {
                // Assume it's a brand name, convert to .com domain
                domain.replace(Regex("\\s+"), "") + ".com"
            } else {
                // Remove http://, https://, www.
                domain.replace(Regex("^(https?://)?(www\\.)?"), "")
            }
            
            val url = "$BRAND_API_BASE${java.net.URLEncoder.encode(domain, "UTF-8")}"
            Log.d(TAG, "Fetching brand: $url")

            val connection = URL(url).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("Authorization", "Bearer $effectiveKey")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.connectTimeout = 10000
            connection.readTimeout = 10000

            when (val responseCode = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    connection.disconnect()
                    
                    val result = parseBrandData(response)
                    return@withContext if (result != null) listOf(result) else emptyList()
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    Log.w(TAG, "Brand not found for domain: $domain")
                    connection.disconnect()
                    return@withContext emptyList()
                }
                else -> {
                    Log.w(TAG, "Search failed with code: $responseCode")
                    connection.disconnect()
                    return@withContext emptyList()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error searching brand for '$brandInput': ${e.message}", e)
            return@withContext emptyList()
        }
    }

    /**
     * Parse JSON response from BrandFetch Brand API
     */
    private fun parseBrandData(jsonResponse: String): BrandSearchResult? {
        try {
            val json = JSONObject(jsonResponse)
            
            val name = json.optString("name", "")
            val domain = json.optString("domain", "")
            
            if (name.isEmpty()) return null
            
            val logosArray = json.optJSONArray("logos") ?: return null
            val brandLogos = mutableListOf<BrandLogo>()
            
            for (i in 0 until logosArray.length()) {
                val logoObj = logosArray.getJSONObject(i)
                
                val type = logoObj.optString("type", "logo")
                val theme = logoObj.optString("theme", "light")
                val formatsArray = logoObj.optJSONArray("formats") ?: continue
                
                val formats = mutableListOf<LogoFormat>()
                for (j in 0 until formatsArray.length()) {
                    val formatObj = formatsArray.getJSONObject(j)
                    val src = formatObj.optString("src", "")
                    val format = formatObj.optString("format", "png")
                    
                    if (src.isNotEmpty()) {
                        formats.add(LogoFormat(src, format))
                    }
                }
                
                if (formats.isNotEmpty()) {
                    brandLogos.add(BrandLogo(type, theme, formats))
                }
            }
            
            if (brandLogos.isEmpty()) return null
            
            // Parse colors
            val brandColors = mutableListOf<BrandColor>()
            val colorsArray = json.optJSONArray("colors")
            if (colorsArray != null) {
                for (k in 0 until colorsArray.length()) {
                    val colorObj = colorsArray.getJSONObject(k)
                    val hex = colorObj.optString("hex", "")
                    val colorType = colorObj.optString("type", "unknown")
                    if (hex.isNotEmpty()) {
                        brandColors.add(BrandColor(hex, colorType))
                    }
                }
            }
            
            Log.d(TAG, "Parsed brand '$name' with ${brandLogos.size} logo variations and ${brandColors.size} colors")
            return BrandSearchResult(name, domain, brandLogos, brandColors)
            
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing brand data: ${e.message}", e)
            return null
        }
    }

    /**
     * Download and cache a logo from URL to persistent internal storage
     * Returns the local file path
     * Preserves original aspect ratio
     */
    suspend fun downloadAndCacheLogo(context: Context, logoUrl: String, brandName: String): String? = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Downloading logo from: $logoUrl")

            val request = ImageRequest.Builder(context)
                .data(logoUrl)
                .allowHardware(false)
                .build()

            val result = context.imageLoader.execute(request)

            if (result is SuccessResult) {
                val drawable = result.drawable
                val originalWidth = drawable.intrinsicWidth
                val originalHeight = drawable.intrinsicHeight
                
                // Preserve aspect ratio: scale down if larger than 512px on either dimension
                val maxDimension = 512
                val scale = if (originalWidth > maxDimension || originalHeight > maxDimension) {
                    minOf(maxDimension.toFloat() / originalWidth, maxDimension.toFloat() / originalHeight)
                } else {
                    1f
                }
                
                val targetWidth = (originalWidth * scale).toInt().coerceAtLeast(1)
                val targetHeight = (originalHeight * scale).toInt().coerceAtLeast(1)
                
                Log.d(TAG, "Original: ${originalWidth}x${originalHeight}, Target: ${targetWidth}x${targetHeight}")
                
                val bitmap = drawable.toBitmap(
                    width = targetWidth,
                    height = targetHeight,
                    config = Bitmap.Config.ARGB_8888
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
                
                Log.d(TAG, "Logo cached at: ${file.absolutePath}")
                return@withContext file.absolutePath
            } else {
                Log.w(TAG, "Failed to download logo from: $logoUrl")
                return@withContext null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception while downloading logo: ${e.message}", e)
            return@withContext null
        }
    }
    
    // Legacy method kept for compatibility
    @Deprecated("Use searchBrands() instead", ReplaceWith("searchBrands(context, domain)"))
    suspend fun fetchAndCacheLogo(context: Context, domain: String): String? {
        val results = searchBrands(context, domain)
        if (results.isEmpty()) return null
        
        val firstResult = results.first()
        val firstLogo = firstResult.logos.firstOrNull() ?: return null
        val firstFormat = firstLogo.formats.firstOrNull() ?: return null
        
        return downloadAndCacheLogo(context, firstFormat.src, firstResult.name)
    }
}









