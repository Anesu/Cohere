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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class DeviceHardwareInfo(
    val modelName: String,
    val totalRamGb: Float,
    val availRamGb: Float,
    val totalStorageGb: Float,
    val availStorageGb: Float,
    val cpuCores: Int
)

class FlowViewModel : ViewModel() {
    private val app = CohereFlowApp.instance
    private val db = app.database
    private val prefs = app.preferences
    private val dictEngine = PersonalDictionaryEngine()

    val settings: StateFlow<FlowSettings> = prefs.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        FlowSettings()
    )

    val sessionState = app.coordinator.sessionState
    val audioTelemetry = app.coordinator.audioTelemetry
    val engineState = app.coordinator.engineState
    val downloads = app.modelManager.downloads
    val installedModels = app.modelManager.installedVariants

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val history: StateFlow<List<DictationEntryEntity>> = _searchQuery.flatMapLatest { q ->
        if (q.isBlank()) db.dictationDao().observeRecent(200) else db.dictationDao().search(q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    fun updateSettings(transform: (FlowSettings) -> FlowSettings) {
        viewModelScope.launch {
            prefs.update(transform)
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun toggleDictation(commandMode: Boolean = false) {
        app.coordinator.toggleDictation(commandMode)
    }

    fun cancelDictation() {
        app.coordinator.cancelDictation()
    }

    fun downloadModel(variant: CohereModelVariant) {
        app.modelManager.startDownload(variant) { ok ->
            if (ok) {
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
            app.modelManager.deleteModel(variant)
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
        if (candidate != null) {
            _autoLearnSuggestion.value = candidate
        }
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
            entry.audioFilePath?.let { path -> runCatching { java.io.File(path).delete() } }
            db.dictationDao().delete(entry)
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { db.dictationDao().clearAll() }
    }

    fun copyText(text: String) = app.coordinator.copyToClipboard(text)

    fun startKeepWarmService(context: Context) {
        FlowEngineService.startResident(context)
    }

    fun stopKeepWarmService(context: Context) {
        FlowEngineService.stop(context)
    }

    fun readHardwareInfo(context: Context): DeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorage = stat.totalBytes / (1024f * 1024f * 1024f)
        val availStorage = stat.availableBytes / (1024f * 1024f * 1024f)

        return DeviceHardwareInfo(
            modelName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
            totalRamGb = memInfo.totalMem / (1024f * 1024f * 1024f),
            availRamGb = memInfo.availMem / (1024f * 1024f * 1024f),
            totalStorageGb = totalStorage,
            availStorageGb = availStorage,
            cpuCores = Runtime.getRuntime().availableProcessors()
        )
    }

    fun totalModelStorageBytes(): Long = app.modelManager.getTotalStorageUsedBytes()

    fun hasSharedStorageAccess(): Boolean = app.modelManager.hasSharedStorageAccess()

    fun activeStoragePath(): String = app.modelManager.activeStorageDisplayPath()

    fun hasPrivateModelsToMigrate(): Boolean = app.modelManager.hasPrivateModelsToMigrate()

    fun refreshInstalledModels() = app.modelManager.refreshInstalledModels()

    fun migratePrivateModelsToSharedVault(onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val count = app.modelManager.migratePrivateModelsToShared()
            onDone(count)
        }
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
