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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.ScreenshotMonitor
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.ModelFamily
import com.cohere.flow.asr.ModelManager
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.data.HardwareTriggerMode
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.service.FlowSessionState
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.CategorySheetRow
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.CompactToggleRow
import com.cohere.flow.ui.components.DzimbaIcons
import com.cohere.flow.ui.components.PresetMonolithCard
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.theme.AppThemeMode
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

private enum class SettingsSheet {
    VAULT,
    DISCREET,
    PILL,
    TRIGGERS,
    STORAGE,
    ACCESSIBILITY_UNLOCK
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun IntegrationsScreen(
    viewModel: FlowViewModel,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenSetupWizard: () -> Unit = {},
    onVerifyBiometric: (onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit = { ok, _ -> ok() }
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val a11yConnected by FlowAccessibilityService.isConnected.collectAsState()

    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val hasOverlay = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName)
    val hasSharedVault = viewModel.hasSharedStorageAccess()
    val biometricAvailable = remember { viewModel.isBiometricAvailable() }
    val vaultHardwareBacked = remember { viewModel.isVaultHardwareBacked() }

    var activeSheet by remember { mutableStateOf<SettingsSheet?>(null) }
    var showPanicWipeDialog by remember { mutableStateOf(false) }
    var biometricNotice by remember { mutableStateOf<String?>(null) }

    // Derive active preset for crisp visual highlight
    val activePreset = when {
        settings.discreetBackgroundMode -> "discreet"
        settings.biometricLockEnabled && settings.screenPrivacyFlagSecure && settings.blockDictationWhenDeviceLocked -> "fortress"
        else -> "standard"
    }

    if (showPanicWipeDialog) {
        AlertDialog(
            onDismissRequest = { showPanicWipeDialog = false },
            containerColor = FlowColors.SurfaceCard,
            title = { Text("Panic Wipe Vault?", color = FlowColors.TerracottaPulse) },
            text = {
                Text(
                    "Immediately deletes every encrypted transcript and securely zero-overwrites all archived audio files. Models in Models > Cohere are kept.",
                    color = FlowColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.panicWipeAll()
                        showPanicWipeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlowColors.TerracottaPulse,
                        contentColor = FlowColors.OnAccent
                    )
                ) { Text("Wipe Now") }
            },
            dismissButton = {
                TextButton(onClick = { showPanicWipeDialog = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
    ) {
        // Unified Serif Gold Header + 3-Way Theme Switcher (Auto | Dark | Light)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = FlowColors.SoapstoneGold
            )

            ThemeModePillSwitcher(
                selected = settings.themeMode,
                onSelect = { mode -> viewModel.updateSettings { it.copy(themeMode = mode) } }
            )
        }

        // 1-Tap Quick Presets (Standard | Fortress | Discreet)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
        ) {
            PresetMonolithCard(
                modifier = Modifier.weight(1f),
                title = "Standard",
                tagline = "Balanced",
                icon = DzimbaIcons.Studio,
                selected = activePreset == "standard",
                accentColor = FlowColors.SoapstoneGold
            ) {
                viewModel.updateSettings {
                    it.copy(
                        discreetBackgroundMode = false,
                        incognitoMode = false,
                        overlayEnabled = true,
                        liveStreamingPreview = true,
                        hapticFeedback = true
                    )
                }
            }

            PresetMonolithCard(
                modifier = Modifier.weight(1f),
                title = "Fortress",
                tagline = "Locked vault",
                icon = DzimbaIcons.VaultShield,
                selected = activePreset == "fortress",
                accentColor = FlowColors.MalachiteReady
            ) {
                val applyFortress = {
                    viewModel.updateSettings {
                        it.copy(
                            discreetBackgroundMode = false,
                            biometricLockEnabled = biometricAvailable,
                            biometricTimeoutSec = 60,
                            screenPrivacyFlagSecure = true,
                            blockDictationWhenDeviceLocked = true,
                            sensitiveClipboard = true,
                            clipboardAutoClearSec = 30,
                            pillTripleTapQuickLock = true,
                            allowExternalAutomation = false
                        )
                    }
                }
                if (!settings.biometricLockEnabled && biometricAvailable) {
                    onVerifyBiometric({ applyFortress() }, { biometricNotice = it })
                } else {
                    applyFortress()
                }
            }

            PresetMonolithCard(
                modifier = Modifier.weight(1f),
                title = "Discreet",
                tagline = "Nano · 3h",
                icon = DzimbaIcons.AmbientWave,
                selected = activePreset == "discreet",
                accentColor = FlowColors.ZambeziMist
            ) {
                viewModel.updateSettings {
                    it.copy(
                        discreetBackgroundMode = true,
                        liveStreamingPreview = true
                    )
                }
            }
        }

        // Show compact System Health Quick-Fix bar ONLY when a permission or service needs attention
        val needsQuickFix = !hasMic || !hasOverlay || !a11yConnected || !batteryUnrestricted
        AnimatedVisibility(visible = needsQuickFix) {
            StoneCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HealthDotChip(
                        label = "Mic",
                        active = hasMic,
                        onClick = { if (hasMic) onRequestNotificationPermission() else onRequestMicPermission() }
                    )
                    HealthDotChip(
                        label = "Pill",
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
                    HealthDotChip(
                        label = "Injector",
                        active = a11yConnected,
                        onClick = { activeSheet = SettingsSheet.ACCESSIBILITY_UNLOCK }
                    )
                    HealthDotChip(
                        label = "Battery",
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
        }

        // Progressive Disclosure: Clean Single-Line Category Cards -> Modal Bottom Sheets
        val vaultSummary = buildString {
            append(if (settings.biometricLockEnabled) "Fingerprint · " else "Unlocked · ")
            append(if (settings.clipboardAutoClearSec > 0) "${settings.clipboardAutoClearSec}s clip" else "Clip off")
            if (settings.incognitoMode) append(" · Incognito")
        }
        CategorySheetRow(
            title = "Security & Privacy Vault",
            subtitle = vaultSummary,
            badge = if (settings.biometricLockEnabled) "Locked" else "AES-256",
            icon = DzimbaIcons.VaultShield,
            accentColor = if (settings.biometricLockEnabled) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
            onClick = {
                biometricNotice = null
                activeSheet = SettingsSheet.VAULT
            }
        )

        val isDiscreetRecording = (session as? FlowSessionState.Recording)?.isDiscreetMode == true
        val resolvedNano = ModelManager.selectDiscreetNanoVariant(settings.selectedModel, installedModels)
        CategorySheetRow(
            title = "Discreet Background Mode",
            subtitle = if (resolvedNano != null) {
                "Auto-Nano (450M) · Silent notif · Up to 3h stream"
            } else {
                "Sermons & lectures · Download Nano for real-time"
            },
            badge = when {
                isDiscreetRecording -> "Active"
                settings.discreetBackgroundMode -> "Nano"
                resolvedNano != null -> "Ready"
                else -> "Get Nano"
            },
            icon = DzimbaIcons.AmbientWave,
            accentColor = FlowColors.ZambeziMist,
            onClick = { activeSheet = SettingsSheet.DISCREET }
        )

        CategorySheetRow(
            title = "Floating Pill & Appearance",
            subtitle = "Size ${(settings.overlayScale * 100).toInt()}% · Active ${(settings.overlayOpacity * 100).toInt()}% · Ghost ${(settings.overlayIdleOpacity * 100).toInt()}%",
            badge = "${(settings.overlayScale * 100).toInt()}%",
            icon = DzimbaIcons.FloatingPill,
            accentColor = FlowColors.SoapstoneGold,
            onClick = { activeSheet = SettingsSheet.PILL }
        )

        val triggerBadge = when (settings.hardwareTriggerMode) {
            HardwareTriggerMode.DISABLED -> "Side Key"
            HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN -> "2× Vol−"
            HardwareTriggerMode.HOLD_VOL_DOWN_PTT -> "Hold Vol−"
            HardwareTriggerMode.HOLD_VOL_UP_PTT -> "Hold Vol+"
            HardwareTriggerMode.BOTH_VOLUME_KEYS -> "Vol+ & −"
        }
        CategorySheetRow(
            title = "S26 Keys, S Pen & Voice IME",
            subtitle = "Side Button, Volume PTT, Haptics & Automation",
            badge = triggerBadge,
            icon = DzimbaIcons.HardwareKey,
            accentColor = FlowColors.SoapstoneGold,
            onClick = { activeSheet = SettingsSheet.TRIGGERS }
        )

        CategorySheetRow(
            title = "Model Storage Vault",
            subtitle = if (hasSharedVault) "Internal storage > Models > Cohere" else "Private app folder (tap to persist)",
            badge = if (hasSharedVault) "Shared" else "Private",
            icon = DzimbaIcons.StorageVault,
            accentColor = if (hasSharedVault) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
            onClick = { activeSheet = SettingsSheet.STORAGE }
        )

        val coreGrantedCount = listOf(hasMic, hasSharedVault, hasOverlay, batteryUnrestricted).count { it }
        CategorySheetRow(
            title = "S26 Ultra Setup Wizard",
            subtitle = "Storage, Battery, Overlay, Mic & Accessibility checklist",
            badge = "$coreGrantedCount/4 Core",
            icon = DzimbaIcons.SetupCompass,
            accentColor = if (coreGrantedCount == 4) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
            onClick = onOpenSetupWizard
        )

        Spacer(Modifier.height(GoldenSpace.sm))
    }

    // Focused Bottom Sheet for whichever single category the user opened
    val sheet = activeSheet
    if (sheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = sheetState,
            containerColor = FlowColors.SurfaceCard,
            contentColor = FlowColors.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.sm),
                verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
            ) {
                ChevronFriezeDivider(height = 12.dp)
                when (sheet) {
                    SettingsSheet.VAULT -> VaultSheetContent(
                        settings = settings,
                        viewModel = viewModel,
                        vaultHardwareBacked = vaultHardwareBacked,
                        biometricAvailable = biometricAvailable,
                        biometricNotice = biometricNotice,
                        onSetNotice = { biometricNotice = it },
                        onVerifyBiometric = onVerifyBiometric,
                        onRequestPanicWipe = {
                            activeSheet = null
                            showPanicWipeDialog = true
                        },
                        onQuickLock = {
                            activeSheet = null
                            viewModel.quickLockVault()
                        }
                    )
                    SettingsSheet.DISCREET -> DiscreetSheetContent(
                        settings = settings,
                        isRecordingDiscreet = (session as? FlowSessionState.Recording)?.isDiscreetMode == true,
                        installedModels = installedModels,
                        downloads = downloads,
                        viewModel = viewModel,
                        onClose = { activeSheet = null }
                    )
                    SettingsSheet.PILL -> PillSheetContent(
                        settings = settings,
                        viewModel = viewModel
                    )
                    SettingsSheet.TRIGGERS -> TriggersSheetContent(
                        context = context,
                        settings = settings,
                        viewModel = viewModel
                    )
                    SettingsSheet.STORAGE -> StorageSheetContent(
                        context = context,
                        hasSharedVault = hasSharedVault
                    )
                    SettingsSheet.ACCESSIBILITY_UNLOCK -> AccessibilityUnlockSheetContent(
                        context = context,
                        a11yConnected = a11yConnected
                    )
                }
                Spacer(Modifier.height(GoldenSpace.md))
            }
        }
    }
}

