package com.cohere.flow.ui.screens

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.asr.WordTimestampAligner
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.theme.FlowColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(viewModel: FlowViewModel) {
    val entries by viewModel.history.collectAsState()
    val query by viewModel.searchQuery.collectAsState()

    var playingEntryId by remember { mutableStateOf<Long?>(null) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    val mediaPlayer = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayer.release() }
        }
    }

    fun playAudioAt(entry: DictationEntryEntity, seekMs: Int = 0) {
        val path = entry.audioFilePath ?: return
        if (!File(path).exists()) return
        runCatching {
            mediaPlayer.reset()
            mediaPlayer.setDataSource(path)
            mediaPlayer.prepare()
            if (seekMs > 0) mediaPlayer.seekTo(seekMs)
            mediaPlayer.setOnCompletionListener { playingEntryId = null }
            mediaPlayer.start()
            playingEntryId = entry.id
        }
    }

    fun stopAudio() {
        runCatching {
            if (mediaPlayer.isPlaying) mediaPlayer.stop()
        }
        playingEntryId = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "History & Voice Notes",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = { viewModel.clearHistory() }) { Text("Clear All") }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.setSearchQuery(it) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Text("Search transcripts & voice notes...") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (entries.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("No dictations yet", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Everything you dictate or share from WhatsApp/Voice Recorder is stored privately on-device with clickable word timestamps and SRT export.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FlowColors.TextSecondary
                    )
                }
            }
        } else {
            val fmt = remember { SimpleDateFormat("MMM d • h:mm a", Locale.US) }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(entries, key = { it.id }) { entry ->
                    val isExpanded = expandedId == entry.id
                    val isPlaying = playingEntryId == entry.id
                    val hasAudio = entry.audioFilePath?.let { File(it).exists() } == true
                    val timestamps = remember(entry.wordTimestampsJson) { entry.parsedWordTimestamps() }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedId = if (isExpanded) null else entry.id }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${fmt.format(Date(entry.timestampMs))}  •  ${entry.targetAppLabel ?: "Dictation"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FlowColors.EmeraldPrimary
                                )
                                Text(
                                    text = "${entry.wordCount}w • ${entry.latencyMs}ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FlowColors.TextSecondary
                                )
                            }

                            Text(
                                text = entry.finalText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = FlowColors.TextPrimary
                            )

                            if (isExpanded) {
                                if (entry.rawTranscript != entry.finalText) {
                                    Text(
                                        text = "Raw ASR: ${entry.rawTranscript}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FlowColors.TextSecondary
                                    )
                                }

                                // Interactive clickable Word Timestamps! Tap any word to jump audio playback!
                                if (timestamps.isNotEmpty()) {
                                    Text(
                                        text = "Word Timestamps (tap any word to jump audio):",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FlowColors.SkyWhisper
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        timestamps.take(60).forEach { wt ->
                                            Text(
                                                text = "${wt.word} (${"%.1f".format(wt.startSec)}s)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = FlowColors.TextPrimary,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(FlowColors.SurfaceElevated)
                                                    .clickable(enabled = hasAudio) {
                                                        playAudioAt(entry, (wt.startSec * 1000f).toInt())
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (hasAudio) {
                                        OutlinedButton(onClick = { if (isPlaying) stopAudio() else playAudioAt(entry, 0) }) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(if (isPlaying) " Stop" else " Play")
                                        }
                                    }
                                    OutlinedButton(onClick = { viewModel.copyText(entry.finalText) }) {
                                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                                        Text(" Copy")
                                    }
                                    if (timestamps.isNotEmpty()) {
                                        OutlinedButton(onClick = {
                                            viewModel.copyText(WordTimestampAligner.toSrt(timestamps))
                                        }) { Text("SRT") }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { viewModel.deleteHistoryEntry(entry) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
