package com.app.payables.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.pow

/**
 * Decodes a persisted color Long that may be either:
 * - a 32-bit ARGB color stored as an unsigned Long (e.g. 0xFFE7E0ECL),
 * - a sign-extended 32-bit ARGB Int converted to Long, or
 * - a legacy 64-bit Jetpack Compose Color.value.toLong().
 */
fun storedColorToComposeColor(stored: Long): Color {
    val unsigned = stored.toULong()
    val upper32 = unsigned shr 32
    return when (upper32) {
        0UL -> Color(stored.toInt())
        0xFFFFFFFFUL -> if ((stored and 0xFFFFFFC0L) != 0L) Color(stored.toInt()) else Color(unsigned)
        else -> Color(unsigned)
    }
}

/**
 * Converts a persisted color Long (either 32-bit ARGB or legacy Compose Color.value)
 * into a standard 32-bit Android ARGB Int.
 */
fun storedColorToArgb(stored: Long): Int = storedColorToComposeColor(stored).toArgb()

/**
 * Encodes a Compose Color as an unsigned 32-bit ARGB Long for consistent storage.
 */
fun composeColorToStoredArgb(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

// Helper function to determine if a color is bright or dark
fun isColorBright(color: Color): Boolean {
    // Calculate relative luminance using the standard formula
    // Convert to linear RGB first
    fun linearize(component: Float): Float {
        return if (component <= 0.04045f) {
            component / 12.92f
        } else {
            (((component + 0.055f) / 1.055f).toDouble().pow(2.4)).toFloat()
        }
    }

    val r = linearize(color.red)
    val g = linearize(color.green)
    val b = linearize(color.blue)

    // Calculate luminance
    val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b

    // Return true if luminance is greater than 0.5 (bright), false otherwise (dark)
    return luminance > 0.5f
}
