package com.osfans.trime.ime.english

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class GlideLabelTest :
    BehaviorSpec({
        val fiveWide = { s: String -> s.length <= 5 }

        given("a swipe echo that must fit a fixed width") {
            `when`("it already fits") {
                then("it is shown unchanged") { GlideLabel.fitTail("hello", fiveWide) shouldBe "hello" }
            }
            `when`("a long wandering swipe overflows") {
                then("the newest keys stay, led by an ellipsis, within the width") {
                    val shown = GlideLabel.fitTail("qwertyuiopasdfgh", fiveWide)
                    shown shouldBe "…dfgh"
                }
            }
            `when`("not even two keys fit") {
                then("the newest key is still shown rather than nothing") {
                    GlideLabel.fitTail("abc", { false }) shouldBe "…c"
                }
            }
            `when`("nothing was swiped over yet") {
                then("the label stays empty") { GlideLabel.fitTail("", fiveWide) shouldBe "" }
            }
        }
    })
