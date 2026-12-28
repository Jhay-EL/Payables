package com.app.payables.util

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandCardColorOptimizerTest {

    private fun solidTransparentLogoProfile(colorArgb: Int): IconColorProfile {
        // Simulate 50% transparent background + 50% solid colored icon pixels
        val pixels = IntArray(100) { idx ->
            if (idx < 50) 0x00000000 else colorArgb
        }
        return BrandCardColorOptimizer.analyzeArgbPixels(pixels)!!
    }

    @Test
    fun `Netflix red icon on Netflix red brand hex is optimized to high-contrast deep crimson surface`() {
        val netflixRed = Color(0xFFE50914)
        val iconProfile = solidTransparentLogoProfile(0xFFE50914.toInt())

        val result = BrandCardColorOptimizer.optimizePalette(
            rawBrandColors = listOf(netflixRed),
            iconProfile = iconProfile,
        )

        assertNotEquals(
            "Should not place red icon directly on identical red card",
            netflixRed,
            result.recommendedColor,
        )
        val contrast = BrandCardColorOptimizer.wcagContrastRatio(result.recommendedColor, netflixRed)
        assertTrue("Expected strong contrast >= 3.0, got $contrast", contrast >= 3.0f)
        // Official Netflix red remains available in the swatch palette
        assertTrue(result.paletteColors.contains(netflixRed))
        assertTrue(result.paletteColors.size in 3..5)
    }

    @Test
    fun `Spotify green icon avoids green-on-green clash and keeps high contrast`() {
        val spotifyGreen = Color(0xFF1DB954)
        val iconProfile = solidTransparentLogoProfile(0xFF1DB954.toInt())

        val result = BrandCardColorOptimizer.optimizePalette(
            rawBrandColors = listOf(spotifyGreen),
            iconProfile = iconProfile,
        )

        assertNotEquals(spotifyGreen, result.recommendedColor)
        val contrast = BrandCardColorOptimizer.wcagContrastRatio(result.recommendedColor, spotifyGreen)
        assertTrue("Expected strong contrast >= 4.0 for Spotify, got $contrast", contrast >= 4.0f)
    }

    @Test
    fun `Black icon like Apple or OpenAI picks a crisp light pearl card background`() {
        val black = Color(0xFF000000)
        val iconProfile = solidTransparentLogoProfile(0xFF000000.toInt())

        val result = BrandCardColorOptimizer.optimizePalette(
            rawBrandColors = listOf(black),
            iconProfile = iconProfile,
        )

        assertTrue(
            "Dark/black icon should get a light card background",
            BrandCardColorOptimizer.relativeLuminance(result.recommendedColor) > 0.7f,
        )
        val contrast = BrandCardColorOptimizer.wcagContrastRatio(result.recommendedColor, black)
        assertTrue("Expected high contrast >= 10.0 for black icon, got $contrast", contrast >= 10.0f)
    }

    @Test
    fun `Dark navy icon like Disney+ avoids dark-on-dark and picks a light brand-tinted surface`() {
        val disneyBlue = Color(0xFF113CCF)
        val iconProfile = solidTransparentLogoProfile(0xFF113CCF.toInt())

        val result = BrandCardColorOptimizer.optimizePalette(
            rawBrandColors = listOf(disneyBlue),
            iconProfile = iconProfile,
        )

        val contrast = BrandCardColorOptimizer.wcagContrastRatio(result.recommendedColor, disneyBlue)
        assertTrue("Expected strong contrast >= 4.0 for dark blue icon, got $contrast", contrast >= 4.0f)
    }

    @Test
    fun `White icon can sit directly on saturated vibrant brand color`() {
        val netflixRed = Color(0xFFE50914)
        val whiteIcon = solidTransparentLogoProfile(0xFFFFFFFF.toInt())

        val result = BrandCardColorOptimizer.optimizePalette(
            rawBrandColors = listOf(netflixRed),
            iconProfile = whiteIcon,
        )

        assertEquals(netflixRed, result.recommendedColor)
    }

    @Test
    fun `Contrast backing guard activates only when card background clashes with icon`() {
        val netflixRed = Color(0xFFE50914)
        val iconProfile = solidTransparentLogoProfile(0xFFE50914.toInt())

        // Red icon on red card -> needs dark contrast backing
        val clashBacking = BrandCardColorOptimizer.resolveContrastBackingColor(netflixRed, iconProfile)
        assertNotNull(clashBacking)

        // Red icon on optimized deep crimson-obsidian card -> no box needed!
        val optimized = BrandCardColorOptimizer.optimizePalette(listOf(netflixRed), iconProfile)
        val cleanBacking = BrandCardColorOptimizer.resolveContrastBackingColor(optimized.recommendedColor, iconProfile)
        assertNull(cleanBacking)
    }

    private fun assertEquals(expected: Color, actual: Color) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
