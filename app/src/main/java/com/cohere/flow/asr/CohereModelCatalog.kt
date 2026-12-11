package com.cohere.flow.asr

import kotlinx.serialization.Serializable

enum class ModelFamily(val displayName: String, val repoId: String, val paramCount: String) {
    NANO_2_0(
        displayName = "Cohere Transcribe 2.0 Nano",
        repoId = "onnx-community/cohere-transcribe-2.0-nano-ONNX",
        paramCount = "450M"
    ),
    FULL_2_0(
        displayName = "Cohere Transcribe 2.0",
        repoId = "onnx-community/cohere-transcribe-2.0-ONNX",
        paramCount = "2B"
    )
}

enum class ModelPrecision(val suffix: String, val label: String, val usesFp16Kv: Boolean) {
    Q4F16("_q4f16", "Q4 + FP16", true),
    Q4("_q4", "Q4 (INT4/FP32)", false),
    FP32("", "FP32 (Full)", false)
}

data class ModelFileSpec(
    val remotePath: String,
    val localRelativePath: String,
    val expectedSizeBytes: Long
)

enum class CohereModelVariant(
    val id: String,
    val family: ModelFamily,
    val precision: ModelPrecision,
    val displayName: String,
    val tagline: String,
    val approxRamMb: Int,
    val approxDiskMb: Int,
    val recommended: Boolean,
    val encoderDataShards: Int
) {
    NANO_Q4F16(
        id = "nano_q4f16",
        family = ModelFamily.NANO_2_0,
        precision = ModelPrecision.Q4F16,
        displayName = "Transcribe 2.0 Nano (Q4F16)",
        tagline = "Smallest & ultra-fast (~372 MB) — instant on-device dictation",
        approxRamMb = 520,
        approxDiskMb = 375,
        recommended = false,
        encoderDataShards = 1
    ),
    NANO_Q4(
        id = "nano_q4",
        family = ModelFamily.NANO_2_0,
        precision = ModelPrecision.Q4,
        displayName = "Transcribe 2.0 Nano (Q4)",
        tagline = "Recommended Daily Driver (~545 MB) — rock-solid speed & accuracy",
        approxRamMb = 720,
        approxDiskMb = 545,
        recommended = true,
        encoderDataShards = 1
    ),
    NANO_FP32(
        id = "nano_fp32",
        family = ModelFamily.NANO_2_0,
        precision = ModelPrecision.FP32,
        displayName = "Transcribe 2.0 Nano (FP32)",
        tagline = "Unquantized 450M (~1.9 GB) — zero quantization loss",
        approxRamMb = 2200,
        approxDiskMb = 1895,
        recommended = false,
        encoderDataShards = 2
    ),
    FULL_2B_Q4F16(
        id = "full_2b_q4f16",
        family = ModelFamily.FULL_2_0,
        precision = ModelPrecision.Q4F16,
        displayName = "Transcribe 2.0 2B (Q4F16)",
        tagline = "Flagship 2B compact (~1.6 GB) — elite accuracy & code-switching",
        approxRamMb = 2100,
        approxDiskMb = 1620,
        recommended = false,
        encoderDataShards = 2
    ),
    FULL_2B_Q4(
        id = "full_2b_q4",
        family = ModelFamily.FULL_2_0,
        precision = ModelPrecision.Q4,
        displayName = "Transcribe 2.0 2B (Q4)",
        tagline = "S26 Ultra Powerhouse (~2.3 GB) — #1 open ASR, fits effortlessly in 16 GB RAM",
        approxRamMb = 2900,
        approxDiskMb = 2290,
        recommended = true,
        encoderDataShards = 2
    ),
    FULL_2B_FP32(
        id = "full_2b_fp32",
        family = ModelFamily.FULL_2_0,
        precision = ModelPrecision.FP32,
        displayName = "Transcribe 2.0 2B (FP32)",
        tagline = "Studio Reference 2B (~8.7 GB) — built for 16 GB RAM + 1 TB storage",
        approxRamMb = 9600,
        approxDiskMb = 8675,
        recommended = false,
        encoderDataShards = 8
    );

    val encoderOnnxName: String get() = "encoder_model${precision.suffix}.onnx"
    val decoderOnnxName: String get() = "decoder_model_merged${precision.suffix}.onnx"

    fun baseUrl(): String = "https://huggingface.co/${family.repoId}/resolve/main/"

    fun requiredFiles(): List<ModelFileSpec> {
        val list = mutableListOf<ModelFileSpec>()
        // Config & Tokenizers
        list += ModelFileSpec("config.json", "config.json", 2_000L)
        list += ModelFileSpec("tokenizer.json", "tokenizer.json", 1_850_000L)
        list += ModelFileSpec("alignment_tokenizer/tokenizer.json", "alignment_tokenizer/tokenizer.json", 1_600_000L)

        // Encoder ONNX + external data shards
        val encOnnx = "onnx/$encoderOnnxName"
        list += ModelFileSpec(encOnnx, encOnnx, if (family == ModelFamily.NANO_2_0) 1_100_000L else 2_500_000L)
        for (i in 0 until encoderDataShards) {
            val dataSuffix = if (i == 0) "${encoderOnnxName}_data" else "${encoderOnnxName}_data_$i"
            val sizeEst = when {
                this == NANO_Q4F16 -> 290_239_210L
                this == NANO_Q4 -> 423_022_036L
                this == NANO_FP32 && i == 0 -> 1_068_846_548L
                this == NANO_FP32 && i == 1 -> 419_176_448L
                this == FULL_2B_Q4F16 && i == 0 -> 1_073_306_346L
                this == FULL_2B_Q4F16 && i == 1 -> 421_171_200L
                this == FULL_2B_Q4 && i == 0 -> 1_073_694_164L
                this == FULL_2B_Q4 && i == 1 -> 1_047_756_800L
                this == FULL_2B_FP32 && i < 7 -> 1_065_000_000L
                else -> 543_948_800L
            }
            list += ModelFileSpec("onnx/$dataSuffix", "onnx/$dataSuffix", sizeEst)
        }

        // Decoder ONNX + external data
        val decOnnx = "onnx/$decoderOnnxName"
        list += ModelFileSpec(decOnnx, decOnnx, if (family == ModelFamily.NANO_2_0) 260_000L else 500_000L)
        val decDataSize = when (this) {
            NANO_Q4F16 -> 80_740_352L
            NANO_Q4 -> 119_590_912L
            NANO_FP32 -> 402_706_432L
            FULL_2B_Q4F16 -> 118_489_088L
            FULL_2B_Q4 -> 161_583_104L
            FULL_2B_FP32 -> 671_191_040L
        }
        list += ModelFileSpec("onnx/${decoderOnnxName}_data", "onnx/${decoderOnnxName}_data", decDataSize)
        return list
    }

    companion object {
        fun fromId(id: String): CohereModelVariant =
            entries.firstOrNull { it.id == id } ?: NANO_Q4
    }
}

