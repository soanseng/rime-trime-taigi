/*
 * SPDX-FileCopyrightText: 2015 - 2026 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ime.english

import android.text.InputType
import android.view.KeyEvent
import androidx.lifecycle.lifecycleScope
import com.osfans.trime.core.CandidateProto
import com.osfans.trime.core.Candidates
import com.osfans.trime.daemon.RimeSession
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.ime.broadcast.InputBroadcastReceiver
import com.osfans.trime.ime.broadcast.InputBroadcaster
import com.osfans.trime.ime.core.TrimeInputMethodService
import com.osfans.trime.ime.keyboard.Key
import com.osfans.trime.ime.keyboard.KeyBehavior
import com.osfans.trime.ime.keyboard.Keyboard
import com.osfans.trime.ime.keyboard.KeyboardWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kodein.di.DI
import org.kodein.di.DIAware
import org.kodein.di.instance
import timber.log.Timber

/**
 * English typing assistance for ASCII mode: tap autocorrect by touch position, and swipe typing.
 *
 * Letters typed while Rime is in ASCII mode are collected here instead of being sent to Rime;
 * the word is shown as composing text, suggestions are shown in the candidate bar, and the word
 * is committed (with autocorrection) by space, punctuation, or a suggestion pick.
 */
class EnglishInputController(override val di: DI) :
    DIAware,
    InputBroadcastReceiver {
    private val service: TrimeInputMethodService by instance()
    private val rime: RimeSession by instance()
    private val broadcaster: InputBroadcaster by instance()

    private val assistEnabled by AppPrefs.defaultInstance().keyboard.englishAssist
    private val rimeGlideEnabled by AppPrefs.defaultInstance().keyboard.rimeGlide

    private class Engine(val lexicon: EnglishLexicon) {
        val tap = TapCorrector(lexicon)
        val glide = GlideDecoder(lexicon)
    }

    @Volatile
    private var engine: Engine? = null

    /** Swipe decoders for Rime schemas, keyed by lexicon asset; loaded on first use. */
    private val schemaDecoders = HashMap<String, GlideDecoder>()
    private val schemaLoading = HashSet<String>()

    private val typed = StringBuilder()
    private val points = ArrayList<Pt>()

    /** Words offered for the current buffer; the first is what space commits. */
    private var suggestions: List<String> = emptyList()

    /** The buffer holds a swiped word rather than typed letters. */
    private var glided = false
    private var pendingPoint: Pt? = null

    private val rimeAlternatives = GlideAlternatives()

    /** Spellings of the latest Rime swipe, shown ahead of Rime's candidates; the first is already typed. */
    val glideAlternatives: List<String> get() = rimeAlternatives.items

    private var cachedKeyboard: Keyboard? = null

    /** Every key of the current keyboard the swipe recognizer knows: letters, digits and `,.;/-`. */
    private var cachedBoxes: List<KeyBox> = emptyList()
    private var cachedLetterBoxes: List<KeyBox> = emptyList()

    init {
        service.lifecycleScope.launch {
            val loaded = withContext(Dispatchers.Default) {
                runCatching {
                    service.assets.open(LEXICON_ASSET).bufferedReader().useLines { EnglishLexicon.parse(it) }
                }.onFailure { Timber.e(it, "Failed to load English lexicon") }.getOrNull()
            }
            loaded?.let { engine = Engine(it) }
        }
    }

    val isComposing: Boolean get() = typed.isNotEmpty()

    fun onTouchPoint(x: Float, y: Float) {
        pendingPoint = Pt(x, y)
    }

    private fun refreshBoxes() {
        val keyboard = KeyboardWindow.currentKeyboard
        if (keyboard !== cachedKeyboard) {
            cachedKeyboard = keyboard
            cachedBoxes = keyboard.keys.mapNotNull { it.toKeyBox() }
            cachedLetterBoxes = cachedBoxes.filter { it.char in 'a'..'z' }
        }
    }

    /** Letter keys of the current keyboard, for English tap correction and ASCII-mode swipes. */
    fun letterKeys(): List<KeyBox> {
        refreshBoxes()
        return cachedLetterBoxes
    }

    /**
     * Keys the swipe recognizer follows right now: all of the keyboard's letters, digits and `,.;/-`
     * while Rime types 注音 (whose keys include them), otherwise just the letters.
     */
    fun glideKeys(): List<KeyBox> {
        refreshBoxes()
        return if (isZhuyinSchema()) cachedBoxes else cachedLetterBoxes
    }

    /** How a swiped key is echoed on the keyboard: its visible symbol (ㄋ for `s` on 注音), the letter elsewhere. */
    fun glideLabelOf(key: Char): Char = if (isZhuyinSchema()) ZhuyinKeyLabels.labelOf(key) else key

    private fun isZhuyinSchema(): Boolean {
        val status = rime.run { statusCached }
        return !status.isAsciiMode && glideAssetOf(status.schemaId) == ZHUYIN_LEXICON_ASSET
    }

    private fun Key.toKeyBox(): KeyBox? {
        val code = getAction(KeyBehavior.CLICK)?.takeIf { it.modifier == 0 && !it.isModifierKey }?.code ?: return null
        val char = keyCharOf(code) ?: return null
        val left = x - extraWidthLeft
        val w = width + extraWidthLeft + extraWidthRight
        return KeyBox(char, left + w / 2f, y + height / 2f, w.toFloat(), height.toFloat())
    }

    private fun keyCharOf(code: Int): Char? = when (code) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 'a' + (code - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (code - KeyEvent.KEYCODE_0)
        KeyEvent.KEYCODE_COMMA -> ','
        KeyEvent.KEYCODE_PERIOD -> '.'
        KeyEvent.KEYCODE_SEMICOLON -> ';'
        KeyEvent.KEYCODE_SLASH -> '/'
        KeyEvent.KEYCODE_MINUS -> '-'
        else -> null
    }

    private fun isActive(): Boolean {
        if (!assistEnabled || engine == null) return false
        val status = rime.run { statusCached }
        if (!status.isAsciiMode || status.isComposing) return false
        return editorAllowsAssist()
    }

    /** The swipe lexicon of the active Rime schema, when it types letters (not ASCII mode). */
    private fun rimeGlideDecoder(): GlideDecoder? {
        if (!rimeGlideEnabled) return null
        val status = rime.run { statusCached }
        if (status.isAsciiMode) return null
        val asset = glideAssetOf(status.schemaId) ?: return null
        val decoder = synchronized(schemaDecoders) { schemaDecoders[asset] }
        if (decoder == null) {
            loadSchemaLexicon(asset)
            return null
        }
        return decoder.takeIf { editorAllowsAssist() }
    }

    private fun glideAssetOf(schemaId: String): String? = when {
        schemaId.startsWith(TAIGI_SCHEMA_PREFIX) -> TAIGI_LEXICON_ASSET
        schemaId == LIUR_SCHEMA -> LIUR_LEXICON_ASSET
        schemaId in ZHUYIN_SCHEMAS -> ZHUYIN_LEXICON_ASSET
        else -> null
    }

    private fun loadSchemaLexicon(asset: String) {
        if (!schemaLoading.add(asset)) return
        service.lifecycleScope.launch {
            val decoder = withContext(Dispatchers.Default) {
                runCatching {
                    val keyChars = if (asset == ZHUYIN_LEXICON_ASSET) EnglishLexicon.ZHUYIN_KEYS else EnglishLexicon.LETTERS
                    service.assets.open(asset).bufferedReader().useLines { GlideDecoder(EnglishLexicon.parse(it, keyChars)) }
                }.onFailure { Timber.e(it, "Failed to load swipe lexicon $asset") }.getOrNull()
            }
            if (decoder != null) synchronized(schemaDecoders) { schemaDecoders[asset] = decoder }
            schemaLoading.remove(asset)
        }
    }

    private fun editorAllowsAssist(): Boolean {
        val inputType = service.currentInputEditorInfo?.inputType ?: return false
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            -> false

            else -> true
        }
    }

    /** True when the swipe-typing recognizer should look at touches right now. */
    fun canGlide(): Boolean = (isActive() || rimeGlideDecoder() != null) && glideKeys().isNotEmpty()

    /** Returns true when the key was consumed; false lets it continue to Rime. */
    fun handleKey(code: Int, meta: Int): Boolean {
        rimeAlternatives.clear()
        val point = pendingPoint
        pendingPoint = null
        if (!isActive()) {
            if (typed.isNotEmpty()) commit(trailingSpace = false)
            return false
        }
        if (meta and (KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON or KeyEvent.META_META_ON) != 0) {
            if (typed.isNotEmpty()) commit(trailingSpace = false)
            return false
        }
        val letter = letterOf(code, meta)
        return when {
            letter != null -> {
                if (glided) commit(trailingSpace = true)
                append(letter, point ?: centerOf(letter))
                true
            }

            code == KeyEvent.KEYCODE_APOSTROPHE && typed.isNotEmpty() && !glided -> {
                append('\'', point ?: Pt(0f, 0f))
                true
            }

            code == KeyEvent.KEYCODE_DEL && typed.isNotEmpty() -> {
                if (glided) {
                    clear()
                } else {
                    typed.setLength(typed.length - 1)
                    points.removeAt(points.size - 1)
                    refresh()
                }
                true
            }

            code == KeyEvent.KEYCODE_SPACE && typed.isNotEmpty() -> {
                commit(trailingSpace = true)
                true
            }

            typed.isNotEmpty() -> {
                commit(trailingSpace = false)
                false
            }

            else -> false
        }
    }

    /** Commits the word picked from the candidate bar; false when nothing is being composed. */
    fun pick(index: Int): Boolean {
        val word = suggestions.getOrNull(index) ?: return false
        service.commitText("$word ")
        clear()
        return true
    }

    /**
     * Picks a swipe alternative shown ahead of Rime's candidates: the Rime composition is replaced
     * by that spelling. Returns false when [index] is not an alternative.
     */
    fun pickGlideAlternative(index: Int): Boolean {
        if (index !in rimeAlternatives.items.indices) return false
        rimeAlternatives.pick(index)?.let { spelling ->
            service.postRimeJob {
                clearComposition()
                simulateKeySequence(spelling)
            }
        }
        return true
    }

    /** Called with every candidate count Rime reports, to retire alternatives of an ended composition. */
    fun onRimeCandidates(count: Int) = rimeAlternatives.onRimeCandidates(count)

    /** Takes a finished swipe path; the best word becomes the composing text. */
    fun commitGlide(path: List<Pt>) {
        rimeGlideDecoder()?.let {
            commitRimeGlide(it, path)
            return
        }
        val eng = engine ?: return
        val words = eng.glide.decode(path, letterKeys(), GlideAlternatives.MAX).map { it.word }
        if (words.isEmpty()) return
        if (typed.isNotEmpty()) commit(trailingSpace = true)
        val shifted = KeyboardWindow.currentKeyboard.isOnlyShiftOn
        suggestions = words.map { if (shifted) it.replaceFirstChar(Char::uppercaseChar) else it }
        typed.append(suggestions.first())
        glided = true
        showComposing()
    }

    /** The best spelling is typed into Rime, which then offers its own candidates for it. */
    private fun commitRimeGlide(decoder: GlideDecoder, path: List<Pt>) {
        val spellings = decoder.decode(path, glideKeys(), GlideAlternatives.MAX).map { it.word }
        val spelling = spellings.firstOrNull() ?: run {
            rimeAlternatives.clear()
            return
        }
        rimeAlternatives.set(spellings)
        service.postRimeJob { simulateKeySequence(spelling) }
    }

    private fun letterOf(code: Int, meta: Int): Char? {
        if (code !in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) return null
        val base = 'a' + (code - KeyEvent.KEYCODE_A)
        return if (meta and KeyEvent.META_SHIFT_ON != 0) base.uppercaseChar() else base
    }

    private fun centerOf(letter: Char): Pt = letterKeys().firstOrNull { it.char == letter.lowercaseChar() }
        ?.let { Pt(it.cx, it.cy) } ?: Pt(0f, 0f)

    private fun append(ch: Char, point: Pt) {
        typed.append(ch)
        points.add(point)
        refresh()
    }

    private fun refresh() {
        val eng = engine
        val word = typed.toString()
        suggestions = if (eng == null || word.isEmpty() || word.any { it !in 'a'..'z' && it !in 'A'..'Z' }) {
            listOfNotNull(word.ifEmpty { null })
        } else {
            val ranked = eng.tap.suggest(points, letterKeys(), MAX_SUGGESTIONS).map { matchCase(it.word, word) }
            // A word that is already valid stays as typed; autocorrection only rescues non-words.
            val literal = word.lowercase()
            if (eng.lexicon.frequency(literal) > 0) {
                (listOf(word) + ranked).distinct()
            } else {
                (ranked + word).distinct()
            }
        }
        showComposing()
    }

    private fun matchCase(word: String, typedWord: String): String = when {
        typedWord.length > 1 && typedWord.all { it.isUpperCase() } -> word.uppercase()
        typedWord.first().isUpperCase() -> word.replaceFirstChar(Char::uppercaseChar)
        else -> word
    }

    private fun showComposing() {
        service.updateComposingText(typed.toString())
        broadcastCandidates()
    }

    private fun commit(trailingSpace: Boolean) {
        val word = suggestions.firstOrNull() ?: typed.toString()
        service.commitText(if (trailingSpace) "$word " else word)
        clear()
    }

    private fun clear() {
        val hadComposing = typed.isNotEmpty()
        typed.setLength(0)
        points.clear()
        suggestions = emptyList()
        glided = false
        if (hadComposing) {
            service.updateComposingText("")
        }
        broadcastCandidates()
    }

    private fun broadcastCandidates() {
        val items = suggestions.map { CandidateProto(it, "", "") }.toTypedArray()
        broadcaster.onCandidateListUpdate(Candidates.Bulk(items.size, 0, items))
    }

    override fun onStartInput(info: android.view.inputmethod.EditorInfo) {
        rimeAlternatives.clear()
        typed.setLength(0)
        points.clear()
        suggestions = emptyList()
        glided = false
    }

    override fun onSelectionUpdate(start: Int, end: Int) {
        if (typed.isEmpty()) return
        val before = service.currentInputConnection?.getTextBeforeCursor(typed.length, 0)
        if (start != end || before?.toString() != typed.toString()) {
            // The editor moved the cursor away from our composing text; drop the buffer.
            typed.setLength(0)
            points.clear()
            suggestions = emptyList()
            glided = false
            broadcastCandidates()
        }
    }

    companion object {
        private const val LEXICON_ASSET = "english/en_freq.tsv"
        private const val MAX_SUGGESTIONS = 5
        private const val TAIGI_LEXICON_ASSET = "taigi/glide_lexicon.tsv"
        private const val LIUR_LEXICON_ASSET = "liur/glide_lexicon.tsv"
        private const val TAIGI_SCHEMA_PREFIX = "phah_taibun"
        private const val LIUR_SCHEMA = "liur"
        private const val ZHUYIN_LEXICON_ASSET = "zhuyin/glide_lexicon.tsv"
        private val ZHUYIN_SCHEMAS = setOf("bopomofo_tw", "bopomofo")
    }
}
