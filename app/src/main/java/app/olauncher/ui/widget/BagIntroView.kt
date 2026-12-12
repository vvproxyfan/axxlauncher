package app.olauncher.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.View
import app.olauncher.R
import kotlin.math.sin

class BagIntroView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    var onOpened: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(4, 4, 6)
        style = Paint.Style.FILL
    }
    private val bagPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        alpha = 88
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    private val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
        color = Color.rgb(244, 233, 216)
    }
    private val shaderMatrix = Matrix()
    private val destRect = RectF()

    private val gradientColors = intArrayOf(
        Color.rgb(45, 125, 255),
        Color.rgb(42, 220, 160),
        Color.rgb(170, 110, 255),
        Color.rgb(245, 100, 190),
        Color.rgb(45, 125, 255),
    )
    private var shader: LinearGradient? = null

    private val bagBitmap: Bitmap? by lazy {
        BitmapFactory.decodeResource(resources, R.drawable.bag_intro)
    }

    private var running = false
    private var lastFrameNanos = 0L
    private var animTime = 0f
    private var gradientShift = 0f

    private var opening = false
    private var openStart = 0L
    private var openProgress = 0f
    private var openedNotified = false
    private var autoOpen = false

    private val autoOpenRunnable = Runnable {
        if (isAttachedToWindow && visibility == VISIBLE && !opening) beginOpen()
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        contentDescription = "Tap to open"
        setOnClickListener { beginOpen() }
    }

    fun showIntro() {
        removeCallbacks(autoOpenRunnable)
        autoOpen = false
        opening = false
        openedNotified = false
        openProgress = 0f
        visibility = VISIBLE
        startAnimating()
        invalidate()
    }

    fun playOpen(delayMs: Long = 160L) {
        showIntro()
        autoOpen = true
        removeCallbacks(autoOpenRunnable)
        postDelayed(autoOpenRunnable, delayMs)
    }

    fun cancel() {
        removeCallbacks(autoOpenRunnable)
        autoOpen = false
        opening = false
        openedNotified = false
        openProgress = 0f
        visibility = GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimationState()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(autoOpenRunnable)
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimationState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimationState()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        shader = if (w > 0) {
            LinearGradient(
                -w.toFloat(),
                0f,
                w.toFloat(),
                0f,
                gradientColors,
                null,
                Shader.TileMode.REPEAT,
            )
        } else {
            null
        }
        updateBagRect()
        invalidate()
    }

    private fun updateBagRect() {
        val bmp = bagBitmap ?: return
        if (width <= 0 || height <= 0 || bmp.width <= 0 || bmp.height <= 0) return
        val scale = minOf(
            width * 0.94f / bmp.width,
            height * 0.72f / bmp.height,
        )
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val left = (width - dw) / 2f
        val top = height * 0.5f - dh / 2f
        destRect.set(left, top, left + dw, top + dh)
    }

    private fun updateAnimationState() {
        val shouldRun = isAttachedToWindow && visibility == VISIBLE && windowVisibility == VISIBLE
        if (shouldRun) startAnimating() else stopAnimating()
    }

    private fun startAnimating() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopAnimating() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (lastFrameNanos == 0L) {
            lastFrameNanos = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
            return
        }
        if (frameTimeNanos - lastFrameNanos < 33_000_000L) {
            Choreographer.getInstance().postFrameCallback(this)
            return
        }
        val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
        lastFrameNanos = frameTimeNanos
        animTime += dt
        gradientShift = (gradientShift - width * dt * 0.22f) % width.toFloat().coerceAtLeast(1f)

        if (opening) {
            val progress = ((SystemClock.elapsedRealtime() - openStart) / 620f).coerceIn(0f, 1f)
            openProgress = 1f - (1f - progress) * (1f - progress) * (1f - progress)
            if (progress >= 1f && !openedNotified) {
                openedNotified = true
                onOpened?.invoke()
            }
        }

        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun beginOpen() {
        if (opening) return
        opening = true
        openedNotified = false
        openStart = SystemClock.elapsedRealtime()
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        if (bagBitmap == null) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
            return
        }

        shader?.let {
            shaderMatrix.setTranslate(gradientShift, 0f)
            it.setLocalMatrix(shaderMatrix)
            tintPaint.shader = it
        }

        drawHalf(canvas, left = true)
        drawHalf(canvas, left = false)

        if (openProgress < 0.04f && !autoOpen) {
            hintPaint.color = Color.rgb(244, 233, 216)
            hintPaint.alpha = (110 + 45 * sin(animTime * 2.1f)).toInt().coerceIn(0, 255)
            hintPaint.textSize = dp(9f)
            canvas.drawText("TAP TO OPEN", width / 2f, height - dp(30f), hintPaint)
        }
    }

    private fun drawHalf(canvas: Canvas, left: Boolean) {
        val gap = width * 0.52f * openProgress
        canvas.save()
        canvas.translate(if (left) -gap else gap, 0f)
        if (left) {
            canvas.clipRect(0f, 0f, width / 2f, height.toFloat())
        } else {
            canvas.clipRect(width / 2f, 0f, width.toFloat(), height.toFloat())
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        drawBag(canvas)

        seamPaint.alpha = (30 * (1f - openProgress)).toInt().coerceIn(0, 255)
        canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), seamPaint)
        canvas.restore()
    }

    private fun drawBag(canvas: Canvas) {
        val bmp = bagBitmap ?: return
        val layer = canvas.saveLayer(destRect, null)
        canvas.drawBitmap(bmp, null, destRect, bagPaint)
        if (tintPaint.shader != null) {
            canvas.drawRect(destRect, tintPaint)
        }
        canvas.restoreToCount(layer)
    }

    private fun dp(value: Float): Float = value * density
}
