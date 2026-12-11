package com.cohere.flow.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.HistoryEdu
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.data.AppStyleEntity
import com.cohere.flow.data.DictionaryEntryEntity
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.data.SnippetEntity
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.CompactToggleRow
import com.cohere.flow.ui.components.DisclosureSection
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace

@Composable
fun FlowToolsScreen(viewModel: FlowViewModel) {
    val settings by viewModel.settings.collectAsState()
    val dictEntries by viewModel.dictionaryEntries.collectAsState()
    val snippets by viewModel.snippets.collectAsState()
    val appStyles by viewModel.appStyleRules.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Edit", "Words", "Snippets", "Styles")

    var showAddDictDialog by remember { mutableStateOf(false) }
    var showAddSnippetDialog by remember { mutableStateOf(false) }
    var showAddAppStyleDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.lg)
    ) {
        // Header + Context-Sensitive "+" Action Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Tools",
                style = MaterialTheme.typography.headlineMedium,
                color = FlowColors.SoapstoneGold
            )
            if (subTab in 1..3) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(21.dp))
                        .background(FlowColors.SoapstoneGold)
                        .clickable {
                            when (subTab) {
                                1 -> showAddDictDialog = true
                                2 -> showAddSnippetDialog = true
                                3 -> showAddAppStyleDialog = true
                            }
                        }
                        .padding(horizontal = GoldenSpace.md, vertical = GoldenSpace.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = FlowColors.OnAccent, modifier = Modifier.size(16.dp))
                    Text(
                        text = " Add",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = FlowColors.OnAccent
                    )
                }
            }
        }

        // Tactile Stone Segmented Switcher with smooth color transitions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(GoldenSpace.radiusMd))
                .background(FlowColors.SurfaceCard)
                .border(1.dp, FlowColors.BorderSubtle, RoundedCornerShape(GoldenSpace.radiusMd))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                val selected = subTab == idx
                val segBg by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) FlowColors.SurfacePlinth else FlowColors.SurfaceCard,
                    animationSpec = com.cohere.flow.ui.components.DzimbaMotion.colorSpec,
                    label = "toolsTabBg"
                )
                val segBorder by androidx.compose.animation.animateColorAsState(
                    targetValue = if (selected) FlowColors.SoapstoneGold.copy(alpha = 0.7f) else FlowColors.SurfaceCard,
                    animationSpec = com.cohere.flow.ui.components.DzimbaMotion.colorSpec,
                    label = "toolsTabBorder"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(GoldenSpace.radiusSm))
                        .background(segBg)
                        .border(1.dp, segBorder, RoundedCornerShape(GoldenSpace.radiusSm))
                        .clickable { subTab = idx }
                        .padding(vertical = GoldenSpace.sm),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) FlowColors.SunlitOchre else FlowColors.TextSecondary
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedContent(
            targetState = subTab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                val enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(190)) +
                    androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(210)) { (it * 0.06f * dir).toInt() }
                val exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(130))
                androidx.compose.animation.ContentTransform(enter, exit)
            },
            label = "toolsSubTab"
        ) { activeSubTab ->
            Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.lg)) {
                when (activeSubTab) {
                    0 -> EditIntelligenceTab(viewModel, settings)
                    1 -> DictionaryTab(viewModel, dictEntries)
                    2 -> SnippetsTab(viewModel, snippets)
                    3 -> StylesTab(viewModel, settings, appStyles)
                }
            }
        }

        Spacer(Modifier.height(GoldenSpace.sm))
    }

    if (showAddDictDialog) {
        AddDictionaryDialog(
            onDismiss = { showAddDictDialog = false },
            onAdd = { spoken, target ->
                viewModel.addDictionaryRule(spoken, target)
                showAddDictDialog = false
            }
        )
    }
    if (showAddSnippetDialog) {
        AddSnippetDialog(
            onDismiss = { showAddSnippetDialog = false },
            onAdd = { trigger, expansion ->
                viewModel.addSnippet(trigger, expansion)
                showAddSnippetDialog = false
            }
        )
    }
    if (showAddAppStyleDialog) {
        AddAppStyleDialog(
            onDismiss = { showAddAppStyleDialog = false },
            onAdd = { pkg, label, style ->
                viewModel.upsertAppStyle(pkg, label, style)
                showAddAppStyleDialog = false
            }
        )
    }
}

