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
        b.setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt())
        b.textSize = 26f
        // One line always: longer words like RESUME shrink a little to fit.
        b.maxLines = 1
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            b.setAutoSizeTextTypeUniformWithConfiguration(10, 26, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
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

    override fun isStateful() = true

    override fun onStateChange(state: IntArray): Boolean {
        val p = android.R.attr.state_pressed in state
        // Selected counts as on, for the toggle keys.
        val c = android.R.attr.state_checked in state || android.R.attr.state_selected in state
        val e = android.R.attr.state_enabled in state
        val changed = p != pressed || c != checked || e != enabled
        pressed = p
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

/** A glowing symbol centred on a domed button's face (see [DomeDrawable] for its insets). */
private class SymbolDrawable(context: Context, private val symbol: String, private val toggle: Boolean) : StateDrawable(context) {
    override fun draw(canvas: Canvas) {
        val face = RectF(bounds).apply { inset(4 * dp, 3 * dp); bottom -= 3 * dp }
        val down = pressed || (toggle && checked)
        val cy = face.centerY() + if (down) 1.5f * dp else 0f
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
            paint.color = if (lit) color else (color and 0x00FFFFFF) or 0x4C000000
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

/** A domed grey button face; the button's own glowing text sits on top. */
private class DomeDrawable(context: Context, private val toggle: Boolean = false) : StateDrawable(context) {
    override fun draw(canvas: Canvas) {
        // Leave room around the face for the cast shadow.
        val r = RectF(bounds).apply { inset(4 * dp, 3 * dp); bottom -= 3 * dp }
        // A toggle key is darker while off, and stays pressed in while on.
        val dark = !enabled || (toggle && !checked)
        val base = if (dark) Dome.shade(Controls.PLASTIC, 0.7f) else Controls.PLASTIC
        Dome.draw(canvas, r, base, pressed || !enabled || (toggle && checked), dp, radius = minOf(18 * dp, r.height() * 0.4f))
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

/** [Controls.light]: a ring, and inside it a domed button whose centre glows when on. */
private class LightDrawable(context: Context) : StateDrawable(context) {
    private val size = (44 * dp).toInt()

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val outer = minOf(bounds.width(), bounds.height()) / 2f - 4 * dp
        val dim = Color.rgb(78, 81, 89)
        // The ring.
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.6f * dp
        paint.color = if (checked) glowCore else dim
        if (checked) paint.setShadowLayer(5 * dp, 0f, 0f, glow)
        canvas.drawCircle(cx, cy, outer, paint)
        paint.clearShadowLayer()
        // The button inside, pressed in while on.
        val r = outer - 5 * dp
        val face = RectF(cx - r, cy - r, cx + r, cy + r)
        Dome.draw(canvas, face, Controls.PLASTIC, checked || pressed, dp, radius = r, castShadow = false)
        if (!checked) return
        // Lit from inside.
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(glowCore, glowCore, Color.argb(0, Color.red(glow), Color.green(glow), Color.blue(glow))),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        paint.setShadowLayer(6 * dp, 0f, 0f, glow)
        canvas.drawCircle(cx, cy, r * 0.82f, paint)
        paint.shader = null
        paint.clearShadowLayer()
    }
}
