package com.cohere.flow.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object FlowColors {
    val BgObsidian = Color(0xFF080C12)
    val SurfaceCard = Color(0xFF111824)
    val SurfaceElevated = Color(0xFF192334)
    val BorderSubtle = Color(0xFF263348)
    val EmeraldPrimary = Color(0xFF34D399)
    val EmeraldDeep = Color(0xFF065F46)
    val VioletCommand = Color(0xFFA78BFA)
    val SkyWhisper = Color(0xFF38BDF8)
    val AmberSpeed = Color(0xFFF59E0B)
    val RoseRecording = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val CohereDarkColorScheme = darkColorScheme(
    primary = FlowColors.EmeraldPrimary,
    onPrimary = Color(0xFF03231C),
    primaryContainer = FlowColors.EmeraldDeep,
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = FlowColors.VioletCommand,
    onSecondary = Color(0xFF1E1038),
    tertiary = FlowColors.SkyWhisper,
    onTertiary = Color(0xFF082F49),
    background = FlowColors.BgObsidian,
    onBackground = FlowColors.TextPrimary,
    surface = FlowColors.SurfaceCard,
    onSurface = FlowColors.TextPrimary,
    surfaceVariant = FlowColors.SurfaceElevated,
    onSurfaceVariant = FlowColors.TextSecondary,
    outline = FlowColors.BorderSubtle,
    error = FlowColors.RoseRecording,
    onError = Color(0xFF3B0712)
)

@Composable
fun CohereFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CohereDarkColorScheme,
        content = content
    )
}
