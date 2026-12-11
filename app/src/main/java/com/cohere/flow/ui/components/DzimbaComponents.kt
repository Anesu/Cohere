package com.cohere.flow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Theme-aware procedural Great Zimbabwe ashlar masonry texture:
 * - Dark mode (Dzimba): nocturnal basalt granite courses
 * - Light mode (Mabwe): sunlit warm limestone courses
 */
@Composable
fun Modifier.graniteMasonryBackground(
    baseColor: Color = FlowColors.MasonryBase,
    seamColor: Color = FlowColors.MasonrySeam,
    highlightColor: Color = FlowColors.MasonryHighlight,
    blockLight: Color = FlowColors.MasonryBlockLight,
    blockDark: Color = FlowColors.MasonryBlockDark
): Modifier = this.drawBehind {
    drawRect(color = baseColor)
    val rowH = 38.dp.toPx()
    val blockW = 86.dp.toPx()
    var rowIdx = 0
    var y = 0f
    while (y < size.height) {
        val rowOffset = if (rowIdx % 2 == 0) 0f else blockW * 0.48f
        var colIdx = 0
        var x = -rowOffset
        while (x < size.width) {
            val hash = ((rowIdx * 31 + colIdx * 17) and 7)
            val blockTint = when (hash) {
                0, 4 -> blockLight
                2, 5 -> blockDark
                else -> Color.Transparent
            }
            if (blockTint != Color.Transparent) {
                drawRect(
                    color = blockTint,
                    topLeft = Offset(x, y),
                    size = Size(blockW, rowH)
                )
            }
            if (x > 0f) {
                drawLine(
                    color = seamColor.copy(alpha = 0.72f),
                    start = Offset(x, y),
                    end = Offset(x, (y + rowH).coerceAtMost(size.height)),
                    strokeWidth = 1.5f
                )
            }
            x += blockW
            colIdx++
        }
        if (y > 0f) {
            drawLine(
                color = seamColor.copy(alpha = 0.85f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.6f
            )
            drawLine(
                color = highlightColor,
                start = Offset(0f, y + 1.6f),
                end = Offset(size.width, y + 1.6f),
                strokeWidth = 1f
            )
        }
        y += rowH
        rowIdx++
    }
}

/**
 * Iconic Great Enclosure Double-Chevron Frieze framed by twin hairline gold bands
 * matching Concept A & the Companion Sheet crown.
 */
@Composable
fun ChevronFriezeDivider(
    modifier: Modifier = Modifier,
    color: Color = FlowColors.SoapstoneGold.copy(alpha = 0.72f),
    height: Dp = 18.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val h = size.height
        val topY = 1.5f
        val botY = h - 1.5f

        // Twin horizontal gold frame rails
        drawLine(color = color.copy(alpha = 0.65f), start = Offset(0f, topY), end = Offset(size.width, topY), strokeWidth = 1.4f)
        drawLine(color = color.copy(alpha = 0.65f), start = Offset(0f, botY), end = Offset(size.width, botY), strokeWidth = 1.4f)

        val pitch = h * 1.15f
        val half = pitch * 0.5f
        val strokeOuter = Stroke(width = 1.8f, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        val strokeInner = Stroke(width = 1.2f, cap = StrokeCap.Square, join = StrokeJoin.Miter)

        val p1 = Path()
        val p2 = Path()
        var x = 0f
        var peak = true
        p1.moveTo(0f, h * 0.78f)
        p2.moveTo(0f, h * 0.62f)
        while (x < size.width + pitch) {
            x += half
            p1.lineTo(x, if (peak) h * 0.22f else h * 0.78f)
            p2.lineTo(x, if (peak) h * 0.38f else h * 0.62f)
            peak = !peak
        }
        drawPath(p1, color = color, style = strokeOuter)
        drawPath(p2, color = color.copy(alpha = 0.50f), style = strokeInner)
    }
}

/**
 * Sculpted geometric Soapstone Zimbabwe Bird (Hungwe) crest perched on a chevron pedestal.
 */
@Composable
fun ZimbabweBirdCrest(
    modifier: Modifier = Modifier,
    tint: Color = FlowColors.SoapstoneGold
) {
    val sunlit = FlowColors.SunlitOchre
    val bronze = FlowColors.AgedBronze
    Canvas(modifier = modifier.size(32.dp)) {
        val w = size.width
        val h = size.height
        // Outstretched geometric wings + perched bird profile
        val wings = Path().apply {
            moveTo(w * 0.10f, h * 0.36f)
            lineTo(w * 0.38f, h * 0.42f)
            lineTo(w * 0.44f, h * 0.20f)
            lineTo(w * 0.58f, h * 0.22f) // beak
            lineTo(w * 0.54f, h * 0.34f)
            lineTo(w * 0.90f, h * 0.36f) // right wing
            lineTo(w * 0.76f, h * 0.52f)
            lineTo(w * 0.64f, h * 0.64f)
            lineTo(w * 0.36f, h * 0.64f)
            lineTo(w * 0.22f, h * 0.52f)
            close()
        }
        drawPath(
            wings,
            brush = Brush.verticalGradient(listOf(sunlit, tint, bronze))
        )

        // Carved stone plinth with micro-chevron engraving
        drawRoundRect(
            color = tint.copy(alpha = 0.85f),
            topLeft = Offset(w * 0.28f, h * 0.68f),
            size = Size(w * 0.44f, h * 0.22f),
            cornerRadius = CornerRadius(3f, 3f),
            style = Stroke(width = 1.6f)
        )
        val chev = Path().apply {
            moveTo(w * 0.31f, h * 0.83f)
            lineTo(w * 0.40f, h * 0.74f)
            lineTo(w * 0.50f, h * 0.83f)
            lineTo(w * 0.60f, h * 0.74f)
            lineTo(w * 0.69f, h * 0.83f)
        }
        drawPath(chev, color = sunlit, style = Stroke(width = 1.5f, cap = StrokeCap.Round))
    }
}

/**
 * Concept A's signature Multi-Cluster Symmetrical Golden Mbira Waveform (29 fine tapered tines).
 */
@Composable
fun MbiraWaveform(
    bars: FloatArray,
    accentColor: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val sunlit = FlowColors.SunlitOchre
    val bronze = FlowColors.AgedBronze
    val brush = remember(accentColor, sunlit, bronze) {
        Brush.verticalGradient(
            listOf(sunlit, accentColor, bronze)
        )
    }
    Canvas(modifier = modifier) {
        val count = 29
        val slotW = size.width / count
        val barW = (slotW * 0.42f).coerceIn(3.5f, 8f)
        val centerY = size.height / 2f
        val mid = (count - 1) / 2f
        val maxSrcIdx = (bars.size - 1).coerceAtLeast(0)

        for (i in 0 until count) {
            val norm = (i - mid) / mid // -1..1
            // Multi-cluster harmonic envelope (3 rhythmic peaks like Concept A!)
            val outerFade = (1f - norm * norm).coerceIn(0.08f, 1f)
            val cluster = 0.55f + 0.45f * abs(sin(norm * 2.75f * PI).toFloat())
            val srcIdx = ((i.toFloat() / count) * bars.size).toInt().coerceIn(0, maxSrcIdx)
            val live = if (isActive && bars.isNotEmpty()) (0.28f + bars[srcIdx] * 0.72f) else 0.42f
            val amp = (outerFade * cluster * live).coerceIn(0.08f, 1f)
            val barH = max(5f, size.height * amp * 0.92f)
            val x = i * slotW + (slotW - barW) / 2f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                alpha = if (isActive) (0.55f + outerFade * 0.45f) else (0.35f + outerFade * 0.40f)
            )
        }
    }
}