@Composable
private fun ThemeModePillSwitcher(
    selected: AppThemeMode,
    onSelect: (AppThemeMode) -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(FlowColors.SurfaceCard)
            .border(1.dp, FlowColors.BorderSubtle, shape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(
            Triple(AppThemeMode.SYSTEM, Icons.Rounded.SettingsBrightness, "Auto"),
            Triple(AppThemeMode.DARK, Icons.Rounded.DarkMode, "Dark"),
            Triple(AppThemeMode.LIGHT, Icons.Rounded.LightMode, "Light")
        ).forEach { (mode, icon, label) ->
            val chosen = selected == mode
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (chosen) FlowColors.SoapstoneGold else FlowColors.SurfaceCard)
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (chosen) FlowColors.OnAccent else FlowColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                if (chosen) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = FlowColors.OnAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthDotChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(FlowColors.SurfaceElevated)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (active) FlowColors.MalachiteReady else FlowColors.TerracottaPulse)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = FlowColors.TextPrimary
        )
    }
}

@Composable
private fun VaultSheetContent(
    settings: FlowSettings,
    viewModel: FlowViewModel,
    vaultHardwareBacked: Boolean,
    biometricAvailable: Boolean,
    biometricNotice: String?,
    onSetNotice: (String?) -> Unit,
    onVerifyBiometric: (onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onRequestPanicWipe: () -> Unit,
    onQuickLock: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Security & Privacy Vault", style = MaterialTheme.typography.headlineSmall, color = FlowColors.TextPrimary)
        Text(
            text = if (vaultHardwareBacked) "StrongBox AES-256" else "AES-256",
            style = MaterialTheme.typography.labelSmall,
            color = FlowColors.MalachiteReady
        )
    }

    CompactToggleRow(
        title = "Fingerprint Vault Lock",
        checked = settings.biometricLockEnabled,
        onCheckedChange = { wantEnable ->
            onSetNotice(null)
            if (wantEnable && !biometricAvailable) {
                onSetNotice("Enroll a fingerprint or screen lock in Android Settings first.")
            } else {
                onVerifyBiometric(
                    { viewModel.updateSettings { it.copy(biometricLockEnabled = wantEnable) } },
                    { onSetNotice(it) }
                )
            }
        },
        icon = Icons.Rounded.Fingerprint,
        hint = "Protects transcripts, audio vault, dictionary & keys behind S26 Ultra ultrasonic fingerprint."
    )

    biometricNotice?.let {
        Text(it, style = MaterialTheme.typography.labelSmall, color = FlowColors.TerracottaPulse)
    }

    AnimatedVisibility(visible = settings.biometricLockEnabled) {
        SegmentedPillSelector(
            label = "Auto-Lock Timeout",
            options = listOf(0 to "Now", 60 to "1m", 300 to "5m", 900 to "15m"),
            selected = settings.biometricTimeoutSec,
            onSelect = { sec -> viewModel.updateSettings { it.copy(biometricTimeoutSec = sec) } }
        )
    }

    CompactToggleRow(
        title = "Screen Privacy (FLAG_SECURE)",
        checked = settings.screenPrivacyFlagSecure,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(screenPrivacyFlagSecure = v) } },
        icon = Icons.Rounded.ScreenshotMonitor,
        hint = "Blocks screenshots, screen recorders & blanks Recents thumbnail."
    )

    CompactToggleRow(
        title = "Zero-Retention Incognito",
        checked = settings.incognitoMode,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(incognitoMode = v) } },
        icon = Icons.Rounded.VisibilityOff,
        hint = "Never writes transcripts or audio to storage."
    )

    CompactToggleRow(
        title = "Block Mic When Locked",
        checked = settings.blockDictationWhenDeviceLocked,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(blockDictationWhenDeviceLocked = v) } },
        icon = Icons.Rounded.MicOff,
        hint = "Ignores hardware triggers while S26 Ultra keyguard is locked."
    )

    CompactToggleRow(
        title = "Private Clipboard Flag",
        checked = settings.sensitiveClipboard,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(sensitiveClipboard = v) } },
        icon = Icons.Rounded.Lock,
        hint = "Hides copied text from One UI clipboard preview popups."
    )

    SegmentedPillSelector(
        label = "Auto-Clear Clipboard",
        options = listOf(0 to "Off", 30 to "30s", 60 to "60s", 120 to "2m"),
        selected = settings.clipboardAutoClearSec,
        onSelect = { sec -> viewModel.updateSettings { it.copy(clipboardAutoClearSec = sec) } }
    )

    SegmentedPillSelector(
        label = "Auto-Shred Retention",
        options = listOf(0 to "Off", 1 to "24h", 7 to "7d", 30 to "30d"),
        selected = settings.autoShredDays,
        onSelect = { days -> viewModel.updateSettings { it.copy(autoShredDays = days) } }
    )

    CompactToggleRow(
        title = "Pill 3-Tap Quick Lock",
        checked = settings.pillTripleTapQuickLock,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(pillTripleTapQuickLock = v) } },
        icon = Icons.Rounded.TouchApp,
        hint = "Triple-tap the Floating Pill (or Quick Settings 'Cohere Lock') to lock vault, clear clipboard & unload RAM."
    )

    CompactToggleRow(
        title = "Allow External Broadcasts",
        checked = settings.allowExternalAutomation,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(allowExternalAutomation = v) } },
        icon = Icons.Rounded.Bolt,
        hint = "Off by default so third-party apps cannot silently trigger your mic."
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
    ) {
        OutlinedButton(onClick = onQuickLock, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Lock, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Quick Lock", color = FlowColors.SoapstoneGold)
        }
        OutlinedButton(onClick = onRequestPanicWipe, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.DeleteForever, null, tint = FlowColors.TerracottaPulse, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Panic Wipe", color = FlowColors.TerracottaPulse)
        }
    }
}

