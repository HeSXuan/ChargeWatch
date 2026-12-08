package com.chargewatch.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chargewatch.app.core.model.ThemeMode

val ElectricGreen = Color(0xFF3DE08F)
val ElectricCyan = Color(0xFF4CC9F0)
val Amber = Color(0xFFFFC857)
val Danger = Color(0xFFFF6B6B)
val DeepNavy = Color(0xFF070D18)
val CardNavy = Color(0xFF101A2C)
val RaisedNavy = Color(0xFF17243A)

private val DarkColors = darkColorScheme(
    primary = ElectricGreen,
    onPrimary = Color(0xFF002114),
    primaryContainer = Color(0xFF0E3D2A),
    onPrimaryContainer = Color(0xFFA9F5CD),
    secondary = ElectricCyan,
    onSecondary = Color(0xFF00212E),
    secondaryContainer = Color(0xFF0D3241),
    onSecondaryContainer = Color(0xFFB9ECFF),
    tertiary = Amber,
    onTertiary = Color(0xFF2A1D00),
    background = DeepNavy,
    onBackground = Color(0xFFE9F1FF),
    surface = CardNavy,
    onSurface = Color(0xFFE9F1FF),
    surfaceVariant = RaisedNavy,
    onSurfaceVariant = Color(0xFF9DB0CC),
    surfaceTint = ElectricGreen,
    outline = Color(0xFF33445F),
    outlineVariant = Color(0xFF223149),
    error = Danger,
    onError = Color(0xFF2B0000),
    errorContainer = Color(0xFF4A1010),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B8F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB9F5D2),
    onPrimaryContainer = Color(0xFF00210F),
    secondary = Color(0xFF0A7EA4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC6EBFF),
    onSecondaryContainer = Color(0xFF001E2A),
    tertiary = Color(0xFF9A6A00),
    onTertiary = Color.White,
    background = Color(0xFFF3F7FD),
    onBackground = Color(0xFF0D1926),
    surface = Color.White,
    onSurface = Color(0xFF0D1926),
    surfaceVariant = Color(0xFFE7EEF8),
    onSurfaceVariant = Color(0xFF54627A),
    surfaceTint = Color(0xFF0B8F5C),
    outline = Color(0xFFB6C3D6),
    outlineVariant = Color(0xFFD7E1EF),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

val ChargeTypography = Typography(
    displayLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 60.sp,
        letterSpacing = (-1).sp,
    ),
    displayMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun ChargeWatchTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = ChargeTypography,
        content = content,
    )
}

/** 卡片圆角、间距等视觉常量。 */
object Dimens {
    val screenPadding = 16.dp
    val cardPadding = 18.dp
    val cardRadius = 22.dp
    val smallRadius = 12.dp
    val sectionGap = 14.dp
}
