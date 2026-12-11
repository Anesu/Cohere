package com.cohere.flow.asr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Low-latency 16 kHz mono audio capture engine for Cohere Transcribe 2.
 *
 * Features:
 * - Real-time 16-bar visual waveform & RMS telemetry for Floating Overlay & Studio UI
 * - Whisper Mode: adaptive soft-limited +18 dB AGC for quiet whispering in public/meetings
 * - Optional VAD silence auto-stop (automatically stops after trailing silence once speech is heard)
 * - Optional WAV persistence (16 kHz 16-bit PCM) for clickable word-timestamp replay on 1 TB storage
 * - Built-in MediaExtractor/MediaCodec decoder for transcribing shared voice notes (m4a, mp3, ogg, opus, wav)
 */
class AudioCaptureEngine(
    private val context: Context
) {
    companion object {
        private const val TAG = "AudioCaptureEngine"
        const val SAMPLE_RATE = 16000
        private const val READ_CHUNK_SAMPLES = 512 // 32ms chunks for responsive 30 FPS waveform
        private const val WAVEFORM_BARS = 16
        private const val MAX_RECORD_SECONDS = 10_800 // Up to 3 hours continuous capture (sermons/lectures)
    }

    data class LiveAudioTelemetry(
        val rms: Float = 0f,
        val bars: FloatArray = FloatArray(WAVEFORM_BARS) { 0.08f },
        val elapsedMs: Long = 0L,
        val speechDetected: Boolean = false
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is LiveAudioTelemetry) return false
            return rms == other.rms &&
                elapsedMs == other.elapsedMs &&
                speechDetected == other.speechDetected &&
                bars.contentEquals(other.bars)
        }

        override fun hashCode(): Int {
            var result = rms.hashCode()
            result = 31 * result + bars.contentHashCode()
            result = 31 * result + elapsedMs.hashCode()
            result = 31 * result + speechDetected.hashCode()
            return result
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null

    private val sampleChunks = mutableListOf<ShortArray>()
    private var totalSamplesCaptured = 0
    private var evictedSampleOffset = 0
    private var recordingStartMs = 0L

    @Volatile
    var lastStopTotalSamples: Int = 0
        private set

    @Volatile
    var lastStopEvictedOffset: Int = 0
        private set

    private val _telemetry = MutableStateFlow(LiveAudioTelemetry())
    val telemetry: StateFlow<LiveAudioTelemetry> = _telemetry.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startRecording(
        whisperMode: Boolean = false,
        vadAutoStopSec: Float = 0f, // 0 = disabled
        onAutoSilenceStop: (() -> Unit)? = null,
        onVadPauseSegmentReady: ((pcmSlice: FloatArray, startSample: Int, endSample: Int) -> Unit)? = null,
        evictCommittedChunks: Boolean = false
    ): Boolean {
        if (_isRecording.value) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(READ_CHUNK_SAMPLES * 4)

        // VOICE_RECOGNITION gives clean low-latency AGC-free raw mic input on Samsung Galaxy S26 Ultra
        val source = if (whisperMode) {
            MediaRecorder.AudioSource.UNPROCESSED
        } else {
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        }

        val recorder = try {
            AudioRecord(
                source,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                ?: AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize AudioRecord", t)
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        synchronized(sampleChunks) {
            sampleChunks.forEach { it.fill(0) }
            sampleChunks.clear()
            totalSamplesCaptured = 0
            evictedSampleOffset = 0
        }
        lastStopTotalSamples = 0
        lastStopEvictedOffset = 0

        audioRecord = recorder
        recordingStartMs = System.currentTimeMillis()
        _isRecording.value = true
        _telemetry.value = LiveAudioTelemetry()

        recorder.startRecording()

        recordJob = scope.launch {
            val buf = ShortArray(READ_CHUNK_SAMPLES)
            var speechSeen = false
            var lastVoiceMs = System.currentTimeMillis()
            val vadThreshold = if (whisperMode) 0.008f else 0.022f
            val barHistory = FloatArray(WAVEFORM_BARS) { 0.08f }

            // Incremental VAD streaming chunk trackers
            var lastCommittedSample = 0
            var speechInSegment = false
            var segmentSilenceStartMs = 0L
            val minStreamChunkSamples = (SAMPLE_RATE * 1.1f).toInt()
            val maxStreamChunkSamples = SAMPLE_RATE * 18
            val pauseBoundaryMs = 550L

            while (isActive && _isRecording.value) {
                val read = recorder.read(buf, 0, buf.size)
                if (read <= 0) continue

                val copy = buf.copyOf(read)
                var sumSq = 0.0
                for (i in 0 until read) {
                    val v = copy[i] / 32768.0
                    sumSq += v * v
                }
                val rawRms = sqrt(sumSq / read).toFloat()
                val boostedRms = if (whisperMode) min(1f, rawRms * 6.5f) else min(1f, rawRms * 3.8f)

                val currentTotal: Int
                synchronized(sampleChunks) {
                    if (totalSamplesCaptured < SAMPLE_RATE * MAX_RECORD_SECONDS) {
                        sampleChunks.add(copy)
                        totalSamplesCaptured += read
                    }
                    currentTotal = totalSamplesCaptured
                }

                // Shift live waveform bars for fluid visualizer animation
                for (b in 0 until WAVEFORM_BARS - 1) {
                    barHistory[b] = barHistory[b + 1]
                }
                val visualLevel = (boostedRms * 1.45f).coerceIn(0.08f, 1.0f)
                barHistory[WAVEFORM_BARS - 1] = visualLevel

                val now = System.currentTimeMillis()
                if (rawRms >= vadThreshold) {
                    speechSeen = true
                    lastVoiceMs = now
                    speechInSegment = true
                    segmentSilenceStartMs = 0L
                } else if (speechInSegment && segmentSilenceStartMs == 0L) {
                    segmentSilenceStartMs = now
                }

                _telemetry.value = LiveAudioTelemetry(
                    rms = boostedRms,
                    bars = barHistory.copyOf(),
                    elapsedMs = now - recordingStartMs,
                    speechDetected = speechSeen
                )

                // Emit natural pause-bounded chunk for live incremental preview (and evict RAM in 2h+ discreet mode)
                if (onVadPauseSegmentReady != null) {
                    val pendingSamples = currentTotal - lastCommittedSample
                    val hitPause = speechInSegment &&
                        segmentSilenceStartMs > 0L &&
                        (now - segmentSilenceStartMs) >= pauseBoundaryMs &&
                        pendingSamples >= minStreamChunkSamples
                    val hitCeiling = speechInSegment && pendingSamples >= maxStreamChunkSamples

                    if (hitPause || hitCeiling) {
                        val startIdx = lastCommittedSample
                        val endIdx = currentTotal
                        val slice = snapshotSamplesRange(startIdx, endIdx, whisperMode)
                        lastCommittedSample = endIdx
                        speechInSegment = false
                        segmentSilenceStartMs = 0L
                        if (evictCommittedChunks) {
                            evictSamplesUpTo(endIdx)
                        }
                        if (slice.isNotEmpty()) {
                            onVadPauseSegmentReady(slice, startIdx, endIdx)
                        }
                    } else if (evictCommittedChunks && !speechInSegment && pendingSamples >= maxStreamChunkSamples) {
                        // Also discard long stretches of silence (e.g. music/pauses during a 2h sermon) so RAM stays < 1 MB
                        lastCommittedSample = currentTotal
                        evictSamplesUpTo(currentTotal)
                    }
                }

                if (vadAutoStopSec > 0f && speechSeen && (now - lastVoiceMs) >= (vadAutoStopSec * 1000f).toLong()) {
                    onAutoSilenceStop?.invoke()
                    break
                }
            }
        }
        return true
    }

    /** Zeroes and drops already-streamed PCM chunks from RAM to support 2–3 hour sessions in <1 MB RAM. */
    private fun evictSamplesUpTo(targetSample: Int) {
        synchronized(sampleChunks) {
            while (sampleChunks.isNotEmpty()) {
                val head = sampleChunks[0]
                if (evictedSampleOffset + head.size <= targetSample) {
                    head.fill(0)
                    sampleChunks.removeAt(0)
                    evictedSampleOffset += head.size
                } else {
                    break
                }
            }
        }
    }

    /** Extracts a float32 PCM slice `[startSample, endSample)` safely without disrupting live recording. */
    private fun snapshotSamplesRange(startSample: Int, endSample: Int, whisperMode: Boolean): FloatArray {
        val count = (endSample - startSample).coerceAtLeast(0)
        if (count == 0) return FloatArray(0)
        val out = FloatArray(count)
        synchronized(sampleChunks) {
            var globalIdx = evictedSampleOffset
            var outIdx = 0
            for (chunk in sampleChunks) {
                val chunkEnd = globalIdx + chunk.size
                if (chunkEnd <= startSample) {
                    globalIdx = chunkEnd
                    continue
                }
                if (globalIdx >= endSample) break
                val from = max(0, startSample - globalIdx)
                val to = min(chunk.size, endSample - globalIdx)
                for (i in from until to) {
                    if (outIdx < count) {
                        out[outIdx++] = chunk[i] / 32768f
                    }
                }
                globalIdx = chunkEnd
            }
        }
        if (whisperMode && out.isNotEmpty()) {
            applyWhisperEnhancement(out)
        }
        return out
    }

    /**
     * Stops recording and returns remaining normalized 16 kHz mono float32 PCM (`[-1f, 1f]`).
     * In normal mode, returns `[0, totalSamplesCaptured)`.
     * In long-form evicted mode, returns `[lastStopEvictedOffset, lastStopTotalSamples)` (just the short tail!).
     */
    fun stopRecording(whisperMode: Boolean = false): FloatArray {
        _isRecording.value = false
        recordJob?.cancel()
        recordJob = null

        try {
            audioRecord?.stop()
        } catch (_: Throwable) {}
        try {
            audioRecord?.release()
        } catch (_: Throwable) {}
        audioRecord = null

        val out: FloatArray
        synchronized(sampleChunks) {
            lastStopTotalSamples = totalSamplesCaptured
            lastStopEvictedOffset = evictedSampleOffset
            val retainedSamples = (totalSamplesCaptured - evictedSampleOffset).coerceAtLeast(0)
            out = FloatArray(retainedSamples)
            var offset = 0
            for (chunk in sampleChunks) {
                for (s in chunk) {
                    if (offset < retainedSamples) {
                        out[offset++] = s / 32768f
                    }
                }
                chunk.fill(0)
            }
            sampleChunks.clear()
            totalSamplesCaptured = 0
            evictedSampleOffset = 0
        }

        if (whisperMode && out.isNotEmpty()) {
            applyWhisperEnhancement(out)
        }
        return out
    }

    fun cancelRecording() {
        _isRecording.value = false
        recordJob?.cancel()
        recordJob = null
        try { audioRecord?.stop() } catch (_: Throwable) {}
        try { audioRecord?.release() } catch (_: Throwable) {}
        audioRecord = null
        synchronized(sampleChunks) {
            sampleChunks.forEach { it.fill(0) }
            sampleChunks.clear()
            totalSamplesCaptured = 0
            evictedSampleOffset = 0
        }
        lastStopTotalSamples = 0
        lastStopEvictedOffset = 0
    }

    /**
     * Adaptive RMS gain + soft tanh limiter for Whisper Mode:
     * lifts quiet speech (~0.01 RMS) to ~0.12 RMS while preventing harsh digital clipping.
     */
    private fun applyWhisperEnhancement(samples: FloatArray) {
        var sumSq = 0.0
        var peak = 0f
        for (s in samples) {
            sumSq += s.toDouble() * s.toDouble()
            val a = abs(s)
            if (a > peak) peak = a
        }
        val rms = sqrt(sumSq / samples.size).toFloat()
        if (rms < 1e-5f) return

        val targetRms = 0.12f
        val gain = (targetRms / rms).coerceIn(1.5f, 12.0f)
        for (i in samples.indices) {
            val boosted = samples[i] * gain
            samples[i] = tanh(boosted.toDouble()).toFloat()
        }
    }

    /** Encodes 16 kHz mono 16-bit WAV bytes purely in memory (so audio can be AES-256-GCM encrypted before touching disk). */
    fun encodeWavBytes(samples: FloatArray): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
            for (s in samples) {
                putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        return out.array()
    }

    /** Writes 16 kHz mono 16-bit WAV file (used only transiently if remote cloud API is chosen). */
    fun saveWavFile(samples: FloatArray, file: File): File {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { fos ->
            fos.write(encodeWavBytes(samples))
        }
        return file
    }

    /**
     * Decodes any Android-supported audio URI (WAV, MP3, M4A, OGG, OPUS, FLAC, AAC)
     * into 16 kHz mono float32 PCM for Cohere Transcribe 2.
     */
    fun decodeUriTo16kMono(uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = fmt
                break
            }
        }
        require(trackIndex >= 0 && format != null) { "No audio track found in file" }

        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val rawPcmOut = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false

        try {
            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    if (info.size > 0) {
                        val bytes = ByteArray(info.size)
                        outBuf.position(info.offset)
                        outBuf.get(bytes)
                        rawPcmOut.write(bytes)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEos = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }

        // Convert 16-bit interleaved PCM to mono float32
        val rawBytes = rawPcmOut.toByteArray()
        val shortBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val totalFrames = shortBuf.remaining() / max(1, srcChannels)
        val monoSrc = FloatArray(totalFrames)
        for (f in 0 until totalFrames) {
            var sum = 0f
            for (ch in 0 until srcChannels) {
                sum += shortBuf.get(f * srcChannels + ch) / 32768f
            }
            monoSrc[f] = sum / srcChannels
        }

        if (srcSampleRate == SAMPLE_RATE) return monoSrc
        // Linear resample to 16 kHz
        val dstLen = ((monoSrc.size.toLong() * SAMPLE_RATE) / srcSampleRate).toInt().coerceAtLeast(1)
        val resampled = FloatArray(dstLen)
        val ratio = srcSampleRate.toDouble() / SAMPLE_RATE.toDouble()
        for (i in 0 until dstLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, monoSrc.size - 1)
            val idx1 = min(monoSrc.size - 1, idx0 + 1)
            val frac = (srcPos - idx0).toFloat()
            resampled[i] = monoSrc[idx0] * (1f - frac) + monoSrc[idx1] * frac
        }
        return resampled
    }
}
