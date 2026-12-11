package com.cohere.flow.asr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Exact Cohere Transcribe 2.0 / 2.0 Nano tokenizer & decoder.
 *
 * Verified directly against `onnx-community/cohere-transcribe-2.0-nano-ONNX/tokenizer.json`:
 * - Vocab size: 16384
 * - Special tokens: IDs 0..254
 *   - 0 = <unk>, 1 = <|nospeech|>, 2 = <pad>, 3 = <|endoftext|>, 4 = <|startoftranscript|>
 *   - 5 = <|pnc|>, 6 = <|nopnc|>, 7 = <|startofcontext|>
 *   - 21 = <|unklang|>, 221 = <|verbatim|>, 222 = <|clean|>
 *   - 13764 = "▁" (decoder_start_token_id)
 * - Byte-fallback tokens: IDs 255..510 (<0x00> .. <0xFF>)
 * - Decoder pipeline: Replace("▁" -> " ") -> ByteFallback -> Fuse -> Strip(start=1, stop=0)
 */
class CohereTokenizer(
    private val idToToken: Array<String>,
    private val tokenToId: Map<String, Int>
) {
    companion object {
        const val TOKEN_UNK = 0
        const val TOKEN_NOSPEECH = 1
        const val TOKEN_PAD = 2
        const val TOKEN_EOS = 3
        const val TOKEN_START_OF_TRANSCRIPT = 4
        const val TOKEN_PNC = 5
        const val TOKEN_NOPNC = 6
        const val TOKEN_START_OF_CONTEXT = 7
        const val TOKEN_UNKLANG = 21
        const val TOKEN_VERBATIM = 221
        const val TOKEN_CLEAN = 222
        const val TOKEN_DECODER_START = 13764 // "▁"
        const val SPECIAL_TOKEN_MAX_ID = 254
        const val BYTE_FALLBACK_START_ID = 255
        const val BYTE_FALLBACK_END_ID = 510

        fun fromFile(tokenizerJsonFile: File): CohereTokenizer {
            return fromJsonString(tokenizerJsonFile.readText(Charsets.UTF_8))
        }

        fun fromJsonString(jsonText: String): CohereTokenizer {
            val root = Json.parseToJsonElement(jsonText).jsonObject
            val vocabObj = root["model"]!!.jsonObject["vocab"]!!.jsonObject
            var maxId = 0
            for ((_, v) in vocabObj) {
                val id = v.jsonPrimitive.int
                if (id > maxId) maxId = id
            }
            val idToToken = Array(maxId + 1) { "" }
            val tokenToId = HashMap<String, Int>(vocabObj.size * 2)
            for ((tok, v) in vocabObj) {
                val id = v.jsonPrimitive.int
                if (id in idToToken.indices) {
                    idToToken[id] = tok
                }
                tokenToId[tok] = id
            }
            return CohereTokenizer(idToToken, tokenToId)
        }
    }

    val vocabSize: Int get() = idToToken.size

    /**
     * Builds the exact 6-token Cohere Transcribe 2 decoder prompt:
     * `["▁", "<|startofcontext|>", "<|startoftranscript|>", "<|pnc|>" | "<|nopnc|>", "<|clean|>" | "<|verbatim|>", "<|lang|>" | "<|unklang|>"]`
     */
    fun buildPromptTokens(
        language: CohereLanguage = CohereLanguage.AUTO,
        transcriptMode: TranscriptMode = TranscriptMode.CLEAN,
        punctuate: Boolean = true
    ): LongArray {
        val startId = tokenToId["▁"] ?: TOKEN_DECODER_START
        val pncId = if (punctuate) TOKEN_PNC else TOKEN_NOPNC
        return longArrayOf(
            startId.toLong(),
            TOKEN_START_OF_CONTEXT.toLong(),
            TOKEN_START_OF_TRANSCRIPT.toLong(),
            pncId.toLong(),
            transcriptMode.tokenId.toLong(),
            language.tokenId.toLong()
        )
    }

    /**
     * Decodes generated token IDs (excluding prompt prefix) into clean UTF-8 text.
     */
    fun decode(tokenIds: List<Int>, skipSpecialTokens: Boolean = true): String {
        val bytes = ByteArrayOutputStream(tokenIds.size * 6)
        for (id in tokenIds) {
            if (id < 0 || id >= idToToken.size) continue
            if (skipSpecialTokens && id <= SPECIAL_TOKEN_MAX_ID) continue

            if (id in BYTE_FALLBACK_START_ID..BYTE_FALLBACK_END_ID) {
                bytes.write(id - BYTE_FALLBACK_START_ID)
                continue
            }

            val piece = idToToken[id]
            if (piece.isEmpty()) continue
            val replaced = piece.replace('\u2581', ' ')
            bytes.write(replaced.toByteArray(Charsets.UTF_8))
        }
        val decoded = bytes.toString(Charsets.UTF_8.name())
        // Exact HF Strip(content=" ", start=1, stop=0)
        return if (decoded.startsWith(" ")) decoded.substring(1) else decoded
    }

    fun tokenForId(id: Int): String = if (id in idToToken.indices) idToToken[id] else ""
}
