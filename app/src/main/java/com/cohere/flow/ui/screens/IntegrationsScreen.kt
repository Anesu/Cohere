package com.cohere.flow.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cohere.flow.data.HardwareTriggerMode
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.theme.FlowColors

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Galaxy S26 Ultra Integrations",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Maxed-out system hooks: Over-the-Top Floating Pill, Side Button, Volume PTT, S Pen, Digital Assistant, Accessibility Injector, Voice IME, Quick Settings Tile, and Modes & Routines.",
            style = MaterialTheme.typography.bodySmall,
            color = FlowColors.TextSecondary
        )

        // 1. Core Permissions & Live Services Health
        IntegrationStatusCard(
            title = "1. Microphone & Audio Capture",
            subtitle = if (hasMic) "Granted — ready for 16 kHz capture & Whisper Mode" else "Required to record your voice",
            active = hasMic,
            actionLabel = if (hasMic) "Notifications" else "Grant Mic",
            onAction = { if (hasMic) onRequestNotificationPermission() else onRequestMicPermission() }
        )

        IntegrationStatusCard(
            title = "2. Over-the-Top Floating Dictation Pill",
            subtitle = if (hasOverlay) "Permission granted — floats over every app without stealing focus" else "Grant Display Over Other Apps to show the Wispr-style bubble",
            active = hasOverlay,
            actionLabel = if (hasOverlay) (if (FlowEngineService.isOverlayVisible) "Hide Bubble" else "Show Bubble") else "Grant Overlay",
            onAction = {
                if (!hasOverlay) {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    )
                } else {
                    if (!FlowEngineService.isRunning) {
                        viewModel.startKeepWarmService(context)
                    } else {
                        FlowEngineService.toggleOverlay(context)
                    }
                }
            }
        )

        IntegrationStatusCard(
            title = "3. System-Wide Accessibility Text Injector",
            subtitle = if (a11yConnected)
                "Connected — direct cursor insertion in every app, active app styles, Command Mode & Volume triggers!"
            else
                "Enable 'Cohere Flow Dictation Injector' in Installed Apps so you can keep Samsung Keyboard / Gboard!",
            active = a11yConnected,
            actionLabel = "Accessibility Settings",
            onAction = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )

        // 4. Samsung Side Button & Secondary Function Mapping Guide!
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "4. Samsung Side Button & Secondary Function Triggers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = FlowColors.EmeraldPrimary
                )

                Text(
                    text = "• Side Button Double-Press (Zero-UI Instant Toggle):\n" +
                        "  Settings → Advanced features → Side button → Double press → Open app → select \"Flow Trigger\".\n" +
                        "  Toggles recording in <16ms WITHOUT leaving your current app!",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextPrimary
                )

                Text(
                    text = "• Side Button Press & Hold (Digital Assistant):\n" +
                        "  Set Cohere Flow as your default Digital Assistant app below, then set Side button Press & Hold → Digital assistant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextPrimary
                )

                Text(
                    text = "• Good Lock RegiStar (Back-Tap) & S Pen Air Actions:\n" +
                        "  Map Back-Tap (Double/Triple Tap) or S Pen button press to Open App → \"Flow Trigger\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                        }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                        }
                    }) {
                        Text("Set Digital Assistant")
                    }
                    OutlinedButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    }) {
                        Text("One UI Settings")
                    }
                }
            }
        }

        // 5. Hardware Volume Keys & Headset/S Pen Button Trigger
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("5. Hardware Volume Key & Push-to-Talk", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Powered by FlowAccessibilityService key interception — works globally in every app:",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )
                HardwareTriggerMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.hardwareTriggerMode == mode,
                        onClick = { viewModel.updateSettings { it.copy(hardwareTriggerMode = mode) } },
                        label = { Text("${mode.displayName} — ${mode.subtitle}") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bluetooth Headset / S Pen Key Trigger", fontWeight = FontWeight.SemiBold)
                        Text("Intercepts headset hook & F12 remote shutter keys", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
                    }
                    Switch(
                        checked = settings.headsetButtonTrigger,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(headsetButtonTrigger = v) } }
                    )
                }
            }
        }

        // 6. Overlay Behavior & Haptics
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("6. Floating Bubble & Feedback", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IntegrationSwitch("Auto-Show Only When Text Field Focused", "Hides bubble when browsing, pops up when typing", settings.autoShowOverlayOnFocus) {
                    viewModel.updateSettings { s -> s.copy(autoShowOverlayOnFocus = it) }
                }
                IntegrationSwitch("Magnetic Screen-Edge Docking", "Snaps bubble cleanly to left/right edge after dragging", settings.dockOverlayToEdge) {
                    viewModel.updateSettings { s -> s.copy(dockOverlayToEdge = it) }
                }
                IntegrationSwitch("S26 Ultra Linear Haptics", "Crisp tactile pulse on start/stop/insert", settings.hapticFeedback) {
                    viewModel.updateSettings { s -> s.copy(hapticFeedback = it) }
                }
                IntegrationSwitch("Subtle Audio Chimes", "Soft start & stop cues", settings.soundCues) {
                    viewModel.updateSettings { s -> s.copy(soundCues = it) }
                }
                IntegrationSwitch("Auto-Start Keep-Warm Engine on Boot", "Keeps Cohere Transcribe 2 warm in 16 GB RAM after reboot", settings.autoStartOnBoot) {
                    viewModel.updateSettings { s -> s.copy(autoStartOnBoot = it) }
                }
            }
        }

        // 7. Companion Voice Keyboard IME & Battery Residency
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("7. Companion Voice Keyboard IME & Residency", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Optionally enable 'Cohere Flow Voice Keyboard' for 100% direct InputConnection text entry (with 1-tap bounce back to Samsung Keyboard / Gboard).",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    }) { Text("Enable Voice IME") }
                    OutlinedButton(onClick = {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showInputMethodPicker()
                    }) { Text("Switch Keyboard") }
                }

                IntegrationStatusCard(
                    title = "Unrestricted Battery (16 GB RAM Residency)",
                    subtitle = if (batteryUnrestricted) "Unrestricted — One UI won't kill your warm Cohere model" else "Exempt Cohere Flow from Samsung Sleeping Apps for instant dictation",
                    active = batteryUnrestricted,
                    actionLabel = if (batteryUnrestricted) "Engine Active" else "Exempt Battery",
                    onAction = {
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

        // 8. Samsung Modes & Routines / Tasker / Deep Links / Quick Settings / Widget
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("8. Modes & Routines, Quick Settings & Automation API", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "• Quick Settings Tile: Swipe down One UI Quick Panel → Edit → drag 'Cohere Flow' tile in.\n" +
                        "• Home / Lock Screen Widget: Long-press home screen → Widgets → Cohere Flow Quick Dictate.\n" +
                        "• Share Voice Notes: Share any WhatsApp or Samsung Voice Recorder audio to 'Transcribe with Cohere Flow'.\n" +
                        "• Deep Links: cohereflow://toggle | cohereflow://command | cohereflow://overlay\n" +
                        "• Tasker / ADB Broadcasts:\n" +
                        "  com.cohere.flow.BROADCAST_TOGGLE\n" +
                        "  com.cohere.flow.BROADCAST_COMMAND\n" +
                        "  com.cohere.flow.BROADCAST_SWITCH_MODEL (extra model_id=full_2b_q4)",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.startKeepWarmService(context) }) { Text("Start Resident Engine") }
                    OutlinedButton(onClick = { viewModel.stopKeepWarmService(context) }) { Text("Stop Service") }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun IntegrationStatusCard(
    title: String,
    subtitle: String,
    active: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (active) FlowColors.EmeraldPrimary else FlowColors.AmberSpeed)
                )
                Column(modifier = Modifier.padding(start = 12.dp, end = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
                }
            }
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun IntegrationSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
