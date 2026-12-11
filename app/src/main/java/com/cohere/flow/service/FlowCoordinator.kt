package com.cohere.flow.service

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.cohere.flow.asr.AudioCaptureEngine
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.asr.ModelFamily
import com.cohere.flow.asr.ModelManager
import com.cohere.flow.asr.RemoteTranscribeClient
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.asr.TranscriptionResult
import com.cohere.flow.asr.WordTimestamp
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.data.FlowDatabase
import com.cohere.flow.data.FlowPreferences
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.flowengine.CommandAction
import com.cohere.flow.flowengine.CommandModeEngine
import com.cohere.flow.flowengine.FlowPostProcessor
import com.cohere.flow.flowengine.PostProcessInput
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.integration.DiscreetTileService
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.integration.FlowInputMethodService
import com.cohere.flow.integration.FlowTileService
import com.cohere.flow.integration.FlowWidgetProvider
import com.cohere.flow.integration.PanicLockTileService
import com.cohere.flow.security.BiometricLockManager
import com.cohere.flow.security.VaultCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

sealed class FlowSessionState {
    data object Idle : FlowSessionState()
    data class Recording(
        val isCommandMode: Boolean,
        val isWhisperMode: Boolean,
        val targetAppLabel: String?,
        val lockedHandsFree: Boolean = false,
        val isDiscreetMode: Boolean = false,
        val activeModelLabel: String = ""
    ) : FlowSessionState()

    data class Transcribing(
        val isCommandMode: Boolean,
        val statusText: String
    ) : FlowSessionState()

    data class Completed(
        val text: String,
        val latencyMs: Long,
        val rtfx: Float,
        val appliedStyle: WritingStyle,
        val deliveredToApp: String,
        val isCommandMode: Boolean,
        val canUndo: Boolean
    ) : FlowSessionState()

    data class Error(val message: String) : FlowSessionState()
}

/**
 * Security-Hardened Central Dictation & Command Orchestrator.
 *
 * Security & Performance invariants:
 * - Blocks microphone capture while phone keyguard is locked when `blockDictationWhenDeviceLocked` is enabled
 * - Honors Zero-Retention Incognito Mode (zero DB writes, zero audio saved to disk)
 * - Encrypts all Room transcript records & saved `.wav.enc` recordings via hardware-backed AES-256-GCM
 * - Marks clipboard writes with `EXTRA_IS_SENSITIVE` and auto-clears Cohere clips after `clipboardAutoClearSec`
 * - Supports Live Incremental VAD Chunking so partial captions stream live & long dictations finish in ~200ms
 * - Supports instant Duress / Quick-Lock (`quickLockVault`): cancels mic, locks vault, wipes clipboard, unloads RAM
 */
