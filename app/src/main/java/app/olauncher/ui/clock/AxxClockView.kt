package app.olauncher.ui.clock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.View
import app.olauncher.data.NowPlaying
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val CRAZY_JUMP_DURATION = 0.24f

/**
 * The playful Axx clock.
 *
 * ANALOG   - a quiet clock that tells the actual time.
 * SPINNING - the same hands, but they just spin. No time, only motion.
 * LATE     - spinning hands plus the time digits falling through the screen,
 *            with a gravity switch. The tagline lives outside this view.
 */
class AxxClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback, SensorEventListener {

    enum class Mode {
        ANALOG, SPINNING, LATE, CASINO, ROUND, RAIL, ROMAN, ASTRAL, VFD, MAGIC,
        ECLIPSE, WRIST, CUSHION, FANGS, CRAZY_HOURS,
    }

    var mode: Mode = Mode.LATE
        set(value) {
            field = value
            lastTimeText = ""
            if (value == Mode.CRAZY_HOURS) {
                crazyHourInitialized = false
                crazyJumping = false
            }
            when (value) {
                Mode.ANALOG, Mode.CASINO, Mode.RAIL, Mode.ROMAN, Mode.ASTRAL,
                Mode.ECLIPSE, Mode.CUSHION, Mode.FANGS, Mode.CRAZY_HOURS,
                -> updateAnalogAngles()
                else -> Unit
            }
            if (value == Mode.CASINO) ballAngle = casinoPocketAngle()
            if (value != Mode.MAGIC) magicFortune = null
            seedGlyphs(force = true)
            updateSensorState()
            invalidate()
        }

    /** Freezes the clock on a representative pose for the style picker. */
    var previewMode: Boolean = false
        set(value) {
            field = value
            if (value) {
                updateAnalogAngles()
                when (mode) {
                    Mode.SPINNING, Mode.LATE, Mode.ECLIPSE -> {
                        hourAngle = 318f
                        minuteAngle = 48f
                        secondAngle = 192f
                    }
                    Mode.CASINO -> ballAngle = -90f + casinoPocket * casinoSweep
                    else -> Unit
                }
                seedGlyphs(force = true)
            }
            updateAnimationState()
            updateSensorState()
            invalidate()
        }

    var clockTypeface: Typeface = Typeface.DEFAULT
        set(value) {
            field = value
            digitPaint.typeface = value
            invalidate()
        }

    var accentColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    var gravityEnabled: Boolean = true
        set(value) {
            field = value
            seedGlyphs(force = true)
        }

    var showSeconds: Boolean = false
        set(value) {
            field = value
            lastTimeText = ""
        }

    var sizeScale: Float = 1f
        set(value) {
            field = value.coerceIn(0.55f, 2.2f)
            seedGlyphs(force = true)
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val random = Random()
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val tinyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    private val casinoRed = Color.rgb(193, 18, 47)
    private val casinoBlack = Color.rgb(26, 26, 26)
    private val casinoGreen = Color.rgb(11, 122, 75)
    private val casinoCream = Color.rgb(244, 233, 216)
    private val casinoRedText = Color.rgb(255, 82, 110)
    private val casinoGreenText = Color.rgb(54, 211, 153)

    private val casinoNumbers = intArrayOf(
        0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23,
        10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26,
    )
    private val casinoReds = setOf(
        1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36,
    )
    private val casinoSweep = 360f / casinoNumbers.size
    private val romanNumerals = arrayOf(
        "XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI",
    )
    private val magicFortunes = arrayOf(
        "YES", "NO", "MAYBE", "WITHOUT A DOUBT", "CAN'T TELL EXACTLY",
        "ASK AGAIN LATER", "DEFINITELY", "DON'T COUNT ON IT",
        "SIGNS POINT TO YES", "VERY DOUBTFUL", "IT IS CERTAIN",
        "OUTLOOK NOT SO GOOD",
    )
    private val magicBody = Color.rgb(16, 22, 46)
    private val magicBlue = Color.rgb(59, 130, 246)
    private val magicGreen = Color.rgb(52, 211, 153)
    private val magicInk = Color.rgb(18, 18, 20)
    private val ballBlue = Color.rgb(56, 132, 255)
    private val ballGreen = Color.rgb(52, 211, 153)
    private val eclipseGold = Color.rgb(214, 176, 96)
    private val eclipseCream = Color.rgb(238, 228, 202)
    private val eclipseInk = Color.rgb(9, 11, 14)
    private val wristCase = Color.rgb(43, 46, 50)
    private val wristSilver = Color.rgb(182, 187, 190)
    private val wristLcd = Color.rgb(214, 219, 214)
    private val wristInk = Color.rgb(39, 45, 43)
    private val cushionChrome = Color.rgb(168, 175, 179)
    private val cushionDial = Color.rgb(91, 199, 192)
    private val cushionInk = Color.rgb(34, 111, 108)
    private val fangCase = Color.rgb(13, 15, 17)
    private val fangSilver = Color.rgb(235, 241, 244)
    private val fangSilverMid = Color.rgb(164, 175, 182)
    private val fangSilverDark = Color.rgb(70, 79, 86)
    private val fangDial = Color.rgb(10, 48, 34)
    private val fangDialEdge = Color.rgb(3, 14, 10)
    private val fangLume = Color.rgb(74, 222, 128)

    private val arcBounds = RectF()
    private val glyphs = ArrayList<Glyph>()

    private var running = false
    private var lastFrameNanos = 0L
    private var animTime = 0f
    private var hourAngle = 0f
    private var minuteAngle = 0f
    private var secondAngle = 0f
    private var lastTimeText = ""
    private var lastSecond = -1L

    private var currentHour = 12
    private var currentMinute = 0
    private var crazyHourInitialized = false
    private var crazyHourTargetAngle = 0f
    private var crazyJumpFromAngle = 0f
    private var crazyJumpElapsed = 0f
    private var crazyJumping = false

    private var ballAngle = 0f
    private var casinoSpinning = false
    private var casinoSpinElapsed = 0f
    private var casinoSpinStartAngle = 0f
    private var casinoSpinTargetAngle = 0f
    private var casinoSpinTargetPocket = 0
    private var casinoResultMinute = -1
    private var casinoPocket = 0
    private var casinoOutcomeColor = casinoRed
    private val casinoSpinDuration = 2.4f

    private var magicFortune: String? = null
    private var magicRevealAt = 0L
    private var magicFortuneUntil = 0L

    private var lastAccelForce = 0f
    private var lastShakeAt = 0L
    private var sensorRegistered = false

    private fun dp(value: Float): Float = value * density

    private data class Glyph(
        var ch: String,
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var rotation: Float,
        var rotationSpeed: Float,
        var textSize: Float,
        var alpha: Float,
        var phase: Float,
        var life: Float,
        var bounces: Int,
        var filled: Boolean,
    )

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = false
        contentDescription = "Decorative clock"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimationState()
        updateSensorState()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        unregisterSensor()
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
        seedGlyphs(force = true)
    }

    private fun updateAnimationState() {
        val shouldRun = !previewMode &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            windowVisibility == VISIBLE
        if (shouldRun) startAnimating() else stopAnimating()
        updateSensorState()
    }

    private fun updateSensorState() {
        val shouldListen = !previewMode &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            windowVisibility == VISIBLE &&
            (mode == Mode.CASINO || mode == Mode.MAGIC)
        if (shouldListen) {
            if (!sensorRegistered) {
                accelerometer?.let {
                    sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
                    sensorRegistered = true
                }
            }
        } else {
            unregisterSensor()
        }
    }