@Composable
private fun DiscreetSheetContent(
    settings: FlowSettings,
    isRecordingDiscreet: Boolean,
    installedModels: Set<CohereModelVariant>,
    downloads: Map<CohereModelVariant, com.cohere.flow.asr.ModelDownloadProgress>,
    viewModel: FlowViewModel,
    onClose: () -> Unit
) {
    val resolvedNano = ModelManager.selectDiscreetNanoVariant(settings.selectedModel, installedModels)
    val nanoDownload = downloads[CohereModelVariant.NANO_Q4]

    Text("Discreet Background Mode", style = MaterialTheme.typography.headlineSmall, color = FlowColors.TextPrimary)
    Text(
        text = "Built for long sermons, lectures, or meetings. Automatically routes to Cohere Transcribe 2.0 Nano (450M) for cool, real-time streaming up to 3 hours in <1 MB RAM — with a minimized silent notification, hidden pill, and muted chimes.",
        style = MaterialTheme.typography.bodySmall,
        color = FlowColors.TextSecondary
    )

    // Auto-Nano Real-Time Engine Card
    StoneCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (resolvedNano != null) FlowColors.MalachiteReady else FlowColors.SoapstoneGold)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (resolvedNano != null) "Real-Time Engine: ${resolvedNano.displayName}" else "Nano (450M) Recommended",
                    style = MaterialTheme.typography.titleSmall,
                    color = FlowColors.TextPrimary
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (resolvedNano != null) {
                "Even if 2B is your daily model, Discreet sessions automatically switch to Nano (450M) so continuous transcription stays instant and battery-light."
            } else {
                "Download Nano Q4 (~545 MB) so long Discreet sessions transcribe in real time with minimal battery drain."
            },
            style = MaterialTheme.typography.bodySmall,
            color = FlowColors.TextSecondary
        )
        if (resolvedNano == null) {
            Spacer(Modifier.height(GoldenSpace.sm))
            if (nanoDownload?.isDownloading == true) {
                LinearProgressIndicator(
                    progress = { nanoDownload.fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = FlowColors.SoapstoneGold,
                    trackColor = FlowColors.BgObsidian
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Downloading Nano Q4… ${(nanoDownload.fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.SunlitOchre
                )
            } else {
                OutlinedButton(
                    onClick = { viewModel.downloadModel(CohereModelVariant.NANO_Q4) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Download Nano Q4 (545 MB)", color = FlowColors.SoapstoneGold)
                }
            }
        }
    }

    CompactToggleRow(
        title = "Default to Discreet Mode",
        checked = settings.discreetBackgroundMode,
        onCheckedChange = { v -> viewModel.updateSettings { it.copy(discreetBackgroundMode = v) } },
        icon = DzimbaIcons.AmbientWave,
        hint = "Applies minimized silent notification, Nano 450M routing & auto-hidden pill whenever recording starts."
    )

    StoneCard(modifier = Modifier.fillMaxWidth()) {
        Text("Quick Settings & Home Widget", style = MaterialTheme.typography.titleSmall, color = FlowColors.SoapstoneGold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Add the 'Ambient Notes' Quick Settings tile or Home Screen widget to start/stop a silent Nano session in one tap.",
            style = MaterialTheme.typography.bodySmall,
            color = FlowColors.TextSecondary
        )
    }

    Button(
        onClick = {
            viewModel.toggleDiscreetSession()
            onClose()
        },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isRecordingDiscreet) FlowColors.TerracottaPulse else FlowColors.SoapstoneGold,
            contentColor = FlowColors.OnAccent
        )
    ) {
        Text(if (isRecordingDiscreet) "Stop & Save Ambient Notes" else "Start Discreet Nano Session")
    }
}

