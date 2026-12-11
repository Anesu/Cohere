package com.cohere.flow.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cohere.flow.asr.CohereLanguage
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.ExecutionBackend
import com.cohere.flow.asr.InferenceProvider
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.flowengine.AutoEditEngine
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.security.VaultCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.flowDataStore: DataStore<Preferences> by preferencesDataStore(name = "cohere_flow_prefs")

enum class HardwareTriggerMode(val id: String, val displayName: String, val subtitle: String) {
    DISABLED("disabled", "Disabled", "Use Floating Pill, Side Button Trigger, or Quick Settings"),
    DOUBLE_PRESS_VOL_DOWN("double_vol_down", "Double-Press Volume Down", "Quickly double-tap Volume Down anywhere to toggle dictation"),
    HOLD_VOL_DOWN_PTT("hold_vol_down_ptt", "Hold Volume Down (Push-to-Talk)", "Hold Volume Down to speak, release to transcribe & insert"),
    HOLD_VOL_UP_PTT("hold_vol_up_ptt", "Hold Volume Up (Push-to-Talk)", "Hold Volume Up to speak, release to transcribe & insert"),
    BOTH_VOLUME_KEYS("both_volume", "Both Volume Keys", "Press Volume Up + Volume Down together to toggle dictation");

    companion object {
        fun fromId(id: String): HardwareTriggerMode =
            entries.firstOrNull { it.id == id } ?: DOUBLE_PRESS_VOL_DOWN
    }
}

data class FlowSettings(
    // Cohere Transcribe 2 Model & Engine
    val selectedModel: CohereModelVariant = CohereModelVariant.NANO_Q4,
    val executionBackend: ExecutionBackend = ExecutionBackend.CPU_OPTIMIZED,
    val inferenceProvider: InferenceProvider = InferenceProvider.ON_DEVICE,
    val intraOpThreads: Int = 6,
    val keepModelWarmInRam: Boolean = true,
    val language: CohereLanguage = CohereLanguage.AUTO,
    val shortClipFallbackLanguage: CohereLanguage = CohereLanguage.ENGLISH,
    val transcriptMode: TranscriptMode = TranscriptMode.CLEAN,
    val punctuate: Boolean = true,
    val computeWordTimestamps: Boolean = true,
    val saveAudioRecordings: Boolean = true,

    // Intelligence
    val removeFillers: Boolean = true,
    val resolveSelfCorrections: Boolean = true,
    val formatSpokenLists: Boolean = true,
    val parseSpokenFormatting: Boolean = true,
    val whisperMode: Boolean = false,
    val vadAutoStopSec: Float = 0f,
    val defaultStyle: WritingStyle = WritingStyle.AUTO,

    // System & S26 Ultra Integrations
    val overlayEnabled: Boolean = true,
    val autoShowOverlayOnFocus: Boolean = false,
    val dockOverlayToEdge: Boolean = true,
    val overlayOpacity: Float = 0.94f,
    val overlayIdleOpacity: Float = 0.72f,
    val overlayScale: Float = 1.0f,
    val useSharedModelStorage: Boolean = true,
    val hapticFeedback: Boolean = true,
    val soundCues: Boolean = true,
    val hardwareTriggerMode: HardwareTriggerMode = HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN,
    val headsetButtonTrigger: Boolean = true,
    val autoStartOnBoot: Boolean = true,
    val fallbackToClipboardWhenNoFocus: Boolean = true,

    // Security & Privacy Vault
    val biometricLockEnabled: Boolean = false,
    val biometricTimeoutSec: Int = 60,              // 0=Immediate, 60=1m, 300=5m, 900=15m
    val screenPrivacyFlagSecure: Boolean = true,    // Blocks screenshots & Recents preview leakage
    val incognitoMode: Boolean = false,             // Zero-retention: no DB history, no audio saved
    val autoShredDays: Int = 0,                     // 0=Off, 1, 7, 30 days
    val blockDictationWhenDeviceLocked: Boolean = true,
    val sensitiveClipboard: Boolean = true,         // EXTRA_IS_SENSITIVE hides One UI clipboard preview
    val clipboardAutoClearSec: Int = 30,            // 0=Off, 30s, 60s, 120s auto-wipe of Cohere clipboard items
    val pillTripleTapQuickLock: Boolean = true,     // 3-tap Floating Pill duress/quick-lock gesture
    val liveStreamingPreview: Boolean = true,       // Incremental VAD chunking + live partial captions
    val discreetBackgroundMode: Boolean = false,    // Minimized silent notif, auto-hidden pill, 2h+ lecture streaming
    val themeMode: com.cohere.flow.ui.theme.AppThemeMode = com.cohere.flow.ui.theme.AppThemeMode.SYSTEM,
    val onboardingCompleted: Boolean = false,       // Upfront S26 Ultra permissions & setup wizard completed
    val allowExternalAutomation: Boolean = false,   // Gates exported BroadcastReceiver against rogue apps

    // Optional Cloud / Self-Hosted vLLM & LLM Post-Editor (API keys stored AES-256-GCM encrypted)
    val remoteApiKey: String = "",
    val remoteEndpointUrl: String = "",
    val remoteModelName: String = "transcribe-2.0",
    val llmPostEditEnabled: Boolean = false,
    val llmEndpointUrl: String = "",
    val llmApiKey: String = "",
    val llmModelName: String = "command-a-03-2025"
) {
    fun toAutoEditConfig(): AutoEditEngine.AutoEditConfig = AutoEditEngine.AutoEditConfig(
        removeFillers = removeFillers,
        resolveSelfCorrections = resolveSelfCorrections,
        formatSpokenLists = formatSpokenLists,
        parseSpokenFormatting = parseSpokenFormatting,
        removeDuplicateStutters = removeFillers
    )
}

