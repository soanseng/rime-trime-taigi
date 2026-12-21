package com.osfans.trime.ime.english

import kotlin.math.ln

/** Word frequency list (lowercase `a`-`z` only), queryable by prefix and length. */
class EnglishLexicon(entries: List<Pair<String, Long>>) {
    private val frequencies: Map<String, Long> =
        entries
            .filter { (word, frequency) -> isWord(word) && frequency > 0 }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, counts) -> counts.max() }

    /** Every word, most frequent first (ties alphabetical). */
    internal val words: List<String> =
        frequencies.keys.sortedWith(compareByDescending<String> { frequencies.getValue(it) }.thenBy { it })

    private val byLength: Map<Int, List<String>> = words.groupBy { it.length }

    private val totalFrequency: Double = frequencies.values.sumOf { it.toDouble() }

    val size: Int get() = frequencies.size

    fun frequency(word: String): Long = frequencies[word] ?: 0L

    fun withPrefix(prefix: String, limit: Int): List<String> =
        words.asSequence().filter { it.startsWith(prefix) }.take(limit).toList()

    fun wordsOfLength(len: Int): List<String> = byLength[len].orEmpty()

    /** Natural log of the unigram probability of a word seen [count] times. */
    internal fun logProbability(count: Double): Double = ln(count / totalFrequency)

    internal fun logProbability(word: String): Double = logProbability(frequency(word).toDouble())

    companion object {
        /** Parses `word<TAB>frequency` lines, skipping any that are malformed. */
        fun parse(lines: Sequence<String>): EnglishLexicon =
            EnglishLexicon(
                lines
                    .mapNotNull { line ->
                        val fields = line.split('\t')
                        val frequency = fields.getOrNull(1)?.trim()?.toLongOrNull()
                        if (fields.size == 2 && frequency != null) fields[0] to frequency else null
                    }.toList(),
            )

        private fun isWord(word: String) = word.isNotEmpty() && word.all { it in 'a'..'z' }
    }
}
