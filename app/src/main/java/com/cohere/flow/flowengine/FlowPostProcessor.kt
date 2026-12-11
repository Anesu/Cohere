package com.cohere.flow.flowengine

import com.cohere.flow.asr.RemoteTranscribeClient

data class PostProcessInput(
    val rawTranscript: String,
    val activePackageName: String?,
    val clipboardText: String = "",
    val autoEditConfig: AutoEditEngine.AutoEditConfig = AutoEditEngine.AutoEditConfig(),
    val dictionaryRules: List<DictionaryRule> = emptyList(),
    val snippets: List<VoiceSnippet> = emptyList(),
    val defaultStyle: WritingStyle = WritingStyle.AUTO,
    val appStyleRules: List<AppStyleRule> = emptyList(),
    val llmEnabled: Boolean = false,
    val llmEndpoint: String = "",
    val llmApiKey: String = "",
    val llmModel: String = ""
)

data class PostProcessResult(
    val finalText: String,
    val appliedStyle: WritingStyle,
    val triggeredSnippet: VoiceSnippet? = null
)

/**
 * Orchestrates the complete Wispr Flow post-processing chain on top of Cohere Transcribe 2 output.
 */
class FlowPostProcessor(
    remoteClient: RemoteTranscribeClient? = null
) {
    private val autoEdit = AutoEditEngine()
    private val dictionary = PersonalDictionaryEngine()
    private val snippetEngine = SnippetEngine()
    private val styleEngine = ContextStyleEngine(remoteClient)

    suspend fun process(input: PostProcessInput): PostProcessResult {
        val raw = input.rawTranscript.trim()
        if (raw.isEmpty()) {
            return PostProcessResult("", WritingStyle.VERBATIM, null)
        }

        val (resolvedStyle, customPrompt) = styleEngine.resolveStyle(
            activePackage = input.activePackageName,
            defaultStyle = input.defaultStyle,
            customRules = input.appStyleRules
        )

        // 1. Check exact / inline voice snippets first
        val (afterSnippets, matchedSnippet) = snippetEngine.expand(
            text = raw,
            snippets = input.snippets,
            clipboardText = input.clipboardText
        )
        // If entire utterance was a direct snippet trigger, return immediately without altering snippet formatting
        if (matchedSnippet != null && afterSnippets == matchedSnippet.expansion.trim()) {
            return PostProcessResult(afterSnippets, resolvedStyle, matchedSnippet)
        }

        // 2. Auto-Edit (backtracking corrections, fillers, spoken lists & formatting)
        val afterAutoEdit = if (resolvedStyle == WritingStyle.VERBATIM) {
            afterSnippets
        } else {
            autoEdit.process(afterSnippets, input.autoEditConfig)
        }

        // 3. Personal Dictionary custom vocabulary & phonetic corrections
        val afterDict = dictionary.apply(afterAutoEdit, input.dictionaryRules)

        // 4. Context-Aware App Style (local or optional LLM tone rewriter)
        val finalStyled = styleEngine.applyStyle(
            text = afterDict,
            style = resolvedStyle,
            customPrompt = customPrompt,
            llmEnabled = input.llmEnabled,
            llmEndpoint = input.llmEndpoint,
            llmApiKey = input.llmApiKey,
            llmModel = input.llmModel
        )

        return PostProcessResult(
            finalText = finalStyled,
            appliedStyle = resolvedStyle,
            triggeredSnippet = matchedSnippet
        )
    }
}
