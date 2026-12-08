package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class PsConsoleColors(
  val isDark: Boolean,
  val biosBgTop: Color,
  val biosBgBottom: Color,
  val biosGlowPrimary: Color,
  val biosGlowSecondary: Color,
  val biosGridLine: Color,
  val bevelHighlight: Color,
  val bevelShadow: Color,
  val slotPanel: Color,
  val slotPanelActive: Color,
  val psTriangle: Color,
  val psCircle: Color,
  val psCross: Color,
  val psSquare: Color,
  val memoryLed: Color,
)

private val DarkPsConsoleColors =
  PsConsoleColors(
    isDark = true,
    biosBgTop = PsBiosBg,
    biosBgBottom = PsBiosBgDeep,
    biosGlowPrimary = PsBiosCobaltGlow,
    biosGlowSecondary = PsBiosCobaltSecondary,
    biosGridLine = PsBiosGridLine,
    bevelHighlight = PsBiosBevelLight,
    bevelShadow = PsBiosBevelDark,
    slotPanel = PsBiosSurfaceHigh,
    slotPanelActive = PsBiosSurfaceHighest,
    psTriangle = PsTriangleGreen,
    psCircle = PsCircleRed,
    psCross = PsPrimaryBlue,
    psSquare = PsSquareLavender,
    memoryLed = PsGoldSecondary,
  )

private val LightPsConsoleColors =
  PsConsoleColors(
    isDark = false,
    biosBgTop = PsGrayBg,
    biosBgBottom = PsGrayBgDeep,
    biosGlowPrimary = PsGrayGlow,
    biosGlowSecondary = PsGrayGlowSecondary,
    biosGridLine = PsGrayGridLine,
    bevelHighlight = PsGrayBevelLight,
    bevelShadow = PsGrayBevelDark,
    slotPanel = PsGraySurfaceHigh,
    slotPanelActive = PsGraySurfaceHighest,
    psTriangle = PsTriangleGreenLight,
    psCircle = PsCircleRedLight,
    psCross = PsPrimaryBlueLight,
    psSquare = PsSquareLavenderLight,
    memoryLed = PsGoldSecondaryLight,
  )

val LocalPsConsoleColors = staticCompositionLocalOf { DarkPsConsoleColors }

object PsTheme {
  val console: PsConsoleColors
    @Composable
    @ReadOnlyComposable
    get() = LocalPsConsoleColors.current
}

private val PsMemoryDarkColorScheme =
  darkColorScheme(
    primary = PsPrimaryBlue,
    onPrimary = PsOnPrimaryBlue,
    primaryContainer = PsPrimaryContainerDark,
    onPrimaryContainer = PsOnPrimaryContainerDark,
    secondary = PsGoldSecondary,
    onSecondary = PsOnGoldSecondary,
    secondaryContainer = PsGoldContainerDark,
    onSecondaryContainer = PsOnGoldContainerDark,
    tertiary = PsTriangleGreen,
    onTertiary = PsOnTriangleGreen,
    tertiaryContainer = PsTriangleContainerDark,
    onTertiaryContainer = PsOnTriangleContainerDark,
    error = PsCircleRed,
    onError = PsOnCircleRed,
    errorContainer = PsCircleContainerDark,
    onErrorContainer = PsOnCircleContainerDark,
    background = PsBiosBg,
    onBackground = PsTextPrimaryDark,
    surface = PsBiosSurface,
    onSurface = PsTextPrimaryDark,
    surfaceVariant = PsBiosSurfaceHigh,
    onSurfaceVariant = PsTextSecondaryDark,
    surfaceContainerLowest = PsBiosBgDeep,
    surfaceContainerLow = PsBiosSurfaceLow,
    surfaceContainer = PsBiosSurfaceHigh,
    surfaceContainerHigh = PsBiosSurfaceHighest,
    surfaceContainerHighest = PsBiosSurfaceHighest,
    outline = PsBiosOutline,
    outlineVariant = PsBiosOutlineVariant,
  )

private val PsMemoryLightColorScheme =
  lightColorScheme(
    primary = PsPrimaryBlueLight,
    onPrimary = PsOnPrimaryBlueLight,
    primaryContainer = PsPrimaryContainerLight,
    onPrimaryContainer = PsOnPrimaryContainerLight,
    secondary = PsGoldSecondaryLight,
    onSecondary = PsOnGoldSecondaryLight,
    secondaryContainer = PsGoldContainerLight,
    onSecondaryContainer = PsOnGoldContainerLight,
    tertiary = PsTriangleGreenLight,
    onTertiary = PsOnTriangleGreenLight,
    tertiaryContainer = PsTriangleContainerLight,
    onTertiaryContainer = PsOnTriangleContainerLight,
    error = PsCircleRedLight,
    onError = PsOnCircleRedLight,
    errorContainer = PsCircleContainerLight,
    onErrorContainer = PsOnCircleContainerLight,
    background = PsGrayBg,
    onBackground = PsTextPrimaryLight,
    surface = PsGraySurface,
    onSurface = PsTextPrimaryLight,
    surfaceVariant = PsGraySurfaceHigh,
    onSurfaceVariant = PsTextSecondaryLight,
    surfaceContainerLowest = PsGraySurfaceHighest,
    surfaceContainerLow = PsGraySurfaceLow,
    surfaceContainer = PsGraySurface,
    surfaceContainerHigh = PsGraySurfaceHigh,
    surfaceContainerHighest = PsGraySurfaceHighest,
    outline = PsGrayOutline,
    outlineVariant = PsGrayOutlineVariant,
  )

// Crisp 90s PlayStation BIOS / Memory Card window geometry
val Open2LoaderShapes =
  Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
  )

@Composable
fun Open2LoaderTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) PsMemoryDarkColorScheme else PsMemoryLightColorScheme
  val consoleColors = if (darkTheme) DarkPsConsoleColors else LightPsConsoleColors

  CompositionLocalProvider(LocalPsConsoleColors provides consoleColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = AppTypography,
      shapes = Open2LoaderShapes,
      content = content,
    )
  }
}
