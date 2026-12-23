package app.chronoa

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.widget.Button
import android.widget.CompoundButton
import android.widget.Switch

/**
 * The app's controls in the same moulded dark-grey plastic as the ring screen: domed buttons,
 * a checkbox that presses in and lights up, and a switch with a domed knob in a recessed track
 * that glows blue when on. Text stays in the glowing blue style.
 */
object Controls {
    /** Dark grey plastic. */
    val PLASTIC = Color.rgb(64, 66, 72)

    fun button(b: Button) {
        b.background = DomeDrawable(b.context)
        b.stateListAnimator = null
        val dp = b.resources.displayMetrics.density
        b.setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
        b.textSize = 26f
        // One line always: longer words like RESUME shrink a little to fit.
        b.maxLines = 1
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            b.setAutoSizeTextTypeUniformWithConfiguration(10, 26, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
    }

    /** A keypad key: a neon outline round the glowing digit. */
    fun key(b: Button) {
        b.background = DomeDrawable(b.context)
        b.stateListAnimator = null
        b.setPadding(0, 0, 0, 0)
    }

    /**
     * A symbol key: the glowing [symbol] (see [Symbols]) drawn dead centre on the button face,
     * sized by the button rather than the phone's font size, so it never sits off-centre.
     */
    fun symbol(b: Button, symbol: String) {
        button(b)
        b.text = ""
        b.contentDescription = b.contentDescription ?: symbol
        if (android.os.Build.VERSION.SDK_INT >= 23) b.foreground = SymbolDrawable(b.context, symbol, toggle = false)
        else b.text = symbol
    }

    /**
     * An on/off symbol key: darker, with a dim symbol, until it's turned on with
     * [Button.setSelected]; then it sits pressed in and the symbol lights up.
     */
    fun toggle(b: Button, symbol: String) {
        b.background = DomeDrawable(b.context, toggle = true)
        b.stateListAnimator = null
        b.text = ""
        b.contentDescription = b.contentDescription ?: symbol
        if (android.os.Build.VERSION.SDK_INT >= 23) b.foreground = SymbolDrawable(b.context, symbol, toggle = true)
        else b.text = symbol
    }

    fun check(b: CompoundButton, round: Boolean = false) {
        b.buttonDrawable = CheckDrawable(b.context, round)
        val dp = b.resources.displayMetrics.density
        b.compoundDrawablePadding = (8 * dp).toInt()
    }

    /** A round on/off button: a ring around a domed face that lights up in the theme color when on. */
    fun light(b: CompoundButton) {
        b.buttonDrawable = LightDrawable(b.context)
        b.background = null
    }

    /** A settings switch, shown as the same light-up round button as [light] instead of a slider. */
    fun switch(s: Switch) {
        s.thumbDrawable = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        s.trackDrawable = LightDrawable(s.context)
        s.thumbTintList = null
        s.trackTintList = null
        s.switchMinWidth = (44 * s.resources.displayMetrics.density).toInt()
        // Tall enough that the button never gets cut off, whatever the row's padding.
        s.minHeight = (44 * s.resources.displayMetrics.density).toInt() + s.paddingTop + s.paddingBottom
    }
}

/** Base for the stateful drawables below. */
private abstract class StateDrawable(context: Context) : Drawable() {
    protected val dp = context.resources.displayMetrics.density
    protected val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val glow = Theme.glow(context)
    protected val glowCore = Theme.core(context)
    protected var pressed = false
    protected var checked = false
    protected var enabled = true
    protected val burst = Burst { invalidateSelf() }

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val p = android.R.attr.state_pressed in state
        // Selected counts as on, for the toggle keys.
        val c = android.R.attr.state_checked in state || android.R.attr.state_selected in state
        val e = android.R.attr.state_enabled in state
        val changed = p != pressed || c != checked || e != enabled
        pressed = p
        burst.press(p)
        checked = c
        enabled = e
        if (changed) invalidateSelf()
        return changed
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * Where a button's neon outline and its domed face go inside [bounds]: the outline just inside
 * the edge, leaving room for its glow, and the face a little further in.
 */
private fun outlineRect(bounds: android.graphics.Rect, dp: Float) = RectF(bounds).apply { inset(5 * dp, 5 * dp) }

private fun faceRect(bounds: android.graphics.Rect, dp: Float) = outlineRect(bounds, dp).apply { inset(3 * dp, 3 * dp) }

/** A glowing symbol centred on a domed button's face (see [faceRect]). */
private class SymbolDrawable(context: Context, private val symbol: String, private val toggle: Boolean) : StateDrawable(context) {
    override fun draw(canvas: Canvas) {
        val face = faceRect(bounds, dp)
        val cy = face.centerY()
        val size = minOf(face.width(), face.height()) * 0.42f
        val state = when {
            !enabled -> Symbols.DIM
            toggle && !checked -> Symbols.DIM
            else -> Symbols.LIT
        }
        Symbols.draw(canvas, symbol, face.centerX(), cy, size, state, glowCore, glow, dp)
    }
}

/** A symbol on its own, as in the alarm list: lit in the theme color, or dimmed when [lit] is false. */
class SymbolIcon(context: Context, private val symbol: String) : Drawable() {
    private val dp = context.resources.displayMetrics.density
    private val core = Theme.core(context)
    private val glow = Theme.glow(context)
    var lit = true
        set(v) { field = v; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = bounds
        Symbols.draw(canvas, symbol, b.exactCenterX(), b.exactCenterY(), b.height() * 0.62f, if (lit) Symbols.LIT else Symbols.DIM, core, glow, dp)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * The app's symbols, drawn as shapes so they sit exactly centred whatever the phone's fonts:
 * "+" (add), "♪" (sound), "∞" (repeats forever) and "▶✕" (deleted once done; the ✕ is red).
 */
object Symbols {
    const val PLUS = "+"
    const val NOTE = "♪"
    const val FOREVER = "∞"
    const val DELETE = "▶✕"

    const val LIT = 0
    const val DIM = 1

    private val RED = Color.rgb(255, 48, 40)
    private val RED_GLOW = Color.rgb(220, 0, 0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Draws [symbol] centred on ([cx], [cy]); [size] is about the height of a "+". */
    fun draw(canvas: Canvas, symbol: String, cx: Float, cy: Float, size: Float, state: Int, core: Int, glow: Int, dp: Float) {
        val lit = state == LIT
        fun ink(color: Int, glowColor: Int, style: Paint.Style, width: Float = 0f) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = style
            paint.strokeWidth = width
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = if (lit) color else Glow.muted(color)
            if (lit) paint.setShadowLayer(5 * dp, 0f, 0f, glowColor)
        }
        // Each shape is drawn in units of [size] around (0, 0), then moved into place.
        val m = android.graphics.Matrix().apply { setScale(size, size); postTranslate(cx, cy) }
        fun place(p: Path) = p.apply { transform(m) }
        when (symbol) {
            PLUS -> {
                ink(core, glow, Paint.Style.STROKE, size * 0.17f)
                canvas.drawPath(place(Path().apply {
                    moveTo(-0.5f, 0f); lineTo(0.5f, 0f)
                    moveTo(0f, -0.5f); lineTo(0f, 0.5f)
                }), paint)
            }
            NOTE -> {
                // An eighth note: a tilted head, a stem up from its right side, and a flag.
                val note = Path()
                note.addOval(RectF(-0.30f, -0.15f, 0.12f, 0.15f), Path.Direction.CW)
                note.transform(android.graphics.Matrix().apply { setRotate(-22f); postTranslate(-0.11f, 0.42f) })
                note.addRect(RectF(0.02f, -0.55f, 0.11f, 0.38f), Path.Direction.CW)
                note.moveTo(0.02f, -0.55f)
                note.cubicTo(0.12f, -0.30f, 0.46f, -0.28f, 0.36f, 0.06f)
                note.cubicTo(0.34f, -0.12f, 0.24f, -0.20f, 0.06f, -0.24f)
                note.close()
                // Centre the ink itself.
                val r = RectF().also { note.computeBounds(it, true) }
                note.offset(-r.centerX(), -r.centerY())
                ink(core, glow, Paint.Style.FILL)
                canvas.drawPath(place(note), paint)
            }
            FOREVER -> {
                // A lemniscate, 1.5 wide, drawn as one line that passes behind itself in the
                // middle: it stops just short of the crossing and picks up again past it.
                val loop = Path()
                val gap = 0.36
                val from = 1.5 * Math.PI + gap
                val to = 3.5 * Math.PI - gap
                for (i in 0..96) {
                    val t = from + (to - from) * i / 96
                    val d = 1 + Math.sin(t) * Math.sin(t)
                    val x = (0.75 * Math.cos(t) / d).toFloat()
                    val y = (0.75 * Math.sin(t) * Math.cos(t) / d * 1.25).toFloat()
                    if (i == 0) loop.moveTo(x, y) else loop.lineTo(x, y)
                }
                ink(core, glow, Paint.Style.STROKE, size * 0.15f)
                canvas.drawPath(place(loop), paint)
            }
            DELETE -> {
                // A play arrow with a red ✕ over its tip.
                val play = Path().apply {
                    moveTo(-0.72f, -0.42f); lineTo(-0.72f, 0.42f); lineTo(-0.02f, 0f); close()
                }
                ink(core, glow, Paint.Style.FILL)
                paint.pathEffect = android.graphics.CornerPathEffect(size * 0.08f)
                canvas.drawPath(place(play), paint)
                ink(RED, RED_GLOW, Paint.Style.STROKE, size * 0.2f)
                paint.strokeCap = Paint.Cap.SQUARE
                canvas.drawPath(place(Path().apply {
                    moveTo(0.02f, -0.36f); lineTo(0.72f, 0.36f)
                    moveTo(0.72f, -0.36f); lineTo(0.02f, 0.36f)
                }), paint)
            }
        }
    }
}

/**
 * A button drawn as just a neon outline in the theme color, the clean digital look; its glowing
 * text or symbol sits inside. Pressed, it fills with a faint glow. Disabled, or a toggle key
 * that's off, it's a muted outline; a toggle key that's on keeps the faint glow.
 */
private class DomeDrawable(context: Context, private val toggle: Boolean = false) : StateDrawable(context) {
    override fun draw(canvas: Canvas) {
        val lit = enabled && (!toggle || checked)
        val r = outlineRect(bounds, dp)
        val radius = minOf(16 * dp, r.height() * 0.32f)
        if (enabled && toggle && checked) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(40, Color.red(glow), Color.green(glow), Color.blue(glow))
            canvas.drawRoundRect(r, radius, radius, paint)
        }
        if (enabled) burst.draw(canvas, Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }, r, glow, glowCore, paint)
        Neon.outline(canvas, r, radius, lit, glowCore, glow, dp, paint)
    }
}

/**
 * The light that fills a button when it's pressed: it bursts out from the centre to the edges
 * in a moment, its bright front leading, holds while the finger is down, and fades when it's
 * let go. [redraw] is asked for the next frame while it moves.
 */
class Burst(private val redraw: () -> Unit) {
    private var downAt = 0L
    private var upAt = 0L
    private var down = false

