package com.glyphgrid.engine

/**
 * Live solver-backed 4-Step Progressive Hint Engine across ALL 5 puzzle categories:
 *   Step 1: Conceptual Nudge (Free)
 *   Step 2: Pattern / Rule / Deduction Method
 *   Step 3: Exact Step-by-Step Calculation
 *   Step 4: Auto-Fill Answer into board/input + prompt player to tap Check ✓
 */
object SmartHintEngine {

    fun generateHint(engine: HybridPuzzleEngine, divisionSymbol: String = "÷"): ProgressiveHint {
        return when (engine.puzzle.category) {
            PuzzleCategory.PATTERN_SIGIL -> generateSigilHint(engine)
            PuzzleCategory.CAGE_DEDUCTION -> generateCageHint(engine, divisionSymbol)
            PuzzleCategory.CHAIN_PATH -> generateChainHint(engine, divisionSymbol)
            PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT -> generateGridOrHybridHint(engine, divisionSymbol)
        }
    }

    private fun generateSigilHint(engine: HybridPuzzleEngine): ProgressiveHint {
        val node = engine.puzzle.nodes.first()
        val ex1 = node.examples[0]
        val ex2 = node.examples.getOrElse(1) { ex1 }
        val inputs = engine.getResolvedNodeInputs(node.id).filterNotNull()
        val calcPreview = "${node.formulaText} with [${inputs.joinToString(", ")}] → ${node.targetAnswer}"
        return ProgressiveHint(
            targetLabel = "Pattern Sigil",
            highlightCoord = null,
            highlightNodeId = node.id,
            step1Nudge = "Compare the two solved ${node.shape.name.lowercase()} examples side by side and notice how the outer numbers build the center core.",
            step2Guided = "Rule discovered: ${node.formulaText}.",
            step3Walkthrough = "Check Example 1: [${ex1.inputs.joinToString(", ")}] → ${ex1.output}, Example 2: [${ex2.inputs.joinToString(", ")}] → ${ex2.output}. Now compute: $calcPreview.",
            step4AutoFillNote = "Answer ${node.targetAnswer} filled! Tap Check ✓ below to complete the level.",
            suggestedValue = node.targetAnswer
        )
    }

