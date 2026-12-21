package com.osfans.trime.ime.english

/** Keeps a swipe echo readable: when it no longer fits, the oldest keys are dropped and an ellipsis leads. */
object GlideLabel {
    private const val ELLIPSIS = "…"

    /** The longest tail of [label], prefixed with an ellipsis if cut, for which [fits] holds (at least one key). */
    fun fitTail(label: String, fits: (String) -> Boolean): String {
        if (label.isEmpty() || fits(label)) return label
        var start = 1
        while (start < label.length - 1 && !fits(ELLIPSIS + label.substring(start))) start++
        return ELLIPSIS + label.substring(start)
    }
}