class FlowPreferences(
    private val context: Context,
    private val vaultCrypto: VaultCrypto = VaultCrypto()
) {

    private object Keys {
        val SELECTED_MODEL = stringPreferencesKey("selected_model")
        val EXECUTION_BACKEND = stringPreferencesKey("execution_backend")
        val INFERENCE_PROVIDER = stringPreferencesKey("inference_provider")
        val INTRA_OP_THREADS = intPreferencesKey("intra_op_threads")
        val KEEP_MODEL_WARM = booleanPreferencesKey("keep_model_warm")
        val LANGUAGE = stringPreferencesKey("language")
        val SHORT_CLIP_LANG = stringPreferencesKey("short_clip_lang")
        val TRANSCRIPT_MODE = stringPreferencesKey("transcript_mode")
        val PUNCTUATE = booleanPreferencesKey("punctuate")
        val WORD_TIMESTAMPS = booleanPreferencesKey("word_timestamps")
        val SAVE_AUDIO = booleanPreferencesKey("save_audio")

        val REMOVE_FILLERS = booleanPreferencesKey("remove_fillers")
        val SELF_CORRECTIONS = booleanPreferencesKey("self_corrections")
        val FORMAT_LISTS = booleanPreferencesKey("format_lists")
        val SPOKEN_FORMATTING = booleanPreferencesKey("spoken_formatting")
        val WHISPER_MODE = booleanPreferencesKey("whisper_mode")
        val VAD_AUTO_STOP_SEC = floatPreferencesKey("vad_auto_stop_sec")
        val DEFAULT_STYLE = stringPreferencesKey("default_style")

        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val AUTO_SHOW_OVERLAY = booleanPreferencesKey("auto_show_overlay")
        val DOCK_OVERLAY = booleanPreferencesKey("dock_overlay")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val OVERLAY_IDLE_OPACITY = floatPreferencesKey("overlay_idle_opacity")
        val OVERLAY_SCALE = floatPreferencesKey("overlay_scale")
        val USE_SHARED_MODEL_STORAGE = booleanPreferencesKey("use_shared_model_storage")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val SOUND_CUES = booleanPreferencesKey("sound_cues")
        val HARDWARE_TRIGGER = stringPreferencesKey("hardware_trigger")
        val HEADSET_TRIGGER = booleanPreferencesKey("headset_trigger")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val CLIPBOARD_FALLBACK = booleanPreferencesKey("clipboard_fallback")

        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val BIOMETRIC_TIMEOUT_SEC = intPreferencesKey("biometric_timeout_sec")
        val SCREEN_PRIVACY = booleanPreferencesKey("screen_privacy_flag_secure")
        val INCOGNITO_MODE = booleanPreferencesKey("incognito_mode")
        val AUTO_SHRED_DAYS = intPreferencesKey("auto_shred_days")
        val BLOCK_WHEN_LOCKED = booleanPreferencesKey("block_when_locked")
        val SENSITIVE_CLIPBOARD = booleanPreferencesKey("sensitive_clipboard")
        val CLIPBOARD_AUTO_CLEAR_SEC = intPreferencesKey("clipboard_auto_clear_sec")
        val PILL_TRIPLE_TAP_QUICK_LOCK = booleanPreferencesKey("pill_triple_tap_quick_lock")
        val LIVE_STREAMING_PREVIEW = booleanPreferencesKey("live_streaming_preview")
        val DISCREET_BACKGROUND_MODE = booleanPreferencesKey("discreet_background_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ALLOW_EXTERNAL_AUTOMATION = booleanPreferencesKey("allow_external_automation")

        val REMOTE_API_KEY = stringPreferencesKey("remote_api_key")
        val REMOTE_ENDPOINT = stringPreferencesKey("remote_endpoint")
        val REMOTE_MODEL = stringPreferencesKey("remote_model")
        val LLM_ENABLED = booleanPreferencesKey("llm_enabled")
        val LLM_ENDPOINT = stringPreferencesKey("llm_endpoint")
        val LLM_API_KEY = stringPreferencesKey("llm_api_key")
        val LLM_MODEL = stringPreferencesKey("llm_model")
    }

    val settingsFlow: Flow<FlowSettings> = context.flowDataStore.data.map { p ->
        FlowSettings(
            selectedModel = CohereModelVariant.fromId(p[Keys.SELECTED_MODEL] ?: CohereModelVariant.NANO_Q4.id),
            executionBackend = ExecutionBackend.fromId(p[Keys.EXECUTION_BACKEND] ?: ExecutionBackend.CPU_OPTIMIZED.id),
            inferenceProvider = InferenceProvider.fromId(p[Keys.INFERENCE_PROVIDER] ?: InferenceProvider.ON_DEVICE.id),
            intraOpThreads = p[Keys.INTRA_OP_THREADS] ?: 6,
            keepModelWarmInRam = p[Keys.KEEP_MODEL_WARM] ?: true,
            language = CohereLanguage.fromCode(p[Keys.LANGUAGE]),
            shortClipFallbackLanguage = CohereLanguage.fromCode(p[Keys.SHORT_CLIP_LANG] ?: "en"),
            transcriptMode = TranscriptMode.fromApiName(p[Keys.TRANSCRIPT_MODE] ?: TranscriptMode.CLEAN.apiName),
            punctuate = p[Keys.PUNCTUATE] ?: true,
            computeWordTimestamps = p[Keys.WORD_TIMESTAMPS] ?: true,
            saveAudioRecordings = p[Keys.SAVE_AUDIO] ?: true,
            removeFillers = p[Keys.REMOVE_FILLERS] ?: true,
            resolveSelfCorrections = p[Keys.SELF_CORRECTIONS] ?: true,
            formatSpokenLists = p[Keys.FORMAT_LISTS] ?: true,
            parseSpokenFormatting = p[Keys.SPOKEN_FORMATTING] ?: true,
            whisperMode = p[Keys.WHISPER_MODE] ?: false,
            vadAutoStopSec = p[Keys.VAD_AUTO_STOP_SEC] ?: 0f,
            defaultStyle = WritingStyle.fromId(p[Keys.DEFAULT_STYLE] ?: WritingStyle.AUTO.id),
            overlayEnabled = p[Keys.OVERLAY_ENABLED] ?: true,
            autoShowOverlayOnFocus = p[Keys.AUTO_SHOW_OVERLAY] ?: false,
            dockOverlayToEdge = p[Keys.DOCK_OVERLAY] ?: true,
            overlayOpacity = (p[Keys.OVERLAY_OPACITY] ?: 0.94f).coerceIn(0.25f, 1.0f),
            overlayIdleOpacity = (p[Keys.OVERLAY_IDLE_OPACITY] ?: 0.72f).coerceIn(0.15f, 1.0f),
            overlayScale = (p[Keys.OVERLAY_SCALE] ?: 1.0f).coerceIn(0.65f, 1.50f),
            useSharedModelStorage = p[Keys.USE_SHARED_MODEL_STORAGE] ?: true,
            hapticFeedback = p[Keys.HAPTIC_FEEDBACK] ?: true,
            soundCues = p[Keys.SOUND_CUES] ?: true,
            hardwareTriggerMode = HardwareTriggerMode.fromId(p[Keys.HARDWARE_TRIGGER] ?: HardwareTriggerMode.DOUBLE_PRESS_VOL_DOWN.id),
            headsetButtonTrigger = p[Keys.HEADSET_TRIGGER] ?: true,
            autoStartOnBoot = p[Keys.AUTO_START_BOOT] ?: true,
            fallbackToClipboardWhenNoFocus = p[Keys.CLIPBOARD_FALLBACK] ?: true,
            biometricLockEnabled = p[Keys.BIOMETRIC_LOCK] ?: false,
            biometricTimeoutSec = p[Keys.BIOMETRIC_TIMEOUT_SEC] ?: 60,
            screenPrivacyFlagSecure = p[Keys.SCREEN_PRIVACY] ?: true,
            incognitoMode = p[Keys.INCOGNITO_MODE] ?: false,
            autoShredDays = p[Keys.AUTO_SHRED_DAYS] ?: 0,
            blockDictationWhenDeviceLocked = p[Keys.BLOCK_WHEN_LOCKED] ?: true,
            sensitiveClipboard = p[Keys.SENSITIVE_CLIPBOARD] ?: true,
            clipboardAutoClearSec = p[Keys.CLIPBOARD_AUTO_CLEAR_SEC] ?: 30,
            pillTripleTapQuickLock = p[Keys.PILL_TRIPLE_TAP_QUICK_LOCK] ?: true,
            liveStreamingPreview = p[Keys.LIVE_STREAMING_PREVIEW] ?: true,
            discreetBackgroundMode = p[Keys.DISCREET_BACKGROUND_MODE] ?: false,
            themeMode = com.cohere.flow.ui.theme.AppThemeMode.fromId(p[Keys.THEME_MODE] ?: com.cohere.flow.ui.theme.AppThemeMode.SYSTEM.id),
            onboardingCompleted = p[Keys.ONBOARDING_COMPLETED] ?: false,
            allowExternalAutomation = p[Keys.ALLOW_EXTERNAL_AUTOMATION] ?: false,
            remoteApiKey = vaultCrypto.decryptString(p[Keys.REMOTE_API_KEY] ?: ""),
            remoteEndpointUrl = p[Keys.REMOTE_ENDPOINT] ?: "",
            remoteModelName = p[Keys.REMOTE_MODEL] ?: "transcribe-2.0",
            llmPostEditEnabled = p[Keys.LLM_ENABLED] ?: false,
            llmEndpointUrl = p[Keys.LLM_ENDPOINT] ?: "",
            llmApiKey = vaultCrypto.decryptString(p[Keys.LLM_API_KEY] ?: ""),
            llmModelName = p[Keys.LLM_MODEL] ?: "command-a-03-2025"
        )
    }

    suspend fun current(): FlowSettings = settingsFlow.first()

    suspend fun update(transform: (FlowSettings) -> FlowSettings) {
        val updated = transform(current())
        context.flowDataStore.edit { p ->
            p[Keys.SELECTED_MODEL] = updated.selectedModel.id
            p[Keys.EXECUTION_BACKEND] = updated.executionBackend.id
            p[Keys.INFERENCE_PROVIDER] = updated.inferenceProvider.id
            p[Keys.INTRA_OP_THREADS] = updated.intraOpThreads
            p[Keys.KEEP_MODEL_WARM] = updated.keepModelWarmInRam
            if (updated.language.code == null) p.remove(Keys.LANGUAGE) else p[Keys.LANGUAGE] = updated.language.code
            if (updated.shortClipFallbackLanguage.code == null) p.remove(Keys.SHORT_CLIP_LANG) else p[Keys.SHORT_CLIP_LANG] = updated.shortClipFallbackLanguage.code
            p[Keys.TRANSCRIPT_MODE] = updated.transcriptMode.apiName
            p[Keys.PUNCTUATE] = updated.punctuate
            p[Keys.WORD_TIMESTAMPS] = updated.computeWordTimestamps
            p[Keys.SAVE_AUDIO] = updated.saveAudioRecordings
            p[Keys.REMOVE_FILLERS] = updated.removeFillers
            p[Keys.SELF_CORRECTIONS] = updated.resolveSelfCorrections
            p[Keys.FORMAT_LISTS] = updated.formatSpokenLists
            p[Keys.SPOKEN_FORMATTING] = updated.parseSpokenFormatting
            p[Keys.WHISPER_MODE] = updated.whisperMode
            p[Keys.VAD_AUTO_STOP_SEC] = updated.vadAutoStopSec
            p[Keys.DEFAULT_STYLE] = updated.defaultStyle.id
            p[Keys.OVERLAY_ENABLED] = updated.overlayEnabled
            p[Keys.AUTO_SHOW_OVERLAY] = updated.autoShowOverlayOnFocus
            p[Keys.DOCK_OVERLAY] = updated.dockOverlayToEdge
            p[Keys.OVERLAY_OPACITY] = updated.overlayOpacity.coerceIn(0.25f, 1.0f)
            p[Keys.OVERLAY_IDLE_OPACITY] = updated.overlayIdleOpacity.coerceIn(0.15f, 1.0f)
            p[Keys.OVERLAY_SCALE] = updated.overlayScale.coerceIn(0.65f, 1.50f)
            p[Keys.USE_SHARED_MODEL_STORAGE] = updated.useSharedModelStorage
            p[Keys.HAPTIC_FEEDBACK] = updated.hapticFeedback
            p[Keys.SOUND_CUES] = updated.soundCues
            p[Keys.HARDWARE_TRIGGER] = updated.hardwareTriggerMode.id
            p[Keys.HEADSET_TRIGGER] = updated.headsetButtonTrigger
            p[Keys.AUTO_START_BOOT] = updated.autoStartOnBoot
            p[Keys.CLIPBOARD_FALLBACK] = updated.fallbackToClipboardWhenNoFocus
            p[Keys.BIOMETRIC_LOCK] = updated.biometricLockEnabled
            p[Keys.BIOMETRIC_TIMEOUT_SEC] = updated.biometricTimeoutSec
            p[Keys.SCREEN_PRIVACY] = updated.screenPrivacyFlagSecure
            p[Keys.INCOGNITO_MODE] = updated.incognitoMode
            p[Keys.AUTO_SHRED_DAYS] = updated.autoShredDays
            p[Keys.BLOCK_WHEN_LOCKED] = updated.blockDictationWhenDeviceLocked
            p[Keys.SENSITIVE_CLIPBOARD] = updated.sensitiveClipboard
            p[Keys.CLIPBOARD_AUTO_CLEAR_SEC] = updated.clipboardAutoClearSec
            p[Keys.PILL_TRIPLE_TAP_QUICK_LOCK] = updated.pillTripleTapQuickLock
            p[Keys.LIVE_STREAMING_PREVIEW] = updated.liveStreamingPreview
            p[Keys.DISCREET_BACKGROUND_MODE] = updated.discreetBackgroundMode
            p[Keys.THEME_MODE] = updated.themeMode.id
            p[Keys.ONBOARDING_COMPLETED] = updated.onboardingCompleted
            p[Keys.ALLOW_EXTERNAL_AUTOMATION] = updated.allowExternalAutomation
            p[Keys.REMOTE_API_KEY] = vaultCrypto.encryptString(updated.remoteApiKey)
            p[Keys.REMOTE_ENDPOINT] = updated.remoteEndpointUrl
            p[Keys.REMOTE_MODEL] = updated.remoteModelName
            p[Keys.LLM_ENABLED] = updated.llmPostEditEnabled
            p[Keys.LLM_ENDPOINT] = updated.llmEndpointUrl
            p[Keys.LLM_API_KEY] = vaultCrypto.encryptString(updated.llmApiKey)
            p[Keys.LLM_MODEL] = updated.llmModelName
        }
    }
}
