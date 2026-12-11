package com.cohere.flow.asr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Optional Cloud / Self-Hosted vLLM client for Cohere Transcribe 2 + optional LLM Tone Rewriter / Command Mode.
 * - Supports Cohere API (`transcribe-2.0` / `transcribe-2.0-nano`)
 * - Supports Self-Hosted vLLM OpenAI-compatible `/v1/audio/transcriptions` (CohereLabs/cohere-transcribe-2.0-vllm)
 * - Supports any OpenAI-compatible or local Ollama/llama.cpp chat completions endpoint for AI Tone Rewriting & Command Mode
 */
class RemoteTranscribeClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun transcribeRemote(
        wavFile: File,
        provider: InferenceProvider,
        apiKey: String,
        endpointUrl: String,
        modelName: String,
        language: CohereLanguage,
        transcriptMode: TranscriptMode,
        audioDurationMs: Long
    ): Result<TranscriptionResult> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        try {
            val url = when (provider) {
                InferenceProvider.COHERE_API -> endpointUrl.ifBlank { "https://api.cohere.com/v2/audio/transcriptions" }
                InferenceProvider.CUSTOM_VLLM -> endpointUrl.ifBlank { "http://127.0.0.1:8000/v1/audio/transcriptions" }
                InferenceProvider.ON_DEVICE -> return@withContext Result.failure(IllegalArgumentException("Not a remote provider"))
            }

            val bodyBuilder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    wavFile.name,
                    wavFile.asRequestBody("audio/wav".toMediaType())
                )
                .addFormDataPart("model", modelName.ifBlank { "transcribe-2.0" })
                .addFormDataPart("transcript_mode", transcriptMode.apiName)

            language.code?.let { bodyBuilder.addFormDataPart("language", it) }

            val reqBuilder = Request.Builder()
                .url(url)
                .post(bodyBuilder.build())
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}: $rawBody"))
                }
                val parsed = json.parseToJsonElement(rawBody).jsonObject
                val text = parsed["text"]?.jsonPrimitive?.content.orEmpty().trim()
                val latency = System.currentTimeMillis() - t0
                val words = WordTimestampAligner().alignWords(text, audioDurationMs / 1000f)
                Result.success(
                    TranscriptionResult(
                        text = text,
                        rawTranscript = text,
                        wordTimestamps = words,
                        latencyMs = latency,
                        audioDurationMs = audioDurationMs,
                        modelId = "${provider.id}:$modelName",
                        languageCode = language.code,
                        transcriptMode = transcriptMode
                    )
                )
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Optional LLM post-processor for Wispr Flow-style semantic Command Mode & Style Tone Rewriting.
     * Compatible with OpenAI, Cohere v2 compatibility endpoint, Groq, OpenRouter, Ollama, or local llama.cpp.
     */
    suspend fun rewriteWithLlm(
        endpointUrl: String,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userText: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (endpointUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("LLM endpoint not configured"))
        }
        try {
            val payload = JSONObject().apply {
                put("model", modelName.ifBlank { "command-a-03-2025" })
                put("temperature", 0.2)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", userText))
                    }
                )
            }
            val reqBuilder = Request.Builder()
                .url(endpointUrl)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("LLM HTTP ${resp.code}: $raw"))
                }
                val root = json.parseToJsonElement(raw).jsonObject
                // OpenAI chat completions format
                val openAiText = root["choices"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content
                // Cohere v2 chat format fallback
                val cohereText = root["message"]?.jsonObject?.get("content")?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("text")?.jsonPrimitive?.content
                val content = (openAiText ?: cohereText)?.trim().orEmpty()
                if (content.isBlank()) {
                    Result.failure(IllegalStateException("Empty LLM response"))
                } else {
                    Result.success(content)
                }
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
