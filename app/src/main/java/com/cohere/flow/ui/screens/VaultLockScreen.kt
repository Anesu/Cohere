package com.cohere.flow.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.ZimbabweBirdCrest
import com.cohere.flow.ui.components.graniteMasonryBackground
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

/**
 * Dzimba Monolith Ultrasonic Fingerprint Vault Lock Screen.
 * Masks all private thoughts, audio, and keys until biometric verification succeeds.
 */
@Composable
fun VaultLockScreen(
    errorMessage: String?,
    onRequestUnlock: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRequestUnlock()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graniteMasonryBackground(baseColor = FlowColors.BgObsidian),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = GoldenSpace.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            ZimbabweBirdCrest(modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(GoldenSpace.md))
            Text(
                text = "Cohere",
                style = MaterialTheme.typography.displaySmall,
                color = FlowColors.SoapstoneGold
            )
            Text(
                text = "ENCRYPTED VAULT",
                style = MaterialTheme.typography.labelSmall,
                color = FlowColors.TextMuted
            )

            Spacer(Modifier.height(GoldenSpace.lg))
            ChevronFriezeDivider(height = 16.dp)
            Spacer(Modifier.height(GoldenSpace.xl))

            // Sculpted Ultrasonic Fingerprint Medallion
            Box(
                modifier = Modifier
                    .size(GoldenSpace.orbPrimary)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(FlowColors.SurfacePlinth, FlowColors.SurfaceCard)
                        )
                    )
                    .border(1.8.dp, FlowColors.SoapstoneGold.copy(alpha = 0.85f), CircleShape)
                    .clickable { onRequestUnlock() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = "Unlock with Fingerprint",
                    tint = FlowColors.SunlitOchre,
                    modifier = Modifier.size(46.dp)
                )
            }

            Spacer(Modifier.height(GoldenSpace.lg))

            Text(
                text = errorMessage ?: "Touch fingerprint sensor to unlock",
                style = MaterialTheme.typography.bodySmall,
                color = if (errorMessage != null) FlowColors.TerracottaPulse else FlowColors.TextSecondary
            )
        }
    }
}
