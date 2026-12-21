package com.osfans.trime.ime.english

/** A touch point in keyboard pixel coordinates. */
data class Pt(val x: Float, val y: Float)

/** Geometry of one key: its character (a letter, digit or `,.;/-`), centre and size in keyboard pixels. */
data class KeyBox(val char: Char, val cx: Float, val cy: Float, val w: Float, val h: Float)

/** A decoded word; a higher [score] is better and scores are only comparable within one result list. */
data class Suggestion(val word: String, val score: Double)

internal const val ALPHABET_SIZE = 26

/** View of a keyboard by key character, plus a letter-indexed (`a` = 0) table for [TapCorrector]. */
internal class KeyLayout(keys: List<KeyBox>) {
    val byChar: Map<Char, KeyBox> = keys.associateBy { it.char }
    val byLetter: Array<KeyBox?> = arrayOfNulls<KeyBox>(ALPHABET_SIZE).also { table ->
        for (key in keys) if (key.char in 'a'..'z') table[key.char - 'a'] = key
    }
    val keyWidth: Float = keys.map { it.w }.average().toFloat()
    val keyHeight: Float = keys.map { it.h }.average().toFloat()
    val isEmpty: Boolean get() = byChar.isEmpty()

    /** Squared distance from [x], [y] to the centre of [key], in units of that key's own width and height. */
    fun keyDistanceSq(key: KeyBox, x: Float, y: Float): Double {
        val dx = (x - key.cx) / key.w.toDouble()
        val dy = (y - key.cy) / key.h.toDouble()
        return dx * dx + dy * dy
    }

    /** The key character in [alphabet] whose centre is closest to [x], [y] (relative to key size). */
    fun nearestChar(x: Float, y: Float, alphabet: CharArray): Char {
        var best = alphabet.first()
        var bestDistance = Double.MAX_VALUE
        for (char in alphabet) {
            val key = byChar[char] ?: continue
            val distance = keyDistanceSq(key, x, y)
            if (distance < bestDistance) {
                bestDistance = distance
                best = char
            }
        }
        return best
    }

    fun nearestLetter(x: Float, y: Float): Char {
        var best = 'a'
        var bestDistance = Double.MAX_VALUE
        for (letter in 0 until ALPHABET_SIZE) {
            val key = byLetter[letter] ?: continue
            val distance = keyDistanceSq(key, x, y)
            if (distance < bestDistance) {
                bestDistance = distance
                best = 'a' + letter
            }
        }
        return best
    }
}
