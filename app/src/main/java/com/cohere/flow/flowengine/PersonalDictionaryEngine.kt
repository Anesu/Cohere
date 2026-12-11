package com.cohere.flow.flowengine

data class DictionaryRule(
    val id: Long = 0L,
    val spokenForm: String,
    val replacement: String,
    val caseSensitive: Boolean = false,
    val autoLearned: Boolean = false
)

/**
 * Wispr Flow Personal Dictionary engine:
 * - Applies custom vocabulary, proper nouns, technical acronyms, and phonetic alias replacements
 * - Detects single-word user corrections to auto-learn new personal vocabulary entries
 */
class PersonalDictionaryEngine {

    fun apply(text: String, rules: List<DictionaryRule>): String {
        if (text.isBlank() || rules.isEmpty()) return text
        var result = text
        // Apply longer spoken phrases first so multi-word entries take precedence over single words
        val sorted = rules.sortedByDescending { it.spokenForm.length }
        for (rule in sorted) {
            val spoken = rule.spokenForm.trim()
            val target = rule.replacement.trim()
            if (spoken.isEmpty() || target.isEmpty()) continue
            val escaped = Regex.escape(spoken)
            val options = if (rule.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
            val pattern = Regex("""(?<!\w)$escaped(?!\w)""", options)
            result = pattern.replace(result, Regex.escapeReplacement(target))
        }
        return result
    }

    /**
     * Compares an original dictated string against a user-edited version and extracts
     * a single-word correction candidate (e.g. "cohere" -> "Cohere", "Anes" -> "Anesu")
     * for Wispr Flow's auto-learning dictionary.
     */
    fun detectAutoLearnCandidate(original: String, edited: String): Pair<String, String>? {
        val origWords = original.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val editWords = edited.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (origWords.size != editWords.size || origWords.isEmpty()) return null

        var diffIndex = -1
        for (i in origWords.indices) {
            val a = origWords[i].trim(',', '.', '!', '?', ';', ':', '"', '\'')
            val b = editWords[i].trim(',', '.', '!', '?', ';', ':', '"', '\'')
            if (a != b) {
                if (diffIndex != -1) return null // More than one word changed
                diffIndex = i
            }
        }
        if (diffIndex == -1) return null
        val spoken = origWords[diffIndex].trim(',', '.', '!', '?', ';', ':', '"', '\'')
        val corrected = editWords[diffIndex].trim(',', '.', '!', '?', ';', ':', '"', '\'')
        if (spoken.length < 2 || corrected.length < 2) return null
        return spoken to corrected
    }
}
