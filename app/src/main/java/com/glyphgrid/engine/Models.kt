package com.glyphgrid.engine

/**
 * Pure Kotlin domain models for GlyphGrid v2 (5 interleaved hybrid categories).
 */

enum class PuzzleCategory(val displayName: String, val badgeLabel: String) {
    CROSS_GRID("Cross Equations", "GRID"),
    PATTERN_SIGIL("Pattern Sigil", "SIGIL"),
    CAGE_DEDUCTION("Balance Cages", "CAGE"),
    CHAIN_PATH("Chain Relay", "CHAIN"),
    HYBRID_CONDUIT("Conduit Hybrid", "HYBRID");

    companion object {
        fun fromWire(raw: String?): PuzzleCategory =
            values().firstOrNull { it.name == raw } ?: HYBRID_CONDUIT
    }
}

enum class CellType {
    EMPTY,
    NUMBER_FIXED,
    NUMBER_INPUT,
    CONDUIT,
    OPERATOR,
    EQUALS,
    RESULT
}

enum class NodeShape {
    TRIANGLE,
    RING,
    DIAMOND,
    BRIDGE
}

enum class NodeDirection {
    NODE_TO_GRID,
    GRID_TO_NODE_TO_GRID,
    CHAINED_NODE
}

enum class PlayMode {
    CAMPAIGN,
    DAILY,
    ENDLESS_MASTERY,
    ZEN_PRACTICE,
    QUICK_RUSH
}

data class Coord(val r: Int, val c: Int)

sealed class NodeInputSlot {
    data class Literal(val value: Int) : NodeInputSlot()
    data class CellFeed(val coord: Coord) : NodeInputSlot()
    data class NodeFeed(val sourceNodeId: String) : NodeInputSlot()
}

data class ClueExample(
    val inputs: List<Int>,
    val output: Int
)

data class ClueNode(
    val id: String,
    val shape: NodeShape,
    val ruleId: String,
    val formulaText: String,
    val direction: NodeDirection,
    val examples: List<ClueExample>,
    val targetInputs: List<NodeInputSlot>,
    val targetAnswer: Int,
    val linkedGridCell: Coord?,
    val linkedNodeId: String?,
    val feedGridCell: Coord?
)

data class PuzzleCell(
    val coord: Coord,
    val type: CellType,
    val value: Int? = null,
    val answer: Int? = null,
    val op: String? = null,
    val linkedNodeId: String? = null,
    val feedsNodeId: String? = null
)

data class PuzzleEquation(
    val id: String,
    val direction: String,
    val operandCells: List<Coord>,
    val opCells: List<Coord>,
    val ops: List<String>,
    val equalsCell: Coord,
    val resultCell: Coord,
    val result: Int,
    val pemdasRight: Boolean
)

data class CageSpec(
    val id: String,
    val cells: List<Coord>,
    val op: String, // "+", "-", "*", "/", "="
    val target: Int
)

data class CagePuzzleSpec(
    val size: Int,
    val cages: List<CageSpec>,
    val solution: List<List<Int>>
)

data class ChainStepSpec(
    val op: String,
    val operand: Int,
    val isBlank: Boolean,
    val answer: Int
)

data class ChainPuzzleSpec(
    val startValue: Int,
    val targetValue: Int,
    val steps: List<ChainStepSpec>
)

data class PuzzleSpec(
    val levelId: Int,
    val worldId: Int,
    val worldName: String,
    val category: PuzzleCategory = PuzzleCategory.HYBRID_CONDUIT,
    val seed: Long,
    val isBoss: Boolean,
    val template: String,
    val rows: Int,
    val cols: Int,
    val cells: List<PuzzleCell>,
    val equations: List<PuzzleEquation>,
    val nodes: List<ClueNode>,
    val cagePuzzle: CagePuzzleSpec? = null,
    val chainPuzzle: ChainPuzzleSpec? = null,
    val tray: List<Int>,
    val decoys: List<Int>,
    val parMoves: Int,
    val difficultyScore: Int,
    val mechanicTags: List<String>
)

data class WorldSummary(
    val worldId: Int,
    val name: String,
    val startLevel: Int,
    val endLevel: Int
)

data class LevelIndexEntry(
    val levelId: Int,
    val worldId: Int,
    val category: PuzzleCategory,
    val isBoss: Boolean,
    val difficultyScore: Int,
    val parMoves: Int,
    val mechanicTags: List<String>
)

data class LevelIndexPack(
    val totalLevels: Int,
    val worlds: List<WorldSummary>,
    val levels: List<LevelIndexEntry>
)

data class EquationDiagnostic(
    val equationId: String,
    val isComplete: Boolean,
    val isCorrect: Boolean,
    val expressionText: String
)

enum class DifficultyTier(val label: String) {
    EASY("Easy"),
    AVERAGE("Average"),
    HARD("Hard");

    companion object {
        fun fromScore(score: Int): DifficultyTier = when {
            score <= 35 -> EASY
            score <= 68 -> AVERAGE
            else -> HARD
        }
    }
}

object WorldUnlockRules {
    /**
     * World 1 is always unlocked.
     * Unlocking World W (W >= 2) requires earning ceil(levels_in_W_minus_1 * 1.5) stars in World W-1.
     * e.g., W1 (50 * 1.5 = 75 stars) -> unlocks W2; W2 (75 * 1.5 = 113 stars) -> unlocks W3.
     */
    fun requiredStarsInPrevWorld(worldId: Int, worlds: List<WorldSummary>): Int {
        if (worldId <= 1) return 0
        val prev = worlds.firstOrNull { it.worldId == worldId - 1 } ?: return 0
        val prevLevelsCount = (prev.endLevel - prev.startLevel + 1).coerceAtLeast(1)
        return kotlin.math.ceil(prevLevelsCount * 1.5).toInt()
    }

    fun isWorldUnlocked(worldId: Int, worlds: List<WorldSummary>, starsEarnedPerWorld: Map<Int, Int>): Boolean {
        if (worldId <= 1) return true
        // Must have previous world unlocked AND earned required stars in previous world
        if (!isWorldUnlocked(worldId - 1, worlds, starsEarnedPerWorld)) return false
        val req = requiredStarsInPrevWorld(worldId, worlds)
        val prevStars = starsEarnedPerWorld[worldId - 1] ?: 0
        return prevStars >= req
    }
}

data class ProgressiveHint(
    val targetLabel: String,
    val highlightCoord: Coord?,
    val highlightNodeId: String?,
    val highlightStepIndex: Int? = null,
    val step1Nudge: String,
    val step2Guided: String,
    val step3Walkthrough: String,
    val step4AutoFillNote: String,
    val suggestedValue: Int?
)
