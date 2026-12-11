package com.cohere.flow

import android.app.Application
import com.cohere.flow.asr.AudioCaptureEngine
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.ModelManager
import com.cohere.flow.asr.RemoteTranscribeClient
import com.cohere.flow.data.DictionaryEntryEntity
import com.cohere.flow.data.FlowDatabase
import com.cohere.flow.data.FlowPreferences
import com.cohere.flow.data.SnippetEntity
import com.cohere.flow.flowengine.CommandModeEngine
import com.cohere.flow.flowengine.FlowPostProcessor
import com.cohere.flow.security.BiometricLockManager
import com.cohere.flow.security.VaultCrypto
import com.cohere.flow.service.FlowCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CohereFlowApp : Application() {

    lateinit var vaultCrypto: VaultCrypto
        private set
    lateinit var biometricLock: BiometricLockManager
        private set
    lateinit var database: FlowDatabase
        private set
    lateinit var preferences: FlowPreferences
        private set
    lateinit var modelManager: ModelManager
        private set
    lateinit var onnxEngine: CohereOnnxEngine
        private set
    lateinit var audioCapture: AudioCaptureEngine
        private set
    lateinit var remoteClient: RemoteTranscribeClient
        private set
    lateinit var postProcessor: FlowPostProcessor
        private set
    lateinit var commandEngine: CommandModeEngine
        private set
    lateinit var coordinator: FlowCoordinator
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this

        vaultCrypto = VaultCrypto()
        biometricLock = BiometricLockManager(this)
        database = FlowDatabase.getInstance(this)
        preferences = FlowPreferences(this, vaultCrypto)
        modelManager = ModelManager(this)
        onnxEngine = CohereOnnxEngine(modelManager)
        audioCapture = AudioCaptureEngine(this)
        remoteClient = RemoteTranscribeClient()
        postProcessor = FlowPostProcessor(remoteClient)
        commandEngine = CommandModeEngine(remoteClient)
        coordinator = FlowCoordinator(
            context = this,
            database = database,
            preferences = preferences,
            modelManager = modelManager,
            onnxEngine = onnxEngine,
            audioCapture = audioCapture,
            remoteClient = remoteClient,
            postProcessor = postProcessor,
            commandEngine = commandEngine,
            vaultCrypto = vaultCrypto,
            biometricLock = biometricLock
        )

        appScope.launch {
            seedDefaultsIfEmpty()
            coordinator.runAutoShredIfNeeded()
        }
    }

    private suspend fun seedDefaultsIfEmpty() {
        val dictDao = database.dictionaryDao()
        if (dictDao.count() == 0) {
            listOf(
                DictionaryEntryEntity(spokenForm = "cohere", replacement = "Cohere"),
                DictionaryEntryEntity(spokenForm = "whisper flow", replacement = "Wispr Flow"),
                DictionaryEntryEntity(spokenForm = "s 26 ultra", replacement = "S26 Ultra"),
                DictionaryEntryEntity(spokenForm = "fast conformer", replacement = "FastConformer")
            ).forEach { dictDao.insert(it) }
        }

        val snippetDao = database.snippetDao()
        if (snippetDao.count() == 0) {
            listOf(
                SnippetEntity(
                    triggerPhrase = "email sign off",
                    expansion = "Best regards,\nSent via Cohere"
                ),
                SnippetEntity(
                    triggerPhrase = "standup template",
                    expansion = "Yesterday:\n- \n\nToday:\n- \n\nBlockers:\n- None"
                ),
                SnippetEntity(
                    triggerPhrase = "todays date",
                    expansion = "{date}"
                ),
                SnippetEntity(
                    triggerPhrase = "current timestamp",
                    expansion = "{datetime}"
                )
            ).forEach { snippetDao.insert(it) }
        }
    }

    companion object {
        @Volatile
        lateinit var instance: CohereFlowApp
            private set
    }
}
