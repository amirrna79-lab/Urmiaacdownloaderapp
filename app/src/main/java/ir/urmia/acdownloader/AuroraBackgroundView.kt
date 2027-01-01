package ir.urmia.acdownloader

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ultra-lightweight live animated aurora orb background (zero image bloat, 60fps smooth).
 */
class AuroraBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var running = false
    private val frameDelayMs = 33L // ~30fps: silky smooth yet super battery-friendly

    private val isDark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            t += 0.022f
            invalidate()
            postDelayed(this, frameDelayMs)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        running = false
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Base color
        canvas.drawColor(if (isDark) 0xFF050814.toInt() else 0xFFECF3FA.toInt())

        val c1 = if (isDark) 0x4400E5FF else 0x330EA5E9
        val c2 = if (isDark) 0x40A855F7 else 0x2E8B5CF6
        val c3 = if (isDark) 0x3810B981 else 0x2810B981
        val c4 = if (isDark) 0x28FB7185 else 0x22F43F5E

        drawOrb(canvas, w * (0.22f + 0.16f * sin(t)), h * (0.16f + 0.09f * cos(t * 0.8f)), w * 0.72f, c1)
        drawOrb(canvas, w * (0.82f + 0.14f * cos(t * 0.9f)), h * (0.34f + 0.12f * sin(t * 0.7f)), w * 0.68f, c2)
        drawOrb(canvas, w * (0.32f + 0.18f * sin(t * 0.6f + 1.4f)), h * (0.76f + 0.10f * cos(t * 0.9f)), w * 0.75f, c3)
        drawOrb(canvas, w * (0.80f + 0.10f * cos(t * 1.1f + 2.1f)), h * (0.86f + 0.06f * sin(t * 1.2f)), w * 0.50f, c4)
    }

    private fun drawOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        paint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(color, color and 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, paint)
    }
}
