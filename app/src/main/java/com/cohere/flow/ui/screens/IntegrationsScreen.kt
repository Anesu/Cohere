package com.cohere.flow.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    val readyCount = listOf(hasMic, hasOverlay, a11yConnected, batteryUnrestricted).count { it }
    var showA11yUnlockCard by remember(a11yConnected) { mutableStateOf(!a11yConnected) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
    ) {
        // Minimal Header + Readiness Counter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "S26 Ultra",
                style = MaterialTheme.typography.headlineMedium,
                color = FlowColors.TextPrimary
            )
            Text(
                text = "$readyCount / 4 Ready",
                style = MaterialTheme.typography.labelMedium,
                color = if (readyCount == 4) FlowColors.MalachiteReady else FlowColors.SoapstoneGold
            )
        }

        // Visual Readiness Bar (instant status comprehension with zero prose!)
        LinearProgressIndicator(
            progress = { readyCount / 4f },
            color = if (readyCount == 4) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
            trackColor = FlowColors.SurfaceCard,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )

        // 2x2 Tactile Visual Status Grid (Icon + 2-word label + live status stone dot)
        Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                SystemStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    statusText = if (hasMic) "Active" else "Grant",
                    active = hasMic,
                    onClick = { if (hasMic) onRequestNotificationPermission() else onRequestMicPermission() }
                )
                SystemStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.GraphicEq,
                    title = "Floating Pill",
                    statusText = when {
                        !hasOverlay -> "Grant"
                        FlowEngineService.isOverlayVisible -> "Visible"
                        else -> "Hidden"
                    },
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
                SystemStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Injector",
                    statusText = if (a11yConnected) "Connected" else "Unlock",
                    active = a11yConnected,
                    onClick = { showA11yUnlockCard = !showA11yUnlockCard }
                )
                SystemStatusTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "16GB Warm",
                    statusText = if (batteryUnrestricted) "Unrestricted" else "Exempt",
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

        // Contextual Restricted Settings Unlock Card (solves Android 14–16 sideload Accessibility lock!)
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
                        text = if (a11yConnected) "Accessibility Injector Active" else "Unlock Sideload Accessibility",
                        style = MaterialTheme.typography.titleSmall,
                        color = FlowColors.SunlitOchre
                    )
                }

                Spacer(Modifier.height(GoldenSpace.sm))

                // Visual 3-step micro-flow instead of a paragraph!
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

        ChevronFriezeDivider(color = FlowColors.BorderSubtle)

        // Progressive Disclosure 1: Side Button, Digital Assistant & S Pen
        DisclosureSection(
            title = "Side Button & S Pen",
            badge = "Flow Trigger",
            icon = Icons.Rounded.PowerSettingsNew
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StepPill(Modifier.weight(1f), "2×", "Side Button")
                StepPill(Modifier.weight(1f), "→", "Open App")
                StepPill(Modifier.weight(1.1f), "✦", "Flow Trigger")
            }

            Text(
                text = "Also works with Good Lock RegiStar Back-Tap & S Pen Air Actions.",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )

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

        // Progressive Disclosure 2: Hardware Volume Keys & Headset PTT
        DisclosureSection(
            title = "Volume Keys & Headset",
            badge = when (settings.hardwareTriggerMode) {
                HardwareTriggerMode.DISABLED -> "Off"
                HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN -> "2× Vol−"
                HardwareTriggerMode.HOLD_VOL_DOWN_PTT -> "Hold Vol−"
                HardwareTriggerMode.HOLD_VOL_UP_PTT -> "Hold Vol+"
                HardwareTriggerMode.BOTH_VOLUME_KEYS -> "Vol+ & −"
            },
            icon = Icons.Rounded.VolumeUp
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
                icon = Icons.Rounded.HeadsetMic,
                hint = "Toggles dictation from Bluetooth headset hook or F12 remote shutter."
            )
        }

        // Progressive Disclosure 3: Pill Behavior & Haptics
        DisclosureSection(
            title = "Pill & Haptics",
            icon = Icons.Rounded.Vibration
        ) {
            CompactToggleRow(
                title = "Auto-Show on Focus",
                checked = settings.autoShowOverlayOnFocus,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoShowOverlayOnFocus = v) } },
                icon = Icons.Rounded.TouchApp,
                hint = "Shows floating pill only when a text field is focused."
            )
            CompactToggleRow(
                title = "Magnetic Edge Dock",
                checked = settings.dockOverlayToEdge,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(dockOverlayToEdge = v) } }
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

        // Progressive Disclosure 4: Companion Voice Keyboard & Routines API
        DisclosureSection(
            title = "Voice IME & Routines",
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlowColors.MalachiteDeep,
                        contentColor = FlowColors.TextPrimary
                    )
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
private fun SystemStatusTile(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    statusText: String,
    active: Boolean,
    onClick: () -> Unit
) {
    StoneCard(
        modifier = modifier,
        highlighted = active,
        accentBorder = FlowColors.MalachiteReady,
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
                tint = if (active) FlowColors.SunlitOchre else FlowColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) FlowColors.MalachiteReady else FlowColors.TerracottaPulse)
            )
        }
        Spacer(Modifier.height(GoldenSpace.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = FlowColors.TextPrimary
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) FlowColors.MalachiteReady else FlowColors.SoapstoneGold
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