@Composable
private fun EditIntelligenceTab(viewModel: FlowViewModel, settings: FlowSettings) {
    StoneCard(modifier = Modifier.fillMaxWidth()) {
        CompactToggleRow(
            title = "Clean Fillers",
            checked = settings.removeFillers,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(removeFillers = v) } },
            icon = Icons.Rounded.CleaningServices,
            hint = "Strips um, uh, and repeated stutters."
        )
        CompactToggleRow(
            title = "Self-Corrections",
            checked = settings.resolveSelfCorrections,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(resolveSelfCorrections = v) } },
            icon = Icons.AutoMirrored.Rounded.Undo,
            hint = "\"Meet at 2, actually 3\" → \"Meet at 3\"; \"scratch that\"."
        )
        CompactToggleRow(
            title = "Spoken Lists",
            checked = settings.formatSpokenLists,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(formatSpokenLists = v) } },
            icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
            hint = "Turns \"first..., second...\" or \"bullet point...\" into lists."
        )
    }

    // Progressive Disclosure: Audio & Timing Controls
    DisclosureSection(
        title = "Audio & Auto-Stop",
        badge = if (settings.liveStreamingPreview) "Live VAD" else if (settings.vadAutoStopSec < 0.8f) "Manual" else "${"%.1f".format(settings.vadAutoStopSec)}s",
        icon = Icons.Rounded.Schedule
    ) {
        CompactToggleRow(
            title = "Live Streaming Preview",
            checked = settings.liveStreamingPreview,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(liveStreamingPreview = v) } },
            icon = Icons.Rounded.Bolt,
            hint = "Streams partial captions on natural pauses & cuts finish latency on long dictations."
        )
        CompactToggleRow(
            title = "Spoken Line Breaks",
            checked = settings.parseSpokenFormatting,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(parseSpokenFormatting = v) } },
            icon = Icons.Rounded.EditNote,
            hint = "\"new line\" and \"new paragraph\"."
        )
        CompactToggleRow(
            title = "Word Timestamps",
            checked = settings.computeWordTimestamps,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(computeWordTimestamps = v) } },
            icon = Icons.Rounded.Subtitles,
            hint = "10 ms boundary head for clickable replay & SRT export."
        )
        CompactToggleRow(
            title = "Archive Encrypted Audio",
            checked = settings.saveAudioRecordings,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(saveAudioRecordings = v) } },
            icon = Icons.Rounded.MicNone,
            hint = "Saves AES-256-GCM encrypted 16 kHz audio locally."
        )

        Spacer(Modifier.height(GoldenSpace.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Silence Auto-Stop", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
            Text(
                text = if (settings.vadAutoStopSec < 0.8f) "Off" else "${"%.1f".format(settings.vadAutoStopSec)}s",
                style = MaterialTheme.typography.labelMedium,
                color = FlowColors.SoapstoneGold
            )
        }
        Slider(
            value = settings.vadAutoStopSec,
            onValueChange = { v -> viewModel.updateSettings { it.copy(vadAutoStopSec = if (v < 0.8f) 0f else v) } },
            valueRange = 0f..4.0f,
            steps = 7,
            colors = SliderDefaults.colors(
                thumbColor = FlowColors.SoapstoneGold,
                activeTrackColor = FlowColors.SoapstoneGold
            )
        )
    }

    // Progressive Disclosure: Optional AI Stylist LLM
    DisclosureSection(
        title = "AI Stylist LLM",
        badge = if (settings.llmPostEditEnabled) "On" else "Off",
        icon = Icons.Rounded.Psychology
    ) {
        CompactToggleRow(
            title = "Enable Semantic Rewrite",
            checked = settings.llmPostEditEnabled,
            onCheckedChange = { v -> viewModel.updateSettings { it.copy(llmPostEditEnabled = v) } },
            hint = "Optional Cohere / OpenAI / Ollama endpoint for tone shifts & translations."
        )
        if (settings.llmPostEditEnabled) {
            OutlinedTextField(
                value = settings.llmEndpointUrl,
                onValueChange = { v -> viewModel.updateSettings { it.copy(llmEndpointUrl = v) } },
                label = { Text("Endpoint URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = settings.llmApiKey,
                onValueChange = { v -> viewModel.updateSettings { it.copy(llmApiKey = v) } },
                label = { Text("API Key (AES-256 Vaulted)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = settings.llmModelName,
                onValueChange = { v -> viewModel.updateSettings { it.copy(llmModelName = v) } },
                label = { Text("Model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DictionaryTab(viewModel: FlowViewModel, entries: List<DictionaryEntryEntity>) {
    if (entries.isEmpty()) {
        StoneCard(modifier = Modifier.fillMaxWidth()) {
            Text("Tap + Add to teach custom names & jargon.", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
        entries.forEach { entry ->
            StoneCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${entry.spokenForm}  →  ${entry.replacement}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = FlowColors.TextPrimary
                        )
                        if (entry.autoLearned) {
                            Text("Auto-learned", style = MaterialTheme.typography.labelSmall, color = FlowColors.MalachiteReady)
                        }
                    }
                    IconButton(onClick = { viewModel.deleteDictionaryRule(entry) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SnippetsTab(viewModel: FlowViewModel, snippets: List<SnippetEntity>) {
    if (snippets.isEmpty()) {
        StoneCard(modifier = Modifier.fillMaxWidth()) {
            Text("Tap + Add to create voice shortcuts.", style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
        snippets.forEach { snip ->
            StoneCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "\"${snip.triggerPhrase}\"",
                            style = MaterialTheme.typography.titleSmall,
                            color = FlowColors.SunlitOchre
                        )
                        Text(
                            text = snip.expansion,
                            style = MaterialTheme.typography.bodySmall,
                            color = FlowColors.TextSecondary,
                            maxLines = 2
                        )
                    }
                    Switch(
                        checked = snip.isEnabled,
                        onCheckedChange = { viewModel.toggleSnippet(snip) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = FlowColors.OnAccent,
                            checkedTrackColor = FlowColors.SoapstoneGold
                        )
                    )
                    IconButton(onClick = { viewModel.deleteSnippet(snip) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StylesTab(
    viewModel: FlowViewModel,
    settings: FlowSettings,
    customRules: List<AppStyleEntity>
) {
    // 2-Column Tactile Style Grid — icons + 1 word convey tone immediately!
    val styleItems = listOf(
        Triple(WritingStyle.AUTO, "Auto", Icons.Rounded.AutoFixHigh),
        Triple(WritingStyle.CASUAL, "Casual", Icons.Rounded.ChatBubbleOutline),
        Triple(WritingStyle.PROFESSIONAL, "Pro", Icons.Rounded.WorkOutline),
        Triple(WritingStyle.CONCISE, "Concise", Icons.Rounded.Bolt),
        Triple(WritingStyle.CODE, "Code", Icons.Rounded.Code),
        Triple(WritingStyle.VERBATIM, "Verbatim", Icons.Rounded.HistoryEdu)
    )

    Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
        styleItems.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
            ) {
                pair.forEach { (style, shortLabel, icon) ->
                    val selected = settings.defaultStyle == style
                    StoneCard(
                        modifier = Modifier.weight(1f),
                        highlighted = selected,
                        accentBorder = FlowColors.SoapstoneGold,
                        onClick = { viewModel.updateSettings { it.copy(defaultStyle = style) } }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = shortLabel,
                                tint = if (selected) FlowColors.SunlitOchre else FlowColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (selected) FlowColors.SunlitOchre else FlowColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    // Progressive Disclosure: Per-App Overrides
    DisclosureSection(
        title = "App Overrides",
        badge = "${customRules.size}",
        icon = Icons.Rounded.Apps
    ) {
        if (customRules.isEmpty()) {
            Text(
                text = "Auto adapts WhatsApp (Casual), Slack (Concise), Gmail (Pro), Termux (Code). Tap + Add to override.",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
        } else {
            customRules.forEach { rule ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${rule.appLabel} → ${rule.styleId}", style = MaterialTheme.typography.bodySmall)
                    IconButton(onClick = { viewModel.deleteAppStyle(rule) }) {
                        Icon(Icons.Rounded.Delete, null, tint = FlowColors.TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    // Progressive Disclosure: Voice Command Chips
    DisclosureSection(
        title = "Voice Commands",
        badge = "✦",
        icon = Icons.Rounded.AutoAwesome
    ) {
        val commands = listOf(
            "undo", "delete last sentence", "uppercase", "lowercase",
            "title case", "bullet points", "numbered list", "join lines",
            "wrap in quotes", "code block", "make concise", "clear"
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            commands.forEach { cmd ->
                Text(
                    text = cmd,
                    style = MaterialTheme.typography.labelSmall,
                    color = FlowColors.MbiraViolet,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(FlowColors.SurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun AddDictionaryDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var spoken by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FlowColors.SurfaceCard,
        title = { Text("Add Word") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
                OutlinedTextField(value = spoken, onValueChange = { spoken = it }, label = { Text("Spoken form") }, singleLine = true)
                OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Replacement") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(spoken, target) },
                enabled = spoken.isNotBlank() && target.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddSnippetDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var trigger by remember { mutableStateOf("") }
    var expansion by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FlowColors.SurfaceCard,
        title = { Text("New Snippet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
                OutlinedTextField(value = trigger, onValueChange = { trigger = it }, label = { Text("Trigger phrase") }, singleLine = true)
                OutlinedTextField(
                    value = expansion,
                    onValueChange = { expansion = it },
                    label = { Text("Expansion ({date}, {time}, {clipboard})") },
                    minLines = 2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(trigger, expansion) },
                enabled = trigger.isNotBlank() && expansion.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddAppStyleDialog(onDismiss: () -> Unit, onAdd: (String, String, WritingStyle) -> Unit) {
    var pkg by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(WritingStyle.PROFESSIONAL) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FlowColors.SurfaceCard,
        title = { Text("App Style Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)) {
                OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Package (e.g. com.whatsapp)") }, singleLine = true)
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("App Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(WritingStyle.CASUAL, WritingStyle.PROFESSIONAL, WritingStyle.CONCISE, WritingStyle.CODE).forEach { st ->
                        val chosen = style == st
                        Text(
                            text = st.id,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (chosen) FlowColors.OnAccent else FlowColors.TextSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (chosen) FlowColors.SoapstoneGold else FlowColors.SurfaceElevated)
                                .clickable { style = st }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(pkg, label, style) },
                enabled = pkg.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = FlowColors.SoapstoneGold, contentColor = FlowColors.OnAccent)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