    fun press(p: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        if (p && !down) {
            downAt = now
            upAt = 0L
        } else if (!p && down) {
            upAt = now
        }
        down = p
        redraw()
    }

    /** Draws the light inside [shape], whose bounds are [r]. */
    fun draw(canvas: Canvas, shape: Path, r: RectF, glow: Int, core: Int, paint: Paint, strength: Float = 1f) {
        if (downAt == 0L) return
        val now = android.os.SystemClock.uptimeMillis()
        val t = ((now - downAt).toFloat() / SPREAD_MS).coerceIn(0f, 1f)
        val fade = if (down || upAt == 0L) 1f else 1f - ((now - maxOf(upAt, downAt + SPREAD_MS / 2)).toFloat() / FADE_MS).coerceIn(0f, 1f)
        if (fade <= 0f) {
            downAt = 0L
            return
        }
        val grow = 1f - (1f - t) * (1f - t) * (1f - t) // fast out, easing in to the edges
        val reach = Math.hypot(r.width() / 2.0, r.height() / 2.0).toFloat()
        val radius = maxOf(1f, reach * grow)
        fun c(color: Int, a: Float) = Color.argb((a * fade * strength * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = android.graphics.RadialGradient(
            r.centerX(), r.centerY(), radius,
            intArrayOf(c(glow, 0.22f), c(glow, 0.30f), c(core, 0.55f), c(glow, 0f)),
            floatArrayOf(0f, 0.8f, 0.94f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawCircle(r.centerX(), r.centerY(), radius, paint)
        canvas.restore()
        paint.shader = null
        if (t < 1f || fade < 1f) redraw()
    }

    companion object {
        private const val SPREAD_MS = 220L
        private const val FADE_MS = 260L
    }
}

/** The glowing neon line around buttons: lit in the theme color, or muted when off. */
object Neon {
    fun outline(canvas: Canvas, r: RectF, radius: Float, lit: Boolean, core: Int, glow: Int, dp: Float, paint: Paint) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * dp
        paint.color = if (lit) core else Glow.muted(core)
        if (lit) paint.setShadowLayer(5 * dp, 0f, 0f, glow)
        canvas.drawRoundRect(r, radius, radius, paint)
        paint.clearShadowLayer()
    }
}

/** A small domed square (or round, for radio buttons) that sinks in and lights up when checked. */
private class CheckDrawable(context: Context, private val round: Boolean) : StateDrawable(context) {
    private val size = (28 * dp).toInt()

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(canvas: Canvas) {
        val r = RectF(bounds).apply {
            val s = minOf(width(), height()) - 6 * dp
            set(centerX() - s / 2, centerY() - s / 2, centerX() + s / 2, centerY() + s / 2)
        }
        val radius = if (round) r.width() / 2 else 6 * dp
        Dome.draw(canvas, r, Controls.PLASTIC, checked || pressed, dp, radius = radius, castShadow = !checked)
        if (!checked) return

        // Lit from inside: a soft blue glow, then a bright check mark (or dot).
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            r.centerX(), r.centerY(), r.width() * 0.6f,
            intArrayOf(Color.argb(150, Color.red(glow), Color.green(glow), Color.blue(glow)), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(r, radius, radius, paint)
        paint.shader = null
        paint.color = glowCore
        paint.setShadowLayer(4 * dp, 0f, 0f, glow)
        if (round) {
            canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.2f, paint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.6f * dp
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            val w = r.width()
            canvas.drawPath(Path().apply {
                moveTo(r.left + w * 0.24f, r.top + w * 0.52f)
                lineTo(r.left + w * 0.43f, r.top + w * 0.70f)
                lineTo(r.left + w * 0.77f, r.top + w * 0.32f)
            }, paint)
        }
        paint.clearShadowLayer()
    }
}

/** [Controls.light]: a neon ring with a glowing dot in the middle when on, empty when off. */
private class LightDrawable(context: Context) : StateDrawable(context) {
    private val size = (44 * dp).toInt()

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val outer = minOf(bounds.width(), bounds.height()) / 2f - 5 * dp
        paint.reset()
        paint.isAntiAlias = true
        burst.draw(canvas, Path().apply { addCircle(cx, cy, outer, Path.Direction.CW) }, RectF(cx - outer, cy - outer, cx + outer, cy + outer), glow, glowCore, paint)
        paint.reset()
        paint.isAntiAlias = true
        // The ring.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * dp
        paint.color = if (checked) glowCore else Glow.muted(glowCore)
        if (checked) paint.setShadowLayer(5 * dp, 0f, 0f, glow)
        canvas.drawCircle(cx, cy, outer, paint)
        if (!checked) return paint.clearShadowLayer()
        // The light.
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, outer * 0.5f, paint)
        paint.clearShadowLayer()
    }
}
