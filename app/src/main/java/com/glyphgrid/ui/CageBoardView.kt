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
import com.glyphgrid.engine.Coord
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.MathEvaluator

/**
 * Custom Canvas View for CAGE_DEDUCTION (3x3 / 4x4 Latin-Square Arithmetic Cages).
 * Draws colorful cage tint regions, thick outer cage borders, top-left target badges (e.g., 12×, 5+),
 * 2x2 pencil notes, and colorblind-safe error indicators.
 */
class CageBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var engine: HybridPuzzleEngine? = null
    private var selectedCoord: Coord? = null
    private var highlightedCoord: Coord? = null
    private var divisionSymbol: String = "÷"
    private var accentColor: Int = ContextCompat.getColor(context, R.color.accent_primary)
    private var fontMult: Float = 1.0f

    var onCellTapped: ((Coord) -> Unit)? = null

    private val cellRects = HashMap<Coord, RectF>()
    private val cageTintsLight = intArrayOf(
        0xFFEEF2FF.toInt(), 0xFFECFDF5.toInt(), 0xFFFFFBEB.toInt(),
        0xFFE0F2FE.toInt(), 0xFFFCE7F3.toInt(), 0xFFF3E8FF.toInt()
    )
    private val cageTintsDark = intArrayOf(
        0xFF1E294B.toInt(), 0xFF12332B.toInt(), 0xFF332914.toInt(),
        0xFF132D42.toInt(), 0xFF38192D.toInt(), 0xFF2B1D42.toInt()
    )

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val thinStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val cageStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val cluePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        isFakeBoldText = true
    }
    private val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun bind(
        engine: HybridPuzzleEngine,
        selectedCoord: Coord?,
        highlightedCoord: Coord?,
        divisionSymbol: String,
        accentColor: Int,
        fontMult: Float
    ) {
        this.engine = engine
        this.selectedCoord = selectedCoord
        this.highlightedCoord = highlightedCoord
        this.divisionSymbol = divisionSymbol
        this.accentColor = accentColor
        this.fontMult = fontMult
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val n = engine?.puzzle?.cagePuzzle?.size ?: 3
        val dp = resources.displayMetrics.density
        val cell = minOf((w - 28f * dp) / n, 84f * dp)
        val h = (cell * n + 20f * dp).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val eng = engine ?: return
        val cp = eng.puzzle.cagePuzzle ?: return
        val n = cp.size
        val dp = resources.displayMetrics.density

        cellRects.clear()
        val cell = minOf((width - 28f * dp) / n, (height - 16f * dp) / n, 84f * dp)
        val startX = (width - cell * n) / 2f
        val startY = (height - cell * n) / 2f

        val isDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val tints = if (isDark) cageTintsDark else cageTintsLight
        val borderCol = ContextCompat.getColor(context, R.color.border_subtle)
        val txtCol = ContextCompat.getColor(context, R.color.text_primary)
        val subCol = ContextCompat.getColor(context, R.color.text_secondary)
        val errCol = ContextCompat.getColor(context, R.color.state_error)
        val errBg = ContextCompat.getColor(context, R.color.state_error_bg)
        val amberCol = ContextCompat.getColor(context, R.color.accent_amber)

        // Map each cell to its cage index & top-left anchor cell
        val cageIndexMap = HashMap<Coord, Int>()
        val cageAnchorMap = HashMap<Coord, String>()
        cp.cages.forEachIndexed { idx, cg ->
            val anchor = cg.cells.minWithOrNull(compareBy<Coord> { it.r }.thenBy { it.c })!!
            val opStr = if (cg.op == "=") "" else MathEvaluator.formatOp(cg.op, divisionSymbol)
            cageAnchorMap[anchor] = "${cg.target}$opStr"
            for (c in cg.cells) cageIndexMap[c] = idx
        }

        for (r in 0 until n) {
            for (c in 0 until n) {
                val coord = Coord(r, c)
                val l = startX + c * cell
                val t = startY + r * cell
                val rect = cellRects.getOrPut(coord) { RectF() }
                rect.set(l, t, l + cell, t + cell)

                val cIdx = cageIndexMap[coord] ?: 0
                val wrong = eng.isCellWrong(coord)
                fillPaint.color = if (wrong) errBg else tints[cIdx % tints.size]
                canvas.drawRect(rect, fillPaint)

                thinStroke.color = borderCol
                thinStroke.strokeWidth = 1f * dp
                canvas.drawRect(rect, thinStroke)
            }
        }

        // Draw thick cage boundaries
        cageStroke.color = txtCol
        cageStroke.strokeWidth = 2.6f * dp
        for (r in 0 until n) {
            for (c in 0 until n) {
                val coord = Coord(r, c)
                val rect = cellRects[coord]!!
                val myCage = cageIndexMap[coord]
                if (r == 0 || cageIndexMap[Coord(r - 1, c)] != myCage) {
                    canvas.drawLine(rect.left, rect.top, rect.right, rect.top, cageStroke)
                }
                if (r == n - 1 || cageIndexMap[Coord(r + 1, c)] != myCage) {
                    canvas.drawLine(rect.left, rect.bottom, rect.right, rect.bottom, cageStroke)
                }
                if (c == 0 || cageIndexMap[Coord(r, c - 1)] != myCage) {
                    canvas.drawLine(rect.left, rect.top, rect.left, rect.bottom, cageStroke)
                }
                if (c == n - 1 || cageIndexMap[Coord(r, c + 1)] != myCage) {
                    canvas.drawLine(rect.right, rect.top, rect.right, rect.bottom, cageStroke)
                }
            }
        }

        // Draw selection/hint highlights, clue labels, digits & notes
        for (r in 0 until n) {
            for (c in 0 until n) {
                val coord = Coord(r, c)
                val rect = cellRects[coord]!!
                val isSelected = coord == selectedCoord
                val isHinted = coord == highlightedCoord
                val wrong = eng.isCellWrong(coord)

                if (isSelected || isHinted) {
                    cageStroke.color = if (isHinted) amberCol else accentColor
                    cageStroke.strokeWidth = 3.2f * dp
                    canvas.drawRect(rect.left + 2f * dp, rect.top + 2f * dp, rect.right - 2f * dp, rect.bottom - 2f * dp, cageStroke)
                } else if (wrong) {
                    dashPaint.color = errCol
                    dashPaint.strokeWidth = 2.2f * dp
                    canvas.drawRect(rect.left + 3f * dp, rect.top + 3f * dp, rect.right - 3f * dp, rect.bottom - 3f * dp, dashPaint)
                }

                cageAnchorMap[coord]?.let { label ->
                    cluePaint.color = txtCol
                    cluePaint.textSize = (cell * 0.22f) * fontMult.coerceAtMost(1.10f)
                    canvas.drawText(label, rect.left + 5f * dp, rect.top + cluePaint.textSize + 3f * dp, cluePaint)
                }

                val digit = eng.getCageValue(coord)
                if (digit != null) {
                    valPaint.color = if (wrong) errCol else txtCol
                    valPaint.textSize = (cell * 0.44f) * fontMult.coerceAtMost(1.12f)
                    canvas.drawText(digit.toString(), rect.centerX(), rect.centerY() + valPaint.textSize * 0.36f, valPaint)
                } else {
                    val notes = eng.getNotes(coord)
                    if (notes.isNotEmpty()) {
                        notePaint.color = subCol
                        notePaint.textSize = cell * 0.20f
                        notes.sorted().take(4).forEachIndexed { idx, d ->
                            val nx = rect.left + rect.width() * (if (idx % 2 == 0) 0.32f else 0.68f)
                            val ny = rect.top + rect.height() * (if (idx < 2) 0.50f else 0.84f)
                            canvas.drawText(d.toString(), nx, ny, notePaint)
                        }
                    }
                }
            }
        }
        contentDescription = "Balance Cages ${n}x${n} grid"
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            for ((coord, rect) in cellRects) {
                if (rect.contains(event.x, event.y)) {
                    onCellTapped?.invoke(coord)
                    performClick()
                    return true
                }
            }
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