/**
 * Dressed Granite Stone card with optional ashlar masonry texture.
 */
@Composable
fun StoneCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    withMasonry: Boolean = false,
    accentBorder: Color = FlowColors.SoapstoneGold,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(GoldenSpace.lg)
    val borderColor = if (highlighted) accentBorder.copy(alpha = 0.75f) else FlowColors.BorderSubtle
    val borderWidth = if (highlighted) 1.4.dp else 1.dp

    Column(
        modifier = modifier
            .clip(shape)
            .then(
                if (withMasonry) Modifier.graniteMasonryBackground()
                else Modifier.background(FlowColors.SurfaceCard)
            )
            .border(borderWidth, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(GoldenSpace.md),
        content = content
    )
}

/**
 * Companion Sheet Segmented 16 GB RAM Meter Bar (gold active blocks + sage headroom + recessed slots).
 */
@Composable
fun SegmentedRamBar(
    usedFraction: Float,
    segments: Int = 10,
    modifier: Modifier = Modifier
) {
    val goldSegments = (usedFraction * segments).toInt().coerceIn(1, segments)
    val sageSegments = (goldSegments + 2).coerceAtMost(segments)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(FlowColors.BgObsidian)
            .border(1.dp, FlowColors.BorderSubtle, RoundedCornerShape(5.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (i in 1..segments) {
            val fill = when {
                i <= goldSegments -> FlowColors.SoapstoneGold
                i <= sageSegments -> FlowColors.MalachiteReady.copy(alpha = 0.75f)
                else -> FlowColors.SurfaceElevated
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(fill)
            )
        }
    }
}

/**
 * Progressive Disclosure Accordion matching the Companion Sheet's thin gold right-chevron rows.
 */
@Composable
fun DisclosureSection(
    title: String,
    badge: String? = null,
    icon: ImageVector? = null,
    initiallyExpanded: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FlowColors.SurfaceCard)
            .border(1.dp, if (expanded) FlowColors.BorderGold else FlowColors.BorderSubtle, shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = GoldenSpace.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = FlowColors.SoapstoneGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(GoldenSpace.md))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = FlowColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (badge != null) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.SoapstoneGold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(FlowColors.SurfaceElevated)
                            .padding(horizontal = GoldenSpace.sm, vertical = 3.dp)
                    )
                    Spacer(Modifier.width(GoldenSpace.xs))
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = FlowColors.SoapstoneGold.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = GoldenSpace.md, end = GoldenSpace.md, bottom = GoldenSpace.md),
                verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm),
                content = content
            )
        }
    }
}

