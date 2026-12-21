/*
 * SPDX-FileCopyrightText: 2015 - 2025 Rime community
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.osfans.trime.ime.keyboard

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.core.view.children
import com.osfans.trime.data.prefs.AppPrefs
import com.osfans.trime.data.theme.Theme
import com.osfans.trime.ime.broadcast.EnterKeyDisplayDelegate
import com.osfans.trime.ime.core.TrimeInputMethodService
import com.osfans.trime.ime.english.EnglishInputController
import com.osfans.trime.ime.english.GlideLabel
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

    /** Keys passed over so far as the keyboard shows them, consecutive repeats collapsed; echoed while swiping. */
    private val glideLabel = StringBuilder()
    private var lastGlideKey: Char? = null

    private val density = resources.displayMetrics.density
    private val trailPath = Path()
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = TRAIL_COLOR
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 22f * density
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LABEL_BG_COLOR }
    private val labelRect = RectF()

    /** The finished swipe, kept briefly so the trail fades out instead of vanishing. */
    private var fadePoints: List<Pt> = emptyList()
    private var fadeLabel = ""
    private var fadeAlpha = 0f
    private val fadeAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
        duration = TRAIL_FADE_MS
        addUpdateListener {
            fadeAlpha = it.animatedValue as Float
            invalidate()
        }
    }

    private fun resetGlide() {
        glidePath.clear()
        glideKeys.clear()
        glideLabel.setLength(0)
        lastGlideKey = null
        glideTracking = false
        gliding = false
    }

    private fun trackLetter(p: Pt) {
        letterAt(p, english.glideKeys())?.let {
            glideKeys.add(it)
            if (lastGlideKey != it) glideLabel.append(english.glideLabelOf(it))
            lastGlideKey = it
        }
    }

    private fun finishTrail() {
        fadePoints = glidePath.toList()
        fadeLabel = glideLabel.toString()
        fadeAnimator.cancel()
        fadeAnimator.start()
    }

    private fun drawTrail(canvas: Canvas, points: List<Pt>, label: String, alpha: Float) {
        if (points.size < 2) return
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        trailPath.rewind()
        trailPath.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) trailPath.lineTo(points[i].x, points[i].y)
        trailPaint.alpha = (alpha * (TRAIL_COLOR ushr 24)).toInt()
        canvas.drawPath(trailPath, trailPaint)
        if (label.isNotEmpty()) {
            val head = points.last()
            val padX = 12f * density
            val maxTextWidth = width - paddingLeft - paddingRight - 2 * padX
            val shown = GlideLabel.fitTail(label) { labelPaint.measureText(it) <= maxTextWidth }
            val halfW = labelPaint.measureText(shown) / 2 + padX
            val halfH = 22f * density
            // above the fingertip so the finger does not hide it, kept inside the keyboard
            val cx = head.x.coerceIn(halfW, (width - paddingLeft - paddingRight - halfW).coerceAtLeast(halfW))
            val cy = (head.y - 64f * density).coerceAtLeast(halfH)
            labelRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
            labelBgPaint.alpha = (alpha * (LABEL_BG_COLOR ushr 24)).toInt()
            labelPaint.alpha = (alpha * 255).toInt()
            canvas.drawRoundRect(labelRect, halfH, halfH, labelBgPaint)
            canvas.drawText(shown, cx, cy - (labelPaint.ascent() + labelPaint.descent()) / 2, labelPaint)
        }
        canvas.restore()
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
                fadeAnimator.cancel()
                fadeAlpha = 0f
                if (english.canGlide()) {
                    val p = ev.toKeyboardPt()
                    if (letterAt(p, english.glideKeys()) != null) {
                        glideTracking = true
                        glidePath.add(p)
                        trackLetter(p)
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> if (glideTracking && !gliding) {
                val p = ev.toKeyboardPt()
                glidePath.add(p)
                trackLetter(p)
                if (glideKeys.size >= GLIDE_MIN_LETTERS) {
                    gliding = true
                    invalidate()
                }
            }

            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!gliding) resetGlide()
        }
        return gliding
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!gliding) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val p = ev.toKeyboardPt()
                glidePath.add(p)
                trackLetter(p)
                invalidate()
            }

            MotionEvent.ACTION_UP -> {
                glidePath.add(ev.toKeyboardPt())
                english.commitGlide(glidePath.toList())
                finishTrail()
                resetGlide()
            }

            MotionEvent.ACTION_CANCEL -> {
                resetGlide()
                invalidate()
            }
        }
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (gliding) {
            drawTrail(canvas, glidePath, glideLabel.toString(), 1f)
        } else if (fadeAnimator.isRunning) {
            drawTrail(canvas, fadePoints, fadeLabel, fadeAlpha)
        }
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
        const val TRAIL_COLOR = 0xCC2F80ED.toInt()
        const val LABEL_BG_COLOR = 0xE6303030.toInt()
        const val TRAIL_FADE_MS = 350L
    }
}
