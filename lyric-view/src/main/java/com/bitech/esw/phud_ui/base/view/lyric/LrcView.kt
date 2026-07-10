package com.bitech.esw.phud_ui.base.view.lyric

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.animation.doOnCancel
import androidx.core.animation.doOnEnd
import androidx.core.graphics.toColorInt
import kotlin.math.max

class LrcView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var lrcLines: List<LyricLine> = emptyList()
    private var currentLine = -1
    private var currentTime = 0L

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val nextPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val lineSpace = 60f
    private val activeColor = "#FFFFFFFF".toColorInt()
    private val grayColor = "#80E5EEFF".toColorInt()

    private var verticalOffset = 0f
    private var activeHorizontalOffset = 0f
    private var nextHorizontalOffset = 0f

    private var verticalScrollAnimator: ValueAnimator? = null
    private var activeHorizontalScrollAnimator: ValueAnimator? = null
    private var nextHorizontalScrollAnimator: ValueAnimator? = null

    private val clipRect = Rect()

    init {
        val scaledDensity = resources.displayMetrics.scaledDensity
        val typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

        activePaint.apply {
            textSize = 48f * scaledDensity
            color = activeColor
            this.typeface = typeface
            isFakeBoldText = true
        }
        nextPaint.apply {
            textSize = 40f * scaledDensity
            color = grayColor
            this.typeface = typeface
        }
    }

    fun updateProgress(total: Long, current: Long) {
        post {
            currentTime = current.coerceAtLeast(0L)
            findCurrentLine()
        }
    }

    fun setLrc(lines: List<LyricLine>?) {
        post {
            lrcLines = lines.orEmpty()
                .filterNotNull()
                .map { line ->
                    LyricLine(time = line.time, text = line.text.orEmpty())
                }
            resetState()
            findCurrentLine()
            invalidate()
        }
    }

    private fun lineAt(index: Int): LyricLine? {
        if (index !in lrcLines.indices) return null
        return lrcLines[index]
    }

    private fun lineTextAt(index: Int): String {
        return lineAt(index)?.text.orEmpty()
    }

    private fun resetState() {
        currentLine = -1
        verticalOffset = 0f
        activeHorizontalOffset = 0f
        nextHorizontalOffset = 0f
        verticalScrollAnimator?.cancel()
        activeHorizontalScrollAnimator?.cancel()
        nextHorizontalScrollAnimator?.cancel()
        verticalScrollAnimator = null
        activeHorizontalScrollAnimator = null
        nextHorizontalScrollAnimator = null
    }

    private fun findCurrentLine() {
        if (lrcLines.isEmpty()) {
            currentLine = -1
            invalidate()
            return
        }

        var newLine = -1
        for (i in lrcLines.indices) {
            val line = lrcLines[i] ?: continue
            if (currentTime >= line.time) {
                newLine = i
            } else {
                break
            }
        }

        if (newLine < 0) {
            currentLine = -1
            invalidate()
            return
        }

        if (newLine != currentLine) {
            val previousLine = currentLine
            currentLine = newLine
            if (previousLine >= 0) {
                startVerticalScrollAnim()
            }
            startActiveHorizontalScroll()
            startNextHorizontalScroll()
        }
        invalidate()
    }

    private fun getAvailableTextWidth(): Float {
        val available = width - paddingLeft - paddingRight
        return if (available > 0) available.toFloat() else 0f
    }

    private fun baselineY(centerY: Float, paint: Paint): Float {
        val fontMetrics = paint.fontMetrics
        return centerY - (fontMetrics.ascent + fontMetrics.descent) / 2f
    }

    private fun startVerticalScrollAnim() {
        verticalScrollAnimator?.cancel()
        verticalOffset = lineSpace
        val anim = ValueAnimator.ofFloat(lineSpace, 0f).apply {
            duration = VERTICAL_SCROLL_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                verticalOffset = animator.animatedValue as Float
                invalidate()
            }
            doOnEnd { verticalOffset = 0f }
            doOnCancel { verticalOffset = 0f }
        }
        verticalScrollAnimator = anim
        anim.start()
    }

    private fun startActiveHorizontalScroll() {
        if (currentLine !in lrcLines.indices) {
            activeHorizontalScrollAnimator?.cancel()
            activeHorizontalOffset = 0f
            return
        }
        activeHorizontalScrollAnimator = startHorizontalScroll(
            text = lineTextAt(currentLine),
            paint = activePaint,
            currentAnimator = activeHorizontalScrollAnimator,
            onOffsetChanged = { activeHorizontalOffset = it }
        )
    }

    private fun startNextHorizontalScroll() {
        val nextIndex = currentLine + 1
        if (nextIndex !in lrcLines.indices) {
            nextHorizontalScrollAnimator?.cancel()
            nextHorizontalOffset = 0f
            return
        }
        nextHorizontalScrollAnimator = startHorizontalScroll(
            text = lineTextAt(nextIndex),
            paint = nextPaint,
            currentAnimator = nextHorizontalScrollAnimator,
            onOffsetChanged = { nextHorizontalOffset = it }
        )
    }

    private fun startHorizontalScroll(
        text: String,
        paint: Paint,
        currentAnimator: ValueAnimator?,
        onOffsetChanged: (Float) -> Unit
    ): ValueAnimator? {
        currentAnimator?.cancel()
        onOffsetChanged(0f)

        if (text.isEmpty()) return null

        val available = getAvailableTextWidth()
        if (available <= 0f) return null

        val textWidth = paint.measureText(text)
        if (textWidth <= available) return null

        val maxScroll = textWidth - available
        val duration = max(
            MIN_HORIZONTAL_SCROLL_DURATION_MS,
            (maxScroll / HORIZONTAL_SCROLL_SPEED_PX_PER_SEC * 1000f).toLong()
        ).coerceAtMost(MAX_HORIZONTAL_SCROLL_DURATION_MS)

        return ValueAnimator.ofFloat(0f, maxScroll).apply {
            this.duration = duration
            startDelay = HORIZONTAL_SCROLL_START_DELAY_MS
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                onOffsetChanged(animator.animatedValue as Float)
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (currentLine !in lrcLines.indices) return

        val centerX = width / 2f
        val viewCenterY = height / 2f

        val currentText = lineTextAt(currentLine)
        if (currentText.isNotEmpty()) {
            val currentY = baselineY(viewCenterY + verticalOffset, activePaint)
            drawLyricText(
                canvas = canvas,
                text = currentText,
                centerX = centerX,
                y = currentY,
                paint = activePaint,
                horizontalOffset = activeHorizontalOffset
            )
        }

        val nextIndex = currentLine + 1
        val nextText = lineTextAt(nextIndex)
        if (nextText.isNotEmpty()) {
            val nextY = baselineY(viewCenterY + lineSpace + verticalOffset, nextPaint)
            drawLyricText(
                canvas = canvas,
                text = nextText,
                centerX = centerX,
                y = nextY,
                paint = nextPaint,
                horizontalOffset = nextHorizontalOffset
            )
        }
    }

    private fun drawLyricText(
        canvas: Canvas,
        text: String,
        centerX: Float,
        y: Float,
        paint: Paint,
        horizontalOffset: Float
    ) {
        if (text.isEmpty()) return

        val available = getAvailableTextWidth()
        if (available <= 0f) return

        val textWidth = paint.measureText(text)
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()

        clipRect.set(paddingLeft, 0, width - paddingRight, height)
        canvas.save()
        canvas.clipRect(clipRect)

        val x = if (textWidth <= available) {
            centerX - textWidth / 2f
        } else {
            (left - horizontalOffset).coerceIn(right - textWidth, left)
        }

        canvas.drawText(text, x, y, paint)
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        verticalScrollAnimator?.cancel()
        activeHorizontalScrollAnimator?.cancel()
        nextHorizontalScrollAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        private const val VERTICAL_SCROLL_DURATION_MS = 300L
        private const val HORIZONTAL_SCROLL_START_DELAY_MS = 500L
        private const val MIN_HORIZONTAL_SCROLL_DURATION_MS = 2_000L
        private const val MAX_HORIZONTAL_SCROLL_DURATION_MS = 8_000L
        private const val HORIZONTAL_SCROLL_SPEED_PX_PER_SEC = 50f
    }
}
