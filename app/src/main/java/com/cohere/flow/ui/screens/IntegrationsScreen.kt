package com.cohere.flow.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cohere.flow.data.HardwareTriggerMode
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.CompactToggleRow
import com.cohere.flow.ui.components.DisclosureSection
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntegrationsScreen(
    viewModel: FlowViewModel,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val a11yConnected by FlowAccessibilityService.isConnected.collectAsState()

    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val hasOverlay = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName)
    val hasSharedVault = viewModel.hasSharedStorageAccess()

    var showA11yUnlockCard by remember(a11yConnected) { mutableStateOf(!a11yConnected) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
    ) {
        // Companion Sheet Crown: Double-Chevron Frieze + Eyebrow + Serif Title
        ChevronFriezeDivider(height = 16.dp)

        Column {
            Text(
                text = "S26 ULTRA INTEGRATIONS",
                style = MaterialTheme.typography.labelSmall,
                color = FlowColors.SoapstoneGold
            )
            Text(
                text = "Pill, Keys & Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = FlowColors.TextPrimary
            )
        }

        // Companion Sheet 2x2 Tactile Visual Status Grid
        Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                MonolithStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Mic,
                    title = "Continuous Mic",
                    active = hasMic,
                    onClick = { if (hasMic) onRequestNotificationPermission() else onRequestMicPermission() }
                )
                MonolithStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.GraphicEq,
                    title = "Floating Pill",
                    active = hasOverlay && FlowEngineService.isOverlayVisible,
                    onClick = {
                        if (!hasOverlay) {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            )
                        } else if (!FlowEngineService.isRunning) {
                            viewModel.startKeepWarmService(context)
                        } else {
                            FlowEngineService.toggleOverlay(context)
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                MonolithStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Injector & Keys",
                    active = a11yConnected,
                    onClick = { showA11yUnlockCard = !showA11yUnlockCard }
                )
                MonolithStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Memory,
                    title = "16GB Local Warm",
                    active = batteryUnrestricted,
                    onClick = {
                        if (!batteryUnrestricted) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        } else {
                            viewModel.startKeepWarmService(context)
                        }
                    }
                )
            }
        }

        // Contextual Restricted Settings Unlock Card (for Android 14–16 sideloaded APKs)
        AnimatedVisibility(visible = showA11yUnlockCard) {
            StoneCard(
                modifier = Modifier.fillMaxWidth(),
                highlighted = !a11yConnected,
                accentBorder = FlowColors.TerracottaPulse
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LockOpen, null, tint = FlowColors.SunlitOchre, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(GoldenSpace.sm))
                    Text(
                        text = if (a11yConnected) "Injector Connected" else "Unlock Sideload Accessibility",
                        style = MaterialTheme.typography.titleSmall,
                        color = FlowColors.SunlitOchre
                    )
                }
                Spacer(Modifier.height(GoldenSpace.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StepPill(Modifier.weight(1f), "1", "App Info")
                    StepPill(Modifier.weight(1.25f), "2", "⋮ Allow restricted")
                    StepPill(Modifier.weight(1f), "3", "Enable")
                }
                Spacer(Modifier.height(GoldenSpace.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
                ) {
                    Button(
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlowColors.SoapstoneGold,
                            contentColor = FlowColors.BgObsidian
                        )
                    ) { Text("1. App Info") }

                    OutlinedButton(
                        onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("2. Accessibility") }
                }
            }
        }

        // Over-the-Top Floating Pill: Live Resize & Transparency Controls (Directly Requested!)
        StoneCard(
            modifier = Modifier.fillMaxWidth(),
            withMasonry = true
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AspectRatio, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(GoldenSpace.sm))
                    Text("Floating Pill Appearance", style = MaterialTheme.typography.titleSmall, color = FlowColors.TextPrimary)
                }
                Text(
                    text = "${(settings.overlayScale * 100).toInt()}% · ${(settings.overlayOpacity * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.SoapstoneGold
                )
            }

            Spacer(Modifier.height(GoldenSpace.md))

            // Live miniature preview of the pill reflecting current scale & opacity
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                contentAlignment = Alignment.Center
            ) {
                val previewW = (132f * settings.overlayScale).coerceIn(92f, 210f).dp
                val previewH = (36f * settings.overlayScale).coerceIn(26f, 54f).dp
                Row(
                    modifier = Modifier
                        .width(previewW)
                        .height(previewH)
                        .alpha(settings.overlayOpacity)
                        .clip(RoundedCornerShape(50))
                        .background(FlowColors.BgObsidian)
                        .border(1.5.dp, FlowColors.SoapstoneGold, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size((8f * settings.overlayScale).coerceIn(6f, 12f).dp)
                            .clip(CircleShape)
                            .background(FlowColors.TerracottaPulse)
                    )
                    Text("0:12", style = MaterialTheme.typography.labelSmall, color = FlowColors.TextPrimary)
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = FlowColors.SoapstoneGold,
                        modifier = Modifier.size((14f * settings.overlayScale).coerceIn(11f, 20f).dp)
                    )
                }
            }

            // Pill Size Slider (65% – 150%)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Pill Size", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
                Text("${(settings.overlayScale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = FlowColors.SunlitOchre)
            }
            Slider(
                value = settings.overlayScale,
                onValueChange = { v -> viewModel.updateSettings { it.copy(overlayScale = v) } },
                valueRange = 0.65f..1.50f,
                colors = SliderDefaults.colors(
                    thumbColor = FlowColors.SoapstoneGold,
                    activeTrackColor = FlowColors.SoapstoneGold
                )
            )

            // Active Opacity Slider (25% – 100%)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Opacity, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Active Opacity", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
                }
                Text("${(settings.overlayOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = FlowColors.SunlitOchre)
            }
            Slider(
                value = settings.overlayOpacity,
                onValueChange = { v -> viewModel.updateSettings { it.copy(overlayOpacity = v) } },
                valueRange = 0.25f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = FlowColors.SoapstoneGold,
                    activeTrackColor = FlowColors.SoapstoneGold
                )
            )

            // Idle Ghost Transparency Slider (15% – 100%)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Idle Ghost Opacity", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
                Text("${(settings.overlayIdleOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = FlowColors.SunlitOchre)
            }
            Slider(
                value = settings.overlayIdleOpacity,
                onValueChange = { v -> viewModel.updateSettings { it.copy(overlayIdleOpacity = v) } },
                valueRange = 0.15f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = FlowColors.SoapstoneGold,
                    activeTrackColor = FlowColors.SoapstoneGold
                )
            )

            CompactToggleRow(
                title = "Auto-Show on Focus",
                checked = settings.autoShowOverlayOnFocus,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoShowOverlayOnFocus = v) } },
                icon = Icons.Rounded.TouchApp
            )
            CompactToggleRow(
                title = "Magnetic Edge Dock",
                checked = settings.dockOverlayToEdge,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(dockOverlayToEdge = v) } }
            )
        }

        // Progressive Disclosure Accordions (matching Companion Sheet thin right-chevron rows)
        DisclosureSection(
            title = "Model Storage Vault",
            badge = if (hasSharedVault) "Models > Cohere" else "Private",
            icon = Icons.Rounded.FolderOpen
        ) {
            Text(
                text = if (hasSharedVault) {
                    "Models are saved in Internal storage > Models > Cohere and persist across reinstalls."
                } else {
                    "Grant All Files Access so Cohere saves models to Internal storage > Models > Cohere."
                },
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
            if (!hasSharedVault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.BgObsidian)
                ) { Text("Grant Models > Cohere Access") }
            }
        }

        DisclosureSection(
            title = "Side Button & S Pen",
            badge = "Cohere Trigger",
            icon = Icons.Rounded.PowerSettingsNew
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StepPill(Modifier.weight(1f), "2×", "Side Key")
                StepPill(Modifier.weight(1f), "→", "Open App")
                StepPill(Modifier.weight(1.2f), "✦", "Cohere Trigger")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                        }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlowColors.SoapstoneGold,
                        contentColor = FlowColors.BgObsidian
                    )
                ) { Text("Digital Assistant") }

                OutlinedButton(
                    onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } },
                    modifier = Modifier.weight(1f)
                ) { Text("One UI Settings") }
            }
        }

        DisclosureSection(
            title = "Hardware Keys & Haptics",
            badge = when (settings.hardwareTriggerMode) {
                HardwareTriggerMode.DISABLED -> "Off"
                HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN -> "2× Vol−"
                HardwareTriggerMode.HOLD_VOL_DOWN_PTT -> "Hold Vol−"
                HardwareTriggerMode.HOLD_VOL_UP_PTT -> "Hold Vol+"
                HardwareTriggerMode.BOTH_VOLUME_KEYS -> "Vol+ & −"
            },
            icon = Icons.AutoMirrored.Rounded.VolumeUp
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm),
                verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                val labels = mapOf(
                    HardwareTriggerMode.DISABLED to "Off",
                    HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN to "2× Vol−",
                    HardwareTriggerMode.HOLD_VOL_DOWN_PTT to "Hold Vol− PTT",
                    HardwareTriggerMode.HOLD_VOL_UP_PTT to "Hold Vol+ PTT",
                    HardwareTriggerMode.BOTH_VOLUME_KEYS to "Vol+ & Vol−"
                )
                HardwareTriggerMode.entries.forEach { mode ->
                    val chosen = settings.hardwareTriggerMode == mode
                    Text(
                        text = labels[mode] ?: mode.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (chosen) FlowColors.BgObsidian else FlowColors.TextPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(GoldenSpace.sm))
                            .background(if (chosen) FlowColors.SoapstoneGold else FlowColors.SurfaceElevated)
                            .clickable { viewModel.updateSettings { it.copy(hardwareTriggerMode = mode) } }
                            .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.sm)
                    )
                }
            }
            CompactToggleRow(
                title = "Headset / S Pen Key",
                checked = settings.headsetButtonTrigger,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(headsetButtonTrigger = v) } },
                icon = Icons.Rounded.HeadsetMic
            )
            CompactToggleRow(
                title = "Linear Haptics",
                checked = settings.hapticFeedback,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(hapticFeedback = v) } }
            )
            CompactToggleRow(
                title = "Audio Chimes",
                checked = settings.soundCues,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(soundCues = v) } }
            )
            CompactToggleRow(
                title = "Start Warm on Boot",
                checked = settings.autoStartOnBoot,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoStartOnBoot = v) } }
            )
        }

        DisclosureSection(
            title = "Voice IME & Automation",
            icon = Icons.Rounded.Keyboard
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                OutlinedButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                    modifier = Modifier.weight(1f)
                ) { Text("Enable IME") }
                OutlinedButton(
                    onClick = {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Switch KB") }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                OutlinedButton(
                    onClick = { viewModel.copyText("cohereflow://toggle") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(14.dp))
                    Text(" Deep Link")
                }
                OutlinedButton(
                    onClick = { viewModel.copyText("com.cohere.flow.BROADCAST_TOGGLE") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Bolt, null, Modifier.size(14.dp))
                    Text(" Broadcast")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                Button(
                    onClick = { viewModel.startKeepWarmService(context) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = FlowColors.MalachiteDeep, contentColor = FlowColors.TextPrimary)
                ) { Text("Start Engine") }
                OutlinedButton(
                    onClick = { viewModel.stopKeepWarmService(context) },
                    modifier = Modifier.weight(1f)
                ) { Text("Stop") }
            }
        }

        Spacer(Modifier.height(GoldenSpace.sm))
    }
}

@Composable
private fun MonolithStatusTile(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    active: Boolean,
    onClick: () -> Unit
) {
    StoneCard(
        modifier = modifier,
        highlighted = active,
        accentBorder = FlowColors.BorderGold,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = FlowColors.SoapstoneGold,
                modifier = Modifier.size(20.dp)
            )
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (active) FlowColors.MalachiteReady else FlowColors.TerracottaPulse)
            )
        }
        Spacer(Modifier.height(GoldenSpace.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = FlowColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun StepPill(modifier: Modifier, number: String, label: String) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(GoldenSpace.sm))
            .background(FlowColors.SurfaceElevated)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = FlowColors.SoapstoneGold
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = FlowColors.TextPrimary,
            maxLines = 1
        )
    }
}
