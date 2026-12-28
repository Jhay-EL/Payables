package com.app.payables.data

import android.content.Context
import android.util.Log
import com.app.payables.util.LogoKitService
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Inflater

@Serializable
data class TheSVGBrand(
    val slug: String,
    val title: String,
    val aliases: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val hex: String = "",
    val url: String? = null,
    val variants: List<String> = listOf("default"),
) {
    /** Valid `#RRGGBB` hex string for this brand, if provided by theSVG. */
    val normalizedHexColor: String?
        get() {
            val cleaned = hex.trim().removePrefix("#").uppercase()
            if (cleaned.length == 6 && cleaned.all { it.isHexDigit() }) {
                return "#$cleaned"
            }
            if (cleaned.length == 3 && cleaned.all { it.isHexDigit() }) {
                val expanded = buildString(6) {
                    cleaned.forEach { c ->
                        append(c)
                        append(c)
                    }
                }
                return "#$expanded"
            }
            return null
        }

    val brandColorHexes: List<String>
        get() = normalizedHexColor?.let { listOf(it) } ?: emptyList()

    /** Preferred variant for single-icon previews and auto-enrichment. */
    val primaryVariant: String
        get() {
            val preferred = listOf("default", "color", "light", "dark", "mono", "wordmark")
            for (v in preferred) {
                if (variants.contains(v)) return v
            }
            return variants.firstOrNull() ?: "default"
        }

    val domainHost: String?
        get() {
            val raw = url?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val candidate = if (raw.contains("://")) raw else "https://$raw"
            val host = runCatching { URI(candidate).host?.lowercase() }.getOrNull().orEmpty()
            val cleaned = host.removePrefix("www.")
            return cleaned.takeIf { it.isNotEmpty() }
        }
}

@Serializable
data class TheSVGBundledRegistry(
    val version: Int = 1,
    val bundledAt: String? = null,
    val total: Int = 0,
    val icons: List<TheSVGBrand> = emptyList(),
)

data class TheSVGPendingBrandUpdate(
    val brand: TheSVGBrand,
    val missingVariants: List<String>,
)

data class TheSVGUpdateCheckResult(
    val remoteTotal: Int,
    val currentTotal: Int,
    val newBrandCount: Int,
    val newVariantCount: Int,
    val pendingUpdates: List<TheSVGPendingBrandUpdate>,
) {
    val hasUpdates: Boolean
        get() = pendingUpdates.isNotEmpty()
}

sealed class TheSVGUpdateOutcome {
    data class Success(val result: TheSVGUpdateCheckResult) : TheSVGUpdateOutcome()
    data class HttpError(val statusCode: Int) : TheSVGUpdateOutcome()
    data object DecodingFailed : TheSVGUpdateOutcome()
    data class NetworkError(val message: String?) : TheSVGUpdateOutcome()
}

data class TheSVGCatalogStats(
    val bundledBrandCount: Int = 0,
    val updatedOverlayBrandCount: Int = 0,
    val totalBrandCount: Int = 0,
    val totalVariantCount: Int = 0,
    val bundledDateText: String? = null,
    val lastCheckedAtMs: Long = 0L,
    val lastUpdatedAtMs: Long = 0L,
)

private data class PackIndexEntry(
    val offset: Long,
    val compressedSize: Int,
    val uncompressedSize: Int,
)

/**
 * O(1) random-access reader for the `TSVG` v1 binary pack bundled in APK assets.
 * Uses zero-copy `MappedByteBuffer` when available (via `noCompress` in Gradle)
 * and falls back safely to an in-memory `ByteBuffer`.
 */
