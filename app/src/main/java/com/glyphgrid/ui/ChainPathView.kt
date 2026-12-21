package com.glyphgrid.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.glyphgrid.R
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.MathEvaluator

/**
 * Custom Canvas View for CHAIN_PATH levels:
 * Renders a vibrant flow track: [Start] → (op val) → ... → [Target]
 * with live running intermediate values and tap-to-fill blank operand slots.
 */
class ChainPathView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var engine: HybridPuzzleEngine? = null
    private var selectedStepIndex: Int? = null
    private var highlightedStepIndex: Int? = null
    private var divisionSymbol: String = "÷"
    private var accentColor: Int = ContextCompat.getColor(context, R.color.accent_primary)
    private var fontMult: Float = 1.0f

    var onStepTapped: ((Int) -> Unit)? = null

    private val stepRects = HashMap<Int, RectF>()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(9f, 7f), 0f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun bind(
        engine: HybridPuzzleEngine,
        selectedStepIndex: Int?,
        highlightedStepIndex: Int?,
        divisionSymbol: String,
        accentColor: Int,
        fontMult: Float
    ) {
        this.engine = engine
        this.selectedStepIndex = selectedStepIndex
        this.highlightedStepIndex = highlightedStepIndex
        this.divisionSymbol = divisionSymbol
        this.accentColor = accentColor
        this.fontMult = fontMult
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val steps = engine?.puzzle?.chainPuzzle?.steps?.size ?: 3
        val dp = resources.displayMetrics.density
        val rowH = 66f * dp
        val desired = ((steps + 2) * rowH + 24f * dp).toInt()
        setMeasuredDimension(w, desired)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val eng = engine ?: return
        val ch = eng.puzzle.chainPuzzle ?: return
        val dp = resources.displayMetrics.density

        stepRects.clear()
        val totals = eng.getChainRunningTotals()
        val surface = ContextCompat.getColor(context, R.color.bg_surface)
        val surfaceAlt = ContextCompat.getColor(context, R.color.bg_surface_alt)
        val borderCol = ContextCompat.getColor(context, R.color.border_subtle)
        val txtCol = ContextCompat.getColor(context, R.color.text_primary)
        val subCol = ContextCompat.getColor(context, R.color.text_secondary)
        val solvedCol = ContextCompat.getColor(context, R.color.state_solved)
        val solvedBg = ContextCompat.getColor(context, R.color.state_solved_bg)
        val errCol = ContextCompat.getColor(context, R.color.state_error)
        val errBg = ContextCompat.getColor(context, R.color.state_error_bg)
        val amberCol = ContextCompat.getColor(context, R.color.accent_amber)

        val cx = width / 2f
        val rowH = 66f * dp
        var curY = 28f * dp

        // Start Pill
        val startRect = RectF(cx - 88f * dp, curY - 22f * dp, cx + 88f * dp, curY + 22f * dp)
        fillPaint.color = accentColor
        canvas.drawRoundRect(startRect, 22f * dp, 22f * dp, fillPaint)
        textPaint.color = ContextCompat.getColor(context, R.color.on_accent)
        textPaint.textSize = 15f * dp * fontMult.coerceAtMost(1.12f)
        canvas.drawText("START: ${ch.startValue}", cx, curY + 5f * dp, textPaint)

        for (i in ch.steps.indices) {
            val step = ch.steps[i]
            val prevY = curY + 22f * dp
            curY += rowH
            val nextTop = curY - 23f * dp

            linePaint.color = borderCol
            linePaint.strokeWidth = 2.5f * dp
            canvas.drawLine(cx, prevY, cx, nextTop, linePaint)

            val box = RectF(cx - 122f * dp, nextTop, cx + 122f * dp, curY + 23f * dp)
            val isBlank = step.isBlank
            if (isBlank) stepRects[i] = box

            val valPlaced = eng.getChainStepValue(i)
            val wrong = eng.isChainStepWrong(i)
            val isSel = i == selectedStepIndex
            val isHint = i == highlightedStepIndex
            val opSym = MathEvaluator.formatOp(step.op, divisionSymbol)

            fillPaint.color = when {
                wrong -> errBg
                isBlank && valPlaced != null && !eng.hideErrorsUntilSubmit -> solvedBg
                isBlank -> surface
                else -> surfaceAlt
            }
            canvas.drawRoundRect(box, 14f * dp, 14f * dp, fillPaint)

            if (wrong) {
                dashPaint.color = errCol
                dashPaint.strokeWidth = 2.2f * dp
                canvas.drawRoundRect(box, 14f * dp, 14f * dp, dashPaint)
            } else {
                strokePaint.color = when {
                    isHint -> amberCol
                    isSel -> accentColor
                    isBlank && valPlaced != null && !eng.hideErrorsUntilSubmit -> solvedCol
                    else -> borderCol
                }
                strokePaint.strokeWidth = if (isSel || isHint) 2.6f * dp else 1.4f * dp
                canvas.drawRoundRect(box, 14f * dp, 14f * dp, strokePaint)
            }

            val valueText = valPlaced?.toString() ?: "?"
            textPaint.color = when {
                wrong -> errCol
                isBlank && valPlaced == null -> accentColor
                else -> txtCol
            }
            textPaint.textSize = 17f * dp * fontMult.coerceAtMost(1.14f)
            canvas.drawText("$opSym  $valueText", cx - 22f * dp, curY + 6f * dp, textPaint)

            // Running total badge on right side of step box
            val runningStr = totals.getOrNull(i)?.let { "→ $it" } ?: "→ ?"
            subPaint.color = subCol
            subPaint.textSize = 12f * dp
            canvas.drawText(runningStr, box.right - 34f * dp, curY + 4f * dp, subPaint)
        }

        // Target Pill
        val lastLineTop = curY + 23f * dp
        curY += rowH
        val targetRect = RectF(cx - 98f * dp, curY - 22f * dp, cx + 98f * dp, curY + 22f * dp)
        linePaint.color = borderCol
        linePaint.strokeWidth = 2.5f * dp
        canvas.drawLine(cx, lastLineTop, cx, targetRect.top, linePaint)

        val finalVal = totals.lastOrNull()
        val targetMatched = finalVal == ch.targetValue && eng.isSolved
        fillPaint.color = if (targetMatched) solvedCol else surfaceAlt
        canvas.drawRoundRect(targetRect, 22f * dp, 22f * dp, fillPaint)
        strokePaint.color = if (targetMatched) solvedCol else accentColor
        strokePaint.strokeWidth = 2f * dp
        canvas.drawRoundRect(targetRect, 22f * dp, 22f * dp, strokePaint)

        textPaint.color = if (targetMatched) ContextCompat.getColor(context, R.color.on_accent) else txtCol
        textPaint.textSize = 15f * dp * fontMult.coerceAtMost(1.12f)
        canvas.drawText("TARGET: ${ch.targetValue}", cx, curY + 5f * dp, textPaint)
        contentDescription = "Chain relay from ${ch.startValue} to ${ch.targetValue}"
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            for ((idx, rect) in stepRects) {
                if (rect.contains(event.x, event.y)) {
                    onStepTapped?.invoke(idx)
                    performClick()
                    return true
                }
            }
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