    private fun generateCageHint(engine: HybridPuzzleEngine, divisionSymbol: String): ProgressiveHint {
        val cp = engine.puzzle.cagePuzzle!!
        for (r in 0 until cp.size) {
            for (c in 0 until cp.size) {
                val coord = Coord(r, c)
                val placed = engine.getCageValue(coord)
                val ans = cp.solution[r][c]
                if (placed != null && placed != ans) {
                    return ProgressiveHint(
                        targetLabel = "Cell (${r + 1}, ${c + 1})",
                        highlightCoord = coord,
                        highlightNodeId = null,
                        step1Nudge = "Check Row ${r + 1} / Column ${c + 1} — one placed digit breaks a cage target or repeats in a line.",
                        step2Guided = "Row ${r + 1}, Col ${c + 1} currently has $placed, which conflicts with the unique-row/col rule.",
                        step3Walkthrough = "Replacing $placed with $ans satisfies Row ${r + 1}, Col ${c + 1}, and its cage.",
                        step4AutoFillNote = "Placed $ans at Row ${r + 1}, Col ${c + 1}! Finish any remaining cells to complete.",
                        suggestedValue = ans
                    )
                }
            }
        }
        val targetCage = cp.cages
            .filter { cg -> cg.cells.any { engine.getCageValue(it) == null } }
            .minByOrNull { it.cells.size }
            ?: return ProgressiveHint(
                targetLabel = "Balance Cages",
                highlightCoord = null,
                highlightNodeId = null,
                step1Nudge = "Every cell is filled — verify digits 1–${cp.size} appear once per row & column.",
                step2Guided = "Check each cage's target operation against its cells.",
                step3Walkthrough = "All cages are balanced.",
                step4AutoFillNote = "All cells filled! Tap Check / Submit if in Mastery mode.",
                suggestedValue = null
            )
        val targetCell = targetCage.cells.firstOrNull { engine.getCageValue(it) == null } ?: targetCage.cells.first()
        val ans = cp.solution[targetCell.r][targetCell.c]
        val opStr = if (targetCage.op == "=") "" else MathEvaluator.formatOp(targetCage.op, divisionSymbol)
        val cageDigits = targetCage.cells.map { cp.solution[it.r][it.c] }.sorted().joinToString(" & ")
        val rowUsed = (0 until cp.size).mapNotNull { engine.getCageValue(Coord(targetCell.r, it)) }

        return if (targetCage.op == "=") {
            ProgressiveHint(
                targetLabel = "Cage ${targetCage.id}",
                highlightCoord = targetCell,
                highlightNodeId = null,
                step1Nudge = "Spot a single-cell anchor cage — it gives you a guaranteed starting digit!",
                step2Guided = "Single-cell cage at Row ${targetCell.r + 1}, Col ${targetCell.c + 1} equals ${targetCage.target}.",
                step3Walkthrough = "No calculation needed: Row ${targetCell.r + 1}, Col ${targetCell.c + 1} must be $ans.",
                step4AutoFillNote = "Placed $ans at Row ${targetCell.r + 1}, Col ${targetCell.c + 1}! Continue solving.",
                suggestedValue = ans
            )
        } else {
            ProgressiveHint(
                targetLabel = "Cage ${targetCage.target}$opStr",
                highlightCoord = targetCell,
                highlightNodeId = null,
                step1Nudge = "Focus on cage ${targetCage.target}$opStr and use Row ${targetCell.r + 1} / Col ${targetCell.c + 1} elimination.",
                step2Guided = "Cage ${targetCage.target}$opStr must use digits [$cageDigits].",
                step3Walkthrough = "Row ${targetCell.r + 1} already uses [${if (rowUsed.isEmpty()) "none" else rowUsed.joinToString(", ")}], leaving $ans for Row ${targetCell.r + 1}, Col ${targetCell.c + 1}.",
                step4AutoFillNote = "Placed $ans at Row ${targetCell.r + 1}, Col ${targetCell.c + 1}! Keep going.",
                suggestedValue = ans
            )
        }
    }

    private fun generateChainHint(engine: HybridPuzzleEngine, divisionSymbol: String): ProgressiveHint {
        val ch = engine.puzzle.chainPuzzle!!
        ch.steps.forEachIndexed { idx, st ->
            if (st.isBlank) {
                val entered = engine.getChainStepValue(idx)
                if (entered != null && entered != st.answer) {
                    val sym = MathEvaluator.formatOp(st.op, divisionSymbol)
                    return ProgressiveHint(
                        targetLabel = "Chain Step ${idx + 1}",
                        highlightCoord = null,
                        highlightNodeId = null,
                        highlightStepIndex = idx,
                        step1Nudge = "Step ${idx + 1} throws off the path toward Target ${ch.targetValue}.",
                        step2Guided = "Step ${idx + 1} ($sym ?) needs a different tray tile than $entered.",
                        step3Walkthrough = "Replace $entered with ${st.answer} at Step ${idx + 1} so the relay stays on track.",
                        step4AutoFillNote = "Placed ${st.answer} into Step ${idx + 1}! Continue to Target.",
                        suggestedValue = st.answer
                    )
                }
            }
        }
        val nextIdx = ch.steps.indices.firstOrNull { ch.steps[it].isBlank && engine.getChainStepValue(it) == null }
            ?: return ProgressiveHint(
                targetLabel = "Chain Relay",
                highlightCoord = null,
                highlightNodeId = null,
                step1Nudge = "All steps are filled — verify Start (${ch.startValue}) reaches Target (${ch.targetValue}).",
                step2Guided = "Check each step's running total on the right.",
                step3Walkthrough = "All steps match Target ${ch.targetValue}.",
                step4AutoFillNote = "Chain complete!",
                suggestedValue = null
            )
        val step = ch.steps[nextIdx]
        var cur = ch.startValue
        for (i in 0 until nextIdx) {
            cur = MathEvaluator.applyOp(cur, ch.steps[i].op, ch.steps[i].answer) ?: cur
        }
        val after = MathEvaluator.applyOp(cur, step.op, step.answer)!!
        val sym = MathEvaluator.formatOp(step.op, divisionSymbol)
        return ProgressiveHint(
            targetLabel = "Chain Step ${nextIdx + 1}",
            highlightCoord = null,
            highlightNodeId = null,
            highlightStepIndex = nextIdx,
            step1Nudge = "Follow the running total from Start (${ch.startValue}) into Step ${nextIdx + 1} ($sym ?).",
            step2Guided = "Entering Step ${nextIdx + 1}, the running value is $cur.",
            step3Walkthrough = "Try ${step.answer} from your tray: $cur $sym ${step.answer} = $after toward Target ${ch.targetValue}.",
            step4AutoFillNote = "Placed ${step.answer} into Step ${nextIdx + 1}!",
            suggestedValue = step.answer
        )
    }

