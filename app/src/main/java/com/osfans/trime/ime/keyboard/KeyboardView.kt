/*
 * SPDX-FileCopyrightText: 2015 - 2025 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ime.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.core.view.children
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.data.theme.Theme
import com.osfans.trime.ime.broadcast.EnterKeyDisplayDelegate
import com.osfans.trime.ime.core.TrimeInputMethodService
import com.osfans.trime.ime.english.EnglishInputController
import com.osfans.trime.ime.english.KeyBox
import com.osfans.trime.ime.english.Pt
import com.osfans.trime.ime.popup.PopupDelegate

// TODO: move layout calculation responsibilities from Keyboard to KeyboardView using ConstraintLayout
@SuppressLint("ViewConstructor")
class KeyboardView(
    context: Context,
    private val theme: Theme,
    private val keyboard: Keyboard,
    val popup: PopupDelegate,
    val service: TrimeInputMethodService,
    private val keyboardActionListener: KeyboardActionListener,
    private val enterKeyDisplay: EnterKeyDisplayDelegate,
    private val english: EnglishInputController,
) : FrameLayout(context) {

    private val keys get() = keyboard.keys

    internal val labelEnter: String
        get() = enterKeyDisplay.keyLabel
    internal val keyTextSize = theme.style.keyTextSize
    internal val keyLongTextSize = theme.style.keyLongTextSize.takeIf { it > 0 } ?: keyTextSize
    internal val symbolTextSize = theme.style.symbolTextSize.takeIf { it > 0 } ?: keyTextSize
    internal val popupOnKeyPress by AppPrefs.defaultInstance().keyboard.popupOnKeyPress
    internal val hookShiftArrow: Boolean by AppPrefs.defaultInstance().keyboard.hookShiftArrow
    internal val hideKeySymbol: Boolean by AppPrefs.defaultInstance().keyboard.hideKeySymbol
    internal val hideKeyHint: Boolean by AppPrefs.defaultInstance().keyboard.hideKeyHint

    init {
        setWillNotDraw(false)
        buildKeyViews()
    }

    private fun buildKeyViews() {
        removeAllViews()

        keys.forEachIndexed { index, key ->
            val keyView = createKeyView(index, key)
            addView(keyView)
        }
    }

    private fun createKeyView(index: Int, key: Key): KeyView = KeyView(context, theme, key, keyboard, this, keyboardActionListener).apply {
        id = index

        val totalWidth = key.width + key.extraWidthLeft + key.extraWidthRight
        layoutParams = LayoutParams(totalWidth, key.height)

        translationX = (key.x - key.extraWidthLeft).toFloat()
        translationY = key.y.toFloat()

        setPadding(
            keyboard.horizontalGap / 2 + key.extraWidthLeft,
            keyboard.verticalGap / 2,
            keyboard.horizontalGap / 2 + key.extraWidthRight,
            keyboard.verticalGap / 2,
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fullWidth = keyboard.minWidth + paddingLeft + paddingRight
        val fullHeight = keyboard.height + paddingTop + paddingBottom

        val measuredWidth = minOf(
            MeasureSpec.getSize(widthMeasureSpec),
            fullWidth,
        )

        measureChildren(widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(measuredWidth, fullHeight)
    }

    private val glidePath = ArrayList<Pt>()
    private val glideKeys = LinkedHashSet<Char>()
    private var glideTracking = false
    private var gliding = false

    private fun resetGlide() {
        glidePath.clear()
        glideKeys.clear()
        glideTracking = false
        gliding = false
    }

    private fun MotionEvent.toKeyboardPt() = Pt(x - paddingLeft, y - paddingTop)

    private fun letterAt(p: Pt, boxes: List<KeyBox>): Char? = boxes.firstOrNull {
        kotlin.math.abs(p.x - it.cx) <= it.w / 2 && kotlin.math.abs(p.y - it.cy) <= it.h / 2
    }?.char

    /**
     * Swipe typing: a touch that starts on a letter and passes over at least three
     * distinct letters becomes a glide, taking the touch away from the key under the finger.
     */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetGlide()
                if (english.canGlide()) {
                    val p = ev.toKeyboardPt()
                    letterAt(p, english.letterKeys())?.let {
                        glideTracking = true
                        glidePath.add(p)
                        glideKeys.add(it)
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> if (glideTracking && !gliding) {
                val p = ev.toKeyboardPt()
                glidePath.add(p)
                letterAt(p, english.letterKeys())?.let { glideKeys.add(it) }
                if (glideKeys.size >= GLIDE_MIN_LETTERS) gliding = true
            }

            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!gliding) resetGlide()
        }
        return gliding
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!gliding) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> glidePath.add(ev.toKeyboardPt())
            MotionEvent.ACTION_UP -> {
                glidePath.add(ev.toKeyboardPt())
                english.commitGlide(glidePath.toList())
                resetGlide()
            }

            MotionEvent.ACTION_CANCEL -> resetGlide()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
    }

    fun invalidateAllKeys() {
        children.forEach { it.invalidate() }
    }

    fun invalidateKeyByIndex(index: Int) {
        getChildAt(index)?.invalidate()
    }

    val isCapsOn: Boolean
        get() = keyboard.mShiftKey?.isOn == true

    fun onDetach() {
        popup.dismissAll()
    }

    private companion object {
        const val GLIDE_MIN_LETTERS = 3
    }
}
