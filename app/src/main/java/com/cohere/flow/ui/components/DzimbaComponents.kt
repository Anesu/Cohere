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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import kotlin.math.max

/**
 * Iconic Great Enclosure Double-Chevron Frieze (`<< >> << >>`) carved along the
 * top granite courses of Great Zimbabwe. Rendered as an ultra-refined geometric divider.
 */
@Composable
fun ChevronFriezeDivider(
    modifier: Modifier = Modifier,
    color: Color = FlowColors.SoapstoneGold.copy(alpha = 0.42f),
    height: Dp = 10.dp
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val h = size.height
        val step = h * GoldenSpace.PHI // Golden proportion chevron pitch
        val stroke = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Miter)
        val path = Path()
        var x = 0f
        var up = true
        path.moveTo(0f, h * 0.8f)
        while (x < size.width + step) {
            x += step * 0.5f
            path.lineTo(x, if (up) h * 0.2f else h * 0.8f)
            up = !up
        }
        drawPath(path, color = color, style = stroke)
    }
}

/**
 * Minimal geometric Soapstone Zimbabwe Bird (Hungwe) & Conical Tower crest.
 */
@Composable
fun ZimbabweBirdCrest(
    modifier: Modifier = Modifier,
    tint: Color = FlowColors.SoapstoneGold
) {
    Canvas(modifier = modifier.size(30.dp)) {
        val w = size.width
        val h = size.height
        // Outer concentric stone ring
        drawCircle(
            color = tint.copy(alpha = 0.22f),
            radius = w * 0.48f,
            style = Stroke(width = 2f)
        )
        // Stylized perched Hungwe silhouette over pedestal chevron
        val bird = Path().apply {
            moveTo(w * 0.34f, h * 0.72f)
            lineTo(w * 0.38f, h * 0.46f)
            lineTo(w * 0.48f, h * 0.26f) // crest head
            lineTo(w * 0.62f, h * 0.28f) // beak
            lineTo(w * 0.55f, h * 0.38f)
            lineTo(w * 0.68f, h * 0.56f) // wing
            lineTo(w * 0.60f, h * 0.72f)
            close()
        }
        drawPath(bird, color = tint)

        // Chevron plinth beneath bird
        val chevron = Path().apply {
            moveTo(w * 0.24f, h * 0.82f)
            lineTo(w * 0.37f, h * 0.74f)
            lineTo(w * 0.50f, h * 0.82f)
            lineTo(w * 0.63f, h * 0.74f)
            lineTo(w * 0.76f, h * 0.82f)
        }
        drawPath(
            chevron,
            color = FlowColors.SunlitOchre,
            style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * Mbira-inspired symmetrical resonance bar visualizer shaped by a Golden Ratio envelope.
 */
@Composable
fun MbiraWaveform(
    bars: List<Float>,
    accentColor: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val count = bars.size.coerceAtLeast(1)
        val slotW = size.width / count
        val barW = (slotW * 0.44f).coerceIn(5f, 14f)
        val centerY = size.height / 2f
        val mid = (count - 1) / 2f

        for (i in 0 until count) {
            // Subtle architectural arch envelope peaking at center like the Conical Tower
            val distNorm = kotlin.math.abs(i - mid) / max(1f, mid)
            val archScale = 1f - distNorm * 0.382f
            val amp = if (isActive) bars[i].coerceIn(0.10f, 1f) else (0.14f + (1f - distNorm) * 0.16f)
            val barH = max(6f, size.height * amp * archScale * 0.90f)
            val x = i * slotW + (slotW - barW) / 2f
            val barColor = if (isActive) {
                accentColor.copy(alpha = 0.65f + (1f - distNorm) * 0.35f)
            } else {
                FlowColors.BorderGold.copy(alpha = 0.55f)
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Dressed Granite Stone surface container with subtle mortarless seam border.
 */
@Composable
fun StoneCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentBorder: Color = FlowColors.SoapstoneGold,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(GoldenSpace.lg)
    val borderColor = if (highlighted) accentBorder.copy(alpha = 0.72f) else FlowColors.BorderSubtle
    val borderWidth = if (highlighted) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .clip(shape)
            .background(FlowColors.SurfaceCard)
            .border(borderWidth, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(GoldenSpace.md),
        content = content
    )
}

/**
 * Progressive Disclosure Section: collapsed by default so power-user details stay calm
 * until explicitly toggled open.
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
    val shape = RoundedCornerShape(GoldenSpace.lg)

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
                .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.md),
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
                    Spacer(Modifier.width(GoldenSpace.sm))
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
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = FlowColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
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
 * Clean Visual Toggle Row with Progressive Info Disclosure:
 * shows ONLY icon + concise label + switch upfront; optional info tap reveals brief explanation.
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
                    checkedThumbColor = FlowColors.BgObsidian,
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
 * Visual Dot-Meter (e.g. Speed or Accuracy rating 1..5) — conveys nuance visually with zero text!
 */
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
