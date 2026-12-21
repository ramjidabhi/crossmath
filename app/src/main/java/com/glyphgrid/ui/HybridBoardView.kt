package com.glyphgrid.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.glyphgrid.R
import com.glyphgrid.engine.CellType
import com.glyphgrid.engine.Coord
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.MathEvaluator
import com.glyphgrid.engine.PuzzleCell

/**
 * Single-Canvas Hybrid Cross-Equation Grid View.
 * Ultra-fast on 1 GB RAM devices (zero nested ViewGroups), supports:
 *  - Large responsive tap targets
 *  - Explicit PEMDAS binding bars beneath × / ÷ priority groups
 *  - Colorblind-safe shape+color states (rivets, ✓ solved badges, ! error dashes, ◈ conduit icons)
 *  - 2x2 pencil scratchpad notes inside blank cells
 */
class HybridBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var engine: HybridPuzzleEngine? = null
    private var selectedCoord: Coord? = null
    private var highlightedCoord: Coord? = null
    private var showPemdasBars: Boolean = true
    private var divisionSymbol: String = "÷"
    private var accentColor: Int = ContextCompat.getColor(context, R.color.accent_primary)
    private var fontMult: Float = 1.0f

    var onCellTapped: ((Coord) -> Unit)? = null
    var onLayoutMeasured: (() -> Unit)? = null

    private val cellRects = HashMap<Coord, RectF>()
    private val solvedCells = HashSet<Coord>()
    private val windowLoc = IntArray(2)
    private var cellSizePx = 0f
    private var startX = 0f
    private var startY = 0f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(9f, 7f), 0f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT }
    private val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val pemdasPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    fun bind(
        engine: HybridPuzzleEngine,
        selectedCoord: Coord?,
        highlightedCoord: Coord?,
        showPemdasBars: Boolean,
        divisionSymbol: String,
        accentColor: Int,
        fontMult: Float
    ) {
        this.engine = engine
        this.selectedCoord = selectedCoord
        this.highlightedCoord = highlightedCoord
        this.showPemdasBars = showPemdasBars
        this.divisionSymbol = divisionSymbol
        this.accentColor = accentColor
        this.fontMult = fontMult
        requestLayout()
        invalidate()
    }

    fun getCellCenterInWindow(coord: Coord): PointF? {
        val r = cellRects[coord] ?: return null
        getLocationInWindow(windowLoc)
        return PointF(windowLoc[0] + r.centerX(), windowLoc[1] + r.centerY())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val eng = engine
        if (eng == null) {
            setMeasuredDimension(w, w / 2)
            return
        }
        val dp = resources.displayMetrics.density
        val cols = eng.puzzle.cols
        val rows = eng.puzzle.rows
        val maxCellByWidth = (w - 16f * dp) / cols
        val maxCell = 56f * dp
        val cSize = minOf(maxCellByWidth, maxCell)
        val desiredH = (rows * cSize + 18f * dp).toInt()
        setMeasuredDimension(w, desiredH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val eng = engine ?: return
        val puzzle = eng.puzzle
        val dp = resources.displayMetrics.density

        cellRects.clear()
        val availW = width - 16f * dp
        val availH = height - 16f * dp
        cellSizePx = minOf(availW / puzzle.cols, availH / puzzle.rows, 56f * dp)
        val totalW = cellSizePx * puzzle.cols
        val totalH = cellSizePx * puzzle.rows
        startX = (width - totalW) / 2f
        startY = (height - totalH) / 2f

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
        val amberCol = ContextCompat.getColor(context, R.color.accent_amber)

        // Track cells belonging to any solved equation
        solvedCells.clear()
        for (eq in puzzle.equations) {
            if (eng.isEquationSolved(eq)) {
                solvedCells.addAll(eq.operandCells)
                solvedCells.add(eq.resultCell)
            }
        }
        contentDescription = "Equation grid ${puzzle.rows} by ${puzzle.cols}, ${puzzle.equations.count { eng.isEquationSolved(it) }} of ${puzzle.equations.size} solved"

        val pad = cellSizePx * 0.07f
        val corner = 8f * dp

        for (cell in puzzle.cells) {
            val l = startX + cell.coord.c * cellSizePx + pad
            val t = startY + cell.coord.r * cellSizePx + pad
            val r = l + cellSizePx - pad * 2
            val b = t + cellSizePx - pad * 2
            val rect = cellRects.getOrPut(cell.coord) { RectF() }
            rect.set(l, t, r, b)

            when (cell.type) {
                CellType.OPERATOR, CellType.EQUALS -> {
                    textPaint.color = subCol
                    textPaint.textSize = (cellSizePx * 0.44f) * fontMult.coerceAtMost(1.12f)
                    val sym = if (cell.type == CellType.EQUALS) "=" else MathEvaluator.formatOp(cell.op ?: "+", divisionSymbol)
                    canvas.drawText(sym, rect.centerX(), rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
                }

                CellType.RESULT -> {
                    val eqDone = cell.coord in solvedCells
                    fillPaint.color = if (eqDone) solvedBg else surfaceAlt
                    canvas.drawRoundRect(rect, corner, corner, fillPaint)
                    strokePaint.color = if (eqDone) solvedCol else borderCol
                    strokePaint.strokeWidth = 1.2f * dp
                    canvas.drawRoundRect(rect, corner, corner, strokePaint)

                    val resStr = cell.value?.toString() ?: ""
                    textPaint.color = if (eqDone) solvedCol else txtCol
                    val baseResSize = (cellSizePx * 0.36f) * fontMult.coerceAtMost(1.12f)
                    textPaint.textSize = if (resStr.length >= 3) baseResSize * 0.82f else baseResSize
                    canvas.drawText(resStr, rect.centerX(), rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)

                    if (eqDone) {
                        badgePaint.color = solvedCol
                        badgePaint.textSize = 9.5f * dp
                        canvas.drawText("✓", rect.right - 3f * dp, rect.top + 10f * dp, badgePaint)
                    }
                }

                CellType.NUMBER_FIXED, CellType.NUMBER_INPUT, CellType.CONDUIT -> {
                    drawOperandCell(
                        canvas, eng, cell, rect, corner, dp,
                        cell.coord == selectedCoord,
                        cell.coord == highlightedCoord,
                        cell.coord in solvedCells,
                        surfaceColor, surfaceAlt, borderCol, txtCol, subCol,
                        solvedCol, solvedBg, errCol, errBg, conduitCol, conduitBg, amberCol
                    )
                }

                CellType.EMPTY -> Unit
            }
        }

        // Draw explicit PEMDAS binding bars under [b op2 c] whenever op1 is +/- and op2 is */÷
        if (showPemdasBars) {
            pemdasPaint.color = amberCol
            pemdasPaint.strokeWidth = 2.6f * dp
            for (eq in puzzle.equations) {
                if (eq.pemdasRight && eq.operandCells.size == 3) {
                    val rStart = cellRects[eq.operandCells[1]] ?: continue
                    val rEnd = cellRects[eq.operandCells[2]] ?: continue
                    if (eq.direction == "H") {
                        val y = rStart.bottom + 2.2f * dp
                        canvas.drawLine(rStart.left + 4f * dp, y, rEnd.right - 4f * dp, y, pemdasPaint)
                    } else {
                        val x = rStart.left - 2.2f * dp
                        canvas.drawLine(x, rStart.top + 4f * dp, x, rEnd.bottom - 4f * dp, pemdasPaint)
                    }
                }
            }
        }

        onLayoutMeasured?.invoke()
    }

    private fun drawOperandCell(
        canvas: Canvas,
        eng: HybridPuzzleEngine,
        cell: PuzzleCell,
        rect: RectF,
        corner: Float,
        dp: Float,
        isSelected: Boolean,
        isHinted: Boolean,
        isInSolvedEq: Boolean,
        surfaceColor: Int,
        surfaceAlt: Int,
        borderCol: Int,
        txtCol: Int,
        subCol: Int,
        solvedCol: Int,
        solvedBg: Int,
        errCol: Int,
        errBg: Int,
        conduitCol: Int,
        conduitBg: Int,
        amberCol: Int
    ) {
        val valNum = eng.getDisplayValue(cell.coord)
        val isWrong = eng.isCellWrong(cell.coord)
        val isConduit = cell.type == CellType.CONDUIT
        val isFeed = cell.feedsNodeId != null
        val isFixed = cell.type == CellType.NUMBER_FIXED

        fillPaint.color = when {
            isWrong -> errBg
            isInSolvedEq && !isFixed -> solvedBg
            isConduit -> conduitBg
            isFixed -> surfaceAlt
            else -> surfaceColor
        }
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        if (isWrong) {
            dashPaint.color = errCol
            dashPaint.strokeWidth = 2f * dp
            canvas.drawRoundRect(rect, corner, corner, dashPaint)
        } else {
            strokePaint.color = when {
                isHinted -> amberCol
                isSelected -> accentColor
                isConduit -> conduitCol
                isInSolvedEq -> solvedCol
                else -> borderCol
            }
            strokePaint.strokeWidth = when {
                isSelected || isHinted -> 2.6f * dp
                isConduit -> 1.8f * dp
                else -> 1.2f * dp
            }
            canvas.drawRoundRect(rect, corner, corner, strokePaint)
        }

        // Colorblind-safe corner symbols
        if (isFixed) {
            fillPaint.color = subCol
            canvas.drawCircle(rect.left + 5f * dp, rect.top + 5f * dp, 1.8f * dp, fillPaint)
        } else if (isConduit) {
            badgePaint.color = conduitCol
            badgePaint.textSize = 9.5f * dp
            canvas.drawText("◈", rect.right - 3f * dp, rect.top + 10f * dp, badgePaint)
        } else if (isFeed) {
            badgePaint.color = accentColor
            badgePaint.textSize = 9.5f * dp
            canvas.drawText("↗", rect.right - 3f * dp, rect.top + 10f * dp, badgePaint)
        }

        if (isWrong) {
            badgePaint.color = errCol
            badgePaint.textSize = 10f * dp
            canvas.drawText("!", rect.left + 9f * dp, rect.top + 10f * dp, badgePaint)
        }

        if (valNum != null) {
            textPaint.color = when {
                isWrong -> errCol
                isInSolvedEq && !isFixed -> solvedCol
                isConduit -> conduitCol
                else -> txtCol
            }
            val valStr = valNum.toString()
            val baseValSize = (cellSizePx * 0.40f) * fontMult.coerceAtMost(1.14f)
            textPaint.textSize = if (valStr.length >= 3) baseValSize * 0.82f else baseValSize
            canvas.drawText(valStr, rect.centerX(), rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
        } else {
            // Render pencil notes (up to 4 compact digits) or conduit placeholder
            val notes = eng.getNotes(cell.coord)
            if (notes.isNotEmpty()) {
                notePaint.color = subCol
                notePaint.textSize = (cellSizePx * 0.22f)
                val list = notes.sorted().take(4)
                list.forEachIndexed { idx, n ->
                    val nx = rect.left + rect.width() * (if (idx % 2 == 0) 0.30f else 0.70f)
                    val ny = rect.top + rect.height() * (if (idx < 2) 0.36f else 0.76f)
                    canvas.drawText(n.toString(), nx, ny, notePaint)
                }
            } else if (isConduit) {
                textPaint.color = conduitCol
                textPaint.textSize = cellSizePx * 0.32f
                canvas.drawText("◈", rect.centerX(), rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            for ((coord, rect) in cellRects) {
                if (rect.contains(event.x, event.y)) {
                    val cell = engine?.getCell(coord)
                    if (cell?.type == CellType.NUMBER_INPUT || cell?.type == CellType.CONDUIT) {
                        onCellTapped?.invoke(coord)
                        performClick()
                        return true
                    }
                }
            }
        }
        return event.action == MotionEvent.ACTION_DOWN || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
