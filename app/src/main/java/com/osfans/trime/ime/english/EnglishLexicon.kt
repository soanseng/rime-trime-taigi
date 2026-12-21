package com.osfans.trime.ime.english

import kotlin.math.ln

/**
 * Word frequency list, queryable by prefix and length. Words consist of characters accepted by
 * [isKeyChar]: lowercase `a`-`z` by default, or the 注音 key characters ([ZHUYIN_KEYS]) for key sequences.
 */
class EnglishLexicon(entries: List<Pair<String, Long>>, isKeyChar: (Char) -> Boolean = LETTERS) {
    private val frequencies: Map<String, Long> =
        entries
            .filter { (word, frequency) -> word.isNotEmpty() && word.all(isKeyChar) && frequency > 0 }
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
        /** Lowercase `a`-`z`. */
        val LETTERS: (Char) -> Boolean = { it in 'a'..'z' }

        /** Keys of the 大千 注音 keyboard Rime's `bopomofo_tw` receives: `1-0`, `q-p`, `a-l;`, `z-m,./` and `-`. */
        val ZHUYIN_KEYS: (Char) -> Boolean = { it in '0'..'9' || it in 'a'..'z' || it in ",./;-" }

        /** Parses `word<TAB>frequency` lines, skipping any that are malformed. */
        fun parse(lines: Sequence<String>, isKeyChar: (Char) -> Boolean = LETTERS): EnglishLexicon =
            EnglishLexicon(
                lines
                    .mapNotNull { line ->
                        val fields = line.split('\t')
                        val frequency = fields.getOrNull(1)?.trim()?.toLongOrNull()
                        if (fields.size == 2 && frequency != null) fields[0] to frequency else null
                    }.toList(),
                isKeyChar,
            )
    }
}
