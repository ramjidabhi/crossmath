package com.glyphgrid.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.glyphgrid.R
import com.glyphgrid.engine.ClueNode
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.NodeShape

/**
 * Custom Canvas view rendering Geometric Clue Nodes (Triangle, Ring, Diamond, Bridge)
 * with 2 solved worked examples on the left + 1 interactive Target figure on the right.
 * Supports multi-node puzzles, selection highlight, colorblind-safe states, and conduit port coords.
 */
class ClueNodeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var engine: HybridPuzzleEngine? = null
    private var selectedNodeId: String? = null
    private var highlightedNodeId: String? = null
    private var accentColor: Int = ContextCompat.getColor(context, R.color.accent_primary)
    private var fontMult: Float = 1.0f

    var onNodeSelected: ((String) -> Unit)? = null
    var onLayoutMeasured: (() -> Unit)? = null

    private val nodeBounds = HashMap<String, RectF>()
    private val nodeOutputPorts = HashMap<String, PointF>()
    private val nodeInputPorts = HashMap<String, PointF>()
    private val scratchPath = Path()
    private val scratchRect = RectF()
    private val scratchPts = Array(4) { PointF() }
    private val windowLoc = IntArray(2)

    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun bind(
        engine: HybridPuzzleEngine,
        selectedNodeId: String?,
        highlightedNodeId: String?,
        accentColor: Int,
        fontMult: Float
    ) {
        this.engine = engine
        this.selectedNodeId = selectedNodeId
        this.highlightedNodeId = highlightedNodeId
        this.accentColor = accentColor
        this.fontMult = fontMult
        invalidate()
    }

    fun getOutputPortInWindow(nodeId: String): PointF? {
        val local = nodeOutputPorts[nodeId] ?: return null
        getLocationInWindow(windowLoc)
        return PointF(windowLoc[0] + local.x, windowLoc[1] + local.y)
    }

    fun getInputPortInWindow(nodeId: String): PointF? {
        val local = nodeInputPorts[nodeId] ?: return null
        getLocationInWindow(windowLoc)
        return PointF(windowLoc[0] + local.x, windowLoc[1] + local.y)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val eng = engine
        val count = eng?.puzzle?.nodes?.size ?: 1
        val isStandaloneSigil = eng?.puzzle?.category == com.glyphgrid.engine.PuzzleCategory.PATTERN_SIGIL
        val dp = resources.displayMetrics.density
        val basePerNode = when {
            isStandaloneSigil -> 188f
            count >= 2 -> 106f
            else -> 118f
        }
        val perNodeH = (basePerNode * dp * fontMult.coerceAtMost(1.10f)).toInt()
        val desiredH = (count * perNodeH + (count - 1).coerceAtLeast(0) * (6 * dp).toInt()).coerceAtLeast((114 * dp).toInt())
        setMeasuredDimension(w, desiredH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val eng = engine ?: return
        val nodes = eng.puzzle.nodes
        if (nodes.isEmpty()) return

        nodeBounds.clear()
        nodeOutputPorts.clear()
        nodeInputPorts.clear()

        val dp = resources.displayMetrics.density
        val gap = 8f * dp
        val cardH = (height - gap * (nodes.size - 1)) / nodes.size.toFloat()

        val surfaceColor = ContextCompat.getColor(context, R.color.bg_surface)
        val surfaceAlt = ContextCompat.getColor(context, R.color.bg_surface_alt)
        val borderCol = ContextCompat.getColor(context, R.color.border_subtle)
        val txtCol = ContextCompat.getColor(context, R.color.text_primary)
        val subCol = ContextCompat.getColor(context, R.color.text_secondary)
        val solvedCol = ContextCompat.getColor(context, R.color.state_solved)
        val solvedBg = ContextCompat.getColor(context, R.color.state_solved_bg)
        val errCol = ContextCompat.getColor(context, R.color.state_error)
        val errBg = ContextCompat.getColor(context, R.color.state_error_bg)
        val conduitCol = ContextCompat.getColor(context, R.color.conduit_glow)
        val conduitBg = ContextCompat.getColor(context, R.color.conduit_bg)

        contentDescription = nodes.joinToString("; ") { n ->
            val a = eng.getNodeAnswer(n.id)?.toString() ?: "unsolved"
            "Clue Node ${n.id} ${n.shape.name}, answer $a"
        }

        nodes.forEachIndexed { idx, node ->
            val top = idx * (cardH + gap)
            val rect = nodeBounds.getOrPut(node.id) { RectF() }
            rect.set(2f * dp, top + 1f * dp, width - 2f * dp, top + cardH - 1f * dp)

            val isSelected = node.id == selectedNodeId
            val isHinted = node.id == highlightedNodeId
            val ans = eng.getNodeAnswer(node.id)
            val wrong = eng.isNodeWrong(node.id)
            val ready = eng.isNodeReadyForInput(node.id)
            val isCorrect = ans != null && !wrong && !eng.hideErrorsUntilSubmit && ans == node.targetAnswer

            cardPaint.color = surfaceColor
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, cardPaint)

            strokePaint.color = when {
                isHinted -> ContextCompat.getColor(context, R.color.accent_amber)
                isSelected -> accentColor
                wrong -> errCol
                isCorrect -> solvedCol
                else -> borderCol
            }
            strokePaint.strokeWidth = if (isSelected || isHinted) 2.5f * dp else 1.2f * dp
            canvas.drawRoundRect(rect, 14f * dp, 14f * dp, strokePaint)

            // Header badge on top-left
            subTextPaint.color = subCol
            subTextPaint.textSize = 11f * dp * fontMult
            subTextPaint.textAlign = Paint.Align.LEFT
            val header = if (ready) "${node.id} • ${node.shape.name.lowercase().replaceFirstChar { it.uppercase() }}"
            else "${node.id} • Waiting on ↗ Grid"
            canvas.drawText(header, rect.left + 12f * dp, rect.top + 16f * dp, subTextPaint)

            // Layout: 2 compact examples on left 56%, arrow, active target on right 38%
            val bodyTop = rect.top + 22f * dp
            val bodyBottom = rect.bottom - 6f * dp
            val bodyH = bodyBottom - bodyTop
            val exWidth = rect.width() * 0.27f

            node.examples.take(2).forEachIndexed { exIdx, ex ->
                val cx = rect.left + 10f * dp + exWidth * (exIdx + 0.5f)
                val cy = bodyTop + bodyH * 0.52f
                val r = minOf(exWidth * 0.42f, bodyH * 0.42f)
                drawGeometryFigure(
                    canvas, node.shape, cx, cy, r,
                    ex.inputs.map { it.toString() }, ex.output.toString(),
                    surfaceAlt, borderCol, surfaceColor, txtCol, subCol,
                    isTarget = false, isWrong = false, isCorrect = false, dp = dp
                )
            }

            // Divider arrow "→"
            subTextPaint.textAlign = Paint.Align.CENTER
            subTextPaint.color = accentColor
            subTextPaint.textSize = 16f * dp * fontMult
            canvas.drawText("→", rect.left + rect.width() * 0.59f, bodyTop + bodyH * 0.56f, subTextPaint)

            // Active Target figure on right
            val targetCx = rect.left + rect.width() * 0.80f
            val targetCy = bodyTop + bodyH * 0.52f
            val targetR = minOf(rect.width() * 0.17f, bodyH * 0.46f)

            val resolvedInputs = eng.getResolvedNodeInputs(node.id)
            val inputLabels = resolvedInputs.map { it?.toString() ?: "◈" }
            val coreLabel = ans?.toString() ?: "?"

            val coreBg = when {
                wrong -> errBg
                isCorrect -> solvedBg
                isSelected -> conduitBg
                else -> surfaceAlt
            }
            val coreStroke = when {
                wrong -> errCol
                isCorrect -> solvedCol
                isSelected -> accentColor
                else -> conduitCol
            }

            drawGeometryFigure(
                canvas, node.shape, targetCx, targetCy, targetR,
                inputLabels, coreLabel,
                coreBg, coreStroke, surfaceColor, txtCol, accentColor,
                isTarget = true, isWrong = wrong, isCorrect = isCorrect, dp = dp
            )

            // Record conduit ports for ConduitOverlayView
            nodeOutputPorts[node.id] = PointF(targetCx, rect.bottom - 2f * dp)
            nodeInputPorts[node.id] = PointF(targetCx - targetR * 0.9f, rect.bottom - 2f * dp)
        }

        onLayoutMeasured?.invoke()
    }

    private fun drawGeometryFigure(
        canvas: Canvas,
        shape: NodeShape,
        cx: Float,
        cy: Float,
        r: Float,
        inputs: List<String>,
        coreText: String,
        coreFill: Int,
        outlineCol: Int,
        bgFill: Int,
        textCol: Int,
        coreTextCol: Int,
        isTarget: Boolean,
        isWrong: Boolean,
        isCorrect: Boolean,
        dp: Float
    ) {
        val pts: List<PointF> = when (shape) {
            NodeShape.TRIANGLE -> listOf(
                PointF(cx, cy - r * 0.92f),
                PointF(cx - r * 0.95f, cy + r * 0.72f),
                PointF(cx + r * 0.95f, cy + r * 0.72f)
            )
            NodeShape.RING -> listOf(
                PointF(cx, cy - r * 0.92f),
                PointF(cx - r * 0.95f, cy + r * 0.42f),
                PointF(cx + r * 0.95f, cy + r * 0.42f)
            )
            NodeShape.BRIDGE -> listOf(
                PointF(cx - r * 0.95f, cy - r * 0.55f),
                PointF(cx, cy - r * 0.85f),
                PointF(cx + r * 0.95f, cy - r * 0.55f)
            )
            NodeShape.DIAMOND -> listOf(
                PointF(cx, cy - r * 0.95f),
                PointF(cx, cy + r * 0.95f),
                PointF(cx - r * 0.98f, cy),
                PointF(cx + r * 0.98f, cy)
            )
        }

        // Draw connecting frame
        strokePaint.color = outlineCol
        strokePaint.strokeWidth = (if (isTarget) 2.0f else 1.2f) * dp
        if (shape == NodeShape.RING) {
            canvas.drawCircle(cx, cy, r * 0.85f, strokePaint)
        } else {
            val path = scratchPath
            path.reset()
            when (shape) {
                NodeShape.TRIANGLE -> {
                    path.moveTo(pts[0].x, pts[0].y)
                    path.lineTo(pts[1].x, pts[1].y)
                    path.lineTo(pts[2].x, pts[2].y)
                    path.close()
                }
                NodeShape.DIAMOND -> {
                    path.moveTo(pts[0].x, pts[0].y)
                    path.lineTo(pts[3].x, pts[3].y)
                    path.lineTo(pts[1].x, pts[1].y)
                    path.lineTo(pts[2].x, pts[2].y)
                    path.close()
                }
                NodeShape.BRIDGE -> {
                    path.moveTo(pts[0].x, pts[0].y)
                    path.lineTo(pts[1].x, pts[1].y)
                    path.lineTo(pts[2].x, pts[2].y)
                    path.lineTo(cx, cy + r * 0.25f)
                    path.close()
                }
                else -> {}
            }
            canvas.drawPath(path, strokePaint)
        }

        // Draw outer input pills
        val pillR = (if (isTarget) 13.5f else 11f) * dp * fontMult.coerceAtMost(1.12f)
        val basePillText = (if (isTarget) 12.5f else 10.5f) * dp * fontMult.coerceAtMost(1.12f)
        pts.forEachIndexed { idx, p ->
            val label = inputs.getOrElse(idx) { "" }
            fillPaint.color = bgFill
            canvas.drawCircle(p.x, p.y, pillR, fillPaint)
            if (label == "◈") {
                dashPaint.color = outlineCol
                dashPaint.strokeWidth = 1.4f * dp
                canvas.drawCircle(p.x, p.y, pillR, dashPaint)
            } else {
                strokePaint.color = outlineCol
                strokePaint.strokeWidth = 1.1f * dp
                canvas.drawCircle(p.x, p.y, pillR, strokePaint)
            }
            textPaint.color = textCol
            textPaint.textSize = if (label.length >= 3) basePillText * 0.80f else basePillText
            canvas.drawText(label, p.x, p.y - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
        }

        // Draw center Core badge
        val coreY = if (shape == NodeShape.BRIDGE) cy + r * 0.35f else cy + (if (shape == NodeShape.TRIANGLE) r * 0.14f else 0f)
        val coreR = (if (isTarget) 15.5f else 12f) * dp * fontMult.coerceAtMost(1.12f)
        fillPaint.color = coreFill
        canvas.drawCircle(cx, coreY, coreR, fillPaint)

        if (isWrong) {
            dashPaint.color = outlineCol
            dashPaint.strokeWidth = 2f * dp
            canvas.drawCircle(cx, coreY, coreR, dashPaint)
        } else {
            strokePaint.color = outlineCol
            strokePaint.strokeWidth = (if (isTarget) 2.2f else 1.2f) * dp
            canvas.drawCircle(cx, coreY, coreR, strokePaint)
        }

        textPaint.color = if (isTarget) coreTextCol else textCol
        textPaint.textSize = (if (isTarget) 14f else 11f) * dp * fontMult.coerceAtMost(1.12f)
        val coreDisplay = when {
            isCorrect && isTarget -> "$coreText✓"
            isWrong && isTarget -> "$coreText!"
            else -> coreText
        }
        canvas.drawText(coreDisplay, cx, coreY - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            for ((id, rect) in nodeBounds) {
                if (rect.contains(event.x, event.y)) {
                    onNodeSelected?.invoke(id)
                    performClick()
                    return true
                }
            }
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
