package com.osfans.trime.ime.english

/**
 * Noisy-channel autocorrect for tapped letters: ranks words by
 * `log P(word) + Σ log N(tap | intended key)`, with extra hypotheses for a swapped pair of taps,
 * one extra or one missing tap, and completion of a typed prefix.
 */
class TapCorrector(private val lexicon: EnglishLexicon) {
    /**
     * [points] holds one touch per typed letter in order; [keys] is the current letter geometry.
     * The nearest-key spelling of [points] is always among the results.
     */
    fun suggest(points: List<Pt>, keys: List<KeyBox>, max: Int = 5): List<Suggestion> {
        val layout = KeyLayout(keys)
        if (points.isEmpty() || max <= 0 || layout.isEmpty) return emptyList()

        val taps = points.size
        val loglik = Array(taps) { index -> tapLikelihoods(points[index], layout) }
        val scores = HashMap<String, Double>()
        fun offer(word: String, likelihood: Double, penalty: Double) {
            if (likelihood < MIN_LIKELIHOOD) return
            val score = lexicon.logProbability(word) + likelihood - penalty
            if (score > (scores[word] ?: Double.NEGATIVE_INFINITY)) scores[word] = score
        }

        val terms = DoubleArray(taps)
        val prefix = DoubleArray(taps + 2)
        val suffix = DoubleArray(taps + 2)
        for (word in lexicon.words) {
            when (word.length) {
                taps -> {
                    var exact = 0.0
                    for (i in 0 until taps) {
                        terms[i] = loglik[i][word[i] - 'a']
                        exact += terms[i]
                    }
                    offer(word, exact, 0.0)
                    for (i in 0 until taps - 1) {
                        if (word[i] == word[i + 1]) continue
                        val swapped =
                            exact - terms[i] - terms[i + 1] +
                                loglik[i][word[i + 1] - 'a'] + loglik[i + 1][word[i] - 'a']
                        offer(word, swapped, TRANSPOSITION_PENALTY)
                    }
                }
                taps - 1 -> offer(word, bestSkippedTap(word, loglik, prefix, suffix), EDIT_PENALTY)
                taps + 1 -> {
                    offer(word, bestMissingLetter(word, loglik, prefix, suffix), EDIT_PENALTY)
                    offerCompletion(word, loglik, ::offer)
                }
                else -> if (word.length > taps) offerCompletion(word, loglik, ::offer)
            }
        }

        val literal = String(CharArray(taps) { layout.nearestLetter(points[it].x, points[it].y) })
        val isKnownWord = lexicon.frequency(literal) != 0L
        if (!isKnownWord) {
            val likelihood = (0 until taps).sumOf { loglik[it][literal[it] - 'a'] }
            scores[literal] = lexicon.logProbability(UNKNOWN_WORD_COUNT) + likelihood
        }

        val top =
            scores.entries
                .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
                .take(max)
                .map { Suggestion(it.key, it.value) }
        return if (isKnownWord || top.any { it.word == literal }) {
            top
        } else {
            top.dropLast(1) + Suggestion(literal, scores.getValue(literal))
        }
    }

    private inline fun offerCompletion(
        word: String,
        loglik: Array<DoubleArray>,
        offer: (String, Double, Double) -> Unit,
    ) {
        var likelihood = 0.0
        for (i in loglik.indices) {
            likelihood += loglik[i][word[i] - 'a']
            if (likelihood < MIN_LIKELIHOOD) return
        }
        offer(word, likelihood, COMPLETION_PENALTY + COMPLETION_PENALTY_PER_LETTER * (word.length - loglik.size))
    }

    /** Best likelihood when one tap is an accident: [word] has one letter fewer than there are taps. */
    private fun bestSkippedTap(
        word: String,
        loglik: Array<DoubleArray>,
        prefix: DoubleArray,
        suffix: DoubleArray,
    ): Double {
        val taps = loglik.size
        prefix[0] = 0.0
        for (k in 0 until taps - 1) prefix[k + 1] = prefix[k] + loglik[k][word[k] - 'a']
        suffix[taps - 1] = 0.0
        for (k in taps - 1 downTo 1) suffix[k - 1] = suffix[k] + loglik[k][word[k - 1] - 'a']
        return (0 until taps).maxOf { prefix[it] + suffix[it] }
    }

    /** Best likelihood when one letter was never tapped: [word] has one letter more than there are taps. */
    private fun bestMissingLetter(
        word: String,
        loglik: Array<DoubleArray>,
        prefix: DoubleArray,
        suffix: DoubleArray,
    ): Double {
        val taps = loglik.size
        prefix[0] = 0.0
        for (k in 0 until taps) prefix[k + 1] = prefix[k] + loglik[k][word[k] - 'a']
        suffix[taps] = 0.0
        for (k in taps - 1 downTo 0) suffix[k] = suffix[k + 1] + loglik[k][word[k + 1] - 'a']
        return (0 until taps).maxOf { prefix[it] + suffix[it] }
    }

    private fun tapLikelihoods(point: Pt, layout: KeyLayout) =
        DoubleArray(ALPHABET_SIZE) { letter ->
            val key = layout.byLetter[letter] ?: return@DoubleArray MISSING_KEY_LIKELIHOOD
            -0.5 * layout.keyDistanceSq(key, point.x, point.y) / (SIGMA * SIGMA)
        }

    private companion object {
        /** Touch spread as a fraction of the key size. */
        const val SIGMA = 0.35
        const val MIN_LIKELIHOOD = -30.0
        const val MISSING_KEY_LIKELIHOOD = -1e4
        const val TRANSPOSITION_PENALTY = 4.0
        const val EDIT_PENALTY = 6.0
        const val COMPLETION_PENALTY = 2.0
        const val COMPLETION_PENALTY_PER_LETTER = 0.5

        /** Pseudo-count of a word the lexicon does not list, about that of its rarest entries. */
        const val UNKNOWN_WORD_COUNT = 1e5
    }
}
