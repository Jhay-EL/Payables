// Color.kt
// Defines brand colors and Material 3 color schemes used throughout the app.
// LightColors and DarkColors are the fallback (non-dynamic) schemes when dynamic colors
// are not available or disabled.
package com.app.payables.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Primary brand color used across key components (buttons, highlights). */
val brandPrimary = Color(0xFF3B82F6)
/** Secondary brand color used to complement the primary brand color. */
val brandSecondary = Color(0xFF10B981)
/** Tertiary brand color used for complementary accents and badges. */
val brandTertiary = Color(0xFF6366F1)

/** Default light color scheme for the app (when dynamic color is off or unsupported). */
val LightColors = lightColorScheme(
  primary = brandPrimary,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFDBEAFE),
  onPrimaryContainer = Color(0xFF0F295C),
  inversePrimary = Color(0xFF93C5FD),
  secondary = brandSecondary,
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFD1FAE5),
  onSecondaryContainer = Color(0xFF064E3B),
  tertiary = brandTertiary,
  onTertiary = Color.White,
  tertiaryContainer = Color(0xFFE0E7FF),
  onTertiaryContainer = Color(0xFF1E1B4B),
  background = Color(0xFFFCFCFC),
  onBackground = Color(0xFF1B1B1B),
  surface = Color(0xFFFCFCFC),
  onSurface = Color(0xFF1B1B1B),
  surfaceVariant = Color(0xFFE2E8F0),
  onSurfaceVariant = Color(0xFF475569),
  surfaceBright = Color(0xFFFFFFFF),
  surfaceDim = Color(0xFFE2E8F0),
  surfaceContainerLowest = Color(0xFFFFFFFF),
  surfaceContainerLow = Color(0xFFF8FAFC),
  surfaceContainer = Color(0xFFF1F5F9),
  surfaceContainerHigh = Color(0xFFE2E8F0),
  surfaceContainerHighest = Color(0xFFCBD5E1),
  outline = Color(0xFF94A3B8),
  outlineVariant = Color(0xFFCBD5E1),
  inverseSurface = Color(0xFF1E293B),
  inverseOnSurface = Color(0xFFF8FAFC),
  error = Color(0xFFDC2626),
  onError = Color.White,
  errorContainer = Color(0xFFFEE2E2),
  onErrorContainer = Color(0xFF7F1D1D),
)

/** Default dark color scheme for the app (when dynamic color is off or unsupported). */
val DarkColors = darkColorScheme(
  primary = Color(0xFF7CB3FF),
  onPrimary = Color(0xFF0A2540),
  primaryContainer = Color(0xFF1E3A8A),
  onPrimaryContainer = Color(0xFFDBEAFE),
  inversePrimary = brandPrimary,
  secondary = Color(0xFF34D399),
  onSecondary = Color(0xFF022C22),
  secondaryContainer = Color(0xFF065F46),
  onSecondaryContainer = Color(0xFFD1FAE5),
  tertiary = Color(0xFFA5B4FC),
  onTertiary = Color(0xFF1E1B4B),
  tertiaryContainer = Color(0xFF312E81),
  onTertiaryContainer = Color(0xFFE0E7FF),
  background = Color(0xFF111318),
  onBackground = Color(0xFFE2E8F0),
  surface = Color(0xFF111318),
  onSurface = Color(0xFFE2E8F0),
  surfaceVariant = Color(0xFF2B3544),
  onSurfaceVariant = Color(0xFFCBD5E1),
  surfaceBright = Color(0xFF334155),
  surfaceDim = Color(0xFF0B0E14),
  surfaceContainerLowest = Color(0xFF0B0E14),
  surfaceContainerLow = Color(0xFF161B22),
  surfaceContainer = Color(0xFF1E293B),
  surfaceContainerHigh = Color(0xFF283548),
  surfaceContainerHighest = Color(0xFF334155),
  outline = Color(0xFF64748B),
  outlineVariant = Color(0xFF334155),
  inverseSurface = Color(0xFFE2E8F0),
  inverseOnSurface = Color(0xFF1E293B),
  error = Color(0xFFF87171),
  onError = Color(0xFF450A0A),
  errorContainer = Color(0xFF7F1D1D),
  onErrorContainer = Color(0xFFFEE2E2),
)
