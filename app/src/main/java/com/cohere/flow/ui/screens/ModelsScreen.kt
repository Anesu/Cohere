package com.cohere.flow.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.ExecutionBackend
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.ui.FlowViewModel
import com.cohere.flow.ui.theme.FlowColors

@Composable
fun ModelsScreen(viewModel: FlowViewModel) {
    val settings by viewModel.settings.collectAsState()
    val installed by viewModel.installedModels.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val engineState by viewModel.engineState.collectAsState()

    val usedMb = viewModel.totalModelStorageBytes() / (1024 * 1024)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Cohere Transcribe 2 Models",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Open-weight Apache 2.0 ONNX models running 100% locally on your S26 Ultra • ${usedMb} MB stored",
            style = MaterialTheme.typography.bodySmall,
            color = FlowColors.TextSecondary
        )

        // Inference Provider Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InferenceProvider.entries.forEach { provider ->
                FilterChip(
                    selected = settings.inferenceProvider == provider,
                    onClick = { viewModel.updateSettings { it.copy(inferenceProvider = provider) } },
                    label = {
                        Text(
                            when (provider) {
                                InferenceProvider.ON_DEVICE -> "On-Device"
                                InferenceProvider.COHERE_API -> "Cohere API"
                                InferenceProvider.CUSTOM_VLLM -> "vLLM Server"
                            }
                        )
                    }
                )
            }
        }

        if (settings.inferenceProvider == InferenceProvider.ON_DEVICE) {
            // Keep-Warm 16 GB RAM Residency Card
            Card(
                colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Keep-Warm 16 GB RAM Residency", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Keeps encoder & decoder hot in RAM for instant <10ms dictation start.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FlowColors.TextSecondary
                            )
                        }
                        Switch(
                            checked = settings.keepModelWarmInRam,
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(keepModelWarmInRam = enabled) }
                                if (!enabled) viewModel.unloadModel()
                            }
                        )
                    }

                    // Active loaded model indicator + Unload button
                    if (engineState is CohereOnnxEngine.EngineState.Ready) {
                        val ready = engineState as CohereOnnxEngine.EngineState.Ready
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Loaded: ${ready.variant.displayName} (${ready.numDecoderLayers}L ${if (ready.usesFp16) "FP16" else "FP32"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = FlowColors.EmeraldPrimary
                            )
                            OutlinedButton(onClick = { viewModel.unloadModel() }) { Text("Unload RAM") }
                        }
                    }

                    // CPU Thread Tuning
                    Text(
                        text = "Snapdragon Intra-Op Threads: ${settings.intraOpThreads}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = settings.intraOpThreads.toFloat(),
                        onValueChange = { v -> viewModel.updateSettings { it.copy(intraOpThreads = v.toInt()) } },
                        valueRange = 2f..8f,
                        steps = 5
                    )

                    // Execution Backend
                    Text("ONNX Execution Provider", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExecutionBackend.entries.forEach { ep ->
                            FilterChip(
                                selected = settings.executionBackend == ep,
                                onClick = { viewModel.updateSettings { it.copy(executionBackend = ep) } },
                                label = { Text(ep.id.uppercase()) }
                            )
                        }
                    }
                }
            }

            // All 6 Cohere Transcribe 2 ONNX Variants
            CohereModelVariant.entries.forEach { variant ->
                val isInstalled = variant in installed
                val isSelected = settings.selectedModel == variant
                val dl = downloads[variant]

                Card(
                    colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isSelected) Modifier.border(1.5.dp, FlowColors.EmeraldPrimary, RoundedCornerShape(18.dp))
                            else Modifier
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = variant.displayName + if (variant.recommended) " ★" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) FlowColors.EmeraldPrimary else FlowColors.TextPrimary
                                )
                                Text(
                                    text = variant.tagline,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FlowColors.TextSecondary
                                )
                            }
                        }

                        Text(
                            text = "Disk: ~${variant.approxDiskMb} MB  •  RAM: ~${variant.approxRamMb} MB  •  14 Languages + Timestamps",
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowColors.SkyWhisper
                        )

                        if (dl != null && dl.isDownloading) {
                            LinearProgressIndicator(
                                progress = { dl.fraction },
                                modifier = Modifier.fillMaxWidth()
                            )
                            val mbDone = dl.bytesDownloaded / (1024 * 1024)
                            val mbTot = dl.totalBytes / (1024 * 1024)
                            val speedMb = dl.speedBytesPerSec / (1024f * 1024f)
                            Text(
                                text = "Downloading ${dl.currentFile}: $mbDone / $mbTot MB (${"%.1f".format(speedMb)} MB/s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlowColors.TextSecondary
                            )
                        } else if (dl?.error != null) {
                            Text(
                                text = "Error: ${dl.error}",
                                style = MaterialTheme.typography.labelSmall,
                                color = FlowColors.RoseRecording
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when {
                                dl?.isDownloading == true -> {
                                    OutlinedButton(onClick = { viewModel.cancelDownload(variant) }) {
                                        Text("Cancel")
                                    }
                                }
                                isInstalled -> {
                                    Button(
                                        onClick = { viewModel.selectAndLoadModel(variant) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isSelected) FlowColors.EmeraldDeep else FlowColors.EmeraldPrimary
                                        )
                                    ) {
                                        Text(if (isSelected) "Active (Reload)" else "Activate & Load")
                                    }
                                    OutlinedButton(onClick = { viewModel.deleteModel(variant) }) {
                                        Text("Delete")
                                    }
                                }
                                else -> {
                                    Button(onClick = { viewModel.downloadModel(variant) }) {
                                        Text("Download (~${variant.approxDiskMb} MB)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Remote Cohere API / Self-Hosted vLLM Configuration Card
            Card(
                colors = CardDefaults.cardColors(containerColor = FlowColors.SurfaceCard),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (settings.inferenceProvider == InferenceProvider.COHERE_API) "Cohere Cloud API" else "Self-Hosted vLLM Server",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = settings.remoteEndpointUrl,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(remoteEndpointUrl = v) } },
                        label = { Text("Endpoint URL") },
                        placeholder = {
                            Text(
                                if (settings.inferenceProvider == InferenceProvider.COHERE_API)
                                    "https://api.cohere.com/v2/audio/transcriptions"
                                else
                                    "http://192.168.1.50:8000/v1/audio/transcriptions"
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.remoteApiKey,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(remoteApiKey = v) } },
                        label = { Text("API Key / Bearer Token") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.remoteModelName,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(remoteModelName = v) } },
                        label = { Text("Model ID") },
                        placeholder = { Text("transcribe-2.0 or transcribe-2.0-nano") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
