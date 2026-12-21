package app.sathi

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

private fun withAlpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

/**
 * The big mic button. Light look: green button with soft pulsing rings.
 * Dark look: a glowing orb. Drawn by hand, so no image files are needed.
 */
class MicView(ctx: Context, private val dark: Boolean, private val accent: Int) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var pulse = 0f
    private var anim: ValueAnimator? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = true
        isFocusable = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1400
        a.repeatMode = ValueAnimator.REVERSE
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    private fun drawMic(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        val u = size / 24f
        glyph.color = color
        glyph.strokeWidth = 1.9f * u
        val ox = cx - 12f * u
        val oy = cy - 12f * u
        canvas.drawRoundRect(RectF(ox + 9f * u, oy + 3f * u, ox + 15f * u, oy + 14f * u), 3f * u, 3f * u, glyph)
        canvas.drawArc(RectF(ox + 5f * u, oy + 4f * u, ox + 19f * u, oy + 18f * u), 0f, 180f, false, glyph)
        canvas.drawLine(ox + 12f * u, oy + 18f * u, ox + 12f * u, oy + 21f * u, glyph)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 2f

        if (!dark) {
            fill.shader = null
            fill.clearShadowLayer()
            fill.color = withAlpha(accent, 30)
            canvas.drawCircle(cx, cy, r * (0.90f + 0.08f * pulse), fill)
            fill.color = withAlpha(accent, 52)
            canvas.drawCircle(cx, cy, r * (0.76f + 0.06f * pulse), fill)
            fill.color = accent
            fill.setShadowLayer(r * 0.10f, 0f, r * 0.05f, withAlpha(accent, 110))
            canvas.drawCircle(cx, cy, r * 0.60f, fill)
            fill.clearShadowLayer()
            drawMic(canvas, cx, cy, r * 0.62f, Color.WHITE)
        } else {
            ring.strokeWidth = r * 0.012f + 2f
            ring.color = withAlpha(accent, 70)
            canvas.drawCircle(cx, cy, r * (0.92f + 0.06f * pulse), ring)
            ring.color = withAlpha(accent, 110)
            canvas.drawCircle(cx, cy, r * (0.82f + 0.05f * pulse), ring)

            val ro = r * (0.66f + 0.03f * pulse)
            fill.setShadowLayer(r * 0.35f, 0f, 0f, withAlpha(accent, 150))
            fill.shader = RadialGradient(
                cx, cy, ro,
                intArrayOf(accent, 0xFF7C5CFF.toInt()),
                floatArrayOf(0f, 0.78f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, ro, fill)
            fill.clearShadowLayer()
            fill.shader = RadialGradient(
                cx - ro * 0.32f, cy - ro * 0.40f, ro * 0.55f,
                intArrayOf(withAlpha(Color.WHITE, 140), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, ro, fill)
            fill.shader = null
            drawMic(canvas, cx, cy, r * 0.46f, Color.parseColor("#0B1020"))
        }
    }
}

/** Moving sound bars shown while listening (light look). */
class WaveView(ctx: Context, private val color: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var anim: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1100
        a.repeatCount = ValueAnimator.INFINITE
        a.interpolator = LinearInterpolator()
        a.addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        anim = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val n = 9
        val d = resources.displayMetrics.density
        val barW = 6f * d
        val gap = 6f * d
        val total = n * barW + (n - 1) * gap
        val startX = (width - total) / 2f
        paint.color = color
        for (i in 0 until n) {
            val f = 0.5 + 0.5 * sin(2.0 * PI * (phase + i / n.toDouble()))
            val bh = height * (0.3f + 0.7f * f.toFloat())
            val left = startX + i * (barW + gap)
            val top = (height - bh) / 2f
            canvas.drawRoundRect(RectF(left, top, left + barW, top + bh), barW / 2f, barW / 2f, paint)
        }
    }
}
