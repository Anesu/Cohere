package com.cohere.flow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.theme.FlowColors

@Composable
fun FlowToolsScreen(viewModel: FlowViewModel) {
    val settings by viewModel.settings.collectAsState()
    val dictEntries by viewModel.dictionaryEntries.collectAsState()
    val snippets by viewModel.snippets.collectAsState()
    val appStyles by viewModel.appStyleRules.collectAsState()

    var subTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Auto-Edit", "Dictionary", "Snippets", "Styles")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Wispr Flow Intelligence",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = subTab == idx,
                    onClick = { subTab = idx },
                    label = { Text(label) }
                )
            }
        }

        when (subTab) {
            0 -> AutoEditAndAiSection(viewModel, settings)
            1 -> DictionarySection(viewModel, dictEntries)
            2 -> SnippetsSection(viewModel, snippets)
            3 -> StylesAndCommandSection(viewModel, settings, appStyles)
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AutoEditAndAiSection(
    viewModel: FlowViewModel,
    settings: com.cohere.flow.data.FlowSettings
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Real-Time Local Auto-Edits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ToggleRow("Remove Filler Words & Stutters", "Strips um, uh, repeated words on top of Cohere Clean mode", settings.removeFillers) {
                viewModel.updateSettings { s -> s.copy(removeFillers = it) }
            }
            ToggleRow("Resolve Self-Corrections", "\"meet at 2, actually 3\" → \"meet at 3\"; \"scratch that\"", settings.resolveSelfCorrections) {
                viewModel.updateSettings { s -> s.copy(resolveSelfCorrections = it) }
            }
            ToggleRow("Smart Spoken Lists", "Converts \"first ..., second ..., third ...\" & \"bullet point ...\"", settings.formatSpokenLists) {
                viewModel.updateSettings { s -> s.copy(formatSpokenLists = it) }
            }
            ToggleRow("Spoken Formatting", "\"new line\", \"new paragraph\"", settings.parseSpokenFormatting) {
                viewModel.updateSettings { s -> s.copy(parseSpokenFormatting = it) }
            }
            ToggleRow("Whisper Mode (Quiet Speech AGC)", "High-gain soft limiter for whispering in public or meetings", settings.whisperMode) {
                viewModel.updateSettings { s -> s.copy(whisperMode = it) }
            }
            ToggleRow("Word-Level Timestamps", "Uses Cohere Transcribe 2's 10ms boundary head for clickable replay & SRT", settings.computeWordTimestamps) {
                viewModel.updateSettings { s -> s.copy(computeWordTimestamps = it) }
            }
            ToggleRow("Save Audio Recordings (1 TB)", "Keeps local WAV recordings for every dictation & voice note", settings.saveAudioRecordings) {
                viewModel.updateSettings { s -> s.copy(saveAudioRecordings = it) }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = if (settings.vadAutoStopSec <= 0.1f) "VAD Silence Auto-Stop: Manual Stop" else "VAD Silence Auto-Stop: ${"%.1f".format(settings.vadAutoStopSec)}s silence",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = settings.vadAutoStopSec,
                onValueChange = { v -> viewModel.updateSettings { s -> s.copy(vadAutoStopSec = if (v < 0.8f) 0f else v) } },
                valueRange = 0f..4.0f,
                steps = 7
            )
        }
    }

    // Optional AI Stylist / Semantic Command Mode LLM
    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleRow(
                "AI Stylist & Semantic Command Mode (LLM)",
                "Optional OpenAI/Cohere/Ollama endpoint for tone shifts, translations & summaries",
                settings.llmPostEditEnabled
            ) {
                viewModel.updateSettings { s -> s.copy(llmPostEditEnabled = it) }
            }
            if (settings.llmPostEditEnabled) {
                OutlinedTextField(
                    value = settings.llmEndpointUrl,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(llmEndpointUrl = v) } },
                    label = { Text("Chat Completions URL") },
                    placeholder = { Text("https://api.cohere.com/compatibility/v1/chat/completions") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = settings.llmApiKey,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(llmApiKey = v) } },
                    label = { Text("API Key (leave blank for local Ollama)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = settings.llmModelName,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(llmModelName = v) } },
                    label = { Text("Model Name") },
                    placeholder = { Text("command-a-03-2025") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DictionarySection(
    viewModel: FlowViewModel,
    entries: List<com.cohere.flow.data.DictionaryEntryEntity>
) {
    var spoken by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Personal Dictionary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Add names, acronyms, and jargon. Cohere Flow also auto-learns corrections you make.",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
            OutlinedTextField(
                value = spoken,
                onValueChange = { spoken = it },
                label = { Text("Spoken / Misheard Form (e.g. cube control)") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = replacement,
                onValueChange = { replacement = it },
                label = { Text("Correct Spelling (e.g. kubectl)") },
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    viewModel.addDictionaryRule(spoken, replacement)
                    spoken = ""
                    replacement = ""
                },
                enabled = spoken.isNotBlank() && replacement.isNotBlank()
            ) { Text("Add to Dictionary") }
        }
    }

    entries.forEach { entry ->
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${entry.spokenForm}  →  ${entry.replacement}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (entry.autoLearned) {
                        Text("Auto-learned", style = MaterialTheme.typography.labelSmall, color = FlowColors.EmeraldPrimary)
                    }
                }
                IconButton(onClick = { viewModel.deleteDictionaryRule(entry) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun SnippetsSection(
    viewModel: FlowViewModel,
    snippets: List<com.cohere.flow.data.SnippetEntity>
) {
    var trigger by remember { mutableStateOf("") }
    var expansion by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Voice Snippets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Say a trigger phrase to insert reusable blocks. Variables: {date}, {time}, {datetime}, {clipboard}.",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
            OutlinedTextField(
                value = trigger,
                onValueChange = { trigger = it },
                label = { Text("Trigger Phrase (e.g. my calendar link)") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = expansion,
                onValueChange = { expansion = it },
                label = { Text("Expanded Text") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Button(
                onClick = {
                    viewModel.addSnippet(trigger, expansion)
                    trigger = ""
                    expansion = ""
                },
                enabled = trigger.isNotBlank() && expansion.isNotBlank()
            ) { Text("Save Snippet") }
        }
    }

    snippets.forEach { snip ->
        Card(
            colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
            shape = RoundedCornerShape(14.dp),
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
                        text = "\"${snip.triggerPhrase}\"  •  used ${snip.usageCount}×",
                        style = MaterialTheme.typography.titleSmall,
                        color = FlowColors.EmeraldPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = snip.expansion,
                        style = MaterialTheme.typography.bodySmall,
                        color = FlowColors.TextSecondary
                    )
                }
                Switch(checked = snip.isEnabled, onCheckedChange = { viewModel.toggleSnippet(snip) })
                IconButton(onClick = { viewModel.deleteSnippet(snip) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun StylesAndCommandSection(
    viewModel: FlowViewModel,
    settings: com.cohere.flow.data.FlowSettings,
    customRules: List<com.cohere.flow.data.AppStyleEntity>
) {
    var pkgName by remember { mutableStateOf("") }
    var appLabel by remember { mutableStateOf("") }
    var chosenStyle by remember { mutableStateOf(WritingStyle.PROFESSIONAL) }

    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Default Writing Style", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "In Auto mode, Cohere Flow automatically detects WhatsApp/Messages (Casual), Slack/Teams (Concise), Gmail/LinkedIn (Professional), Termux/GitHub (Code), and Obsidian/Notes (Verbatim).",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WritingStyle.entries.forEach { st ->
                    FilterChip(
                        selected = settings.defaultStyle == st,
                        onClick = { viewModel.updateSettings { s -> s.copy(defaultStyle = st) } },
                        label = { Text("${st.displayName} — ${st.shortDesc}") }
                    )
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Custom Per-App Style Rule", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = pkgName,
                onValueChange = { pkgName = it },
                label = { Text("Android Package (e.g. com.whatsapp)") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = appLabel,
                onValueChange = { appLabel = it },
                label = { Text("App Name (e.g. WhatsApp)") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(WritingStyle.CASUAL, WritingStyle.PROFESSIONAL, WritingStyle.CONCISE, WritingStyle.CODE).forEach { st ->
                    FilterChip(
                        selected = chosenStyle == st,
                        onClick = { chosenStyle = st },
                        label = { Text(st.id) }
                    )
                }
            }
            Button(
                onClick = {
                    viewModel.upsertAppStyle(pkgName, appLabel, chosenStyle)
                    pkgName = ""
                    appLabel = ""
                },
                enabled = pkgName.isNotBlank()
            ) { Text("Save App Rule") }

            customRules.forEach { rule ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${rule.appLabel} (${rule.packageName}) → ${rule.styleId}", style = MaterialTheme.typography.bodySmall)
                    IconButton(onClick = { viewModel.deleteAppStyle(rule) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextSecondary)
                    }
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Voice Command Mode Cheat Sheet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = FlowColors.VioletCommand)
            Text(
                "Long-press the Floating Bubble (or tap ✦) while text is selected or focused:\n" +
                    "• Offline Instant: \"undo\", \"delete last sentence\", \"delete last word\", \"uppercase\", \"lowercase\", \"title case\", \"turn into bullet points\", \"numbered list\", \"join lines\", \"wrap in quotes\", \"code block\", \"make concise\", \"clear\"\n" +
                    "• With AI Stylist LLM: \"make this warmer\", \"translate to Spanish\", \"summarize in 3 bullets\", \"draft a polite decline\"",
                style = MaterialTheme.typography.bodySmall,
                color = FlowColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ToggleRow(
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
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = FlowColors.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
