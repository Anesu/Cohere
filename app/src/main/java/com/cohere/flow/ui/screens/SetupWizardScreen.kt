package com.cohere.flow.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.DzimbaIcons
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.components.ZimbabweBirdCrest
import com.cohere.flow.ui.components.graniteMasonryBackground
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

private data class SetupPermissionItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val granted: Boolean,
    val icon: ImageVector,
    val optional: Boolean = false,
    val onGrant: () -> Unit
)

/**
 * Upfront Galaxy S26 Ultra Setup Wizard.
 *
 * Guides the user cleanly through all core permissions on startup (and re-openable from Settings):
 * 1. Microphone & Notifications (Runtime)
 * 2. All Files Storage -> `Internal storage > Models > Cohere` persistent model vault
 * 3. Draw Over Other Apps -> Floating Monolith Pill
 * 4. Unrestricted Battery -> Keeps warm 16 GB RAM models & 3-hour Ambient Nano alive
 * 5. Accessibility Injector (Optional) -> Direct cursor insertion & hardware triggers (with sideload unlock guide)
 * + Instant detection of existing models in `Models > Cohere` or 1-tap Nano Q4 fast start.
 */
@Composable
fun SetupWizardScreen(
    viewModel: FlowViewModel,
    resumeTick: Int,
    onRequestCoreRuntimePermissions: () -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val installedModels by viewModel.installedModels.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val a11yConnected by FlowAccessibilityService.isConnected.collectAsState()

    // Re-evaluate Android system permissions every time Activity resumes from System Settings
    val hasMic = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val hasNotifications = remember(resumeTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val hasRuntimeCore = hasMic && hasNotifications

    val hasAllFilesStorage = remember(resumeTick) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    }
    val hasOverlay = remember(resumeTick) {
        Settings.canDrawOverlays(context)
    }
    val hasUnrestrictedBattery = remember(resumeTick) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var expandA11yHelper by remember { mutableStateOf(false) }

    val coreItems = listOf(
        SetupPermissionItem(
            id = "runtime",
            title = "Microphone & Notifications",
            subtitle = "Voice capture & silent Ambient Notes service",
            granted = hasRuntimeCore,
            icon = DzimbaIcons.Studio,
            onGrant = onRequestCoreRuntimePermissions
        ),
        SetupPermissionItem(
            id = "storage",
            title = "Model Storage (Models > Cohere)",
            subtitle = "Keeps downloaded models across uninstalls & updates",
            granted = hasAllFilesStorage,
            icon = DzimbaIcons.StorageVault,
            onGrant = { openAllFilesAccessSettings(context) }
        ),
        SetupPermissionItem(
            id = "overlay",
            title = "Draw Over Other Apps",
            subtitle = "Floating Monolith Pill over any app on S26 Ultra",
            granted = hasOverlay,
            icon = DzimbaIcons.FloatingPill,
            onGrant = { openOverlayPermissionSettings(context) }
        ),
        SetupPermissionItem(
            id = "battery",
            title = "Unrestricted Battery Use",
            subtitle = "Prevents One UI from stopping 3h Ambient Nano sessions",
            granted = hasUnrestrictedBattery,
            icon = Icons.Rounded.BatteryChargingFull,
            onGrant = { openBatteryOptimizationSettings(context) }
        )
    )

    val grantedCoreCount = coreItems.count { it.granted }
    val allCoreGranted = grantedCoreCount == coreItems.size
    val nextPendingItem = coreItems.firstOrNull { !it.granted }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowColors.BgObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Scrollable setup body
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
            verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
        ) {
            // Top bar: Hungwe Crest + Skip action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ZimbabweBirdCrest()
                    Spacer(Modifier.width(GoldenSpace.sm))
                    Column {
                        Text(
                            text = "S26 ULTRA SETUP",
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowColors.SoapstoneGold
                        )
                        Text(
                            text = "Cohere",
                            style = MaterialTheme.typography.headlineMedium,
                            color = FlowColors.TextPrimary
                        )
                    }
                }

                TextButton(onClick = onFinish) {
                    Text(
                        text = if (allCoreGranted) "Done" else "Skip",
                        color = FlowColors.TextSecondary
                    )
                }
            }

            // Monolith Hero Progress Card
            val heroShape = RoundedCornerShape(20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .graniteMasonryBackground()
                    .border(
                        1.dp,
                        if (allCoreGranted) FlowColors.MalachiteReady.copy(alpha = 0.65f) else FlowColors.BorderGold.copy(alpha = 0.55f),
                        heroShape
                    )
                    .padding(GoldenSpace.md),
                verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                ChevronFriezeDivider(height = 14.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (allCoreGranted) "All Core Permissions Ready" else "Configure Once, Dictate Anywhere",
                        style = MaterialTheme.typography.titleMedium,
                        color = FlowColors.TextPrimary
                    )
                    Text(
                        text = "$grantedCoreCount / ${coreItems.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (allCoreGranted) FlowColors.MalachiteReady else FlowColors.SoapstoneGold
                    )
                }

                LinearProgressIndicator(
                    progress = { grantedCoreCount.toFloat() / coreItems.size.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (allCoreGranted) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
                    trackColor = FlowColors.SurfaceElevated
                )

                Text(
                    text = "Grant storage, overlay, battery, and microphone upfront so Cohere runs seamlessly across every app and 3-hour Ambient Nano sessions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )
            }

            // Core 4 Permission Checklist Cards
            coreItems.forEachIndexed { idx, item ->
                SetupPermissionRow(
                    index = idx + 1,
                    item = item,
                    highlighted = nextPendingItem?.id == item.id
                )
            }

            // Optional #5: Direct Text Injector (Accessibility) with Sideload Unlock Helper
            val a11yShape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(a11yShape)
                    .background(FlowColors.SurfaceCard)
                    .border(
                        1.dp,
                        if (a11yConnected) FlowColors.MalachiteReady.copy(alpha = 0.5f) else FlowColors.BorderSubtle,
                        a11yShape
                    )
                    .clickable { expandA11yHelper = !expandA11yHelper }
                    .padding(horizontal = GoldenSpace.md, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (a11yConnected) FlowColors.MalachiteReady.copy(alpha = 0.16f)
                                else FlowColors.SurfaceElevated
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (a11yConnected) Icons.Rounded.Check else DzimbaIcons.HardwareKey,
                            contentDescription = null,
                            tint = if (a11yConnected) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(GoldenSpace.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Direct Text Injector",
                                style = MaterialTheme.typography.titleSmall,
                                color = FlowColors.TextPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (a11yConnected) "ACTIVE" else "OPTIONAL",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (a11yConnected) FlowColors.MalachiteReady else FlowColors.TextMuted
                            )
                        }
                        Text(
                            text = "Types at your cursor in any app & enables Volume/Side triggers",
                            style = MaterialTheme.typography.bodySmall,
                            color = FlowColors.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = FlowColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = expandA11yHelper && !a11yConnected) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.LockOpen, null, tint = FlowColors.SoapstoneGold, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Sideloaded APK? Open App Info → tap ⋮ (top right) → Allow restricted settings → then enable Cohere in Accessibility.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FlowColors.TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("1. App Info", color = FlowColors.SoapstoneGold)
                            }
                            Button(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FlowColors.SoapstoneGold,
                                    contentColor = FlowColors.OnAccent
                                )
                            ) {
                                Text("2. Accessibility")
                            }
                        }
                    }
                }
            }

            // Smart Model Vault Check / Quick Nano Download Card
            val nanoDownload = downloads[CohereModelVariant.NANO_Q4]
            StoneCard(modifier = Modifier.fillMaxWidth()) {
                if (installedModels.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(FlowColors.MalachiteReady)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Found ${installedModels.size} model${if (installedModels.size > 1) "s" else ""} in Models > Cohere",
                            style = MaterialTheme.typography.titleSmall,
                            color = FlowColors.MalachiteReady
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = installedModels.joinToString(" · ") { it.displayName },
                        style = MaterialTheme.typography.bodySmall,
                        color = FlowColors.TextSecondary
                    )
                } else {
                    Text(
                        text = "Quick Start: Transcribe 2.0 Nano (450M)",
                        style = MaterialTheme.typography.titleSmall,
                        color = FlowColors.SoapstoneGold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (hasAllFilesStorage) {
                            "Saves to Internal storage > Models > Cohere (~545 MB) — powers instant dictation & 3-hour Discreet mode."
                        } else {
                            "Grant Model Storage above first so Nano saves to Internal storage > Models > Cohere."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = FlowColors.TextSecondary
                    )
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

            Spacer(Modifier.height(GoldenSpace.sm))
        }

        // Fixed Bottom Primary Action Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(FlowColors.SurfaceCard)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(FlowColors.BorderSubtle)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md)
            ) {
                if (nextPendingItem != null) {
                    Button(
                        onClick = nextPendingItem.onGrant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlowColors.SoapstoneGold,
                            contentColor = FlowColors.OnAccent
                        )
                    ) {
                        Text(
                            text = "Grant: ${nextPendingItem.title}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Button(
                        onClick = onFinish,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FlowColors.MalachiteReady,
                            contentColor = FlowColors.OnAccent
                        )
                    ) {
                        Text(
                            text = "Enter Cohere Studio",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupPermissionRow(
    index: Int,
    item: SetupPermissionItem,
    highlighted: Boolean
) {
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when {
        item.granted -> FlowColors.MalachiteReady.copy(alpha = 0.55f)
        highlighted -> FlowColors.SoapstoneGold.copy(alpha = 0.85f)
        else -> FlowColors.BorderSubtle
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted && !item.granted) FlowColors.SurfaceElevated else FlowColors.SurfaceCard)
            .border(if (highlighted && !item.granted) 1.4.dp else 1.dp, borderColor, shape)
            .clickable { if (!item.granted) item.onGrant() }
            .padding(horizontal = GoldenSpace.md, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (item.granted) FlowColors.MalachiteReady.copy(alpha = 0.16f)
                    else FlowColors.SoapstoneGold.copy(alpha = 0.14f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (item.granted) Icons.Rounded.Check else item.icon,
                contentDescription = null,
                tint = if (item.granted) FlowColors.MalachiteReady else FlowColors.SoapstoneGold,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(GoldenSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$index. ${item.title}",
                style = MaterialTheme.typography.titleSmall,
                color = FlowColors.TextPrimary
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
        }
        Spacer(Modifier.width(GoldenSpace.sm))
        Text(
            text = if (item.granted) "Granted" else "Allow",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (item.granted) FlowColors.MalachiteReady else FlowColors.SoapstoneGold
        )
    }
}

private fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}

private fun openOverlayPermissionSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
        )
    }
}

private fun openBatteryOptimizationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        )
    }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
