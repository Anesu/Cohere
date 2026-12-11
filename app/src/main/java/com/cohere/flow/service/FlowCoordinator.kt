package com.cohere.flow.service

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.cohere.flow.asr.AudioCaptureEngine
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.asr.ModelManager
import com.cohere.flow.asr.RemoteTranscribeClient
import com.cohere.flow.asr.TranscriptionResult
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.data.FlowDatabase
import com.cohere.flow.data.FlowPreferences
import com.cohere.flow.flowengine.CommandAction
import com.cohere.flow.flowengine.CommandModeEngine
import com.cohere.flow.flowengine.FlowPostProcessor
import com.cohere.flow.flowengine.PostProcessInput
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.integration.FlowInputMethodService
import com.cohere.flow.integration.FlowTileService
import com.cohere.flow.integration.FlowWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

sealed class FlowSessionState {
    data object Idle : FlowSessionState()
    data class Recording(
        val isCommandMode: Boolean,
        val isWhisperMode: Boolean,
        val targetAppLabel: String?,
        val lockedHandsFree: Boolean = false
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
 * Central dictation & command orchestrator bridging Cohere Transcribe 2,
 * Wispr Flow intelligence, Floating Overlay, Accessibility Injector, IME, and Side Button triggers.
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
    private val commandEngine: CommandModeEngine
) {
    companion object {
        private const val TAG = "FlowCoordinator"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isBusy = AtomicBoolean(false)

    private val _sessionState = MutableStateFlow<FlowSessionState>(FlowSessionState.Idle)
    val sessionState: StateFlow<FlowSessionState> = _sessionState.asStateFlow()

    val audioTelemetry: StateFlow<AudioCaptureEngine.LiveAudioTelemetry> = audioCapture.telemetry
    val engineState: StateFlow<CohereOnnxEngine.EngineState> = onnxEngine.state

    // Optional live studio pad callback when user is testing inside MainActivity
    @Volatile
    var studioPadCallback: ((String) -> Unit)? = null

    private var currentCommandMode = false
    private var currentTargetTextSnapshot = ""
    private var currentActivePkg: String? = null
    private var currentActiveAppLabel: String? = null
    private var lastInsertedText: String = ""

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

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
            is FlowSessionState.Transcribing -> Unit // ignore double-tap while inferring
            else -> startDictation(commandMode)
        }
    }