@Composable
private fun PillSheetContent(
    settings: FlowSettings,
    viewModel: FlowViewModel
) {
    Text("Floating Pill & Appearance", style = MaterialTheme.typography.headlineSmall, color = FlowColors.TextPrimary)

    // Live miniature pill preview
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

    SliderRow(
        label = "Pill Size",
        valueText = "${(settings.overlayScale * 100).toInt()}%",
        value = settings.overlayScale,
        range = 0.65f..1.50f,
        onValueChange = { v -> viewModel.updateSettings { it.copy(overlayScale = v) } }
    )

    SliderRow(
        label = "Active Opacity",
        valueText = "${(settings.overlayOpacity * 100).toInt()}%",
        value = settings.overlayOpacity,
        range = 0.25f..1.0f,
        icon = Icons.Rounded.Opacity,
        onValueChange = { v -> viewModel.updateSettings { it.copy(overlayOpacity = v) } }
    )

    SliderRow(
        label = "Idle Ghost Opacity",
        valueText = "${(settings.overlayIdleOpacity * 100).toInt()}%",
        value = settings.overlayIdleOpacity,
        range = 0.15f..1.0f,
        onValueChange = { v -> viewModel.updateSettings { it.copy(overlayIdleOpacity = v) } }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TriggersSheetContent(
    context: Context,
    settings: FlowSettings,
    viewModel: FlowViewModel
) {
    Text("S26 Keys, S Pen & Voice IME", style = MaterialTheme.typography.headlineSmall, color = FlowColors.TextPrimary)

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
                runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                    .onFailure { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
        ) { Text("Digital Assistant") }
        OutlinedButton(
            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } },
            modifier = Modifier.weight(1f)
        ) { Text("One UI Settings") }
    }

    Text("Volume Key Trigger", style = MaterialTheme.typography.labelSmall, color = FlowColors.TextSecondary)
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
                color = if (chosen) FlowColors.OnAccent else FlowColors.TextPrimary,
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
    ) {
        OutlinedButton(
            onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Rounded.Keyboard, null, Modifier.size(15.dp))
            Text(" Enable IME")
        }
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

