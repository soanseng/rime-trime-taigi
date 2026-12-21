package com.osfans.trime.ime.english

/** What the 大千 注音 keyboard shows on each key, so a swipe can be echoed in symbols the user reads. */
object ZhuyinKeyLabels {
    // Same table as the `xlit` in bopomofo.schema.yaml; tone keys 6 3 4 7 are ˊ ˇ ˋ ˙.
    private const val KEYS = "1qaz2wsxedcrfv5tgbyhnujm8ik,9ol.0p;/-6347"
    private const val SYMBOLS = "ㄅㄆㄇㄈㄉㄊㄋㄌㄍㄎㄏㄐㄑㄒㄓㄔㄕㄖㄗㄘㄙㄧㄨㄩㄚㄛㄜㄝㄞㄟㄠㄡㄢㄣㄤㄥㄦˊˇˋ˙"

    private val labels: Map<Char, Char> = KEYS.zip(SYMBOLS).toMap()

    fun labelOf(key: Char): Char = labels[key] ?: key
}
