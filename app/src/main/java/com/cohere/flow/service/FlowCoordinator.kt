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
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.asr.ModelManager
import com.cohere.flow.asr.RemoteTranscribeClient
import com.cohere.flow.asr.TranscriptionResult
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.data.FlowDatabase
import com.cohere.flow.data.FlowPreferences
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.flowengine.CommandAction
import com.cohere.flow.flowengine.CommandModeEngine
import com.cohere.flow.flowengine.FlowPostProcessor
import com.cohere.flow.flowengine.PostProcessInput
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.integration.FlowAccessibilityService
import com.cohere.flow.integration.FlowInputMethodService
import com.cohere.flow.integration.FlowTileService
import com.cohere.flow.integration.FlowWidgetProvider
import com.cohere.flow.security.BiometricLockManager
import com.cohere.flow.security.VaultCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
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
 * Security-Hardened Central Dictation & Command Orchestrator.
 *
 * Security invariants:
 * - Blocks microphone capture while phone keyguard is locked when `blockDictationWhenDeviceLocked` is enabled
 * - Honors Zero-Retention Incognito Mode (zero DB writes, zero audio saved to disk)
 * - Encrypts all Room transcript records & saved `.wav.enc` recordings via hardware-backed AES-256-GCM
 * - Marks clipboard writes with `EXTRA_IS_SENSITIVE` on Android 13+ so One UI hides previews
 * - Shreds temporary remote-API WAV files immediately after request completion
 * - Enforces Auto-Shred retention policy & one-tap Panic Wipe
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
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isBusy = AtomicBoolean(false)

    private val _sessionState = MutableStateFlow<FlowSessionState>(FlowSessionState.Idle)
    val sessionState: StateFlow<FlowSessionState> = _sessionState.asStateFlow()

    val audioTelemetry: StateFlow<AudioCaptureEngine.LiveAudioTelemetry> = audioCapture.telemetry
    val engineState: StateFlow<CohereOnnxEngine.EngineState> = onnxEngine.state

    @Volatile
    var studioPadCallback: ((String) -> Unit)? = null

    private var currentCommandMode = false
    private var currentTargetTextSnapshot = ""
    private var currentActivePkg: String? = null
    private var currentActiveAppLabel: String? = null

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
            else -> startDictation(commandMode)
        }
    }

    fun startDictation(commandMode: Boolean = false) {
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

            if (settings.inferenceProvider == InferenceProvider.ON_DEVICE &&
                !modelManager.isModelInstalled(settings.selectedModel)
            ) {
                _sessionState.value = FlowSessionState.Error(
                    "${settings.selectedModel.displayName} is not downloaded yet."
                )
                vibrateError(settings.hapticFeedback)
                return@launch
            }

            currentCommandMode = commandMode

            val a11y = FlowAccessibilityService.instance
            currentActivePkg = a11y?.currentPackageName
            currentActiveAppLabel = a11y?.currentAppLabel
            currentTargetTextSnapshot = if (commandMode) {
                a11y?.getSelectedOrFocusedText().orEmpty()
                    .ifBlank { FlowInputMethodService.instance?.getSelectedOrFullText().orEmpty() }
            } else {
                ""
            }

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
            var transientRemoteWav: File? = null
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
                    statusText = if (currentCommandMode) "Understanding voice command..." else "Transcribing locally..."
                )

                val audioDurationMs = (pcm.size * 1000L) / AudioCaptureEngine.SAMPLE_RATE

                // Save AES-256-GCM encrypted `.wav.enc` ONLY when retention is enabled and NOT in Incognito Mode
                val encryptedAudioFile: File? = withContext(Dispatchers.IO) {
                    if (!settings.incognitoMode && settings.saveAudioRecordings) {
                        val wavBytes = audioCapture.encodeWavBytes(pcm)
                        val encFile = File(recordingsVaultDir(), "rec_${System.currentTimeMillis()}.wav.enc")
                        vaultCrypto.encryptToFile(wavBytes, encFile)
                        wavBytes.fill(0)
                        encFile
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

                if (asrResult.isFailure) {
                    encryptedAudioFile?.let { vaultCrypto.secureShredFile(it) }
                    val msg = asrResult.exceptionOrNull()?.message ?: "Transcription failed"
                    _sessionState.value = FlowSessionState.Error(msg)
                    vibrateError(settings.hapticFeedback)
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
                    handleDictationResult(transcription, settings, encryptedAudioFile)
                }

                if (!settings.keepModelWarmInRam && settings.inferenceProvider == InferenceProvider.ON_DEVICE) {
                    onnxEngine.unload()
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Error processing dictation", t)
                _sessionState.value = FlowSessionState.Error(t.message ?: "Unexpected error")
            } finally {
                // Always shred transient remote WAV if one was created
                transientRemoteWav?.let { vaultCrypto.secureShredFile(it) }
                isBusy.set(false)
                FlowEngineService.downgradeToIdleForeground(context)
                FlowTileService.requestTileRefresh(context)
                FlowWidgetProvider.updateAllWidgets(context)
            }
        }
    }

    private suspend fun handleDictationResult(
        transcription: TranscriptionResult,
        settings: FlowSettings,
        encryptedAudioFile: File?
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
        val deliveredTarget = deliverText(finalText, settings.fallbackToClipboardWhenNoFocus, settings.sensitiveClipboard)
        val wordCount = finalText.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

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
                    appliedStyle = processed.appliedStyle.id,
                    targetAppPackage = currentActivePkg,
                    targetAppLabel = currentActiveAppLabel,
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
            canUndo = deliveredTarget != "Clipboard"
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
                    copyToClipboard(action.newText, settings.sensitiveClipboard)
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
                if (currentTargetTextSnapshot.isNotBlank()) copyToClipboard(currentTargetTextSnapshot, settings.sensitiveClipboard)
                "Copied text"
            }
            is CommandAction.NoOp -> action.reason
        }

        if (!settings.incognitoMode) {
            withContext(Dispatchers.IO) {
                val entity = DictationEntryEntity(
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

    private fun deliverText(text: String, clipboardFallback: Boolean, sensitiveClipboard: Boolean): String {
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
            copyToClipboard(text, sensitiveClipboard)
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

    fun copyToClipboard(text: String, markSensitive: Boolean = true) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Cohere", text)
        if (markSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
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
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip()
            }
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
            val plainEntity = DictationEntryEntity(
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
