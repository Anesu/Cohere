package com.cohere.flow.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.CohereLanguage
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.service.FlowSessionState
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.theme.FlowColors
import kotlin.math.max

@Composable
fun StudioScreen(
    viewModel: FlowViewModel,
    onNavigateToModels: () -> Unit,
    onNavigateToIntegrations: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val telemetry by viewModel.audioTelemetry.collectAsState()
    val engineState by viewModel.engineState.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val wordsToday by viewModel.wordsToday.collectAsState()
    val totalWords by viewModel.totalWords.collectAsState()
    val totalAudioMs by viewModel.totalAudioMs.collectAsState()
    val autoLearn by viewModel.autoLearnSuggestion.collectAsState()

    val hwInfo = remember { viewModel.readHardwareInfo(context) }

    var sandboxText by remember { mutableStateOf("") }
    var lastDictatedChunk by remember { mutableStateOf("") }
    var showLangMenu by remember { mutableStateOf(false) }

    // Wire live in-app sandbox insertion callback
    DisposableEffect(Unit) {
        CohereFlowApp.instance.coordinator.studioPadCallback = { inserted ->
            lastDictatedChunk = inserted
            sandboxText = if (sandboxText.isBlank()) inserted else "$sandboxText $inserted"
        }
        onDispose {
            CohereFlowApp.instance.coordinator.studioPadCallback = null
        }
    }

    val isRecording = session is FlowSessionState.Recording
    val isTranscribing = session is FlowSessionState.Transcribing
    val isCommand = (session as? FlowSessionState.Recording)?.isCommandMode == true
    val avgWpm = if (totalAudioMs > 2000L) ((totalWords * 60_000L) / totalAudioMs).toInt().coerceIn(40, 260) else 155
    val minutesSaved = max(0, ((totalWords / 40.0) - (totalWords / max(100, avgWpm).toDouble())).toInt())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Cohere Flow",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = FlowColors.TextPrimary
                )
                Text(
                    text = "${hwInfo.modelName} • ${"%.0f".format(hwInfo.totalRamGb)} GB RAM • ${"%.0f".format(hwInfo.totalStorageGb)} GB",
                    style = MaterialTheme.typography.labelMedium,
                    color = FlowColors.TextSecondary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(FlowColors.SurfaceElevated)
                    .border(1.dp, FlowColors.EmeraldPrimary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .clickable { onNavigateToModels() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = FlowColors.EmeraldPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = settings.selectedModel.family.paramCount + " " + settings.selectedModel.precision.label.substringBefore(" "),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = FlowColors.EmeraldPrimary
                    )
                }
            }
        }

        // Engine Status / Quick Action Banner
        val modelInstalled = settings.selectedModel in installedModels
        if (!modelInstalled) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1F1629)),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Download Cohere Transcribe 2",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = FlowColors.TextPrimary
                        )
                        Text(
                            text = "Get Nano (545 MB) for instant speed or 2B (2.3 GB) for S26 Ultra flagship accuracy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = FlowColors.TextSecondary
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = onNavigateToModels) { Text("Models") }
                }
            }
        }

        // Hero Live Dictation Orb & Waveform Card
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            if (isCommand) FlowColors.VioletCommand else FlowColors.EmeraldPrimary.copy(alpha = 0.55f),
                            FlowColors.BorderSubtle
                        )
                    ),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Engine residency badge
                val engineLabel = when (val st = engineState) {
                    is CohereOnnxEngine.EngineState.Ready -> "Warm in RAM • ${st.variant.displayName} (${st.loadTimeMs}ms load)"
                    is CohereOnnxEngine.EngineState.Loading -> st.message
                    is CohereOnnxEngine.EngineState.Error -> st.message
                    CohereOnnxEngine.EngineState.Unloaded -> "On-device ready • Tap mic or Side Button to dictate"
                }
                Text(
                    text = engineLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (engineState is CohereOnnxEngine.EngineState.Ready) FlowColors.EmeraldPrimary else FlowColors.TextSecondary
                )

                Spacer(Modifier.height(16.dp))

                // Live 16-bar animated waveform
                WaveformVisualizer(
                    bars = if (isRecording) telemetry.bars else List(16) { 0.12f },
                    accentColor = when {
                        isCommand -> FlowColors.VioletCommand
                        isRecording -> FlowColors.EmeraldPrimary
                        isTranscribing -> FlowColors.SkyWhisper
                        else -> FlowColors.BorderSubtle
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                )

                Spacer(Modifier.height(18.dp))

                // Primary Mic & Command Mode Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Command Mode Spark Button
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(FlowColors.VioletCommand.copy(alpha = 0.16f))
                            .border(1.dp, FlowColors.VioletCommand.copy(alpha = 0.5f), CircleShape)
                            .clickable { viewModel.toggleDictation(commandMode = true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Command Mode",
                            tint = FlowColors.VioletCommand
                        )
                    }

                    // Main Dictate Button
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = if (isRecording) {
                                        listOf(FlowColors.RoseRecording, Color(0xFF9F1239))
                                    } else {
                                        listOf(FlowColors.EmeraldPrimary, FlowColors.EmeraldDeep)
                                    }
                                )
                            )
                            .clickable { viewModel.toggleDictation(commandMode = false) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = "Dictate",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Toggle Floating Bubble Over-the-Top
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(FlowColors.SkyWhisper.copy(alpha = 0.15f))
                            .border(1.dp, FlowColors.SkyWhisper.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                if (!FlowEngineService.isRunning) {
                                    viewModel.startKeepWarmService(context)
                                } else {
                                    FlowEngineService.toggleOverlay(context)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Toggle Floating Overlay",
                            tint = FlowColors.SkyWhisper
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                val statusMsg = when (val s = session) {
                    is FlowSessionState.Recording -> {
                        val secs = telemetry.elapsedMs / 1000
                        val tag = if (s.isCommandMode) "Command Mode" else if (s.isWhisperMode) "Whisper Mode" else "Listening"
                        "$tag • ${secs / 60}:${"%02d".format(secs % 60)} — tap stop to insert"
                    }
                    is FlowSessionState.Transcribing -> s.statusText
                    is FlowSessionState.Completed ->
                        "Inserted to ${s.deliveredToApp} in ${s.latencyMs}ms (${"%.1f".format(s.rtfx)}x real-time) • ${s.appliedStyle.displayName}"
                    is FlowSessionState.Error -> s.message
                    FlowSessionState.Idle -> "Tap mic to dictate • Tap ✦ for Voice Command • Tap wave for Floating Bubble"
                }
                Text(
                    text = statusMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (session is FlowSessionState.Error) FlowColors.RoseRecording else FlowColors.TextSecondary
                )
            }
        }

        // Quick Control Chips (Clean/Verbatim, Whisper Mode, Language, Integrations)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = settings.transcriptMode == TranscriptMode.CLEAN,
                onClick = {
                    val next = if (settings.transcriptMode == TranscriptMode.CLEAN) TranscriptMode.VERBATIM else TranscriptMode.CLEAN
                    viewModel.updateSettings { it.copy(transcriptMode = next) }
                },
                label = { Text(if (settings.transcriptMode == TranscriptMode.CLEAN) "Mode: Clean" else "Mode: Verbatim") },
                leadingIcon = { Icon(Icons.Rounded.Bolt, null, Modifier.size(16.dp)) }
            )

            FilterChip(
                selected = settings.whisperMode,
                onClick = { viewModel.updateSettings { it.copy(whisperMode = !it.whisperMode) } },
                label = { Text("Whisper Mode") },
                leadingIcon = { Icon(Icons.Rounded.Hearing, null, Modifier.size(16.dp)) }
            )

            Box {
                FilterChip(
                    selected = settings.language != CohereLanguage.AUTO,
                    onClick = { showLangMenu = true },
                    label = { Text(settings.language.code?.uppercase() ?: "Auto (14 Langs)") },
                    leadingIcon = { Icon(Icons.Rounded.Language, null, Modifier.size(16.dp)) }
                )
                DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                    CohereLanguage.entries.forEach { lang ->
                        DropdownMenuItem(
                            text = { Text(lang.displayName) },
                            onClick = {
                                viewModel.updateSettings { it.copy(language = lang) }
                                showLangMenu = false
                            }
                        )
                    }
                }
            }

            FilterChip(
                selected = FlowEngineService.isOverlayVisible,
                onClick = { onNavigateToIntegrations() },
                label = { Text("S26 Ultra Setup") }
            )
        }

        // Analytics Metrics Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricTile(Modifier.weight(1f), "$wordsToday", "Words Today", FlowColors.EmeraldPrimary)
            MetricTile(Modifier.weight(1f), "$avgWpm", "Est. WPM", FlowColors.SkyWhisper)
            MetricTile(Modifier.weight(1f), "${minutesSaved}m", "Time Saved", FlowColors.AmberSpeed)
        }

        // Interactive Dictation Sandbox Pad (supports Auto-Learn Dictionary!)
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Live Dictation Scratchpad",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row {
                        IconButton(onClick = { if (sandboxText.isNotBlank()) viewModel.copyText(sandboxText) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                        }
                        TextButton(onClick = { sandboxText = "" }) { Text("Clear") }
                    }
                }
                OutlinedTextField(
                    value = sandboxText,
                    onValueChange = { updated ->
                        sandboxText = updated
                        if (lastDictatedChunk.isNotBlank()) {
                            viewModel.checkAutoLearn(lastDictatedChunk, updated)
                        }
                    },
                    placeholder = { Text("Speak naturally: try \"Let's meet at 2, actually 3, bullet point bring charger, bullet point test S26 Ultra\"") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp),
                    shape = RoundedCornerShape(14.dp)
                )

                // Auto-Learn Dictionary Suggestion Banner
                autoLearn?.let { (spoken, corrected) ->
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(FlowColors.EmeraldDeep.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Learn \"$spoken\" → \"$corrected\"?",
                            style = MaterialTheme.typography.bodySmall,
                            color = FlowColors.TextPrimary
                        )
                        Row {
                            TextButton(onClick = { viewModel.dismissAutoLearn() }) { Text("Ignore") }
                            Button(
                                onClick = { viewModel.addDictionaryRule(spoken, corrected, autoLearned = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.EmeraldPrimary)
                            ) { Text("Save") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformVisualizer(
    bars: List<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val count = bars.size.coerceAtLeast(1)
        val totalWidth = size.width
        val slotW = totalWidth / count
        val barW = (slotW * 0.52f).coerceIn(6f, 18f)
        val centerY = size.height / 2f

        for (i in 0 until count) {
            val amp = bars[i].coerceIn(0.08f, 1f)
            val barH = max(8f, size.height * amp * 0.92f)
            val x = i * slotW + (slotW - barW) / 2f
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

@Composable
private fun MetricTile(modifier: Modifier, value: String, label: String, color: Color) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = FlowColors.TextSecondary
            )
        }
    }
}
