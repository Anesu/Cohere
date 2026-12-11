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
 * Great Zimbabwe (Dzimba dzaMabwe — "Houses of Stone") Shona Design Palette.
 *
 * Rooted in the monumental dry-stone granite walls, carved soapstone Zimbabwe Bird (Hungwe),
 * sunlit Highveld ochre, Msasa red earth terracotta, and Zambezi granite-moss malachite.
 */
object FlowColors {
    // Dressed Granite & Basalt Stone Surfaces (Warm, tactile, AMOLED-friendly)
    val BgObsidian = Color(0xFF0E0D0B)          // Deep Great Enclosure night granite
    val SurfaceCard = Color(0xFF191713)         // Warm dressed granite block
    val SurfaceElevated = Color(0xFF24201A)     // Carved stone plinth / active pill
    val SurfacePlinth = Color(0xFF2F2921)       // Subtle raised terrace
    val BorderSubtle = Color(0xFF3A3328)        // Mortarless stone seam
    val BorderGold = Color(0xFF6B532B)          // Aged gold chevron hairline

    // Shona Soapstone Gold & Highveld Ochre (Primary luminous accents)
    val SoapstoneGold = Color(0xFFD9A756)       // Hungwe soapstone gold
    val SunlitOchre = Color(0xFFEDC984)         // Warm Highveld sunlight highlight
    val AgedBronze = Color(0xFF8C6226)          // Deep burnished ochre container

    // Earth & Mineral Accents
    val TerracottaPulse = Color(0xFFD15B38)     // Msasa red-earth recording pulse
    val TerracottaDeep = Color(0xFF5C2112)      // Deep earth container
    val MalachiteReady = Color(0xFF6BA37A)      // Granite-hill moss / active state
    val MalachiteDeep = Color(0xFF1F3B28)       // Deep moss container
    val ZambeziMist = Color(0xFF7CA7B8)         // Soft mist blue for Whisper Mode
    val MbiraViolet = Color(0xFFB38CD9)         // Sacred twilight tone for Command Mode

    // Carved Ivory & Weathered Stone Typography
    val TextPrimary = Color(0xFFF3EDE2)         // Warm soapstone ivory
    val TextSecondary = Color(0xFFA89F8F)       // Weathered granite ink
    val TextMuted = Color(0xFF6E665A)           // Recessed stone label

    // Compatibility aliases mapped cleanly to Great Zimbabwe tokens
    val EmeraldPrimary = SoapstoneGold
    val EmeraldDeep = AgedBronze
    val VioletCommand = MbiraViolet
    val SkyWhisper = ZambeziMist
    val AmberSpeed = SunlitOchre
    val RoseRecording = TerracottaPulse
}

/**
 * Mathematical Golden Ratio (phi = 1.618) & Fibonacci spatial scale.
 */
object GoldenSpace {
    const val PHI = 1.618f
    const val PHI_INV = 0.618f
    const val PHI_COMPLEMENT = 0.382f

    val xs = 5.dp
    val sm = 8.dp
    val md = 13.dp
    val lg = 21.dp
    val xl = 34.dp
    val xxl = 55.dp
    val orbPrimary = 89.dp
    val orbSecondary = 55.dp
}

private val DzimbaTypography = Typography(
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
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 21.sp,
        lineHeight = 27.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 19.sp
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
        fontSize = 11.sp,
        letterSpacing = 0.5.sp
    )
)

private val DzimbaDarkColorScheme = darkColorScheme(
    primary = FlowColors.SoapstoneGold,
    onPrimary = Color(0xFF1F1606),
    primaryContainer = FlowColors.AgedBronze,
    onPrimaryContainer = FlowColors.TextPrimary,
    secondary = FlowColors.MalachiteReady,
    onSecondary = Color(0xFF0B1F11),
    secondaryContainer = FlowColors.MalachiteDeep,
    onSecondaryContainer = FlowColors.TextPrimary,
    tertiary = FlowColors.MbiraViolet,
    onTertiary = Color(0xFF1E112E),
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
        colorScheme = DzimbaDarkColorScheme,
        typography = DzimbaTypography,
        content = content
    )
}