/**
 * All 14 languages supported by Cohere Transcribe 2 + automatic language detection (<|unklang|>).
 * Token IDs verified directly against CohereLabs/cohere-transcribe-2.0 tokenizer.json.
 */
enum class CohereLanguage(
    val code: String?,
    val displayName: String,
    val tokenId: Int
) {
    AUTO(null, "Auto-Detect (14 Languages)", 21),
    ENGLISH("en", "English", 62),
    SPANISH("es", "Spanish", 169),
    FRENCH("fr", "French", 69),
    GERMAN("de", "German", 76),
    ITALIAN("it", "Italian", 97),
    PORTUGUESE("pt", "Portuguese", 149),
    DUTCH("nl", "Dutch", 60),
    POLISH("pl", "Polish", 148),
    GREEK("el", "Greek", 77),
    ARABIC("ar", "Arabic", 28),
    CHINESE("zh", "Chinese (Mandarin)", 50),
    JAPANESE("ja", "Japanese", 98),
    KOREAN("ko", "Korean", 110),
    VIETNAMESE("vi", "Vietnamese", 194);

    companion object {
        fun fromCode(code: String?): CohereLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class TranscriptMode(val apiName: String, val displayName: String, val tokenId: Int) {
    CLEAN("clean", "Clean (Dictation)", 222),
    VERBATIM("verbatim", "Verbatim (As Spoken)", 221);

    companion object {
        fun fromApiName(name: String): TranscriptMode =
            entries.firstOrNull { it.apiName == name } ?: CLEAN
    }
}

enum class ExecutionBackend(val id: String, val displayName: String, val description: String) {
    CPU_OPTIMIZED("cpu", "Snapdragon CPU (KleidiAI / NEON)", "Fastest & most reliable for 4-bit MatMulNBits on S26 Ultra"),
    XNNPACK("xnnpack", "XNNPACK ARM64", "SIMD-accelerated FP32/FP16 operator kernels"),
    NNAPI("nnapi", "Android NNAPI (Hybrid)", "Attempts DSP/NPU offload with CPU fallback for dynamic ops");

    companion object {
        fun fromId(id: String): ExecutionBackend =
            entries.firstOrNull { it.id == id } ?: CPU_OPTIMIZED
    }
}

enum class InferenceProvider(val id: String, val displayName: String) {
    ON_DEVICE("on_device", "On-Device (Local ONNX)"),
    COHERE_API("cohere_api", "Cohere Cloud API"),
    CUSTOM_VLLM("custom_vllm", "Self-Hosted vLLM / OpenAI Endpoint");

    companion object {
        fun fromId(id: String): InferenceProvider =
            entries.firstOrNull { it.id == id } ?: ON_DEVICE
    }
}

@Serializable
data class WordTimestamp(
    val word: String,
    val startSec: Float,
    val endSec: Float
)

data class TranscriptionResult(
    val text: String,
    val rawTranscript: String,
    val wordTimestamps: List<WordTimestamp>,
    val latencyMs: Long,
    val audioDurationMs: Long,
    val modelId: String,
    val languageCode: String?,
    val transcriptMode: TranscriptMode,
    val rtfx: Float = if (latencyMs > 0) (audioDurationMs.toFloat() / latencyMs.toFloat()) else 0f
)
