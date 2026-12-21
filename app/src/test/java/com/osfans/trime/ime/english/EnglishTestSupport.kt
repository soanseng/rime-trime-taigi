package com.osfans.trime.ime.english

import java.io.File
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

internal object EnglishTestSupport {
    const val KEY_WIDTH = 100f
    const val KEY_HEIGHT = 150f

    private val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val rowOffsets = listOf(0f, 0.5f, 1.5f)

    /** QWERTY letter keys, 100x150 px, rows of 10/9/7 keys with the usual stagger. */
    val keys: List<KeyBox> =
        rows.flatMapIndexed { row, letters ->
            letters.mapIndexed { column, char ->
                KeyBox(
                    char,
                    (rowOffsets[row] + column + 0.5f) * KEY_WIDTH,
                    (row + 0.5f) * KEY_HEIGHT,
                    KEY_WIDTH,
                    KEY_HEIGHT,
                )
            }
        }

    private val zhuyinRows = listOf("1234567890", "qwertyuiop", "asdfghjkl;", "zxcvbnm,./-")

    /** The 大千 注音 keyboard: four aligned rows of digit, letter and punctuation keys, `-` ending the bottom row. */
    val zhuyinKeys: List<KeyBox> =
        zhuyinRows.flatMapIndexed { row, chars ->
            chars.mapIndexed { column, char ->
                KeyBox(char, (column + 0.5f) * KEY_WIDTH, (row + 0.5f) * KEY_HEIGHT, KEY_WIDTH, KEY_HEIGHT)
            }
        }

    fun key(char: Char): KeyBox = keys.first { it.char == char }

    fun center(char: Char): Pt = key(char).let { Pt(it.cx, it.cy) }

    fun taps(word: String): List<Pt> = word.map(::center)

    /** Lexicon parsed from the shipped word list; fails loudly when the asset cannot be found. */
    fun shippedLexicon(): EnglishLexicon {
        val file = File("src/main/assets/english/en_freq.tsv").takeIf { it.isFile }
            ?: File("app/src/main/assets/english/en_freq.tsv").takeIf { it.isFile }
            ?: error("en_freq.tsv not found relative to ${File("").absolutePath}")
        return file.useLines { EnglishLexicon.parse(it) }
    }

    /** Lexicon parsed from a shipped swipe lexicon, e.g. `taigi` or `liur`. */
    fun glideLexicon(schema: String, isKeyChar: (Char) -> Boolean = EnglishLexicon.LETTERS): EnglishLexicon {
        val file = File("src/main/assets/$schema/glide_lexicon.tsv").takeIf { it.isFile }
            ?: File("app/src/main/assets/$schema/glide_lexicon.tsv").takeIf { it.isFile }
            ?: error("$schema/glide_lexicon.tsv not found relative to ${File("").absolutePath}")
        return file.useLines { EnglishLexicon.parse(it, isKeyChar) }
    }

    fun taigiLexicon() = glideLexicon("taigi")

    fun zhuyinLexicon() = glideLexicon("zhuyin", EnglishLexicon.ZHUYIN_KEYS)

    /**
     * A hand-drawn swipe over [word]: the polyline through its key centres, sampled every [step] px,
     * with uniform noise of up to ±[noise] key widths and a slow perpendicular wobble of [wobble] key widths.
     * [layout] is the keyboard the key characters of [word] are looked up on.
     */
    fun noisyTrace(
        word: String,
        random: Random,
        noise: Float = 0.3f,
        wobble: Float = 0.15f,
        step: Float = 12f,
        layout: List<KeyBox> = keys,
    ): List<Pt> {
        val corners = word.fold(mutableListOf<Char>()) { acc, c -> acc.also { if (it.lastOrNull() != c) it += c } }
            .map { c -> layout.first { it.char == c }.let { Pt(it.cx, it.cy) } }
        val phase = random.nextDouble(0.0, Math.PI * 2)
        val wobbleAmplitude = KEY_WIDTH * wobble.toDouble()
        val points = ArrayList<Pt>()
        var travelled = 0.0
        for (i in 0 until corners.size - 1) {
            val a = corners[i]
            val b = corners[i + 1]
            val length = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
            val steps = maxOf(1, (length / step).toInt())
            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                val wobble = wobbleAmplitude * sin((travelled + t * length) / 90.0 + phase)
                val nx = (-(b.y - a.y) / length * wobble).toFloat()
                val ny = ((b.x - a.x) / length * wobble).toFloat()
                points += jitter(Pt(a.x + (b.x - a.x) * t + nx, a.y + (b.y - a.y) * t + ny), random, noise)
            }
            travelled += length
        }
        points += jitter(corners.last(), random, noise)
        return points
    }

    private fun jitter(point: Pt, random: Random, noise: Float) =
        Pt(
            point.x + (random.nextFloat() * 2 - 1) * noise * KEY_WIDTH,
            point.y + (random.nextFloat() * 2 - 1) * noise * KEY_WIDTH,
        )

    /** Moves each tap of [word] by a deterministic offset of up to [spread] key widths/heights. */
    fun offsetTaps(word: String, random: Random, spread: Float): List<Pt> =
        word.map { c ->
            val p = center(c)
            Pt(
                p.x + (random.nextFloat() * 2 - 1) * spread * KEY_WIDTH,
                p.y + (random.nextFloat() * 2 - 1) * spread * KEY_HEIGHT,
            )
        }
}
