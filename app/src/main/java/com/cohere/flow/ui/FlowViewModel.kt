package com.cohere.flow.ui

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cohere.flow.CohereFlowApp
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.data.AppStyleEntity
import com.cohere.flow.data.DictationEntryEntity
import com.cohere.flow.data.DictionaryEntryEntity
import com.cohere.flow.data.FlowSettings
import com.cohere.flow.data.SnippetEntity
import com.cohere.flow.flowengine.PersonalDictionaryEngine
import com.cohere.flow.flowengine.WritingStyle
import com.cohere.flow.service.FlowEngineService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

data class DeviceHardwareInfo(
    val modelName: String = "Galaxy S26 Ultra",
    val totalRamGb: Float = 16f,
    val availRamGb: Float = 12f,
    val totalStorageGb: Float = 1024f,
    val availStorageGb: Float = 800f,
    val cpuCores: Int = 8
)

class FlowViewModel : ViewModel() {
    private val app = CohereFlowApp.instance
    private val db = app.database
    private val prefs = app.preferences
    private val vault = app.vaultCrypto
    private val dictEngine = PersonalDictionaryEngine()

    val settings: StateFlow<FlowSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        FlowSettings()
    )

    val sessionState = app.coordinator.sessionState
    val livePartialPreview = app.coordinator.livePartialPreview
    val audioTelemetry = app.coordinator.audioTelemetry
    val engineState = app.coordinator.engineState
    val downloads = app.modelManager.downloads
    val installedModels = app.modelManager.installedVariants
    val isVaultLocked = app.biometricLock.isVaultLocked

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Decrypt encrypted Room transcripts off the main thread & filter in memory so search stays instant!
    private val decryptedRecent = db.dictationDao().observeRecent(250)
        .map { list -> list.map { it.decryptedWith(vault) } }
        .flowOn(Dispatchers.Default)

    val history: StateFlow<List<DictationEntryEntity>> = combine(
        decryptedRecent,
        _searchQuery
    ) { entries, q ->
        if (q.isBlank()) entries
        else entries.filter {
            it.finalText.contains(q, ignoreCase = true) ||
                it.rawTranscript.contains(q, ignoreCase = true) ||
                (it.targetAppLabel?.contains(q, ignoreCase = true) == true)
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalWords: StateFlow<Long> = db.dictationDao().observeTotalWords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val wordsToday: StateFlow<Long> = db.dictationDao().observeWordsSince(startOfTodayMs())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val totalAudioMs: StateFlow<Long> = db.dictationDao().observeTotalAudioMs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val totalCount: StateFlow<Int> = db.dictationDao().observeTotalCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val dictionaryEntries: StateFlow<List<DictionaryEntryEntity>> = db.dictionaryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val snippets: StateFlow<List<SnippetEntity>> = db.snippetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val appStyleRules: StateFlow<List<AppStyleEntity>> = db.appStyleDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _autoLearnSuggestion = MutableStateFlow<Pair<String, String>?>(null)
    val autoLearnSuggestion: StateFlow<Pair<String, String>?> = _autoLearnSuggestion.asStateFlow()

    // Cached off-main-thread hardware & storage telemetry (zero main-thread disk walk during Compose render!)
    private val _hardwareInfo = MutableStateFlow(DeviceHardwareInfo())
    val hardwareInfo: StateFlow<DeviceHardwareInfo> = _hardwareInfo.asStateFlow()

    private val _modelStorageBytes = MutableStateFlow(0L)
    val modelStorageBytes: StateFlow<Long> = _modelStorageBytes.asStateFlow()

    init {
        refreshSystemTelemetry()
        viewModelScope.launch {
            installedModels.collect { refreshModelStorageAsync() }
        }
    }

    fun refreshSystemTelemetry() {
        viewModelScope.launch(Dispatchers.IO) {
            _hardwareInfo.value = computeHardwareInfo(app)
            _modelStorageBytes.value = app.modelManager.getTotalStorageUsedBytes()
        }
    }

    private fun refreshModelStorageAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            _modelStorageBytes.value = app.modelManager.getTotalStorageUsedBytes()
        }
    }

    fun updateSettings(transform: (FlowSettings) -> FlowSettings) {
        viewModelScope.launch {
            prefs.update(transform)
            com.cohere.flow.integration.FlowWidgetProvider.updateAllWidgets(app)
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun toggleDictation(commandMode: Boolean = false) {
        app.coordinator.toggleDictation(commandMode)
    }

    fun toggleDiscreetSession() {
        app.coordinator.toggleDiscreetSession()
    }

    fun cancelDictation() {
        app.coordinator.cancelDictation()
    }

    fun downloadModel(variant: CohereModelVariant) {
        app.modelManager.startDownload(variant) { ok ->
            if (ok) {
                refreshModelStorageAsync()
                viewModelScope.launch {
                    val cur = prefs.current()
                    if (cur.selectedModel == variant && cur.keepModelWarmInRam) {
                        app.coordinator.warmUpActiveModel()
                    }
                }
            }
        }
    }

    fun cancelDownload(variant: CohereModelVariant) {
        app.modelManager.cancelDownload(variant)
    }

    fun deleteModel(variant: CohereModelVariant) {
        viewModelScope.launch {
            if (app.onnxEngine.activeVariant == variant) {
                app.onnxEngine.unload()
            }
            withContext(Dispatchers.IO) { app.modelManager.deleteModel(variant) }
            refreshModelStorageAsync()
        }
    }

    fun selectAndLoadModel(variant: CohereModelVariant) {
        viewModelScope.launch {
            prefs.update { it.copy(selectedModel = variant) }
            if (app.modelManager.isModelInstalled(variant)) {
                val s = prefs.current()
                app.onnxEngine.ensureLoaded(variant, s.executionBackend, s.intraOpThreads)
            }
        }
    }

    fun unloadModel() {
        viewModelScope.launch { app.onnxEngine.unload() }
    }

    fun addDictionaryRule(spoken: String, replacement: String, autoLearned: Boolean = false) {
        if (spoken.isBlank() || replacement.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.dictionaryDao().insert(
                DictionaryEntryEntity(
                    spokenForm = spoken.trim(),
                    replacement = replacement.trim(),
                    autoLearned = autoLearned
                )
            )
            _autoLearnSuggestion.value = null
        }
    }

    fun deleteDictionaryRule(entry: DictionaryEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) { db.dictionaryDao().delete(entry) }
    }

    fun checkAutoLearn(original: String, edited: String) {
        val candidate = dictEngine.detectAutoLearnCandidate(original, edited)
        if (candidate != null) _autoLearnSuggestion.value = candidate
    }

    fun dismissAutoLearn() {
        _autoLearnSuggestion.value = null
    }

    fun addSnippet(trigger: String, expansion: String) {
        if (trigger.isBlank() || expansion.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.snippetDao().insert(
                SnippetEntity(triggerPhrase = trigger.trim(), expansion = expansion.trim())
            )
        }
    }

    fun toggleSnippet(entity: SnippetEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            db.snippetDao().insert(entity.copy(isEnabled = !entity.isEnabled))
        }
    }

    fun deleteSnippet(entity: SnippetEntity) {
        viewModelScope.launch(Dispatchers.IO) { db.snippetDao().delete(entity) }
    }

    fun upsertAppStyle(pkg: String, label: String, style: WritingStyle, customPrompt: String = "") {
        if (pkg.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.appStyleDao().upsert(
                AppStyleEntity(
                    packageName = pkg.trim(),
                    appLabel = label.ifBlank { pkg.substringAfterLast('.') },
                    styleId = style.id,
                    customPrompt = customPrompt.trim()
                )
            )
        }
    }

    fun deleteAppStyle(entity: AppStyleEntity) {
        viewModelScope.launch(Dispatchers.IO) { db.appStyleDao().delete(entity) }
    }

    fun deleteHistoryEntry(entry: DictationEntryEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            entry.audioFilePath?.let { path -> vault.secureShredFile(File(path)) }
            db.dictationDao().delete(entry)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { app.coordinator.panicWipeAllData() }
    }

    fun panicWipeAll(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            app.coordinator.panicWipeAllData()
            onDone()
        }
    }

    /** Decrypts an encrypted `.wav.enc` recording to a short-lived cache file for MediaPlayer playback. */
    suspend fun prepareDecryptedPlaybackFile(encPath: String): File? = withContext(Dispatchers.IO) {
        val f = File(encPath)
        if (!f.exists()) return@withContext null
        runCatching { vault.decryptToEphemeralCacheFile(f, app.cacheDir) }.getOrNull()
    }

    fun shredTempPlaybackFile(file: File?) {
        if (file == null) return
        viewModelScope.launch(Dispatchers.IO) { vault.secureShredFile(file) }
    }

    fun copyText(text: String) {
        viewModelScope.launch {
            val s = prefs.current()
            app.coordinator.copyToClipboard(text, s.sensitiveClipboard, s.clipboardAutoClearSec)
        }
    }

    fun startKeepWarmService(context: Context) {
        FlowEngineService.startResident(context)
    }

    fun stopKeepWarmService(context: Context) {
        FlowEngineService.stop(context)
    }

    fun hasSharedStorageAccess(): Boolean = app.modelManager.hasSharedStorageAccess()

    fun hasPrivateModelsToMigrate(): Boolean = app.modelManager.hasPrivateModelsToMigrate()

    fun isBiometricAvailable(): Boolean = app.biometricLock.isBiometricAvailable()

    fun isVaultHardwareBacked(): Boolean = vault.isStrongBoxOrTeeReady

    fun lockVaultNow() = app.biometricLock.lockNow()

    fun quickLockVault() = app.coordinator.quickLockVault()

    fun refreshInstalledModels() {
        viewModelScope.launch(Dispatchers.IO) {
            app.modelManager.refreshInstalledModels()
            _modelStorageBytes.value = app.modelManager.getTotalStorageUsedBytes()
        }
    }

    fun migratePrivateModelsToSharedVault(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val count = app.modelManager.migratePrivateModelsToShared()
            refreshModelStorageAsync()
            onDone(count)
        }
    }

    private fun computeHardwareInfo(context: Context): DeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val stat = StatFs(Environment.getDataDirectory().path)
        return DeviceHardwareInfo(
            modelName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            totalRamGb = memInfo.totalMem / (1024f * 1024f * 1024f),
            availRamGb = memInfo.availMem / (1024f * 1024f * 1024f),
            totalStorageGb = stat.totalBytes / (1024f * 1024f * 1024f),
            availStorageGb = stat.availableBytes / (1024f * 1024f * 1024f),
            cpuCores = Runtime.getRuntime().availableProcessors()
        )
    }

    private fun startOfTodayMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
