package com.glyphgrid.engine

/**
 * Unified Pure-Kotlin Puzzle State Machine supporting all 5 GlyphGrid categories:
 *  - CROSS_GRID
 *  - PATTERN_SIGIL
 *  - HYBRID_CONDUIT
 *  - CAGE_DEDUCTION
 *  - CHAIN_PATH
 */
class HybridPuzzleEngine(
    val puzzle: PuzzleSpec,
    val playMode: PlayMode = PlayMode.CAMPAIGN,
    val hideErrorsUntilSubmit: Boolean = (playMode == PlayMode.ENDLESS_MASTERY)
) {

    data class Snapshot(
        val placedValues: Map<Coord, Int>,
        val nodeAnswers: Map<String, Int>,
        val chainInputs: Map<Int, Int>,
        val pencilNotes: Map<Coord, Set<Int>>
    )

    private val cellMap: Map<Coord, PuzzleCell> = puzzle.cells.associateBy { it.coord }
    private val nodeMap: Map<String, ClueNode> = puzzle.nodes.associateBy { it.id }

    private val fixedValues: Map<Coord, Int> = puzzle.cells
        .filter { it.type == CellType.NUMBER_FIXED && it.value != null }
        .associate { it.coord to it.value!! }

    private val placedValues = LinkedHashMap<Coord, Int>()
    private val nodeAnswers = LinkedHashMap<String, Int>()
    private val chainInputs = LinkedHashMap<Int, Int>() // stepIndex -> placed tile
    private val pencilNotes = LinkedHashMap<Coord, LinkedHashSet<Int>>()

    private val undoStack = ArrayList<Snapshot>()
    private val redoStack = ArrayList<Snapshot>()

    var movesCount: Int = 0
        private set
    var mistakesCount: Int = 0
        private set
    var hintsUsedCount: Int = 0
        private set
    var isSolved: Boolean = false
        private set
    var lastSubmittedDiagnostics: List<EquationDiagnostic> = emptyList()
        private set

    fun getCell(coord: Coord): PuzzleCell? = cellMap[coord]

    fun getDisplayValue(coord: Coord): Int? =
        fixedValues[coord] ?: placedValues[coord]

    fun getCageValue(coord: Coord): Int? = placedValues[coord]

    fun getChainStepValue(stepIdx: Int): Int? {
        val ch = puzzle.chainPuzzle ?: return null
        val step = ch.steps.getOrNull(stepIdx) ?: return null
        return if (step.isBlank) chainInputs[stepIdx] else step.operand
    }

    fun getChainRunningTotals(): List<Int?> {
        val ch = puzzle.chainPuzzle ?: return emptyList()
        val totals = ArrayList<Int?>()
        var cur: Int? = ch.startValue
        for (i in ch.steps.indices) {
            val st = ch.steps[i]
            val v = getChainStepValue(i)
            cur = if (cur != null && v != null) MathEvaluator.applyOp(cur, st.op, v) else null
            totals.add(cur)
        }
        return totals
    }

    fun getNodeAnswer(nodeId: String): Int? = nodeAnswers[nodeId]

    fun getNotes(coord: Coord): Set<Int> = pencilNotes[coord]?.toSet() ?: emptySet()

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun getResolvedNodeInputs(nodeId: String): List<Int?> {
        val node = nodeMap[nodeId] ?: return emptyList()
        return node.targetInputs.map { slot ->
            when (slot) {
                is NodeInputSlot.Literal -> slot.value
                is NodeInputSlot.CellFeed -> getDisplayValue(slot.coord)
                is NodeInputSlot.NodeFeed -> nodeAnswers[slot.sourceNodeId]
            }
        }
    }

    fun isNodeReadyForInput(nodeId: String): Boolean =
        getResolvedNodeInputs(nodeId).none { it == null }

    fun getRemainingTrayCounts(): Map<Int, Int> {
        val counts = LinkedHashMap<Int, Int>()
        for (v in puzzle.tray) {
            counts[v] = (counts[v] ?: 0) + 1
        }
        if (puzzle.category == PuzzleCategory.CHAIN_PATH) {
            for ((_, v) in chainInputs) {
                val cur = counts[v] ?: 0
                if (cur > 0) counts[v] = cur - 1
            }
        } else {
            for ((coord, v) in placedValues) {
                val cell = cellMap[coord]
                if (cell?.type == CellType.NUMBER_INPUT) {
                    val cur = counts[v] ?: 0
                    if (cur > 0) counts[v] = cur - 1
                }
            }
        }
        return counts
    }

    fun getAvailableTrayList(): List<Int> {
        val counts = getRemainingTrayCounts().toMutableMap()
        val list = ArrayList<Int>()
        for (v in puzzle.tray) {
            val rem = counts[v] ?: 0
            if (rem > 0) {
                list.add(v)
                counts[v] = rem - 1
            }
        }
        return list
    }

    private fun pushUndoSnapshot() {
        undoStack.add(
            Snapshot(
                placedValues = LinkedHashMap(placedValues),
                nodeAnswers = LinkedHashMap(nodeAnswers),
                chainInputs = LinkedHashMap(chainInputs),
                pencilNotes = pencilNotes.mapValues { LinkedHashSet(it.value) }
            )
        )
        redoStack.clear()
    }

    fun placeTile(coord: Coord, value: Int): Boolean {
        if (isSolved) return false
        if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION) {
            return placeCageDigit(coord, value)
        }
        val cell = cellMap[coord] ?: return false
        if (cell.type != CellType.NUMBER_INPUT) return false
        if (placedValues[coord] == value) return false

        val avail = getRemainingTrayCounts()
        if ((avail[value] ?: 0) <= 0) return false

        pushUndoSnapshot()
        placedValues[coord] = value
        pencilNotes.remove(coord)
        movesCount++

        if (!hideErrorsUntilSubmit && cell.answer != null && value != cell.answer) {
            mistakesCount++
        }

        reconcileConduits()
        if (!hideErrorsUntilSubmit) checkWinState()
        return true
    }

    fun placeCageDigit(coord: Coord, digit: Int): Boolean {
        if (isSolved) return false
        val cp = puzzle.cagePuzzle ?: return false
        if (coord.r !in 0 until cp.size || coord.c !in 0 until cp.size) return false
        if (digit !in 1..cp.size) return false
        if (placedValues[coord] == digit) return false

        pushUndoSnapshot()
        placedValues[coord] = digit
        pencilNotes.remove(coord)
        movesCount++

        if (!hideErrorsUntilSubmit && digit != cp.solution[coord.r][coord.c]) {
            mistakesCount++
        }
        if (!hideErrorsUntilSubmit) checkWinState()
        return true
    }

    fun placeChainTile(stepIndex: Int, value: Int): Boolean {
        if (isSolved) return false
        val ch = puzzle.chainPuzzle ?: return false
        val step = ch.steps.getOrNull(stepIndex) ?: return false
        if (!step.isBlank) return false
        if (chainInputs[stepIndex] == value) return false

        val avail = getRemainingTrayCounts()
        if ((avail[value] ?: 0) <= 0) return false

        pushUndoSnapshot()
        chainInputs[stepIndex] = value
        movesCount++

        if (!hideErrorsUntilSubmit && value != step.answer) {
            mistakesCount++
        }
        if (!hideErrorsUntilSubmit) checkWinState()
        return true
    }

    fun clearChainStep(stepIndex: Int): Boolean {
        if (isSolved || !chainInputs.containsKey(stepIndex)) return false
        pushUndoSnapshot()
        chainInputs.remove(stepIndex)
        return true
    }

    fun clearCell(coord: Coord): Boolean {
        if (isSolved) return false
        if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION) {
            if (!placedValues.containsKey(coord) && pencilNotes[coord].isNullOrEmpty()) return false
            pushUndoSnapshot()
            placedValues.remove(coord)
            pencilNotes.remove(coord)
            return true
        }
        val cell = cellMap[coord] ?: return false
        if (cell.type != CellType.NUMBER_INPUT) return false
        if (!placedValues.containsKey(coord) && pencilNotes[coord].isNullOrEmpty()) return false

        pushUndoSnapshot()
        placedValues.remove(coord)
        pencilNotes.remove(coord)
        reconcileConduits()
        return true
    }

    fun togglePencilNote(coord: Coord, value: Int): Boolean {
        if (isSolved) return false
        if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION) {
            val cp = puzzle.cagePuzzle ?: return false
            if (coord.r !in 0 until cp.size || coord.c !in 0 until cp.size) return false
            if (placedValues.containsKey(coord)) return false
        } else {
            val cell = cellMap[coord] ?: return false
            if (cell.type != CellType.NUMBER_INPUT || placedValues.containsKey(coord)) return false
        }
        pushUndoSnapshot()
        val set = pencilNotes.getOrPut(coord) { LinkedHashSet() }
        if (!set.add(value)) set.remove(value)
        if (set.isEmpty()) pencilNotes.remove(coord)
        return true
    }

    fun submitNodeAnswer(nodeId: String, value: Int): Boolean {
        if (isSolved) return false
        val node = nodeMap[nodeId] ?: return false
        if (!isNodeReadyForInput(nodeId)) return false

        pushUndoSnapshot()
        nodeAnswers[nodeId] = value
        movesCount++

        if (!hideErrorsUntilSubmit && value != node.targetAnswer) {
            mistakesCount++
        }

        reconcileConduits()
        if (!hideErrorsUntilSubmit) checkWinState()
        return true
    }

    fun clearNodeAnswer(nodeId: String): Boolean {
        if (isSolved || !nodeAnswers.containsKey(nodeId)) return false
        pushUndoSnapshot()
        nodeAnswers.remove(nodeId)
        reconcileConduits()
        return true
    }

    private fun reconcileConduits() {
        var changed = true
        while (changed) {
            changed = false
            for (node in puzzle.nodes) {
                if (nodeAnswers.containsKey(node.id) && !isNodeReadyForInput(node.id)) {
                    nodeAnswers.remove(node.id)
                    changed = true
                }
            }
        }
        for (cell in puzzle.cells) {
            if (cell.type == CellType.CONDUIT && cell.linkedNodeId != null) {
                val ans = nodeAnswers[cell.linkedNodeId]
                if (ans != null) {
                    placedValues[cell.coord] = ans
                } else {
                    placedValues.remove(cell.coord)
                }
            }
        }
    }

    fun undo(): Boolean {
        if (isSolved || undoStack.isEmpty()) return false
        redoStack.add(
            Snapshot(
                placedValues = LinkedHashMap(placedValues),
                nodeAnswers = LinkedHashMap(nodeAnswers),
                chainInputs = LinkedHashMap(chainInputs),
                pencilNotes = pencilNotes.mapValues { LinkedHashSet(it.value) }
            )
        )
        restoreSnapshot(undoStack.removeAt(undoStack.lastIndex))
        return true
    }

    fun redo(): Boolean {
        if (isSolved || redoStack.isEmpty()) return false
        undoStack.add(
            Snapshot(
                placedValues = LinkedHashMap(placedValues),
                nodeAnswers = LinkedHashMap(nodeAnswers),
                chainInputs = LinkedHashMap(chainInputs),
                pencilNotes = pencilNotes.mapValues { LinkedHashSet(it.value) }
            )
        )
        restoreSnapshot(redoStack.removeAt(redoStack.lastIndex))
        return true
    }

    fun resetBoard() {
        if (placedValues.isEmpty() && nodeAnswers.isEmpty() && chainInputs.isEmpty() && pencilNotes.isEmpty()) return
        pushUndoSnapshot()
        placedValues.clear()
        nodeAnswers.clear()
        chainInputs.clear()
        pencilNotes.clear()
        isSolved = false
        lastSubmittedDiagnostics = emptyList()
    }

    private fun restoreSnapshot(snap: Snapshot) {
        placedValues.clear()
        placedValues.putAll(snap.placedValues)
        nodeAnswers.clear()
        nodeAnswers.putAll(snap.nodeAnswers)
        chainInputs.clear()
        chainInputs.putAll(snap.chainInputs)
        pencilNotes.clear()
        for ((k, v) in snap.pencilNotes) {
            pencilNotes[k] = LinkedHashSet(v)
        }
        reconcileConduits()
        if (!hideErrorsUntilSubmit) checkWinState()
    }

    fun recordHintUsed() {
        hintsUsedCount++
    }

    fun isCellWrong(coord: Coord): Boolean {
        if (hideErrorsUntilSubmit) return false
        if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION) {
            val cp = puzzle.cagePuzzle ?: return false
            val v = placedValues[coord] ?: return false
            return v != cp.solution[coord.r][coord.c]
        }
        val cell = cellMap[coord] ?: return false
        val placed = placedValues[coord] ?: return false
        return cell.answer != null && placed != cell.answer
    }

    fun isChainStepWrong(stepIdx: Int): Boolean {
        if (hideErrorsUntilSubmit) return false
        val ch = puzzle.chainPuzzle ?: return false
        val step = ch.steps.getOrNull(stepIdx) ?: return false
        val entered = chainInputs[stepIdx] ?: return false
        return entered != step.answer
    }

    fun isNodeWrong(nodeId: String): Boolean {
        if (hideErrorsUntilSubmit) return false
        val node = nodeMap[nodeId] ?: return false
        val entered = nodeAnswers[nodeId] ?: return false
        return entered != node.targetAnswer
    }

    fun getEquationDiagnostics(divisionSymbol: String = "÷"): List<EquationDiagnostic> {
        if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION) {
            val cp = puzzle.cagePuzzle ?: return emptyList()
            return cp.cages.map { cg ->
                val vals = cg.cells.mapNotNull { placedValues[it] }
                val complete = vals.size == cg.cells.size
                val ok = complete && cageMatches(cg, vals)
                EquationDiagnostic(cg.id, complete, ok, "${cg.target}${MathEvaluator.formatOp(cg.op, divisionSymbol)}: ${vals.joinToString(", ")}")
            }
        }
        if (puzzle.category == PuzzleCategory.CHAIN_PATH) {
            val ch = puzzle.chainPuzzle ?: return emptyList()
            val finalVal = getChainRunningTotals().lastOrNull()
            val filled = isBoardFilled()
            return listOf(EquationDiagnostic("Chain", filled, filled && finalVal == ch.targetValue, "${ch.startValue} → ... → ${finalVal ?: "?"} (Target ${ch.targetValue})"))
        }
        return puzzle.equations.map { eq ->
            val vals = eq.operandCells.map { getDisplayValue(it) }
            val complete = vals.none { it == null }
            val correct = complete && MathEvaluator.evalEquation(vals.filterNotNull(), eq.ops) == eq.result
            val expr = buildString {
                for (i in eq.operandCells.indices) {
                    append(vals[i]?.toString() ?: "?")
                    if (i < eq.ops.size) append(" ").append(MathEvaluator.formatOp(eq.ops[i], divisionSymbol)).append(" ")
                }
                append(" = ").append(eq.result)
            }
            EquationDiagnostic(eq.id, complete, correct, expr)
        }
    }

    private fun cageMatches(cg: CageSpec, vals: List<Int>): Boolean = when (cg.op) {
        "=" -> vals.size == 1 && vals[0] == cg.target
        "+" -> vals.sum() == cg.target
        "*" -> vals.fold(1) { acc, v -> acc * v } == cg.target
        "-" -> vals.size == 2 && kotlin.math.abs(vals[0] - vals[1]) == cg.target
        "/" -> vals.size == 2 && maxOf(vals[0], vals[1]) % minOf(vals[0], vals[1]) == 0 &&
            maxOf(vals[0], vals[1]) / minOf(vals[0], vals[1]) == cg.target
        else -> false
    }

    fun isEquationSolved(eq: PuzzleEquation): Boolean {
        if (hideErrorsUntilSubmit && !isSolved) return false
        val vals = eq.operandCells.map { getDisplayValue(it) }
        if (vals.any { it == null }) return false
        return MathEvaluator.evalEquation(vals.filterNotNull(), eq.ops) == eq.result
    }

    fun isBoardFilled(): Boolean = when (puzzle.category) {
        PuzzleCategory.PATTERN_SIGIL -> puzzle.nodes.all { nodeAnswers.containsKey(it.id) }
        PuzzleCategory.CAGE_DEDUCTION -> {
            val n = puzzle.cagePuzzle?.size ?: 0
            placedValues.size == n * n
        }
        PuzzleCategory.CHAIN_PATH -> {
            val ch = puzzle.chainPuzzle ?: return false
            ch.steps.indices.all { idx -> !ch.steps[idx].isBlank || chainInputs.containsKey(idx) }
        }
        PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT -> {
            val allInputs = puzzle.cells
                .filter { it.type == CellType.NUMBER_INPUT || it.type == CellType.CONDUIT }
                .all { placedValues.containsKey(it.coord) }
            val allNodes = puzzle.nodes.all { nodeAnswers.containsKey(it.id) }
            allInputs && allNodes
        }
    }

    fun submitBoard(): Boolean {
        lastSubmittedDiagnostics = getEquationDiagnostics()
        val ok = checkWinState()
        if (!ok) mistakesCount++
        return ok
    }

    private fun checkWinState(): Boolean {
        if (!isBoardFilled()) {
            isSolved = false
            return false
        }
        isSolved = when (puzzle.category) {
            PuzzleCategory.PATTERN_SIGIL ->
                puzzle.nodes.all { nodeAnswers[it.id] == it.targetAnswer }
            PuzzleCategory.CAGE_DEDUCTION -> {
                val cp = puzzle.cagePuzzle ?: return false
                val n = cp.size
                val rowsOk = (0 until n).all { r -> (0 until n).mapNotNull { c -> placedValues[Coord(r, c)] }.toSet().size == n }
                val colsOk = (0 until n).all { c -> (0 until n).mapNotNull { r -> placedValues[Coord(r, c)] }.toSet().size == n }
                val cagesOk = cp.cages.all { cg -> cageMatches(cg, cg.cells.mapNotNull { placedValues[it] }) }
                rowsOk && colsOk && cagesOk
            }
            PuzzleCategory.CHAIN_PATH -> {
                val ch = puzzle.chainPuzzle ?: return false
                getChainRunningTotals().lastOrNull() == ch.targetValue
            }
            PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT -> {
                val nodesOk = puzzle.nodes.all { nodeAnswers[it.id] == it.targetAnswer }
                val eqsOk = puzzle.equations.all { eq ->
                    val vals = eq.operandCells.mapNotNull { getDisplayValue(it) }
                    vals.size == eq.operandCells.size && MathEvaluator.evalEquation(vals, eq.ops) == eq.result
                }
                nodesOk && eqsOk
            }
        }
        return isSolved
    }

    fun computeStars(): Int {
        if (!isSolved) return 0
        return when {
            mistakesCount == 0 && hintsUsedCount == 0 && movesCount <= puzzle.parMoves + 2 -> 3
            mistakesCount <= 2 && hintsUsedCount <= 1 -> 2
            else -> 1
        }
    }

    fun applyHintSolutionMove(hint: ProgressiveHint): Boolean {
        val valToSet = hint.suggestedValue ?: return false
        if (puzzle.category == PuzzleCategory.CHAIN_PATH && hint.highlightStepIndex != null) {
            if (chainInputs[hint.highlightStepIndex] != null && chainInputs[hint.highlightStepIndex] != valToSet) {
                clearChainStep(hint.highlightStepIndex)
            }
            return placeChainTile(hint.highlightStepIndex, valToSet)
        }
        if (hint.highlightNodeId != null && hint.highlightCoord == null) {
            return submitNodeAnswer(hint.highlightNodeId, valToSet)
        }
        if (hint.highlightCoord != null) {
            val cell = cellMap[hint.highlightCoord]
            if (cell?.type == CellType.CONDUIT && cell.linkedNodeId != null) {
                return submitNodeAnswer(cell.linkedNodeId, valToSet)
            }
            if (placedValues[hint.highlightCoord] != null && placedValues[hint.highlightCoord] != valToSet) {
                clearCell(hint.highlightCoord)
            }
            return placeTile(hint.highlightCoord, valToSet)
        }
        return false
    }

    fun serializeState(): String {
        val cellsStr = placedValues.entries.joinToString(",") { "${it.key.r}:${it.key.c}=${it.value}" }
        val nodesStr = nodeAnswers.entries.joinToString(",") { "${it.key}=${it.value}" }
        val notesStr = pencilNotes.entries.joinToString(";") { "${it.key.r}:${it.key.c}:${it.value.joinToString("|")}" }
        val chainStr = chainInputs.entries.joinToString(",") { "${it.key}=${it.value}" }
        return "v2|$movesCount|$mistakesCount|$hintsUsedCount|$cellsStr|$nodesStr|$notesStr|$chainStr"
    }

    fun restoreSerializedState(raw: String?) {
        if (raw.isNullOrBlank()) return
        val parts = raw.split("|", limit = 8)
        if (parts.size < 6 || (parts[0] != "v1" && parts[0] != "v2")) return
        movesCount = parts[1].toIntOrNull() ?: 0
        mistakesCount = parts[2].toIntOrNull() ?: 0
        hintsUsedCount = parts[3].toIntOrNull() ?: 0

        placedValues.clear()
        if (parts[4].isNotBlank()) {
            for (item in parts[4].split(",")) {
                val kv = item.split("=")
                if (kv.size == 2) {
                    val rc = kv[0].split(":")
                    if (rc.size == 2) {
                        val r = rc[0].toIntOrNull()
                        val c = rc[1].toIntOrNull()
                        val v = kv[1].toIntOrNull()
                        if (r != null && c != null && v != null) {
                            val coord = Coord(r, c)
                            if (puzzle.category == PuzzleCategory.CAGE_DEDUCTION || cellMap[coord]?.type == CellType.NUMBER_INPUT) {
                                placedValues[coord] = v
                            }
                        }
                    }
                }
            }
        }

        nodeAnswers.clear()
        if (parts[5].isNotBlank()) {
            for (item in parts[5].split(",")) {
                val kv = item.split("=")
                if (kv.size == 2) {
                    val v = kv[1].toIntOrNull()
                    if (v != null && nodeMap.containsKey(kv[0])) {
                        nodeAnswers[kv[0]] = v
                    }
                }
            }
        }

        pencilNotes.clear()
        if (parts.size >= 7 && parts[6].isNotBlank()) {
            for (entry in parts[6].split(";")) {
                val segs = entry.split(":")
                if (segs.size == 3) {
                    val r = segs[0].toIntOrNull()
                    val c = segs[1].toIntOrNull()
                    if (r != null && c != null) {
                        val coord = Coord(r, c)
                        val notes = segs[2].split("|").mapNotNull { it.toIntOrNull() }
                        if (notes.isNotEmpty()) {
                            pencilNotes[coord] = LinkedHashSet(notes)
                        }
                    }
                }
            }
        }

        chainInputs.clear()
        if (parts.size == 8 && parts[7].isNotBlank()) {
            for (item in parts[7].split(",")) {
                val kv = item.split("=")
                if (kv.size == 2) {
                    val idx = kv[0].toIntOrNull()
                    val v = kv[1].toIntOrNull()
                    if (idx != null && v != null) {
                        chainInputs[idx] = v
                    }
                }
            }
        }

        reconcileConduits()
        if (!hideErrorsUntilSubmit) checkWinState()
    }
}