/**
 * Clean Visual Toggle Row with optional tap-to-reveal `(i)` hint.
 */
@Composable
fun CompactToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    hint: String? = null
) {
    var showHint by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (checked) FlowColors.SoapstoneGold else FlowColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(GoldenSpace.sm))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = FlowColors.TextPrimary
                )
                if (hint != null) {
                    IconButton(
                        onClick = { showHint = !showHint },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Info",
                            tint = if (showHint) FlowColors.SoapstoneGold else FlowColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = FlowColors.OnAccent,
                    checkedTrackColor = FlowColors.SoapstoneGold,
                    uncheckedThumbColor = FlowColors.TextSecondary,
                    uncheckedTrackColor = FlowColors.SurfaceElevated
                )
            )
        }
        AnimatedVisibility(visible = showHint && hint != null) {
            Text(
                text = hint.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary,
                modifier = Modifier.padding(start = if (icon != null) 26.dp else 0.dp, bottom = GoldenSpace.xs)
            )
        }
    }
}

/**
 * Minimal Category Row for bottom-sheet progressive disclosure (Icon + Title + 1-line summary + badge + chevron).
 */
@Composable
fun CategorySheetRow(
    title: String,
    subtitle: String,
    badge: String? = null,
    icon: ImageVector,
    accentColor: Color = FlowColors.SoapstoneGold,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FlowColors.SurfaceCard)
            .border(1.dp, FlowColors.BorderSubtle, shape)
            .clickable { onClick() }
            .padding(horizontal = GoldenSpace.md, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(FlowColors.SurfaceElevated)
                    .border(1.dp, accentColor.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(GoldenSpace.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = FlowColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (badge != null) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(FlowColors.SurfaceElevated)
                        .padding(horizontal = GoldenSpace.sm, vertical = 3.dp)
                )
                Spacer(Modifier.width(GoldenSpace.xs))
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open",
                tint = FlowColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 1-Tap Quick Preset Card (Standard / Fortress / Discreet) for calm top-level settings control.
 */
@Composable
fun PresetMonolithCard(
    modifier: Modifier = Modifier,
    title: String,
    tagline: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color = FlowColors.SoapstoneGold,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) FlowColors.SurfacePlinth else FlowColors.SurfaceCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accentColor.copy(alpha = 0.85f) else FlowColors.BorderSubtle,
                shape = shape
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (selected) accentColor else FlowColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) FlowColors.TextPrimary else FlowColors.TextSecondary,
            maxLines = 1
        )
        Text(
            text = tagline,
            style = MaterialTheme.typography.labelSmall,
            color = FlowColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StoneDotMeter(
    label: String,
    filled: Int,
    total: Int = 5,
    color: Color = FlowColors.SoapstoneGold
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = FlowColors.TextSecondary,
            modifier = Modifier.width(56.dp)
        )
        for (i in 1..total) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (i <= filled) color else FlowColors.BorderSubtle)
            )
        }
    }
}