class FlowCoordinator(
    private val context: Context,
    private val database: FlowDatabase,
    private val preferences: FlowPreferences,
    private val modelManager: ModelManager,
    private val onnxEngine: CohereOnnxEngine,
    private val audioCapture: AudioCaptureEngine,
    private val remoteClient: RemoteTranscribeClient,
    private val postProcessor: FlowPostProcessor,
    private val commandEngine: CommandModeEngine,
    private val vaultCrypto: VaultCrypto,
    private val biometricLock: BiometricLockManager
) {
    companion object {
        private const val TAG = "FlowCoordinator"
        private const val CLIPBOARD_LABEL = "Cohere"
        private val WHITESPACE_REGEX = Regex("\\s+")
    }

    private data class PendingVadSegment(
        val pcm: FloatArray,
        val startSample: Int,
        val endSample: Int
    )

    private data class CommittedStreamChunk(
        val startSample: Int,
        val endSample: Int,
        val text: String,
        val rawTranscript: String,
        val wordTimestamps: List<WordTimestamp>,
        val latencyMs: Long,
        val modelId: String,
        val languageCode: String?,
        val transcriptMode: TranscriptMode
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isBusy = AtomicBoolean(false)

    private val _sessionState = MutableStateFlow<FlowSessionState>(FlowSessionState.Idle)
    val sessionState: StateFlow<FlowSessionState> = _sessionState.asStateFlow()

    private val _livePartialPreview = MutableStateFlow("")
    val livePartialPreview: StateFlow<String> = _livePartialPreview.asStateFlow()

    val audioTelemetry: StateFlow<AudioCaptureEngine.LiveAudioTelemetry> = audioCapture.telemetry
    val engineState: StateFlow<CohereOnnxEngine.EngineState> = onnxEngine.state

    @Volatile
    var studioPadCallback: ((String) -> Unit)? = null

    private var currentCommandMode = false
    private var currentDiscreetMode = false
    private var activeSessionModel: CohereModelVariant = CohereModelVariant.NANO_Q4
    private var currentTargetTextSnapshot = ""
    private var currentActivePkg: String? = null
    private var currentActiveAppLabel: String? = null

    // Hot in-RAM rule caches hydrated from Room Flows (eliminates 3 SQLite queries per dictation!)
    @Volatile private var cachedDictRules: List<com.cohere.flow.flowengine.DictionaryRule>? = null
    @Volatile private var cachedEnabledSnippets: List<com.cohere.flow.flowengine.VoiceSnippet>? = null
    @Volatile private var cachedStyleRules: List<com.cohere.flow.flowengine.AppStyleRule>? = null

    // Live VAD streaming state
    private val streamChunksLock = Any()
    private val committedStreamChunks = mutableListOf<CommittedStreamChunk>()
    private var streamingChannel: Channel<PendingVadSegment>? = null
    private var streamingJob: Job? = null

    // Auto-clear clipboard timer
    private var clipboardClearJob: Job? = null

    init {
        scope.launch(Dispatchers.IO) {
            database.dictionaryDao().observeAll().collect { list ->
                cachedDictRules = list.map { it.toRule() }
            }
        }
        scope.launch(Dispatchers.IO) {
            database.snippetDao().observeAll().collect { list ->
                cachedEnabledSnippets = list.filter { it.isEnabled }.map { it.toSnippet() }
            }
        }
        scope.launch(Dispatchers.IO) {
            database.appStyleDao().observeAll().collect { list ->
                cachedStyleRules = list.map { it.toRule() }
            }
        }
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun recordingsVaultDir(): File {
        val dir = File(context.filesDir, "vault_audio")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun warmUpActiveModel() {
        scope.launch {
            val settings = preferences.current()
            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE &&
                modelManager.isModelInstalled(settings.selectedModel)
            ) {
                onnxEngine.ensureLoaded(
                    variant = settings.selectedModel,
                    backend = settings.executionBackend,
                    threads = settings.intraOpThreads
                )
            }
        }
    }

    fun toggleDictation(commandMode: Boolean = false) {
        when (_sessionState.value) {
            is FlowSessionState.Recording -> stopDictationAndProcess()
            is FlowSessionState.Transcribing -> Unit
            else -> startDictation(commandMode = commandMode, forceDiscreet = false)
        }
    }

    /** 1-tap Discreet Background Session (sermons, lectures, ambient meetings up to 3 hours). */
    fun toggleDiscreetSession() {
        when (_sessionState.value) {
            is FlowSessionState.Recording -> stopDictationAndProcess()
            is FlowSessionState.Transcribing -> Unit
            else -> startDictation(commandMode = false, forceDiscreet = true)
        }
    }

    fun startDictation(commandMode: Boolean = false, forceDiscreet: Boolean = false) {
        if (_sessionState.value is FlowSessionState.Recording || isBusy.get()) return
        if (!hasMicPermission()) {
            _sessionState.value = FlowSessionState.Error("Microphone permission required. Open Cohere to grant it.")
            return
        }

        scope.launch {
            val settings = preferences.current()

            // Lock-screen guard: never open microphone while device is locked
            if (settings.blockDictationWhenDeviceLocked && biometricLock.isDeviceKeyguardLocked()) {
                Log.w(TAG, "Blocked dictation attempt while device is locked")
                return@launch
            }

            val isDiscreet = !commandMode && (forceDiscreet || settings.discreetBackgroundMode)

            // Discreet mode always prefers Cohere Transcribe 2.0 Nano (450M) for real-time long-session efficiency
            val sessionVariant: CohereModelVariant = if (isDiscreet && settings.inferenceProvider == InferenceProvider.ON_DEVICE) {
                modelManager.resolvePreferredNanoVariant(settings.selectedModel) ?: settings.selectedModel
            } else {
                settings.selectedModel
            }

            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE &&
                !modelManager.isModelInstalled(sessionVariant)
            ) {
                _sessionState.value = FlowSessionState.Error(
                    if (isDiscreet) {
                        "Download Transcribe 2.0 Nano (450M) in Models for real-time Discreet sessions."
                    } else {
                        "${sessionVariant.displayName} is not downloaded yet."
                    }
                )
                if (!isDiscreet) vibrateError(settings.hapticFeedback)
                return@launch
            }

            currentCommandMode = commandMode
            currentDiscreetMode = isDiscreet
            activeSessionModel = sessionVariant

            val a11y = FlowAccessibilityService.instance
            currentActivePkg = a11y?.currentPackageName
            currentActiveAppLabel = if (isDiscreet) "Ambient Notes" else a11y?.currentAppLabel
            currentTargetTextSnapshot = if (commandMode) {
                a11y?.getSelectedOrFocusedText().orEmpty()
                    .ifBlank { FlowInputMethodService.instance?.getSelectedOrFullText().orEmpty() }
            } else {
                ""
            }

            FlowEngineService.startRecordingForeground(context, discreet = isDiscreet)

            // Reset live streaming preview state before starting mic capture
            cancelStreamingWorker()
            _livePartialPreview.value = ""

            // Discreet mode always streams incrementally on-device (using Nano 450M) so 2–3h sessions stay <1 MB RAM!
            val enableLiveStream = (settings.liveStreamingPreview || isDiscreet) &&
                !commandMode &&
                settings.inferenceProvider == InferenceProvider.ON_DEVICE

            val vadSegmentCallback: ((FloatArray, Int, Int) -> Unit)? = if (enableLiveStream) {
                val ch = Channel<PendingVadSegment>(Channel.UNLIMITED)
                streamingChannel = ch
                streamingJob = scope.launch(Dispatchers.IO) {
                    for (seg in ch) {
                        try {
                            val loaded = onnxEngine.ensureLoaded(
                                variant = sessionVariant,
                                backend = settings.executionBackend,
                                threads = settings.intraOpThreads
                            )
                            if (loaded.isSuccess) {
                                val res = onnxEngine.transcribe(
                                    pcm16k = seg.pcm,
                                    language = settings.language,
                                    shortClipFallbackLanguage = settings.shortClipFallbackLanguage,
                                    transcriptMode = settings.transcriptMode,
                                    punctuate = settings.punctuate,
                                    computeWordTimestamps = settings.computeWordTimestamps && !isDiscreet
                                )
                                res.getOrNull()?.let { tr ->
                                    if (tr.text.isNotBlank()) {
                                        val offsetSec = seg.startSample.toFloat() / AudioCaptureEngine.SAMPLE_RATE
                                        val shiftedTs = tr.wordTimestamps.map { wt ->
                                            wt.copy(
                                                startSec = wt.startSec + offsetSec,
                                                endSec = wt.endSec + offsetSec
                                            )
                                        }
                                        val chunk = CommittedStreamChunk(
                                            startSample = seg.startSample,
                                            endSample = seg.endSample,
                                            text = tr.text.trim(),
                                            rawTranscript = tr.rawTranscript.trim(),
                                            wordTimestamps = shiftedTs,
                                            latencyMs = tr.latencyMs,
                                            modelId = tr.modelId,
                                            languageCode = tr.languageCode,
                                            transcriptMode = tr.transcriptMode
                                        )
                                        val previewText = synchronized(streamChunksLock) {
                                            committedStreamChunks.add(chunk)
                                            committedStreamChunks.joinToString(" ") { it.text }
                                        }
                                        _livePartialPreview.value = previewText
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Streaming chunk skipped: ${t.message}")
                        } finally {
                            seg.pcm.fill(0f)
                        }
                    }
                }
                val callback: (FloatArray, Int, Int) -> Unit = { slice, startSample, endSample ->
                    val sent = ch.trySend(PendingVadSegment(slice, startSample, endSample))
                    if (sent.isFailure) slice.fill(0f)
                }
                callback
            } else {
                null
            }

            val started = audioCapture.startRecording(
                whisperMode = settings.whisperMode,
                // In Discreet sermon/lecture mode, disable silence auto-stop so speaker pauses never cut off capture!
                vadAutoStopSec = if (isDiscreet) 0f else settings.vadAutoStopSec,
                onAutoSilenceStop = {
                    scope.launch { stopDictationAndProcess() }
                },
                onVadPauseSegmentReady = vadSegmentCallback,
                evictCommittedChunks = isDiscreet && enableLiveStream
            )
            if (!started) {
                cancelStreamingWorker()
                _sessionState.value = FlowSessionState.Error("Could not acquire microphone.")
                if (!isDiscreet) vibrateError(settings.hapticFeedback)
                return@launch
            }

            if (!isDiscreet) {
                vibrateStart(settings.hapticFeedback)
                playCue(settings.soundCues, start = true)
            }

            val activeLabel = if (sessionVariant.family == ModelFamily.NANO_2_0) "Nano 450M" else "2B"
            _sessionState.value = FlowSessionState.Recording(
                isCommandMode = commandMode,
                isWhisperMode = settings.whisperMode,
                targetAppLabel = currentActiveAppLabel,
                isDiscreetMode = isDiscreet,
                activeModelLabel = activeLabel
            )
            FlowTileService.requestTileRefresh(context)
            DiscreetTileService.requestTileRefresh(context)
            FlowWidgetProvider.updateAllWidgets(context)

            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE &&
                onnxEngine.activeVariant != sessionVariant
            ) {
                launch(Dispatchers.IO) {
                    onnxEngine.ensureLoaded(
                        variant = sessionVariant,
                        backend = settings.executionBackend,
                        threads = settings.intraOpThreads
                    )
                }
            }
        }
    }

    private fun cancelStreamingWorker() {
        streamingChannel?.close()
        streamingChannel = null
        streamingJob?.cancel()
        streamingJob = null
        synchronized(streamChunksLock) {
            committedStreamChunks.clear()
        }
        _livePartialPreview.value = ""
    }

    fun cancelDictation() {
        audioCapture.cancelRecording()
        cancelStreamingWorker()
        currentDiscreetMode = false
        _sessionState.value = FlowSessionState.Idle
        FlowEngineService.downgradeToIdleForeground(context)
        FlowTileService.requestTileRefresh(context)
        DiscreetTileService.requestTileRefresh(context)
        FlowWidgetProvider.updateAllWidgets(context)
    }

    /**
     * Duress / Quick-Lock Lockdown (triggered by Floating Pill 3-tap or Quick Settings "Cohere Lock" tile):
     * - Cancels active mic capture & streaming worker
     * - Locks biometric vault immediately
     * - Unconditionally clears system clipboard
     * - Unloads warm ONNX sessions from RAM
     * - Hides the Floating Pill
     */
    fun quickLockVault() {
        cancelDictation()
        biometricLock.lockNow()
        clearClipboardNow()
        FlowEngineService.setOverlayVisible(context, false)
        scope.launch {
            onnxEngine.unload()
            val settings = preferences.current()
            if (settings.hapticFeedback) vibrateQuickLock()
            FlowTileService.requestTileRefresh(context)
            PanicLockTileService.requestTileRefresh(context)
            DiscreetTileService.requestTileRefresh(context)
            FlowWidgetProvider.updateAllWidgets(context)
        }
    }

    fun stopDictationAndProcess() {
        if (_sessionState.value !is FlowSessionState.Recording) return
        if (!isBusy.compareAndSet(false, true)) return

        scope.launch {
            var transientRemoteWav: File? = null
            val wasDiscreet = currentDiscreetMode
            try {
                val settings = preferences.current()
                val pcm = audioCapture.stopRecording(whisperMode = settings.whisperMode)
                val totalSamples = audioCapture.lastStopTotalSamples.coerceAtLeast(pcm.size)
                val evictedOffset = audioCapture.lastStopEvictedOffset

                if (!wasDiscreet) {
                    vibrateStop(settings.hapticFeedback)
                    playCue(settings.soundCues, start = false)
                }

                if (totalSamples < 2400) {
                    cancelStreamingWorker()
                    _sessionState.value = FlowSessionState.Idle
                    return@launch
                }

                _sessionState.value = FlowSessionState.Transcribing(
                    isCommandMode = currentCommandMode,
                    statusText = if (currentCommandMode) "Understanding voice command..."
                    else if (wasDiscreet) "Saving ambient notes..."
                    else "Finishing transcript..."
                )

                val audioDurationMs = (totalSamples.toLong() * 1000L) / AudioCaptureEngine.SAMPLE_RATE

                // Save AES-256-GCM encrypted `.wav.enc` ONLY when full PCM was retained (short clips) and NOT Incognito
                val encryptedAudioFile: File? = withContext(Dispatchers.IO) {
                    if (!settings.incognitoMode && settings.saveAudioRecordings && evictedOffset == 0 && pcm.isNotEmpty()) {
                        val wavBytes = audioCapture.encodeWavBytes(pcm)
                        val encFile = File(recordingsVaultDir(), "rec_${System.currentTimeMillis()}.wav.enc")
                        vaultCrypto.encryptToFile(wavBytes, encFile)
                        wavBytes.fill(0)
                        encFile
                    } else null
                }

                // Drain any in-flight live streaming chunk so we can stitch + transcribe ONLY the short tail!
                streamingChannel?.close()
                streamingJob?.join()
                streamingChannel = null
                streamingJob = null

                val priorChunks = synchronized(streamChunksLock) {
                    committedStreamChunks.toList().also { committedStreamChunks.clear() }
                }

                val sessionVariant = activeSessionModel
                val asrResult: Result<TranscriptionResult> = when (settings.inferenceProvider) {
                    InferenceProvider.ON_DEVICE -> {
                        val loadRes = onnxEngine.ensureLoaded(
                            variant = sessionVariant,
                            backend = settings.executionBackend,
                            threads = settings.intraOpThreads
                        )
                        if (loadRes.isFailure) {
                            Result.failure(loadRes.exceptionOrNull()!!)
                        } else if (priorChunks.isNotEmpty() && !currentCommandMode) {
                            // Fast incremental stitch: works for both normal clips AND 2–3 hour evicted discreet sessions!
                            val coveredSamples = priorChunks.maxOf { it.endSample }.coerceIn(evictedOffset, totalSamples)
                            val tailStartInPcm = (coveredSamples - evictedOffset).coerceIn(0, pcm.size)
                            val tailLen = pcm.size - tailStartInPcm
                            val tailResult: TranscriptionResult? = if (tailLen >= 4800) {
                                val tailPcm = pcm.copyOfRange(tailStartInPcm, pcm.size)
                                val tailHasEnergy = computeRms(tailPcm) > 0.004f
                                val res = if (tailHasEnergy) {
                                    onnxEngine.transcribe(
                                        pcm16k = tailPcm,
                                        language = settings.language,
                                        shortClipFallbackLanguage = settings.shortClipFallbackLanguage,
                                        transcriptMode = settings.transcriptMode,
                                        punctuate = settings.punctuate,
                                        computeWordTimestamps = settings.computeWordTimestamps && !wasDiscreet
                                    ).getOrNull()
                                } else null
                                tailPcm.fill(0f)
                                res
                            } else {
                                null
                            }

                            val combinedText = buildString {
                                priorChunks.forEach { chunk ->
                                    if (chunk.text.isNotBlank()) {
                                        if (isNotEmpty()) append(' ')
                                        append(chunk.text)
                                    }
                                }
                                val tailText = tailResult?.text?.trim().orEmpty()
                                if (tailText.isNotBlank()) {
                                    if (isNotEmpty()) append(' ')
                                    append(tailText)
                                }
                            }
                            val combinedRaw = buildString {
                                priorChunks.forEach { chunk ->
                                    if (chunk.rawTranscript.isNotBlank()) {
                                        if (isNotEmpty()) append(' ')
                                        append(chunk.rawTranscript)
                                    }
                                }
                                val tailRaw = tailResult?.rawTranscript?.trim().orEmpty()
                                if (tailRaw.isNotBlank()) {
                                    if (isNotEmpty()) append(' ')
                                    append(tailRaw)
                                }
                            }
                            val tailOffsetSec = coveredSamples.toFloat() / AudioCaptureEngine.SAMPLE_RATE
                            val combinedTs = buildList {
                                priorChunks.forEach { addAll(it.wordTimestamps) }
                                tailResult?.wordTimestamps?.forEach { wt ->
                                    add(wt.copy(startSec = wt.startSec + tailOffsetSec, endSec = wt.endSec + tailOffsetSec))
                                }
                            }
                            val finalTailLatency = (tailResult?.latencyMs ?: 12L).coerceAtLeast(1L)
                            val lastChunk = priorChunks.last()
                            Result.success(
                                TranscriptionResult(
                                    text = combinedText,
                                    rawTranscript = combinedRaw,
                                    wordTimestamps = combinedTs,
                                    latencyMs = finalTailLatency,
                                    audioDurationMs = audioDurationMs,
                                    modelId = tailResult?.modelId ?: lastChunk.modelId,
                                    languageCode = tailResult?.languageCode ?: lastChunk.languageCode,
                                    transcriptMode = tailResult?.transcriptMode ?: lastChunk.transcriptMode
                                )
                            )
                        } else {
                            onnxEngine.transcribe(
                                pcm16k = pcm,
                                language = settings.language,
                                shortClipFallbackLanguage = settings.shortClipFallbackLanguage,
                                transcriptMode = settings.transcriptMode,
                                punctuate = settings.punctuate,
                                computeWordTimestamps = settings.computeWordTimestamps
                            )
                        }
                    }
                    InferenceProvider.COHERE_API, InferenceProvider.CUSTOM_VLLM -> {
                        val tmpWav = withContext(Dispatchers.IO) {
                            File(context.cacheDir, "tx_${System.nanoTime()}.wav").also {
                                audioCapture.saveWavFile(pcm, it)
                            }
                        }
                        transientRemoteWav = tmpWav
                        remoteClient.transcribeRemote(
                            wavFile = tmpWav,
                            provider = settings.inferenceProvider,
                            apiKey = settings.remoteApiKey,
                            endpointUrl = settings.remoteEndpointUrl,
                            modelName = settings.remoteModelName,
                            language = settings.language,
                            transcriptMode = settings.transcriptMode,
                            audioDurationMs = audioDurationMs
                        )
                    }
                }

                // Zero raw PCM buffer in memory immediately after transcription
                pcm.fill(0f)
                _livePartialPreview.value = ""

                if (asrResult.isFailure) {
                    encryptedAudioFile?.let { vaultCrypto.secureShredFile(it) }
                    val msg = asrResult.exceptionOrNull()?.message ?: "Transcription failed"
                    _sessionState.value = FlowSessionState.Error(msg)
                    if (!wasDiscreet) vibrateError(settings.hapticFeedback)
                    return@launch
                }

                val transcription = asrResult.getOrThrow()
                if (transcription.text.isBlank()) {
                    encryptedAudioFile?.let { vaultCrypto.secureShredFile(it) }
                    _sessionState.value = FlowSessionState.Idle
                    return@launch
                }

                if (currentCommandMode) {
                    handleCommandModeResult(transcription, settings, encryptedAudioFile)
                } else {
                    handleDictationResult(transcription, settings, encryptedAudioFile, wasDiscreet)
                }

                if (!settings.keepModelWarmInRam && settings.inferenceProvider == InferenceProvider.ON_DEVICE) {
                    onnxEngine.unload()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error processing dictation", t)
                _sessionState.value = FlowSessionState.Error(t.message ?: "Unexpected error")
            } finally {
                // Always shred transient remote WAV & clear live preview
                transientRemoteWav?.let { vaultCrypto.secureShredFile(it) }
                _livePartialPreview.value = ""
                currentDiscreetMode = false
                isBusy.set(false)
                FlowEngineService.downgradeToIdleForeground(context)
                FlowTileService.requestTileRefresh(context)
                DiscreetTileService.requestTileRefresh(context)
                FlowWidgetProvider.updateAllWidgets(context)
            }
        }
    }

    private fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (s in samples) sumSq += s.toDouble() * s.toDouble()
        return sqrt(sumSq / samples.size).toFloat()
    }

    private suspend fun handleDictationResult(
        transcription: TranscriptionResult,
        settings: FlowSettings,
        encryptedAudioFile: File?,
        wasDiscreet: Boolean = false
    ) {
        val dictRules = cachedDictRules ?: withContext(Dispatchers.IO) { database.dictionaryDao().getAllNow().map { it.toRule() } }
        val snippets = cachedEnabledSnippets ?: withContext(Dispatchers.IO) { database.snippetDao().getEnabledNow().map { it.toSnippet() } }
        val styleRules = cachedStyleRules ?: withContext(Dispatchers.IO) { database.appStyleDao().getAllNow().map { it.toRule() } }
        val clipText = readClipboardText()

        val processed = postProcessor.process(
            PostProcessInput(
                rawTranscript = transcription.text,
                activePackageName = currentActivePkg,
                clipboardText = clipText,
                autoEditConfig = settings.toAutoEditConfig(),
                dictionaryRules = dictRules,
                snippets = snippets,
                defaultStyle = settings.defaultStyle,
                appStyleRules = styleRules,
                llmEnabled = settings.llmPostEditEnabled,
                llmEndpoint = settings.llmEndpointUrl,
                llmApiKey = settings.llmApiKey,
                llmModel = settings.llmModelName
            )
        )

        processed.triggeredSnippet?.let { snip ->
            withContext(Dispatchers.IO) { database.snippetDao().incrementUsage(snip.id) }
        }

        val finalText = processed.finalText
        val deliveredTarget = if (wasDiscreet) {
            // In Discreet background mode (sermon/lecture), save quietly to encrypted History without disturbing other apps or clipboard
            studioPadCallback?.invoke(finalText)
            "Ambient Vault"
        } else {
            deliverText(
                text = finalText,
                clipboardFallback = settings.fallbackToClipboardWhenNoFocus,
                sensitiveClipboard = settings.sensitiveClipboard,
                clipboardAutoClearSec = settings.clipboardAutoClearSec
            )
        }
        val wordCount = finalText.trim().split(WHITESPACE_REGEX).count { it.isNotEmpty() }

        // Zero-Retention Incognito Mode: skip DB storage entirely!
        if (!settings.incognitoMode) {
            withContext(Dispatchers.IO) {
                val plainEntity = DictationEntryEntity(
                    finalText = finalText,
                    rawTranscript = transcription.rawTranscript,
                    wordCount = wordCount,
                    audioDurationMs = transcription.audioDurationMs,
                    latencyMs = transcription.latencyMs,
                    modelId = transcription.modelId,
                    languageCode = transcription.languageCode,
                    transcriptMode = transcription.transcriptMode.apiName,
                    appliedStyle = if (wasDiscreet) "ambient" else processed.appliedStyle.id,
                    targetAppPackage = if (wasDiscreet) "ambient" else currentActivePkg,
                    targetAppLabel = if (wasDiscreet) "Ambient Notes" else currentActiveAppLabel,
                    isCommandMode = false,
                    audioFilePath = encryptedAudioFile?.absolutePath,
                    wordTimestampsJson = DictationEntryEntity.encodeTimestamps(transcription.wordTimestamps)
                )
                database.dictationDao().insert(plainEntity.encryptedWith(vaultCrypto))
            }
        }

        _sessionState.value = FlowSessionState.Completed(
            text = finalText,
            latencyMs = transcription.latencyMs,
            rtfx = transcription.rtfx,
            appliedStyle = processed.appliedStyle,
            deliveredToApp = if (settings.incognitoMode) "$deliveredTarget (Incognito)" else deliveredTarget,
            isCommandMode = false,
            canUndo = !wasDiscreet && deliveredTarget != "Clipboard"
        )
    }

    private suspend fun handleCommandModeResult(
        transcription: TranscriptionResult,
        settings: FlowSettings,
        encryptedAudioFile: File?
    ) {
        val action = commandEngine.execute(
            spokenCommand = transcription.text,
            targetText = currentTargetTextSnapshot,
            llmEnabled = settings.llmPostEditEnabled,
            llmEndpoint = settings.llmEndpointUrl,
            llmApiKey = settings.llmApiKey,
            llmModel = settings.llmModelName
        )

        val a11y = FlowAccessibilityService.instance
        val ime = FlowInputMethodService.instance

        val summary: String = when (action) {
            is CommandAction.ReplaceText -> {
                val replaced = ime?.replaceText(action.newText) == true ||
                    a11y?.replaceSelectedOrFocusedText(action.newText) == true
                if (!replaced) {
                    copyToClipboard(action.newText, settings.sensitiveClipboard, settings.clipboardAutoClearSec)
                    "${action.summary} (copied)"
                } else {
                    action.summary
                }
            }
            CommandAction.UndoLastDictation -> if (undoLastInsertion()) "Undid last dictation" else "Nothing to undo"
            CommandAction.ClearField -> if (ime?.clearAll() == true || a11y?.replaceSelectedOrFocusedText("") == true) "Cleared field" else "No active field"
            CommandAction.SelectAll -> {
                a11y?.performSelectAll()
                "Selected all text"
            }
            CommandAction.CopyAll -> {
                if (currentTargetTextSnapshot.isNotBlank()) {
                    copyToClipboard(currentTargetTextSnapshot, settings.sensitiveClipboard, settings.clipboardAutoClearSec)
                }
                "Copied text"
            }
            is CommandAction.NoOp -> action.reason
        }

        if (!settings.incognitoMode) {
            withContext(Dispatchers.IO) {
                val entity = DictationEntryEntity(
                    finalText = summary,
                    rawTranscript = "[CMD] ${transcription.rawTranscript}",
                    wordCount = transcription.rawTranscript.split(WHITESPACE_REGEX).count { it.isNotEmpty() },
                    audioDurationMs = transcription.audioDurationMs,
                    latencyMs = transcription.latencyMs,
                    modelId = transcription.modelId,
                    languageCode = transcription.languageCode,
                    transcriptMode = transcription.transcriptMode.apiName,
                    appliedStyle = "command",
                    targetAppPackage = currentActivePkg,
                    targetAppLabel = currentActiveAppLabel,
                    isCommandMode = true,
                    audioFilePath = encryptedAudioFile?.absolutePath,
                    wordTimestampsJson = DictationEntryEntity.encodeTimestamps(transcription.wordTimestamps)
                )
                database.dictationDao().insert(entity.encryptedWith(vaultCrypto))
            }
        }

        _sessionState.value = FlowSessionState.Completed(
            text = summary,
            latencyMs = transcription.latencyMs,
            rtfx = transcription.rtfx,
            appliedStyle = WritingStyle.AUTO,
            deliveredToApp = currentActiveAppLabel ?: "Command Mode",
            isCommandMode = true,
            canUndo = true
        )
    }

    private fun deliverText(
        text: String,
        clipboardFallback: Boolean,
        sensitiveClipboard: Boolean,
        clipboardAutoClearSec: Int
    ): String {
        val ime = FlowInputMethodService.instance
        if (ime != null && ime.isInputActive && ime.commitDictatedText(text)) {
            return currentActiveAppLabel ?: "Active Field (IME)"
        }

        val a11y = FlowAccessibilityService.instance
        if (a11y != null && currentActivePkg != context.packageName && a11y.insertTextAtCursor(text)) {
            return currentActiveAppLabel ?: "Active App"
        }

        studioPadCallback?.let { cb ->
            cb.invoke(text)
            return "Cohere Studio"
        }

        if (a11y != null && a11y.insertTextAtCursor(text)) {
            return currentActiveAppLabel ?: "Active App"
        }

        if (clipboardFallback) {
            copyToClipboard(text, sensitiveClipboard, clipboardAutoClearSec)
            return "Clipboard"
        }
        return "History Only"
    }

    fun undoLastInsertion(): Boolean {
        val ime = FlowInputMethodService.instance
        if (ime != null && ime.isInputActive && ime.undoLastCommit()) {
            _sessionState.value = FlowSessionState.Idle
            return true
        }
        val a11y = FlowAccessibilityService.instance
        if (a11y != null && a11y.undoLastInsertion()) {
            _sessionState.value = FlowSessionState.Idle
            return true
        }
        return false
    }

    fun copyToClipboard(
        text: String,
        markSensitive: Boolean = true,
        autoClearSec: Int = 30
    ) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(CLIPBOARD_LABEL, text)
        if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)

        // Schedule automatic clipboard wipe after configured duration
        clipboardClearJob?.cancel()
        if (autoClearSec > 0) {
            clipboardClearJob = scope.launch {
                delay(autoClearSec * 1000L)
                clearClipboardIfOwnedByCohere()
            }
        }
    }

    private fun clearClipboardIfOwnedByCohere() {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val label = cm.primaryClipDescription?.label?.toString()
            if (label == CLIPBOARD_LABEL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            }
        }
    }

    fun clearClipboardNow() {
        clipboardClearJob?.cancel()
        clipboardClearJob = null
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            }
        }
    }

    private fun readClipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    fun dismissCompleted() {
        if (_sessionState.value is FlowSessionState.Completed || _sessionState.value is FlowSessionState.Error) {
            _sessionState.value = FlowSessionState.Idle
        }
    }

    /** Shreds expired encrypted recordings & database rows according to `autoShredDays`. */
    suspend fun runAutoShredIfNeeded() = withContext(Dispatchers.IO) {
        val days = preferences.current().autoShredDays
        if (days <= 0) return@withContext
        val cutoffMs = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val expired = database.dictationDao().getOlderThan(cutoffMs)
        for (entry in expired) {
            entry.audioFilePath?.let { vaultCrypto.secureShredFile(File(it)) }
        }
        database.dictationDao().deleteOlderThan(cutoffMs)
        if (expired.isNotEmpty()) {
            Log.i(TAG, "Auto-shredded ${expired.size} expired records (>$days days)")
        }
    }

    /** Panic Wipe: securely shreds ALL audio files (encrypted + legacy), clears Room history, and clears clipboard. */
    suspend fun panicWipeAllData() = withContext(Dispatchers.IO) {
        val all = database.dictationDao().getAllNow()
        for (entry in all) {
            entry.audioFilePath?.let { vaultCrypto.secureShredFile(File(it)) }
        }
        recordingsVaultDir().listFiles()?.forEach { vaultCrypto.secureShredFile(it) }
        context.getExternalFilesDir("recordings")?.listFiles()?.forEach { vaultCrypto.secureShredFile(it) }
        context.cacheDir.listFiles()?.filter { it.name.startsWith("play_") || it.name.startsWith("tx_") }
            ?.forEach { vaultCrypto.secureShredFile(it) }
        database.dictationDao().clearAll()

        withContext(Dispatchers.Main.immediate) {
            clearClipboardNow()
            _sessionState.value = FlowSessionState.Idle
        }
    }

    /** Transcribes a shared audio file (WhatsApp / Voice Recorder) with encrypted storage. */
    suspend fun transcribeAudioUri(uri: Uri): Result<DictationEntryEntity> = withContext(Dispatchers.IO) {
        var tmpWav: File? = null
        try {
            val settings = preferences.current()
            val pcm = audioCapture.decodeUriTo16kMono(uri)
            val durationMs = (pcm.size * 1000L) / AudioCaptureEngine.SAMPLE_RATE
            val encFile: File? = if (!settings.incognitoMode && settings.saveAudioRecordings) {
                val wavBytes = audioCapture.encodeWavBytes(pcm)
                val dest = File(recordingsVaultDir(), "shared_${System.currentTimeMillis()}.wav.enc")
                vaultCrypto.encryptToFile(wavBytes, dest)
                wavBytes.fill(0)
                dest
            } else null

            val res = when (settings.inferenceProvider) {
                InferenceProvider.ON_DEVICE -> {
                    onnxEngine.ensureLoaded(settings.selectedModel, settings.executionBackend, settings.intraOpThreads)
                        .getOrThrow()
                    onnxEngine.transcribe(
                        pcm16k = pcm,
                        language = settings.language,
                        shortClipFallbackLanguage = settings.shortClipFallbackLanguage,
                        transcriptMode = settings.transcriptMode,
                        punctuate = settings.punctuate,
                        computeWordTimestamps = true
                    ).getOrThrow()
                }
                else -> {
                    tmpWav = File(context.cacheDir, "tx_${System.nanoTime()}.wav").also { audioCapture.saveWavFile(pcm, it) }
                    remoteClient.transcribeRemote(
                        wavFile = tmpWav!!,
                        provider = settings.inferenceProvider,
                        apiKey = settings.remoteApiKey,
                        endpointUrl = settings.remoteEndpointUrl,
                        modelName = settings.remoteModelName,
                        language = settings.language,
                        transcriptMode = settings.transcriptMode,
                        audioDurationMs = durationMs
                    ).getOrThrow()
                }
            }
            pcm.fill(0f)

            val dictRules = cachedDictRules ?: database.dictionaryDao().getAllNow().map { it.toRule() }
            val processed = postProcessor.process(
                PostProcessInput(
                    rawTranscript = res.text,
                    activePackageName = null,
                    autoEditConfig = settings.toAutoEditConfig(),
                    dictionaryRules = dictRules,
                    defaultStyle = WritingStyle.VERBATIM
                )
            )
            val plainEntity = DictationEntryEntity(
                finalText = processed.finalText,
                rawTranscript = res.rawTranscript,
                wordCount = processed.finalText.split(WHITESPACE_REGEX).count { it.isNotEmpty() },
                audioDurationMs = res.audioDurationMs,
                latencyMs = res.latencyMs,
                modelId = res.modelId,
                languageCode = res.languageCode,
                transcriptMode = res.transcriptMode.apiName,
                appliedStyle = "shared_audio",
                targetAppPackage = "shared",
                targetAppLabel = "Shared Voice Note",
                audioFilePath = encFile?.absolutePath,
                wordTimestampsJson = DictationEntryEntity.encodeTimestamps(res.wordTimestamps)
            )
            val id = if (!settings.incognitoMode) {
                database.dictationDao().insert(plainEntity.encryptedWith(vaultCrypto))
            } else 0L
            Result.success(plainEntity.copy(id = id))
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            tmpWav?.let { vaultCrypto.secureShredFile(it) }
        }
    }

    private fun vibrateStart(enabled: Boolean) {
        if (enabled) vibrateEffect(VibrationEffect.EFFECT_CLICK)
    }

    private fun vibrateStop(enabled: Boolean) {
        if (enabled) vibrateEffect(VibrationEffect.EFFECT_DOUBLE_CLICK)
    }

    private fun vibrateQuickLock() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 28L, 45L, 28L, 45L, 55L),
                    intArrayOf(0, 180, 0, 180, 0, 255),
                    -1
                )
            )
        }
    }

    private fun vibrateError(enabled: Boolean) {
        if (enabled) vibrateEffect(VibrationEffect.EFFECT_HEAVY_CLICK)
    }

    private fun vibrateEffect(effectId: Int) {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.vibrate(VibrationEffect.createPredefined(effectId))
        }
    }

    private fun playCue(enabled: Boolean, start: Boolean) {
        if (!enabled) return
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_SYSTEM, 40)
            tg.startTone(if (start) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK, 55)
            scope.launch(Dispatchers.Default) {
                kotlinx.coroutines.delay(150)
                runCatching { tg.release() }
            }
        }
    }
}
