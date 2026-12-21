package com.osfans.trime.ime.english

import com.osfans.trime.ime.english.EnglishTestSupport.center
import com.osfans.trime.ime.english.EnglishTestSupport.keys
import com.osfans.trime.ime.english.EnglishTestSupport.noisyTrace
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.random.Random

class GlideDecoderTest :
    BehaviorSpec({
        val lexicon = EnglishTestSupport.shippedLexicon()
        val decoder = GlideDecoder(lexicon)

        val commonWords =
            listOf(
                "and", "for", "you", "was", "have", "with", "from", "about", "would", "there",
                "people", "think", "world", "hello", "water", "little", "because", "between", "through",
                "computer", "keyboard", "language", "english", "morning", "student", "family", "country",
                "number", "children", "something",
            )
        val tracesPerWord = 4

        given("noisy swipe traces over common words") {
            `when`("decoding against the shipped word list") {
                then("the intended word is top-ranked at least 80% and in the top five at least 95% of the time") {
                    repeat(3) { decoder.decode(noisyTrace("because", Random(it)), keys) }

                    var top1 = 0
                    var top5 = 0
                    var total = 0
                    var slowestMs = 0.0
                    var totalMs = 0.0
                    val misses = mutableListOf<String>()
                    for ((wordIndex, word) in commonWords.withIndex()) {
                        for (take in 0 until tracesPerWord) {
                            val trace = noisyTrace(word, Random(1000 * wordIndex + take))
                            val start = System.nanoTime()
                            val result = decoder.decode(trace, keys, max = 5).map { it.word }
                            val ms = (System.nanoTime() - start) / 1e6
                            totalMs += ms
                            slowestMs = maxOf(slowestMs, ms)
                            total++
                            if (result.firstOrNull() == word) top1++
                            if (word in result) top5++ else misses += "$word->$result"
                        }
                    }
                    val top1Rate = top1.toDouble() / total
                    val top5Rate = top5.toDouble() / total
                    println(
                        "glide accuracy: top1=%.1f%% (%d/%d) top5=%.1f%% (%d/%d); decode avg %.1f ms, max %.1f ms; top5 misses: %s"
                            .format(top1Rate * 100, top1, total, top5Rate * 100, top5, total, totalMs / total, slowestMs, misses),
                    )
                    top1Rate shouldBeGreaterThanOrEqualTo 0.80
                    top5Rate shouldBeGreaterThanOrEqualTo 0.95
                    slowestMs shouldBeLessThan 500.0
                }
            }
        }

        given("a clean swipe") {
            `when`("the trace follows the key centres exactly") {
                then("the word is top-ranked and results are best first") {
                    val trace = noisyTrace("hello", Random(1), noise = 0f, wobble = 0f)
                    val result = decoder.decode(trace, keys, max = 5)
                    result.first().word shouldBe "hello"
                    result.zipWithNext().all { (a, b) -> a.score >= b.score } shouldBe true
                    decoder.decode(trace, keys, max = 2).size shouldBe 2
                }
            }
        }

        given("words that cannot be swiped") {
            `when`("the trace is long") {
                then("one- and two-letter words are not offered") {
                    val result = decoder.decode(noisyTrace("hello", Random(3)), keys, max = 50).map { it.word }
                    result.filter { it.length < 3 }.shouldBeEmpty()
                }
            }
            `when`("the trace is a tap on a key") {
                then("short words are allowed") {
                    val p = center('a')
                    val tap = listOf(p, Pt(p.x + 3f, p.y + 2f), Pt(p.x + 1f, p.y - 2f))
                    decoder.decode(tap, keys, max = 5).map { it.word } shouldContain "a"
                }
            }
        }

        given("degenerate input") {
            `when`("there is no trace, no keys or no room for results") {
                then("nothing is returned") {
                    decoder.decode(emptyList(), keys).shouldBeEmpty()
                    decoder.decode(noisyTrace("hello", Random(1)), emptyList()).shouldBeEmpty()
                    decoder.decode(noisyTrace("hello", Random(1)), keys, max = 0).shouldBeEmpty()
                }
            }
            `when`("the trace is a single point") {
                then("it does not fail") {
                    decoder.decode(listOf(center('t')), keys).map { it.word } shouldNotContain "hello"
                }
            }
        }
    })
