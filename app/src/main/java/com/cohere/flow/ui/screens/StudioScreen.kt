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
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VisibilityOff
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
import com.cohere.flow.ui.components.graniteMasonryBackground
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace
import java.text.NumberFormat
import java.util.Locale

@Composable
fun StudioScreen(
    viewModel: FlowViewModel,
    onNavigateToModels: () -> Unit,
    onNavigateToIntegrations: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val session by viewModel.sessionState.collectAsState()
    val livePartialPreview by viewModel.livePartialPreview.collectAsState()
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
    val isDiscreetActive = (session as? FlowSessionState.Recording)?.isDiscreetMode == true || settings.discreetBackgroundMode
    val modelInstalled = settings.selectedModel in installedModels
    val isModelWarm = engineState is CohereOnnxEngine.EngineState.Ready
    val avgWpm = if (totalAudioMs > 2000L) ((totalWords * 60_000L) / totalAudioMs).toInt().coerceIn(40, 260) else 158
    val formattedWords = remember(wordsToday) { NumberFormat.getIntegerInstance(Locale.US).format(wordsToday) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
    ) {
        // Concept A/B Top Bar: Hungwe Crest + Gold Serif "Cohere" + Language + Model Pill + Lock + Overflow
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ZimbabweBirdCrest()
                Spacer(Modifier.width(GoldenSpace.sm))
                Text(
                    text = "Cohere",
                    style = MaterialTheme.typography.headlineMedium,
                    color = FlowColors.SoapstoneGold
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Compact Language Chip
                Box {
                    Text(
                        text = settings.language.code?.uppercase() ?: "AUTO",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.language != CohereLanguage.AUTO) FlowColors.SoapstoneGold else FlowColors.TextSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(FlowColors.SurfaceElevated)
                            .border(1.dp, FlowColors.BorderSubtle, RoundedCornerShape(16.dp))
                            .clickable { showLangMenu = true }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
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

                val dotColor = when {
                    !modelInstalled -> FlowColors.TerracottaPulse
                    isModelWarm -> FlowColors.MalachiteReady
                    else -> FlowColors.SoapstoneGold
                }
                val modelLabel = when {
                    !modelInstalled -> "Get Model"
                    isModelWarm -> "${settings.selectedModel.family.paramCount} · Warm"
                    else -> "${settings.selectedModel.family.paramCount} · Ready"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(FlowColors.SurfaceElevated)
                        .border(1.dp, FlowColors.BorderSubtle, RoundedCornerShape(20.dp))
                        .clickable { onNavigateToModels() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = modelLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = FlowColors.TextPrimary
                    )
                }

                if (settings.biometricLockEnabled) {
                    IconButton(
                        onClick = { viewModel.lockVaultNow() },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Lock Vault",
                            tint = FlowColors.SoapstoneGold,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onNavigateToIntegrations,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Settings",
                        tint = FlowColors.TextSecondary
                    )
                }
            }
        }

        // Concept A/B Hero — Dry-Stone Masonry Sanctuary Card crowned by Double-Chevron Frieze
        val cardShape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .graniteMasonryBackground()
                .border(
                    width = 1.dp,
                    color = when {
                        isRecording -> FlowColors.SoapstoneGold.copy(alpha = 0.72f)
                        settings.incognitoMode -> FlowColors.MbiraViolet.copy(alpha = 0.65f)
                        isDiscreetActive -> FlowColors.ZambeziMist.copy(alpha = 0.65f)
                        else -> FlowColors.BorderSubtle
                    },
                    shape = cardShape
                )
                .padding(top = 12.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ChevronFriezeDivider(
                color = if (isRecording) FlowColors.SoapstoneGold else FlowColors.SoapstoneGold.copy(alpha = 0.65f),
                height = 18.dp
            )

            AnimatedVisibility(visible = settings.incognitoMode || isDiscreetActive) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (settings.incognitoMode) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(FlowColors.MbiraViolet.copy(alpha = 0.16f))
                                .border(1.dp, FlowColors.MbiraViolet.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .clickable { viewModel.updateSettings { it.copy(incognitoMode = false) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, null, tint = FlowColors.MbiraViolet, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("INCOGNITO", style = MaterialTheme.typography.labelSmall, color = FlowColors.MbiraViolet)
                        }
                    }
                    if (isDiscreetActive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(FlowColors.ZambeziMist.copy(alpha = 0.16f))
                                .border(1.dp, FlowColors.ZambeziMist.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .clickable { viewModel.updateSettings { it.copy(discreetBackgroundMode = false) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Hearing, null, tint = FlowColors.ZambeziMist, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("AMBIENT · DISCREET", style = MaterialTheme.typography.labelSmall, color = FlowColors.ZambeziMist)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 4 Concentric Conical Tower Rings + Glowing Halo + Sculpted 3D Soapstone-Gold Medallion
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(198.dp),
                contentAlignment = Alignment.Center
            ) {
                val pulseBoost = if (isRecording) (telemetry.rms * 20f).coerceIn(0f, 16f) else 0f
                val haloColor = when {
                    isCommand || settings.incognitoMode -> FlowColors.MbiraViolet
                    isDiscreetActive -> FlowColors.ZambeziMist
                    else -> FlowColors.TerracottaPulse
                }
                val goldColor = FlowColors.SoapstoneGold

                Canvas(modifier = Modifier.size(198.dp)) {
                    val c = center
                    val baseR = 52.dp.toPx()

                    val ringRadii = listOf(baseR + 14f, baseR + 28f, baseR + 42f, baseR + 56f)
                    val ringAlphas = listOf(0.55f, 0.34f, 0.20f, 0.10f)
                    ringRadii.forEachIndexed { idx, r ->
                        drawCircle(
                            color = goldColor.copy(alpha = ringAlphas[idx]),
                            radius = r + pulseBoost * (0.4f + idx * 0.25f),
                            center = c,
                            style = Stroke(width = if (idx == 0) 2.2f else 1.4f)
                        )
                    }

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                haloColor.copy(alpha = if (isRecording) 0.58f else 0.26f),
                                haloColor.copy(alpha = 0f)
                            ),
                            center = c,
                            radius = baseR + 18.dp.toPx() + pulseBoost
                        ),
                        radius = baseR + 18.dp.toPx() + pulseBoost,
                        center = c
                    )
                    drawCircle(
                        color = haloColor.copy(alpha = if (isRecording) 0.90f else 0.42f),
                        radius = baseR + 6.dp.toPx(),
                        center = c,
                        style = Stroke(width = 2.6f)
                    )
                }

                // Flanking 52dp Stone Orbs + Center 94dp Burnished 3D Soapstone-Gold Medallion
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    StoneOrbButton(
                        icon = Icons.Rounded.AutoAwesome,
                        active = isCommand,
                        tint = if (isCommand) FlowColors.MbiraViolet else FlowColors.SoapstoneGold,
                        contentDescription = "Command Mode",
                        onClick = { viewModel.toggleDictation(commandMode = true) }
                    )

                    Box(
                        modifier = Modifier
                            .size(GoldenSpace.orbPrimary)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFFF0D194),
                                        Color(0xFFDDA853),
                                        Color(0xFF9F712A)
                                    )
                                )
                            )
                            .border(2.dp, Color(0xFFF0D194).copy(alpha = 0.85f), CircleShape)
                            .clickable { viewModel.toggleDictation(commandMode = false) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(GoldenSpace.orbPrimary - 12.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color(0x443B2507), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = "Dictate",
                                tint = Color(0xFF3A2508),
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    StoneOrbButton(
                        icon = Icons.Rounded.GraphicEq,
                        active = FlowEngineService.isOverlayVisible,
                        tint = FlowColors.SoapstoneGold,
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

            Spacer(Modifier.height(10.dp))

            // Multi-Cluster Symmetrical Golden Mbira Waveform
            MbiraWaveform(
                bars = telemetry.bars,
                accentColor = when {
                    isCommand || settings.incognitoMode -> FlowColors.MbiraViolet
                    isDiscreetActive -> FlowColors.ZambeziMist
                    else -> FlowColors.SoapstoneGold
                },
                isActive = isRecording || isTranscribing,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(44.dp)
            )

            AnimatedVisibility(visible = isRecording && livePartialPreview.isNotBlank()) {
                Text(
                    text = if (livePartialPreview.length > 110) "…" + livePartialPreview.takeLast(108) else livePartialPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.SunlitOchre,
                    maxLines = 2,
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FlowColors.BgObsidian.copy(alpha = 0.78f))
                        .border(1.dp, FlowColors.BorderGold.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            val primaryCaption = when (session) {
                is FlowSessionState.Recording -> when {
                    isCommand -> "COMMAND MODE"
                    isDiscreetActive -> "AMBIENT CAPTURE"
                    else -> "LISTENING"
                }
                is FlowSessionState.Transcribing -> "TRANSCRIBING"
                else -> if (settings.discreetBackgroundMode) "TAP FOR AMBIENT NOTES" else "TAP TO DICTATE"
            }
            val secondaryCaption = when (val s = session) {
                is FlowSessionState.Recording -> {
                    val sec = telemetry.elapsedMs / 1000
                    val hrs = sec / 3600
                    val mins = (sec % 3600) / 60
                    val rem = sec % 60
                    if (hrs > 0) "${"%d:%02d:%02d".format(hrs, mins, rem)}" else "${"%02d:%02d".format(mins, rem)}"
                }
                is FlowSessionState.Transcribing -> "Cohere ${settings.selectedModel.family.paramCount}..."
                is FlowSessionState.Completed -> "${s.deliveredToApp} · ${s.latencyMs}ms · ${"%.1f".format(s.rtfx)}×"
                is FlowSessionState.Error -> s.message
                FlowSessionState.Idle -> if (isModelWarm) "Ready · 16GB Warm" else "On-device ready"
            }
            Text(
                text = primaryCaption,
                style = MaterialTheme.typography.labelSmall,
                color = FlowColors.TextSecondary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = secondaryCaption,
                style = MaterialTheme.typography.bodySmall,
                color = if (session is FlowSessionState.Error) FlowColors.TerracottaPulse else FlowColors.TextMuted
            )
        }

        // 4 Sleek Quick-Toggle Mini-Pills (Clean | Whisper | Private | Discreet)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
        ) {
            MonolithMiniPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.CleaningServices,
                label = if (settings.transcriptMode == TranscriptMode.CLEAN) "Clean" else "Raw",
                active = settings.transcriptMode == TranscriptMode.CLEAN
            ) {
                val next = if (settings.transcriptMode == TranscriptMode.CLEAN) TranscriptMode.VERBATIM else TranscriptMode.CLEAN
                viewModel.updateSettings { it.copy(transcriptMode = next) }
            }

            MonolithMiniPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Hearing,
                label = "Whisper",
                active = settings.whisperMode
            ) {
                viewModel.updateSettings { it.copy(whisperMode = !it.whisperMode) }
            }

            MonolithMiniPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.VisibilityOff,
                label = "Private",
                active = settings.incognitoMode
            ) {
                viewModel.updateSettings { it.copy(incognitoMode = !it.incognitoMode) }
            }

            MonolithMiniPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.NotificationsOff,
                label = "Discreet",
                active = settings.discreetBackgroundMode
            ) {
                viewModel.updateSettings { it.copy(discreetBackgroundMode = !it.discreetBackgroundMode) }
            }
        }

        // Unified Golden Ratio Stat Bar
        StoneCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formattedWords,
                        style = MaterialTheme.typography.headlineMedium,
                        color = FlowColors.SoapstoneGold
                    )
                    Text(
                        text = "WORDS",
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.TextMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(38.dp)
                        .background(FlowColors.BorderSubtle)
                )

                Spacer(Modifier.width(GoldenSpace.md))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$avgWpm",
                            style = MaterialTheme.typography.headlineMedium,
                            color = FlowColors.SoapstoneGold
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "WPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowColors.TextSecondary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Text(
                        text = "SPEED",
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.TextMuted
                    )
                }

                Text(
                    text = if (isModelWarm) "16GB Warm" else "Local",
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.OnAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(FlowColors.MalachiteReady)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        // Progressive Disclosure Scratchpad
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
                    .height(104.dp),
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
                TextButton(onClick = { sandboxText = "" }) { Text("Clear", color = FlowColors.TextSecondary) }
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
                        Text("$spoken → $corrected", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextPrimary)
                        Row {
                            TextButton(onClick = { viewModel.dismissAutoLearn() }) { Text("No") }
                            Button(
                                onClick = { viewModel.addDictionaryRule(spoken, corrected, autoLearned = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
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
private fun StoneOrbButton(
    icon: ImageVector,
    active: Boolean,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(GoldenSpace.orbSecondary)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(FlowColors.SurfacePlinth, FlowColors.SurfaceCard)
                )
            )
            .border(
                width = 1.2.dp,
                color = if (active) tint.copy(alpha = 0.85f) else FlowColors.BorderSubtle,
                shape = CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun MonolithMiniPill(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (active) FlowColors.SurfaceElevated else FlowColors.SurfaceCard)
            .border(
                1.dp,
                if (active) FlowColors.BorderGold.copy(alpha = 0.8f) else FlowColors.BorderSubtle,
                shape
            )
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) FlowColors.SoapstoneGold else FlowColors.TextMuted,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) FlowColors.TextPrimary else FlowColors.TextSecondary,
            maxLines = 1
        )
    }
}
