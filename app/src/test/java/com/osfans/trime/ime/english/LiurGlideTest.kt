package com.osfans.trime.ime.english

import com.osfans.trime.ime.english.EnglishTestSupport.keys
import com.osfans.trime.ime.english.EnglishTestSupport.noisyTrace
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import kotlin.random.Random

class LiurGlideTest :
    BehaviorSpec({
        val lexicon = EnglishTestSupport.glideLexicon("liur")
        val decoder = GlideDecoder(lexicon)
        // Every 250th code of the sorted 3-4 letter table.
        val codes = lexicon.words.sorted().filterIndexed { i, _ -> i % 250 == 0 }

        given("noisy swipe traces over 嘸蝦米 codes") {
            `when`("decoding against the shipped code table") {
                then("the code is among the top five most of the time and decoding is fast") {
                    var top1 = 0
                    var top5 = 0
                    var total = 0
                    var slowest = 0.0
                    for ((i, code) in codes.withIndex()) {
                        for (take in 0 until 3) {
                            val start = System.nanoTime()
                            val result = decoder.decode(noisyTrace(code, Random(1000 * i + take)), keys, 5).map { it.word }
                            slowest = maxOf(slowest, (System.nanoTime() - start) / 1e6)
                            total++
                            if (result.firstOrNull() == code) top1++
                            if (code in result) top5++
                        }
                    }
                    println("liur glide: top1=%.1f%% top5=%.1f%% over %d traces, max %.1f ms".format(100.0 * top1 / total, 100.0 * top5 / total, total, slowest))
                    (top5.toDouble() / total) shouldBeGreaterThanOrEqualTo 0.5
                    slowest shouldBeLessThan 500.0
                }
            }
        }
    })
