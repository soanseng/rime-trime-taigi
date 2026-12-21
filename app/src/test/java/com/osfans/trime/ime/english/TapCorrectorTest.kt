package com.osfans.trime.ime.english

import com.osfans.trime.ime.english.EnglishTestSupport.center
import com.osfans.trime.ime.english.EnglishTestSupport.keys
import com.osfans.trime.ime.english.EnglishTestSupport.taps
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.random.Random

class TapCorrectorTest :
    BehaviorSpec({
        val small =
            EnglishLexicon(
                listOf(
                    "the" to 23_135_851_162L,
                    "of" to 13_151_942_776L,
                    "that" to 3_000_000_000L,
                    "then" to 1_100_000_000L,
                    "but" to 999_899_654L,
                    "bit" to 82_113_875L,
                    "form" to 400_000_000L,
                    "from" to 2_300_000_000L,
                    "hello" to 80_000_000L,
                    "help" to 400_000_000L,
                    "hell" to 60_000_000L,
                    "hold" to 90_000_000L,
                    "gold" to 70_000_000L,
                ),
            )
        val corrector = TapCorrector(small)

        fun words(points: List<Pt>, max: Int = 5) = corrector.suggest(points, keys, max).map { it.word }

        given("taps exactly on the keys of a known word") {
            `when`("the word is typed") {
                then("it is the top suggestion, even over more frequent neighbours") {
                    words(taps("the")).first() shouldBe "the"
                    words(taps("bit")).first() shouldBe "bit"
                    words(taps("form")).first() shouldBe "form"
                    words(taps("hell")).first() shouldBe "hell"
                    words(taps("hello")).first() shouldBe "hello"
                }
            }
        }

        given("two adjacent letters typed in the wrong order") {
            `when`("typing hte or teh") {
                then("the beats the literal spelling") {
                    val hte = words(taps("hte"))
                    hte.first() shouldBe "the"
                    hte shouldContain "hte"
                    hte.indexOf("the") shouldBeLessThan hte.indexOf("hte")
                    words(taps("teh")).first() shouldBe "the"
                    words(taps("rfom")).first() shouldBe "from"
                }
            }
        }

        given("taps that land off-centre") {
            `when`("each tap is up to 30% of a key away") {
                then("the intended word is still first") {
                    val random = Random(7)
                    for (word in listOf("the", "that", "help", "hello", "from")) {
                        repeat(20) {
                            val suggestions = words(EnglishTestSupport.offsetTaps(word, random, 0.3f))
                            suggestions.first() shouldBe word
                        }
                    }
                }
            }
            `when`("a tap lands between two keys") {
                then("the more frequent word wins") {
                    val l = center('l')
                    val p = center('p')
                    val points = taps("hel") + Pt((l.x + p.x) / 2, (l.y + p.y) / 2)
                    words(points).take(2) shouldBe listOf("help", "hell")
                }
            }
        }

        given("a partial word") {
            `when`("the typed letters are a prefix") {
                then("completions are offered, ranked below an exact word") {
                    val suggestions = words(taps("hel"))
                    suggestions shouldContain "help"
                    suggestions shouldContain "hello"
                    words(taps("th")) shouldContain "the"
                }
            }
        }

        given("a slip of one tap") {
            `when`("a letter is missing or doubled") {
                then("the intended word is suggested") {
                    words(taps("hllo")) shouldContain "hello"
                    words(taps("thhe")) shouldContain "the"
                }
            }
        }

        given("a spelling that no word matches") {
            `when`("xqzv is typed") {
                then("it is still offered") {
                    words(taps("xqzv"), max = 3) shouldContain "xqzv"
                    words(taps("xqzv"), max = 1) shouldBe listOf("xqzv")
                }
            }
            `when`("a nearby word is far less likely than the typed spelling") {
                then("the literal spelling comes first") {
                    words(taps("hold")).first() shouldBe "hold"
                    words(taps("bolt")).first() shouldBe "bolt"
                }
            }
        }

        given("degenerate input") {
            `when`("there are no taps or no keys") {
                then("nothing is suggested") {
                    corrector.suggest(emptyList(), keys).shouldBeEmpty()
                    corrector.suggest(taps("the"), emptyList()).shouldBeEmpty()
                    corrector.suggest(taps("the"), keys, max = 0).shouldBeEmpty()
                }
            }
        }

        given("the shipped word list") {
            val shipped = TapCorrector(EnglishTestSupport.shippedLexicon())

            `when`("a frequent word is typed exactly on its keys") {
                then("it is the top suggestion") {
                    val lexicon = EnglishTestSupport.shippedLexicon()
                    val frequent = lexicon.words.filter { it.length >= 3 }.take(300)
                    val misses = frequent.filter { shipped.suggest(taps(it), keys, 1).first().word != it }
                    println("tap exact-centre top-1 misses over ${frequent.size} frequent words: $misses")
                    misses.size shouldBeLessThan 1
                }
            }
        }
    })
