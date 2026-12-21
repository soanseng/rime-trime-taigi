/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ime.english

/**
 * The top spellings of the latest swipe, offered next to Rime's own candidates.
 *
 * The first spelling is the one already typed into Rime. The list lives only until the next key,
 * a pick, or the end of the composition it belongs to.
 */
internal class GlideAlternatives {
    var items: List<String> = emptyList()
        private set

    /** Rime has shown candidates for the typed spelling, so an empty list from now on means it ended. */
    private var composing = false

    /** Keeps the best [limit] distinct, non-blank spellings; an empty result clears the state. */
    fun set(results: List<String>, limit: Int = MAX) {
        items = results.filter { it.isNotBlank() }.distinct().take(limit)
        composing = false
    }

    /**
     * Called with the size of every candidate list Rime reports; the swipe's alternatives
     * are dropped once the composition they were typed into is gone.
     */
    fun onRimeCandidates(count: Int) {
        if (items.isEmpty()) return
        if (count > 0) {
            composing = true
        } else if (composing) {
            clear()
        }
    }

    /**
     * Picks the alternative at [index] and clears the list. Returns the spelling to type instead,
     * or null when [index] is out of range or the spelling is the one already typed.
     */
    fun pick(index: Int): String? {
        val spelling = items.getOrNull(index) ?: return null
        val replacement = spelling.takeIf { index != 0 }
        clear()
        return replacement
    }

    fun clear() {
        items = emptyList()
        composing = false
    }

    companion object {
        const val MAX = 3
    }
}
