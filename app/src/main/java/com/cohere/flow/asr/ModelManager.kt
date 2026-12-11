package com.cohere.flow.asr

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ModelDownloadProgress(
    val variant: CohereModelVariant,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val currentFile: String,
    val speedBytesPerSec: Long,
    val isDownloading: Boolean,
    val error: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages resumable downloads, storage accounting, and persistent discovery for all
 * Cohere Transcribe 2.0 (Nano 450M & Full 2B) ONNX model variants.
 *
 * Persistent Vault:
 * When All-Files Access (`MANAGE_EXTERNAL_STORAGE`) is granted, models are stored in
 * `Internal storage > Models > Cohere` (`/storage/emulated/0/Models/Cohere/<variant_id>`)
 * so they survive uninstalls, reinstalls, and APK updates cleanly without re-downloading.
 */
class ModelManager(
    private val context: Context
) {
    companion object {
        private const val TAG = "ModelManager"
        private const val BUFFER_SIZE = 256 * 1024
        const val SHARED_RELATIVE_PATH = "Models/Cohere"

        private val DISCREET_NANO_PRIORITY = listOf(
            CohereModelVariant.NANO_Q4,
            CohereModelVariant.NANO_Q4F16,
            CohereModelVariant.NANO_FP32
        )

        /** Pure selection logic: prefers the user's chosen Nano variant, then fastest installed Nano. */
        fun selectDiscreetNanoVariant(
            preferred: CohereModelVariant,
            installed: Set<CohereModelVariant>
        ): CohereModelVariant? {
            if (preferred.family == ModelFamily.NANO_2_0 && preferred in installed) {
                return preferred
            }
            return DISCREET_NANO_PRIORITY.firstOrNull { it in installed }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = mutableMapOf<CohereModelVariant, Job>()

    private val _downloads = MutableStateFlow<Map<CohereModelVariant, ModelDownloadProgress>>(emptyMap())
    val downloads: StateFlow<Map<CohereModelVariant, ModelDownloadProgress>> = _downloads.asStateFlow()

    private val _installedVariants = MutableStateFlow<Set<CohereModelVariant>>(emptySet())
    val installedVariants: StateFlow<Set<CohereModelVariant>> = _installedVariants.asStateFlow()

    init {
        refreshInstalledModels()
    }

    fun hasSharedStorageAccess(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()
    }

    /** Public persistent vault: `/storage/emulated/0/Models/Cohere` (`Internal storage > Models > Cohere`). */
    fun sharedModelsRootDir(): File {
        return File(Environment.getExternalStorageDirectory(), SHARED_RELATIVE_PATH)
    }

    /** Fallback app-private storage used before All-Files Access is granted. */
    fun privateModelsRootDir(): File {
        val external = context.getExternalFilesDir("cohere_models")
        return external ?: File(context.filesDir, "cohere_models")
    }

    /** Active write target directory for new downloads. */
    fun modelsRootDir(): File {
        val dir = if (hasSharedStorageAccess()) sharedModelsRootDir() else privateModelsRootDir()
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun activeStorageDisplayPath(): String {
        return if (hasSharedStorageAccess()) {
            "Internal storage > Models > Cohere"
        } else {
            "App Private (Grant storage to persist)"
        }
    }

    /**
     * Resolves where a model variant lives:
     * Checks persistent `Internal storage > Models > Cohere` first, then falls back to app-private storage.
     */
    fun getModelDir(variant: CohereModelVariant): File {
        if (hasSharedStorageAccess()) {
            val sharedDir = File(sharedModelsRootDir(), variant.id)
            if (isModelCompleteInDir(sharedDir, variant)) return sharedDir
        }
        val privateDir = File(privateModelsRootDir(), variant.id)
        if (isModelCompleteInDir(privateDir, variant)) return privateDir
        return File(modelsRootDir(), variant.id)
    }

    fun isModelInstalled(variant: CohereModelVariant): Boolean {
        if (hasSharedStorageAccess() && isModelCompleteInDir(File(sharedModelsRootDir(), variant.id), variant)) {
            return true
        }
        return isModelCompleteInDir(File(privateModelsRootDir(), variant.id), variant)
    }

    /**
     * Resolves the best installed Cohere Transcribe 2.0 Nano (450M) variant for long real-time
     * Discreet background sessions. Returns null only if no Nano variant is installed yet.
     */
    fun resolvePreferredNanoVariant(preferred: CohereModelVariant): CohereModelVariant? {
        val installed = _installedVariants.value.ifEmpty {
            CohereModelVariant.entries.filter { isModelInstalled(it) }.toSet()
        }
        return selectDiscreetNanoVariant(preferred, installed)
    }

    fun isModelInSharedVault(variant: CohereModelVariant): Boolean {
        return hasSharedStorageAccess() && isModelCompleteInDir(File(sharedModelsRootDir(), variant.id), variant)
    }

    fun hasPrivateModelsToMigrate(): Boolean {
        if (!hasSharedStorageAccess()) return false
        return CohereModelVariant.entries.any { variant ->
            val inPrivate = isModelCompleteInDir(File(privateModelsRootDir(), variant.id), variant)
            val inShared = isModelCompleteInDir(File(sharedModelsRootDir(), variant.id), variant)
            inPrivate && !inShared
        }
    }

    /** Moves any models downloaded in app-private storage into `Internal storage > Models > Cohere`. */
    suspend fun migratePrivateModelsToShared(): Int = withContext(Dispatchers.IO) {
        if (!hasSharedStorageAccess()) return@withContext 0
        val sharedRoot = sharedModelsRootDir().also { it.mkdirs() }
        var migrated = 0
        for (variant in CohereModelVariant.entries) {
            val src = File(privateModelsRootDir(), variant.id)
            val dst = File(sharedRoot, variant.id)
            if (isModelCompleteInDir(src, variant) && !isModelCompleteInDir(dst, variant)) {
                try {
                    if (dst.exists()) dst.deleteRecursively()
                    src.copyRecursively(dst, overwrite = true)
                    if (isModelCompleteInDir(dst, variant)) {
                        src.deleteRecursively()
                        migrated++
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Migration failed for ${variant.id}", t)
                }
            }
        }
        refreshInstalledModels()
        migrated
    }

    private fun isModelCompleteInDir(dir: File, variant: CohereModelVariant): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        return variant.requiredFiles().all { spec ->
            val f = File(dir, spec.localRelativePath)
            val part = File(f.parentFile, "${f.name}.part")
            f.exists() && !part.exists() && f.length() > 100L
        }
    }

    fun getInstalledSizeBytes(variant: CohereModelVariant): Long {
        val dir = getModelDir(variant)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getTotalStorageUsedBytes(): Long {
        var total = 0L
        if (hasSharedStorageAccess()) {
            val shared = sharedModelsRootDir()
            if (shared.exists()) total += shared.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        val priv = privateModelsRootDir()
        if (priv.exists()) total += priv.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return total
    }

    fun refreshInstalledModels() {
        val installed = CohereModelVariant.entries.filter { isModelInstalled(it) }.toSet()
        _installedVariants.value = installed
    }

    fun startDownload(variant: CohereModelVariant, onComplete: ((Boolean) -> Unit)? = null) {
        if (activeJobs[variant]?.isActive == true) return
        val job = scope.launch {
            val ok = downloadVariant(variant)
            refreshInstalledModels()
            onComplete?.invoke(ok)
        }
        activeJobs[variant] = job
    }

    fun cancelDownload(variant: CohereModelVariant) {
        activeJobs.remove(variant)?.cancel()
        _downloads.update { it - variant }
    }

    fun deleteModel(variant: CohereModelVariant) {
        cancelDownload(variant)
        if (hasSharedStorageAccess()) {
            val sharedDir = File(sharedModelsRootDir(), variant.id)
            if (sharedDir.exists()) sharedDir.deleteRecursively()
        }
        val privDir = File(privateModelsRootDir(), variant.id)
        if (privDir.exists()) privDir.deleteRecursively()
        refreshInstalledModels()
    }

    private suspend fun downloadVariant(variant: CohereModelVariant): Boolean {
        val dir = File(modelsRootDir(), variant.id)
        dir.mkdirs()
        val marker = File(dir, ".complete")
        if (marker.exists()) marker.delete()

        val files = variant.requiredFiles()
        val baseUrl = variant.baseUrl()
        val totalExpected = files.sumOf { it.expectedSizeBytes }
        var completedPrefixBytes = 0L

        try {
            for (spec in files) {
                val targetFile = File(dir, spec.localRelativePath)
                targetFile.parentFile?.mkdirs()
                val partialFile = File(targetFile.parentFile, "${targetFile.name}.part")

                if (targetFile.exists() && targetFile.length() >= (spec.expectedSizeBytes * 0.85).toLong()) {
                    completedPrefixBytes += targetFile.length()
                    continue
                }

                val existingBytes = if (partialFile.exists()) partialFile.length() else 0L
                val url = baseUrl + spec.remotePath
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Cohere-Android/1.2")
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                val response = client.newCall(reqBuilder.build()).execute()
                response.use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code} downloading ${spec.remotePath}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty body for ${spec.remotePath}")
                    val isResume = resp.code == 206
                    val startOffset = if (isResume) existingBytes else 0L
                    val contentLen = body.contentLength()
                    val fileTotal = if (contentLen > 0) startOffset + contentLen else spec.expectedSizeBytes
                    val aggregateTotal = maxOf(totalExpected, completedPrefixBytes + fileTotal)

                    FileOutputStream(partialFile, isResume).use { fos ->
                        val input = body.byteStream()
                        val buffer = ByteArray(BUFFER_SIZE)
                        var fileDownloaded = startOffset
                        var lastReportTime = System.currentTimeMillis()
                        var bytesSinceLastReport = 0L

                        while (true) {
                            if (!scope.isActive) throw CancellationException("Cancelled")
                            val read = input.read(buffer)
                            if (read == -1) break
                            fos.write(buffer, 0, read)
                            fileDownloaded += read
                            bytesSinceLastReport += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 200L) {
                                val dtSec = maxOf(0.05, (now - lastReportTime) / 1000.0)
                                val speed = (bytesSinceLastReport / dtSec).toLong()
                                _downloads.update { map ->
                                    map + (variant to ModelDownloadProgress(
                                        variant = variant,
                                        bytesDownloaded = completedPrefixBytes + fileDownloaded,
                                        totalBytes = aggregateTotal,
                                        currentFile = spec.localRelativePath,
                                        speedBytesPerSec = speed,
                                        isDownloading = true
                                    ))
                                }
                                lastReportTime = now
                                bytesSinceLastReport = 0L
                            }
                        }
                        fos.flush()
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partialFile.renameTo(targetFile)) {
                    partialFile.copyTo(targetFile, overwrite = true)
                    partialFile.delete()
                }
                completedPrefixBytes += targetFile.length()
            }

            marker.writeText("ok:${System.currentTimeMillis()}")
            _downloads.update { it - variant }
            Log.i(TAG, "Successfully downloaded ${variant.displayName} into ${dir.absolutePath}")
            return true
        } catch (ce: CancellationException) {
            _downloads.update { it - variant }
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Download error for ${variant.displayName}", t)
            _downloads.update { map ->
                map + (variant to ModelDownloadProgress(
                    variant = variant,
                    bytesDownloaded = completedPrefixBytes,
                    totalBytes = totalExpected,
                    currentFile = "",
                    speedBytesPerSec = 0L,
                    isDownloading = false,
                    error = t.message ?: "Download failed"
                ))
            }
            return false
        }
    }
}
