package com.cohere.flow.flowengine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceSnippet(
    val id: Long = 0L,
    val triggerPhrase: String,
    val expansion: String,
    val isEnabled: Boolean = true
)

/**
 * Wispr Flow Voice Snippets engine:
 * Expands spoken trigger phrases ("my email", "calendar link", "email signature", "standup template")
 * into reusable blocks with dynamic template variables: `{date}`, `{time}`, `{datetime}`, `{clipboard}`.
 */
class SnippetEngine {

    fun expand(
        text: String,
        snippets: List<VoiceSnippet>,
        clipboardText: String = "",
        now: Date = Date()
    ): Pair<String, VoiceSnippet?> {
        if (text.isBlank() || snippets.isEmpty()) return text to null
        val enabled = snippets.filter { it.isEnabled && it.triggerPhrase.isNotBlank() }
            .sortedByDescending { it.triggerPhrase.length }

        val normalizedInput = text.trim().trimEnd('.', '!', '?', ',').lowercase(Locale.US)

        // 1. Exact full-utterance match (highest priority: "insert my calendar link" or "calendar link")
        for (snippet in enabled) {
            val trig = snippet.triggerPhrase.trim().lowercase(Locale.US)
            if (normalizedInput == trig ||
                normalizedInput == "insert $trig" ||
                normalizedInput == "paste $trig" ||
                normalizedInput == "use $trig"
            ) {
                return resolveVariables(snippet.expansion, clipboardText, now) to snippet
            }
        }

        // 2. Inline phrase expansion ("Here is my calendar link for tomorrow")
        var current = text
        var matched: VoiceSnippet? = null
        for (snippet in enabled) {
            val trig = snippet.triggerPhrase.trim()
            val regex = Regex("""(?i)(?<!\w)${Regex.escape(trig)}(?!\w)""")
            if (regex.containsMatchIn(current)) {
                val expanded = resolveVariables(snippet.expansion, clipboardText, now)
                current = regex.replace(current, Regex.escapeReplacement(expanded))
                if (matched == null) matched = snippet
            }
        }
        return current to matched
    }

    private fun resolveVariables(template: String, clipboardText: String, now: Date): String {
        val dateStr = SimpleDateFormat("MMMM d, yyyy", Locale.US).format(now)
        val timeStr = SimpleDateFormat("h:mm a", Locale.US).format(now)
        val dateTimeStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(now)
        return template
            .replace("{date}", dateStr)
            .replace("{time}", timeStr)
            .replace("{datetime}", dateTimeStr)
            .replace("{clipboard}", clipboardText)
    }
}
