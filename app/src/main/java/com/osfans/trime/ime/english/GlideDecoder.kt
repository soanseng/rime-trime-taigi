package com.osfans.trime.ime.english

import kotlin.math.sqrt

/**
 * SHARK2-style gesture typing: the finger trace and each candidate word's ideal path (a polyline through
 * its key centres) are resampled to [SAMPLES] points and compared point by point at their absolute
 * positions. Candidates are first pruned to words that start and end near the trace's ends.
 */
class GlideDecoder(lexicon: EnglishLexicon) {
    /** The distinct key characters of the lexicon, sorted; a character's position here is its index below. */
    private val alphabet: CharArray = lexicon.words.flatMapTo(sortedSetOf<Char>()) { it.asIterable() }.toCharArray()
    private val indexOf: Map<Char, Int> = alphabet.withIndex().associate { (i, c) -> c to i }

    private class Entry(val word: String, val logPrior: Double, val keys: IntArray)

    /** Entries bucketed by first and last key, most frequent first. */
    private val byEnds: Array<ArrayList<Entry>> =
        Array(alphabet.size * alphabet.size) { ArrayList<Entry>() }.also { buckets ->
            for (word in lexicon.words) {
                // Consecutive repeats are collapsed, since a repeated key adds no movement.
                val keys = buildList {
                    for (c in word) {
                        val index = indexOf.getValue(c)
                        if (isEmpty() || last() != index) add(index)
                    }
                }.toIntArray()
                buckets[indexOf.getValue(word.first()) * alphabet.size + indexOf.getValue(word.last())] +=
                    Entry(word, lexicon.logProbability(word), keys)
            }
        }

    private val maxLetters: Int = byEnds.maxOfOrNull { bucket -> bucket.maxOfOrNull { it.keys.size } ?: 0 } ?: 0

    /** [path] is the finger trace in time order, in keyboard pixels. Returns the best words, best first. */
    fun decode(path: List<Pt>, keys: List<KeyBox>, max: Int = 5): List<Suggestion> {
        val layout = KeyLayout(keys)
        if (path.isEmpty() || max <= 0 || layout.isEmpty || alphabet.isEmpty()) return emptyList()

        val unitX = 1.0 / layout.keyWidth
        val unitY = 1.0 / layout.keyHeight
        val trace = DoubleArray(path.size * 2)
        path.forEachIndexed { i, p ->
            trace[2 * i] = p.x * unitX
            trace[2 * i + 1] = p.y * unitY
        }
        val centres = DoubleArray(alphabet.size * 2) { Double.NaN }
        for ((index, char) in alphabet.withIndex()) {
            val key = layout.byChar[char] ?: continue
            centres[2 * index] = key.cx * unitX
            centres[2 * index + 1] = key.cy * unitY
        }

        val scratch = Scratch(maxOf(path.size, maxLetters))
        val resampledTrace = DoubleArray(SAMPLES * 2)
        scratch.resample(trace, path.size, resampledTrace)
        val isTap = scratch.lastLength < TAP_LENGTH
        val startLetters = nearbyKeys(path.first(), layout)
        val endLetters = nearbyKeys(path.last(), layout)

        val results = ArrayList<Suggestion>()
        val ideal = DoubleArray(SAMPLES * 2)
        for (start in startLetters) {
            for (end in endLetters) {
                for (entry in byEnds[start * alphabet.size + end]) {
                    if (entry.word.length < MIN_WORD_LENGTH && !isTap) continue
                    if (!scratch.loadWord(entry.keys, centres)) continue
                    scratch.resample(scratch.xy, entry.keys.size, ideal)
                    val score = PRIOR_WEIGHT * entry.logPrior - meanDistance(resampledTrace, ideal)
                    results += Suggestion(entry.word, score)
                }
            }
        }
        return results.sortedWith(compareByDescending<Suggestion> { it.score }.thenBy { it.word }).take(max)
    }

    /** Indices of the lexicon keys near [point]: the nearest one and any within [PRUNE_RADIUS] key widths. */
    private fun nearbyKeys(point: Pt, layout: KeyLayout): List<Int> {
        val nearest = indexOf[layout.nearestChar(point.x, point.y, alphabet)]
        return alphabet.indices.filter { index ->
            val key = layout.byChar[alphabet[index]] ?: return@filter false
            index == nearest || layout.keyDistanceSq(key, point.x, point.y) <= PRUNE_RADIUS * PRUNE_RADIUS
        }
    }

    /** Mean point distance in key widths, with the two end points counted [END_POINT_WEIGHT] times extra. */
    private fun meanDistance(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (i in 0 until SAMPLES) {
            val dx = a[2 * i] - b[2 * i]
            val dy = a[2 * i + 1] - b[2 * i + 1]
            val distance = sqrt(dx * dx + dy * dy)
            sum += if (i == 0 || i == SAMPLES - 1) distance * (1 + END_POINT_WEIGHT) else distance
        }
        return sum / (SAMPLES + 2 * END_POINT_WEIGHT)
    }

    /** Reusable buffers for polyline resampling; coordinates are interleaved x,y in key units. */
    private class Scratch(capacity: Int) {
        val xy = DoubleArray(capacity * 2)
        private val cumulative = DoubleArray(capacity)

        /** Total length of the polyline most recently passed to [resample]. */
        var lastLength = 0.0
            private set

        fun loadWord(keys: IntArray, centres: DoubleArray): Boolean {
            for ((i, key) in keys.withIndex()) {
                val x = centres[2 * key]
                if (x.isNaN()) return false
                xy[2 * i] = x
                xy[2 * i + 1] = centres[2 * key + 1]
            }
            return true
        }

        /** Resamples the first [count] points of [points] to [SAMPLES] points equally spaced along its length. */
        fun resample(points: DoubleArray, count: Int, out: DoubleArray) {
            cumulative[0] = 0.0
            for (i in 1 until count) {
                val dx = points[2 * i] - points[2 * i - 2]
                val dy = points[2 * i + 1] - points[2 * i - 1]
                cumulative[i] = cumulative[i - 1] + sqrt(dx * dx + dy * dy)
            }
            lastLength = cumulative[count - 1]
            if (lastLength <= 0.0) {
                for (k in 0 until SAMPLES) {
                    out[2 * k] = points[0]
                    out[2 * k + 1] = points[1]
                }
                return
            }
            var segment = 1
            for (k in 0 until SAMPLES) {
                val target = lastLength * k / (SAMPLES - 1)
                while (segment < count - 1 && cumulative[segment] < target) segment++
                val span = cumulative[segment] - cumulative[segment - 1]
                val t = if (span > 0.0) (target - cumulative[segment - 1]) / span else 0.0
                out[2 * k] = points[2 * segment - 2] + t * (points[2 * segment] - points[2 * segment - 2])
                out[2 * k + 1] = points[2 * segment - 1] + t * (points[2 * segment + 1] - points[2 * segment - 1])
            }
        }
    }

    private companion object {
        const val SAMPLES = 32
        const val MIN_WORD_LENGTH = 3

        /** A trace shorter than this many key widths is a tap, which may spell a one- or two-letter word. */
        const val TAP_LENGTH = 1.0

        /** Words must start and end within this many key widths of the trace ends. */
        const val PRUNE_RADIUS = 1.5

        /** Extra weight of the first and last resampled points, which pin the first and last letters. */
        const val END_POINT_WEIGHT = 8.0

        /** Weight of the log unigram probability against the mean point distance in key widths. */
        const val PRIOR_WEIGHT = 0.03
    }
}
