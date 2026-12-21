package com.glyphgrid.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Animated geometric centerpiece emblem adapting smoothly to both
 * Midnight Cosmic (Dark Mode) and Studio Daylight (Light Mode).
 */
class GlyphHeroEmblemView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var phase = 0f
    private var animator: ValueAnimator? = null
    private var accentColor: Int = 0xFF6366F1.toInt()

    private val starPoints = floatArrayOf(
        0.12f, 0.18f, 0.85f, 0.14f, 0.24f, 0.72f, 0.78f, 0.68f,
        0.08f, 0.45f, 0.91f, 0.42f, 0.36f, 0.12f, 0.66f, 0.85f,
        0.18f, 0.88f, 0.82f, 0.28f, 0.45f, 0.92f, 0.55f, 0.08f
    )
    private val orbitSyms = arrayOf("+", "×", "÷", "◈")

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val polyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val polyEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val symPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val polyPath = Path()
    private val innerPath = Path()
    private var lastAuraRadius = -1f
    private var lastDarkState: Boolean? = null

    fun setAccentColor(color: Int) {
        this.accentColor = color
        lastAuraRadius = -1f
        invalidate()
    }

    fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 14_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val dp = resources.displayMetrics.density
        val r = minOf(width, height) * 0.31f
        if (r <= 0f) return

        val isDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        // Twinkling starfield / geometric blueprint dots
        starPaint.color = if (isDark) 0xFFFFFFFF.toInt() else 0xFF4F46E5.toInt()
        for (i in starPoints.indices step 2) {
            val sx = starPoints[i] * width
            val sy = starPoints[i + 1] * height
            val baseAlpha = if (isDark) 70 else 35
            val alpha = (baseAlpha + 95 * kotlin.math.abs(kotlin.math.sin((phase * 6.28 + i).toDouble()))).toInt()
            starPaint.alpha = alpha
            canvas.drawCircle(sx, sy, (1.2f + (i % 3) * 0.5f) * dp, starPaint)
        }

        // Soft radial aura
        val auraR = r * 1.9f
        if (lastAuraRadius != auraR || lastDarkState != isDark) {
            lastAuraRadius = auraR
            lastDarkState = isDark
            val colors = if (isDark) {
                intArrayOf(0x55FBBF24, 0x336366F1, 0x000B0F20)
            } else {
                intArrayOf(0x44F59E0B, 0x264F46E5, 0x00F1F5FE)
            }
            auraPaint.shader = RadialGradient(
                cx, cy, auraR,
                colors,
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, auraR, auraPaint)

        // Subtle orbital rings
        ringPaint.color = if (isDark) 0x4438BDF8 else 0x440284C7
        ringPaint.strokeWidth = 1.2f * dp
        canvas.drawCircle(cx, cy, r * 1.38f, ringPaint)
        ringPaint.color = if (isDark) 0x33FBBF24 else 0x44D97706
        canvas.drawCircle(cx, cy, r * 1.66f, ringPaint)

        val floatY = (kotlin.math.sin(phase * Math.PI * 2.0 * 2.0) * 4f * dp).toFloat()
        val pCy = cy + floatY

        // Faceted Geometric Hexagon Core
        polyPath.reset()
        innerPath.reset()
        for (i in 0 until 6) {
            val ang = Math.toRadians((i * 60.0) - 90.0)
            val px = cx + (r * kotlin.math.cos(ang)).toFloat()
            val py = pCy + (r * kotlin.math.sin(ang)).toFloat()
            if (i == 0) polyPath.moveTo(px, py) else polyPath.lineTo(px, py)
        }
        polyPath.close()

        polyFillPaint.color = if (isDark) 0xFF1A2447.toInt() else 0xFFFFFFFF.toInt()
        canvas.drawPath(polyPath, polyFillPaint)
        polyEdgePaint.color = accentColor
        polyEdgePaint.strokeWidth = 2.4f * dp
        canvas.drawPath(polyPath, polyEdgePaint)

        // Inner golden diamond sigil
        val ir = r * 0.50f
        innerPath.moveTo(cx, pCy - ir)
        innerPath.lineTo(cx + ir, pCy)
        innerPath.lineTo(cx, pCy + ir)
        innerPath.lineTo(cx - ir, pCy)
        innerPath.close()

        polyFillPaint.color = if (isDark) 0x33FBBF24 else 0x26F59E0B
        canvas.drawPath(innerPath, polyFillPaint)
        polyEdgePaint.color = if (isDark) 0xFFFBBF24.toInt() else 0xFFD97706.toInt()
        polyEdgePaint.strokeWidth = 2.0f * dp
        canvas.drawPath(innerPath, polyEdgePaint)

        // Center glowing dot
        starPaint.color = if (isDark) 0xFFFDE047.toInt() else 0xFFD97706.toInt()
        starPaint.alpha = 240
        canvas.drawCircle(cx, pCy, 5.5f * dp, starPaint)

        // Orbiting math symbols
        symPaint.textSize = 13f * dp
        for (i in orbitSyms.indices) {
            val ang = phase * Math.PI * 2.0 + i * (Math.PI / 2.0)
            val ox = cx + (r * 1.38f * kotlin.math.cos(ang)).toFloat()
            val oy = cy + (r * 1.38f * kotlin.math.sin(ang)).toFloat()
            polyFillPaint.color = if (isDark) 0xFF141B35.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawCircle(ox, oy, 11f * dp, polyFillPaint)
            polyEdgePaint.color = if (i % 2 == 0) {
                if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt()
            } else {
                if (isDark) 0xFFFBBF24.toInt() else 0xFFD97706.toInt()
            }
            polyEdgePaint.strokeWidth = 1.2f * dp
            canvas.drawCircle(ox, oy, 11f * dp, polyEdgePaint)
            symPaint.color = if (isDark) 0xFFF8FAFC.toInt() else 0xFF0F172A.toInt()
            canvas.drawText(orbitSyms[i], ox, oy - (symPaint.descent() + symPaint.ascent()) / 2f, symPaint)
        }
    }
}
