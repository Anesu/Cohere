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

    private val regexCache = object : LinkedHashMap<Pair<String, Boolean>, Regex>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, Boolean>, Regex>?): Boolean = size > 256
    }

    private fun compiledPattern(spoken: String, caseSensitive: Boolean): Regex {
        val key = spoken to caseSensitive
        return synchronized(regexCache) {
            regexCache.getOrPut(key) {
                val escaped = Regex.escape(spoken)
                val options = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
                Regex("""(?<!\w)$escaped(?!\w)""", options)
            }
        }
    }

    fun apply(text: String, rules: List<DictionaryRule>): String {
        if (text.isBlank() || rules.isEmpty()) return text
        var result = text
        val sorted = rules.sortedByDescending { it.spokenForm.length }
        for (rule in sorted) {
            val spoken = rule.spokenForm.trim()
            val target = rule.replacement.trim()
            if (spoken.isEmpty() || target.isEmpty()) continue
            val pattern = compiledPattern(spoken, rule.caseSensitive)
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
