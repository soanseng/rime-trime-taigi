package com.osfans.trime.ime.english

import com.osfans.trime.ime.english.EnglishTestSupport.noisyTrace
import com.osfans.trime.ime.english.EnglishTestSupport.zhuyinKeys
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.random.Random

class ZhuyinGlideTest :
    BehaviorSpec({
        val lexicon = EnglishTestSupport.zhuyinLexicon()
        val decoder = GlideDecoder(lexicon)

        // A spread over the frequency-ranked toneless 大千 key strings of 4-10 keys (every 40th of the top 4000).
        val known = lexicon.words.filter { it.length in 4..10 }.take(4000).filterIndexed { i, _ -> i % 40 == 0 }

        given("a 注音 key-sequence list") {
            `when`("it is parsed with the 注音 key alphabet") {
                then("digit and punctuation keys are kept, which a letters-only list would reject") {
                    val lines = sequenceOf("su\t5", "5j;\t3", "x,.\t2", "m0\t1", "a-b\t1", "UPPER\t1")
                    EnglishLexicon.parse(lines, EnglishLexicon.ZHUYIN_KEYS).words.toSet() shouldBe setOf("su", "5j;", "x,.", "m0", "a-b")
                    EnglishLexicon.parse(lines).words shouldBe listOf("su")
                }
            }
        }

        given("noisy swipe traces over 大千 key strings") {
            `when`("decoding against the shipped 注音 lexicon") {
                then("the key string is found in the top five most of the time and decoding is fast") {
                    repeat(3) { decoder.decode(noisyTrace("sucl", Random(it), layout = zhuyinKeys), zhuyinKeys) }
                    var top1 = 0
                    var top5 = 0
                    var total = 0
                    var slowest = 0.0
                    val misses = mutableListOf<String>()
                    for ((i, keys) in known.withIndex()) {
                        for (take in 0 until 3) {
                            val start = System.nanoTime()
                            val trace = noisyTrace(keys, Random(1000 * i + take), layout = zhuyinKeys)
                            val result = decoder.decode(trace, zhuyinKeys, 5).map { it.word }
                            slowest = maxOf(slowest, (System.nanoTime() - start) / 1e6)
                            total++
                            if (result.firstOrNull() == keys) top1++
                            if (keys in result) top5++ else misses += "$keys->$result"
                        }
                    }
                    println(
                        "zhuyin glide: top1=%.1f%% (%d/%d) top5=%.1f%% max %.1f ms; misses=%s"
                            .format(100.0 * top1 / total, top1, total, 100.0 * top5 / total, slowest, misses.take(20)),
                    )
                    (top1.toDouble() / total) shouldBeGreaterThanOrEqualTo 0.8
                    (top5.toDouble() / total) shouldBeGreaterThanOrEqualTo 0.95
                    slowest shouldBeLessThan 500.0
                }
            }
        }

        given("a clean swipe") {
            `when`("the trace follows the key centres of keys on the digit and punctuation rows") {
                then("the key string comes first") {
                    // A string over the digit row and the `/` key, e.g. ㄓㄨㄥ… = `5j/…`.
                    val digitsAndSlash = lexicon.words.first { w -> w.length >= 5 && w.any(Char::isDigit) && '/' in w }
                    decoder.decode(noisyTrace(digitsAndSlash, Random(1), noise = 0f, wobble = 0f, layout = zhuyinKeys), zhuyinKeys, 5)
                        .map { it.word } shouldContain digitsAndSlash
                    // A string over the `,` and `.` keys, which are punctuation keys on the bottom row.
                    val punctuated = lexicon.words.first { it.length >= 4 && ',' in it && '.' in it }
                    decoder.decode(noisyTrace(punctuated, Random(2), noise = 0f, wobble = 0f, layout = zhuyinKeys), zhuyinKeys, 5)
                        .first().word shouldBe punctuated
                }
            }
        }

        given("a letters-only keyboard") {
            `when`("decoding 注音 key strings that need digit keys") {
                then("nothing is returned for keys the keyboard lacks") {
                    val letters = zhuyinKeys.filter { it.char in 'a'..'z' }
                    val digitWord = lexicon.words.first { w -> w.any { it.isDigit() } }
                    decoder.decode(noisyTrace(digitWord, Random(3), layout = zhuyinKeys), letters, 5).map { it.word }
                        .contains(digitWord) shouldBe false
                }
            }
        }
    })
