package com.osfans.trime.ime.english

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe

class EnglishLexiconTest :
    BehaviorSpec({
        given("a TSV word list with malformed lines") {
            val lexicon =
                EnglishLexicon.parse(
                    sequenceOf(
                        "the\t100",
                        "then\t40",
                        "there\t30",
                        "thus\t10",
                        "apple\t5",
                        "",
                        "noTab",
                        "Upper\t9",
                        "digit9\t9",
                        "nofreq\t",
                        "badfreq\tmany",
                        "extra\t1\t2",
                        "zero\t0",
                    ),
                )

            `when`("it is parsed") {
                then("only well-formed lowercase entries are kept") {
                    lexicon.size shouldBe 5
                    lexicon.frequency("then") shouldBe 40L
                    lexicon.frequency("Upper") shouldBe 0L
                    lexicon.frequency("zero") shouldBe 0L
                    lexicon.frequency("missing") shouldBe 0L
                }
            }
            `when`("completing a prefix") {
                then("words come most frequent first and the limit applies") {
                    lexicon.withPrefix("the", 10) shouldBe listOf("the", "then", "there")
                    lexicon.withPrefix("th", 2) shouldBe listOf("the", "then")
                    lexicon.withPrefix("q", 5).shouldBeEmpty()
                }
            }
            `when`("asking for words of one length") {
                then("they are listed most frequent first") {
                    lexicon.wordsOfLength(4) shouldBe listOf("then", "thus")
                    lexicon.wordsOfLength(9).shouldBeEmpty()
                }
            }
        }

        given("the shipped word list") {
            val lexicon = EnglishTestSupport.shippedLexicon()

            `when`("it is loaded") {
                then("it holds the 50k vocabulary with prefixes ranked by frequency") {
                    lexicon.size shouldBeGreaterThanOrEqualTo 50_000
                    val completions = lexicon.withPrefix("hel", 20)
                    completions.map(lexicon::frequency).zipWithNext().all { (a, b) -> a >= b } shouldBe true
                    completions shouldContain "hello"
                    lexicon.wordsOfLength(5).map(lexicon::frequency).zipWithNext().all { (a, b) -> a >= b } shouldBe true
                }
            }
        }
    })
