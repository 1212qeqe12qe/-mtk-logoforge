package com.logoforge.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ember = Color(0xFFFF8A3D)
val EmberDeep = Color(0xFFFF4D2E)
val EmberSoft = Color(0xFFFFC46B)
val Mint = Color(0xFF6FE7C4)
val Ice = Color(0xFF8AB4FF)
val Ok = Color(0xFF57D9A3)
val Danger = Color(0xFFFF6B6B)

val Bg0 = Color(0xFF05060A)
val Bg1 = Color(0xFF0B0D13)
val Card0 = Color(0xFF141821)
val Card1 = Color(0xFF0E1118)
val Stroke = Color(0x1FFFFFFF)
val StrokeSoft = Color(0x12FFFFFF)

val TextHi = Color(0xFFF4F6FA)
val TextMid = Color(0xFFA3ACBB)
val TextLo = Color(0xFF6C7585)

val EmberBrush = Brush.linearGradient(listOf(EmberSoft, Ember, EmberDeep))
val HeroBrush = Brush.linearGradient(listOf(Color(0xFFFFE0B2), EmberSoft, Ember))
val CardBrush = Brush.verticalGradient(listOf(Color(0xFF171B25), Color(0xFF0F1219)))
val MintBrush = Brush.linearGradient(listOf(Color(0xFF9FF5DA), Mint))

private val AppColorScheme = darkColorScheme(
    primary = Ember,
    onPrimary = Color(0xFF241002),
    primaryContainer = Color(0xFF3A1D0A),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Mint,
    onSecondary = Color(0xFF05231B),
    secondaryContainer = Color(0xFF11382E),
    onSecondaryContainer = Color(0xFFC9F6E7),
    tertiary = Ice,
    onTertiary = Color(0xFF06182E),
    background = Bg0,
    onBackground = TextHi,
    surface = Bg1,
    onSurface = TextHi,
    surfaceVariant = Card0,
    onSurfaceVariant = TextMid,
    outline = Color(0xFF2C3241),
    outlineVariant = Color(0xFF1A1F29),
    error = Danger,
    onError = Color(0xFF2B0000)
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 18.sp,
    color = TextMid
)

@Composable
fun LogoForgeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
