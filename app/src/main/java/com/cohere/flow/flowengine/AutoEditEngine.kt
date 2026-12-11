package com.cohere.flow.flowengine

/**
 * Wispr Flow-grade local real-time text post-editor:
 * 1. Backtracking & self-correction resolution ("meet at 2, actually 3" -> "meet at 3"; "scratch that")
 * 2. Filler & stutter cleanup ("um", "uh", "I I think" -> "I think")
 * 3. Spoken formatting commands ("new paragraph", "new line", "bullet point ...")
 * 4. Smart spoken list conversion ("first ..., second ..., third ..." -> numbered list)
 * 5. Spacing & capitalization polish
 */
class AutoEditEngine {

    data class AutoEditConfig(
        val removeFillers: Boolean = true,
        val resolveSelfCorrections: Boolean = true,
        val formatSpokenLists: Boolean = true,
        val parseSpokenFormatting: Boolean = true,
        val removeDuplicateStutters: Boolean = true
    )

    companion object {
        private val FILLER_REGEX = Regex(
            """(?i)(^|[\s,(])(um+|uh+|erm+|hmm+|ah+)(?=[,\s.!?]|$)"""
        )
        private val STUTTER_REGEX = Regex(
            """(?i)\b([a-zA-Z']{1,12})\s+\1\b"""
        )
        // Words that are legitimately doubled in English ("had had", "that that", "very very")
        private val ALLOWED_DOUBLES = setOf("had", "that", "very", "really", "bye", "no", "ha")

        // Backtracking correction triggers: "at 2, actually 3" or "Sarah, no wait, Jessica"
        private val CORRECTION_TOKEN_REGEX = Regex(
            """(?i)\b(\S+)[,.\s—–-]+(?:actually|no\s+wait|wait\s+no|sorry|i\s+mean|make\s+that)[,:\s]+(\S+)"""
        )
        private val SCRATCH_THAT_REGEX = Regex(
            """(?i)(?:[^.?!\n]+[.?!]\s*|\b[^.?!\n]*?)\b(?:scratch\s+that|never\s*mind|disregard\s+that)[,.!?\s]*"""
        )
        private val SPOKEN_NEW_PARAGRAPH = Regex("""(?i)\s*\bnew\s+paragraph\b[.,]?\s*""")
        private val SPOKEN_NEW_LINE = Regex("""(?i)\s*\bnew\s+line\b[.,]?\s*""")
        private val SPOKEN_BULLET = Regex("""(?i)(?:^|[\s.!?]+)\bbullet\s+point[,:\s]+""")
        private val NUMBERED_LIST_TRIGGER = Regex(
            """(?i)\b(?:number\s+one|first)[,:\s]+(.+?)[.,;\s]+\b(?:number\s+two|second)[,:\s]+(.+?)(?:[.,;\s]+\b(?:number\s+three|third)[,:\s]+(.+?))?(?:[.,;\s]+\b(?:number\s+four|fourth)[,:\s]+(.+?))?$"""
        )
    }

    fun process(input: String, config: AutoEditConfig = AutoEditConfig()): String {
        var text = input.trim()
        if (text.isEmpty()) return text

        if (config.resolveSelfCorrections) {
            text = applySelfCorrections(text)
        }
        if (config.removeFillers) {
            text = removeFillers(text)
        }
        if (config.removeDuplicateStutters) {
            text = removeStutters(text)
        }
        if (config.parseSpokenFormatting) {
            text = applySpokenFormatting(text)
        }
        if (config.formatSpokenLists) {
            text = formatLists(text)
        }

        return cleanWhitespaceAndCaps(text)
    }

    private fun applySelfCorrections(input: String): String {
        var text = input
        // 1. Handle "scratch that" / "never mind" by removing the retracted clause
        if (SCRATCH_THAT_REGEX.containsMatchIn(text)) {
            text = SCRATCH_THAT_REGEX.replace(text, "").trim()
        }
        // 2. Handle inline token corrections: "meet at 2, actually 3" -> "meet at 3"
        // Iterate up to 4 times in case of chained corrections
        repeat(4) {
            val next = CORRECTION_TOKEN_REGEX.replace(text) { m ->
                val corrected = m.groupValues[2]
                corrected
            }
            if (next == text) return@repeat
            text = next
        }
        return text
    }

    private fun removeFillers(input: String): String {
        var text = FILLER_REGEX.replace(input) { m -> m.groupValues[1] }
        // Clean dangling commas left behind by stripped fillers (", ," or "^, ")
        text = text.replace(Regex("""^\s*[,;]+\s*"""), "")
        text = text.replace(Regex("""([.!?])\s*,+\s*"""), "$1 ")
        text = text.replace(Regex(""",\s*,+"""), ",")
        return text
    }

    private fun removeStutters(input: String): String {
        var text = input
        repeat(2) {
            text = STUTTER_REGEX.replace(text) { m ->
                val word = m.groupValues[1]
                if (word.lowercase() in ALLOWED_DOUBLES) m.value else word
            }
        }
        return text
    }

    private fun applySpokenFormatting(input: String): String {
        var text = input
        text = SPOKEN_NEW_PARAGRAPH.replace(text, "\n\n")
        text = SPOKEN_NEW_LINE.replace(text, "\n")
        return text
    }

    private fun formatLists(input: String): String {
        var text = input
        // Explicit "bullet point X, bullet point Y"
        if (SPOKEN_BULLET.containsMatchIn(text)) {
            val parts = SPOKEN_BULLET.split(text).map { it.trim().trimEnd(',', ';') }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                val hasIntro = !text.trimStart().lowercase().startsWith("bullet point")
                return if (hasIntro) {
                    val intro = parts.first().trimEnd(':') + ":"
                    val bullets = parts.drop(1).joinToString("\n") { "- ${capitalizeFirst(it)}" }
                    "$intro\n$bullets"
                } else {
                    parts.joinToString("\n") { "- ${capitalizeFirst(it)}" }
                }
            }
        }

        // Natural spoken numbered lists: "first X, second Y, third Z"
        val m = NUMBERED_LIST_TRIGGER.find(text)
        if (m != null) {
            val prefix = text.substring(0, m.range.first).trim().trimEnd(',', ':')
            val items = (1..4).mapNotNull { idx ->
                m.groups[idx]?.value?.trim()?.trimEnd(',', ';')?.takeIf { it.isNotEmpty() }
            }
            if (items.size >= 2) {
                val listBlock = items.mapIndexed { idx, item ->
                    "${idx + 1}. ${capitalizeFirst(item)}"
                }.joinToString("\n")
                return if (prefix.isNotEmpty()) "$prefix:\n$listBlock" else listBlock
            }
        }
        return text
    }

    private fun cleanWhitespaceAndCaps(input: String): String {
        val lines = input.split("\n").map { line ->
            val trimmed = line.replace(Regex("""[ \t]{2,}"""), " ")
                .replace(Regex("""\s+([.,!?;:])"""), "$1")
                .trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("-") && !trimmed[0].isDigit()) {
                capitalizeFirst(trimmed)
            } else {
                trimmed
            }
        }
        return lines.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    private fun capitalizeFirst(s: String): String {
        if (s.isEmpty()) return s
        val first = s[0]
        return if (first.isLetter() && first.isLowerCase()) {
            first.uppercaseChar() + s.substring(1)
        } else {
            s
        }
    }
}
