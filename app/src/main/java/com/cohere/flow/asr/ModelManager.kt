package com.cohere.flow.asr

import android.content.Context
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
 * Manages resumable downloads, storage accounting, and verification for all
 * Cohere Transcribe 2.0 (Nano 450M & Full 2B) ONNX model variants from Hugging Face.
 */
class ModelManager(
    private val context: Context
) {
    companion object {
        private const val TAG = "ModelManager"
        private const val BUFFER_SIZE = 256 * 1024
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

    fun modelsRootDir(): File {
        val external = context.getExternalFilesDir("cohere_models")
        val dir = external ?: File(context.filesDir, "cohere_models")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getModelDir(variant: CohereModelVariant): File = File(modelsRootDir(), variant.id)

    fun isModelInstalled(variant: CohereModelVariant): Boolean {
        val dir = getModelDir(variant)
        val marker = File(dir, ".complete")
        if (!marker.exists()) return false
        return variant.requiredFiles().all { spec ->
            val f = File(dir, spec.localRelativePath)
            f.exists() && f.length() > 100L
        }
    }

    fun getInstalledSizeBytes(variant: CohereModelVariant): Long {
        val dir = getModelDir(variant)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getTotalStorageUsedBytes(): Long {
        val root = modelsRootDir()
        if (!root.exists()) return 0L
        return root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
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
        val dir = getModelDir(variant)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        refreshInstalledModels()
    }

    private suspend fun downloadVariant(variant: CohereModelVariant): Boolean {
        val dir = getModelDir(variant)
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

                // Skip already completed file
                if (targetFile.exists() && targetFile.length() >= (spec.expectedSizeBytes * 0.85).toLong()) {
                    completedPrefixBytes += targetFile.length()
                    continue
                }

                val existingBytes = if (partialFile.exists()) partialFile.length() else 0L
                val url = baseUrl + spec.remotePath
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "CohereFlow-Android/1.0")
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
            Log.i(TAG, "Successfully downloaded ${variant.displayName}")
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
