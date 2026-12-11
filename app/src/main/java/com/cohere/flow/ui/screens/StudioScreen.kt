package com.cohere.flow.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.DisclosureSection
import com.cohere.flow.ui.components.MbiraWaveform
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.components.ZimbabweBirdCrest
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace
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

    var sandboxText by remember { mutableStateOf("") }
    var lastDictatedChunk by remember { mutableStateOf("") }
    var scratchpadExpanded by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        CohereFlowApp.instance.coordinator.studioPadCallback = { inserted ->
            lastDictatedChunk = inserted
            sandboxText = if (sandboxText.isBlank()) inserted else "$sandboxText $inserted"
            scratchpadExpanded = true
        }
        onDispose {
            CohereFlowApp.instance.coordinator.studioPadCallback = null
        }
    }

    val isRecording = session is FlowSessionState.Recording
    val isTranscribing = session is FlowSessionState.Transcribing
    val isCommand = (session as? FlowSessionState.Recording)?.isCommandMode == true
    val modelInstalled = settings.selectedModel in installedModels
    val isModelWarm = engineState is CohereOnnxEngine.EngineState.Ready

    val avgWpm = if (totalAudioMs > 2000L) ((totalWords * 60_000L) / totalAudioMs).toInt().coerceIn(40, 260) else 155
    val minutesSaved = max(0, ((totalWords / 40.0) - (totalWords / max(100, avgWpm).toDouble())).toInt())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
    ) {
        // Minimal Architectural Header: Hungwe Bird Crest + Serif Wordmark + Live Model Stone Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZimbabweBirdCrest()
                Spacer(Modifier.width(GoldenSpace.sm))
                Column {
                    Text(
                        text = "Cohere Flow",
                        style = MaterialTheme.typography.headlineMedium,
                        color = FlowColors.TextPrimary
                    )
                    Text(
                        text = "DZIMBA · TRANSCRIBE 2",
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.SoapstoneGold.copy(alpha = 0.78f)
                    )
                }
            }

            // Single visual status pill (Malachite = warm in RAM, Gold = installed, Terracotta = needs download)
            val statusDotColor = when {
                !modelInstalled -> FlowColors.TerracottaPulse
                isModelWarm -> FlowColors.MalachiteReady
                else -> FlowColors.SoapstoneGold
            }
            val pillLabel = if (!modelInstalled) {
                "Get Model"
            } else {
                settings.selectedModel.family.paramCount
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(21.dp))
                    .background(FlowColors.SurfaceCard)
                    .border(1.dp, statusDotColor.copy(alpha = 0.55f), RoundedCornerShape(21.dp))
                    .clickable { onNavigateToModels() }
                    .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Spacer(Modifier.width(GoldenSpace.sm))
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = FlowColors.TextPrimary
                )
            }
        }

        // Golden Focal Sanctuary — Calm Breathing Space + Conical Rings + 89dp/55dp Golden Orbs + Mbira Wave
        StoneCard(
            modifier = Modifier.fillMaxWidth(),
            highlighted = isRecording || isTranscribing,
            accentBorder = if (isCommand) FlowColors.MbiraViolet else FlowColors.SoapstoneGold
        ) {
            ChevronFriezeDivider(
                color = if (isRecording) {
                    FlowColors.SoapstoneGold.copy(alpha = 0.75f)
                } else {
                    FlowColors.BorderGold.copy(alpha = 0.55f)
                }
            )

            Spacer(Modifier.height(GoldenSpace.lg))

            // Conical Tower Concentric Rings + Golden-Proportioned Controls (55dp — 89dp — 55dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp),
                contentAlignment = Alignment.Center
            ) {
                val ringAccent = when {
                    isCommand -> FlowColors.MbiraViolet
                    isRecording -> FlowColors.TerracottaPulse
                    isTranscribing -> FlowColors.ZambeziMist
                    else -> FlowColors.SoapstoneGold
                }
                val livePulse = if (isRecording) (telemetry.rms * 24f).coerceIn(0f, 18f) else 0f

                // Concentric Great Enclosure rings spaced by phi
                Canvas(modifier = Modifier.size(144.dp)) {
                    val r1 = (size.minDimension * 0.34f) + livePulse * 0.6f
                    val r2 = (r1 * 1.32f) + livePulse
                    drawCircle(
                        color = ringAccent.copy(alpha = if (isRecording) 0.30f else 0.14f),
                        radius = r2,
                        style = Stroke(width = 1.6f)
                    )
                    drawCircle(
                        color = ringAccent.copy(alpha = if (isRecording) 0.55f else 0.24f),
                        radius = r1,
                        style = Stroke(width = 2.2f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
                ) {
                    // Left 55dp Orb: Voice Command Mode
                    OrbControl(
                        size = GoldenSpace.orbSecondary,
                        icon = Icons.Rounded.AutoAwesome,
                        tint = FlowColors.MbiraViolet,
                        active = isCommand,
                        contentDescription = "Command Mode",
                        onClick = { viewModel.toggleDictation(commandMode = true) }
                    )

                    // Center 89dp Primary Dictation Orb (89 / 55 = 1.618 Golden Ratio!)
                    Box(
                        modifier = Modifier
                            .size(GoldenSpace.orbPrimary)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = when {
                                        isCommand -> listOf(FlowColors.MbiraViolet, Color(0xFF4F316E))
                                        isRecording -> listOf(FlowColors.TerracottaPulse, FlowColors.TerracottaDeep)
                                        else -> listOf(FlowColors.SunlitOchre, FlowColors.AgedBronze)
                                    }
                                )
                            )
                            .border(2.dp, FlowColors.SunlitOchre.copy(alpha = 0.55f), CircleShape)
                            .clickable { viewModel.toggleDictation(commandMode = false) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = "Dictate",
                            tint = if (isRecording || isCommand) FlowColors.TextPrimary else Color(0xFF1F1606),
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Right 55dp Orb: Floating Over-the-Top Pill Toggle
                    OrbControl(
                        size = GoldenSpace.orbSecondary,
                        icon = Icons.Rounded.GraphicEq,
                        tint = FlowColors.SoapstoneGold,
                        active = FlowEngineService.isOverlayVisible,
                        contentDescription = "Floating Pill",
                        onClick = {
                            if (!FlowEngineService.isRunning) {
                                viewModel.startKeepWarmService(context)
                            } else {
                                FlowEngineService.toggleOverlay(context)
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(GoldenSpace.md))

            // Mbira Acoustic Resonance Bars
            MbiraWaveform(
                bars = telemetry.bars,
                accentColor = when {
                    isCommand -> FlowColors.MbiraViolet
                    isRecording -> FlowColors.SoapstoneGold
                    isTranscribing -> FlowColors.ZambeziMist
                    else -> FlowColors.BorderGold
                },
                isActive = isRecording || isTranscribing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            )

            Spacer(Modifier.height(GoldenSpace.sm))

            // Concise single-line state indicator (never a paragraph!)
            val microStatus = when (val s = session) {
                is FlowSessionState.Recording -> {
                    val sec = telemetry.elapsedMs / 1000
                    "${sec / 60}:${"%02d".format(sec % 60)}"
                }
                is FlowSessionState.Transcribing -> "Transcribing..."
                is FlowSessionState.Completed -> "${s.deliveredToApp} · ${s.latencyMs}ms · ${"%.1f".format(s.rtfx)}×"
                is FlowSessionState.Error -> s.message
                FlowSessionState.Idle -> if (isModelWarm) "Ready · Warm" else "Tap to speak"
            }
            Text(
                text = microStatus,
                style = MaterialTheme.typography.labelMedium,
                color = when (session) {
                    is FlowSessionState.Error -> FlowColors.TerracottaPulse
                    is FlowSessionState.Recording -> FlowColors.SunlitOchre
                    else -> FlowColors.TextSecondary
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(Modifier.height(GoldenSpace.xs))
        }

        // Tactile Icon-First Quick Mode Dock (4 equal visual pills — zero clutter)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
        ) {
            QuickModePill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Bolt,
                label = if (settings.transcriptMode == TranscriptMode.CLEAN) "Clean" else "Raw",
                active = settings.transcriptMode == TranscriptMode.CLEAN,
                accent = FlowColors.SoapstoneGold
            ) {
                val next = if (settings.transcriptMode == TranscriptMode.CLEAN) TranscriptMode.VERBATIM else TranscriptMode.CLEAN
                viewModel.updateSettings { it.copy(transcriptMode = next) }
            }

            QuickModePill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Hearing,
                label = "Whisper",
                active = settings.whisperMode,
                accent = FlowColors.ZambeziMist
            ) {
                viewModel.updateSettings { it.copy(whisperMode = !it.whisperMode) }
            }

            Box(modifier = Modifier.weight(1f)) {
                QuickModePill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Language,
                    label = settings.language.code?.uppercase() ?: "Auto",
                    active = settings.language != CohereLanguage.AUTO,
                    accent = FlowColors.MalachiteReady
                ) { showLangMenu = true }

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

            QuickModePill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.GraphicEq,
                label = "S26",
                active = FlowEngineService.isOverlayVisible,
                accent = FlowColors.SoapstoneGold
            ) { onNavigateToIntegrations() }
        }

        // Golden Ratio Split Stat Ribbon (1.618f primary count : 1f speed/saved stack)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.md)
        ) {
            StoneCard(modifier = Modifier.weight(GoldenSpace.PHI)) {
                Text(
                    text = "$wordsToday",
                    style = MaterialTheme.typography.displaySmall,
                    color = FlowColors.SunlitOchre
                )
                Text(
                    text = "WORDS TODAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.TextSecondary
                )
            }
            StoneCard(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$avgWpm",
                    style = MaterialTheme.typography.headlineSmall,
                    color = FlowColors.MalachiteReady
                )
                Text(
                    text = "WPM · ${minutesSaved}m",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.TextSecondary
                )
            }
        }

        // Progressive Disclosure Scratchpad (1-line calm bar until tapped or dictated into)
        DisclosureSection(
            title = "Scratchpad",
            badge = if (sandboxText.isNotBlank()) "${sandboxText.split(Regex("\\s+")).count { it.isNotEmpty() }}w" else null,
            icon = Icons.Rounded.EditNote,
            initiallyExpanded = scratchpadExpanded
        ) {
            OutlinedTextField(
                value = sandboxText,
                onValueChange = { updated ->
                    sandboxText = updated
                    if (lastDictatedChunk.isNotBlank()) {
                        viewModel.checkAutoLearn(lastDictatedChunk, updated)
                    }
                },
                placeholder = { Text("Speak to test live dictation...", color = FlowColors.TextMuted) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp),
                shape = RoundedCornerShape(GoldenSpace.md),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FlowColors.SoapstoneGold,
                    unfocusedBorderColor = FlowColors.BorderSubtle
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = { if (sandboxText.isNotBlank()) viewModel.copyText(sandboxText) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = FlowColors.SoapstoneGold, modifier = Modifier.size(18.dp))
                }
                TextButton(onClick = { sandboxText = "" }) {
                    Text("Clear", color = FlowColors.TextSecondary)
                }
            }

            AnimatedVisibility(visible = autoLearn != null) {
                autoLearn?.let { (spoken, corrected) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(GoldenSpace.md))
                            .background(FlowColors.MalachiteDeep)
                            .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$spoken → $corrected",
                            style = MaterialTheme.typography.bodySmall,
                            color = FlowColors.TextPrimary
                        )
                        Row {
                            TextButton(onClick = { viewModel.dismissAutoLearn() }) { Text("No") }
                            Button(
                                onClick = { viewModel.addDictionaryRule(spoken, corrected, autoLearned = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold)
                            ) { Text("Learn") }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(GoldenSpace.sm))
    }
}

@Composable
private fun OrbControl(
    size: androidx.compose.ui.unit.Dp,
    icon: ImageVector,
    tint: Color,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) tint.copy(alpha = 0.22f) else FlowColors.SurfaceElevated)
            .border(1.dp, if (active) tint else FlowColors.BorderSubtle, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) tint else FlowColors.TextSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun QuickModePill(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(GoldenSpace.md)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (active) accent.copy(alpha = 0.16f) else FlowColors.SurfaceCard)
            .border(1.dp, if (active) accent.copy(alpha = 0.65f) else FlowColors.BorderSubtle, shape)
            .clickable { onClick() }
            .padding(vertical = GoldenSpace.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else FlowColors.TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) FlowColors.TextPrimary else FlowColors.TextSecondary
        )
    }
}
