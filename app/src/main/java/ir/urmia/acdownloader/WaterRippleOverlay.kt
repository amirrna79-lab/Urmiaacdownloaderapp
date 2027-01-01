package ir.urmia.acdownloader

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Coin-drop-on-water concentric ripple overlay triggered from any tap coordinate.
 * Never consumes touch events so buttons and scrolling stay 100% responsive.
 */
class WaterRippleOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Ripple(
        val x: Float,
        val y: Float,
        val startMs: Long,
        val durationMs: Long = 720L,
        val maxRadius: Float = 260f
    )

    private val ripples = mutableListOf<Ripple>()
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val isDark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    fun spawn(x: Float, y: Float) {
        if (ripples.size > 8) ripples.removeAt(0)
        val density = resources.displayMetrics.density
        ripples.add(Ripple(x, y, System.currentTimeMillis(), maxRadius = 115f * density))
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (ripples.isEmpty()) return

        val now = System.currentTimeMillis()
        val baseRgb = if (isDark) 0x38BDF8 else 0x0284C7
        val iter = ripples.iterator()

        while (iter.hasNext()) {
            val r = iter.next()
            val p = ((now - r.startMs).toFloat() / r.durationMs.toFloat())
            if (p >= 1f) {
                iter.remove()
                continue
            }
            // Smooth ease-out curve like a water wave slowing down
            val eased = 1f - (1f - p) * (1f - p) * (1f - p)
            val radius = r.maxRadius * eased
            val alpha = ((1f - p) * (if (isDark) 170 else 145)).toInt().coerceIn(0, 255)

            // Soft center splash
            fillPaint.color = ((alpha / 5) shl 24) or baseRgb
            canvas.drawCircle(r.x, r.y, radius * 0.55f, fillPaint)

            // Primary expanding wave ring
            ringPaint.strokeWidth = (4.5f * (1f - p) + 1.2f) * resources.displayMetrics.density * 0.5f
            ringPaint.color = (alpha shl 24) or baseRgb
            canvas.drawCircle(r.x, r.y, radius, ringPaint)

            // Secondary inner concentric wave (coin-drop feel)
            if (p > 0.14f) {
                val p2 = ((p - 0.14f) / 0.86f).coerceIn(0f, 1f)
                val eased2 = 1f - (1f - p2) * (1f - p2)
                val alpha2 = ((1f - p2) * (if (isDark) 115 else 95)).toInt().coerceIn(0, 255)
                ringPaint.strokeWidth = (2.5f * (1f - p2) + 0.8f) * resources.displayMetrics.density * 0.5f
                ringPaint.color = (alpha2 shl 24) or 0xA855F7
                canvas.drawCircle(r.x, r.y, r.maxRadius * 0.7f * eased2, ringPaint)
            }
        }

        if (ripples.isNotEmpty()) {
            postInvalidateOnAnimation()
        }
    }
}
