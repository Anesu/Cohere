package com.cohere.flow.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.CohereLanguage
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.ModelFamily
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.service.FlowEngineService
import com.cohere.flow.service.FlowSessionState
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.DisclosureSection
import com.cohere.flow.ui.components.DzimbaIcons
import com.cohere.flow.ui.components.DzimbaMotion
import com.cohere.flow.ui.components.MbiraWaveform
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.components.ZimbabweBirdCrest
import com.cohere.flow.ui.components.graniteMasonryBackground
import com.cohere.flow.ui.components.monolithClickable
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
            }
        }

        // Concept A/B Hero — Dry-Stone Masonry Sanctuary Card crowned by Double-Chevron Frieze
        val cardShape = RoundedCornerShape(GoldenSpace.radiusLg)
        val heroBorderColor by animateColorAsState(
            targetValue = when {
                isRecording -> FlowColors.SoapstoneGold.copy(alpha = 0.78f)
                settings.incognitoMode -> FlowColors.MbiraViolet.copy(alpha = 0.65f)
                isDiscreetActive -> FlowColors.ZambeziMist.copy(alpha = 0.65f)
                else -> FlowColors.BorderSubtle
            },
            animationSpec = DzimbaMotion.colorSpec,
            label = "heroBorder"
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .graniteMasonryBackground()
                .border(width = 1.dp, color = heroBorderColor, shape = cardShape)
                .padding(top = GoldenSpace.md, bottom = GoldenSpace.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ChevronFriezeDivider(
                color = if (isRecording) FlowColors.SoapstoneGold else FlowColors.SoapstoneGold.copy(alpha = 0.65f),
                height = 18.dp
            )

            AnimatedVisibility(visible = settings.incognitoMode || isDiscreetActive) {
                Row(
                    modifier = Modifier.padding(top = GoldenSpace.sm),
                    horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
                ) {
                    if (settings.incognitoMode) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(GoldenSpace.radiusMd))
                                .background(FlowColors.MbiraViolet.copy(alpha = 0.16f))
                                .border(1.dp, FlowColors.MbiraViolet.copy(alpha = 0.55f), RoundedCornerShape(GoldenSpace.radiusMd))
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
                        val nanoInstalled = installedModels.any { it.family == ModelFamily.NANO_2_0 }
                        val recLabel = (session as? FlowSessionState.Recording)?.activeModelLabel.orEmpty()
                        val badgeLabel = when {
                            recLabel.isNotBlank() -> "AMBIENT · ${recLabel.uppercase()}"
                            nanoInstalled -> "AMBIENT · NANO 450M"
                            else -> "AMBIENT · DISCREET"
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(GoldenSpace.radiusMd))
                                .background(FlowColors.ZambeziMist.copy(alpha = 0.16f))
                                .border(1.dp, FlowColors.ZambeziMist.copy(alpha = 0.55f), RoundedCornerShape(GoldenSpace.radiusMd))
                                .clickable { viewModel.updateSettings { it.copy(discreetBackgroundMode = false) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(DzimbaIcons.AmbientWave, null, tint = FlowColors.ZambeziMist, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(badgeLabel, style = MaterialTheme.typography.labelSmall, color = FlowColors.ZambeziMist)
                        }
                    }
                }
            }

            Spacer(Modifier.height(GoldenSpace.md))

            // 4 Concentric Breathing Conical Tower Rings + Glowing Halo + Sculpted 3D Soapstone-Gold Medallion
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(206.dp),
                contentAlignment = Alignment.Center
            ) {
                val breathTransition = rememberInfiniteTransition(label = "towerBreath")
                val breath by breathTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "breathValue"
                )
                val targetPulse = if (isRecording) (telemetry.rms * 22f).coerceIn(2f, 18f) else (breath * 3.5f)
                val smoothPulse by animateFloatAsState(
                    targetValue = targetPulse,
                    animationSpec = DzimbaMotion.snappySpring(),
                    label = "smoothPulse"
                )
                val orbRecScale by animateFloatAsState(
                    targetValue = if (isRecording) 1.045f else 1.0f,
                    animationSpec = DzimbaMotion.gentleSpring(),
                    label = "orbRecScale"
                )
                val haloColor by animateColorAsState(
                    targetValue = when {
                        isCommand || settings.incognitoMode -> FlowColors.MbiraViolet
                        isDiscreetActive -> FlowColors.ZambeziMist
                        else -> FlowColors.TerracottaPulse
                    },
                    animationSpec = DzimbaMotion.colorSpec,
                    label = "haloColor"
                )
                val goldColor = FlowColors.SoapstoneGold

                Canvas(modifier = Modifier.size(206.dp)) {
                    val c = center
                    val baseR = 52.dp.toPx()

                    // Golden-ratio geometric expansion for the 4 Conical Tower rings
                    val ringRadii = listOf(baseR + 13f, baseR + 26f, baseR + 42f, baseR + 62f)
                    val ringAlphas = listOf(0.55f, 0.34f, 0.21f, 0.11f)
                    ringRadii.forEachIndexed { idx, r ->
                        drawCircle(
                            color = goldColor.copy(alpha = ringAlphas[idx] * (0.88f + 0.12f * breath)),
                            radius = r + smoothPulse * (0.45f + idx * 0.28f),
                            center = c,
                            style = Stroke(width = if (idx == 0) 2.2f else 1.35f)
                        )
                    }

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                haloColor.copy(alpha = if (isRecording) 0.58f else (0.20f + 0.10f * breath)),
                                haloColor.copy(alpha = 0f)
                            ),
                            center = c,
                            radius = baseR + 18.dp.toPx() + smoothPulse
                        ),
                        radius = baseR + 18.dp.toPx() + smoothPulse,
                        center = c
                    )
                    drawCircle(
                        color = haloColor.copy(alpha = if (isRecording) 0.90f else (0.36f + 0.14f * breath)),
                        radius = baseR + 6.dp.toPx() + smoothPulse * 0.2f,
                        center = c,
                        style = Stroke(width = 2.6f)
                    )
                }

                // Flanking 58dp Stone Orbs + Center 94dp Burnished 3D Soapstone-Gold Medallion (94 / 58 = 1.62 ≈ φ)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
                ) {
                    StoneOrbButton(
                        icon = DzimbaIcons.Tools,
                        active = isCommand,
                        tint = if (isCommand) FlowColors.MbiraViolet else FlowColors.SoapstoneGold,
                        contentDescription = "Command Mode",
                        onClick = { viewModel.toggleDictation(commandMode = true) }
                    )

                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = orbRecScale
                                scaleY = orbRecScale
                            }
                            .size(GoldenSpace.orbPrimary)
                            .monolithClickable(pressedScale = 0.92f) {
                                viewModel.toggleDictation(commandMode = false)
                            }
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
                            .border(2.dp, Color(0xFFF0D194).copy(alpha = 0.85f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(GoldenSpace.orbPrimary - 12.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color(0x443B2507), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = isRecording,
                                transitionSpec = {
                                    (scaleIn(initialScale = 0.72f, animationSpec = DzimbaMotion.snappySpring()) + fadeIn(tween(140)))
                                        .togetherWith(scaleOut(targetScale = 0.72f, animationSpec = tween(110)) + fadeOut(tween(110)))
                                },
                                label = "orbIconMorph"
                            ) { rec ->
                                Icon(
                                    imageVector = if (rec) Icons.Rounded.Stop else DzimbaIcons.Studio,
                                    contentDescription = "Dictate",
                                    tint = Color(0xFF3A2508),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }
                    }

                    StoneOrbButton(
                        icon = DzimbaIcons.FloatingPill,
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

            Spacer(Modifier.height(GoldenSpace.sm))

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
                    .padding(horizontal = GoldenSpace.lg)
                    .height(44.dp)
            )

            AnimatedVisibility(visible = isRecording && livePartialPreview.isNotBlank()) {
                Text(
                    text = if (livePartialPreview.length > 110) "…" + livePartialPreview.takeLast(108) else livePartialPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.SunlitOchre,
                    maxLines = 2,
                    modifier = Modifier
                        .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.sm)
                        .clip(RoundedCornerShape(GoldenSpace.radiusMd))
                        .background(FlowColors.BgObsidian.copy(alpha = 0.78f))
                        .border(1.dp, FlowColors.BorderGold.copy(alpha = 0.45f), RoundedCornerShape(GoldenSpace.radiusMd))
                        .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.xs)
                )
            }

            Spacer(Modifier.height(GoldenSpace.md))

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
                FlowSessionState.Idle -> "On-device · Private"
            }
            AnimatedContent(
                targetState = primaryCaption,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "studioPrimaryCaption"
            ) { caption ->
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.TextSecondary
                )
            }
            Spacer(Modifier.height(GoldenSpace.xxs))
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
                icon = DzimbaIcons.AmbientWave,
                label = "Discreet",
                active = settings.discreetBackgroundMode
            ) {
                viewModel.updateSettings { it.copy(discreetBackgroundMode = !it.discreetBackgroundMode) }
            }
        }

        // Golden Ratio (φ : 1) Stat Bar — zero duplicated engine badges
        StoneCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GoldenSpace.xs, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(GoldenSpace.PHI)) {
                    Text(
                        text = formattedWords,
                        style = MaterialTheme.typography.headlineMedium,
                        color = FlowColors.SoapstoneGold
                    )
                    Text(
                        text = "WORDS TODAY",
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.TextMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(GoldenSpace.xl)
                        .background(FlowColors.BorderSubtle)
                )

                Spacer(Modifier.width(GoldenSpace.lg))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "$avgWpm",
                            style = MaterialTheme.typography.headlineMedium,
                            color = FlowColors.SoapstoneGold
                        )
                        Spacer(Modifier.width(GoldenSpace.xs))
                        Text(
                            text = "WPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowColors.TextSecondary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Text(
                        text = "PACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = FlowColors.TextMuted
                    )
                }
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
                shape = RoundedCornerShape(GoldenSpace.radiusMd),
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
                            .clip(RoundedCornerShape(GoldenSpace.radiusMd))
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
    val borderColor by animateColorAsState(
        targetValue = if (active) tint.copy(alpha = 0.85f) else FlowColors.BorderSubtle,
        animationSpec = DzimbaMotion.colorSpec,
        label = "orbBtnBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = tint,
        animationSpec = DzimbaMotion.colorSpec,
        label = "orbBtnTint"
    )
    Box(
        modifier = Modifier
            .size(GoldenSpace.orbSecondary)
            .monolithClickable(pressedScale = 0.92f, onClick = onClick)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(FlowColors.SurfacePlinth, FlowColors.SurfaceCard)
                )
            )
            .border(width = 1.2.dp, color = borderColor, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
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
    val shape = RoundedCornerShape(GoldenSpace.radiusMd + 5.dp)
    val bg by animateColorAsState(
        targetValue = if (active) FlowColors.SurfaceElevated else FlowColors.SurfaceCard,
        animationSpec = DzimbaMotion.colorSpec,
        label = "miniPillBg"
    )
    val border by animateColorAsState(
        targetValue = if (active) FlowColors.BorderGold.copy(alpha = 0.8f) else FlowColors.BorderSubtle,
        animationSpec = DzimbaMotion.colorSpec,
        label = "miniPillBorder"
    )
    val tint by animateColorAsState(
        targetValue = if (active) FlowColors.SoapstoneGold else FlowColors.TextMuted,
        animationSpec = DzimbaMotion.colorSpec,
        label = "miniPillTint"
    )
    Row(
        modifier = modifier
            .monolithClickable(pressedScale = 0.95f, onClick = onClick)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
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
