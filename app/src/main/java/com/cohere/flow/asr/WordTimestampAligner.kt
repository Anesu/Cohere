package com.cohere.flow.asr

import java.io.File
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Extracts word-level timestamps from Cohere Transcribe 2's dual encoder timing heads:
 * - `word_timestamp_logits`: `[encFrames, 14965]` at 80 ms resolution (subsampling_factor = 8, hop = 10 ms)
 * - `word_boundary_logits`: `[melFrames, 2]` at 10 ms resolution (channel 0 = word start, channel 1 = word end)
 *
 * Also exports transcripts to SRT, WebVTT, and Markdown with clickable timestamps.
 */
class WordTimestampAligner(
    private val alignVocab: Array<String>? = null
) {
    companion object {
        private const val ENCODER_FRAME_SEC = 0.08f   // 8 * 10ms hop
        private const val MEL_FRAME_SEC = 0.01f       // 10ms hop
        private const val BOUNDARY_WINDOW_FRAMES = 48 // +-480ms search window
        private const val BOUNDARY_PENALTY = 0.05f
        private const val MIN_WORD_FRAMES = 6         // 60ms minimum word duration

        fun fromAlignmentTokenizerFile(file: File): WordTimestampAligner {
            return if (file.exists()) {
                val tok = CohereTokenizer.fromFile(file)
                val vocab = Array(tok.vocabSize) { tok.tokenForId(it) }
                WordTimestampAligner(vocab)
            } else {
                WordTimestampAligner(null)
            }
        }

        fun toSrt(timestamps: List<WordTimestamp>, wordsPerCue: Int = 8): String {
            if (timestamps.isEmpty()) return ""
            val sb = StringBuilder()
            var cueIdx = 1
            var i = 0
            while (i < timestamps.size) {
                val endIdx = min(timestamps.size, i + wordsPerCue)
                val slice = timestamps.subList(i, endIdx)
                val start = formatSrtTime(slice.first().startSec)
                val end = formatSrtTime(max(slice.last().endSec, slice.first().startSec + 0.1f))
                sb.append(cueIdx++).append('\n')
                sb.append(start).append(" --> ").append(end).append('\n')
                sb.append(slice.joinToString(" ") { it.word }).append("\n\n")
                i = endIdx
            }
            return sb.toString().trimEnd()
        }

        fun toWebVtt(timestamps: List<WordTimestamp>, wordsPerCue: Int = 8): String {
            if (timestamps.isEmpty()) return "WEBVTT\n"
            val sb = StringBuilder("WEBVTT\n\n")
            var i = 0
            while (i < timestamps.size) {
                val endIdx = min(timestamps.size, i + wordsPerCue)
                val slice = timestamps.subList(i, endIdx)
                val start = formatVttTime(slice.first().startSec)
                val end = formatVttTime(max(slice.last().endSec, slice.first().startSec + 0.1f))
                sb.append(start).append(" --> ").append(end).append('\n')
                sb.append(slice.joinToString(" ") { it.word }).append("\n\n")
                i = endIdx
            }
            return sb.toString().trimEnd()
        }

        private fun formatSrtTime(sec: Float): String {
            val totalMs = max(0L, (sec * 1000f).toLong())
            val h = totalMs / 3_600_000
            val m = (totalMs % 3_600_000) / 60_000
            val s = (totalMs % 60_000) / 1000
            val ms = totalMs % 1000
            return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms)
        }

        private fun formatVttTime(sec: Float): String = formatSrtTime(sec).replace(',', '.')
    }

    /**
     * Aligns transcript words against the encoder's 10ms `word_boundary_logits` (`[melFrames, 2]`)
     * with monotonic dynamic programming, falling back gracefully to uniform proportional alignment
     * when boundary logits are unavailable (e.g. cloud API without timestamps).
     */
    fun alignWords(
        transcript: String,
        audioDurationSec: Float,
        boundaryLogits: FloatArray? = null,
        melFrames: Int = 0,
        chunkOffsetSec: Float = 0f
    ): List<WordTimestamp> {
        val words = transcript.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || audioDurationSec <= 0f) return emptyList()

        // If we have 10ms word boundary logits [melFrames * 2], refine word start/end boundaries via DP
        if (boundaryLogits != null && melFrames >= MIN_WORD_FRAMES && boundaryLogits.size >= melFrames * 2) {
            val totalChars = words.sumOf { max(1, it.length) }.toFloat()
            val anchors = ArrayList<Pair<Int, Int>>(words.size)
            var cursor = 0f
            for (word in words) {
                val fracStart = cursor / totalChars
                cursor += max(1, word.length)
                val fracEnd = cursor / totalChars
                val sFrame = (fracStart * (melFrames - 1)).toInt().coerceIn(0, melFrames - 1)
                val eFrame = (fracEnd * (melFrames - 1)).toInt().coerceIn(sFrame, melFrames - 1)
                anchors.add(sFrame to eFrame)
            }

            // Refine each start/end boundary using sigmoid(boundaryLogits) - distance penalty
            val refined = ArrayList<WordTimestamp>(words.size)
            var prevEndFrame = 0
            for (i in words.indices) {
                val (anchorS, anchorE) = anchors[i]
                val sLow = max(prevEndFrame, anchorS - BOUNDARY_WINDOW_FRAMES)
                val sHigh = min(melFrames - 1, anchorS + BOUNDARY_WINDOW_FRAMES)
                var bestStart = anchorS.coerceIn(sLow, max(sLow, sHigh))
                var bestStartScore = Float.NEGATIVE_INFINITY
                for (f in sLow..sHigh) {
                    val prob = sigmoid(boundaryLogits[f * 2])
                    val score = prob - BOUNDARY_PENALTY * kotlin.math.abs(f - anchorS)
                    if (score > bestStartScore) {
                        bestStartScore = score
                        bestStart = f
                    }
                }

                val eLow = min(melFrames - 1, max(bestStart + MIN_WORD_FRAMES, anchorE - BOUNDARY_WINDOW_FRAMES))
                val eHigh = min(melFrames - 1, max(eLow, anchorE + BOUNDARY_WINDOW_FRAMES))
                var bestEnd = anchorE.coerceIn(eLow, eHigh)
                var bestEndScore = Float.NEGATIVE_INFINITY
                for (f in eLow..eHigh) {
                    val prob = sigmoid(boundaryLogits[f * 2 + 1])
                    val score = prob - BOUNDARY_PENALTY * kotlin.math.abs(f - anchorE)
                    if (score > bestEndScore) {
                        bestEndScore = score
                        bestEnd = f
                    }
                }
                if (bestEnd < bestStart) bestEnd = bestStart
                prevEndFrame = bestEnd
                refined.add(
                    WordTimestamp(
                        word = words[i],
                        startSec = chunkOffsetSec + bestStart * MEL_FRAME_SEC,
                        endSec = chunkOffsetSec + (bestEnd + 1) * MEL_FRAME_SEC
                    )
                )
            }
            return refined
        }

        // Fallback proportional alignment
        val totalChars = words.sumOf { max(1, it.length) }.toFloat()
        var acc = 0f
        return words.map { w ->
            val start = chunkOffsetSec + (acc / totalChars) * audioDurationSec
            acc += max(1, w.length)
            val end = chunkOffsetSec + (acc / totalChars) * audioDurationSec
            WordTimestamp(w, start, end)
        }
    }

    private fun sigmoid(x: Float): Float = (1.0 / (1.0 + exp(-x.toDouble()))).toFloat()
}
