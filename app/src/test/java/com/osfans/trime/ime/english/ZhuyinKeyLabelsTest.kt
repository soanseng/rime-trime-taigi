package com.osfans.trime.ime.english

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

class ZhuyinKeyLabelsTest :
    BehaviorSpec({
        given("the 大千 key table") {
            `when`("echoing the keys of 你好 (ㄋㄧ ㄏㄠ) swiped as s u c l") {
                then("the symbols the user knows are shown") {
                    "sucl".map(ZhuyinKeyLabels::labelOf).joinToString("") shouldBe "ㄋㄧㄏㄠ"
                }
            }
            `when`("every key the 注音 swipe lexicon may contain is looked up") {
                then("none is left as a raw key code") {
                    ('0'..'9').plus('a'..'z').plus(",./;-".toList())
                        .map(ZhuyinKeyLabels::labelOf)
                        .none { it.code < 0x80 } shouldBe true
                }
            }
        }
    })
