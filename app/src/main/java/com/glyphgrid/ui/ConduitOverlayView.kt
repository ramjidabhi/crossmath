package com.glyphgrid.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.glyphgrid.R

/**
 * Draws smooth Bezier conduit wires connecting Geometric Clue Nodes to Grid Cells,
 * clipped cleanly to the scrollable play viewport so wires never overlap HUD or Input Deck.
 */
class ConduitOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    data class ConduitWire(
        val fromWindow: PointF,
        val toWindow: PointF,
        val active: Boolean,
        val isFeedToNode: Boolean
    )

    private var wires: List<ConduitWire> = emptyList()
    private var clipWindowRect: RectF? = null
    private val wirePath = Path()
    private val localLoc = IntArray(2)
    private val clipLocal = RectF()

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setWires(wires: List<ConduitWire>, clipWindowRect: RectF? = null) {
        this.wires = wires
        this.clipWindowRect = clipWindowRect
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (wires.isEmpty()) return

        getLocationInWindow(localLoc)
        val saveCount = canvas.save()
        clipWindowRect?.let { cw ->
            clipLocal.set(
                cw.left - localLoc[0],
                cw.top - localLoc[1],
                cw.right - localLoc[0],
                cw.bottom - localLoc[1]
            )
            canvas.clipRect(clipLocal)
        }

        val dp = resources.displayMetrics.density
        val colOut = ContextCompat.getColor(context, R.color.conduit_glow)
        val colFeed = ContextCompat.getColor(context, R.color.accent_amber)

        for (w in wires) {
            val sx = w.fromWindow.x - localLoc[0]
            val sy = w.fromWindow.y - localLoc[1]
            val ex = w.toWindow.x - localLoc[0]
            val ey = w.toWindow.y - localLoc[1]

            val midY = (sy + ey) / 2f
            wirePath.reset()
            wirePath.moveTo(sx, sy)
            wirePath.cubicTo(sx, midY, ex, midY, ex, ey)

            val color = if (w.isFeedToNode) colFeed else colOut
            if (w.active) {
                activePaint.color = color
                activePaint.alpha = 185
                activePaint.strokeWidth = 2.6f * dp
                canvas.drawPath(wirePath, activePaint)
            } else {
                idlePaint.color = color
                idlePaint.alpha = 125
                idlePaint.strokeWidth = 2.0f * dp
                canvas.drawPath(wirePath, idlePaint)
            }

            dotPaint.color = color
            dotPaint.alpha = 225
            canvas.drawCircle(sx, sy, 3.8f * dp, dotPaint)
            canvas.drawCircle(ex, ey, 3.8f * dp, dotPaint)
        }
        canvas.restoreToCount(saveCount)
    }
}
