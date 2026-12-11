package com.cohere.flow.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    DARK("dark", "Dzimba"),
    LIGHT("light", "Mabwe");

    companion object {
        fun fromId(id: String): AppThemeMode = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

@Immutable
data class FlowPalette(
    val isDark: Boolean,
    val bgObsidian: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfacePlinth: Color,
    val borderSubtle: Color,
    val borderGold: Color,
    val soapstoneGold: Color,
    val sunlitOchre: Color,
    val agedBronze: Color,
    val terracottaPulse: Color,
    val terracottaDeep: Color,
    val malachiteReady: Color,
    val malachiteDeep: Color,
    val zambeziMist: Color,
    val mbiraViolet: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val onAccent: Color,
    val masonryBase: Color,
    val masonrySeam: Color,
    val masonryHighlight: Color,
    val masonryBlockLight: Color,
    val masonryBlockDark: Color
)

/**
 * Concept A — Dzimba Monolith (Great Zimbabwe Nocturnal Granite & Carved Soapstone Gold).
 */
val DarkDzimbaPalette = FlowPalette(
    isDark = true,
    bgObsidian = Color(0xFF0E0D0B),
    surfaceCard = Color(0xFF1A1814),
    surfaceElevated = Color(0xFF23201A),
    surfacePlinth = Color(0xFF2E2820),
    borderSubtle = Color(0xFF3A3227),
    borderGold = Color(0xFF7B6032),
    soapstoneGold = Color(0xFFDDA853),
    sunlitOchre = Color(0xFFF0D194),
    agedBronze = Color(0xFF8C6226),
    terracottaPulse = Color(0xFFD45B38),
    terracottaDeep = Color(0xFF5A2112),
    malachiteReady = Color(0xFF6D9B78),
    malachiteDeep = Color(0xFF1F3826),
    zambeziMist = Color(0xFF7CA7B8),
    mbiraViolet = Color(0xFFB38CD9),
    textPrimary = Color(0xFFF3EDE2),
    textSecondary = Color(0xFFA69B8A),
    textMuted = Color(0xFF6F6659),
    onAccent = Color(0xFF1D1405),
    masonryBase = Color(0xFF191713),
    masonrySeam = Color(0xFF0A0907),
    masonryHighlight = Color(0x09F3EDE2),
    masonryBlockLight = Color(0x08FFFFFF),
    masonryBlockDark = Color(0x0A000000)
)

/**
 * Concept B — Mabwe Daylight (Sunlit Great Zimbabwe Limestone Parchment & Burnished Ochre).
 */
val LightMabwePalette = FlowPalette(
    isDark = false,
    bgObsidian = Color(0xFFF5F0E6),
    surfaceCard = Color(0xFFEDE4D4),
    surfaceElevated = Color(0xFFE3D7C2),
    surfacePlinth = Color(0xFFD7C5A8),
    borderSubtle = Color(0xFFCFC0A8),
    borderGold = Color(0xFFA6731E),
    soapstoneGold = Color(0xFFA86F16),
    sunlitOchre = Color(0xFF86540C),
    agedBronze = Color(0xFF69420B),
    terracottaPulse = Color(0xFFC24624),
    terracottaDeep = Color(0xFFF6DDD3),
    malachiteReady = Color(0xFF2E6F44),
    malachiteDeep = Color(0xFFD5E9DB),
    zambeziMist = Color(0xFF296B84),
    mbiraViolet = Color(0xFF6C429A),
    textPrimary = Color(0xFF1E1A14),
    textSecondary = Color(0xFF584E42),
    textMuted = Color(0xFF827666),
    onAccent = Color(0xFFFAF6EE),
    masonryBase = Color(0xFFEFE6D6),
    masonrySeam = Color(0xFFCFC0A8),
    masonryHighlight = Color(0x88FFFFFF),
    masonryBlockLight = Color(0x38FFFFFF),
    masonryBlockDark = Color(0x0D4B3A24)
)

val LocalFlowPalette = staticCompositionLocalOf { DarkDzimbaPalette }

/**
 * Dynamic theme-aware Great Zimbabwe palette accessor.
 * Automatically resolves to Dzimba Monolith (Dark) or Mabwe Daylight (Light).
 */
object FlowColors {
    val isDark: Boolean @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.isDark
    val BgObsidian: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.bgObsidian
    val SurfaceCard: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.surfaceCard
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.surfaceElevated
    val SurfacePlinth: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.surfacePlinth
    val BorderSubtle: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.borderSubtle
    val BorderGold: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.borderGold

    val SoapstoneGold: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.soapstoneGold
    val SunlitOchre: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.sunlitOchre
    val AgedBronze: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.agedBronze

    val TerracottaPulse: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.terracottaPulse
    val TerracottaDeep: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.terracottaDeep
    val MalachiteReady: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.malachiteReady
    val MalachiteDeep: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.malachiteDeep
    val ZambeziMist: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.zambeziMist
    val MbiraViolet: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.mbiraViolet

    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.textMuted
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.onAccent

    val MasonryBase: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masonryBase
    val MasonrySeam: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masonrySeam
    val MasonryHighlight: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masonryHighlight
    val MasonryBlockLight: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masonryBlockLight
    val MasonryBlockDark: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masonryBlockDark
}

object GoldenSpace {
    const val PHI = 1.618f
    const val PHI_INV = 0.618f

    // Fibonacci spacing scale (3, 5, 8, 13, 21, 34, 55)
    val xxs = 3.dp
    val xs = 5.dp
    val sm = 8.dp
    val md = 13.dp
    val lg = 21.dp
    val xl = 34.dp
    val xxl = 55.dp

    // Harmonized corner radii following Fibonacci ratios
    val radiusSm = 8.dp
    val radiusMd = 13.dp
    val radiusLg = 21.dp
    val radiusPill = 34.dp

    // Primary-to-secondary orb ratio: 94 / 58 = 1.621 ≈ φ
    val orbPrimary = 94.dp
    val orbSecondary = 58.dp
}

private val MonolithTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        letterSpacing = 0.6.sp
    )
)

