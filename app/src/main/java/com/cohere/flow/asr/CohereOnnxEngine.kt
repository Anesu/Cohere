package com.cohere.flow.asr

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max

/**
 * High-performance on-device Cohere Transcribe 2.0 (Nano 450M & Full 2B) ONNX Runtime engine.
 *
 * Designed specifically for flagship Android hardware (Galaxy S26 Ultra, 16 GB RAM):
 * - Keep-Warm RAM Residency: keeps Encoder & Decoder OrtSessions resident in RAM for <10ms trigger-to-record.
 * - Unified Zero-Copy KV-Cache Decoder: automatically adapts to 4-layer (Nano) and 8-layer (2B) models,
 *   and supports both FP32 (q4, fp32) and FP16 (q4f16) KV-cache & logit tensors without heap copies.
 * - Long-Audio Quiet-Point Chunking: seamlessly transcribes multi-minute recordings with accurate timestamps.
 */
class CohereOnnxEngine(
    private val modelManager: ModelManager
) {
    companion object {
        private const val TAG = "CohereOnnxEngine"
        private const val MAX_DECODE_TOKENS = 480
        private const val SHORT_CLIP_AUTO_LANG_THRESHOLD_SEC = 3.5f

        /** Exact IEEE 754 binary16 (uint16) to binary32 float conversion. */
        fun halfToFloat(hbits: Int): Float {
            val mant = hbits and 0x03FF
            val exp = hbits and 0x7C00
            val sign = (hbits and 0x8000) shl 16
            return when (exp) {
                0x7C00 -> {
                    // Inf / NaN
                    java.lang.Float.intBitsToFloat(sign or 0x7F800000 or (mant shl 13))
                }
                0 -> {
                    if (mant == 0) {
                        java.lang.Float.intBitsToFloat(sign)
                    } else {
                        var m = mant
                        var exp32 = 113 // 127 - 14
                        while ((m and 0x0400) == 0) {
                            m = m shl 1
                            exp32--
                        }
                        m = m and 0x03FF
                        java.lang.Float.intBitsToFloat(sign or (exp32 shl 23) or (m shl 13))
                    }
                }
                else -> {
                    java.lang.Float.intBitsToFloat(sign or ((exp + 0x1C000) shl 13) or (mant shl 13))
                }
            }
        }
    }

    sealed class EngineState {
        data object Unloaded : EngineState()
        data class Loading(val variant: CohereModelVariant, val message: String) : EngineState()
        data class Ready(
            val variant: CohereModelVariant,
            val backend: ExecutionBackend,
            val loadTimeMs: Long,
            val numDecoderLayers: Int,
            val usesFp16: Boolean
        ) : EngineState()
        data class Error(val message: String) : EngineState()
    }

    private val mutex = Mutex()
    private val melExtractor = CohereMelSpectrogram()

    private var ortEnv: OrtEnvironment? = null
    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null
    private var tokenizer: CohereTokenizer? = null
    private var aligner: WordTimestampAligner = WordTimestampAligner()
    private var loadedVariant: CohereModelVariant? = null
    private var loadedBackend: ExecutionBackend? = null
    private var numDecoderLayers: Int = 4
    private var kvJavaType: OnnxJavaType = OnnxJavaType.FLOAT
    private var decKvHeads: Long = 4L
    private var encKvHeads: Long = 8L
    private var headDim: Long = 128L

    // Precomputed KV-cache tensor name arrays & reusable decode buffers (zero string/map churn per token!)
    private var pastDecKeyNames: Array<String> = emptyArray()
    private var pastDecValNames: Array<String> = emptyArray()
    private var pastEncKeyNames: Array<String> = emptyArray()
    private var pastEncValNames: Array<String> = emptyArray()
    private var presDecKeyNames: Array<String> = emptyArray()
    private var presDecValNames: Array<String> = emptyArray()
    private var presEncKeyNames: Array<String> = emptyArray()
    private var presEncValNames: Array<String> = emptyArray()
    private var logitFloatScratch: FloatArray = FloatArray(0)
    private var logitShortScratch: ShortArray = ShortArray(0)
    private val singleTokenIds: LongArray = LongArray(1)
    private val singleTokenShape: LongArray = longArrayOf(1L, 1L)

    private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    val state: StateFlow<EngineState> = _state.asStateFlow()

    val activeVariant: CohereModelVariant? get() = loadedVariant
    val isLoaded: Boolean get() = encoderSession != null && decoderSession != null && tokenizer != null

    suspend fun ensureLoaded(
        variant: CohereModelVariant,
        backend: ExecutionBackend = ExecutionBackend.CPU_OPTIMIZED,
        threads: Int = defaultOptimalThreads()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isLoaded && loadedVariant == variant && loadedBackend == backend) {
                return@withContext Result.success(Unit)
            }
            val modelDir = modelManager.getModelDir(variant)
            if (!modelManager.isModelInstalled(variant)) {
                val msg = "${variant.displayName} is not downloaded yet. Download it in the Models tab."
                _state.value = EngineState.Error(msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }

            closeSessionsLocked()
            val startMs = System.currentTimeMillis()
            try {
                _state.value = EngineState.Loading(variant, "Loading tokenizer...")
                val tokFile = File(modelDir, "tokenizer.json")
                tokenizer = CohereTokenizer.fromFile(tokFile)
                val alignTokFile = File(modelDir, "alignment_tokenizer/tokenizer.json")
                aligner = WordTimestampAligner.fromAlignmentTokenizerFile(alignTokFile)

                val env = OrtEnvironment.getEnvironment()
                ortEnv = env

                val encPath = File(modelDir, "onnx/${variant.encoderOnnxName}").absolutePath
                val decPath = File(modelDir, "onnx/${variant.decoderOnnxName}").absolutePath

                _state.value = EngineState.Loading(variant, "Loading ${variant.family.paramCount} FastConformer encoder...")
                val encSession = createSessionWithFallback(env, encPath, backend, threads)

                _state.value = EngineState.Loading(variant, "Loading Transformer KV-cache decoder...")
                val decSession = createSessionWithFallback(env, decPath, backend, threads)

                // Dynamically inspect decoder input metadata (handles Nano 4-layer & 2B 8-layer, FP32 & FP16)
                inspectDecoderMetadata(decSession)

                encoderSession = encSession
                decoderSession = decSession
                loadedVariant = variant
                loadedBackend = backend

                val elapsed = System.currentTimeMillis() - startMs
                Log.i(
                    TAG,
                    "Loaded ${variant.displayName} in ${elapsed}ms (layers=$numDecoderLayers, kvType=$kvJavaType, threads=$threads)"
                )
                _state.value = EngineState.Ready(
                    variant = variant,
                    backend = backend,
                    loadTimeMs = elapsed,
                    numDecoderLayers = numDecoderLayers,
                    usesFp16 = kvJavaType == OnnxJavaType.FLOAT16
                )
                Result.success(Unit)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load ${variant.displayName}", t)
                closeSessionsLocked()
                val msg = "Model load failed: ${t.message ?: t.javaClass.simpleName}"
                _state.value = EngineState.Error(msg)
                Result.failure(t)
            }
        }
    }

    suspend fun unload() = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeSessionsLocked()
            _state.value = EngineState.Unloaded
        }
    }

    private fun closeSessionsLocked() {
        try { encoderSession?.close() } catch (_: Throwable) {}
        try { decoderSession?.close() } catch (_: Throwable) {}
        encoderSession = null
        decoderSession = null
        tokenizer = null
        loadedVariant = null
        loadedBackend = null
    }

    private fun createSessionWithFallback(
        env: OrtEnvironment,
        modelPath: String,
        backend: ExecutionBackend,
        threads: Int
    ): OrtSession {
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads.coerceIn(1, 8))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setMemoryPatternOptimization(true)
            setCPUArenaAllocator(true)
            when (backend) {
                ExecutionBackend.XNNPACK -> {
                    runCatching {
                        addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
                    }.onFailure { Log.w(TAG, "XNNPACK unavailable, falling back to CPU: ${it.message}") }
                }
                ExecutionBackend.NNAPI -> {
                    runCatching {
                        addNnapi()
                    }.onFailure { Log.w(TAG, "NNAPI unavailable, falling back to CPU: ${it.message}") }
                }
                ExecutionBackend.CPU_OPTIMIZED -> {
                    // Default ARM64 KleidiAI / NEON MatMulNBits path
                }
            }
        }
        return try {
            env.createSession(modelPath, opts)
        } catch (t: Throwable) {
            if (backend != ExecutionBackend.CPU_OPTIMIZED) {
                Log.w(TAG, "Backend $backend failed for $modelPath (${t.message}), retrying pure CPU")
                opts.close()
                val cpuOpts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads.coerceIn(1, 8))
                    setInterOpNumThreads(1)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                try {
                    env.createSession(modelPath, cpuOpts)
                } finally {
                    cpuOpts.close()
                }
            } else {
                opts.close()
                throw t
            }
        } finally {
            runCatching { opts.close() }
        }
    }

    private fun inspectDecoderMetadata(decSession: OrtSession) {
        val inputInfo = decSession.inputInfo
        var layerCount = 0
        while (inputInfo.containsKey("past_key_values.$layerCount.decoder.key")) {
            layerCount++
        }
        numDecoderLayers = max(1, layerCount)

        val decKeyInfo = inputInfo["past_key_values.0.decoder.key"]?.info as? TensorInfo
        val encKeyInfo = inputInfo["past_key_values.0.encoder.key"]?.info as? TensorInfo
        kvJavaType = decKeyInfo?.type ?: OnnxJavaType.FLOAT
        decKvHeads = decKeyInfo?.shape?.getOrNull(1)?.takeIf { it > 0 } ?: 4L
        encKvHeads = encKeyInfo?.shape?.getOrNull(1)?.takeIf { it > 0 } ?: 8L
        headDim = decKeyInfo?.shape?.getOrNull(3)?.takeIf { it > 0 } ?: 128L

        // Precompute KV tensor name strings once per model load (eliminates 32–64 String allocs per token!)
        pastDecKeyNames = Array(numDecoderLayers) { "past_key_values.$it.decoder.key" }
        pastDecValNames = Array(numDecoderLayers) { "past_key_values.$it.decoder.value" }
        pastEncKeyNames = Array(numDecoderLayers) { "past_key_values.$it.encoder.key" }
        pastEncValNames = Array(numDecoderLayers) { "past_key_values.$it.encoder.value" }
        presDecKeyNames = Array(numDecoderLayers) { "present.$it.decoder.key" }
        presDecValNames = Array(numDecoderLayers) { "present.$it.decoder.value" }
        presEncKeyNames = Array(numDecoderLayers) { "present.$it.encoder.key" }
        presEncValNames = Array(numDecoderLayers) { "present.$it.encoder.value" }
    }

    /**
     * Transcribes 16 kHz mono PCM float audio (`[-1f, 1f]`) using the currently loaded
     * Cohere Transcribe 2 model. Automatically handles long audio (>30s) via quiet-point chunking.
     */
    suspend fun transcribe(
        pcm16k: FloatArray,
        language: CohereLanguage = CohereLanguage.AUTO,
        shortClipFallbackLanguage: CohereLanguage = CohereLanguage.ENGLISH,
        transcriptMode: TranscriptMode = TranscriptMode.CLEAN,
        punctuate: Boolean = true,
        computeWordTimestamps: Boolean = true
    ): Result<TranscriptionResult> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val env = ortEnv
            val enc = encoderSession
            val dec = decoderSession
            val tok = tokenizer
            val variant = loadedVariant
            if (env == null || enc == null || dec == null || tok == null || variant == null) {
                return@withContext Result.failure(IllegalStateException("Cohere Transcribe 2 engine not loaded"))
            }
            if (pcm16k.size < 1600) {
                return@withContext Result.success(
                    TranscriptionResult(
                        text = "",
                        rawTranscript = "",
                        wordTimestamps = emptyList(),
                        latencyMs = 0L,
                        audioDurationMs = (pcm16k.size * 1000L) / 16000L,
                        modelId = variant.id,
                        languageCode = language.code,
                        transcriptMode = transcriptMode
                    )
                )
            }

            val t0 = System.currentTimeMillis()
            val totalDurationMs = (pcm16k.size * 1000L) / 16000L

            // Per Cohere Transcribe 2 model card: on clips <3.5s, pass explicit language if AUTO is selected
            val effectiveLanguage = if (language == CohereLanguage.AUTO &&
                pcm16k.size < (SHORT_CLIP_AUTO_LANG_THRESHOLD_SEC * 16000).toInt() &&
                shortClipFallbackLanguage != CohereLanguage.AUTO
            ) {
                shortClipFallbackLanguage
            } else {
                language
            }

            try {
                val chunks = melExtractor.splitAudioChunks(pcm16k)
                val chunkTexts = ArrayList<String>(chunks.size)
                val allTimestamps = ArrayList<WordTimestamp>()

                for (chunk in chunks) {
                    val (chunkText, chunkTimestamps) = transcribeChunkLocked(
                        env = env,
                        enc = enc,
                        dec = dec,
                        tok = tok,
                        chunk = chunk,
                        language = effectiveLanguage,
                        transcriptMode = transcriptMode,
                        punctuate = punctuate,
                        computeWordTimestamps = computeWordTimestamps
                    )
                    if (chunkText.isNotBlank()) {
                        chunkTexts.add(chunkText.trim())
                        allTimestamps.addAll(chunkTimestamps)
                    }
                }

                val merged = chunkTexts.joinToString(" ").trim()
                val elapsedMs = System.currentTimeMillis() - t0
                Result.success(
                    TranscriptionResult(
                        text = merged,
                        rawTranscript = merged,
                        wordTimestamps = allTimestamps,
                        latencyMs = elapsedMs,
                        audioDurationMs = totalDurationMs,
                        modelId = variant.id,
                        languageCode = effectiveLanguage.code,
                        transcriptMode = transcriptMode
                    )
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Inference failed", t)
                Result.failure(t)
            }
        }
    }

    private fun transcribeChunkLocked(
        env: OrtEnvironment,
        enc: OrtSession,
        dec: OrtSession,
        tok: CohereTokenizer,
        chunk: CohereMelSpectrogram.AudioChunk,
        language: CohereLanguage,
        transcriptMode: TranscriptMode,
        punctuate: Boolean,
        computeWordTimestamps: Boolean
    ): Pair<String, List<WordTimestamp>> {
        val spec = melExtractor.extract(chunk.samples)
        val inputShape = longArrayOf(1L, spec.numFrames.toLong(), spec.featureSize.toLong())

        val encInputTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(spec.data), inputShape)
        var encResult: OrtSession.Result? = null
        val emptyTensorsToClose = mutableListOf<OnnxTensor>()
        var firstStepResult: OrtSession.Result? = null
        var prevStepResult: OrtSession.Result? = null

        try {
            encResult = enc.run(mapOf("input_features" to encInputTensor))
            val encoderHiddenStates = encResult.get("last_hidden_state").orElseThrow() as OnnxTensor

            // Extract 10ms word_boundary_logits [1, frames, 2] if requested
            val boundaryLogits = if (computeWordTimestamps) {
                val opt = encResult.get("word_boundary_logits")
                if (opt.isPresent) extractTensorAsFloatArray(opt.get() as OnnxTensor) else null
            } else null

            // Build 6-token Cohere Transcribe 2 prompt
            val promptIds = tok.buildPromptTokens(
                language = language,
                transcriptMode = transcriptMode,
                punctuate = punctuate
            )

            // Prepare empty KV cache tensors for step 0
            val emptyDecShape = longArrayOf(1L, decKvHeads, 0L, headDim)
            val emptyEncShape = longArrayOf(1L, encKvHeads, 0L, headDim)

            val generatedTokens = ArrayList<Int>(64)
            val promptShape = longArrayOf(1L, promptIds.size.toLong())
            val inputs = HashMap<String, OnnxTensor>(2 + numDecoderLayers * 4)
            inputs["encoder_hidden_states"] = encoderHiddenStates

            var lastToken = -1
            var repeatCount = 0

            for (step in 0 until MAX_DECODE_TOKENS) {
                val idTensor = if (step == 0) {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(promptIds), promptShape)
                } else {
                    OnnxTensor.createTensor(env, LongBuffer.wrap(singleTokenIds), singleTokenShape)
                }
                inputs["input_ids"] = idTensor

                if (step == 0) {
                    for (layer in 0 until numDecoderLayers) {
                        val dk = createEmptyKvTensor(env, emptyDecShape, kvJavaType).also { emptyTensorsToClose.add(it) }
                        val dv = createEmptyKvTensor(env, emptyDecShape, kvJavaType).also { emptyTensorsToClose.add(it) }
                        val ek = createEmptyKvTensor(env, emptyEncShape, kvJavaType).also { emptyTensorsToClose.add(it) }
                        val ev = createEmptyKvTensor(env, emptyEncShape, kvJavaType).also { emptyTensorsToClose.add(it) }
                        inputs[pastDecKeyNames[layer]] = dk
                        inputs[pastDecValNames[layer]] = dv
                        inputs[pastEncKeyNames[layer]] = ek
                        inputs[pastEncValNames[layer]] = ev
                    }
                } else {
                    val decSource = prevStepResult!!
                    if (step == 1) {
                        val encSource = firstStepResult!!
                        for (layer in 0 until numDecoderLayers) {
                            inputs[pastEncKeyNames[layer]] = encSource.get(presEncKeyNames[layer]).orElseThrow() as OnnxTensor
                            inputs[pastEncValNames[layer]] = encSource.get(presEncValNames[layer]).orElseThrow() as OnnxTensor
                        }
                    }
                    for (layer in 0 until numDecoderLayers) {
                        inputs[pastDecKeyNames[layer]] = decSource.get(presDecKeyNames[layer]).orElseThrow() as OnnxTensor
                        inputs[pastDecValNames[layer]] = decSource.get(presDecValNames[layer]).orElseThrow() as OnnxTensor
                    }
                }

                val stepResult = try {
                    dec.run(inputs)
                } finally {
                    idTensor.close()
                }

                // Safely release previous step's decoder KV tensors (keeping step 0 alive for encoder KV)
                if (step > 1) {
                    prevStepResult?.close()
                }
                if (step == 0) {
                    firstStepResult = stepResult
                }
                prevStepResult = stepResult

                val logitsTensor = stepResult.get("logits").orElseThrow() as OnnxTensor
                val nextToken = argmaxLastToken(logitsTensor)

                if (nextToken == CohereTokenizer.TOKEN_EOS || nextToken == CohereTokenizer.TOKEN_PAD) {
                    break
                }
                if (nextToken == lastToken && nextToken > CohereTokenizer.SPECIAL_TOKEN_MAX_ID) {
                    repeatCount++
                    if (repeatCount >= 12) {
                        Log.w(TAG, "Repetition guard triggered at step $step for token $nextToken")
                        break
                    }
                } else {
                    lastToken = nextToken
                    repeatCount = 0
                }

                generatedTokens.add(nextToken)
                singleTokenIds[0] = nextToken.toLong()
            }

            val text = tok.decode(generatedTokens, skipSpecialTokens = true)
            val timestamps = if (computeWordTimestamps && text.isNotBlank()) {
                aligner.alignWords(
                    transcript = text,
                    audioDurationSec = chunk.samples.size / 16000f,
                    boundaryLogits = boundaryLogits,
                    melFrames = spec.numFrames,
                    chunkOffsetSec = chunk.startSec
                )
            } else {
                emptyList()
            }
            return text to timestamps
        } finally {
            if (prevStepResult !== firstStepResult) {
                runCatching { prevStepResult?.close() }
            }
            runCatching { firstStepResult?.close() }
            for (t in emptyTensorsToClose) {
                runCatching { t.close() }
            }
            runCatching { encResult?.close() }
            runCatching { encInputTensor.close() }
        }
    }

    private fun createEmptyKvTensor(
        env: OrtEnvironment,
        shape: LongArray,
        type: OnnxJavaType
    ): OnnxTensor {
        return if (type == OnnxJavaType.FLOAT16) {
            val emptyBuf = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
            OnnxTensor.createTensor(env, emptyBuf, shape, OnnxJavaType.FLOAT16)
        } else {
            OnnxTensor.createTensor(env, FloatBuffer.allocate(0), shape)
        }
    }

    /**
     * Bulk-copy greedy argmax over the final sequence position `[1, seqLen, vocabSize]`.
     * - FP32: single bulk `FloatBuffer.get(array)` copy instead of 16,384+ NIO bounds-checked reads.
     * - FP16: single bulk `ShortBuffer.get(array)` + exact monotonic IEEE-754 sign-magnitude int ordering
     *   (zero `halfToFloat()` conversions across the entire vocab!).
     */
    private fun argmaxLastToken(logitsTensor: OnnxTensor): Int {
        val info = logitsTensor.info
        val shape = info.shape // [1, seqLen, vocabSize]
        val seqLen = shape[1].toInt()
        val vocabSize = shape[2].toInt()
        val lastOffset = (seqLen - 1) * vocabSize

        var bestIdx = CohereTokenizer.TOKEN_EOS

        if (info.type == OnnxJavaType.FLOAT16) {
            if (logitShortScratch.size < vocabSize) {
                logitShortScratch = ShortArray(vocabSize)
            }
            val scratch = logitShortScratch
            val shortBuf = logitsTensor.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            shortBuf.position(lastOffset)
            shortBuf.get(scratch, 0, vocabSize)

            var bestKey = Int.MIN_VALUE
            for (v in 0 until vocabSize) {
                val h = scratch[v].toInt() and 0xFFFF
                val mag = h and 0x7FFF
                if (mag > 0x7C00) continue // Skip IEEE-754 half NaN
                val key = if ((h and 0x8000) != 0) -mag else mag
                if (key > bestKey) {
                    bestKey = key
                    bestIdx = v
                }
            }
        } else {
            if (logitFloatScratch.size < vocabSize) {
                logitFloatScratch = FloatArray(vocabSize)
            }
            val scratch = logitFloatScratch
            val floatBuf = logitsTensor.floatBuffer.duplicate()
            floatBuf.position(lastOffset)
            floatBuf.get(scratch, 0, vocabSize)

            var bestVal = Float.NEGATIVE_INFINITY
            for (v in 0 until vocabSize) {
                val f = scratch[v]
                if (f > bestVal) {
                    bestVal = f
                    bestIdx = v
                }
            }
        }
        return bestIdx
    }

    private fun extractTensorAsFloatArray(tensor: OnnxTensor): FloatArray {
        val info = tensor.info
        val total = info.numElements.toInt()
        val out = FloatArray(total)
        if (info.type == OnnxJavaType.FLOAT16) {
            val shortBuf = tensor.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            for (i in 0 until total) {
                out[i] = halfToFloat(shortBuf.get(i).toInt() and 0xFFFF)
            }
        } else {
            val fb = tensor.floatBuffer
            fb.rewind()
            fb.get(out)
        }
        return out
    }

    private fun defaultOptimalThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        // On S26 Ultra (8 cores: 2 prime + 6 performance), 4–6 intra-op threads maximizes MatMulNBits throughput
        return when {
            cores >= 8 -> 6
            cores >= 6 -> 4
            else -> max(2, cores / 2)
        }
    }
}
