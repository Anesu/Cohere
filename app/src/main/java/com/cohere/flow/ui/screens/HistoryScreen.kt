package com.cohere.flow.ui.screens

import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cohere.flow.asr.WordTimestampAligner
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.components.ChevronFriezeDivider
import com.cohere.flow.ui.components.StoneCard
import com.cohere.flow.ui.theme.FlowColors
import com.cohere.flow.ui.theme.GoldenSpace
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(viewModel: FlowViewModel) {
    val entries by viewModel.history.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val scope = rememberCoroutineScope()

    var playingEntryId by remember { mutableStateOf<Long?>(null) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var currentTempAudioFile by remember { mutableStateOf<File?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val mediaPlayer = remember { MediaPlayer() }
    val vaultReady = remember { viewModel.isVaultHardwareBacked() }

    fun shredActiveTempFile() {
        val prev = currentTempAudioFile
        currentTempAudioFile = null
        viewModel.shredTempPlaybackFile(prev)
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { mediaPlayer.release() }
            shredActiveTempFile()
        }
    }

    fun stopAudio() {
        runCatching { if (mediaPlayer.isPlaying) mediaPlayer.stop() }
        playingEntryId = null
        shredActiveTempFile()
    }

    fun playAudioAt(entry: DictationEntryEntity, seekMs: Int = 0) {
        val path = entry.audioFilePath ?: return
        scope.launch {
            stopAudio()
            val decryptedFile = viewModel.prepareDecryptedPlaybackFile(path) ?: return@launch
            currentTempAudioFile = decryptedFile
            runCatching {
                mediaPlayer.reset()
                mediaPlayer.setDataSource(decryptedFile.absolutePath)
                mediaPlayer.prepare()
                if (seekMs > 0) mediaPlayer.seekTo(seekMs)
                mediaPlayer.setOnCompletionListener {
                    playingEntryId = null
                    shredActiveTempFile()
                }
                mediaPlayer.start()
                playingEntryId = entry.id
            }.onFailure {
                playingEntryId = null
                shredActiveTempFile()
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = FlowColors.SurfaceCard,
            title = { Text("Shred All History?", color = FlowColors.TextPrimary) },
            text = {
                Text(
                    "Permanently deletes all encrypted transcripts and securely zero-shreds all archived voice recordings.",
                    color = FlowColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        stopAudio()
                        viewModel.clearHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FlowColors.TerracottaPulse,
                        contentColor = FlowColors.TextPrimary
                    )
                ) { Text("Shred All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = GoldenSpace.lg, vertical = GoldenSpace.md),
        verticalArrangement = Arrangement.spacedBy(GoldenSpace.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "History",
                    style = MaterialTheme.typography.headlineMedium,
                    color = FlowColors.SoapstoneGold
                )
                if (vaultReady) {
                    Spacer(Modifier.width(GoldenSpace.sm))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(GoldenSpace.radiusSm))
                            .background(FlowColors.MalachiteDeep.copy(alpha = 0.65f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "AES-256 Encrypted",
                            tint = FlowColors.MalachiteReady,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "AES-256",
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowColors.MalachiteReady
                        )
                    }
                }
            }
            if (entries.isNotEmpty()) {
                TextButton(onClick = { showClearConfirm = true }) {
                    Text("Shred", color = FlowColors.TerracottaPulse)
                }
            }
        }

        AnimatedVisibility(visible = entries.isNotEmpty() || query.isNotBlank()) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setSearchQuery(it) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = FlowColors.SoapstoneGold) },
                placeholder = { Text("Search...", color = FlowColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(GoldenSpace.radiusLg),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FlowColors.SoapstoneGold,
                    unfocusedBorderColor = FlowColors.BorderSubtle
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (entries.isEmpty()) {
            StoneCard(modifier = Modifier.fillMaxWidth()) {
                ChevronFriezeDivider()
                Spacer(Modifier.height(GoldenSpace.md))
                Text(
                    text = "Silent stone.",
                    style = MaterialTheme.typography.titleMedium,
                    color = FlowColors.SunlitOchre
                )
                Spacer(Modifier.height(GoldenSpace.xs))
                Text(
                    text = "Dictations & shared voice notes appear here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowColors.TextSecondary
                )
            }
        } else {
            val fmt = remember { SimpleDateFormat("MMM d · h:mm a", Locale.US) }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm),
                modifier = Modifier.weight(1f)
            ) {
                items(entries, key = { it.id }) { entry ->
                    val isExpanded = expandedId == entry.id
                    val isPlaying = playingEntryId == entry.id
                    val hasAudio = entry.audioFilePath?.let { File(it).exists() } == true
                    val timestamps = remember(entry.wordTimestampsJson) { entry.parsedWordTimestamps() }

                    StoneCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = com.cohere.flow.ui.components.DzimbaMotion.gentleSpring()
                            ),
                        highlighted = isExpanded,
                        accentBorder = FlowColors.BorderGold,
                        onClick = { expandedId = if (isExpanded) null else entry.id }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = entry.targetAppLabel ?: "Cohere",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlowColors.SoapstoneGold
                            )
                            Text(
                                text = "${fmt.format(Date(entry.timestampMs))} · ${entry.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlowColors.TextMuted
                            )
                        }

                        Spacer(Modifier.height(GoldenSpace.xs))

                        Text(
                            text = entry.finalText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = FlowColors.TextPrimary,
                            maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Progressive disclosure on card tap: word timestamps, raw diff, audio & export icons
                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier.padding(top = GoldenSpace.md),
                                verticalArrangement = Arrangement.spacedBy(GoldenSpace.sm)
                            ) {
                                if (entry.rawTranscript != entry.finalText) {
                                    Text(
                                        text = entry.rawTranscript,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FlowColors.TextSecondary
                                    )
                                }

                                if (timestamps.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        timestamps.take(50).forEach { wt ->
                                            Text(
                                                text = wt.word,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = FlowColors.SunlitOchre,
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
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row {
                                        if (hasAudio) {
                                            IconButton(onClick = { if (isPlaying) stopAudio() else playAudioAt(entry, 0) }) {
                                                Icon(
                                                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                    contentDescription = "Play",
                                                    tint = FlowColors.SoapstoneGold
                                                )
                                            }
                                        }
                                        IconButton(onClick = { viewModel.copyText(entry.finalText) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = FlowColors.TextPrimary, modifier = Modifier.size(18.dp))
                                        }
                                        if (timestamps.isNotEmpty()) {
                                            IconButton(onClick = { viewModel.copyText(WordTimestampAligner.toSrt(timestamps)) }) {
                                                Icon(Icons.Rounded.Subtitles, contentDescription = "Copy SRT", tint = FlowColors.ZambeziMist, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deleteHistoryEntry(entry) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = FlowColors.TextMuted, modifier = Modifier.size(18.dp))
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
