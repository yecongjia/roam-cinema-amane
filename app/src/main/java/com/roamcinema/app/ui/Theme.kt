package com.roamcinema.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 墨黑夜色、暖象牙纸色和一点珊瑚红：像一张电影资料馆的票根，而不是一个通用控制面板。
internal val Ink = Color(0xFF080807)
internal val InkSoft = Color(0xFF100F0C)
internal val Panel = Color(0xFF171511)
internal val PanelHigh = Color(0xFF211E18)
internal val Ivory = Color(0xFFF2EBDD)
internal val IvoryMuted = Color(0xFFB5AC9C)
internal val IvoryFaint = Color(0xFF80786B)
internal val Coral = Color(0xFFFF6440)
internal val CoralSoft = Color(0xFFFF8569)
internal val Gold = Color(0xFFD4AB72)
internal val Sage = Color(0xFFA7C8A3)
internal val Hairline = Color(0x24F2EBDD)
internal val HairlineStrong = Color(0x40F2EBDD)
internal val Danger = Color(0xFFFFA58A)

private val RoamScheme = darkColorScheme(
    primary = Coral,
    onPrimary = Color(0xFF1D0B06),
    primaryContainer = Color(0xFF4D1C11),
    onPrimaryContainer = Ivory,
    secondary = Gold,
    onSecondary = Ink,
    tertiary = Sage,
    onTertiary = Ink,
    background = Ink,
    onBackground = Ivory,
    surface = Panel,
    onSurface = Ivory,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = IvoryMuted,
    outline = HairlineStrong,
    outlineVariant = Hairline,
    error = Danger,
    onError = Ink,
    scrim = Ink,
).copy(
    surfaceContainerLowest = Ink,
    surfaceContainerLow = InkSoft,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelHigh,
    surfaceContainerHighest = Color(0xFF2A261F),
    surfaceDim = Ink,
    surfaceBright = PanelHigh,
    inverseSurface = Ivory,
    inverseOnSurface = Ink,
    errorContainer = Color(0xFF3A1B13),
    onErrorContainer = Danger,
)

private val RoamTypography = Typography(
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.3.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 26.sp, lineHeight = 34.sp),
)

internal object RoamType {
    private val serif = FontFamily.Serif
    private val sans = FontFamily.SansSerif

    val hero = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 52.sp, lineHeight = 60.sp, letterSpacing = (-0.8).sp, color = Ivory)
    val heroWide = hero.copy(fontSize = 68.sp, lineHeight = 78.sp, letterSpacing = (-1.2).sp)
    val screenTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 40.sp, lineHeight = 49.sp, letterSpacing = (-0.6).sp, color = Ivory)
    val errorTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 37.sp, lineHeight = 46.sp, letterSpacing = (-0.4).sp, color = Ivory)
    val sidebarTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 28.sp, lineHeight = 35.sp, letterSpacing = (-0.2).sp, color = Ivory)
    val overlayTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 35.sp, lineHeight = 43.sp, letterSpacing = (-0.25).sp, color = Ivory)
    val dialogTitle = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 25.sp, lineHeight = 32.sp, color = Ivory)
    val sectionLabel = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.4.sp, color = Ivory)
    val body = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 25.sp, color = Ivory)
    val bodyMuted = body.copy(color = IvoryMuted)
    val bodySmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 21.sp, color = IvoryMuted)
    val caption = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 17.sp, color = IvoryFaint)
    val eyebrow = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 15.sp, letterSpacing = 1.7.sp, color = IvoryFaint)
    val eyebrowAccent = eyebrow.copy(color = CoralSoft)
    val meta = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 18.sp, letterSpacing = 0.25.sp, color = IvoryMuted)
    val number = TextStyle(fontFamily = serif, fontWeight = FontWeight.Normal, fontSize = 24.sp, lineHeight = 30.sp, color = IvoryMuted)
    val button = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp)
    val pill = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp)
    val decoder = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 17.sp, color = Ivory)
    val field = TextStyle(fontFamily = sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val fieldLabel = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp)
    val tag = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, color = IvoryMuted)
}

@Composable
internal fun RoamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = RoamScheme, typography = RoamTypography, shapes = androidx.compose.material3.Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    ), content = content)
}
