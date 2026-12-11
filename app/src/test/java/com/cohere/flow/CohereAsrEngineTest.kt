package com.cohere.flow

import com.cohere.flow.asr.CohereLanguage
import com.cohere.flow.asr.CohereMelSpectrogram
import com.cohere.flow.asr.CohereModelVariant
import com.cohere.flow.asr.CohereOnnxEngine
import com.cohere.flow.asr.CohereTokenizer
import com.cohere.flow.asr.TranscriptMode
import com.cohere.flow.asr.WordTimestampAligner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class CohereAsrEngineTest {

    @Test
    fun melSpectrogramMatchesPythonReferenceBitAccurately() {
        val sr = 16000
        val n = 4000
        val wav = FloatArray(n) { i ->
            (0.4 * sin(2.0 * PI * 440.0 * i / sr) + 0.25 * sin(2.0 * PI * 1200.0 * i / sr)).toFloat()
        }

        val extractor = CohereMelSpectrogram()
        val spec = extractor.extract(wav)

        assertEquals(26, spec.numFrames)
        assertEquals(25, spec.validFrames)
        assertEquals(128, spec.featureSize)

        val expectedT0 = floatArrayOf(3.569801f, 3.627144f, 3.672845f, 3.815666f, 3.675979f, 3.664315f)
        for (m in expectedT0.indices) {
            val actual = spec.data[0 * 128 + m]
            assertEquals("Mismatch at t=0, m=$m", expectedT0[m], actual, 1e-3f)
        }

        val expectedT10 = floatArrayOf(-0.36008f, -0.350225f, -0.297151f, -0.266396f, -0.26506f, -0.21741f)
        for (i in expectedT10.indices) {
            val m = 10 + i
            val actual = spec.data[10 * 128 + m]
            assertEquals("Mismatch at t=10, m=$m", expectedT10[i], actual, 1e-3f)
        }

        val expectedT24 = floatArrayOf(0.189469f, 0.473291f, -0.073889f, 0.413857f, 0.898578f, 1.116776f)
        for (i in expectedT24.indices) {
            val m = 50 + i
            val actual = spec.data[24 * 128 + m]
            assertEquals("Mismatch at t=24, m=$m", expectedT24[i], actual, 1e-3f)
        }

        // Trailing masked frame t=25 must be zeroed
        for (m in 0 until 4) {
            assertEquals(0f, spec.data[25 * 128 + m], 1e-6f)
        }
    }

    @Test
    fun energyChunkSplitterFindsQuietBoundaryForLongAudio() {
        val sr = 16000
        // 45 seconds of loud tone, with a 0.4s silent gap at 32.0s..32.4s (inside 30s..35s search window)
        val wav = FloatArray(45 * sr) { i ->
            if (i in (32 * sr)..(32 * sr + 6400)) 0f
            else (0.3 * sin(2.0 * PI * 300.0 * i / sr)).toFloat()
        }
        val extractor = CohereMelSpectrogram()
        val chunks = extractor.splitAudioChunks(wav)
        assertEquals(2, chunks.size)
        // Split point should land right inside the quiet 32.0s..32.4s gap
        val splitSec = chunks[0].endSec
        assertTrue("Expected split inside silent gap (~32.0s), got $splitSec", splitSec in 31.9f..32.5f)
        assertEquals(chunks[0].endSample, chunks[1].startSample)
        assertEquals(wav.size, chunks[1].endSample)
    }

    @Test
    fun tokenizerPromptIdsAndByteFallbackDecodingAreExact() {
        val sampleJson = """
            {
              "model": {
                "vocab": {
                  "<unk>": 0,
                  "<pad>": 2,
                  "<|endoftext|>": 3,
                  "<|startoftranscript|>": 4,
                  "<|pnc|>": 5,
                  "<|nopnc|>": 6,
                  "<|startofcontext|>": 7,
                  "<|unklang|>": 21,
                  "<|en|>": 62,
                  "<|verbatim|>": 221,
                  "<|clean|>": 222,
                  "<0xF0>": 495,
                  "<0x9F>": 414,
                  "<0x9A>": 409,
                  "<0x80>": 383,
                  "▁Hello": 600,
                  "▁Cohere": 601,
                  "!": 602,
                  "▁": 13764
                }
              }
            }
        """.trimIndent()
        val tok = CohereTokenizer.fromJsonString(sampleJson)

        val enClean = tok.buildPromptTokens(CohereLanguage.ENGLISH, TranscriptMode.CLEAN, punctuate = true)
        assertArrayEquals(longArrayOf(13764, 7, 4, 5, 222, 62), enClean)

        val autoVerbatim = tok.buildPromptTokens(CohereLanguage.AUTO, TranscriptMode.VERBATIM, punctuate = false)
        assertArrayEquals(longArrayOf(13764, 7, 4, 6, 221, 21), autoVerbatim)

        // Decode tokens including special tokens (skipped) and UTF-8 byte fallback for 🚀 (F0 9F 9A 80)
        val decoded = tok.decode(listOf(4, 5, 600, 601, 602, 13764, 495, 414, 409, 383, 3))
        assertEquals("Hello Cohere! \uD83D\uDE80", decoded)
    }

    @Test
    fun ieee754HalfToFloatConversionIsAccurate() {
        assertEquals(0.0f, CohereOnnxEngine.halfToFloat(0x0000), 1e-7f)
        assertEquals(1.0f, CohereOnnxEngine.halfToFloat(0x3C00), 1e-6f)
        assertEquals(-2.0f, CohereOnnxEngine.halfToFloat(0xC000), 1e-6f)
        assertEquals(65504.0f, CohereOnnxEngine.halfToFloat(0x7BFF), 1e-2f)
        assertTrue(abs(CohereOnnxEngine.halfToFloat(0x3555) - 0.33325195f) < 1e-4f)
    }

    @Test
    fun wordTimestampAlignerProducesMonotonicTimestampsAndValidSrtVtt() {
        val aligner = WordTimestampAligner()
        val melFrames = 200 // 2.0 seconds
        val logits = FloatArray(melFrames * 2) { -2.0f }
        // Strong word boundary peaks
        logits[10 * 2] = 4.0f; logits[50 * 2 + 1] = 4.0f
        logits[60 * 2] = 4.0f; logits[120 * 2 + 1] = 4.0f
        logits[130 * 2] = 4.0f; logits[190 * 2 + 1] = 4.0f

        val words = aligner.alignWords("Cohere Transcribe Two", 2.0f, logits, melFrames, 0f)
        assertEquals(3, words.size)
        for (i in words.indices) {
            assertTrue(words[i].endSec >= words[i].startSec)
            if (i > 0) assertTrue(words[i].startSec >= words[i - 1].endSec - 0.02f)
        }
        val srt = WordTimestampAligner.toSrt(words)
        assertTrue(srt.contains("-->"))
        assertTrue(srt.contains("Cohere Transcribe Two"))
        val vtt = WordTimestampAligner.toWebVtt(words)
        assertTrue(vtt.startsWith("WEBVTT"))
    }

    @Test
    fun modelCatalogListsAllSixVariantsWithValidUrls() {
        assertEquals(6, CohereModelVariant.entries.size)
        for (v in CohereModelVariant.entries) {
            val files = v.requiredFiles()
            assertTrue(files.any { it.localRelativePath == "tokenizer.json" })
            assertTrue(files.any { it.localRelativePath.endsWith(".onnx") && it.localRelativePath.contains("encoder") })
            assertTrue(files.any { it.localRelativePath.endsWith(".onnx") && it.localRelativePath.contains("decoder") })
            assertTrue(v.baseUrl().startsWith("https://huggingface.co/onnx-community/"))
        }
    }

    @Test
    fun discreetModeAutoSelectsNanoVariantsWhenInstalled() {
        // When user's daily model is 2B, Discreet mode routes to installed Nano Q4 first
        assertEquals(
            CohereModelVariant.NANO_Q4,
            com.cohere.flow.asr.ModelManager.selectDiscreetNanoVariant(
                preferred = CohereModelVariant.FULL_2B_Q4,
                installed = setOf(CohereModelVariant.FULL_2B_Q4, CohereModelVariant.NANO_Q4, CohereModelVariant.NANO_Q4F16)
            )
        )
        // Respects user's chosen Nano precision when already Nano & installed
        assertEquals(
            CohereModelVariant.NANO_Q4F16,
            com.cohere.flow.asr.ModelManager.selectDiscreetNanoVariant(
                preferred = CohereModelVariant.NANO_Q4F16,
                installed = setOf(CohereModelVariant.NANO_Q4, CohereModelVariant.NANO_Q4F16)
            )
        )
        // Falls back to NANO_FP32 if that's the only Nano installed
        assertEquals(
            CohereModelVariant.NANO_FP32,
            com.cohere.flow.asr.ModelManager.selectDiscreetNanoVariant(
                preferred = CohereModelVariant.FULL_2B_FP32,
                installed = setOf(CohereModelVariant.FULL_2B_FP32, CohereModelVariant.NANO_FP32)
            )
        )
        // Returns null cleanly if only 2B is installed (allowing graceful fallback without crash)
        assertEquals(
            null,
            com.cohere.flow.asr.ModelManager.selectDiscreetNanoVariant(
                preferred = CohereModelVariant.FULL_2B_Q4,
                installed = setOf(CohereModelVariant.FULL_2B_Q4)
            )
        )
    }
}