internal class TheSVGPackReader private constructor(
    private val buffer: ByteBuffer,
    private val index: Map<String, PackIndexEntry>,
) {
    val variantCount: Int
        get() = index.size

    fun contains(slug: String, variant: String): Boolean =
        index.containsKey("$slug/$variant")

    fun readSVGData(slug: String, variant: String): ByteArray? {
        val entry = index["$slug/$variant"] ?: return null
        val start = entry.offset.toInt()
        val length = entry.compressedSize
        if (start < 0 || length <= 0 || start + length > buffer.capacity()) {
            return null
        }
        val compressed = ByteArray(length)
        val slice = buffer.duplicate()
        slice.position(start)
        slice.limit(start + length)
        slice.get(compressed)
        return TheSVGCatalogService.inflateRawDeflate(compressed)
    }

    companion object {
        fun fromAsset(context: Context, assetPath: String): TheSVGPackReader? {
            // 1. Prefer zero-copy memory-mapped read via AssetFileDescriptor (requires noCompress)
            val mapped: ByteBuffer? = try {
                context.assets.openFd(assetPath).use { afd ->
                    FileInputStream(afd.fileDescriptor).use { fis ->
                        fis.channel.map(
                            FileChannel.MapMode.READ_ONLY,
                            afd.startOffset,
                            afd.length,
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (mapped != null) {
                fromByteBuffer(mapped)?.let { return it }
            }

            // 2. Fallback: stream entire asset into heap ByteBuffer
            return try {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                fromBytes(bytes)
            } catch (_: Exception) {
                null
            }
        }

        fun fromBytes(bytes: ByteArray): TheSVGPackReader? =
            fromByteBuffer(ByteBuffer.wrap(bytes))

        fun fromByteBuffer(buffer: ByteBuffer): TheSVGPackReader? {
            val totalBytes = buffer.capacity()
            if (totalBytes < 12) return null

            // Verify "TSVG" magic
            if (buffer.get(0) != 0x54.toByte() ||
                buffer.get(1) != 0x53.toByte() ||
                buffer.get(2) != 0x56.toByte() ||
                buffer.get(3) != 0x47.toByte()
            ) {
                return null
            }

            val version = readU32(buffer, 4)
            if (version != 1L) return null

            val countLong = readU32(buffer, 8)
            if (countLong <= 0L || countLong >= 500_000L) return null
            val count = countLong.toInt()

            val parsedIndex = HashMap<String, PackIndexEntry>(count * 4 / 3 + 1)
            var cursor = 12
            val keyBuf = ByteArray(512)

            for (i in 0 until count) {
                if (cursor + 2 > totalBytes) return null
                val keyLen = readU16(buffer, cursor)
                cursor += 2
                if (keyLen <= 0 || keyLen >= 512 || cursor + keyLen + 16 > totalBytes) {
                    return null
                }

                val slice = buffer.duplicate()
                slice.position(cursor)
                slice.limit(cursor + keyLen)
                slice.get(keyBuf, 0, keyLen)
                val key = String(keyBuf, 0, keyLen, Charsets.UTF_8)

                val metaStart = cursor + keyLen
                val offset = readU64(buffer, metaStart)
                val compSize = readU32(buffer, metaStart + 8).toInt()
                val uncompSize = readU32(buffer, metaStart + 12).toInt()
                cursor = metaStart + 16

                parsedIndex[key] = PackIndexEntry(
                    offset = offset,
                    compressedSize = compSize,
                    uncompressedSize = uncompSize,
                )
            }

            return TheSVGPackReader(buffer = buffer, index = parsedIndex)
        }

        private fun readU16(buf: ByteBuffer, pos: Int): Int {
            val b0 = buf.get(pos).toInt() and 0xFF
            val b1 = buf.get(pos + 1).toInt() and 0xFF
            return b0 or (b1 shl 8)
        }

        private fun readU32(buf: ByteBuffer, pos: Int): Long {
            val b0 = (buf.get(pos).toInt() and 0xFF).toLong()
            val b1 = (buf.get(pos + 1).toInt() and 0xFF).toLong()
            val b2 = (buf.get(pos + 2).toInt() and 0xFF).toLong()
            val b3 = (buf.get(pos + 3).toInt() and 0xFF).toLong()
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        private fun readU64(buf: ByteBuffer, pos: Int): Long {
            val low = readU32(buf, pos)
            val high = readU32(buf, pos + 4)
            return low or (high shl 32)
        }
    }
}

/**
 * Fully offline curated brand logo catalog powered by GLINCKER/thesvg:
 * - Bundles 8,153+ brand logos inside the APK (`assets/thesvg/thesvg_registry.json.zlib` + `thesvg_icons.pack`)
 * - O(1) random-access SVG loading via memory-mapped binary pack + raw DEFLATE decompression
 * - Optional incremental online update engine in Settings to pull newly added logos from thesvg.org
 *   into app-private storage (`filesDir/thesvg_updates/`) so updates remain 100% offline afterward.
 */
class TheSVGCatalogService(
    context: Context,
    private val settingsManager: SettingsManager,
) {
    private val appContext = context.applicationContext ?: context
    private val lock = Any()

    private data class SearchEntry(
        val brand: TheSVGBrand,
        val slugLower: String,
        val slugCompact: String,
        val titleLower: String,
        val domainHost: String?,
        val aliasesLower: List<String>,
        val categoriesLower: List<String>,
    )

    @Volatile
    private var isLoaded = false
    private var bundledBrands: List<TheSVGBrand> = emptyList()
    private val overlayBrands = LinkedHashMap<String, TheSVGBrand>()
    private var mergedBrands: List<TheSVGBrand> = emptyList()
    private var searchEntries: List<SearchEntry> = emptyList()
    private var brandBySlug: Map<String, TheSVGBrand> = emptyMap()
    private var brandByDomainHost: Map<String, TheSVGBrand> = emptyMap()
    private var brandByLowerTitle: Map<String, TheSVGBrand> = emptyMap()
    private var brandByLowerAlias: Map<String, TheSVGBrand> = emptyMap()
    private var bundledAtString: String? = null
    private var packReader: TheSVGPackReader? = null

    private val updatesRootDir: File
        get() = File(appContext.filesDir, "thesvg_updates").apply { mkdirs() }

    private val overlayRegistryFile: File
        get() = File(updatesRootDir, "overlay_registry.json")

    private val overlaySvgsDir: File
        get() = File(updatesRootDir, "svgs").apply { mkdirs() }

    private fun overlaySvgFile(slug: String, variant: String): File {
        val safeSlug = slug.filter { it.code < 128 && (it.isLetterOrDigit() || it == '-' || it == '_') }
        val safeVariant = variant.filter { it.code < 128 && (it.isLetterOrDigit() || it == '-' || it == '_') }
        return File(File(overlaySvgsDir, safeSlug), "$safeVariant.svg")
    }

    private fun ensureLoaded() {
        if (isLoaded) return

        var loadedBundled: List<TheSVGBrand> = emptyList()
        var loadedBundledAt: String? = null

        try {
            val compBytes = appContext.assets.open(ASSET_REGISTRY_PATH).use { it.readBytes() }
            val inflated = inflateRawDeflate(compBytes)
            if (inflated != null) {
                val parsed = jsonParser.decodeFromString<TheSVGBundledRegistry>(
                    String(inflated, Charsets.UTF_8),
                )
                loadedBundled = parsed.icons
                loadedBundledAt = parsed.bundledAt
            }
        } catch (e: Exception) {
            safeLogWarn("Failed to load bundled theSVG registry: ${e.message}")
        }

        val reader = TheSVGPackReader.fromAsset(appContext, ASSET_PACK_PATH)

        val loadedOverlay = LinkedHashMap<String, TheSVGBrand>()
        val regFile = overlayRegistryFile
        if (regFile.exists()) {
            try {
                val decoded = jsonParser.decodeFromString<List<TheSVGBrand>>(regFile.readText(Charsets.UTF_8))
                for (brand in decoded) {
                    loadedOverlay[brand.slug] = brand
                }
            } catch (e: Exception) {
                safeLogWarn("Failed to load theSVG overlay registry: ${e.message}")
            }
        }

        synchronized(lock) {
            if (!isLoaded) {
                bundledBrands = loadedBundled
                bundledAtString = loadedBundledAt
                packReader = reader
                overlayBrands.clear()
                overlayBrands.putAll(loadedOverlay)
                rebuildMergedIndexLocked()
                isLoaded = true
            }
        }
    }

    private fun rebuildMergedIndexLocked() {
        val bySlug = HashMap<String, TheSVGBrand>(bundledBrands.size + overlayBrands.size + 16)

        for (brand in bundledBrands) {
            bySlug[brand.slug] = brand
        }
        for ((slug, overlay) in overlayBrands) {
            val existing = bySlug[slug]
            if (existing != null) {
                val mergedVariants = existing.variants.toMutableList()
                for (v in overlay.variants) {
                    if (!mergedVariants.contains(v)) mergedVariants.add(v)
                }
                bySlug[slug] = TheSVGBrand(
                    slug = slug,
                    title = overlay.title,
                    aliases = overlay.aliases.ifEmpty { existing.aliases },
                    categories = overlay.categories.ifEmpty { existing.categories },
                    hex = overlay.hex.ifEmpty { existing.hex },
                    url = overlay.url ?: existing.url,
                    variants = mergedVariants,
                )
            } else {
                bySlug[slug] = overlay
            }
        }

        val sorted = bySlug.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

        val entries = ArrayList<SearchEntry>(sorted.size)
        val byHost = HashMap<String, TheSVGBrand>(sorted.size)
        val byTitle = HashMap<String, TheSVGBrand>(sorted.size)
        val byAlias = HashMap<String, TheSVGBrand>()

        for (brand in sorted) {
            val slugLower = brand.slug.lowercase()
            val slugCompact = slugLower.filter { it.isLetterOrDigit() }
            val titleLower = brand.title.lowercase()
            val host = brand.domainHost
            val aliasesLower = brand.aliases.map { it.lowercase() }
            val categoriesLower = brand.categories.map { it.lowercase() }

            entries.add(
                SearchEntry(
                    brand = brand,
                    slugLower = slugLower,
                    slugCompact = slugCompact,
                    titleLower = titleLower,
                    domainHost = host,
                    aliasesLower = aliasesLower,
                    categoriesLower = categoriesLower,
                ),
            )

            if (host != null && !byHost.containsKey(host)) {
                byHost[host] = brand
            }
            if (!byTitle.containsKey(titleLower)) {
                byTitle[titleLower] = brand
            }
            for (alias in aliasesLower) {
                if (!byAlias.containsKey(alias)) {
                    byAlias[alias] = brand
                }
            }
        }

        brandBySlug = bySlug
        mergedBrands = sorted
        searchEntries = entries
        brandByDomainHost = byHost
        brandByLowerTitle = byTitle
        brandByLowerAlias = byAlias
    }

    fun stats(): TheSVGCatalogStats {
        ensureLoaded()
        val bundledCount: Int
        val mergedCount: Int
        val variantCount: Int
        val bundledDate: String?
        synchronized(lock) {
            bundledCount = bundledBrands.size
            mergedCount = mergedBrands.size
            variantCount = mergedBrands.sumOf { it.variants.size }
            bundledDate = bundledAtString
        }
        return TheSVGCatalogStats(
            bundledBrandCount = bundledCount,
            updatedOverlayBrandCount = (mergedCount - bundledCount).coerceAtLeast(0),
            totalBrandCount = mergedCount,
            totalVariantCount = variantCount,
            bundledDateText = bundledDate,
            lastCheckedAtMs = settingsManager.getTheSvgLastCheckedMs(),
            lastUpdatedAtMs = settingsManager.getTheSvgLastUpdatedMs(),
        )
    }

    fun brand(slug: String): TheSVGBrand? {
        ensureLoaded()
        return synchronized(lock) { brandBySlug[slug.lowercase()] }
    }

    fun featuredBrands(): List<TheSVGBrand> {
        ensureLoaded()
        return synchronized(lock) {
            FEATURED_SLUGS.mapNotNull { brandBySlug[it] }
        }
    }

    /** Reads the raw SVG string for `(slug, variant)` 100% offline (overlay first, then binary pack). */
    fun loadSVGString(slug: String, variant: String): String? {
        ensureLoaded()

        val hasOverlay: Boolean
        val reader: TheSVGPackReader?
        synchronized(lock) {
            hasOverlay = overlayBrands.containsKey(slug)
            reader = packReader
        }

        if (hasOverlay) {
            val file = overlaySvgFile(slug, variant)
            if (file.exists()) {
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                if (text != null && text.contains("<svg", ignoreCase = true)) {
                    return text
                }
            }
        }

        val data = reader?.readSVGData(slug, variant) ?: return null
        val text = String(data, Charsets.UTF_8)
        return text.takeIf { it.contains("<svg", ignoreCase = true) }
    }

    /** Returns whether a `(slug, variant)` SVG is already stored locally (bundled or overlay). */
    fun hasLocalSVG(slug: String, variant: String): Boolean {
        ensureLoaded()
        val hasOverlay: Boolean
        val reader: TheSVGPackReader?
        synchronized(lock) {
            hasOverlay = overlayBrands.containsKey(slug)
            reader = packReader
        }
        if (hasOverlay && overlaySvgFile(slug, variant).exists()) {
            return true
        }
        return reader?.contains(slug, variant) ?: false
    }

    /** Instant offline fuzzy search across all 8,153+ brands (title, slug, aliases, domain, categories). */
    fun search(query: String, limit: Int = 60): List<TheSVGBrand> {
        ensureLoaded()
        val raw = query.trim().lowercase()
        if (raw.isEmpty()) return featuredBrands()

        val entries = synchronized(lock) { searchEntries }
        return rankBrands(entries.map { it.brand }, raw, limit)
    }

    /** High-confidence offline brand matcher for Email Scanner & Add Payable auto-enrichment. */
    fun findBestMatch(title: String, website: String = ""): TheSVGBrand? {
        ensureLoaded()
        val trimmedTitle = title.trim()
        if (trimmedTitle.isNotEmpty() && isGenericPersonalBillTitle(trimmedTitle)) {
            return null
        }

        val bySlug: Map<String, TheSVGBrand>
        val byHost: Map<String, TheSVGBrand>
        val byTitle: Map<String, TheSVGBrand>
        val byAlias: Map<String, TheSVGBrand>
        synchronized(lock) {
            bySlug = brandBySlug
            byHost = brandByDomainHost
            byTitle = brandByLowerTitle
            byAlias = brandByLowerAlias
        }

        return matchBestBrand(
            title = trimmedTitle,
            website = website,
            bySlug = bySlug,
            byHost = byHost,
            byTitle = byTitle,
            byAlias = byAlias,
        )
    }

    /** Checks `https://thesvg.org/api/registry.json` for newly added brand logos and variants. */
    suspend fun checkForUpdates(
        registryUrl: String = REMOTE_REGISTRY_URL,
    ): TheSVGUpdateOutcome = withContext(Dispatchers.IO) {
        ensureLoaded()

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(registryUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                connectTimeout = 20_000
                readTimeout = 20_000
            }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext TheSVGUpdateOutcome.HttpError(code)
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val remoteBrands = parseRemoteRegistryJson(body)
                ?: return@withContext TheSVGUpdateOutcome.DecodingFailed

            settingsManager.setTheSvgLastCheckedMs(System.currentTimeMillis())

            val localSlugs = synchronized(lock) { brandBySlug.keys.toSet() }
            val diff = computeUpdateDiff(
                remoteBrands = remoteBrands,
                localBrandSlugs = localSlugs,
                hasLocalVariant = { slug, variant -> hasLocalSVG(slug, variant) },
            )
            TheSVGUpdateOutcome.Success(diff)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("theSVG update check failed: ${e.message}")
            TheSVGUpdateOutcome.NetworkError(e.message)
        } finally {
            connection?.disconnect()
        }
    }

    /** Downloads newly added brand SVGs into the offline overlay store so they work 100% offline. */
    suspend fun downloadUpdates(
        checkResult: TheSVGUpdateCheckResult,
        iconBaseUrl: String = REMOTE_ICON_BASE_URL,
        onProgress: suspend (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): Int = withContext(Dispatchers.IO) {
        ensureLoaded()
        if (checkResult.pendingUpdates.isEmpty()) return@withContext 0

        data class DownloadJob(val brand: TheSVGBrand, val variant: String)

        val jobs = checkResult.pendingUpdates.flatMap { update ->
            update.missingVariants.map { variant -> DownloadJob(update.brand, variant) }
        }
        val totalJobs = jobs.size
        if (totalJobs == 0) return@withContext 0

        val succeededBrands = LinkedHashMap<String, Pair<TheSVGBrand, MutableList<String>>>()
        var completed = 0
        var downloadedCount = 0
        val semaphore = Semaphore(8)

        val batchSize = 8
        for (batchStart in jobs.indices step batchSize) {
            val batch = jobs.subList(batchStart, minOf(batchStart + batchSize, totalJobs))
            val batchResults = coroutineScope {
                batch.map { job ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val encodedSlug = URLEncoder.encode(job.brand.slug, "UTF-8").replace("+", "%20")
                            val encodedVariant = URLEncoder.encode(job.variant, "UTF-8").replace("+", "%20")
                            val urlString = "$iconBaseUrl/$encodedSlug/$encodedVariant.svg"
                            var conn: HttpURLConnection? = null
                            try {
                                conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                                    requestMethod = "GET"
                                    connectTimeout = 15_000
                                    readTimeout = 15_000
                                }
                                if (conn.responseCode in 200..299) {
                                    val bytes = conn.inputStream.use { it.readBytes() }
                                    val text = String(bytes, Charsets.UTF_8)
                                    if (text.contains("<svg", ignoreCase = true)) {
                                        return@withPermit job to bytes
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Skip individual icon failures cleanly
                            } finally {
                                conn?.disconnect()
                            }
                            job to null
                        }
                    }
                }.awaitAll()
            }

            for ((job, svgBytes) in batchResults) {
                completed++
                if (svgBytes != null) {
                    val dest = overlaySvgFile(job.brand.slug, job.variant)
                    dest.parentFile?.mkdirs()
                    val written = runCatching {
                        val tmp = File(dest.parentFile, "${dest.name}.tmp")
                        tmp.writeBytes(svgBytes)
                        if (!tmp.renameTo(dest)) {
                            dest.writeBytes(svgBytes)
                            tmp.delete()
                        }
                        true
                    }.getOrDefault(false)

                    if (written) {
                        downloadedCount++
                        val entry = succeededBrands.getOrPut(job.brand.slug) {
                            job.brand to mutableListOf()
                        }
                        if (!entry.second.contains(job.variant)) {
                            entry.second.add(job.variant)
                        }
                    }
                }
            }

            onProgress(completed, totalJobs)
        }

        if (succeededBrands.isNotEmpty()) {
            val snapshot = synchronized(lock) {
                for ((slug, pair) in succeededBrands) {
                    val (brand, addedVariants) = pair
                    val existing = overlayBrands[slug]
                    val mergedVariants = existing?.variants?.toMutableList() ?: mutableListOf()
                    for (v in addedVariants) {
                        if (!mergedVariants.contains(v)) mergedVariants.add(v)
                    }
                    overlayBrands[slug] = TheSVGBrand(
                        slug = slug,
                        title = brand.title,
                        aliases = brand.aliases,
                        categories = brand.categories,
                        hex = brand.hex,
                        url = brand.url,
                        variants = mergedVariants,
                    )
                }
                rebuildMergedIndexLocked()
                overlayBrands.values.toList()
            }

            runCatching {
                val encoded = jsonParser.encodeToString(snapshot)
                val tmp = File(updatesRootDir, "overlay_registry.json.tmp")
                tmp.writeText(encoded, Charsets.UTF_8)
                if (!tmp.renameTo(overlayRegistryFile)) {
                    overlayRegistryFile.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                }
            }
            settingsManager.setTheSvgLastUpdatedMs(System.currentTimeMillis())
        }

        downloadedCount
    }

    fun resetDownloadedUpdates() {
        ensureLoaded()
        runCatching { overlayRegistryFile.delete() }
        runCatching { overlaySvgsDir.deleteRecursively() }
        settingsManager.clearTheSvgLastUpdatedMs()
        synchronized(lock) {
            overlayBrands.clear()
            rebuildMergedIndexLocked()
        }
    }

    companion object {
        private const val TAG = "TheSVGCatalogService"
        private const val ASSET_REGISTRY_PATH = "thesvg/thesvg_registry.json.zlib"
        private const val ASSET_PACK_PATH = "thesvg/thesvg_icons.pack"
        const val REMOTE_REGISTRY_URL = "https://thesvg.org/api/registry.json"
        const val REMOTE_ICON_BASE_URL = "https://thesvg.org/icons"
        const val GITHUB_CATALOG_URL = "https://github.com/GLINCKER/thesvg"

        private val jsonParser = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val PREFERRED_VARIANT_ORDER = listOf(
            "default", "color", "light", "dark", "mono", "wordmark", "wordmarkLight", "wordmarkDark",
        )

        val FEATURED_SLUGS: List<String> = listOf(
            "netflix", "spotify", "apple", "youtube", "disney-plus", "amazon",
            "microsoft", "google", "openai", "claude", "adobe", "notion",
            "github", "figma", "dropbox", "slack", "zoom", "proton",
            "icloud", "playstation", "xbox", "nintendo", "hulu", "twitch",
            "audible", "uber", "airbnb", "canva",
        )

        private val GENERIC_PERSONAL_BILL_TERMS = listOf(
            "rent", "mortgage", "electricity", "electric bill", "water bill", "gas bill",
            "property tax", "hoa", "childcare", "daycare", "tuition", "allowance",
            "groceries", "parking", "condo fee", "car loan", "student loan", "landlord",
        )

        private val SUBSCRIPTION_NOISE_WORDS = setOf(
            "premium", "pro", "plus", "standard", "basic", "family", "individual",
            "student", "business", "enterprise", "team", "ultimate", "unlimited",
            "subscription", "membership", "plan", "billing", "invoice", "receipt",
            "monthly", "yearly", "annual", "inc", "inc.", "llc", "ltd", "ltd.", "corp",
        )

        internal fun inflateRawDeflate(compressed: ByteArray): ByteArray? {
            if (compressed.isEmpty()) return null
            // Apple NSData.decompressed(using: .zlib) emits raw DEFLATE (nowrap = true)
            inflateWithMode(compressed, nowrap = true)?.let { return it }
            // Fallback to standard RFC 1950 zlib header if ever encountered
            return inflateWithMode(compressed, nowrap = false)
        }

        private fun inflateWithMode(compressed: ByteArray, nowrap: Boolean): ByteArray? {
            val inflater = Inflater(nowrap)
            return try {
                inflater.setInput(compressed)
                val output = ByteArrayOutputStream((compressed.size * 2).coerceAtLeast(256))
                val buf = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        output.write(buf, 0, count)
                    }
                }
                val bytes = output.toByteArray()
                bytes.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            } finally {
                inflater.end()
            }
        }

        fun isGenericPersonalBillTitle(rawTitle: String): Boolean {
            val lower = rawTitle.trim().lowercase()
            if (lower.isEmpty()) return false
            return GENERIC_PERSONAL_BILL_TERMS.any { lower == it || lower.contains(it) }
        }

        fun stripSubscriptionNoise(rawTitle: String): String {
            val tokens = rawTitle
                .replace("(", " ")
                .replace(")", " ")
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
            val filtered = tokens.filter { !SUBSCRIPTION_NOISE_WORDS.contains(it.lowercase()) }
            val joined = filtered.joinToString(" ").trim()
            return joined.ifEmpty { rawTitle.trim() }
        }

        internal fun rankBrands(
            brands: List<TheSVGBrand>,
            rawQueryLower: String,
            limit: Int = 60,
        ): List<TheSVGBrand> {
            val normalizedDomain = LogoKitService.normalizeDomain(rawQueryLower)
            val compactQuery = rawQueryLower.filter { it.isLetterOrDigit() }

            val scored = ArrayList<Pair<TheSVGBrand, Int>>(64)
            for (brand in brands) {
                val slugLower = brand.slug.lowercase()
                val titleLower = brand.title.lowercase()
                val aliasesLower = brand.aliases.map { it.lowercase() }
                val categoriesLower = brand.categories.map { it.lowercase() }
                val host = brand.domainHost
                val slugCompact = slugLower.filter { it.isLetterOrDigit() }

                val score = when {
                    slugLower == rawQueryLower || titleLower == rawQueryLower -> 1000
                    host != null && (host == normalizedDomain || host == rawQueryLower) -> 960
                    aliasesLower.contains(rawQueryLower) -> 920
                    compactQuery.isNotEmpty() && slugCompact == compactQuery -> 880
                    slugLower.startsWith(rawQueryLower) || titleLower.startsWith(rawQueryLower) ->
                        780 - minOf(80, kotlin.math.abs(titleLower.length - rawQueryLower.length))
                    aliasesLower.any { it.startsWith(rawQueryLower) } -> 700
                    titleLower.contains(rawQueryLower) || slugLower.contains(rawQueryLower) ->
                        520 - minOf(80, kotlin.math.abs(titleLower.length - rawQueryLower.length))
                    aliasesLower.any { it.contains(rawQueryLower) } -> 460
                    categoriesLower.any { it.contains(rawQueryLower) } -> 260
                    else -> 0
                }

                if (score > 0) {
                    scored.add(brand to score)
                }
            }

            scored.sortWith(
                compareByDescending<Pair<TheSVGBrand, Int>> { it.second }
                    .thenBy { it.first.title.length }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.title },
            )
            return scored.take(limit).map { it.first }
        }

        internal fun matchBestBrand(
            title: String,
            website: String,
            bySlug: Map<String, TheSVGBrand>,
            byHost: Map<String, TheSVGBrand>,
            byTitle: Map<String, TheSVGBrand>,
            byAlias: Map<String, TheSVGBrand>,
        ): TheSVGBrand? {
            val trimmedTitle = title.trim()
            if (trimmedTitle.isNotEmpty() && isGenericPersonalBillTitle(trimmedTitle)) {
                return null
            }

            // 1. Exact website domain match (O(1))
            val trimmedWeb = website.trim()
            if (trimmedWeb.isNotEmpty()) {
                val normalizedHost = LogoKitService.normalizeDomain(trimmedWeb)
                if (normalizedHost.isNotEmpty()) {
                    byHost[normalizedHost]?.let { return it }
                    val rootLabel = normalizedHost.substringBefore(".")
                    if (rootLabel.length >= 3) {
                        bySlug[rootLabel]?.let { return it }
                    }
                }
            }

            // 2. Exact title / cleaned title / alias match (O(1))
            if (trimmedTitle.isEmpty()) return null
            val cleaned = stripSubscriptionNoise(trimmedTitle)
            val cleanedLower = cleaned.lowercase()
            val candidates = linkedSetOf(
                trimmedTitle.lowercase(),
                cleanedLower,
                cleanedLower.replace(" ", "-"),
                cleanedLower.replace(" ", ""),
            ).filter { it.length >= 2 }

            for (candidate in candidates) {
                bySlug[candidate]?.let { return it }
                byTitle[candidate]?.let { return it }
                byAlias[candidate]?.let { return it }
            }

            // 3. First prominent word match (e.g., "Spotify Premium Family" -> "spotify")
            val firstWord = cleanedLower.substringBefore(" ")
            if (firstWord.length >= 4) {
                bySlug[firstWord]?.let { return it }
                byTitle[firstWord]?.let { return it }
            }

            return null
        }

        internal fun parseRemoteRegistryJson(jsonText: String): List<TheSVGBrand>? {
            return try {
                val root = jsonParser.parseToJsonElement(jsonText) as? JsonObject ?: return null
                val iconsEl = root["icons"] as? JsonArray ?: return null
                iconsEl.mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val slug = obj["slug"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (slug.isEmpty()) return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { slug }
                    val aliases = parseStringList(obj["aliases"])
                    val categories = parseStringList(obj["categories"])
                    val hex = obj["hex"]?.jsonPrimitive?.contentOrNull?.trim()?.removePrefix("#").orEmpty()
                    val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val rawVariants = parseVariants(obj["variants"])
                    val ordered = PREFERRED_VARIANT_ORDER.filter { rawVariants.contains(it) } +
                        rawVariants.filter { !PREFERRED_VARIANT_ORDER.contains(it) }
                    TheSVGBrand(
                        slug = slug,
                        title = title,
                        aliases = aliases,
                        categories = categories,
                        hex = hex,
                        url = url,
                        variants = ordered.ifEmpty { listOf("default") },
                    )
                }
            } catch (_: Exception) {
                null
            }
        }

        private fun parseStringList(element: JsonElement?): List<String> {
            val arr = element as? JsonArray ?: return emptyList()
            return arr.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
        }

        private fun parseVariants(element: JsonElement?): List<String> = when (element) {
            is JsonArray -> parseStringList(element)
            is JsonObject -> element.keys.map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }

        /** Pure diff helper comparing remote registry entries against current local availability. */
        fun computeUpdateDiff(
            remoteBrands: List<TheSVGBrand>,
            localBrandSlugs: Set<String>,
            hasLocalVariant: (slug: String, variant: String) -> Boolean,
        ): TheSVGUpdateCheckResult {
            var newBrandCount = 0
            var newVariantCount = 0
            val pending = ArrayList<TheSVGPendingBrandUpdate>()

            for (remote in remoteBrands) {
                val isBrandNew = !localBrandSlugs.contains(remote.slug)
                val missingVariants = remote.variants.filter { !hasLocalVariant(remote.slug, it) }
                if (missingVariants.isNotEmpty()) {
                    if (isBrandNew) newBrandCount++
                    newVariantCount += missingVariants.size
                    pending.add(TheSVGPendingBrandUpdate(brand = remote, missingVariants = missingVariants))
                }
            }

            return TheSVGUpdateCheckResult(
                remoteTotal = remoteBrands.size,
                currentTotal = localBrandSlugs.size,
                newBrandCount = newBrandCount,
                newVariantCount = newVariantCount,
                pendingUpdates = pending,
            )
        }

        private fun safeLogWarn(msg: String) {
            try {
                Log.w(TAG, msg)
            } catch (_: Throwable) {
            }
        }
    }
}

private fun Char.isHexDigit(): Boolean =
    this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