@Composable
private fun StorageSheetContent(
    context: Context,
    hasSharedVault: Boolean
) {
    Text("Model Storage Vault", style = MaterialTheme.typography.headlineSmall, color = FlowColors.TextPrimary)
    Text(
        text = if (hasSharedVault) {
            "Models are stored in Internal storage > Models > Cohere and survive uninstalls and APK reinstalls automatically."
        } else {
            "Grant All Files Access so Cohere saves downloaded models to Internal storage > Models > Cohere instead of private app storage."
        },
        style = MaterialTheme.typography.bodySmall,
        color = FlowColors.TextSecondary
    )
    if (!hasSharedVault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Button(
            onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                    )
                }.onFailure {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
        ) { Text("Grant Models > Cohere Access") }
    }
}

@Composable
private fun AccessibilityUnlockSheetContent(
    context: Context,
    a11yConnected: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.LockOpen, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(GoldenSpace.sm))
        Text(
            text = if (a11yConnected) "Injector Connected" else "Unlock Sideload Accessibility",
            style = MaterialTheme.typography.headlineSmall,
            color = FlowColors.TextPrimary
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StepPill(Modifier.weight(1f), "1", "App Info")
        StepPill(Modifier.weight(1.25f), "2", "⋮ Allow restricted")
        StepPill(Modifier.weight(1f), "3", "Enable")
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
    ) {
        Button(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                )
            },
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
        ) { Text("1. App Info") }
        OutlinedButton(
            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            modifier = Modifier.weight(1f)
        ) { Text("2. Accessibility") }
    }
}

@Composable
private fun SegmentedPillSelector(
    label: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = FlowColors.TextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
        ) {
            options.forEach { (value, text) ->
                val chosen = selected == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(GoldenSpace.sm))
                        .background(if (chosen) FlowColors.SoapstoneGold else FlowColors.SurfaceElevated)
                        .clickable { onSelect(value) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                        color = if (chosen) FlowColors.OnAccent else FlowColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    icon: ImageVector? = null,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(label, style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
            }
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = FlowColors.SunlitOchre)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = FlowColors.SoapstoneGold,
                activeTrackColor = FlowColors.SoapstoneGold
            )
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
