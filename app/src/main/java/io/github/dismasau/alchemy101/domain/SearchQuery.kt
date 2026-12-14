package io.github.dismasau.alchemy101.domain

/** Turns what the user typed into a safe SQLite full-text MATCH expression. */
object SearchQuery {
    /** Lower-case words of letters and digits; punctuation and FTS operators are dropped. */
    fun words(text: String): List<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /**
     * Every word must appear, each as a prefix, in any order: "chick brea" matches
     * "Chicken, breast". Null when there is nothing to search for.
     */
    fun toMatch(text: String): String? =
        words(text).takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }
}
