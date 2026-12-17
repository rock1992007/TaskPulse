package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
  SYSTEM("System"),
  DARK("Dark"),
  LIGHT("Light"),
}

@Immutable
data class TelemetryColors(
  val nominal: Color,
  val elevated: Color,
  val critical: Color,
  val cpuAccent: Color,
  val chartWell: Color,
  val hairline: Color,
)

val LocalTelemetryColors = staticCompositionLocalOf {
  TelemetryColors(
    nominal = EmeraldNominal,
    elevated = AmberElevated,
    critical = CoralCritical,
    cpuAccent = CyanTelemetry,
    chartWell = RecessedWellDark,
    hairline = HairlineDark,
  )
}

private val DarkColorScheme = darkColorScheme(
  primary = CyanTelemetry,
  onPrimary = ObsidianCanvas,
  primaryContainer = Color(0xFF0C2D42),
  onPrimaryContainer = CyanTelemetry,
  secondary = EmeraldNominal,
  onSecondary = ObsidianCanvas,
  secondaryContainer = Color(0xFF0B2E24),
  onSecondaryContainer = EmeraldNominal,
  tertiary = VioletAccent,
  onTertiary = ObsidianCanvas,
  background = ObsidianCanvas,
  onBackground = TextPrimaryDark,
  surface = SlateCardDark,
  onSurface = TextPrimaryDark,
  surfaceVariant = ElevatedDark,
  onSurfaceVariant = TextMutedDark,
  surfaceContainerLowest = ObsidianCanvas,
  surfaceContainerLow = RecessedWellDark,
  surfaceContainer = SlateCardDark,
  surfaceContainerHigh = ElevatedDark,
  outline = HairlineDark,
  outlineVariant = Color(0xFF283548),
  error = CoralCritical,
  onError = ObsidianCanvas,
  errorContainer = Color(0xFF3F1518),
  onErrorContainer = CoralCritical,
)

private val LightColorScheme = lightColorScheme(
  primary = CobaltTelemetry,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFE0F2FE),
  onPrimaryContainer = Color(0xFF075985),
  secondary = EmeraldDeep,
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFD1FAE5),
  onSecondaryContainer = Color(0xFF065F46),
  tertiary = Color(0xFF6D28D9),
  onTertiary = Color.White,
  background = SlateCanvasLight,
  onBackground = TextPrimaryLight,
  surface = WhiteCardLight,
  onSurface = TextPrimaryLight,
  surfaceVariant = RecessedWellLight,
  onSurfaceVariant = TextMutedLight,
  surfaceContainerLowest = WhiteCardLight,
  surfaceContainerLow = SlateCanvasLight,
  surfaceContainer = WhiteCardLight,
  surfaceContainerHigh = RecessedWellLight,
  outline = HairlineLight,
  outlineVariant = Color(0xFFE2E8F0),
  error = CoralDeep,
  onError = Color.White,
  errorContainer = Color(0xFFFEE2E2),
  onErrorContainer = Color(0xFF991B1B),
)

private val TaskPulseShapes = Shapes(
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(12.dp),
  large = RoundedCornerShape(16.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun TaskPulseTheme(
  themeMode: ThemeMode = ThemeMode.DARK,
  content: @Composable () -> Unit,
) {
  val isDark = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
  }

  val colorScheme = if (isDark) DarkColorScheme else LightColorScheme
  val telemetryColors = if (isDark) {
    TelemetryColors(
      nominal = EmeraldNominal,
      elevated = AmberElevated,
      critical = CoralCritical,
      cpuAccent = CyanTelemetry,
      chartWell = RecessedWellDark,
      hairline = HairlineDark,
    )
  } else {
    TelemetryColors(
      nominal = EmeraldDeep,
      elevated = AmberDeep,
      critical = CoralDeep,
      cpuAccent = CobaltTelemetry,
      chartWell = RecessedWellLight,
      hairline = HairlineLight,
    )
  }

  androidx.compose.runtime.CompositionLocalProvider(LocalTelemetryColors provides telemetryColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = TaskPulseShapes,
      content = content,
    )
  }
}
