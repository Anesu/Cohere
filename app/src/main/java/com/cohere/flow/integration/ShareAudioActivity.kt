package com.cohere.flow.integration

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.WordTimestampAligner
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.ui.theme.CohereFlowTheme

/**
 * Receives shared audio files (WhatsApp voice notes, Samsung Voice Recorder clips, MP3/M4A/OGG/WAV)
 * and transcribes them locally with Cohere Transcribe 2 + word-level timestamps & SRT export!
 */
class ShareAudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val audioUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        setContent {
            CohereFlowTheme {
                var loading by remember { mutableStateOf(true) }
                var error by remember { mutableStateOf<String?>(null) }
                var entry by remember { mutableStateOf<DictationEntryEntity?>(null) }

                LaunchedEffect(audioUri) {
                    if (audioUri == null) {
                        error = "No audio file received."
                        loading = false
                        return@LaunchedEffect
                    }
                    val res = CohereFlowApp.instance.coordinator.transcribeAudioUri(audioUri)
                    if (res.isSuccess) {
                        entry = res.getOrThrow()
                    } else {
                        error = res.exceptionOrNull()?.message ?: "Transcription failed"
                    }
                    loading = false
                }

                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Cohere Transcribe 2 — Audio Import",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(Modifier.height(16.dp))

                        when {
                            loading -> {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text("Decoding audio & transcribing on-device...")
                            }
                            error != null -> {
                                Text(error!!, color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { finish() }) { Text("Close") }
                            }
                            entry != null -> {
                                val e = entry!!
                                Text(
                                    text = "${e.wordCount} words • ${e.latencyMs}ms • ${e.modelId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(e.finalText, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(20.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            CohereFlowApp.instance.coordinator.copyToClipboard(e.finalText)
                                            finish()
                                        }
                                    ) { Text("Copy Text") }
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            val srt = WordTimestampAligner.toSrt(e.parsedWordTimestamps())
                                            CohereFlowApp.instance.coordinator.copyToClipboard(srt)
                                            finish()
                                        }
                                    ) { Text("Copy SRT") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
