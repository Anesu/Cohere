package com.cohere.flow.ui.theme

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

/**
 * Concept A — Dzimba Monolith (Great Zimbabwe Nocturnal Granite & Carved Soapstone Gold).
 */
object FlowColors {
    // Dressed Granite & Basalt Stone Surfaces
    val BgObsidian = Color(0xFF0E0D0B)          // Nocturnal basalt night sky
    val SurfaceCard = Color(0xFF1A1814)         // Dressed dry-stone granite block
    val SurfaceElevated = Color(0xFF23201A)     // Carved stone button / pill
    val SurfacePlinth = Color(0xFF2E2820)       // Burnished active stone surface
    val BorderSubtle = Color(0xFF3A3227)        // Mortarless granite seam
    val BorderGold = Color(0xFF7B6032)          // Aged soapstone gold rim

    // Carved Soapstone Gold & Highveld Ochre
    val SoapstoneGold = Color(0xFFDDA853)       // Signature Dzimba soapstone gold
    val SunlitOchre = Color(0xFFF0D194)         // Polished specular gold highlight
    val AgedBronze = Color(0xFF8C6226)          // Recessed carved bronze shadow

    // Earth & Mineral Signals
    val TerracottaPulse = Color(0xFFD45B38)     // Warm terracotta recording halo
    val TerracottaDeep = Color(0xFF5A2112)      // Deep earth container
    val MalachiteReady = Color(0xFF6D9B78)      // Highveld granite-moss active dot
    val MalachiteDeep = Color(0xFF1F3826)       // Deep moss badge fill
    val ZambeziMist = Color(0xFF7CA7B8)         // Whisper mode mist accent
    val MbiraViolet = Color(0xFFB38CD9)         // Command mode accent

    // Carved Ivory & Weathered Stone Ink
    val TextPrimary = Color(0xFFF3EDE2)         // Warm soapstone ivory
    val TextSecondary = Color(0xFFA69B8A)       // Weathered stone ink
    val TextMuted = Color(0xFF6F6659)           // Recessed stone caption

    // Aliases
    val EmeraldPrimary = SoapstoneGold
    val EmeraldDeep = AgedBronze
    val VioletCommand = MbiraViolet
    val SkyWhisper = ZambeziMist
    val AmberSpeed = SunlitOchre
    val RoseRecording = TerracottaPulse
}

object GoldenSpace {
    const val PHI = 1.618f
    val xs = 5.dp
    val sm = 8.dp
    val md = 13.dp
    val lg = 21.dp
    val xl = 34.dp
    val orbPrimary = 94.dp
    val orbSecondary = 52.dp
}

private val MonolithTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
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
        fontSize = 20.sp,
        lineHeight = 26.sp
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

private val MonolithColorScheme = darkColorScheme(
    primary = FlowColors.SoapstoneGold,
    onPrimary = Color(0xFF1D1405),
    primaryContainer = FlowColors.AgedBronze,
    onPrimaryContainer = FlowColors.TextPrimary,
    secondary = FlowColors.MalachiteReady,
    onSecondary = Color(0xFF0A1D10),
    secondaryContainer = FlowColors.MalachiteDeep,
    onSecondaryContainer = FlowColors.TextPrimary,
    tertiary = FlowColors.MbiraViolet,
    onTertiary = Color(0xFF1D102D),
    background = FlowColors.BgObsidian,
    onBackground = FlowColors.TextPrimary,
    surface = FlowColors.SurfaceCard,
    onSurface = FlowColors.TextPrimary,
    surfaceVariant = FlowColors.SurfaceElevated,
    onSurfaceVariant = FlowColors.TextSecondary,
    outline = FlowColors.BorderSubtle,
    error = FlowColors.TerracottaPulse,
    onError = Color(0xFF2B0B04)
)

@Composable
fun CohereFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MonolithColorScheme,
        typography = MonolithTypography,
        content = content
    )
}
