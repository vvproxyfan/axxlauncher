package app.olauncher.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class AlphabetIndexView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    var letters: List<Char> = defaultLetters
        set(value) {
            field = value
            selectedIndex = -1
            invalidate()
        }

    var accentColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    var indexTypeface: Typeface = Typeface.DEFAULT
        set(value) {
            field = value
            textPaint.typeface = value
            invalidate()
        }

    var onLetterSelected: ((Char) -> Unit)? = null

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = resources.displayMetrics.density
    private var selectedIndex = -1

    init {
        isClickable = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val count = letters.size
        if (count == 0) return

        val top = paddingTop + dp(6f)
        val bottom = height - paddingBottom - dp(6f)
        val step = (bottom - top) / count
        if (step <= 0f) return

        val textSize = (step * 0.66f).coerceIn(dp(6.5f), dp(11f))
        textPaint.textSize = textSize
        val fm = textPaint.fontMetrics
        val offset = -(fm.ascent + fm.descent) / 2f
        val cx = width / 2f
        val touching = selectedIndex != -1

        for (i in 0 until count) {
            val cy = top + step * i + step / 2f
            val selected = i == selectedIndex
            textPaint.color = accentColor
            textPaint.alpha = when {
                selected -> 255
                touching -> 70
                else -> 120
            }
            canvas.drawText(letters[i].toString(), cx, cy + offset, textPaint)

            if (selected) {
                dotPaint.color = accentColor
                dotPaint.alpha = 255
                canvas.drawCircle(width - dp(3f), cy, dp(1.5f), dotPaint)
            }
        }
    }

    private fun indexAt(y: Float): Int {
        if (letters.isEmpty()) return -1
        val top = paddingTop + dp(6f)
        val bottom = height - paddingBottom - dp(6f)
        val step = (bottom - top) / letters.size
        if (step <= 0f) return 0
        return ((y - top) / step).toInt().coerceIn(0, letters.lastIndex)
    }

    private fun selectAt(y: Float) {
        val index = indexAt(y)
        if (index == -1 || index == selectedIndex) return
        selectedIndex = index
        onLetterSelected?.invoke(letters[index])
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                selectAt(event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                selectAt(event.y)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                selectedIndex = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun dp(value: Float): Float = value * density

    companion object {
        val defaultLetters: List<Char> = ('A'..'Z').toList() + '#'

        fun letterOf(label: String): Char {
            val first = label.trim().firstOrNull()?.uppercaseChar() ?: '#'
            return if (first in 'A'..'Z') first else '#'
        }
    }
}