    fun startDictation(commandMode: Boolean = false) {
        if (_sessionState.value is FlowSessionState.Recording || isBusy.get()) return
        if (!hasMicPermission()) {
            _sessionState.value = FlowSessionState.Error("Microphone permission required. Open Cohere Flow to grant it.")
            return
        }

        scope.launch {
            val settings = preferences.current()

            // Verify model readiness before recording if on-device
            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE &&
                !modelManager.isModelInstalled(settings.selectedModel)
            ) {
                _sessionState.value = FlowSessionState.Error(
                    "${settings.selectedModel.displayName} is not downloaded yet. Open Models tab to download."
                )
                vibrateError(settings.hapticFeedback)
                return@launch
            }

            currentCommandMode = commandMode

            // Capture active app context & selected/field text BEFORE starting capture
            val a11y = FlowAccessibilityService.instance
            currentActivePkg = a11y?.currentPackageName
            currentActiveAppLabel = a11y?.currentAppLabel
            currentTargetTextSnapshot = if (commandMode) {
                a11y?.getSelectedOrFocusedText().orEmpty()
                    .ifBlank { FlowInputMethodService.instance?.getSelectedOrFullText().orEmpty() }
            } else {
                ""
            }

            // Ensure keep-warm service is active in microphone mode
            FlowEngineService.startRecordingForeground(context)

            val started = audioCapture.startRecording(
                whisperMode = settings.whisperMode,
                vadAutoStopSec = settings.vadAutoStopSec,
                onAutoSilenceStop = {
                    scope.launch { stopDictationAndProcess() }
                }
            )
            if (!started) {
                _sessionState.value = FlowSessionState.Error("Could not acquire microphone.")
                vibrateError(settings.hapticFeedback)
                return@launch
            }

            vibrateStart(settings.hapticFeedback)
            playCue(settings.soundCues, start = true)

            _sessionState.value = FlowSessionState.Recording(
                isCommandMode = commandMode,
                isWhisperMode = settings.whisperMode,
                targetAppLabel = currentActiveAppLabel
            )
            FlowTileService.requestTileRefresh(context)

            // Pre-warm ONNX session in parallel while user is speaking (zero wasted wall time!)
            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE && !onnxEngine.isLoaded) {
                launch(Dispatchers.IO) {
                    onnxEngine.ensureLoaded(
                        variant = settings.selectedModel,
                        backend = settings.executionBackend,
                        threads = settings.intraOpThreads
                    )
                }
            }
        }
    }

    fun lockHandsFree() {
        val cur = _sessionState.value
        if (cur is FlowSessionState.Recording) {
            _sessionState.value = cur.copy(lockedHandsFree = true)
        }
    }

    fun cancelDictation() {
        audioCapture.cancelRecording()
        _sessionState.value = FlowSessionState.Idle
        FlowEngineService.downgradeToIdleForeground(context)
        FlowTileService.requestTileRefresh(context)
    }

    fun stopDictationAndProcess() {
        if (_sessionState.value !is FlowSessionState.Recording) return
        if (!isBusy.compareAndSet(false, true)) return

        scope.launch {
            try {
                val settings = preferences.current()
                val pcm = audioCapture.stopRecording(whisperMode = settings.whisperMode)
                vibrateStop(settings.hapticFeedback)
                playCue(settings.soundCues, start = false)

                if (pcm.size < 2400) {
                    _sessionState.value = FlowSessionState.Idle
                    return@launch
                }

                _sessionState.value = FlowSessionState.Transcribing(
                    isCommandMode = currentCommandMode,
                    statusText = if (currentCommandMode) "Understanding voice command..." else "Transcribing with Cohere Transcribe 2..."
                )

                val audioDurationMs = (pcm.size * 1000L) / AudioCaptureEngine.SAMPLE_RATE
                val wavFile: File? = withContext(Dispatchers.IO) {
                    val needWav = settings.saveAudioRecordings || settings.inferenceProvider != InferenceProvider.ON_DEVICE
                    if (needWav) {
                        val dir = File(context.getExternalFilesDir("recordings") ?: File(context.filesDir, "recordings"), "")
                        audioCapture.saveWavFile(pcm, File(dir, "flow_${System.currentTimeMillis()}.wav"))
                    } else null
                }

                val asrResult: Result<TranscriptionResult> = when (settings.inferenceProvider) {
                    InferenceProvider.ON_DEVICE -> {
                        val loadRes = onnxEngine.ensureLoaded(
                            variant = settings.selectedModel,
                            backend = settings.executionBackend,
                            threads = settings.intraOpThreads
                        )
                        if (loadRes.isFailure) {
                            Result.failure(loadRes.exceptionOrNull()!!)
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
                        remoteClient.transcribeRemote(
                            wavFile = wavFile!!,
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

                if (asrResult.isFailure) {
                    val msg = asrResult.exceptionOrNull()?.message ?: "Transcription failed"
                    _sessionState.value = FlowSessionState.Error(msg)
                    vibrateError(settings.hapticFeedback)
                    return@launch
                }

                val transcription = asrResult.getOrThrow()
                if (transcription.text.isBlank()) {
                    _sessionState.value = FlowSessionState.Idle
                    return@launch
                }

                if (currentCommandMode) {
                    handleCommandModeResult(transcription, settings, wavFile)
                } else {
                    handleDictationResult(transcription, settings, wavFile)
                }

                if (!settings.keepModelWarmInRam && settings.inferenceProvider == InferenceProvider.ON_DEVICE) {
                    onnxEngine.unload()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error processing dictation", t)
                _sessionState.value = FlowSessionState.Error(t.message ?: "Unexpected error")
            } finally {
                isBusy.set(false)
                FlowEngineService.downgradeToIdleForeground(context)
                FlowTileService.requestTileRefresh(context)
                FlowWidgetProvider.updateAllWidgets(context)
            }
        }
    }

    private suspend fun handleDictationResult(
        transcription: TranscriptionResult,
        settings: com.cohere.flow.data.FlowSettings,
        wavFile: File?
    ) {
        val dictRules = withContext(Dispatchers.IO) { database.dictionaryDao().getAllNow().map { it.toRule() } }
        val snippets = withContext(Dispatchers.IO) { database.snippetDao().getEnabledNow().map { it.toSnippet() } }
        val styleRules = withContext(Dispatchers.IO) { database.appStyleDao().getAllNow().map { it.toRule() } }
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
        lastInsertedText = finalText

        val deliveredTarget = deliverText(finalText, settings.fallbackToClipboardWhenNoFocus)
        val wordCount = finalText.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

        withContext(Dispatchers.IO) {
            database.dictationDao().insert(
                DictationEntryEntity(
                    finalText = finalText,
                    rawTranscript = transcription.rawTranscript,
                    wordCount = wordCount,
                    audioDurationMs = transcription.audioDurationMs,
                    latencyMs = transcription.latencyMs,
                    modelId = transcription.modelId,
                    languageCode = transcription.languageCode,
                    transcriptMode = transcription.transcriptMode.apiName,
                    appliedStyle = processed.appliedStyle.id,
                    targetAppPackage = currentActivePkg,
                    targetAppLabel = currentActiveAppLabel,
                    isCommandMode = false,
                    audioFilePath = if (settings.saveAudioRecordings) wavFile?.absolutePath else null,
                    wordTimestampsJson = DictationEntryEntity.encodeTimestamps(transcription.wordTimestamps)
                )
            )
        }

        _sessionState.value = FlowSessionState.Completed(
            text = finalText,
            latencyMs = transcription.latencyMs,
            rtfx = transcription.rtfx,
            appliedStyle = processed.appliedStyle,
            deliveredToApp = deliveredTarget,
            isCommandMode = false,
            canUndo = deliveredTarget != "Clipboard"
        )
    }

    private suspend fun handleCommandModeResult(
        transcription: TranscriptionResult,
        settings: com.cohere.flow.data.FlowSettings,
        wavFile: File?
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
                    copyToClipboard(action.newText)
                    "${action.summary} (copied to clipboard)"
                } else {
                    action.summary
                }
            }
            CommandAction.UndoLastDictation -> {
                if (undoLastInsertion()) "Undid last dictation" else "Nothing to undo"
            }
            CommandAction.ClearField -> {
                if (ime?.clearAll() == true || a11y?.replaceSelectedOrFocusedText("") == true) "Cleared field" else "No active field"
            }
            CommandAction.SelectAll -> {
                a11y?.performSelectAll()
                "Selected all text"
            }
            CommandAction.CopyAll -> {
                if (currentTargetTextSnapshot.isNotBlank()) copyToClipboard(currentTargetTextSnapshot)
                "Copied text"
            }
            is CommandAction.NoOp -> action.reason
        }

        withContext(Dispatchers.IO) {
            database.dictationDao().insert(
                DictationEntryEntity(
                    finalText = summary,
                    rawTranscript = "[CMD] ${transcription.rawTranscript}",
                    wordCount = transcription.rawTranscript.split(Regex("\\s+")).count { it.isNotEmpty() },
                    audioDurationMs = transcription.audioDurationMs,
                    latencyMs = transcription.latencyMs,
                    modelId = transcription.modelId,
                    languageCode = transcription.languageCode,
                    transcriptMode = transcription.transcriptMode.apiName,
                    appliedStyle = "command",
                    targetAppPackage = currentActivePkg,
                    targetAppLabel = currentActiveAppLabel,
                    isCommandMode = true,
                    audioFilePath = if (settings.saveAudioRecordings) wavFile?.absolutePath else null,
                    wordTimestampsJson = DictationEntryEntity.encodeTimestamps(transcription.wordTimestamps)
                )
            )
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

    /**
     * Multi-layer text delivery:
     * 1. Active Cohere Flow Voice Keyboard IME (direct InputConnection.commitText)
     * 2. Active Accessibility Service cursor-aware text injection into ANY app
     * 3. In-app Studio Pad if open
     * 4. System Clipboard fallback
     */
    private fun deliverText(text: String, clipboardFallback: Boolean): String {
        val ime = FlowInputMethodService.instance
        if (ime != null && ime.isInputActive) {
            if (ime.commitDictatedText(text)) {
                return currentActiveAppLabel ?: "Active Field (IME)"
            }
        }

        val a11y = FlowAccessibilityService.instance
        if (a11y != null && currentActivePkg != context.packageName) {
            if (a11y.insertTextAtCursor(text)) {
                return currentActiveAppLabel ?: "Active App"
            }
        }

        studioPadCallback?.let { cb ->
            cb.invoke(text)
            return "Cohere Flow Studio"
        }

        if (a11y != null && a11y.insertTextAtCursor(text)) {
            return currentActiveAppLabel ?: "Active App"
        }

        if (clipboardFallback) {
            copyToClipboard(text)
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

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Cohere Flow", text))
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

    /** Transcribes a shared audio file (e.g. WhatsApp voice note or Samsung Voice Recorder clip). */
    suspend fun transcribeAudioUri(uri: Uri): Result<DictationEntryEntity> = withContext(Dispatchers.IO) {
        try {
            val settings = preferences.current()
            val pcm = audioCapture.decodeUriTo16kMono(uri)
            val durationMs = (pcm.size * 1000L) / AudioCaptureEngine.SAMPLE_RATE
            val wavFile = File(
                context.getExternalFilesDir("recordings") ?: File(context.filesDir, "recordings"),
                "shared_${System.currentTimeMillis()}.wav"
            ).also { audioCapture.saveWavFile(pcm, it) }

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
                else -> remoteClient.transcribeRemote(
                    wavFile = wavFile,
                    provider = settings.inferenceProvider,
                    apiKey = settings.remoteApiKey,
                    endpointUrl = settings.remoteEndpointUrl,
                    modelName = settings.remoteModelName,
                    language = settings.language,
                    transcriptMode = settings.transcriptMode,
                    audioDurationMs = durationMs
                ).getOrThrow()
            }

            val dictRules = database.dictionaryDao().getAllNow().map { it.toRule() }
            val processed = postProcessor.process(
                PostProcessInput(
                    rawTranscript = res.text,
                    activePackageName = null,
                    autoEditConfig = settings.toAutoEditConfig(),
                    dictionaryRules = dictRules,
                    defaultStyle = WritingStyle.VERBATIM
                )
            )
            val entity = DictationEntryEntity(
                finalText = processed.finalText,
                rawTranscript = res.rawTranscript,
                wordCount = processed.finalText.split(Regex("\\s+")).count { it.isNotEmpty() },
                audioDurationMs = res.audioDurationMs,
                latencyMs = res.latencyMs,
                modelId = res.modelId,
                languageCode = res.languageCode,
                transcriptMode = res.transcriptMode.apiName,
                appliedStyle = "shared_audio",
                targetAppPackage = "shared",
                targetAppLabel = "Shared Voice Note",
                audioFilePath = wavFile.absolutePath,
                wordTimestampsJson = DictationEntryEntity.encodeTimestamps(res.wordTimestamps)
            )
            val id = database.dictationDao().insert(entity)
            Result.success(entity.copy(id = id))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun vibrateStart(enabled: Boolean) {
        if (!enabled) return
        vibrateEffect(VibrationEffect.EFFECT_CLICK)
    }

    private fun vibrateStop(enabled: Boolean) {
        if (!enabled) return
        vibrateEffect(VibrationEffect.EFFECT_DOUBLE_CLICK)
    }

    private fun vibrateError(enabled: Boolean) {
        if (!enabled) return
        vibrateEffect(VibrationEffect.EFFECT_HEAVY_CLICK)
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
