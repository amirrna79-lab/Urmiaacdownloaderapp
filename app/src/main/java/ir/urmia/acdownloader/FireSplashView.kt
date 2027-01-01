package ir.urmia.acdownloader

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sleek futuristic Neon-Glass Aurora launch intro.
 * Deep midnight canvas, cyan-violet-emerald prism emblem, drifting starfield,
 * sweeping arc progress ring, and smooth light-beam sheen across "Rna dl".
 */
class FireSplashView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Star(
        val angle: Float,
        var dist: Float,
        val speed: Float,
        val size: Float,
        val color: Int
    )

    private val stars = mutableListOf<Star>()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x24FFFFFF
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glassFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x18FFFFFF
    }
    private val diamondPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        letterSpacing = 0.14f
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF94A3B8.toInt()
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.08f
    }
    private val creditPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8038BDF8.toInt()
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.30f
        isFakeBoldText = true
    }

    private val arcRect = RectF()
    private val hexPath = Path()
    private var t = 0f
    private var startTimeMs = 0L
    private var totalDurationMs = 2850L
    private var playing = false
    private val rng = Random(2027)

    fun startSplash(durationMs: Long = 2850L, onFinish: () -> Unit = {}) {
        visibility = VISIBLE
        alpha = 1f
        playing = true
        t = 0f
        startTimeMs = System.currentTimeMillis()
        totalDurationMs = durationMs
        stars.clear()
        val colors = intArrayOf(0xFF38BDF8.toInt(), 0xFFA78BFA.toInt(), 0xFF34D399.toInt(), 0xFFFFFFFF.toInt())
        repeat(56) {
            stars.add(
                Star(
                    angle = rng.nextFloat() * 6.283f,
                    dist = 0.08f + rng.nextFloat() * 0.92f,
                    speed = 0.0045f + rng.nextFloat() * 0.0085f,
                    size = 1.2f + rng.nextFloat() * 2.4f,
                    color = colors[rng.nextInt(colors.size)]
                )
            )
        }
        postInvalidateOnAnimation()

        postDelayed({
            animate()
                .alpha(0f)
                .scaleX(1.04f)
                .scaleY(1.04f)
                .setDuration(420L)
                .withEndAction {
                    playing = false
                    visibility = GONE
                    scaleX = 1f
                    scaleY = 1f
                    onFinish()
                }
                .start()
        }, durationMs)
    }

    override fun onDetachedFromWindow() {
        playing = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.44f
        val d = resources.displayMetrics.density
        val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
        val eased = 1f - (1f - progress) * (1f - progress) * (1f - progress)
        t += 0.045f

        // Deep cosmic obsidian-indigo backdrop
        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(0xFF030712.toInt(), 0xFF0B1120.toInt(), 0xFF09051A.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Subtle dual drifting aurora glows
        val maxSide = w.coerceAtLeast(h)
        val ax = cx + sin(t * 0.9f) * 48f * d
        val ay = cy + cos(t * 0.7f) * 32f * d
        auraPaint.shader = RadialGradient(
            ax, ay, 185f * d,
            intArrayOf(0x5522D3EE, 0x26A855F7, 0x00030712),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(ax, ay, 185f * d, auraPaint)

        val bx = cx - sin(t * 0.75f) * 58f * d
        val by = cy + 60f * d + sin(t * 0.6f) * 26f * d
        auraPaint.shader = RadialGradient(
            bx, by, 165f * d,
            intArrayOf(0x3834D399, 0x226366F1, 0x00030712),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(bx, by, 165f * d, auraPaint)

        // Soft parallax starlight field radiating outward
        for (s in stars) {
            s.dist += s.speed
            if (s.dist > 1.0f) s.dist = 0.06f
            val r = s.dist * maxSide * 0.56f
            val sx = cx + cos(s.angle) * r
            val sy = cy + sin(s.angle) * r
            val a = ((1f - s.dist) * 200f).toInt().coerceIn(0, 220)
            starPaint.color = (a shl 24) or (s.color and 0x00FFFFFF)
            canvas.drawCircle(sx, sy, s.size * d * (0.5f + 0.5f * s.dist), starPaint)
        }

        // Translucent glass center disc
        val discR = 72f * d * (0.94f + 0.06f * eased)
        canvas.drawCircle(cx, cy, discR, glassFillPaint)

        // Rotating futuristic hexagon prism
        hexPath.reset()
        val hexR = 54f * d
        val rot = t * 0.45f
        for (i in 0 until 6) {
            val ang = rot + i * (Math.PI / 3.0).toFloat()
            val px = cx + cos(ang) * hexR
            val py = cy + sin(ang) * hexR
            if (i == 0) hexPath.moveTo(px, py) else hexPath.lineTo(px, py)
        }
        hexPath.close()
        diamondPaint.strokeWidth = 2.2f * d
        diamondPaint.shader = LinearGradient(
            cx - hexR, cy - hexR, cx + hexR, cy + hexR,
            intArrayOf(0xFF22D3EE.toInt(), 0xFFA78BFA.toInt(), 0xFF34D399.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(hexPath, diamondPaint)

        // Clean circular sweep progress ring
        val ringR = 84f * d
        arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)
        trackRingPaint.strokeWidth = 3f * d
        canvas.drawArc(arcRect, 0f, 360f, false, trackRingPaint)

        arcPaint.strokeWidth = 4.2f * d
        arcPaint.shader = LinearGradient(
            arcRect.left, arcRect.top, arcRect.right, arcRect.bottom,
            intArrayOf(0xFF22D3EE.toInt(), 0xFFC084FC.toInt(), 0xFF34D399.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawArc(arcRect, -90f, eased * 360f, false, arcPaint)

        // Brand title with soft cyan glow
        val titleAlpha = (eased * 255f).toInt().coerceIn(80, 255)
        titlePaint.alpha = titleAlpha
        titlePaint.textSize = 36f * d
        titlePaint.setShadowLayer(18f * d, 0f, 0f, 0xAA22D3EE.toInt())
        canvas.drawText("Rna dl", cx, cy + 12f * d, titlePaint)

        // Crisp percentage & minimal subtitle
        val pct = (eased * 100f).toInt().coerceIn(0, 100)
        subPaint.textSize = 12.5f * d
        canvas.drawText("$pct%  •  آماده برای شروع", cx, cy + 122f * d, subPaint)

        // Footer credit
        creditPaint.textSize = 11f * d
        canvas.drawText("amirrna", cx, h - 28f * d, creditPaint)

        if (playing) {
            postInvalidateOnAnimation()
        }
    }
}
