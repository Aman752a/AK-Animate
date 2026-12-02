package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StudioDarkColorScheme =
  darkColorScheme(
    primary = StudioCyan,
    onPrimary = Color(0xFF002430),
    primaryContainer = StudioCyanContainerDark,
    onPrimaryContainer = Color(0xFFB5ECFF),
    secondary = StudioCoral,
    onSecondary = Color(0xFF2F0D05),
    secondaryContainer = StudioCoralContainerDark,
    onSecondaryContainer = Color(0xFFFFDAD2),
    tertiary = StudioViolet,
    onTertiary = Color.White,
    tertiaryContainer = StudioVioletContainerDark,
    onTertiaryContainer = Color(0xFFEBDDFF),
    background = ObsidianBg,
    onBackground = Color(0xFFE6EDF7),
    surface = ObsidianSurface,
    onSurface = Color(0xFFE6EDF7),
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = Color(0xFF9FB0C7),
    surfaceContainerLowest = Color(0xFF090B10),
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = Color(0xFFFF5A6E),
  )

private val StudioLightColorScheme =
  lightColorScheme(
    primary = StudioCyanDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F4FF),
    onPrimaryContainer = Color(0xFF003244),
    secondary = StudioCoral,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2DA),
    onSecondaryContainer = Color(0xFF4A1609),
    tertiary = StudioViolet,
    onTertiary = Color.White,
    background = StudioLightBg,
    onBackground = Color(0xFF0F172A),
    surface = StudioLightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = StudioLightSurfaceHigh,
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFDCE3EE),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = StudioLightSurface,
    surfaceContainerHigh = StudioLightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFDBE3EF),
    outline = Color(0xFF94A3B8),
    outlineVariant = StudioLightOutline,
  )

@Composable
fun AKAnimateStudioTheme(
  darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content,
  )
}