    private fun unregisterSensor() {
        if (!sensorRegistered) return
        sensorManager?.unregisterListener(this)
        sensorRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        if (mode != Mode.CASINO && mode != Mode.MAGIC) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val force = sqrt(x * x + y * y + z * z)
        val delta = abs(force - lastAccelForce)
        lastAccelForce = force

        val now = SystemClock.elapsedRealtime()
        if (delta > 8.5f && force > 11f && now - lastShakeAt > 900L) {
            lastShakeAt = now
            when (mode) {
                Mode.CASINO -> startCasinoSpin()
                Mode.MAGIC -> revealFortune()
                else -> Unit
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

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

        // Analog and round clocks only need a tick per second; the playful modes get ~30 fps.
        val frameInterval = when (mode) {
            Mode.ANALOG, Mode.ROUND, Mode.RAIL, Mode.ROMAN, Mode.ASTRAL, Mode.VFD,
            Mode.ECLIPSE, Mode.WRIST, Mode.CUSHION, Mode.FANGS,
            -> 900_000_000L
            Mode.CRAZY_HOURS -> if (crazyJumping) 16_666_666L else 900_000_000L
            Mode.MAGIC -> if (magicFortune != null) 33_000_000L else 900_000_000L
            else -> 33_000_000L
        }
        if (frameTimeNanos - lastFrameNanos < frameInterval) {
            Choreographer.getInstance().postFrameCallback(this)
            return
        }

        val dt = ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.08f)
        lastFrameNanos = frameTimeNanos
        animTime += dt
        update(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun update(dt: Float) {
        val secondNow = System.currentTimeMillis() / 1000L
        if (secondNow != lastSecond) {
            lastSecond = secondNow
            val nowText = formatTime()
            if (nowText != lastTimeText) {
                lastTimeText = nowText
                if (mode == Mode.LATE) seedGlyphs(force = false, text = nowText)
            }
            if (mode == Mode.ANALOG || mode == Mode.CASINO ||
                mode == Mode.RAIL || mode == Mode.ROMAN || mode == Mode.ASTRAL ||
                mode == Mode.ECLIPSE || mode == Mode.CUSHION || mode == Mode.FANGS ||
                mode == Mode.CRAZY_HOURS
            ) updateAnalogAngles()
        }

        when (mode) {
            Mode.ANALOG, Mode.ROUND, Mode.CASINO, Mode.RAIL, Mode.ROMAN, Mode.ASTRAL,
            Mode.VFD, Mode.MAGIC, Mode.ECLIPSE, Mode.WRIST, Mode.CUSHION, Mode.FANGS,
            -> Unit

            Mode.CRAZY_HOURS -> updateCrazyJump(dt)

            Mode.SPINNING -> {
                hourAngle = wrap(hourAngle + dt * 42f)
                minuteAngle = wrap(minuteAngle - dt * 138f)
                secondAngle = wrap(secondAngle + dt * 232f)
            }

            Mode.LATE -> {
                hourAngle = wrap(hourAngle + dt * (30f + 9f * sin(animTime * 0.7f)))
                minuteAngle = wrap(minuteAngle - dt * (112f + 20f * sin(animTime * 0.9f + 1f)))
                secondAngle = wrap(secondAngle + dt * 190f)
            }
        }

        if (mode == Mode.LATE) updateGlyphs(dt)
        if (mode == Mode.CASINO) updateCasinoBall(dt)
        if (magicFortune != null && SystemClock.elapsedRealtime() >= magicFortuneUntil) {
            magicFortune = null
            invalidate()
        }
    }

    private fun updateAnalogAngles() {
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR) % 12
        val minute = calendar.get(Calendar.MINUTE)
        val second = calendar.get(Calendar.SECOND)
        currentMinute = minute

        if (mode == Mode.CRAZY_HOURS) {
            val hourLabel = if (hour == 0) 12 else hour
            currentHour = hourLabel
            val target = CrazyHoursDial.angleForHour(hourLabel)
            if (!crazyHourInitialized || previewMode) {
                crazyHourInitialized = true
                crazyHourTargetAngle = target
                crazyJumping = false
                hourAngle = target
            } else if (target != crazyHourTargetAngle) {
                crazyJumpFromAngle = hourAngle
                crazyHourTargetAngle = target
                crazyJumpElapsed = 0f
                crazyJumping = true
            } else if (!crazyJumping) {
                hourAngle = target
            }
        } else {
            hourAngle = (hour + minute / 60f) * 30f
        }

        minuteAngle = (minute + second / 60f) * 6f
        secondAngle = second * 6f

        if (mode == Mode.CASINO && !casinoSpinning && minute != casinoResultMinute) {
            casinoResultMinute = minute
            casinoPocket = minute % casinoNumbers.size
            casinoOutcomeColor = pocketColor(casinoPocket)
        }
    }

    private fun updateCrazyJump(dt: Float) {
        if (!crazyJumping) return
        crazyJumpElapsed += dt
        val progress = (crazyJumpElapsed / CRAZY_JUMP_DURATION).coerceIn(0f, 1f)
        val delta = (crazyHourTargetAngle - crazyJumpFromAngle + 360f) % 360f
        val t = progress - 1f
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val eased = 1f + c3 * t * t * t + c1 * t * t
        hourAngle = wrap(crazyJumpFromAngle + delta * eased)
        if (progress >= 1f) {
            crazyJumping = false
            hourAngle = crazyHourTargetAngle
        }
    }

    private fun casinoPocketAngle(): Float = -90f + casinoPocket * casinoSweep

    private fun pocketNumber(index: Int): Int =
        casinoNumbers[((index % casinoNumbers.size) + casinoNumbers.size) % casinoNumbers.size]

    private fun pocketColor(index: Int): Int {
        val number = pocketNumber(index)
        return when {
            number == 0 -> casinoGreen
            number in casinoReds -> casinoRed
            else -> casinoBlack
        }
    }

    private fun casinoOutcomeLabel(): String = when (casinoOutcomeColor) {
        casinoGreen -> "GREEN"
        casinoRed -> "RED"
        else -> "BLACK"
    }

    private fun startCasinoSpin() {
        if (mode != Mode.CASINO || casinoSpinning) return
        casinoSpinning = true
        casinoSpinElapsed = 0f
        casinoSpinStartAngle = ballAngle
        casinoSpinTargetPocket = random.nextInt(casinoNumbers.size)
        casinoSpinTargetAngle = -90f + casinoSpinTargetPocket * casinoSweep
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    fun spinRoulette() {
        if (mode != Mode.CASINO) return
        startCasinoSpin()
    }

    private fun revealFortune() {
        if (mode != Mode.MAGIC) return
        magicFortune = magicFortunes[random.nextInt(magicFortunes.size)]
        magicRevealAt = SystemClock.elapsedRealtime()
        magicFortuneUntil = magicRevealAt + 3800L
        lastFrameNanos = 0L
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    private fun updateCasinoBall(dt: Float) {
        if (casinoSpinning) {
            casinoSpinElapsed += dt
            val progress = (casinoSpinElapsed / casinoSpinDuration).coerceIn(0f, 1f)
            val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
            val travel = 360f * 4f + shortestDelta(casinoSpinStartAngle, casinoSpinTargetAngle)
            ballAngle = wrap(casinoSpinStartAngle + travel * eased)

            if (progress >= 1f) {
                casinoSpinning = false
                ballAngle = wrap(casinoSpinTargetAngle)
                casinoPocket = casinoSpinTargetPocket
                casinoOutcomeColor = pocketColor(casinoPocket)
                casinoResultMinute = Calendar.getInstance().get(Calendar.MINUTE)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
            }
        } else {
            val delta = shortestDelta(ballAngle, casinoPocketAngle())
            ballAngle = wrap(ballAngle + delta * (dt * 7f).coerceIn(0f, 1f))
        }
    }

    private fun shortestDelta(from: Float, to: Float): Float =
        (to - from + 540f) % 360f - 180f

    private fun updateGlyphs(dt: Float) {
        if (width == 0 || height == 0) return
        val unit = min(width, height).toFloat()
        val floor = height - dp(10f)

        for (glyph in glyphs) {
            if (gravityEnabled) {
                glyph.vy += unit * 1.05f * dt
                glyph.vx *= (1f - 0.6f * dt).coerceAtLeast(0f)
                glyph.x += glyph.vx * dt
                glyph.y += glyph.vy * dt
                glyph.rotation += glyph.rotationSpeed * dt
                glyph.life += dt

                val side = glyph.textSize * 0.45f
                if (glyph.x < side) {
                    glyph.x = side
                    glyph.vx = abs(glyph.vx) * 0.6f
                } else if (glyph.x > width - side) {
                    glyph.x = width - side
                    glyph.vx = -abs(glyph.vx) * 0.6f
                }

                if (glyph.y > floor) {
                    glyph.y = floor
                    if (abs(glyph.vy) > unit * 0.18f && glyph.bounces < 4) {
                        glyph.vy = -glyph.vy * 0.42f
                        glyph.vx *= 0.72f
                        glyph.bounces++
                    } else {
                        glyph.vy = 0f
                        glyph.alpha -= dt * 0.55f
                    }
                }

                if (glyph.y < -glyph.textSize * 1.2f) {
                    glyph.y = -glyph.textSize * (1.2f + random.nextFloat())
                }

                if (glyph.life > 10f || glyph.alpha < 0.04f) {
                    respawnGlyph(glyph, above = true)
                }
            } else {
                // Gravity off: the digits drift upward and sway like they forgot how time works.
                glyph.vy += (-unit * 0.045f - glyph.vy) * dt * 1.4f
                glyph.vx += (sin(animTime * 0.9f + glyph.phase) * unit * 0.055f - glyph.vx) * dt
                glyph.x += glyph.vx * dt
                glyph.y += glyph.vy * dt
                glyph.rotation += glyph.rotationSpeed * dt * 0.35f
                glyph.life += dt

                if (glyph.y < -glyph.textSize) {
                    glyph.y = height + glyph.textSize * (0.4f + random.nextFloat())
                    glyph.x = dp(16f) + random.nextFloat() * (width - dp(32f))
                }
                if (glyph.x < -glyph.textSize) glyph.x = width + glyph.textSize
                if (glyph.x > width + glyph.textSize) glyph.x = -glyph.textSize

                if (glyph.life > 14f) respawnGlyph(glyph, above = false)
            }
        }
    }

    private fun seedGlyphs(force: Boolean, text: String = formatTime()) {
        if (width == 0 || height == 0) return
        if (mode != Mode.LATE) {
            glyphs.clear()
            return
        }

        lastTimeText = text
        if (!force && text.length == glyphs.size && glyphs.isNotEmpty()) {
            text.forEachIndexed { index, ch -> glyphs[index].ch = ch.toString() }
            return
        }

        glyphs.clear()
        text.forEach { ch ->
            val glyph = Glyph(
                ch = ch.toString(),
                x = 0f,
                y = 0f,
                vx = 0f,
                vy = 0f,
                rotation = 0f,
                rotationSpeed = 0f,
                textSize = 0f,
                alpha = 0f,
                phase = 0f,
                life = 0f,
                bounces = 0,
                filled = true,
            )
            respawnGlyph(glyph, above = true)
            if (gravityEnabled) {
                glyph.y -= random.nextFloat() * height * 0.9f
            } else {
                glyph.y = random.nextFloat() * height
            }
            glyphs.add(glyph)
        }
    }

    private fun respawnGlyph(glyph: Glyph, above: Boolean) {
        val base = min(width, height) * 0.22f * sizeScale
        glyph.ch = lastTimeText.randomChar()
        glyph.textSize = base * (0.55f + random.nextFloat() * 0.85f)
        glyph.x = dp(16f) + random.nextFloat() * (width - dp(32f)).coerceAtLeast(1f)
        glyph.y = if (above) {
            -glyph.textSize * (0.4f + random.nextFloat() * 1.6f)
        } else {
            height + glyph.textSize * random.nextFloat()
        }
        glyph.vy = if (gravityEnabled) {
            -base * random.nextFloat() * 0.1f
        } else {
            -base * (0.12f + random.nextFloat() * 0.2f)
        }
        glyph.vx = (random.nextFloat() - 0.5f) * base * 0.35f
        glyph.rotation = (random.nextFloat() - 0.5f) * 34f
        glyph.rotationSpeed = (random.nextFloat() - 0.5f) * 18f
        glyph.alpha = 0.18f + random.nextFloat() * 0.55f
        glyph.phase = random.nextFloat() * 6.283f
        glyph.life = 0f
        glyph.bounces = 0
        glyph.filled = random.nextFloat() > 0.28f
    }

    private fun String.randomChar(): String {
        if (isEmpty()) return "0"
        return this[random.nextInt(length)].toString()
    }

    private fun formatTime(): String {
        val is24 = DateFormat.is24HourFormat(context)
        val pattern = when {
            is24 && showSeconds -> "HH:mm:ss"
            is24 -> "HH:mm"
            showSeconds -> "h:mm:ss"
            else -> "h:mm"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
    }

    private fun fitText(paint: Paint, text: String, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return if (end == 0) "" else text.substring(0, end).trimEnd() + ellipsis
    }

    private fun wrap(angle: Float): Float {
        val wrapped = angle % 360f
        return if (wrapped < 0f) wrapped + 360f else wrapped
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (mode == Mode.CASINO) {
            drawCasino(canvas)
            return
        }
        if (mode == Mode.ROUND) {
            drawRoundDigital(canvas)
            return
        }
        if (mode == Mode.RAIL) {
            drawRailway(canvas)
            return
        }
        if (mode == Mode.ROMAN) {
            drawRoman(canvas)
            return
        }
        if (mode == Mode.ASTRAL) {
            drawAstral(canvas)
            return
        }
        if (mode == Mode.VFD) {
            drawVfd(canvas)
            return
        }
        if (mode == Mode.MAGIC) {
            drawMagicBall(canvas)
            return
        }
        if (mode == Mode.ECLIPSE) {
            drawEclipse(canvas)
            return
        }
        if (mode == Mode.WRIST) {
            drawWrist(canvas)
            return
        }
        if (mode == Mode.CUSHION) {
            drawCushion(canvas)
            return
        }
        if (mode == Mode.FANGS) {
            drawFangs(canvas)
            return
        }
        if (mode == Mode.CRAZY_HOURS) {
            drawCrazyHours(canvas)
            return
        }

        if (mode == Mode.LATE) drawGlyphs(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = (min(width, height) * 0.3f * sizeScale)
            .coerceAtMost(min(width, height) * 0.44f)
            .coerceAtLeast(dp(28f))

        ringPaint.color = accentColor
        ringPaint.alpha = 58
        ringPaint.strokeWidth = dp(1.2f)
        canvas.drawCircle(cx, cy, radius, ringPaint)

        tickPaint.style = Paint.Style.FILL
        tickPaint.color = accentColor
        tickPaint.alpha = 110
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val tickRadius = if (i % 3 == 0) dp(2.1f) else dp(1.3f)
            val tx = cx + cos(angle).toFloat() * radius
            val ty = cy + sin(angle).toFloat() * radius
            canvas.drawCircle(tx, ty, tickRadius, tickPaint)
        }

        if (mode != Mode.ANALOG) {
            arcPaint.color = accentColor
            arcPaint.alpha = 170
            arcPaint.strokeWidth = dp(2.2f)
            arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(arcBounds, animTime * 64f, 54f, false, arcPaint)
        }

        handPaint.color = accentColor
        handPaint.alpha = 235
        handPaint.strokeWidth = dp(4.6f)
        drawHand(canvas, cx, cy, hourAngle, radius * 0.52f, handPaint)
        handPaint.strokeWidth = dp(2.9f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.82f, handPaint)

        if (mode == Mode.ANALOG) {
            handPaint.alpha = 120
            handPaint.strokeWidth = dp(1.3f)
            drawHand(canvas, cx, cy, secondAngle, radius * 0.9f, handPaint)
        }

        centerPaint.color = accentColor
        centerPaint.alpha = 240
        canvas.drawCircle(cx, cy, dp(3.4f), centerPaint)
        ringPaint.color = accentColor
        ringPaint.alpha = 140
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, dp(6.2f), ringPaint)
    }

    private fun drawCasino(canvas: Canvas) {
        tinyPaint.textAlign = Paint.Align.CENTER
        val cx = width / 2f
        val cy = height / 2f
        val radius = (min(width, height) * 0.30f * sizeScale)
            .coerceAtMost(min(width, height) * 0.44f)
            .coerceAtLeast(dp(28f))
        val thickness = radius * 0.30f
        val midRadius = radius - thickness / 2f
        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)

        arcPaint.style = Paint.Style.STROKE
        arcPaint.strokeCap = Paint.Cap.BUTT
        arcPaint.strokeWidth = thickness
        arcPaint.alpha = 255
        val gap = 0.38f
        for (i in casinoNumbers.indices) {
            arcPaint.color = pocketColor(i)
            val start = -90f + i * casinoSweep - (casinoSweep - gap) / 2f
            canvas.drawArc(arcBounds, start, casinoSweep - gap, false, arcPaint)
        }

        if (!previewMode) {
            pocketPaint.typeface = clockTypeface
            pocketPaint.textSize = (radius * 0.105f).coerceIn(dp(4.2f), dp(8f))
            pocketPaint.color = casinoCream
            val pocketFm = pocketPaint.fontMetrics
            val pocketOffset = -(pocketFm.ascent + pocketFm.descent) / 2f
            for (i in casinoNumbers.indices) {
                canvas.save()
                canvas.rotate(i * casinoSweep, cx, cy)
                canvas.drawText(
                    pocketNumber(i).toString(),
                    cx,
                    cy - midRadius + pocketOffset,
                    pocketPaint,
                )
                canvas.restore()
            }
        }

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = casinoCream
        ringPaint.alpha = 210
        ringPaint.strokeWidth = dp(1.6f)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        ringPaint.alpha = 110
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, radius - thickness, ringPaint)

        val ballRad = Math.toRadians(ballAngle.toDouble())
        val ballRadius = radius - thickness * 0.22f
        val bx = cx + cos(ballRad).toFloat() * ballRadius
        val by = cy + sin(ballRad).toFloat() * ballRadius
        val pulse = if (casinoSpinning) 1f + 0.14f * sin(animTime * 12f) else 1f
        ballPaint.color = ballBlue
        ballPaint.alpha = 42
        canvas.drawCircle(bx, by, dp(8f) * pulse, ballPaint)
        ballPaint.alpha = 255
        canvas.drawCircle(bx, by, dp(4.2f), ballPaint)
        ballPaint.color = ballGreen
        canvas.drawCircle(bx, by, dp(2.2f), ballPaint)
        ballPaint.color = Color.WHITE
        ballPaint.alpha = 150
        canvas.drawCircle(bx - dp(1.1f), by - dp(1.2f), dp(0.9f), ballPaint)

        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = casinoCream
        handPaint.alpha = 240
        handPaint.strokeWidth = dp(4.2f)
        drawHand(canvas, cx, cy, hourAngle, radius * 0.44f, handPaint)
        handPaint.strokeWidth = dp(2.6f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.68f, handPaint)
        handPaint.color = casinoRed
        handPaint.strokeWidth = dp(1.6f)
        drawHand(canvas, cx, cy, secondAngle, radius * 0.78f, handPaint)

        centerPaint.color = casinoRed
        centerPaint.alpha = 255
        canvas.drawCircle(cx, cy, dp(4.2f), centerPaint)
        ringPaint.color = casinoCream
        ringPaint.alpha = 220
        ringPaint.strokeWidth = dp(1.2f)
        canvas.drawCircle(cx, cy, dp(6.4f), ringPaint)

        if (!previewMode) {
            tinyPaint.typeface = clockTypeface
            tinyPaint.alpha = 150
            tinyPaint.color = casinoCream
            tinyPaint.textSize = dp(7.5f)
            canvas.drawText("WHAT TIME IS IT?", cx, height - dp(19f), tinyPaint)
            tinyPaint.alpha = 255
            tinyPaint.color = when {
                casinoSpinning -> casinoCream
                casinoOutcomeColor == casinoBlack -> casinoCream
                casinoOutcomeColor == casinoGreen -> casinoGreenText
                else -> casinoRedText
            }
            tinyPaint.textSize = dp(11f)
            canvas.drawText(
                if (casinoSpinning) "SPINNING" else casinoOutcomeLabel(),
                cx,
                height - dp(5f),
                tinyPaint,
            )
        }
    }

    private fun drawRoundDigital(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (min(width, height) * 0.30f * sizeScale)
            .coerceAtMost(min(width, height) * 0.44f)
            .coerceAtLeast(dp(28f))
        val thickness = (radius * 0.06f).coerceAtLeast(dp(3f))
        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius)

        arcPaint.style = Paint.Style.STROKE
        arcPaint.strokeCap = Paint.Cap.BUTT
        arcPaint.strokeWidth = thickness
        arcPaint.alpha = 255
        for (i in 0 until 12) {
            arcPaint.color = pocketColor(i)
            canvas.drawArc(arcBounds, -90f + i * 30f - 14.2f, 28.4f, false, arcPaint)
        }

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = casinoCream
        ringPaint.alpha = 120
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, radius - thickness - dp(3f), ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = casinoCream
        tickPaint.alpha = 80
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6 - 90).toDouble())
            val start = radius - dp(10f)
            val end = if (i % 5 == 0) radius - dp(5f) else radius - dp(7f)
            val x1 = cx + cos(angle).toFloat() * start
            val y1 = cy + sin(angle).toFloat() * start
            val x2 = cx + cos(angle).toFloat() * end
            val y2 = cy + sin(angle).toFloat() * end
            canvas.drawLine(x1, y1, x2, y2, tickPaint)
        }

        val time = formatTime()
        val textSize = radius * when {
            time.length >= 8 -> 0.30f
            time.length >= 5 -> 0.43f
            else -> 0.54f
        }
        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.textSize = textSize
        digitPaint.color = casinoCream
        digitPaint.alpha = 255
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        val fm = digitPaint.fontMetrics
        canvas.drawText(time, cx, cy - (fm.ascent + fm.descent) / 2f, digitPaint)
    }

    private fun drawMagicBall(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (min(width, height) * 0.30f * sizeScale)
            .coerceAtMost(min(width, height) * 0.43f)
            .coerceAtLeast(dp(32f))
        val bob = sin(animTime * 1.6f) * dp(1.2f)
        val by = cy + bob

        ballPaint.color = magicBlue
        ballPaint.alpha = 26
        canvas.drawCircle(cx, by, radius * 1.04f, ballPaint)
        ballPaint.color = magicBody
        ballPaint.alpha = 255
        canvas.drawCircle(cx, by, radius, ballPaint)
        ballPaint.color = Color.WHITE
        ballPaint.alpha = 14
        canvas.drawCircle(cx - radius * 0.3f, by - radius * 0.34f, radius * 0.55f, ballPaint)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = magicBlue
        ringPaint.alpha = 120
        ringPaint.strokeWidth = dp(1.4f)
        canvas.drawCircle(cx, by, radius, ringPaint)
        ringPaint.color = magicGreen
        ringPaint.alpha = 55
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawCircle(cx, by, radius * 0.965f, ringPaint)

        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        digitPaint.color = accentColor
        digitPaint.alpha = 82
        digitPaint.textSize = radius * 0.22f
        val eightFm = digitPaint.fontMetrics
        canvas.drawText(
            "8",
            cx,
            by - radius * 0.58f - (eightFm.ascent + eightFm.descent) / 2f,
            digitPaint,
        )

        val reveal = if (magicFortune != null) {
            ((SystemClock.elapsedRealtime() - magicRevealAt) / 260f).coerceIn(0f, 1f)
        } else {
            1f
        }
        val eased = 1f - (1f - reveal) * (1f - reveal) * (1f - reveal)
        canvas.save()
        canvas.scale(0.9f + 0.1f * eased, 0.9f + 0.1f * eased, cx, by)

        val windowWidth = radius * 1.34f
        val windowHeight = radius * 0.64f
        val window = RectF(
            cx - windowWidth / 2f,
            by - windowHeight / 2f,
            cx + windowWidth / 2f,
            by + windowHeight / 2f,
        )
        ballPaint.color = casinoCream
        ballPaint.alpha = 255
        canvas.drawRoundRect(window, dp(8f), dp(8f), ballPaint)
        ringPaint.color = magicGreen
        ringPaint.alpha = 100
        ringPaint.strokeWidth = dp(1f)
        canvas.drawRoundRect(window, dp(8f), dp(8f), ringPaint)

        val fortune = magicFortune
        if (fortune == null) {
            val time = formatTime()
            digitPaint.color = magicInk
            digitPaint.alpha = 255
            digitPaint.textSize = (radius * 0.38f).coerceIn(dp(12f), dp(32f))
            val maxWidth = windowWidth - dp(16f)
            if (digitPaint.measureText(time) > maxWidth) {
                digitPaint.textSize *= maxWidth / digitPaint.measureText(time)
            }
            val timeFm = digitPaint.fontMetrics
            canvas.drawText(time, cx, by - (timeFm.ascent + timeFm.descent) / 2f, digitPaint)
        } else {
            drawFortuneText(canvas, fortune, cx, by, windowWidth - dp(16f), windowHeight - dp(9f))
        }
        canvas.restore()

        tinyPaint.typeface = clockTypeface
        tinyPaint.textAlign = Paint.Align.CENTER
        tinyPaint.color = accentColor
        tinyPaint.alpha = 92
        tinyPaint.textSize = dp(7f)
        canvas.drawText(
            if (magicFortune == null) "SHAKE FOR A FORTUNE" else "ASK AGAIN",
            cx,
            by + radius * 0.79f,
            tinyPaint,
        )
    }

    private fun drawFortuneText(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        maxWidth: Float,
        maxHeight: Float,
    ) {
        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.color = magicInk
        digitPaint.alpha = 255
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f

        digitPaint.textSize = (maxHeight * 0.5f).coerceIn(dp(7f), dp(15f))
        if (digitPaint.measureText(text) <= maxWidth) {
            val fm = digitPaint.fontMetrics
            canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, digitPaint)
            return
        }

        val words = text.split(" ")
        if (words.size < 2) {
            digitPaint.textSize = maxHeight * 0.4f
            val width = digitPaint.measureText(text)
            if (width > maxWidth) digitPaint.textSize *= maxWidth / width
            val fm = digitPaint.fontMetrics
            canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, digitPaint)
            return
        }

        val split = words.size / 2
        val line1 = words.take(split).joinToString(" ")
        val line2 = words.drop(split).joinToString(" ")
        digitPaint.textSize = (maxHeight * 0.34f).coerceIn(dp(6f), dp(11f))
        val widest = maxOf(digitPaint.measureText(line1), digitPaint.measureText(line2))
        if (widest > maxWidth) digitPaint.textSize *= maxWidth / widest
        val fm = digitPaint.fontMetrics
        val lineHeight = -(fm.ascent + fm.descent)
        canvas.drawText(line1, cx, cy - lineHeight * 0.55f, digitPaint)
        canvas.drawText(line2, cx, cy + lineHeight * 0.55f, digitPaint)
    }

    private fun drawRailway(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = clockRadius()

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = accentColor
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6 - 90).toDouble())
            val inner = radius - if (i % 5 == 0) dp(6f) else dp(3f)
            tickPaint.alpha = if (i % 5 == 0) 170 else 70
            tickPaint.strokeWidth = if (i % 5 == 0) dp(1.4f) else dp(0.7f)
            canvas.drawLine(
                cx + cos(angle).toFloat() * inner,
                cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * radius,
                cy + sin(angle).toFloat() * radius,
                tickPaint,
            )
        }

        tickPaint.strokeWidth = dp(4.2f)
        tickPaint.strokeCap = Paint.Cap.ROUND
        tickPaint.alpha = 220
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val start = radius * 0.74f
            val end = radius * 0.88f
            canvas.drawLine(
                cx + cos(angle).toFloat() * start,
                cy + sin(angle).toFloat() * start,
                cx + cos(angle).toFloat() * end,
                cy + sin(angle).toFloat() * end,
                tickPaint,
            )
        }

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = accentColor
        ringPaint.alpha = 70
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, radius * 0.96f, ringPaint)
        ringPaint.alpha = 32
        canvas.drawCircle(cx, cy, radius * 0.64f, ringPaint)

        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = accentColor
        handPaint.alpha = 240
        handPaint.strokeWidth = dp(5f)
        drawHand(canvas, cx, cy, hourAngle, radius * 0.48f, handPaint)
        handPaint.strokeWidth = dp(2.9f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.78f, handPaint)

        val red = Color.rgb(229, 57, 53)
        val secondRad = Math.toRadians((secondAngle - 90).toDouble())
        handPaint.color = red
        handPaint.alpha = 255
        handPaint.strokeWidth = dp(1.6f)
        canvas.drawLine(
            cx - cos(secondRad).toFloat() * radius * 0.18f,
            cy - sin(secondRad).toFloat() * radius * 0.18f,
            cx + cos(secondRad).toFloat() * radius * 0.9f,
            cy + sin(secondRad).toFloat() * radius * 0.9f,
            handPaint,
        )
        ringPaint.color = red
        ringPaint.alpha = 255
        ringPaint.strokeWidth = dp(1.5f)
        canvas.drawCircle(
            cx + cos(secondRad).toFloat() * radius * 0.74f,
            cy + sin(secondRad).toFloat() * radius * 0.74f,
            dp(3.2f),
            ringPaint,
        )

        centerPaint.color = red
        centerPaint.alpha = 255
        canvas.drawCircle(cx, cy, dp(3.2f), centerPaint)
        ringPaint.color = accentColor
        ringPaint.alpha = 210
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawCircle(cx, cy, dp(5.4f), ringPaint)
    }

    private fun drawRoman(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = clockRadius()

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = accentColor
        ringPaint.alpha = 76
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        ringPaint.alpha = 30
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawCircle(cx, cy, radius * 0.9f, ringPaint)
        canvas.drawCircle(cx, cy, radius * 0.56f, ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = accentColor
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6 - 90).toDouble())
            val start = radius * 0.91f
            val end = if (i % 5 == 0) radius * 0.85f else radius * 0.89f
            tickPaint.alpha = if (i % 5 == 0) 150 else 62
            tickPaint.strokeWidth = if (i % 5 == 0) dp(1.2f) else dp(0.6f)
            canvas.drawLine(
                cx + cos(angle).toFloat() * start,
                cy + sin(angle).toFloat() * start,
                cx + cos(angle).toFloat() * end,
                cy + sin(angle).toFloat() * end,
                tickPaint,
            )
        }

        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.textSize = (radius * 0.13f).coerceIn(dp(6f), dp(15f))
        digitPaint.color = accentColor
        digitPaint.alpha = 225
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        val numeralFm = digitPaint.fontMetrics
        val numeralOffset = -(numeralFm.ascent + numeralFm.descent) / 2f
        for (i in romanNumerals.indices) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val tx = cx + cos(angle).toFloat() * radius * 0.75f
            val ty = cy + sin(angle).toFloat() * radius * 0.75f + numeralOffset
            canvas.drawText(romanNumerals[i], tx, ty, digitPaint)
        }

        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = accentColor
        handPaint.alpha = 245
        handPaint.strokeWidth = dp(3.8f)
        drawHand(canvas, cx, cy, hourAngle, radius * 0.42f, handPaint)
        handPaint.strokeWidth = dp(2.2f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.65f, handPaint)

        val minuteRad = Math.toRadians((minuteAngle - 90).toDouble())
        ringPaint.color = accentColor
        ringPaint.alpha = 220
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(
            cx + cos(minuteRad).toFloat() * radius * 0.6f,
            cy + sin(minuteRad).toFloat() * radius * 0.6f,
            dp(2.1f),
            ringPaint,
        )

        val sx = cx
        val sy = cy + radius * 0.52f
        val sr = radius * 0.14f
        ringPaint.color = accentColor
        ringPaint.alpha = 120
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(sx, sy, sr, ringPaint)
        tickPaint.color = accentColor
        tickPaint.alpha = 100
        tickPaint.strokeWidth = dp(0.7f)
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val start = sr * 0.82f
            val end = sr
            canvas.drawLine(
                sx + cos(angle).toFloat() * start,
                sy + sin(angle).toFloat() * start,
                sx + cos(angle).toFloat() * end,
                sy + sin(angle).toFloat() * end,
                tickPaint,
            )
        }
        val secondRad = Math.toRadians((secondAngle - 90).toDouble())
        handPaint.color = accentColor
        handPaint.alpha = 235
        handPaint.strokeWidth = dp(1.2f)
        canvas.drawLine(
            sx,
            sy,
            sx + cos(secondRad).toFloat() * sr * 0.76f,
            sy + sin(secondRad).toFloat() * sr * 0.76f,
            handPaint,
        )
        centerPaint.color = accentColor
        centerPaint.alpha = 240
        canvas.drawCircle(sx, sy, dp(1.5f), centerPaint)

        centerPaint.color = accentColor
        centerPaint.alpha = 240
        canvas.drawCircle(cx, cy, dp(3.2f), centerPaint)
        ringPaint.color = accentColor
        ringPaint.alpha = 170
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, dp(5.4f), ringPaint)
    }

    private fun drawAstral(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = clockRadius()

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = accentColor
        ringPaint.alpha = 82
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        ringPaint.alpha = 34
        canvas.drawCircle(cx, cy, radius * 0.82f, ringPaint)

        tickPaint.style = Paint.Style.FILL
        tickPaint.color = accentColor
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val rr = radius * 0.9f
            tickPaint.alpha = if (i % 3 == 0) 210 else 105
            canvas.drawCircle(
                cx + cos(angle).toFloat() * rr,
                cy + sin(angle).toFloat() * rr,
                if (i % 3 == 0) dp(2.1f) else dp(1.2f),
                tickPaint,
            )
        }

        ringPaint.color = accentColor
        ringPaint.alpha = 44
        ringPaint.strokeWidth = dp(1f)
        canvas.drawPath(
            buildStarPath(cx, cy, radius * 0.72f, radius * 0.42f, 12, 0f),
            ringPaint,
        )
        ringPaint.alpha = 24
        canvas.drawPath(
            buildStarPath(cx, cy, radius * 0.62f, radius * 0.38f, 12, 15f),
            ringPaint,
        )

        val sunRad = Math.toRadians((hourAngle - 90).toDouble())
        val sunX = cx + cos(sunRad).toFloat() * radius * 0.88f
        val sunY = cy + sin(sunRad).toFloat() * radius * 0.88f
        ballPaint.color = accentColor
        ballPaint.alpha = 255
        canvas.drawCircle(sunX, sunY, dp(2.6f), ballPaint)
        tickPaint.style = Paint.Style.STROKE
        tickPaint.color = accentColor
        tickPaint.alpha = 220
        tickPaint.strokeWidth = dp(0.9f)
        for (i in 0 until 4) {
            val ray = sunRad + i * Math.PI / 2.0
            canvas.drawLine(
                sunX + cos(ray).toFloat() * dp(4f),
                sunY + sin(ray).toFloat() * dp(4f),
                sunX + cos(ray).toFloat() * dp(6.4f),
                sunY + sin(ray).toFloat() * dp(6.4f),
                tickPaint,
            )
        }
        val moonRad = sunRad + Math.PI
        val moonX = cx + cos(moonRad).toFloat() * radius * 0.88f
        val moonY = cy + sin(moonRad).toFloat() * radius * 0.88f
        ballPaint.color = accentColor
        ballPaint.alpha = 110
        canvas.drawCircle(moonX, moonY, dp(2.1f), ballPaint)

        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = accentColor
        handPaint.alpha = 230
        handPaint.strokeWidth = dp(3.2f)
        drawHand(canvas, cx, cy, hourAngle, radius * 0.44f, handPaint)
        handPaint.strokeWidth = dp(1.9f)
        drawHand(canvas, cx, cy, minuteAngle, radius * 0.68f, handPaint)
        handPaint.alpha = 150
        handPaint.strokeWidth = dp(0.9f)
        drawHand(canvas, cx, cy, secondAngle, radius * 0.86f, handPaint)

        centerPaint.color = accentColor
        centerPaint.alpha = 240
        canvas.drawCircle(cx, cy, dp(2.6f), centerPaint)
        ringPaint.color = accentColor
        ringPaint.alpha = 150
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, dp(5.2f), ringPaint)
    }

    private fun buildStarPath(
        cx: Float,
        cy: Float,
        outer: Float,
        inner: Float,
        points: Int,
        rotation: Float,
    ): Path {
        val path = Path()
        val total = points * 2
        for (i in 0 until total) {
            val r = if (i % 2 == 0) outer else inner
            val angle = Math.toRadians((i * 360.0 / total - 90.0 + rotation))
            val x = cx + cos(angle).toFloat() * r
            val y = cy + sin(angle).toFloat() * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun drawVfd(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val time = formatTime()
        val is24 = DateFormat.is24HourFormat(context)
        val ampm = if (is24) "" else SimpleDateFormat("a", Locale.getDefault()).format(Date())

        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.textSize = (min(width, height) * 0.21f * sizeScale)
            .coerceIn(dp(16f), dp(64f))
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        val textWidth = digitPaint.measureText(time)
        val boxWidth = (textWidth + dp(30f)).coerceAtMost(width - dp(12f))
        val boxHeight = (digitPaint.textSize * 1.7f).coerceAtMost(height - dp(10f))
        val box = RectF(
            cx - boxWidth / 2f,
            cy - boxHeight / 2f,
            cx + boxWidth / 2f,
            cy + boxHeight / 2f,
        )

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = accentColor
        ringPaint.alpha = 80
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawRoundRect(box, dp(5f), dp(5f), ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = accentColor
        tickPaint.alpha = 12
        tickPaint.strokeWidth = dp(0.7f)
        var scanY = box.top + dp(5f)
        while (scanY < box.bottom - dp(4f)) {
            canvas.drawLine(box.left + dp(4f), scanY, box.right - dp(4f), scanY, tickPaint)
            scanY += dp(3f)
        }

        tickPaint.alpha = 120
        tickPaint.strokeWidth = dp(1.2f)
        val corner = dp(6f)
        for ((x, y, dx, dy) in listOf(
            Quad(box.left, box.top, 1f, 1f),
            Quad(box.right, box.top, -1f, 1f),
            Quad(box.left, box.bottom, 1f, -1f),
            Quad(box.right, box.bottom, -1f, -1f),
        )) {
            canvas.drawLine(x, y, x + corner * dx, y, tickPaint)
            canvas.drawLine(x, y, x, y + corner * dy, tickPaint)
        }

        val fm = digitPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        digitPaint.style = Paint.Style.STROKE
        digitPaint.strokeWidth = dp(2.2f)
        digitPaint.color = accentColor
        digitPaint.alpha = 34
        canvas.drawText(time, cx, baseline, digitPaint)
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        digitPaint.alpha = 255
        canvas.drawText(time, cx, baseline, digitPaint)

        tinyPaint.typeface = clockTypeface
        tinyPaint.textAlign = Paint.Align.LEFT
        tinyPaint.textSize = dp(7f)
        tinyPaint.color = accentColor
        tinyPaint.alpha = 110
        canvas.drawText("VFD", box.left + dp(8f), box.top + dp(11f), tinyPaint)
        if (ampm.isNotEmpty()) {
            tinyPaint.textAlign = Paint.Align.RIGHT
            tinyPaint.alpha = 170
            tinyPaint.textSize = dp(8f)
            canvas.drawText(ampm.uppercase(Locale.getDefault()), box.right - dp(8f), box.top + dp(12f), tinyPaint)
        }
    }

    private fun drawEclipse(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = clockRadius()

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = eclipseInk
        ballPaint.alpha = 116
        canvas.drawCircle(cx, cy, radius * 1.03f, ballPaint)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeCap = Paint.Cap.BUTT
        ringPaint.color = eclipseCream
        ringPaint.alpha = 95
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawCircle(cx, cy, radius * 0.98f, ringPaint)
        ringPaint.alpha = 40
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawCircle(cx, cy, radius * 0.56f, ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = eclipseCream
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            tickPaint.alpha = if (i % 3 == 0) 195 else 82
            tickPaint.strokeWidth = if (i % 3 == 0) dp(1.4f) else dp(0.8f)
            val start = radius * 0.88f
            val end = radius * if (i % 3 == 0) 0.97f else 0.94f
            canvas.drawLine(
                cx + cos(angle).toFloat() * start,
                cy + sin(angle).toFloat() * start,
                cx + cos(angle).toFloat() * end,
                cy + sin(angle).toFloat() * end,
                tickPaint,
            )
        }

        val orbit = radius * 0.56f
        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = eclipseCream
        handPaint.alpha = 28
        handPaint.strokeWidth = dp(0.9f)
        drawHand(canvas, cx, cy, hourAngle, orbit, handPaint)
        drawHand(canvas, cx, cy, minuteAngle, orbit, handPaint)

        val sunRad = Math.toRadians((hourAngle - 90).toDouble())
        val sunX = cx + cos(sunRad).toFloat() * orbit
        val sunY = cy + sin(sunRad).toFloat() * orbit
        ballPaint.color = eclipseGold
        ballPaint.alpha = 38
        canvas.drawCircle(sunX, sunY, radius * 0.31f, ballPaint)
        ballPaint.alpha = 255
        canvas.drawCircle(sunX, sunY, radius * 0.225f, ballPaint)
        tickPaint.style = Paint.Style.FILL
        tickPaint.color = eclipseCream
        tickPaint.alpha = 78
        canvas.drawCircle(
            sunX - radius * 0.072f,
            sunY - radius * 0.072f,
            radius * 0.052f,
            tickPaint,
        )

        val moonRad = Math.toRadians((minuteAngle - 90).toDouble())
        val moonX = cx + cos(moonRad).toFloat() * orbit
        val moonY = cy + sin(moonRad).toFloat() * orbit
        pocketPaint.style = Paint.Style.FILL
        pocketPaint.color = eclipseInk
        pocketPaint.alpha = 252
        canvas.drawCircle(moonX, moonY, radius * 0.235f, pocketPaint)
        pocketPaint.style = Paint.Style.STROKE
        pocketPaint.color = eclipseCream
        pocketPaint.alpha = 225
        pocketPaint.strokeWidth = radius * 0.033f
        canvas.drawCircle(moonX, moonY, radius * 0.238f, pocketPaint)

        centerPaint.color = eclipseCream
        centerPaint.alpha = 170
        canvas.drawCircle(cx, cy, dp(1.8f), centerPaint)
    }

    private fun drawWrist(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val shortSide = min(width, height)
        val caseWidth = (shortSide * 0.84f * sizeScale)
            .coerceAtMost(width * 0.94f)
            .coerceAtMost(height * 0.94f)
            .coerceAtLeast(dp(56f))
        val caseHeight = (caseWidth * 1.06f).coerceAtMost(height * 0.96f)
        val caseRect = RectF(
            cx - caseWidth / 2f,
            cy - caseHeight / 2f,
            cx + caseWidth / 2f,
            cy + caseHeight / 2f,
        )
        val caseRadius = caseWidth * 0.15f

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = wristCase
        ballPaint.alpha = 255
        canvas.drawRoundRect(caseRect, caseRadius, caseRadius, ballPaint)
        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = wristSilver
        ringPaint.alpha = 170
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawRoundRect(caseRect, caseRadius, caseRadius, ringPaint)

        val buttonW = caseWidth * 0.035f
        val buttonH = caseHeight * 0.075f
        ballPaint.color = wristSilver
        ballPaint.alpha = 245
        val topButton = RectF(
            caseRect.right - dp(1f),
            cy - caseHeight * 0.24f,
            caseRect.right + buttonW,
            cy - caseHeight * 0.24f + buttonH,
        )
        val bottomButton = RectF(
            caseRect.right - dp(1f),
            cy + caseHeight * 0.10f,
            caseRect.right + buttonW,
            cy + caseHeight * 0.10f + buttonH,
        )
        canvas.drawRoundRect(topButton, buttonW * 0.4f, buttonW * 0.4f, ballPaint)
        canvas.drawRoundRect(bottomButton, buttonW * 0.4f, buttonW * 0.4f, ballPaint)

        val inset = caseWidth * 0.075f
        val lcd = RectF(
            caseRect.left + inset,
            caseRect.top + inset * 1.35f,
            caseRect.right - inset,
            caseRect.bottom - inset * 1.35f,
        )
        ballPaint.color = wristLcd
        ballPaint.alpha = 255
        canvas.drawRoundRect(lcd, dp(2.6f), dp(2.6f), ballPaint)
        ringPaint.color = wristInk
        ringPaint.alpha = 80
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawRoundRect(lcd, dp(2.6f), dp(2.6f), ringPaint)

        val save = canvas.save()
        canvas.clipRect(lcd)

        val small = (lcd.height() * 0.072f).coerceAtLeast(dp(4.4f))
        tinyPaint.typeface = clockTypeface
        tinyPaint.style = Paint.Style.FILL
        tinyPaint.color = wristInk
        tinyPaint.alpha = 215
        tinyPaint.textSize = small
        tinyPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("CASIO", lcd.left + lcd.width() * 0.06f, lcd.top + lcd.height() * 0.16f, tinyPaint)
        tinyPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("iPod", lcd.right - lcd.width() * 0.06f, lcd.top + lcd.height() * 0.16f, tinyPaint)

        val batteryRight = lcd.right - lcd.width() * 0.24f
        val batteryWidth = lcd.width() * 0.10f
        val batteryHeight = small * 0.72f
        val batteryTop = lcd.top + lcd.height() * 0.075f
        tickPaint.style = Paint.Style.STROKE
        tickPaint.color = wristInk
        tickPaint.alpha = 190
        tickPaint.strokeWidth = dp(0.7f)
        canvas.drawRect(
            batteryRight - batteryWidth,
            batteryTop,
            batteryRight,
            batteryTop + batteryHeight,
            tickPaint,
        )
        tickPaint.style = Paint.Style.FILL
        tickPaint.alpha = 170
        canvas.drawRect(
            batteryRight - batteryWidth * 0.82f,
            batteryTop + batteryHeight * 0.18f,
            batteryRight - batteryWidth * 0.14f,
            batteryTop + batteryHeight * 0.82f,
            tickPaint,
        )

        val timeText = formatTime()
        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        digitPaint.color = wristInk
        digitPaint.alpha = 255
        digitPaint.textSize = (lcd.height() * 0.31f).coerceAtLeast(dp(7f))
        val maxTimeWidth = lcd.width() * 0.84f
        val timeWidth = digitPaint.measureText(timeText)
        if (timeWidth > maxTimeWidth) {
            digitPaint.textSize *= maxTimeWidth / timeWidth
        }
        val timeFm = digitPaint.fontMetrics
        canvas.drawText(
            timeText,
            lcd.centerX(),
            lcd.top + lcd.height() * 0.50f - (timeFm.ascent + timeFm.descent) / 2f,
            digitPaint,
        )

        val playSize = lcd.height() * 0.070f
        val playX = lcd.left + lcd.width() * 0.10f
        val playY = lcd.top + lcd.height() * 0.68f
        val play = Path().apply {
            moveTo(playX, playY - playSize * 0.55f)
            lineTo(playX, playY + playSize * 0.55f)
            lineTo(playX + playSize * 0.82f, playY)
            close()
        }
        ballPaint.style = Paint.Style.FILL
        ballPaint.color = wristInk
        ballPaint.alpha = 220
        canvas.drawPath(play, ballPaint)

        val trackTitle = NowPlaying.title
        val trackArtist = NowPlaying.artist
        val statusLabel = when {
            NowPlaying.isPlaying -> "NOW PLAYING"
            trackTitle != null -> "PAUSED"
            else -> "NOW PLAYING"
        }

        tinyPaint.textAlign = Paint.Align.LEFT
        tinyPaint.textSize = small * 0.92f
        tinyPaint.alpha = 220
        canvas.drawText(
            statusLabel,
            playX + playSize * 1.25f,
            playY + small * 0.35f,
            tinyPaint,
        )
        tinyPaint.textAlign = Paint.Align.RIGHT
        tinyPaint.alpha = 170
        tinyPaint.textSize = small * 0.86f
        val rightEdge = lcd.right - lcd.width() * 0.06f
        val artistText = trackArtist
            ?.let { fitText(tinyPaint, it, lcd.width() * 0.46f) }
            ?: "1 of 13"
        canvas.drawText(artistText, rightEdge, playY + small * 0.35f, tinyPaint)

        tinyPaint.textAlign = Paint.Align.LEFT
        tinyPaint.textSize = small * 0.90f
        tinyPaint.alpha = 200
        val leftEdge = lcd.left + lcd.width() * 0.08f
        val trackText = fitText(
            tinyPaint,
            trackTitle ?: "SELECTED AMBIENT 85-92",
            rightEdge - leftEdge,
        )
        canvas.drawText(
            trackText,
            leftEdge,
            lcd.bottom - lcd.height() * 0.17f,
            tinyPaint,
        )

        val barTop = lcd.bottom - lcd.height() * 0.095f
        val barLeft = lcd.left + lcd.width() * 0.08f
        val barRight = lcd.right - lcd.width() * 0.08f
        tickPaint.style = Paint.Style.FILL
        tickPaint.color = wristInk
        tickPaint.alpha = 55
        canvas.drawRoundRect(
            RectF(barLeft, barTop, barRight, barTop + small * 0.34f),
            small * 0.18f,
            small * 0.18f,
            tickPaint,
        )
        tickPaint.alpha = 205
        canvas.drawRoundRect(
            RectF(barLeft, barTop, barLeft + (barRight - barLeft) * 0.36f, barTop + small * 0.34f),
            small * 0.18f,
            small * 0.18f,
            tickPaint,
        )

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = Color.WHITE
        ringPaint.alpha = 42
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawLine(
            lcd.left + lcd.width() * 0.06f,
            lcd.top + lcd.height() * 0.03f,
            lcd.right - lcd.width() * 0.06f,
            lcd.top + lcd.height() * 0.03f,
            ringPaint,
        )

        canvas.restoreToCount(save)
    }

    private fun drawCushion(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val shortSide = min(width, height)
        val size = (shortSide * 0.84f * sizeScale)
            .coerceAtMost(shortSide * 0.94f)
            .coerceAtLeast(dp(56f))
        val caseRect = RectF(
            cx - size / 2f,
            cy - size / 2f,
            cx + size / 2f,
            cy + size / 2f,
        )

        val casePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                caseRect.left,
                caseRect.top,
                caseRect.right,
                caseRect.bottom,
                intArrayOf(
                    Color.rgb(228, 233, 235),
                    Color.rgb(150, 157, 161),
                    Color.rgb(82, 89, 93),
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(caseRect, size * 0.30f, size * 0.30f, casePaint)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = Color.WHITE
        ringPaint.alpha = 95
        ringPaint.strokeWidth = dp(1.1f)
        val bevel = RectF(
            caseRect.left + size * 0.018f,
            caseRect.top + size * 0.018f,
            caseRect.right - size * 0.018f,
            caseRect.bottom - size * 0.018f,
        )
        canvas.drawRoundRect(bevel, size * 0.285f, size * 0.285f, ringPaint)

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = Color.rgb(194, 201, 204)
        ballPaint.alpha = 255
        canvas.drawRoundRect(
            RectF(
                caseRect.right - dp(1f),
                cy - size * 0.075f,
                caseRect.right + size * 0.050f,
                cy + size * 0.075f,
            ),
            size * 0.028f,
            size * 0.028f,
            ballPaint,
        )

        val bezelRect = RectF(
            caseRect.left + size * 0.085f,
            caseRect.top + size * 0.085f,
            caseRect.right - size * 0.085f,
            caseRect.bottom - size * 0.085f,
        )
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bezelRect.left,
                bezelRect.top,
                bezelRect.right,
                bezelRect.bottom,
                intArrayOf(
                    Color.rgb(72, 79, 83),
                    Color.rgb(128, 136, 140),
                    Color.rgb(52, 58, 62),
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(bezelRect, size * 0.235f, size * 0.235f, bezelPaint)

        val dialRect = RectF(
            caseRect.left + size * 0.145f,
            caseRect.top + size * 0.145f,
            caseRect.right - size * 0.145f,
            caseRect.bottom - size * 0.145f,
        )
        val dialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                dialRect.left,
                dialRect.top,
                dialRect.right,
                dialRect.bottom,
                intArrayOf(
                    Color.rgb(144, 228, 220),
                    Color.rgb(92, 201, 193),
                    Color.rgb(56, 156, 152),
                ),
                floatArrayOf(0f, 0.48f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(dialRect, size * 0.195f, size * 0.195f, dialPaint)
        ringPaint.color = cushionInk
        ringPaint.alpha = 75
        ringPaint.strokeWidth = dp(0.9f)
        canvas.drawRoundRect(dialRect, size * 0.195f, size * 0.195f, ringPaint)

        val markerRadius = size * 0.305f
        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.ROUND
        tickPaint.color = cushionInk
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val major = i % 3 == 0
            val start = markerRadius * if (major) 0.80f else 0.86f
            val end = markerRadius * if (major) 0.99f else 0.94f
            tickPaint.alpha = if (major) 220 else 135
            tickPaint.strokeWidth = if (major) size * 0.034f else size * 0.013f
            canvas.drawLine(
                cx + cos(angle).toFloat() * start,
                cy + sin(angle).toFloat() * start,
                cx + cos(angle).toFloat() * end,
                cy + sin(angle).toFloat() * end,
                tickPaint,
            )
        }

        val dateRect = RectF(
            cx + markerRadius * 0.48f,
            cy - markerRadius * 0.11f,
            cx + markerRadius * 0.78f,
            cy + markerRadius * 0.13f,
        )
        ballPaint.color = Color.rgb(238, 246, 244)
        ballPaint.alpha = 255
        canvas.drawRoundRect(dateRect, markerRadius * 0.045f, markerRadius * 0.045f, ballPaint)
        digitPaint.typeface = clockTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        digitPaint.color = cushionInk
        digitPaint.alpha = 255
        digitPaint.textSize = markerRadius * 0.17f
        val dayFm = digitPaint.fontMetrics
        canvas.drawText(
            Calendar.getInstance().get(Calendar.DAY_OF_MONTH).toString(),
            dateRect.centerX(),
            dateRect.centerY() - (dayFm.ascent + dayFm.descent) / 2f,
            digitPaint,
        )

        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = Color.rgb(26, 72, 70)
        handPaint.alpha = 85
        handPaint.strokeWidth = size * 0.042f
        drawHand(canvas, cx, cy, hourAngle, markerRadius * 0.46f, handPaint)
        handPaint.strokeWidth = size * 0.032f
        drawHand(canvas, cx, cy, minuteAngle, markerRadius * 0.68f, handPaint)

        handPaint.color = Color.rgb(241, 248, 246)
        handPaint.alpha = 255
        handPaint.strokeWidth = size * 0.030f
        drawHand(canvas, cx, cy, hourAngle, markerRadius * 0.46f, handPaint)
        handPaint.strokeWidth = size * 0.020f
        drawHand(canvas, cx, cy, minuteAngle, markerRadius * 0.68f, handPaint)

        if (showSeconds) {
            handPaint.color = Color.rgb(226, 116, 96)
            handPaint.alpha = 235
            handPaint.strokeWidth = size * 0.009f
            drawHand(canvas, cx, cy, secondAngle, markerRadius * 0.82f, handPaint)
        }

        ballPaint.color = Color.rgb(232, 238, 239)
        ballPaint.alpha = 255
        canvas.drawCircle(cx, cy, size * 0.026f, ballPaint)
        ringPaint.color = cushionInk
        ringPaint.alpha = 180
        ringPaint.strokeWidth = dp(0.9f)
        canvas.drawCircle(cx, cy, size * 0.026f, ringPaint)
    }

    private fun drawFangs(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (min(width, height) * 0.38f * sizeScale)
            .coerceAtMost(min(width, height) * 0.46f)
            .coerceAtLeast(dp(28f))

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = Color.BLACK
        ballPaint.alpha = 76
        canvas.drawCircle(cx, cy + dp(2.4f), radius * 1.015f, ballPaint)

        val casePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - radius,
                cy - radius,
                cx + radius,
                cy + radius,
                intArrayOf(
                    Color.rgb(64, 71, 77),
                    fangCase,
                    Color.rgb(31, 35, 38),
                    Color.rgb(89, 98, 105),
                ),
                floatArrayOf(0f, 0.42f, 0.74f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, radius, casePaint)

        val bezelRadius = radius * 0.945f
        val bezelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - bezelRadius,
                cy - bezelRadius,
                cx + bezelRadius,
                cy + bezelRadius,
                intArrayOf(
                    Color.WHITE,
                    fangSilver,
                    fangSilverMid,
                    Color.rgb(227, 235, 239),
                    fangSilverDark,
                ),
                floatArrayOf(0f, 0.18f, 0.48f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, bezelRadius, bezelPaint)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = Color.WHITE
        ringPaint.alpha = 90
        ringPaint.strokeWidth = dp(1.1f)
        canvas.drawCircle(cx, cy, radius * 0.985f, ringPaint)
        ringPaint.color = fangSilverDark
        ringPaint.alpha = 150
        ringPaint.strokeWidth = dp(0.9f)
        canvas.drawCircle(cx, cy, radius * 0.79f, ringPaint)

        val dialRadius = radius * 0.745f
        val dialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy - dialRadius * 0.16f,
                dialRadius * 1.08f,
                intArrayOf(
                    Color.rgb(24, 112, 78),
                    fangDial,
                    fangDialEdge,
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, dialRadius, dialPaint)
        ringPaint.color = Color.BLACK
        ringPaint.alpha = 110
        ringPaint.strokeWidth = dp(1.6f)
        canvas.drawCircle(cx, cy, dialRadius * 0.995f, ringPaint)

        drawFangTicks(canvas, cx, cy, radius)
        drawFangCrown(canvas, cx, cy, radius)
        drawFangRing(canvas, cx, cy, radius)

        drawFangHand(canvas, cx, cy, hourAngle, radius * 0.46f, radius * 0.095f)
        drawFangHand(canvas, cx, cy, minuteAngle, radius * 0.68f, radius * 0.064f)
        drawFangSecondHand(canvas, cx, cy, radius)

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = fangSilver
        ballPaint.alpha = 255
        canvas.drawCircle(cx, cy, radius * 0.058f, ballPaint)
        ringPaint.color = fangSilverDark
        ringPaint.alpha = 210
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, radius * 0.058f, ringPaint)
        ballPaint.color = fangLume
        ballPaint.alpha = 220
        canvas.drawCircle(cx, cy, radius * 0.018f, ballPaint)

        drawFangSparkle(canvas, cx - radius * 0.30f, cy - radius * 0.38f, radius * 0.025f, 80)
        drawFangSparkle(canvas, cx + radius * 0.38f, cy + radius * 0.18f, radius * 0.018f, 55)
    }

    private fun drawFangTicks(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val inner = radius * 0.735f
        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6 - 90).toDouble())
            val major = i % 5 == 0
            val start = inner - if (major) radius * 0.026f else radius * 0.014f
            tickPaint.color = if (major) Color.rgb(238, 248, 243) else Color.rgb(105, 170, 140)
            tickPaint.alpha = if (major) 210 else 90
            tickPaint.strokeWidth = if (major) dp(1.8f) else dp(0.7f)
            canvas.drawLine(
                cx + cos(angle).toFloat() * start,
                cy + sin(angle).toFloat() * start,
                cx + cos(angle).toFloat() * inner,
                cy + sin(angle).toFloat() * inner,
                tickPaint,
            )
        }
    }

    private fun drawFangCrown(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val crownWidth = radius * 0.075f
        val crownHeight = radius * 0.16f
        val crown = RectF(
            cx + radius * 0.945f,
            cy - crownHeight / 2f,
            cx + radius * 0.945f + crownWidth,
            cy + crownHeight / 2f,
        )
        ballPaint.style = Paint.Style.FILL
        ballPaint.color = fangSilverMid
        ballPaint.alpha = 255
        canvas.drawRoundRect(crown, crownWidth * 0.34f, crownWidth * 0.34f, ballPaint)
        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = fangSilverDark
        ringPaint.alpha = 210
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawRoundRect(crown, crownWidth * 0.34f, crownWidth * 0.34f, ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.color = fangSilverDark
        tickPaint.alpha = 120
        tickPaint.strokeWidth = dp(0.7f)
        for (index in 0 until 5) {
            val y = crown.top + crown.height() * (0.18f + index * 0.16f)
            canvas.drawLine(
                crown.left + crown.width() * 0.18f,
                y,
                crown.right - crown.width() * 0.18f,
                y,
                tickPaint,
            )
        }
    }

    private fun drawFangRing(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        for (i in 0 until 12) {
            val major = i % 3 == 0
            drawFang(canvas, cx, cy, radius, i * 30f, major, i)
        }
    }

    private fun drawFang(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        angle: Float,
        major: Boolean,
        index: Int,
    ) {
        val save = canvas.save()
        canvas.rotate(angle, cx, cy)

        val halfWidth = radius * if (major) 0.135f else 0.102f
        val base = radius * 0.985f
        val tip = radius * if (major) 0.50f else 0.555f
        val tipOffset = radius * if (major) 0.042f else 0.028f
        val path = Path()
        path.moveTo(cx - halfWidth, cy - base)
        path.cubicTo(
            cx - halfWidth * 0.55f,
            cy - radius * 0.78f,
            cx + tipOffset * 0.15f,
            cy - radius * 0.60f,
            cx + tipOffset,
            cy - tip,
        )
        path.cubicTo(
            cx + halfWidth * 0.20f,
            cy - radius * 0.58f,
            cx + halfWidth * 0.60f,
            cy - radius * 0.80f,
            cx + halfWidth * 0.82f,
            cy - base,
        )
        path.lineTo(cx + halfWidth * 0.42f, cy - radius * 1.015f)
        path.lineTo(cx - halfWidth * 0.52f, cy - radius * 1.015f)
        path.close()

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = Color.BLACK
        ballPaint.alpha = 95
        val shadowSave = canvas.save()
        canvas.translate(0f, dp(2.2f))
        canvas.drawPath(path, ballPaint)
        canvas.restoreToCount(shadowSave)

        val fangPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - halfWidth,
                cy - base,
                cx + halfWidth,
                cy - tip,
                intArrayOf(
                    fangSilver,
                    fangSilverMid,
                    fangSilverDark,
                    fangSilver,
                    Color.WHITE,
                ),
                floatArrayOf(0f, 0.28f, 0.55f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(path, fangPaint)

        val paveSave = canvas.save()
        canvas.clipPath(path)
        val step = (radius * 0.042f).coerceIn(dp(2.5f), dp(6f))
        var y = cy - base + step * 0.6f
        var row = 0
        while (y < cy - tip - step * 0.3f) {
            val startX = cx - halfWidth
            val endX = cx + halfWidth + tipOffset
            var x = startX
            while (x < endX) {
                val n = row * 17 + index * 31 + ((x - startX) / step).toInt() * 7
                val stoneRadius = step * (0.16f + (n % 3) * 0.018f)
                ballPaint.color = Color.rgb(38, 45, 50)
                ballPaint.alpha = 150
                canvas.drawCircle(x, y, stoneRadius * 1.35f, ballPaint)
                ballPaint.color = when (n % 5) {
                    0 -> Color.WHITE
                    1 -> Color.rgb(226, 244, 255)
                    2 -> Color.rgb(245, 248, 250)
                    3 -> Color.rgb(201, 226, 240)
                    else -> Color.rgb(255, 249, 235)
                }
                ballPaint.alpha = 225 + (n % 3) * 10
                canvas.drawCircle(x, y, stoneRadius, ballPaint)
                x += step
            }
            y += step
            row++
        }
        canvas.restoreToCount(paveSave)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.ROUND
        tickPaint.color = fangSilverDark
        tickPaint.alpha = 140
        tickPaint.strokeWidth = dp(0.9f)
        canvas.drawLine(cx, cy - base, cx + tipOffset, cy - tip, tickPaint)
        tickPaint.color = Color.WHITE
        tickPaint.alpha = 80
        tickPaint.strokeWidth = dp(0.6f)
        canvas.drawLine(cx - dp(0.6f), cy - base, cx + tipOffset - dp(0.6f), cy - tip, tickPaint)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = fangSilverDark
        ringPaint.alpha = 190
        ringPaint.strokeWidth = dp(0.9f)
        canvas.drawPath(path, ringPaint)

        drawFangSparkle(
            canvas,
            cx + tipOffset,
            cy - tip,
            radius * if (major) 0.030f else 0.022f,
            135,
        )

        canvas.restoreToCount(save)
    }

    private fun drawFangHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angle: Float,
        length: Float,
        width: Float,
    ) {
        val save = canvas.save()
        canvas.rotate(angle, cx, cy)

        val path = Path()
        path.moveTo(cx, cy - length)
        path.lineTo(cx + width * 0.55f, cy - length * 0.14f)
        path.lineTo(cx + width * 0.32f, cy)
        path.lineTo(cx - width * 0.32f, cy)
        path.lineTo(cx - width * 0.55f, cy - length * 0.14f)
        path.close()

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = Color.BLACK
        ballPaint.alpha = 80
        val shadowSave = canvas.save()
        canvas.translate(0f, dp(1.4f))
        canvas.drawPath(path, ballPaint)
        canvas.restoreToCount(shadowSave)

        val handFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - width,
                cy - length,
                cx + width,
                cy,
                intArrayOf(
                    Color.WHITE,
                    fangSilver,
                    fangSilverMid,
                    fangSilverDark,
                ),
                floatArrayOf(0f, 0.30f, 0.70f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(path, handFill)
        ringPaint.style = Paint.Style.STROKE
        ringPaint.color = fangSilverDark
        ringPaint.alpha = 220
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawPath(path, ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.ROUND
        tickPaint.color = fangLume
        tickPaint.alpha = 150
        tickPaint.strokeWidth = width * 0.22f
        canvas.drawLine(cx, cy - length * 0.72f, cx, cy - length * 0.18f, tickPaint)
        tickPaint.color = Color.WHITE
        tickPaint.alpha = 80
        tickPaint.strokeWidth = dp(0.6f)
        canvas.drawLine(cx, cy - length * 0.88f, cx, cy - length * 0.10f, tickPaint)

        canvas.restoreToCount(save)
    }

    private fun drawFangSecondHand(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val save = canvas.save()
        canvas.rotate(secondAngle, cx, cy)
        val length = radius * 0.78f
        val counter = radius * 0.18f
        handPaint.style = Paint.Style.STROKE
        handPaint.strokeCap = Paint.Cap.ROUND
        handPaint.color = fangLume
        handPaint.alpha = 235
        handPaint.strokeWidth = dp(1.2f)
        canvas.drawLine(cx, cy + counter, cx, cy - length, handPaint)

        ballPaint.style = Paint.Style.FILL
        ballPaint.color = fangLume
        ballPaint.alpha = 255
        canvas.drawCircle(cx, cy - length + radius * 0.015f, radius * 0.020f, ballPaint)
        ballPaint.alpha = 230
        canvas.drawCircle(cx, cy + counter, radius * 0.035f, ballPaint)
        canvas.restoreToCount(save)
    }

    private fun drawFangSparkle(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Int) {
        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = Color.WHITE
        ringPaint.alpha = alpha
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawLine(x - size, y, x + size, y, ringPaint)
        canvas.drawLine(x, y - size, x, y + size, ringPaint)
        ringPaint.alpha = (alpha * 0.55f).toInt()
        val diagonal = size * 0.45f
        canvas.drawLine(x - diagonal, y - diagonal, x + diagonal, y + diagonal, ringPaint)
        canvas.drawLine(x - diagonal, y + diagonal, x + diagonal, y - diagonal, ringPaint)
        ballPaint.style = Paint.Style.FILL
        ballPaint.color = Color.WHITE
        ballPaint.alpha = alpha
        canvas.drawCircle(x, y, size * 0.22f, ballPaint)
    }

    private fun drawCrazyHours(canvas: Canvas) {
        val cx = width / 2f
        val shortSide = min(width, height).toFloat()
        val radius = (shortSide * 0.32f * sizeScale)
            .coerceAtMost(shortSide * 0.35f)
            .coerceAtLeast(dp(26f))
        val cy = height / 2f - maxOf(dp(3f), radius * 0.06f)

        ringPaint.style = Paint.Style.STROKE
        ringPaint.strokeCap = Paint.Cap.ROUND
        ringPaint.color = accentColor
        ringPaint.alpha = 55
        ringPaint.strokeWidth = dp(1.2f)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        ringPaint.alpha = 24
        ringPaint.strokeWidth = dp(0.8f)
        canvas.drawCircle(cx, cy, radius * 0.95f, ringPaint)

        tickPaint.style = Paint.Style.STROKE
        tickPaint.strokeCap = Paint.Cap.BUTT
        tickPaint.color = accentColor
        for (i in 0 until 60) {
            val rad = Math.toRadians((i * 6 - 90).toDouble())
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val major = i % 5 == 0
            tickPaint.alpha = if (major) 185 else 70
            tickPaint.strokeWidth = if (major) dp(1.25f) else dp(0.6f)
            canvas.drawLine(
                cx + dx * radius * 0.925f,
                cy + dy * radius * 0.925f,
                cx + dx * radius * if (major) 0.865f else 0.895f,
                cy + dy * radius * if (major) 0.865f else 0.895f,
                tickPaint,
            )
        }

        val numeralRadius = radius * 0.72f
        val numeralSize = radius * 0.245f
        val boldTypeface = Typeface.create(clockTypeface, Typeface.BOLD)
        val targetPosition = CrazyHoursDial.dialNumbers.indexOf(currentHour)
        if (targetPosition >= 0) {
            val rad = Math.toRadians((targetPosition * 30 - 90).toDouble())
            val tx = cx + cos(rad).toFloat() * numeralRadius
            val ty = cy + sin(rad).toFloat() * numeralRadius
            ballPaint.shader = null
            ballPaint.style = Paint.Style.FILL
            ballPaint.color = accentColor
            ballPaint.alpha = 28
            canvas.drawCircle(tx, ty, radius * 0.17f, ballPaint)
            ringPaint.color = accentColor
            ringPaint.alpha = 90
            ringPaint.strokeWidth = dp(1f)
            canvas.drawCircle(tx, ty, radius * 0.17f, ringPaint)
        }

        digitPaint.typeface = boldTypeface
        digitPaint.textAlign = Paint.Align.CENTER
        digitPaint.style = Paint.Style.FILL
        digitPaint.strokeWidth = 0f
        digitPaint.textSize = numeralSize
        digitPaint.color = accentColor
        val numeralMetrics = digitPaint.fontMetrics
        val numeralYOffset = -(numeralMetrics.ascent + numeralMetrics.descent) / 2f
        for (position in 0 until 12) {
            val rad = Math.toRadians((position * 30 - 90).toDouble())
            digitPaint.alpha = if (position == targetPosition) 255 else 210
            canvas.drawText(
                CrazyHoursDial.dialNumbers[position].toString(),
                cx + cos(rad).toFloat() * numeralRadius,
                cy + sin(rad).toFloat() * numeralRadius + numeralYOffset,
                digitPaint,
            )
        }

        val readoutSize = maxOf(radius * 0.21f, dp(7f))
        val readoutBaseline = cy + radius +
            maxOf(dp(7f), readoutSize * 0.5f) + readoutSize * 0.55f
        val minuteText = currentMinute.toString().padStart(2, '0')
        digitPaint.typeface = boldTypeface
        digitPaint.textAlign = Paint.Align.LEFT
        digitPaint.textSize = readoutSize
        digitPaint.color = accentColor
        digitPaint.alpha = 240
        val digitWidth = digitPaint.measureText(minuteText)
        tinyPaint.typeface = clockTypeface
        tinyPaint.textAlign = Paint.Align.LEFT
        tinyPaint.style = Paint.Style.FILL
        tinyPaint.textSize = readoutSize * 0.55f
        tinyPaint.color = accentColor
        tinyPaint.alpha = 165
        val labelText = "MIN"
        val labelWidth = tinyPaint.measureText(labelText)
        val readoutGap = dp(4f)
        val readoutLeft = cx - (digitWidth + readoutGap + labelWidth) / 2f
        canvas.drawText(minuteText, readoutLeft, readoutBaseline, digitPaint)
        canvas.drawText(
            labelText,
            readoutLeft + digitWidth + readoutGap,
            readoutBaseline,
            tinyPaint,
        )

        val hourWidth = maxOf(radius * 0.105f, dp(3f))
        val minuteHandWidth = maxOf(radius * 0.075f, dp(2.2f))
        drawCrazyHand(
            canvas,
            cx,
            cy,
            hourAngle,
            radius * 0.64f,
            hourWidth,
            radius * 0.11f,
            accentColor,
            245,
        )
        drawCrazyHand(
            canvas,
            cx,
            cy,
            minuteAngle,
            radius * 0.92f,
            minuteHandWidth,
            radius * 0.14f,
            accentColor,
            225,
        )

        if (showSeconds) {
            val secondLength = radius * 0.98f
            val rad = Math.toRadians((secondAngle - 90).toDouble())
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            handPaint.shader = null
            handPaint.style = Paint.Style.STROKE
            handPaint.strokeCap = Paint.Cap.ROUND
            handPaint.color = accentColor
            handPaint.alpha = 160
            handPaint.strokeWidth = dp(1f)
            canvas.drawLine(cx, cy, cx + dx * secondLength, cy + dy * secondLength, handPaint)
            canvas.drawLine(cx, cy, cx - dx * radius * 0.16f, cy - dy * radius * 0.16f, handPaint)
        }

        ballPaint.shader = null
        ballPaint.style = Paint.Style.FILL
        ballPaint.color = accentColor
        ballPaint.alpha = 240
        canvas.drawCircle(cx, cy, maxOf(radius * 0.085f, dp(2.3f)), ballPaint)
        ringPaint.color = accentColor
        ringPaint.alpha = 125
        ringPaint.strokeWidth = dp(1f)
        canvas.drawCircle(cx, cy, maxOf(radius * 0.145f, dp(4f)), ringPaint)
    }

    private fun drawCrazyHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angle: Float,
        length: Float,
        width: Float,
        tail: Float,
        color: Int,
        alpha: Int,
    ) {
        val path = Path().apply {
            moveTo(cx, cy - length)
            lineTo(cx + width * 0.50f, cy - length * 0.72f)
            lineTo(cx + width * 0.35f, cy + tail)
            lineTo(cx - width * 0.35f, cy + tail)
            lineTo(cx - width * 0.50f, cy - length * 0.72f)
            close()
        }
        val save = canvas.save()
        canvas.rotate(angle, cx, cy)
        ballPaint.shader = null
        ballPaint.style = Paint.Style.FILL
        ballPaint.color = color
        ballPaint.alpha = alpha
        canvas.drawPath(path, ballPaint)
        canvas.restoreToCount(save)
    }

    private data class Quad(val x: Float, val y: Float, val dx: Float, val dy: Float)

    private fun clockRadius(): Float = (min(width, height) * 0.30f * sizeScale)
        .coerceAtMost(min(width, height) * 0.44f)
        .coerceAtLeast(dp(28f))

    private fun drawHand(canvas: Canvas, cx: Float, cy: Float, angle: Float, length: Float, paint: Paint) {
        val rad = Math.toRadians((angle - 90).toDouble())
        val x = cx + cos(rad).toFloat() * length
        val y = cy + sin(rad).toFloat() * length
        canvas.drawLine(cx, cy, x, y, paint)
    }

    private fun drawGlyphs(canvas: Canvas) {
        digitPaint.typeface = clockTypeface
        for (glyph in glyphs) {
            val save = canvas.save()
            canvas.rotate(glyph.rotation, glyph.x, glyph.y)
            digitPaint.textSize = glyph.textSize
            digitPaint.color = accentColor
            digitPaint.alpha = (glyph.alpha.coerceIn(0f, 1f) * 255).toInt()
            digitPaint.style = if (glyph.filled) Paint.Style.FILL else Paint.Style.STROKE
            digitPaint.strokeWidth = if (glyph.filled) 0f else (glyph.textSize * 0.025f).coerceAtLeast(dp(1f))
            canvas.drawText(glyph.ch, glyph.x, glyph.y, digitPaint)
            canvas.restoreToCount(save)
        }
    }
}
