package com.cohere.flow.flowengine

import com.cohere.flow.asr.RemoteTranscribeClient

enum class WritingStyle(
    val id: String,
    val displayName: String,
    val shortDesc: String,
    val llmInstruction: String
) {
    AUTO(
        id = "auto",
        displayName = "Auto (Context-Aware)",
        shortDesc = "Automatically adapts style to the active app",
        llmInstruction = "Lightly polish dictation while preserving the speaker's natural voice."
    ),
    CASUAL(
        id = "casual",
        displayName = "Casual / Chat",
        shortDesc = "Relaxed messaging tone for texts, WhatsApp, Discord",
        llmInstruction = "Rewrite in a natural, friendly, casual texting style. Keep it brief and avoid stiff formality. Return ONLY the rewritten text."
    ),
    PROFESSIONAL(
        id = "professional",
        displayName = "Professional / Email",
        shortDesc = "Polished grammar & crisp punctuation for Gmail, Outlook, LinkedIn",
        llmInstruction = "Polish into clear, professional, well-punctuated prose suitable for work email or executive communication. Return ONLY the polished text."
    ),
    CONCISE(
        id = "concise",
        displayName = "Concise / Slack",
        shortDesc = "Tight, direct, zero-fluff communication for Slack & Teams",
        llmInstruction = "Make this concise, direct, and easy to scan for Slack or work chat without losing any key facts. Return ONLY the rewritten text."
    ),
    CODE(
        id = "code",
        displayName = "Code / Developer",
        shortDesc = "Preserves technical symbols, CLI flags, camelCase & snake_case",
        llmInstruction = "Format cleanly for a software developer in an IDE, terminal, or code review, preserving technical identifiers and code syntax. Return ONLY the text."
    ),
    VERBATIM(
        id = "verbatim",
        displayName = "Verbatim / Notes",
        shortDesc = "Exact spoken words for Obsidian, Samsung Notes & memos",
        llmInstruction = "Preserve the exact wording without stylistic changes."
    );

    companion object {
        fun fromId(id: String): WritingStyle =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class AppStyleRule(
    val packageName: String,
    val appLabel: String,
    val style: WritingStyle,
    val customPrompt: String = ""
)

/**
 * Context-Aware Per-App Style engine (Wispr Flow Styles parity, upgraded for Android apps!).
 * Automatically recognizes messaging, email, chat, notes, and developer apps via AccessibilityService.
 */
class ContextStyleEngine(
    private val remoteClient: RemoteTranscribeClient? = null
) {
    companion object {
        val DEFAULT_APP_STYLES: Map<String, WritingStyle> = mapOf(
            // Casual messaging
            "com.whatsapp" to WritingStyle.CASUAL,
            "com.google.android.apps.messaging" to WritingStyle.CASUAL,
            "com.samsung.android.messaging" to WritingStyle.CASUAL,
            "org.telegram.messenger" to WritingStyle.CASUAL,
            "org.thoughtcrime.securesms" to WritingStyle.CASUAL,
            "com.discord" to WritingStyle.CASUAL,
            "com.instagram.android" to WritingStyle.CASUAL,
            "com.snapchat.android" to WritingStyle.CASUAL,
            // Work chat
            "com.Slack" to WritingStyle.CONCISE,
            "com.microsoft.teams" to WritingStyle.CONCISE,
            "com.google.android.apps.dynamite" to WritingStyle.CONCISE,
            // Email & formal writing
            "com.google.android.gm" to WritingStyle.PROFESSIONAL,
            "com.microsoft.office.outlook" to WritingStyle.PROFESSIONAL,
            "com.samsung.android.email.provider" to WritingStyle.PROFESSIONAL,
            "com.linkedin.android" to WritingStyle.PROFESSIONAL,
            "com.google.android.apps.docs.editors.docs" to WritingStyle.PROFESSIONAL,
            "notion.id" to WritingStyle.PROFESSIONAL,
            // Developer / CLI
            "com.termux" to WritingStyle.CODE,
            "com.github.android" to WritingStyle.CODE,
            "com.sonelli.juicessh" to WritingStyle.CODE,
            // Notes
            "md.obsidian" to WritingStyle.VERBATIM,
            "com.samsung.android.app.notes" to WritingStyle.VERBATIM,
            "com.google.android.keep" to WritingStyle.VERBATIM
        )

        private val HEDGE_PHRASES = listOf(
            Regex("""(?i)\bI just wanted to (?:say|let you know) that\s+"""),
            Regex("""(?i)\bjust wanted to (?:quickly\s+)?"""),
            Regex("""(?i)\bbasically,?\s+"""),
            Regex("""(?i)\bkind of\s+"""),
            Regex("""(?i)\bsort of\s+"""),
            Regex("""(?i)\bto be honest,?\s+"""),
            Regex("""(?i)\bactually,?\s+""")
        )
    }

    fun resolveStyle(
        activePackage: String?,
        defaultStyle: WritingStyle,
        customRules: List<AppStyleRule>
    ): Pair<WritingStyle, String> {
        if (!activePackage.isNullOrBlank()) {
            customRules.firstOrNull { it.packageName == activePackage }?.let { rule ->
                return rule.style to rule.customPrompt
            }
            if (defaultStyle == WritingStyle.AUTO) {
                DEFAULT_APP_STYLES[activePackage]?.let { inferred ->
                    return inferred to ""
                }
            }
        }
        val effective = if (defaultStyle == WritingStyle.AUTO) WritingStyle.PROFESSIONAL else defaultStyle
        return effective to ""
    }

    suspend fun applyStyle(
        text: String,
        style: WritingStyle,
        customPrompt: String = "",
        llmEnabled: Boolean = false,
        llmEndpoint: String = "",
        llmApiKey: String = "",
        llmModel: String = ""
    ): String {
        if (text.isBlank() || style == WritingStyle.VERBATIM) return text

        // Optional LLM tone rewrite when user enables AI Stylist endpoint
        if (llmEnabled && llmEndpoint.isNotBlank() && remoteClient != null) {
            val sysPrompt = customPrompt.ifBlank { style.llmInstruction }
            val llmRes = remoteClient.rewriteWithLlm(
                endpointUrl = llmEndpoint,
                apiKey = llmApiKey,
                modelName = llmModel,
                systemPrompt = sysPrompt,
                userText = text
            )
            if (llmRes.isSuccess) {
                return llmRes.getOrThrow()
            }
        }

        // Fast, zero-latency local style adaptation
        return when (style) {
            WritingStyle.CASUAL -> applyCasualLocal(text)
            WritingStyle.CONCISE -> applyConciseLocal(text)
            WritingStyle.PROFESSIONAL -> applyProfessionalLocal(text)
            WritingStyle.CODE -> applyCodeLocal(text)
            WritingStyle.VERBATIM, WritingStyle.AUTO -> text
        }
    }

    private fun applyCasualLocal(text: String): String {
        // In casual texting, a single short sentence looks much more natural without a stiff trailing period
        val trimmed = text.trim()
        val sentenceCount = trimmed.count { it == '.' || it == '!' || it == '?' }
        return if (sentenceCount == 1 && trimmed.endsWith(".") && trimmed.length <= 90 && !trimmed.contains('\n')) {
            trimmed.dropLast(1)
        } else {
            trimmed
        }
    }

    private fun applyConciseLocal(text: String): String {
        var out = text
        for (hedge in HEDGE_PHRASES) {
            out = hedge.replace(out, "")
        }
        out = out.trim()
        return if (out.isNotEmpty() && out[0].isLowerCase()) {
            out[0].uppercaseChar() + out.substring(1)
        } else out
    }

    private fun applyProfessionalLocal(text: String): String {
        var out = text.trim()
        if (out.isEmpty()) return out
        if (out[0].isLowerCase()) {
            out = out[0].uppercaseChar() + out.substring(1)
        }
        // Ensure formal prose ends with proper terminal punctuation if not a list
        val last = out.last()
        if (last.isLetterOrDigit() && !out.contains('\n')) {
            out += "."
        }
        return out
    }

    private fun applyCodeLocal(text: String): String {
        var out = text
        // Spoken developer symbol conveniences
        val replacements = listOf(
            Regex("""(?i)\bopen paren\b""") to "(",
            Regex("""(?i)\bclose paren\b""") to ")",
            Regex("""(?i)\bopen bracket\b""") to "[",
            Regex("""(?i)\bclose bracket\b""") to "]",
            Regex("""(?i)\bopen brace\b""") to "{",
            Regex("""(?i)\bclose brace\b""") to "}",
            Regex("""(?i)\bfat arrow\b""") to "=>",
            Regex("""(?i)\bthin arrow\b""") to "->",
            Regex("""(?i)\bdouble equals\b""") to "==",
            Regex("""(?i)\btriple equals\b""") to "===",
            Regex("""(?i)\bnot equals\b""") to "!=",
            Regex("""(?i)\bunderscore\b""") to "_",
            Regex("""(?i)\bforward slash\b""") to "/"
        )
        for ((regex, sym) in replacements) {
            out = regex.replace(out, Regex.escapeReplacement(sym))
        }
        return out.replace(Regex("""\s*_\s*"""), "_").trim()
    }
}
