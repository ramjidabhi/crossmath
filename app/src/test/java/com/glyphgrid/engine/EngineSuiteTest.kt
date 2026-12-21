package com.glyphgrid.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EngineSuiteTest {

    @Test
    fun pemdasPrecedenceIsStrictAndExact() {
        // 2 + 3 * 4 = 14 (not 20)
        assertEquals(14, MathEvaluator.evalEquation(listOf(2, 3, 4), listOf("+", "*")))
        // 10 - 8 / 2 = 6 (not 1)
        assertEquals(6, MathEvaluator.evalEquation(listOf(10, 8, 2), listOf("-", "/")))
        // Equal precedence left-to-right: 12 / 3 * 2 = 8
        assertEquals(8, MathEvaluator.evalEquation(listOf(12, 3, 2), listOf("/", "*")))
        // Exact integer division rejects remainders & zero divisor
        assertNull(MathEvaluator.applyOp(7, "/", 3))
        assertNull(MathEvaluator.applyOp(7, "/", 0))
    }

    @Test
    fun streakCalculatorHandlesTimezonesAndFreezesAcrossBoundaries() {
        // Year boundary
        assertEquals(1L, StreakCalculator.daysBetween("2026-12-31", "2027-01-01"))
        // Leap year boundary
        assertEquals(1L, StreakCalculator.daysBetween("2024-02-29", "2024-03-01"))

        // First ever completion
        val r1 = StreakCalculator.recordDailyCompletion(null, 0, 1, "2026-12-18")
        assertEquals(1, r1.newStreak)
        assertFalse(r1.usedFreeze)

        // Same day completion is idempotent
        val rSame = StreakCalculator.recordDailyCompletion("2026-12-18", 1, 1, "2026-12-18")
        assertEquals(1, rSame.newStreak)
        assertEquals(1, rSame.freezesRemaining)

        // Consecutive next day extends streak
        val rNext = StreakCalculator.recordDailyCompletion("2026-12-18", 1, 1, "2026-12-19")
        assertEquals(2, rNext.newStreak)
        assertEquals(1, rNext.freezesRemaining)

        // Missed 1 day (gap == 2) consumes 1 Streak Freeze and preserves streak
        val rFreeze = StreakCalculator.recordDailyCompletion("2026-12-19", 2, 1, "2026-12-21")
        assertEquals(3, rFreeze.newStreak)
        assertEquals(0, rFreeze.freezesRemaining)
        assertTrue(rFreeze.usedFreeze)

        // Missed 1 day with 0 freezes resets streak to 1
        val rReset = StreakCalculator.recordDailyCompletion("2026-12-21", 3, 0, "2026-12-23")
        assertEquals(1, rReset.newStreak)
        assertFalse(rReset.usedFreeze)
    }

    @Test
    fun all1050AssetLevelsParseSolveAndSupport3StepHintsInKotlin() {
        val assetsDir = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        ).firstOrNull { it.exists() }
            ?: throw AssertionError("Could not locate assets directory from ${File(".").absolutePath}")

        val idxJson = File(assetsDir, "levels_index.json").readText()
        val idx = PuzzleJsonParser.parseIndexPack(idxJson)
        assertEquals(1050, idx.totalLevels)
        assertEquals(10, idx.worlds.size)

        var totalChecked = 0
        var prevCategory: PuzzleCategory? = null
        for (w in idx.worlds) {
            val worldFile = File(assetsDir, "worlds/world_%02d.json".format(w.worldId))
            assertTrue("Missing ${worldFile.name}", worldFile.exists())
            val puzzles = PuzzleJsonParser.parseWorldLevels(worldFile.readText())
            for (p in puzzles) {
                totalChecked++
                assertNotEquals("Adjacent same category at Lv ${p.levelId}", prevCategory, p.category)
                if (w.worldId == 1) {
                    assertNotEquals("World 1 should only feature familiar topics, not Cage at Lv ${p.levelId}", PuzzleCategory.CAGE_DEDUCTION, p.category)
                }
                assertTrue(
                    "Auto-reveal CONDUIT cells must not exist at Lv ${p.levelId}",
                    p.cells.none { it.type == CellType.CONDUIT }
                )
                prevCategory = p.category

                val eng = HybridPuzzleEngine(p)

                // Step 1: Verify SmartHintEngine works from initial blank state
                val initialHint = SmartHintEngine.generateHint(eng)
                assertTrue(initialHint.step1Nudge.isNotBlank())
                assertTrue(initialHint.step2Guided.isNotBlank())
                assertTrue(initialHint.step3Walkthrough.isNotBlank())

                when (p.category) {
                    PuzzleCategory.PATTERN_SIGIL -> {
                        val n = p.nodes.first()
                        assertTrue("Sigil failed at Lv ${p.levelId}", eng.submitNodeAnswer(n.id, n.targetAnswer))
                    }
                    PuzzleCategory.CAGE_DEDUCTION -> {
                        val cp = p.cagePuzzle!!
                        for (r in 0 until cp.size) {
                            for (c in 0 until cp.size) {
                                assertTrue("Cage cell failed at Lv ${p.levelId}", eng.placeCageDigit(Coord(r, c), cp.solution[r][c]))
                            }
                        }
                    }
                    PuzzleCategory.CHAIN_PATH -> {
                        val ch = p.chainPuzzle!!
                        ch.steps.forEachIndexed { i, st ->
                            if (st.isBlank) {
                                assertTrue("Chain step failed at Lv ${p.levelId}", eng.placeChainTile(i, st.answer))
                            }
                        }
                    }
                    PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT -> {
                        for (c in p.cells) {
                            if (c.type == CellType.NUMBER_INPUT) {
                                assertTrue("Failed placing tile at Lv ${p.levelId}", eng.placeTile(c.coord, c.answer!!))
                            }
                        }
                        var progress = true
                        while (progress) {
                            progress = false
                            for (node in p.nodes) {
                                if (eng.getNodeAnswer(node.id) == null && eng.isNodeReadyForInput(node.id)) {
                                    assertTrue(
                                        "Node ${node.id} failed at Lv ${p.levelId}",
                                        eng.submitNodeAnswer(node.id, node.targetAnswer)
                                    )
                                    progress = true
                                }
                            }
                        }
                    }
                }
                assertTrue("Level ${p.levelId} (${p.category}) did not reach solved state", eng.isSolved)
                assertEquals(3, eng.computeStars())
            }
        }
        assertEquals(1050, totalChecked)
    }

    @Test
    fun undoRedoNotesSerializationAndEndlessModeWork() {
        val daily = EndlessGenerator.generateDailyPuzzle("2026-12-18")
        assertTrue(EndlessGenerator.hasUniqueSolution(daily))

        val eng = HybridPuzzleEngine(daily, PlayMode.ENDLESS_MASTERY, hideErrorsUntilSubmit = true)
        val firstInput = daily.cells.first { it.type == CellType.NUMBER_INPUT }
        val wrongOrFirstVal = daily.tray.first()

        // Notes toggle
        assertTrue(eng.togglePencilNote(firstInput.coord, wrongOrFirstVal))
        assertEquals(setOf(wrongOrFirstVal), eng.getNotes(firstInput.coord))

        // Place tile clears note and enables undo/redo
        assertTrue(eng.placeTile(firstInput.coord, wrongOrFirstVal))
        assertTrue(eng.getNotes(firstInput.coord).isEmpty())
        assertTrue(eng.canUndo())
        assertTrue(eng.undo())
        assertNull(eng.getDisplayValue(firstInput.coord))
        assertTrue(eng.canRedo())
        assertTrue(eng.redo())
        assertEquals(wrongOrFirstVal, eng.getDisplayValue(firstInput.coord))

        // State serialization restores cleanly
        val saved = eng.serializeState()
        val restored = HybridPuzzleEngine(daily, PlayMode.ENDLESS_MASTERY, hideErrorsUntilSubmit = true)
        restored.restoreSerializedState(saved)
        assertEquals(wrongOrFirstVal, restored.getDisplayValue(firstInput.coord))

        // Practice generator produces valid targeted puzzles across all categories
        for (tag in listOf("cage_deduction", "chain_path", "pattern_sigil", "pemdas_precedence", "exact_division", "bidirectional_conduit")) {
            val practice = EndlessGenerator.generatePracticePuzzle(tag, 12345L)
            assertTrue("Practice $tag not unique", EndlessGenerator.hasUniqueSolution(practice))
        }

        // Corrupted serialized state must NEVER crash
        val safeEngine = HybridPuzzleEngine(daily)
        safeEngine.restoreSerializedState("v1|bad|0|0|x:y=notanumber|N1=abc|r:c:bad")
        assertEquals(0, safeEngine.movesCount)

        // Endless stages across all tiers (1..25) remain uniquely solvable and rotate categories
        for (stage in 1..25) {
            val stageSpec = EndlessGenerator.generateEndlessStage(stage, 424242L)
            assertTrue("Endless stage $stage not unique", EndlessGenerator.hasUniqueSolution(stageSpec))
        }

        // SmartHintEngine never throws even on completely filled boards (Cage & Chain edge cases)
        val cageSpec = EndlessGenerator.generatePracticePuzzle("cage_deduction", 99L)
        val cageEng = HybridPuzzleEngine(cageSpec)
        val cp = cageSpec.cagePuzzle!!
        for (r in 0 until cp.size) {
            for (c in 0 until cp.size) {
                cageEng.placeCageDigit(Coord(r, c), cp.solution[r][c])
            }
        }
        assertTrue(SmartHintEngine.generateHint(cageEng).step1Nudge.isNotBlank())

        val chainSpec = EndlessGenerator.generatePracticePuzzle("chain_path", 88L)
        val chainEng = HybridPuzzleEngine(chainSpec)
        chainSpec.chainPuzzle!!.steps.forEachIndexed { idx, st ->
            if (st.isBlank) chainEng.placeChainTile(idx, st.answer)
        }
        assertTrue(SmartHintEngine.generateHint(chainEng).step1Nudge.isNotBlank())

        // Verify WorldUnlockRules star-gating formula (W1: ceil(50*1.5)=75 -> W2, W2: ceil(75*1.5)=113 -> W3)
        val worlds = listOf(
            WorldSummary(1, "W1", 1, 50),
            WorldSummary(2, "W2", 51, 125),
            WorldSummary(3, "W3", 126, 250)
        )
        assertEquals(75, WorldUnlockRules.requiredStarsInPrevWorld(2, worlds))
        assertEquals(113, WorldUnlockRules.requiredStarsInPrevWorld(3, worlds))
        assertTrue(WorldUnlockRules.isWorldUnlocked(1, worlds, emptyMap()))
        assertFalse(WorldUnlockRules.isWorldUnlocked(2, worlds, mapOf(1 to 74)))
        assertTrue(WorldUnlockRules.isWorldUnlocked(2, worlds, mapOf(1 to 75)))
        assertFalse(WorldUnlockRules.isWorldUnlocked(3, worlds, mapOf(1 to 75, 2 to 112)))
        assertTrue(WorldUnlockRules.isWorldUnlocked(3, worlds, mapOf(1 to 75, 2 to 113)))

        // Verify Easy / Average / Hard tiers
        assertEquals(DifficultyTier.EASY, DifficultyTier.fromScore(20))
        assertEquals(DifficultyTier.AVERAGE, DifficultyTier.fromScore(50))
        assertEquals(DifficultyTier.HARD, DifficultyTier.fromScore(85))
    }

    @Test
    fun all1050AssetLevelsPassEndToEndUsingOnlyProgressiveHints() {
        val assetsDir = listOf(
            File("src/main/assets"),
            File("app/src/main/assets")
        ).firstOrNull { it.exists() }
            ?: throw AssertionError("Could not locate assets directory from ${File(".").absolutePath}")

        val idx = PuzzleJsonParser.parseIndexPack(File(assetsDir, "levels_index.json").readText())
        assertEquals(1050, idx.totalLevels)

        var verifiedWithHints = 0
        for (w in idx.worlds) {
            val worldFile = File(assetsDir, "worlds/world_%02d.json".format(w.worldId))
            val puzzles = PuzzleJsonParser.parseWorldLevels(worldFile.readText())
            for (p in puzzles) {
                val eng = HybridPuzzleEngine(p)
                var guard = 0
                val maxSteps = (p.parMoves + 15).coerceAtLeast(10)
                while (!eng.isSolved && guard < maxSteps) {
                    val hint = SmartHintEngine.generateHint(eng, "÷")
                    assertTrue("Step 1 blank at Lv ${p.levelId}", hint.step1Nudge.isNotBlank())
                    assertTrue("Step 2 blank at Lv ${p.levelId}", hint.step2Guided.isNotBlank())
                    assertTrue("Step 3 blank at Lv ${p.levelId}", hint.step3Walkthrough.isNotBlank())
                    assertTrue("Step 4 blank at Lv ${p.levelId}", hint.step4AutoFillNote.isNotBlank())
                    assertNotNull("Missing suggestedValue at Lv ${p.levelId} (${p.category}, target=${hint.targetLabel})", hint.suggestedValue)
                    assertTrue(
                        "applyHintSolutionMove failed at Lv ${p.levelId} (${p.category}, step=$guard, target=${hint.targetLabel})",
                        eng.applyHintSolutionMove(hint)
                    )
                    guard++
                }
                assertTrue("Level ${p.levelId} (${p.category}) did not pass using hints (steps=$guard)", eng.isSolved)
                assertEquals("Hint path caused mistake at Lv ${p.levelId}", 0, eng.mistakesCount)
                verifiedWithHints++
            }
        }
        assertEquals(1050, verifiedWithHints)
    }

    @Test
    fun reviewPromptRespectsPositiveMilestonesOnly() {
        assertFalse(com.glyphgrid.hooks.ReviewPromptHelper.shouldPromptAfterMilestone(0, false))
        assertFalse(com.glyphgrid.hooks.ReviewPromptHelper.shouldPromptAfterMilestone(4, false))
        assertTrue(com.glyphgrid.hooks.ReviewPromptHelper.shouldPromptAfterMilestone(5, false))
        assertFalse(com.glyphgrid.hooks.ReviewPromptHelper.shouldPromptAfterMilestone(5, true))
    }
}
