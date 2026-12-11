package com.cohere.flow.flowengine

import com.cohere.flow.asr.RemoteTranscribeClient
import java.util.Locale

sealed class CommandAction {
    data class ReplaceText(val newText: String, val summary: String) : CommandAction()
    data object UndoLastDictation : CommandAction()
    data object ClearField : CommandAction()
    data object SelectAll : CommandAction()
    data object CopyAll : CommandAction()
    data class NoOp(val reason: String) : CommandAction()
}

/**
 * Wispr Flow Command Mode ("edit with your voice"):
 * Operates on selected text (or the active input field) via instant offline voice commands
 * AND optional LLM semantic rewrites ("make this more professional", "translate to Spanish", "summarize").
 */
class CommandModeEngine(
    private val remoteClient: RemoteTranscribeClient? = null
) {
    suspend fun execute(
        spokenCommand: String,
        targetText: String,
        llmEnabled: Boolean = false,
        llmEndpoint: String = "",
        llmApiKey: String = "",
        llmModel: String = ""
    ): CommandAction {
        val cmd = spokenCommand.trim().trimEnd('.', '!', '?').lowercase(Locale.US)
        if (cmd.isEmpty()) return CommandAction.NoOp("Empty command")

        // 1. Field control commands (work even if targetText is empty)
        when {
            cmd == "undo" || cmd.contains("undo last") || cmd == "scratch last" ->
                return CommandAction.UndoLastDictation
            cmd == "clear" || cmd == "clear all" || cmd == "delete all" || cmd == "clear field" ->
                return CommandAction.ClearField
            cmd == "select all" ->
                return CommandAction.SelectAll
            cmd == "copy" || cmd == "copy all" || cmd == "copy that" ->
                return CommandAction.CopyAll
        }

        if (targetText.isBlank()) {
            return CommandAction.NoOp("No text selected or focused to edit")
        }

        // 2. Instant offline text transformation commands
        when {
            cmd.contains("delete last sentence") || cmd.contains("remove last sentence") -> {
                val updated = deleteLastSentence(targetText)
                return CommandAction.ReplaceText(updated, "Deleted last sentence")
            }
            cmd.contains("delete last word") || cmd.contains("remove last word") -> {
                val updated = targetText.trimEnd().replace(Regex("""\s*\S+$"""), "")
                return CommandAction.ReplaceText(updated, "Deleted last word")
            }
            cmd.contains("uppercase") || cmd.contains("all caps") -> {
                return CommandAction.ReplaceText(targetText.uppercase(Locale.US), "Converted to UPPERCASE")
            }
            cmd.contains("lowercase") -> {
                return CommandAction.ReplaceText(targetText.lowercase(Locale.US), "Converted to lowercase")
            }
            cmd.contains("title case") || cmd.contains("capitalize every word") -> {
                val titled = targetText.split(Regex("\\s+")).joinToString(" ") { w ->
                    w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                }
                return CommandAction.ReplaceText(titled, "Converted to Title Case")
            }
            cmd.contains("bullet") -> {
                val bullets = splitIntoClauses(targetText).joinToString("\n") { "- $it" }
                return CommandAction.ReplaceText(bullets, "Formatted as bullet points")
            }
            cmd.contains("numbered list") || cmd.contains("number list") -> {
                val numbered = splitIntoClauses(targetText).mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
                return CommandAction.ReplaceText(numbered, "Formatted as numbered list")
            }
            cmd.contains("join lines") || cmd.contains("remove line breaks") || cmd.contains("one paragraph") -> {
                val joined = targetText.replace(Regex("""\s*\n+\s*"""), " ").trim()
                return CommandAction.ReplaceText(joined, "Joined into one paragraph")
            }
            cmd.contains("quote") || cmd.contains("quotes") -> {
                return CommandAction.ReplaceText("\"${targetText.trim()}\"", "Wrapped in quotes")
            }
            cmd.contains("code block") -> {
                return CommandAction.ReplaceText("```\n${targetText.trim()}\n```", "Wrapped in code block")
            }
        }

        // 3. Semantic LLM rewrite (translate, summarize, tone shift, grammar fix, reply drafting)
        if (llmEnabled && llmEndpoint.isNotBlank() && remoteClient != null) {
            val sysPrompt = "You are a precision voice text editor. Apply the user's editing instruction to the provided text. Return ONLY the resulting text with no commentary, preamble, or quotes."
            val userPayload = "Instruction: $spokenCommand\n\nText:\n$targetText"
            val res = remoteClient.rewriteWithLlm(
                endpointUrl = llmEndpoint,
                apiKey = llmApiKey,
                modelName = llmModel,
                systemPrompt = sysPrompt,
                userText = userPayload
            )
            if (res.isSuccess) {
                return CommandAction.ReplaceText(res.getOrThrow(), "AI: $spokenCommand")
            }
        }

        // 4. Local fallback for "concise" / "professional" / "casual" when LLM isn't configured
        val styleEngine = ContextStyleEngine()
        return when {
            cmd.contains("concise") || cmd.contains("shorter") || cmd.contains("tighten") -> {
                val out = styleEngine.applyStyle(targetText, WritingStyle.CONCISE)
                CommandAction.ReplaceText(out, "Made more concise")
            }
            cmd.contains("professional") || cmd.contains("formal") -> {
                val out = styleEngine.applyStyle(targetText, WritingStyle.PROFESSIONAL)
                CommandAction.ReplaceText(out, "Polished to professional style")
            }
            cmd.contains("casual") || cmd.contains("friendly") -> {
                val out = styleEngine.applyStyle(targetText, WritingStyle.CASUAL)
                CommandAction.ReplaceText(out, "Relaxed to casual style")
            }
            else -> CommandAction.NoOp("Command \"$spokenCommand\" requires an AI Stylist LLM endpoint in Flow Tools")
        }
    }

    private fun deleteLastSentence(text: String): String {
        val trimmed = text.trimEnd()
        val withoutFinalPunct = trimmed.trimEnd('.', '!', '?')
        val lastBreak = maxOf(
            withoutFinalPunct.lastIndexOf('.'),
            withoutFinalPunct.lastIndexOf('!'),
            withoutFinalPunct.lastIndexOf('?'),
            withoutFinalPunct.lastIndexOf('\n')
        )
        return if (lastBreak >= 0) trimmed.substring(0, lastBreak + 1).trimEnd() else ""
    }

    private fun splitIntoClauses(text: String): List<String> {
        val byLines = text.split("\n").map { it.trim().removePrefix("- ").removePrefix("• ") }.filter { it.isNotEmpty() }
        if (byLines.size >= 2) return byLines
        return text.split(Regex("""(?<=[.!?])\s+|,\s+(?:and\s+)?"""))
            .map { it.trim().trimEnd(',', ';') }
            .filter { it.isNotEmpty() }
    }
}
