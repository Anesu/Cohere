package com.cohere.flow.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.ExecutionBackend
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.asr.ModelFamily
import com.cohere.flow.asr.ModelPrecision
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.CompactToggleRow
import com.cohere.flow.ui.components.DisclosureSection
import com.cohere.flow.ui.components.DzimbaMotion
import com.cohere.flow.ui.components.SegmentedRamBar
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.components.StoneDotMeter
import com.cohere.flow.ui.components.monolithClickable
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

@Composable
fun ModelsScreen(viewModel: FlowViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val installed by viewModel.installedModels.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val engineState by viewModel.engineState.collectAsState()

    val hwInfo by viewModel.hardwareInfo.collectAsState()
    val modelStorageBytes by viewModel.modelStorageBytes.collectAsState()
    var selectedFamily by remember(settings.selectedModel) { mutableStateOf(settings.selectedModel.family) }
    var selectedPrecision by remember(settings.selectedModel) { mutableStateOf(settings.selectedModel.precision) }
    var migrating by remember { mutableStateOf(false) }

    val hasSharedAccess = viewModel.hasSharedStorageAccess()
    val canMigrate = viewModel.hasPrivateModelsToMigrate()

    val focusedVariant = remember(selectedFamily, selectedPrecision) {
        CohereModelVariant.entries.first { it.family == selectedFamily && it.precision == selectedPrecision }
    }
    val isInstalled = focusedVariant in installed
    val isSelectedActive = settings.selectedModel == focusedVariant
    val dl = downloads[focusedVariant]
    val usedMb = modelStorageBytes / (1024 * 1024)
    val familyTitle = when (selectedFamily) {
        ModelFamily.NANO_2_0 -> "Transcribe 2.0 Nano"
        ModelFamily.FULL_2_0 -> "Transcribe 2.0 2B"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
    ) {
        // Clean Serif Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Models",
                style = MaterialTheme.typography.headlineMedium,
                color = FlowColors.SoapstoneGold
            )
            Text(
                text = "${usedMb} MB · ${"%.0f".format(hwInfo.totalRamGb)} GB",
                style = MaterialTheme.typography.labelMedium,
                color = FlowColors.TextSecondary
            )
        }

        // Only surface Storage Vault banner if action is actually needed (missing permission or pending migration)
        AnimatedVisibility(
            visible = !hasSharedAccess || canMigrate,
            enter = expandVertically(DzimbaMotion.gentleSpring()) + fadeIn(),
            exit = shrinkVertically(DzimbaMotion.gentleSpring()) + fadeOut()
        ) {
            StoneCard(
                modifier = Modifier.fillMaxWidth(),
                highlighted = true,
                accentBorder = FlowColors.SoapstoneGold
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = FlowColors.SoapstoneGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(GoldenSpace.sm))
                        Column {
                            Text(
                                text = if (!hasSharedAccess) "Enable Persistent Vault" else "Move to Models > Cohere",
                                style = MaterialTheme.typography.titleSmall,
                                color = FlowColors.TextPrimary
                            )
                            Text(
                                text = "Internal storage > Models > Cohere",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlowColors.TextSecondary
                            )
                        }
                    }

                    if (!hasSharedAccess) {
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FlowColors.SoapstoneGold,
                                contentColor = FlowColors.OnAccent
                            )
                        ) { Text("Grant") }
                    } else {
                        OutlinedButton(
                            enabled = !migrating,
                            onClick = {
                                migrating = true
                                viewModel.migratePrivateModelsToSharedVault { migrating = false }
                            }
                        ) { Text(if (migrating) "Moving..." else "Migrate") }
                    }
                }
            }
        }

        // Visual 2-Monolith Family Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.md)
        ) {
            FamilyMonolithCard(
                modifier = Modifier.weight(1f),
                title = "Nano",
                params = "450M",
                speedDots = 5,
                accuracyDots = 4,
                selected = selectedFamily == ModelFamily.NANO_2_0,
                hasInstalled = installed.any { it.family == ModelFamily.NANO_2_0 },
                onClick = { selectedFamily = ModelFamily.NANO_2_0 }
            )
            FamilyMonolithCard(
                modifier = Modifier.weight(1f),
                title = "Flagship",
                params = "2B",
                speedDots = 3,
                accuracyDots = 5,
                selected = selectedFamily == ModelFamily.FULL_2_0,
                hasInstalled = installed.any { it.family == ModelFamily.FULL_2_0 },
                onClick = { selectedFamily = ModelFamily.FULL_2_0 }
            )
        }

        // Precision & Segmented 16GB RAM Plinth (with Granite Masonry texture — zero repeated badges!)
        StoneCard(
            modifier = Modifier.fillMaxWidth(),
            highlighted = isSelectedActive,
            withMasonry = true,
            accentBorder = FlowColors.SoapstoneGold
        ) {
            AnimatedContent(
                targetState = familyTitle,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "modelFamilyTitle"
            ) { title ->
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = FlowColors.TextPrimary
                )
            }

            Spacer(Modifier.height(GoldenSpace.md))

            // 3-Segment Precision Switcher with smooth color & tactile press
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(GoldenSpace.radiusMd))
                    .background(FlowColors.BgObsidian.copy(alpha = 0.85f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ModelPrecision.entries.forEach { prec ->
                    val chosen = selectedPrecision == prec
                    val variantForPrec = CohereModelVariant.entries.first { it.family == selectedFamily && it.precision == prec }
                    val installedHere = variantForPrec in installed
                    val label = when (prec) {
                        ModelPrecision.Q4F16 -> "Q4F16"
                        ModelPrecision.Q4 -> "Q4 ★"
                        ModelPrecision.FP32 -> "FP32"
                    }
                    val segBg by animateColorAsState(
                        targetValue = if (chosen) FlowColors.SurfacePlinth else Color.Transparent,
                        animationSpec = DzimbaMotion.colorSpec,
                        label = "precBg"
                    )
                    val segBorder by animateColorAsState(
                        targetValue = if (chosen) FlowColors.SoapstoneGold.copy(alpha = 0.72f) else Color.Transparent,
                        animationSpec = DzimbaMotion.colorSpec,
                        label = "precBorder"
                    )
                    val segText by animateColorAsState(
                        targetValue = if (chosen) FlowColors.SunlitOchre else FlowColors.TextSecondary,
                        animationSpec = DzimbaMotion.colorSpec,
                        label = "precText"
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .monolithClickable(pressedScale = 0.96f) { selectedPrecision = prec }
                            .clip(RoundedCornerShape(GoldenSpace.radiusSm))
                            .background(segBg)
                            .border(1.dp, segBorder, RoundedCornerShape(GoldenSpace.radiusSm))
                            .padding(vertical = GoldenSpace.sm),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (installedHere) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(FlowColors.MalachiteReady)
                            )
                            Spacer(Modifier.width(GoldenSpace.xs))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                            color = segText
                        )
                    }
                }
            }

            Spacer(Modifier.height(GoldenSpace.md))

            // Segmented 16 GB RAM Bar with smooth animated segment glide
            val totalRamMb = (hwInfo.totalRamGb * 1024f).coerceAtLeast(4096f)
            val ramFrac = (focusedVariant.approxRamMb / totalRamMb).coerceIn(0.06f, 0.95f)
            val memSpecText = "~${"%.1f".format(focusedVariant.approxRamMb / 1024f)} GB · Disk ~${if (focusedVariant.approxDiskMb >= 1000) "${"%.1f".format(focusedVariant.approxDiskMb / 1024f)} GB" else "${focusedVariant.approxDiskMb} MB"}"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("16GB RAM", style = MaterialTheme.typography.labelSmall, color = FlowColors.TextSecondary)
                AnimatedContent(
                    targetState = memSpecText,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "ramSpec"
                ) { spec ->
                    Text(spec, style = MaterialTheme.typography.labelSmall, color = FlowColors.SunlitOchre)
                }
            }
            Spacer(Modifier.height(GoldenSpace.xs))
            SegmentedRamBar(usedFraction = ramFrac)

            if (dl != null && dl.isDownloading) {
                Spacer(Modifier.height(GoldenSpace.md))
                LinearProgressIndicator(
                    progress = { dl.fraction },
                    color = FlowColors.SoapstoneGold,
                    trackColor = FlowColors.BgObsidian,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(Modifier.height(GoldenSpace.xs))
                val mbDone = dl.bytesDownloaded / (1024 * 1024)
                val mbTot = dl.totalBytes / (1024 * 1024)
                val spd = dl.speedBytesPerSec / (1024f * 1024f)
                Text(
                    text = "$mbDone / $mbTot MB · ${"%.1f".format(spd)} MB/s",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.SunlitOchre
                )
            } else if (dl?.error != null) {
                Spacer(Modifier.height(GoldenSpace.sm))
                Text(dl.error, style = MaterialTheme.typography.labelSmall, color = FlowColors.TerracottaPulse)
            }

            Spacer(Modifier.height(GoldenSpace.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    dl?.isDownloading == true -> {
                        OutlinedButton(
                            onClick = { viewModel.cancelDownload(focusedVariant) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) { Text("Cancel") }
                    }
                    isInstalled -> {
                        val btnBg by animateColorAsState(
                            targetValue = if (isSelectedActive) FlowColors.MalachiteDeep else FlowColors.SoapstoneGold,
                            animationSpec = DzimbaMotion.colorSpec,
                            label = "activateBtnBg"
                        )
                        val btnFg by animateColorAsState(
                            targetValue = if (isSelectedActive) FlowColors.TextPrimary else FlowColors.OnAccent,
                            animationSpec = DzimbaMotion.colorSpec,
                            label = "activateBtnFg"
                        )
                        Button(
                            onClick = { viewModel.selectAndLoadModel(focusedVariant) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = btnBg,
                                contentColor = btnFg
                            )
                        ) {
                            Text(if (isSelectedActive) "Active · Reload" else "Activate")
                        }
                        IconButton(onClick = { viewModel.deleteModel(focusedVariant) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextSecondary)
                        }
                    }
                    else -> {
                        Button(
                            onClick = { viewModel.downloadModel(focusedVariant) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FlowColors.SoapstoneGold,
                                contentColor = FlowColors.OnAccent
                            )
                        ) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(GoldenSpace.sm))
                            Text("Download")
                        }
                    }
                }
            }
        }

        // Progressive Disclosure: Engine & Hardware + Cloud / vLLM grouped cleanly
        Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)) {
        val engineBadge = when (engineState) {
            is CohereOnnxEngine.EngineState.Ready -> "Warm"
            is CohereOnnxEngine.EngineState.Loading -> "Loading"
            else -> "${settings.intraOpThreads}T · ${settings.executionBackend.id.uppercase()}"
        }
        DisclosureSection(
            title = "Engine & Hardware",
            badge = engineBadge,
            icon = Icons.Rounded.Tune
        ) {
            CompactToggleRow(
                title = "Keep Warm in RAM",
                checked = settings.keepModelWarmInRam,
                onCheckedChange = { enabled ->
                    viewModel.updateSettings { it.copy(keepModelWarmInRam = enabled) }
                    if (!enabled) viewModel.unloadModel()
                },
                icon = Icons.Rounded.Memory,
                hint = "Keeps encoder & decoder hot in 16 GB RAM for instant trigger."
            )

            if (engineState is CohereOnnxEngine.EngineState.Ready) {
                OutlinedButton(
                    onClick = { viewModel.unloadModel() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Release Warm RAM") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("CPU Threads", style = MaterialTheme.typography.bodyMedium)
                Text("${settings.intraOpThreads}", style = MaterialTheme.typography.labelMedium, color = FlowColors.SoapstoneGold)
            }
            Slider(
                value = settings.intraOpThreads.toFloat(),
                onValueChange = { v -> viewModel.updateSettings { it.copy(intraOpThreads = v.toInt()) } },
                valueRange = 2f..8f,
                steps = 5,
                colors = SliderDefaults.colors(
                    thumbColor = FlowColors.SoapstoneGold,
                    activeTrackColor = FlowColors.SoapstoneGold
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                ExecutionBackend.entries.forEach { ep ->
                    val chosen = settings.executionBackend == ep
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(GoldenSpace.sm))
                            .background(if (chosen) FlowColors.SurfacePlinth else FlowColors.BgObsidian)
                            .border(1.dp, if (chosen) FlowColors.SoapstoneGold else FlowColors.BorderSubtle, RoundedCornerShape(GoldenSpace.sm))
                            .clickable { viewModel.updateSettings { it.copy(executionBackend = ep) } }
                            .padding(vertical = GoldenSpace.sm),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ep.id.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (chosen) FlowColors.SunlitOchre else FlowColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Progressive Disclosure: Cloud / vLLM Backend
        DisclosureSection(
            title = "Cloud / vLLM Backend",
            badge = when (settings.inferenceProvider) {
                InferenceProvider.ON_DEVICE -> "Local"
                InferenceProvider.COHERE_API -> "API"
                InferenceProvider.CUSTOM_VLLM -> "vLLM"
            },
            icon = Icons.Rounded.CloudQueue
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                InferenceProvider.entries.forEach { provider ->
                    val chosen = settings.inferenceProvider == provider
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(GoldenSpace.sm))
                            .background(if (chosen) FlowColors.SurfacePlinth else FlowColors.BgObsidian)
                            .border(1.dp, if (chosen) FlowColors.SoapstoneGold else FlowColors.BorderSubtle, RoundedCornerShape(GoldenSpace.sm))
                            .clickable { viewModel.updateSettings { it.copy(inferenceProvider = provider) } }
                            .padding(vertical = GoldenSpace.sm),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = when (provider) {
                                InferenceProvider.ON_DEVICE -> "Local"
                                InferenceProvider.COHERE_API -> "API"
                                InferenceProvider.CUSTOM_VLLM -> "vLLM"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (chosen) FlowColors.SunlitOchre else FlowColors.TextSecondary
                        )
                    }
                }
            }
            if (settings.inferenceProvider != InferenceProvider.ON_DEVICE) {
                OutlinedTextField(
                    value = settings.remoteEndpointUrl,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(remoteEndpointUrl = v) } },
                    label = { Text("Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = settings.remoteApiKey,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(remoteApiKey = v) } },
                    label = { Text("API Key (AES-256 Vaulted)") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = settings.remoteModelName,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(remoteModelName = v) } },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        }

        Spacer(Modifier.height(GoldenSpace.sm))
    }
}

@Composable
private fun FamilyMonolithCard(
    modifier: Modifier,
    title: String,
    params: String,
    speedDots: Int,
    accuracyDots: Int,
    selected: Boolean,
    hasInstalled: Boolean,
    onClick: () -> Unit
) {
    StoneCard(
        modifier = modifier,
        highlighted = selected,
        accentBorder = FlowColors.SoapstoneGold,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) FlowColors.SunlitOchre else FlowColors.TextPrimary
            )
            if (hasInstalled) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(FlowColors.MalachiteReady)
                )
            }
        }
        Text(
            text = params,
            style = MaterialTheme.typography.headlineSmall,
            color = FlowColors.TextPrimary
        )
        Spacer(Modifier.height(GoldenSpace.sm))
        StoneDotMeter("Speed", speedDots, color = FlowColors.MalachiteReady)
        Spacer(Modifier.height(4.dp))
        StoneDotMeter("Accuracy", accuracyDots, color = FlowColors.SoapstoneGold)
    }
}