private fun buildColorScheme(p: FlowPalette) = if (p.isDark) {
    darkColorScheme(
        primary = p.soapstoneGold,
        onPrimary = p.onAccent,
        primaryContainer = p.agedBronze,
        onPrimaryContainer = p.textPrimary,
        secondary = p.malachiteReady,
        onSecondary = Color(0xFF0A1D10),
        secondaryContainer = p.malachiteDeep,
        onSecondaryContainer = p.textPrimary,
        tertiary = p.mbiraViolet,
        onTertiary = Color(0xFF1D102D),
        background = p.bgObsidian,
        onBackground = p.textPrimary,
        surface = p.surfaceCard,
        onSurface = p.textPrimary,
        surfaceVariant = p.surfaceElevated,
        onSurfaceVariant = p.textSecondary,
        outline = p.borderSubtle,
        error = p.terracottaPulse,
        onError = Color(0xFF2B0B04)
    )
} else {
    lightColorScheme(
        primary = p.soapstoneGold,
        onPrimary = p.onAccent,
        primaryContainer = p.surfacePlinth,
        onPrimaryContainer = p.textPrimary,
        secondary = p.malachiteReady,
        onSecondary = Color(0xFFF6FBF7),
        secondaryContainer = p.malachiteDeep,
        onSecondaryContainer = p.textPrimary,
        tertiary = p.mbiraViolet,
        onTertiary = Color(0xFFFAF6FF),
        background = p.bgObsidian,
        onBackground = p.textPrimary,
        surface = p.surfaceCard,
        onSurface = p.textPrimary,
        surfaceVariant = p.surfaceElevated,
        onSurfaceVariant = p.textSecondary,
        outline = p.borderSubtle,
        error = p.terracottaPulse,
        onError = Color(0xFFFFF8F6)
    )
}

@Composable
private fun animateThemeColor(target: Color): Color {
    val spec = androidx.compose.animation.core.tween<Color>(
        durationMillis = 280,
        easing = androidx.compose.animation.core.FastOutSlowInEasing
    )
    return androidx.compose.animation.animateColorAsState(
        targetValue = target,
        animationSpec = spec,
        label = "themeColor"
    ).value
}

@Composable
fun CohereFlowTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val target = if (useDark) DarkDzimbaPalette else LightMabwePalette
    val animatedPalette = FlowPalette(
        isDark = target.isDark,
        bgObsidian = animateThemeColor(target.bgObsidian),
        surfaceCard = animateThemeColor(target.surfaceCard),
        surfaceElevated = animateThemeColor(target.surfaceElevated),
        surfacePlinth = animateThemeColor(target.surfacePlinth),
        borderSubtle = animateThemeColor(target.borderSubtle),
        borderGold = animateThemeColor(target.borderGold),
        soapstoneGold = animateThemeColor(target.soapstoneGold),
        sunlitOchre = animateThemeColor(target.sunlitOchre),
        agedBronze = animateThemeColor(target.agedBronze),
        terracottaPulse = animateThemeColor(target.terracottaPulse),
        terracottaDeep = animateThemeColor(target.terracottaDeep),
        malachiteReady = animateThemeColor(target.malachiteReady),
        malachiteDeep = animateThemeColor(target.malachiteDeep),
        zambeziMist = animateThemeColor(target.zambeziMist),
        mbiraViolet = animateThemeColor(target.mbiraViolet),
        textPrimary = animateThemeColor(target.textPrimary),
        textSecondary = animateThemeColor(target.textSecondary),
        textMuted = animateThemeColor(target.textMuted),
        onAccent = animateThemeColor(target.onAccent),
        masonryBase = animateThemeColor(target.masonryBase),
        masonrySeam = animateThemeColor(target.masonrySeam),
        masonryHighlight = animateThemeColor(target.masonryHighlight),
        masonryBlockLight = animateThemeColor(target.masonryBlockLight),
        masonryBlockDark = animateThemeColor(target.masonryBlockDark)
    )
    CompositionLocalProvider(LocalFlowPalette provides animatedPalette) {
        MaterialTheme(
            colorScheme = buildColorScheme(animatedPalette),
            typography = MonolithTypography,
            content = content
        )
    }
}
