package com.app.payables

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.app.payables.util.composeColorToStoredArgb
import com.app.payables.util.storedColorToArgb
import com.app.payables.util.storedColorToComposeColor
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorUtilsTest {

    @Test
    fun storedColorToArgb_handlesUnsigned32BitArgb() {
        val defaultBg = 0xFFE7E0ECL
        val defaultText = 0xFF1D1B20L

        assertEquals(0xFFE7E0EC.toInt(), storedColorToArgb(defaultBg))
        assertEquals(0xFF1D1B20.toInt(), storedColorToArgb(defaultText))
    }

    @Test
    fun storedColorToArgb_handlesLegacyCompose64BitColorValue() {
        val composeWhite = Color.White
        val composeTeal = Color(0xFF00BFA5)

        assertEquals(composeWhite.toArgb(), storedColorToArgb(composeWhite.value.toLong()))
        assertEquals(composeTeal.toArgb(), storedColorToArgb(composeTeal.value.toLong()))
    }

    @Test
    fun storedColorToArgb_handlesSignExtendedNegativeIntLong() {
        val signExtended = 0xFF2196F3.toInt().toLong()
        assertEquals(0xFF2196F3.toInt(), storedColorToArgb(signExtended))
    }

    @Test
    fun composeColorToStoredArgb_roundTripsThroughComposeAndArgb() {
        val original = Color(0xFF6750A4)
        val stored = composeColorToStoredArgb(original)

        assertEquals(original, storedColorToComposeColor(stored))
        assertEquals(original.toArgb(), storedColorToArgb(stored))
    }
}
