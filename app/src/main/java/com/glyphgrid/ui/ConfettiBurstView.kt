package com.glyphgrid.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import java.util.Random

/**
 * Lightweight zero-allocation confetti burst overlay triggered when a puzzle is solved.
 */
class ConfettiBurstView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Particle {
        var x = 0f
        var y = 0f
        var vx = 0f
        var vy = 0f
        var size = 0f
        var color = 0
    }

    private val palette = intArrayOf(
        0xFF4F46E5.toInt(), 0xFF0EA5E9.toInt(), 0xFF10B981.toInt(),
        0xFFF59E0B.toInt(), 0xFFEC4899.toInt()
    )
    private val particles = Array(36) { Particle() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rng = Random()
    private var progress = 1f
    private var animator: ValueAnimator? = null

    fun burst() {
        if (width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height * 0.36f
        val dp = resources.displayMetrics.density
        for (p in particles) {
            p.x = cx
            p.y = cy
            val angle = rng.nextDouble() * Math.PI * 2.0
            val speed = (3f + rng.nextFloat() * 7f) * dp
            p.vx = (Math.cos(angle) * speed).toFloat()
            p.vy = (Math.sin(angle) * speed - 3f * dp).toFloat()
            p.size = (4f + rng.nextFloat() * 5f) * dp
            p.color = palette[rng.nextInt(palette.size)]
        }
        progress = 0f
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 950L
            addUpdateListener { anim ->
                progress = anim.animatedValue as Float
                val dpStep = resources.displayMetrics.density * 0.38f
                for (p in particles) {
                    p.x += p.vx
                    p.y += p.vy
                    p.vy += dpStep
                }
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (progress >= 1f) return
        val alpha = ((1f - progress) * 255).toInt().coerceIn(0, 255)
        for (p in particles) {
            paint.color = p.color
            paint.alpha = alpha
            canvas.drawCircle(p.x, p.y, p.size * (1f - progress * 0.35f), paint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
    }
}
