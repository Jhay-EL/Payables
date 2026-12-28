package com.app.payables.util

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandLogoResolverTest {

    private fun fakeResult(provider: BrandLogoProvider, name: String) = ResolvedBrandLogo(
        filePath = "/tmp/$name.png",
        fileUri = "file:///tmp/$name.png",
        brandColorHexes = listOf("#1DB954"),
        primaryColorHex = "#1DB954",
        matchedBrandName = name,
        domainHost = "$name.com",
        provider = provider,
    )

    @Test
    fun `fromStoredValue defaults to THE_SVG for unknown or blank values`() {
        assertEquals(BrandLogoProvider.THE_SVG, BrandLogoProvider.fromStoredValue(null))
        assertEquals(BrandLogoProvider.THE_SVG, BrandLogoProvider.fromStoredValue(""))
        assertEquals(BrandLogoProvider.THE_SVG, BrandLogoProvider.fromStoredValue("unknown"))
        assertEquals(BrandLogoProvider.THE_SVG, BrandLogoProvider.fromStoredValue("theSVG"))
        assertEquals(BrandLogoProvider.BRANDFETCH, BrandLogoProvider.fromStoredValue("brandfetch"))
    }

    @Test
    fun `THE_SVG primary returns local logo without calling Brandfetch`() = runBlocking {
        var brandfetchCalled = false
        val result = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.THE_SVG,
            isBrandfetchAvailable = true,
            resolveTheSvg = { fakeResult(BrandLogoProvider.THE_SVG, "Spotify") },
            resolveBrandfetch = {
                brandfetchCalled = true
                fakeResult(BrandLogoProvider.BRANDFETCH, "Spotify")
            },
        )

        assertEquals(BrandLogoProvider.THE_SVG, result?.provider)
        assertFalse("Brandfetch should not be called when offline catalog matches", brandfetchCalled)
    }

    @Test
    fun `THE_SVG primary falls back to Brandfetch when local misses and API is available`() = runBlocking {
        var brandfetchCalled = false
        val result = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.THE_SVG,
            isBrandfetchAvailable = true,
            resolveTheSvg = { null },
            resolveBrandfetch = {
                brandfetchCalled = true
                fakeResult(BrandLogoProvider.BRANDFETCH, "RegionalBrand")
            },
        )

        assertTrue(brandfetchCalled)
        assertEquals(BrandLogoProvider.BRANDFETCH, result?.provider)
    }

    @Test
    fun `THE_SVG primary skips Brandfetch when local misses and API is unavailable`() = runBlocking {
        var brandfetchCalled = false
        val result = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.THE_SVG,
            isBrandfetchAvailable = false,
            resolveTheSvg = { null },
            resolveBrandfetch = {
                brandfetchCalled = true
                fakeResult(BrandLogoProvider.BRANDFETCH, "RegionalBrand")
            },
        )

        assertNull(result)
        assertFalse(brandfetchCalled)
    }

    @Test
    fun `BRANDFETCH primary uses Brandfetch when available and falls back to THE_SVG on miss or missing key`() = runBlocking {
        // Case 1: Brandfetch succeeds
        var theSvgCalled = false
        val cloudHit = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.BRANDFETCH,
            isBrandfetchAvailable = true,
            resolveTheSvg = {
                theSvgCalled = true
                fakeResult(BrandLogoProvider.THE_SVG, "Netflix")
            },
            resolveBrandfetch = { fakeResult(BrandLogoProvider.BRANDFETCH, "Netflix") },
        )
        assertEquals(BrandLogoProvider.BRANDFETCH, cloudHit?.provider)
        assertFalse(theSvgCalled)

        // Case 2: Brandfetch misses -> falls back to local theSVG
        val cloudMissFallback = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.BRANDFETCH,
            isBrandfetchAvailable = true,
            resolveTheSvg = { fakeResult(BrandLogoProvider.THE_SVG, "Netflix") },
            resolveBrandfetch = { null },
        )
        assertEquals(BrandLogoProvider.THE_SVG, cloudMissFallback?.provider)

        // Case 3: No Brandfetch key configured -> falls back directly to local theSVG without calling Brandfetch
        var brandfetchCalledWithoutKey = false
        val noKeyFallback = BrandLogoResolver.resolveWithProviders(
            preferredProvider = BrandLogoProvider.BRANDFETCH,
            isBrandfetchAvailable = false,
            resolveTheSvg = { fakeResult(BrandLogoProvider.THE_SVG, "Netflix") },
            resolveBrandfetch = {
                brandfetchCalledWithoutKey = true
                null
            },
        )
        assertEquals(BrandLogoProvider.THE_SVG, noKeyFallback?.provider)
        assertFalse(brandfetchCalledWithoutKey)
    }
}
