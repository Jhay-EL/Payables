package com.app.payables.util

import android.content.Context
import androidx.core.net.toUri
import com.app.payables.PayablesApplication
import com.app.payables.data.ImportedIconsStore
import com.app.payables.data.TheSVGBrand
import com.app.payables.data.TheSVGCatalogService
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * User-selectable default brand logo source in Settings.
 * - [THE_SVG]: Preinstalled offline theSVG catalog (primary default, zero API key required)
 * - [BRANDFETCH]: Brandfetch Brand API (cloud lookup, requires configured or built-in API key)
 */
enum class BrandLogoProvider(val storageKey: String) {
    THE_SVG("theSVG"),
    BRANDFETCH("brandfetch");

    companion object {
        fun fromStoredValue(raw: String?): BrandLogoProvider =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: THE_SVG
    }
}

data class ResolvedBrandLogo(
    val filePath: String,
    val fileUri: String,
    val brandColorHexes: List<String>,
    val primaryColorHex: String?,
    val matchedBrandName: String,
    val domainHost: String?,
    val provider: BrandLogoProvider,
)

/**
 * Unified brand logo resolver respecting the user's configured primary provider in Settings
 * with automatic fallback to the secondary source when available.
 */
object BrandLogoResolver {

    suspend fun resolve(
        context: Context,
        query: String,
        website: String = "",
        preferredProvider: BrandLogoProvider? = null,
    ): ResolvedBrandLogo? {
        val trimmedQuery = query.trim()
        val trimmedWebsite = website.trim()
        if (trimmedQuery.length < 2 && trimmedWebsite.isEmpty()) return null
        if (trimmedQuery.isNotEmpty() && TheSVGCatalogService.isGenericPersonalBillTitle(trimmedQuery)) {
            return null
        }

        val app = context.applicationContext as? PayablesApplication
        val settings = app?.settingsManager ?: SettingsManager(context)
        val catalog = app?.theSvgCatalogService ?: TheSVGCatalogService(context, settings)
        val provider = preferredProvider ?: settings.getBrandLogoProvider()
        val brandfetchAvailable = LogoKitService.isBrandfetchConfigured(context)

        return resolveWithProviders(
            preferredProvider = provider,
            isBrandfetchAvailable = brandfetchAvailable,
            resolveTheSvg = {
                val brand = catalog.findBestMatch(title = trimmedQuery, website = trimmedWebsite)
                    ?: return@resolveWithProviders null
                materializeTheSvgBrand(context = context, catalog = catalog, brand = brand)
            },
            resolveBrandfetch = {
                val lookupQuery = trimmedWebsite.ifEmpty {
                    TheSVGCatalogService.stripSubscriptionNoise(trimmedQuery)
                }
                fetchFromBrandfetch(
                    context = context,
                    query = lookupQuery,
                    fallbackBrandName = TheSVGCatalogService.stripSubscriptionNoise(trimmedQuery)
                        .ifEmpty { trimmedQuery },
                )
            },
        )
    }

    internal suspend fun resolveWithProviders(
        preferredProvider: BrandLogoProvider,
        isBrandfetchAvailable: Boolean,
        resolveTheSvg: suspend () -> ResolvedBrandLogo?,
        resolveBrandfetch: suspend () -> ResolvedBrandLogo?,
    ): ResolvedBrandLogo? {
        return when (preferredProvider) {
            BrandLogoProvider.THE_SVG -> {
                resolveTheSvg()
                    ?: if (isBrandfetchAvailable) resolveBrandfetch() else null
            }
            BrandLogoProvider.BRANDFETCH -> {
                val cloud = if (isBrandfetchAvailable) resolveBrandfetch() else null
                cloud ?: resolveTheSvg()
            }
        }
    }

    internal suspend fun materializeTheSvgBrand(
        context: Context,
        catalog: TheSVGCatalogService,
        brand: TheSVGBrand,
        variant: String = brand.primaryVariant,
    ): ResolvedBrandLogo? {
        val svgString = catalog.loadSVGString(slug = brand.slug, variant = variant) ?: return null
        val monoColor = if (variant.equals("mono", ignoreCase = true)) {
            brand.normalizedHexColor ?: "#111111"
        } else {
            null
        }
        val savedPath = SvgBrandRasterizer.rasterizeAndSaveLogo(
            context = context,
            svgString = svgString,
            brandTitle = brand.title,
            brandColorHexes = brand.brandColorHexes,
            monoColorHex = monoColor,
            pixelSize = 512,
        ) ?: return null

        val primaryHex = brand.normalizedHexColor
        return ResolvedBrandLogo(
            filePath = savedPath,
            fileUri = File(savedPath).toUri().toString(),
            brandColorHexes = brand.brandColorHexes,
            primaryColorHex = primaryHex,
            matchedBrandName = brand.title,
            domainHost = brand.domainHost,
            provider = BrandLogoProvider.THE_SVG,
        )
    }

    internal suspend fun fetchFromBrandfetch(
        context: Context,
        query: String,
        fallbackBrandName: String,
    ): ResolvedBrandLogo? {
        if (query.isBlank()) return null
        return try {
            when (val outcome = LogoKitService.searchBrandsResult(context, query)) {
                is BrandSearchOutcome.Success -> {
                    val brand = outcome.results.firstOrNull() ?: return null
                    val bestLogoUrl = LogoKitService.pickBestLogoUrl(brand.logos) ?: return null
                    val brandName = brand.name.ifBlank { fallbackBrandName }
                    val savedPath = LogoKitService.downloadAndCacheLogo(context, bestLogoUrl, brandName)
                        ?: return null
                    val colorHexes = LogoKitService.normalizeBrandColorHexes(brand.colors)
                    val primaryHex = LogoKitService.pickPreferredBrandColorHex(brand.colors)
                        ?: colorHexes.firstOrNull()
                    val fileUri = File(savedPath).toUri().toString()
                    ImportedIconsStore.addIcon(
                        context = context,
                        uriString = fileUri,
                        brandColorHexes = colorHexes,
                    )
                    ResolvedBrandLogo(
                        filePath = savedPath,
                        fileUri = fileUri,
                        brandColorHexes = colorHexes,
                        primaryColorHex = primaryHex,
                        matchedBrandName = brandName,
                        domainHost = brand.domain.takeIf { it.isNotBlank() },
                        provider = BrandLogoProvider.BRANDFETCH,
                    )
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