    private fun generateGridOrHybridHint(engine: HybridPuzzleEngine, divisionSymbol: String): ProgressiveHint {
        val puzzle = engine.puzzle

        for (cell in puzzle.cells) {
            if (cell.type == CellType.NUMBER_INPUT) {
                val placed = engine.getDisplayValue(cell.coord)
                if (placed != null && cell.answer != null && placed != cell.answer) {
                    return ProgressiveHint(
                        targetLabel = "Cell (${cell.coord.r / 2 + 1}, ${cell.coord.c / 2 + 1})",
                        highlightCoord = cell.coord,
                        highlightNodeId = null,
                        step1Nudge = "One placed number breaks an intersecting equation — inspect the highlighted cell.",
                        step2Guided = "The number $placed conflicts with the intersecting equation's target.",
                        step3Walkthrough = "Replacing $placed with ${cell.answer} balances the intersecting equations.",
                        step4AutoFillNote = "Swapped in ${cell.answer}! Check the remaining cells.",
                        suggestedValue = cell.answer
                    )
                }
            }
        }

        for (node in puzzle.nodes) {
            val entered = engine.getNodeAnswer(node.id)
            if (entered != null && entered != node.targetAnswer) {
                val resolved = engine.getResolvedNodeInputs(node.id).filterNotNull()
                return ProgressiveHint(
                    targetLabel = "Clue Node ${node.id}",
                    highlightCoord = null,
                    highlightNodeId = node.id,
                    step1Nudge = "Re-check Clue Node ${node.id} against its two worked examples.",
                    step2Guided = "Rule: ${node.formulaText}.",
                    step3Walkthrough = "With inputs [${resolved.joinToString(", ")}], ${node.formulaText} gives ${node.targetAnswer} (not $entered).",
                    step4AutoFillNote = "Answer ${node.targetAnswer} filled! Tap Check ✓ to apply to the grid.",
                    suggestedValue = node.targetAnswer
                )
            }
        }

        for (node in puzzle.nodes) {
            if (engine.getNodeAnswer(node.id) == null && engine.isNodeReadyForInput(node.id)) {
                val resolved = engine.getResolvedNodeInputs(node.id).filterNotNull()
                val ex = node.examples.first()
                return ProgressiveHint(
                    targetLabel = "Clue Node ${node.id}",
                    highlightCoord = node.linkedGridCell,
                    highlightNodeId = node.id,
                    step1Nudge = "Inspect Clue Node ${node.id} (${node.shape.name.lowercase()}) — compare its two solved examples.",
                    step2Guided = "Pattern rule: ${node.formulaText} (Example: ${ex.inputs.joinToString(", ")} → ${ex.output}).",
                    step3Walkthrough = "Apply ${node.formulaText} to [${resolved.joinToString(", ")}] → ${node.targetAnswer}.",
                    step4AutoFillNote = "Answer ${node.targetAnswer} filled! Tap Check ✓ to send it into ◈.",
                    suggestedValue = node.targetAnswer
                )
            }
        }

        val candidates = puzzle.equations.mapNotNull { eq ->
            val missing = eq.operandCells.filter { coord ->
                engine.getDisplayValue(coord) == null && engine.getCell(coord)?.type == CellType.NUMBER_INPUT
            }
            if (missing.isEmpty()) null else Pair(eq, missing)
        }.sortedWith(
            compareBy<Pair<PuzzleEquation, List<Coord>>> { it.second.size }
                .thenByDescending { pair -> pair.second.count { engine.getCell(it)?.feedsNodeId != null } }
        )

        if (candidates.isNotEmpty()) {
            val (eq, missingCoords) = candidates.first()
            val targetCoord = missingCoords.firstOrNull { engine.getCell(it)?.feedsNodeId != null } ?: missingCoords.first()
            val targetCell = engine.getCell(targetCoord)!!
            val targetVal = targetCell.answer!!
            val pemdasNote = if (eq.pemdasRight) " Remember: ${MathEvaluator.formatOp(eq.ops[1], divisionSymbol)} runs BEFORE ${MathEvaluator.formatOp(eq.ops[0], divisionSymbol)}." else ""
            val currentDisplay = buildString {
                for (i in eq.operandCells.indices) {
                    append(engine.getDisplayValue(eq.operandCells[i])?.toString() ?: "[?]")
                    if (i < eq.ops.size) append(" ").append(MathEvaluator.formatOp(eq.ops[i], divisionSymbol)).append(" ")
                }
                append(" = ").append(eq.result)
            }
            val fullVals = eq.operandCells.map { engine.getDisplayValue(it) ?: engine.getCell(it)?.answer ?: 0 }
            val fullExpr = buildString {
                for (i in eq.operandCells.indices) {
                    append(fullVals[i])
                    if (i < eq.ops.size) append(" ").append(MathEvaluator.formatOp(eq.ops[i], divisionSymbol)).append(" ")
                }
                append(" = ").append(eq.result)
            }
            val step2Str = if (eq.pemdasRight && eq.operandCells.size == 3) {
                val rightRes = MathEvaluator.applyOp(fullVals[1], eq.ops[1], fullVals[2])
                "Evaluate the priority pair first: ${fullVals[1]} ${MathEvaluator.formatOp(eq.ops[1], divisionSymbol)} ${fullVals[2]} = $rightRes."
            } else {
                "Only ${missingCoords.size} blank(s) remain in ${eq.id} ($currentDisplay).$pemdasNote"
            }
            return ProgressiveHint(
                targetLabel = "Equation ${eq.id}",
                highlightCoord = targetCoord,
                highlightNodeId = targetCell.feedsNodeId,
                step1Nudge = "Focus on Equation ${eq.id}: $currentDisplay.$pemdasNote",
                step2Guided = step2Str,
                step3Walkthrough = "Using $targetVal from your tray completes ${eq.id}: $fullExpr.",
                step4AutoFillNote = "Placed $targetVal into the highlighted cell!",
                suggestedValue = targetVal
            )
        }

        val firstInput = puzzle.cells.firstOrNull { it.type == CellType.NUMBER_INPUT && engine.getDisplayValue(it.coord) == null }
        return ProgressiveHint(
            targetLabel = "Board Check",
            highlightCoord = firstInput?.coord,
            highlightNodeId = null,
            step1Nudge = "Check any remaining blank cells or Clue Nodes.",
            step2Guided = "Inspect the highlighted cell.",
            step3Walkthrough = if (firstInput?.answer != null) "The value is ${firstInput.answer}." else "Every cell is filled.",
            step4AutoFillNote = if (firstInput?.answer != null) "Placed ${firstInput.answer}!" else "Tap Check / Submit.",
            suggestedValue = firstInput?.answer
        )
    }
}
