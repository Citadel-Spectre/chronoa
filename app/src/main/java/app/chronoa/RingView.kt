package app.chronoa

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * The ring screen, in the app's neon-outline look: the alarm's name at the top, the time under
 * it, then two big outlined buttons, green Dismiss above purple Snooze. No frames.
 * Timers have no snooze: they get a smaller button along the bottom with the time just above
 * it, and the space above is left for the keypad.
 */
class RingView(
    context: Context,
    private val onDismiss: () -> Unit,
    private val onSnooze: () -> Unit,
) : View(context) {
    var hasSnooze = true
        set(value) {
            field = value
            if (width > 0) onSizeChanged(width, height, width, height)
            invalidate()
        }

    var time = ""
        set(value) {
            field = value
            invalidate()
        }

    /** An alarm's label: shown at the very top, above the time. */
    var centerLabel = ""
        set(value) {
            field = value
            invalidate()
        }

    /** False once the snooze limit is used up: Snooze is dark and does nothing. */
    var snoozeEnabled = true
        set(value) {
            field = value
            invalidate()
        }

    /** Dismiss needs a press-and-hold of [HOLD_MS], shown as light filling the button. */
    var holdToDismiss = false

    private var holdStart = 0L
    private val holdTick = object : Runnable {
        override fun run() {
            // Only while the finger is still on Dismiss.
            if (holdStart == 0L || pressed != 1) {
                holdStart = 0L
                return
            }
            if (SystemClock.uptimeMillis() - holdStart >= HOLD_MS) {
                holdStart = 0L
                pressed = 0
                invalidate()
                onDismiss()
                return
            }
            invalidate()
            postOnAnimation(this)
        }
    }

    /** What the single timer button says: Dismiss, or Start once a new time has been typed. */
    var timerLabel = context.getString(R.string.dismiss)
        set(value) {
            field = value
            invalidate()
        }

    private val dp = resources.displayMetrics.density
    private val green = Color.rgb(70, 255, 120)
    private val greenGlow = Color.rgb(0, 220, 60)
    private val purple = Color.rgb(200, 110, 255)
    private val purpleGlow = Color.rgb(150, 0, 255)
    private val glow = Theme.glow(context)
    private val glowCore = Theme.core(context)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (Build.VERSION.SDK_INT >= 26) {
            resources.getFont(R.font.inter_ui)
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        textAlign = Paint.Align.CENTER
    }

    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (Build.VERSION.SDK_INT >= 26) {
            resources.getFont(R.font.inter_clock)
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        textAlign = Paint.Align.CENTER
    }

    private val topButton = RectF()
    private val bottomButton = RectF()
    private val windowBounds = RectF()
    private val titleBounds = RectF()

    private var digitSize = 0f

    /** Which button is held down: 0 none, 1 top, 2 bottom. */
    private var pressed = 0
        set(value) {
            field = value
            topBurst.press(value == 1)
            bottomBurst.press(value == 2)
        }
    private val topBurst = Burst { postInvalidateOnAnimation() }
    private val bottomBurst = Burst { postInvalidateOnAnimation() }

    init {
        // Shadow layers on shapes need software drawing before Android 9.
        if (Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = context.getString(R.string.dismiss)
    }

    /**
     * How far down the status bar and the front camera reach. The ring screen hides the status
     * bar, so the window reports no inset; the status bar's height still covers a punch-hole
     * camera, and a reported cutout is used when it's deeper.
     */
    private val topInset: Float
        get() {
            val id = resources.getIdentifier("status_bar_height", "dimen", "android")
            var inset = if (id != 0) resources.getDimensionPixelSize(id) else (24 * dp).toInt()
            if (Build.VERSION.SDK_INT >= 28) rootWindowInsets?.displayCutout?.let { inset = maxOf(inset, it.safeInsetTop) }
            return inset.toFloat()
        }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val edge = 16 * dp
        if (hasSnooze) {
            // From the top: the alarm's name, the time, then Dismiss and Snooze, the same size.
            // Start below the status bar and any camera cutout, so the title isn't hidden.
            val top = topInset + edge
            val titleH = h * 0.08f
            val timeH = h * 0.16f
            titleBounds.set(edge, top, w - edge, top + titleH)
            windowBounds.set(edge, titleBounds.bottom, w - edge, titleBounds.bottom + timeH)
            digitSize = minOf(timeH * 0.75f, w * 0.26f)
            val gap = edge
            val buttonH = (h - edge - windowBounds.bottom - gap - edge) / 2
            topButton.set(edge, windowBounds.bottom + edge, w - edge, windowBounds.bottom + edge + buttonH)
            bottomButton.set(edge, topButton.bottom + gap, w - edge, topButton.bottom + gap + buttonH)
            words.textSize = minOf(w * 0.12f, 56 * dp)
        } else {
            // Timer: a button along the bottom, the time right above it.
            val buttonH = minOf(h * 0.4f, 96 * dp)
            topButton.set(edge, h - edge - buttonH, w - edge, h - edge)
            bottomButton.setEmpty()
            val clockH = minOf(w * 0.92f, (topButton.top - 3 * edge) / 0.42f) * 0.42f
            digitSize = clockH * 0.52f
            windowBounds.set(edge, topButton.top - edge - clockH, w - edge, topButton.top - edge)
            titleBounds.setEmpty()
            words.textSize = minOf(w * 0.09f, buttonH * 0.38f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(8, 8, 9))
        val topText = if (hasSnooze) context.getString(R.string.dismiss) else timerLabel
        drawButton(canvas, topButton, green, greenGlow, topText, pressed == 1, true)
        if (hasSnooze) {
            if (snoozeEnabled) {
                drawButton(canvas, bottomButton, purple, purpleGlow, context.getString(R.string.snooze), pressed == 2, true)
            } else {
                drawButton(canvas, bottomButton, purple, purpleGlow, context.getString(R.string.no_snooze), false, false)
            }
        }
        drawClock(canvas)
    }

    /** A big neon-outlined button with its word glowing inside; a press fills it with faint light. */
    private fun drawButton(canvas: Canvas, r: RectF, core: Int, glowColour: Int, text: String, down: Boolean, lit: Boolean) {
        val radius = minOf(32 * dp, r.height() * 0.2f)
        val box = RectF(r).apply { inset(4 * dp, 4 * dp) }
        fun faint(alpha: Int) = Color.argb(alpha, Color.red(glowColour), Color.green(glowColour), Color.blue(glowColour))
        if (lit) {
            val shape = Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) }
            (if (r === topButton) topBurst else bottomBurst).draw(canvas, shape, box, glowColour, core, fill)
        }
        // Hold to dismiss: light fills the button from the bottom while it's held.
        if (holdToDismiss && hasSnooze && r === topButton && holdStart != 0L) {
            val f = ((SystemClock.uptimeMillis() - holdStart).toFloat() / HOLD_MS).coerceIn(0f, 1f)
            canvas.save()
            canvas.clipRect(box.left, box.bottom - box.height() * f, box.right, box.bottom)
            fill.color = faint(110)
            canvas.drawRoundRect(box, radius, radius, fill)
            canvas.restore()
        }
        val ink = if (lit) core else Glow.muted(core)
        stroke.strokeWidth = 3 * dp
        stroke.color = ink
        if (lit) stroke.setShadowLayer(8 * dp, 0f, 0f, glowColour)
        canvas.drawRoundRect(box, radius, radius, stroke)
        stroke.clearShadowLayer()

        // The word, shrunk to fit if it's long.
        val caps = text.uppercase()
        val normal = words.textSize
        words.letterSpacing = 0.08f
        val wide = words.measureText(caps)
        if (wide > box.width() * 0.85f) words.textSize = normal * box.width() * 0.85f / wide
        val y = box.centerY() - (words.descent() + words.ascent()) / 2
        glowText(canvas, caps, box.centerX(), y, words, ink, glowColour, lit)
        if (holdToDismiss && hasSnooze && r === topButton) {
            val size = words.textSize
            words.textSize = size * 0.4f
            glowText(canvas, context.getString(R.string.hold).uppercase(), box.centerX(), y + size * 0.75f, words, ink, glowColour, lit)
        }
        words.textSize = normal
        words.letterSpacing = 0f
    }

    private fun glowText(canvas: Canvas, text: String, x: Float, y: Float, p: Paint, core: Int, glowColour: Int, lit: Boolean) {
        p.color = core
        if (lit) {
            p.setShadowLayer(p.textSize * 0.3f, 0f, 0f, glowColour)
            canvas.drawText(text, x, y, p)
            p.setShadowLayer(p.textSize * 0.1f, 0f, 0f, glowColour)
            canvas.drawText(text, x, y, p)
            p.clearShadowLayer()
        }
        canvas.drawText(text, x, y, p)
    }

    private fun drawClock(canvas: Canvas) {
        if (centerLabel.isNotEmpty() && !titleBounds.isEmpty) {
            drawGlowing(canvas, centerLabel, titleBounds, words, titleBounds.height() * 0.6f)
        }
        drawGlowing(canvas, time, windowBounds, digits, digitSize)
    }

    /** [text] glowing in the theme color, centred in [r], shrunk to fit if it's long. */
    private fun drawGlowing(canvas: Canvas, text: String, r: RectF, p: Paint, size: Float) {
        val saved = p.textSize
        p.textSize = size
        val room = r.width() * 0.9f
        val wide = p.measureText(text)
        if (wide > room) p.textSize *= room / wide
        val y = r.centerY() - (p.descent() + p.ascent()) / 2
        p.color = glowCore
        p.setShadowLayer(p.textSize * 0.45f, 0f, 0f, glow)
        canvas.drawText(text, r.centerX(), y, p)
        p.setShadowLayer(p.textSize * 0.15f, 0f, 0f, glow)
        canvas.drawText(text, r.centerX(), y, p)
        p.clearShadowLayer()
        canvas.drawText(text, r.centerX(), y, p)
        p.textSize = saved
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val hit = when {
            topButton.contains(e.x, e.y) -> 1
            bottomButton.contains(e.x, e.y) -> 2
            else -> 0
        }
        val holding = holdToDismiss && hasSnooze
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hit
                if (holding && hit == 1) {
                    holdStart = SystemClock.uptimeMillis()
                    postOnAnimation(holdTick)
                }
            }
            MotionEvent.ACTION_MOVE -> if (hit != pressed) {
                pressed = 0
                holdStart = 0L
            }
            MotionEvent.ACTION_UP -> {
                if (pressed == hit && hit != 0) {
                    performClick()
                    // A held Dismiss fires from holdTick; letting go early does nothing.
                    if (hit == 2) {
                        if (snoozeEnabled) onSnooze()
                    } else if (!holding) {
                        onDismiss()
                    }
                }
                pressed = 0
                holdStart = 0L
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = 0
                holdStart = 0L
            }
        }
        invalidate()
        return true
    }

    override fun performClick() = super.performClick()

    // A hold only counts while this screen has the touch: if anything else takes over (a
    // system tip, the notification shade, another window), the hold is dropped.
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) cancelHold()
    }

    override fun onDetachedFromWindow() {
        cancelHold()
        super.onDetachedFromWindow()
    }

    private fun cancelHold() {
        holdStart = 0L
        pressed = 0
        removeCallbacks(holdTick)
        invalidate()
    }

    companion object {
        private const val HOLD_MS = 1000L
    }
}
