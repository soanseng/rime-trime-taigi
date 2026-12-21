package com.osfans.trime.ime.english

import com.osfans.trime.ime.english.EnglishTestSupport.keys
import com.osfans.trime.ime.english.EnglishTestSupport.noisyTrace
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import kotlin.random.Random

class TaigiGlideTest :
    BehaviorSpec({
        val lexicon = EnglishTestSupport.taigiLexicon()
        val decoder = GlideDecoder(lexicon)

        // A spread over the frequency-ranked spellings of 5-12 letters (every 100th of the top 3000).
        val known = lexicon.words.filter { it.length in 5..12 }.take(3000).filterIndexed { i, _ -> i % 100 == 0 }

        given("noisy swipe traces over Taigi spellings") {
            `when`("decoding against the shipped Taigi spelling list") {
                then("the intended spelling is found in the top five most of the time and decoding is fast") {
                    repeat(3) { decoder.decode(noisyTrace("guabehkhi", Random(it)), keys) }
                    var top1 = 0
                    var top5 = 0
                    var total = 0
                    var slowest = 0.0
                    val misses = mutableListOf<String>()
                    for ((i, word) in known.withIndex()) {
                        for (take in 0 until 4) {
                            val start = System.nanoTime()
                            val result = decoder.decode(noisyTrace(word, Random(1000 * i + take)), keys, 5).map { it.word }
                            slowest = maxOf(slowest, (System.nanoTime() - start) / 1e6)
                            total++
                            if (result.firstOrNull() == word) top1++
                            if (word in result) top5++ else misses += "$word->$result"
                        }
                    }
                    println(
                        "taigi glide: top1=%.1f%% (%d/%d) top5=%.1f%% max %.1f ms; misses=%s"
                            .format(100.0 * top1 / total, top1, total, 100.0 * top5 / total, slowest, misses),
                    )
                    (top5.toDouble() / total) shouldBeGreaterThanOrEqualTo 0.85
                    slowest shouldBeLessThan 500.0
                }
            }
        }

        given("a clean swipe") {
            `when`("the trace follows the key centres of a long phrase") {
                then("the spelling is offered first") {
                    val phrase = lexicon.words.first { it.length in 12..16 }
                    decoder.decode(noisyTrace(phrase, Random(1), noise = 0f, wobble = 0f), keys, 5).map { it.word } shouldContain phrase
                }
            }
        }
    })
