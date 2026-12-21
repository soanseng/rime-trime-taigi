package com.osfans.trime.ime.english

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

class GlideAlternativesTest :
    BehaviorSpec({
        given("decoder results") {
            `when`("there are more than three") {
                then("only the best three are kept") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a1", "a2", "a3", "a4", "a5"))
                    alt.items shouldBe listOf("a1", "a2", "a3")
                }
            }
            `when`("there are fewer than three") {
                then("all of them are kept") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("siatai", "siatay"))
                    alt.items shouldBe listOf("siatai", "siatay")
                }
            }
            `when`("duplicates and blanks occur") {
                then("they are removed before the limit applies") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "a", "", "b", "a", "c", "d"))
                    alt.items shouldBe listOf("a", "b", "c")
                }
            }
            `when`("the decoder returns nothing") {
                then("stale alternatives are replaced by none") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b"))
                    alt.set(emptyList())
                    alt.items.shouldBeEmpty()
                }
            }
        }

        given("alternatives on screen") {
            `when`("the typed (first) one is picked") {
                then("nothing is retyped but the list clears") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b", "c"))
                    alt.pick(0) shouldBe null
                    alt.items.shouldBeEmpty()
                }
            }
            `when`("another one is picked") {
                then("its spelling is returned and the list clears") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b", "c"))
                    alt.pick(2) shouldBe "c"
                    alt.items.shouldBeEmpty()
                }
            }
            `when`("the index is out of range") {
                then("nothing happens and the list stays") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b"))
                    alt.pick(5) shouldBe null
                    alt.items shouldBe listOf("a", "b")
                }
            }
            `when`("the next key clears them") {
                then("they are gone") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b"))
                    alt.clear()
                    alt.items.shouldBeEmpty()
                }
            }
        }

        given("Rime candidate updates") {
            `when`("an empty list arrives before Rime shows the typed spelling") {
                then("the alternatives survive") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b"))
                    alt.onRimeCandidates(0)
                    alt.items shouldBe listOf("a", "b")
                }
            }
            `when`("the composition ends after candidates were shown") {
                then("the alternatives are cleared") {
                    val alt = GlideAlternatives()
                    alt.set(listOf("a", "b"))
                    alt.onRimeCandidates(4)
                    alt.onRimeCandidates(4)
                    alt.items shouldBe listOf("a", "b")
                    alt.onRimeCandidates(0)
                    alt.items.shouldBeEmpty()
                }
            }
            `when`("no swipe happened") {
                then("updates never create alternatives") {
                    val alt = GlideAlternatives()
                    alt.onRimeCandidates(3)
                    alt.onRimeCandidates(0)
                    alt.items.shouldBeEmpty()
                }
            }
        }
    })
