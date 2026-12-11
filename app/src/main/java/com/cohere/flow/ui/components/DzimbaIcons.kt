package com.cohere.flow.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom Great Zimbabwe / Dzimba Monolith vector icon suite.
 *
 * Every glyph shares a unified 24dp architectural stroke & faceted stone geometry
 * (chevron plinths, Conical Tower rings, Hungwe diamond facets, and Mbira bars),
 * cached lazily as singletons for zero per-frame allocation.
 */
object DzimbaIcons {

    /** Studio: Sculpted stone-pillar microphone standing on a chevron plinth. */
    val Studio: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaStudio",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2.5f)
                lineTo(14.8f, 4.2f)
                verticalLineTo(11f)
                lineTo(12f, 12.8f)
                lineTo(9.2f, 11f)
                verticalLineTo(4.2f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6.5f, 10.2f)
                verticalLineTo(11.3f)
                curveTo(6.5f, 14.4f, 8.9f, 16.6f, 12f, 16.6f)
                curveTo(15.1f, 16.6f, 17.5f, 14.4f, 17.5f, 11.3f)
                verticalLineTo(10.2f)
                moveTo(12f, 16.6f)
                verticalLineTo(19.6f)
                moveTo(7.2f, 21.3f)
                lineTo(9.6f, 19.6f)
                lineTo(12f, 21.3f)
                lineTo(14.4f, 19.6f)
                lineTo(16.8f, 21.3f)
            }
        }.build()
    }

    /** Models: Stacked carved stone monolith pillars (450M & 2B neural blocks). */
    val Models: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaModels",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Upper stone crown pyramid/trapezoid
                moveTo(12f, 3f)
                lineTo(20f, 7.2f)
                lineTo(12f, 11.4f)
                lineTo(4f, 7.2f)
                close()
                // Middle chevron masonry tier
                moveTo(4f, 12f)
                lineTo(12f, 16.2f)
                lineTo(20f, 12f)
                // Lower masonry tier
                moveTo(4f, 16.8f)
                lineTo(12f, 21f)
                lineTo(20f, 16.8f)
            }
        }.build()
    }

    /** Tools: 4-point Hungwe diamond star & companion spark. */
    val Tools: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaTools",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.2f, 2.5f)
                lineTo(13.5f, 9.2f)
                lineTo(20.2f, 11.5f)
                lineTo(13.5f, 13.8f)
                lineTo(11.2f, 20.5f)
                lineTo(8.9f, 13.8f)
                lineTo(2.2f, 11.5f)
                lineTo(8.9f, 9.2f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(18.5f, 3.2f)
                lineTo(19.3f, 5.4f)
                lineTo(21.5f, 6.2f)
                lineTo(19.3f, 7f)
                lineTo(18.5f, 9.2f)
                lineTo(17.7f, 7f)
                lineTo(15.5f, 6.2f)
                lineTo(17.7f, 5.4f)
                close()
            }
        }.build()
    }

    /** History: Carved granite tablet with chevron header & inscribed lines. */
    val History: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaHistory",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 4.5f)
                lineTo(12f, 2.5f)
                lineTo(18.5f, 4.5f)
                verticalLineTo(19.5f)
                lineTo(12f, 21.5f)
                lineTo(5.5f, 19.5f)
                close()
                // Chevron frieze mark
                moveTo(8.5f, 8.2f)
                lineTo(10.3f, 6.8f)
                lineTo(12f, 8.2f)
                lineTo(13.7f, 6.8f)
                lineTo(15.5f, 8.2f)
                // Inscribed transcript rows
                moveTo(8.5f, 12.2f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 15.6f)
                horizontalLineTo(13.5f)
            }
        }.build()
    }

    /** Settings: Concentric Conical Tower ring with 4 cardinal monolith notches. */
    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaSettings",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Octagonal stone ring
                moveTo(9f, 4.5f)
                horizontalLineTo(15f)
                lineTo(19.5f, 9f)
                verticalLineTo(15f)
                lineTo(15f, 19.5f)
                horizontalLineTo(9f)
                lineTo(4.5f, 15f)
                verticalLineTo(9f)
                close()
                // Cardinal monolith ticks
                moveTo(12f, 2.2f); verticalLineTo(4.5f)
                moveTo(12f, 19.5f); verticalLineTo(21.8f)
                moveTo(2.2f, 12f); horizontalLineTo(4.5f)
                moveTo(19.5f, 12f); horizontalLineTo(21.8f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 9f)
                lineTo(14.8f, 12f)
                lineTo(12f, 15f)
                lineTo(9.2f, 12f)
                close()
            }
        }.build()
    }

    /** Security Vault: Great Enclosure stone arch shield with diamond keyhole. */
    val VaultShield: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaVaultShield",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2.5f)
                lineTo(19.5f, 5.8f)
                verticalLineTo(11.6f)
                curveTo(19.5f, 16.3f, 16.3f, 19.8f, 12f, 21.5f)
                curveTo(7.7f, 19.8f, 4.5f, 16.3f, 4.5f, 11.6f)
                verticalLineTo(5.8f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 8.2f)
                lineTo(14.2f, 10.6f)
                lineTo(13.1f, 15.2f)
                horizontalLineTo(10.9f)
                lineTo(9.8f, 10.6f)
                close()
            }
        }.build()
    }

    /** Ambient Discreet Mode: Concentric quiet stone ripple around solid core. */
    val AmbientWave: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaAmbientWave",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 20.5f)
                arcTo(8.5f, 8.5f, 0f, true, false, 12f, 3.5f)
                moveTo(12f, 7.2f)
                arcTo(4.8f, 4.8f, 0f, true, false, 12f, 16.8f)
                arcTo(4.8f, 4.8f, 0f, true, false, 12f, 7.2f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 10.2f)
                arcTo(1.8f, 1.8f, 0f, true, false, 12f, 13.8f)
                arcTo(1.8f, 1.8f, 0f, true, false, 12f, 10.2f)
            }
        }.build()
    }

    /** Floating Monolith Pill: Rounded capsule containing 3 Mbira acoustic pillars. */
    val FloatingPill: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaFloatingPill",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.5f, 6.2f)
                horizontalLineTo(16.5f)
                arcTo(5.8f, 5.8f, 0f, false, true, 16.5f, 17.8f)
                horizontalLineTo(7.5f)
                arcTo(5.8f, 5.8f, 0f, false, true, 7.5f, 6.2f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(7.6f, 10.2f); horizontalLineTo(9.4f); verticalLineTo(13.8f); horizontalLineTo(7.6f); close()
                moveTo(11.1f, 8.6f); horizontalLineTo(12.9f); verticalLineTo(15.4f); horizontalLineTo(11.1f); close()
                moveTo(14.6f, 10.2f); horizontalLineTo(16.4f); verticalLineTo(13.8f); horizontalLineTo(14.6f); close()
            }
        }.build()
    }

    /** Hardware Keys / S26 Side Button & S Pen: Sculpted monolith trigger bolt. */
    val HardwareKey: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaHardwareKey",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7f, 3.2f)
                horizontalLineTo(17f)
                arcTo(2f, 2f, 0f, false, true, 19f, 5.2f)
                verticalLineTo(18.8f)
                arcTo(2f, 2f, 0f, false, true, 17f, 20.8f)
                horizontalLineTo(7f)
                arcTo(2f, 2f, 0f, false, true, 5f, 18.8f)
                verticalLineTo(5.2f)
                arcTo(2f, 2f, 0f, false, true, 7f, 3.2f)
                close()
                // S26 Ultra Side Key accent notch on right edge
                moveTo(21.2f, 8.5f)
                verticalLineTo(13.5f)
                // Inner chevron glyph
                moveTo(9f, 12.6f)
                lineTo(12f, 9.8f)
                lineTo(15f, 12.6f)
                moveTo(9f, 15.6f)
                lineTo(12f, 12.8f)
                lineTo(15f, 15.6f)
            }
        }.build()
    }

    /** Model Storage Vault: Carved stone coffer with chevron frieze band. */
    val StorageVault: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaStorageVault",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3.2f, 6.2f)
                horizontalLineTo(9.4f)
                lineTo(11.4f, 8.5f)
                horizontalLineTo(20.8f)
                verticalLineTo(18.8f)
                horizontalLineTo(3.2f)
                close()
                moveTo(7f, 14.8f)
                lineTo(9.5f, 12.5f)
                lineTo(12f, 14.8f)
                lineTo(14.5f, 12.5f)
                lineTo(17f, 14.8f)
            }
        }.build()
    }

    /** Setup Compass / Onboarding: 4-point Shona sunstar inside monolith ring. */
    val SetupCompass: ImageVector by lazy {
        ImageVector.Builder(
            name = "DzimbaSetupCompass",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f
            ) {
                moveTo(12f, 2.5f)
                arcTo(9.5f, 9.5f, 0f, true, false, 12f, 21.5f)
                arcTo(9.5f, 9.5f, 0f, true, false, 12f, 2.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 6f)
                lineTo(13.8f, 10.2f)
                lineTo(18f, 12f)
                lineTo(13.8f, 13.8f)
                lineTo(12f, 18f)
                lineTo(10.2f, 13.8f)
                lineTo(6f, 12f)
                lineTo(10.2f, 10.2f)
                close()
            }
        }.build()
    }
}
