package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = SentinelTealDeep,
    onPrimary = Color.White,
    primaryContainer = SentinelMintSoft,
    onPrimaryContainer = SentinelTealDeep,
    secondary = SentinelEmerald,
    onSecondary = Color.White,
    secondaryContainer = SentinelMintLight,
    onSecondaryContainer = SentinelTealPrimary,
    tertiary = SentinelAmber,
    onTertiary = Color.White,
    tertiaryContainer = SentinelAmberSoft,
    onTertiaryContainer = Color(0xFF5F3500),
    background = SentinelSandBg,
    onBackground = SentinelTextDark,
    surface = SentinelCardWhite,
    onSurface = SentinelTextDark,
    surfaceVariant = SentinelMintLight,
    onSurfaceVariant = SentinelTextMuted,
    outline = SentinelBorder,
    outlineVariant = Color(0xFFE7EEEC),
    error = SentinelCoral,
    onError = Color.White,
    errorContainer = SentinelCoralSoft,
    onErrorContainer = Color(0xFF691919)
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkSentinelPrimary,
    onPrimary = Color(0xFF042621),
    primaryContainer = DarkSentinelPrimaryContainer,
    onPrimaryContainer = DarkSentinelText,
    secondary = SentinelEmerald,
    onSecondary = Color(0xFF05221D),
    secondaryContainer = DarkSentinelSurfaceHigh,
    onSecondaryContainer = DarkSentinelPrimary,
    tertiary = DarkSentinelAmber,
    onTertiary = Color(0xFF3E2200),
    tertiaryContainer = Color(0xFF473010),
    onTertiaryContainer = Color(0xFFFFDFB0),
    background = DarkSentinelBg,
    onBackground = DarkSentinelText,
    surface = DarkSentinelSurface,
    onSurface = DarkSentinelText,
    surfaceVariant = DarkSentinelSurfaceHigh,
    onSurfaceVariant = DarkSentinelMuted,
    outline = DarkSentinelBorder,
    outlineVariant = Color(0xFF1D3335),
    error = DarkSentinelCoral,
    onError = Color(0xFF4A0C0C),
    errorContainer = Color(0xFF4E1B1B),
    onErrorContainer = Color(0xFFFFCFCB)
)

private val JagaAnakShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JagaAnakTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = JagaAnakTypography,
        shapes = JagaAnakShapes,
        content = content
    )
}
