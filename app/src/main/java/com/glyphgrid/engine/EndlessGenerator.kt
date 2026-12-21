package com.glyphgrid.engine

import java.util.Random

/**
 * Deterministic seeded generator in pure Kotlin for:
 *  - Daily Hybrid Quest (seeded from local calendar date YYYY-MM-DD)
 *  - Endless / Mastery Run stages & Campaign levels > 1,050
 *  - Zen Practice Drills targeted by specific mechanicTag (e.g., pemdas_precedence, exact_division)
 *  - Quick Rush boards
 *
 * Uses guaranteed integer-exact arithmetic and verifies unique solvability via lightweight backtracking.
 */
object EndlessGenerator {

    fun generateDailyPuzzle(localDateIso: String): PuzzleSpec {
        val seed = localDateIso.hashCode().toLong() * 2654435761L xor 0x5A17L
        return generateSeededPuzzle(
            virtualLevelId = 9000 + Math.abs(localDateIso.hashCode() % 900),
            seed = seed,
            tier = 3,
            worldName = "Daily Hybrid Quest ($localDateIso)",
            targetMechanicTag = null
        )
    }

    fun generateEndlessStage(stageNumber: Int, baseSeed: Long): PuzzleSpec {
        val tier = when {
            stageNumber <= 3 -> 1
            stageNumber <= 8 -> 2
            else -> 3
        }
        val cats = arrayOf(
            PuzzleCategory.HYBRID_CONDUIT,
            PuzzleCategory.CROSS_GRID,
            PuzzleCategory.CAGE_DEDUCTION,
            PuzzleCategory.CHAIN_PATH,
            PuzzleCategory.PATTERN_SIGIL
        )
        val cat = cats[(stageNumber - 1).coerceAtLeast(0) % cats.size]
        val seed = baseSeed + stageNumber * 7919L
        return when (cat) {
            PuzzleCategory.CAGE_DEDUCTION -> generateCagePuzzle(2000 + stageNumber, seed, if (tier >= 2) 4 else 3, "Mastery Stage $stageNumber")
            PuzzleCategory.CHAIN_PATH -> generateChainPuzzle(2000 + stageNumber, seed, tier, "Mastery Stage $stageNumber")
            PuzzleCategory.PATTERN_SIGIL -> generateSigilPuzzle(2000 + stageNumber, seed, tier, "Mastery Stage $stageNumber")
            else -> generateSeededPuzzle(2000 + stageNumber, seed, tier, "Mastery Stage $stageNumber", null, cat)
        }
    }

    fun generatePracticePuzzle(mechanicTag: String, sessionSeed: Long): PuzzleSpec {
        return when (mechanicTag) {
            "cage_deduction" -> generateCagePuzzle(5001, sessionSeed, 3, "Targeted Practice")
            "chain_path" -> generateChainPuzzle(5002, sessionSeed, 2, "Targeted Practice")
            "pattern_sigil" -> generateSigilPuzzle(5003, sessionSeed, 2, "Targeted Practice")
            else -> {
                val tier = when (mechanicTag) {
                    "pemdas_precedence", "exact_division", "bidirectional_conduit" -> 2
                    "chained_nodes" -> 3
                    else -> 1
                }
                generateSeededPuzzle(
                    virtualLevelId = 5000 + Math.abs((sessionSeed % 500).toInt()),
                    seed = sessionSeed,
                    tier = tier,
                    worldName = "Targeted Practice",
                    targetMechanicTag = mechanicTag
                )
            }
        }
    }

    private fun generateSigilPuzzle(levelId: Int, seed: Long, tier: Int, worldName: String): PuzzleSpec {
        for (attempt in 0 until 40) {
            val rng = Random(seed + attempt * 19L)
            val node = buildNode(null, null, null, null, tier, rng) ?: continue
            return PuzzleSpec(
                levelId = levelId, worldId = 11, worldName = worldName,
                category = PuzzleCategory.PATTERN_SIGIL, seed = seed + attempt, isBoss = false,
                template = "SIGIL_${node.shape}", rows = 0, cols = 0,
                cells = emptyList(), equations = emptyList(), nodes = listOf(node),
                tray = emptyList(), decoys = emptyList(), parMoves = 1,
                difficultyScore = (25 + tier * 20).coerceAtMost(95),
                mechanicTags = listOf("pattern_sigil")
            )
        }
        return generateSeededPuzzle(levelId, seed + 555L, 1, worldName, null)
    }

    private fun generateChainPuzzle(levelId: Int, seed: Long, tier: Int, worldName: String): PuzzleSpec {
        val numSteps = if (tier == 1) 3 else 4
        val numBlanks = if (tier == 1) 2 else 3
        for (attempt in 0 until 200) {
            val rng = Random(seed + attempt * 17L)
            val startVal = 2 + rng.nextInt(10)
            var cur = startVal
            val steps = ArrayList<ChainStepSpec>()
            var ok = true
            val pool = if (tier == 1) arrayOf("+", "-", "*") else arrayOf("+", "-", "*", "/")
            for (i in 0 until numSteps) {
                var built = false
                for (t in 0 until 20) {
                    val op = pool[rng.nextInt(pool.size)]
                    val operand = 2 + rng.nextInt(8)
                    val nxt = MathEvaluator.applyOp(cur, op, operand)
                    if (nxt != null && nxt in 2..200) {
                        steps.add(ChainStepSpec(op, operand, false, operand))
                        cur = nxt
                        built = true
                        break
                    }
                }
                if (!built) { ok = false; break }
            }
            if (!ok) continue
            val blanks = (0 until numSteps).shuffled(rng).take(numBlanks).toSet()
            val finalSteps = steps.mapIndexed { idx, s -> if (idx in blanks) s.copy(isBlank = true) else s }
            val tray = finalSteps.filter { it.isBlank }.map { it.answer }.sorted()
            val spec = PuzzleSpec(
                levelId = levelId, worldId = 11, worldName = worldName,
                category = PuzzleCategory.CHAIN_PATH, seed = seed + attempt, isBoss = false,
                template = "CHAIN_$numSteps", rows = 0, cols = 0,
                cells = emptyList(), equations = emptyList(), nodes = emptyList(),
                chainPuzzle = ChainPuzzleSpec(startVal, cur, finalSteps),
                tray = tray, decoys = emptyList(), parMoves = numBlanks,
                difficultyScore = (28 + tier * 20).coerceAtMost(95),
                mechanicTags = listOf("chain_path")
            )
            if (hasUniqueChainSolution(spec)) return spec
        }
        return generateSeededPuzzle(levelId, seed + 777L, 1, worldName, null)
    }

    private fun hasUniqueChainSolution(spec: PuzzleSpec): Boolean {
        val ch = spec.chainPuzzle ?: return false
        val blankIdxs = ch.steps.indices.filter { ch.steps[it].isBlank }
        val counts = HashMap<Int, Int>()
        spec.tray.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        val distinct = counts.keys.sorted()
        var sols = 0
        fun dfs(bi: Int, running: Int) {
            if (sols >= 2) return
            val prev = if (bi > 0) blankIdxs[bi - 1] + 1 else 0
            val next = if (bi < blankIdxs.size) blankIdxs[bi] else ch.steps.size
            var cur = running
            for (k in prev until next) {
                cur = MathEvaluator.applyOp(cur, ch.steps[k].op, ch.steps[k].operand) ?: return
                if (cur <= 0) return
            }
            if (bi == blankIdxs.size) {
                if (cur == ch.targetValue) sols++
                return
            }
            val step = ch.steps[blankIdxs[bi]]
            for (v in distinct) {
                val rem = counts[v] ?: 0
                if (rem <= 0) continue
                val nxt = MathEvaluator.applyOp(cur, step.op, v) ?: continue
                if (nxt <= 0) continue
                counts[v] = rem - 1
                dfs(bi + 1, nxt)
                counts[v] = rem
            }
        }
        dfs(0, ch.startValue)
        return sols == 1
    }

    private fun generateCagePuzzle(levelId: Int, seed: Long, n: Int, worldName: String): PuzzleSpec {
        val base3 = listOf(listOf(1, 2, 3), listOf(2, 3, 1), listOf(3, 1, 2))
        val base4 = listOf(listOf(1, 2, 3, 4), listOf(2, 3, 4, 1), listOf(3, 4, 1, 2), listOf(4, 1, 2, 3))
        for (attempt in 0 until 250) {
            val rng = Random(seed + attempt * 29L)
            val grid = (if (n == 3) base3 else base4).map { it.toMutableList() }.toMutableList()
            grid.shuffle(rng)
            val colPerm = (0 until n).shuffled(rng)
            val digits = (1..n).shuffled(rng)
            val finalGrid = grid.map { row -> colPerm.map { c -> digits[row[c] - 1] } }
            val cells = (0 until n).flatMap { r -> (0 until n).map { c -> Coord(r, c) } }.shuffled(rng)
            val taken = HashSet<Coord>()
            val cages = ArrayList<CageSpec>()
            var cid = 1
            for (pos in cells) {
                if (pos in taken) continue
                val nbrs = listOf(Coord(pos.r + 1, pos.c), Coord(pos.r - 1, pos.c), Coord(pos.r, pos.c + 1), Coord(pos.r, pos.c - 1))
                    .filter { it.r in 0 until n && it.c in 0 until n && it !in taken }
                if (nbrs.isEmpty() || (cages.isEmpty() && rng.nextBoolean())) {
                    taken.add(pos)
                    cages.add(CageSpec("C${cid++}", listOf(pos), "=", finalGrid[pos.r][pos.c]))
                } else {
                    val nbr = nbrs[rng.nextInt(nbrs.size)]
                    taken.add(pos); taken.add(nbr)
                    val a = finalGrid[pos.r][pos.c]; val b = finalGrid[nbr.r][nbr.c]
                    val op = if (rng.nextBoolean()) "+" else if (rng.nextBoolean()) "*" else "-"
                    val target = when (op) { "+" -> a + b; "*" -> a * b; else -> kotlin.math.abs(a - b) }
                    cages.add(CageSpec("C${cid++}", listOf(pos, nbr), op, target))
                }
            }
            val spec = PuzzleSpec(
                levelId = levelId, worldId = 11, worldName = worldName,
                category = PuzzleCategory.CAGE_DEDUCTION, seed = seed + attempt, isBoss = false,
                template = "CAGE_${n}X$n", rows = n, cols = n,
                cells = emptyList(), equations = emptyList(), nodes = emptyList(),
                cagePuzzle = CagePuzzleSpec(n, cages, finalGrid),
                tray = emptyList(), decoys = emptyList(), parMoves = n * n,
                difficultyScore = if (n == 3) 34 else 66,
                mechanicTags = listOf("cage_deduction")
            )
            if (hasUniqueCageSolution(spec)) return spec
        }
        return generateSeededPuzzle(levelId, seed + 888L, 1, worldName, null)
    }

    private fun hasUniqueCageSolution(spec: PuzzleSpec): Boolean {
        val cp = spec.cagePuzzle ?: return false
        val n = cp.size
        val board = Array(n) { IntArray(n) }
        var sols = 0
        fun dfs(pos: Int) {
            if (sols >= 2) return
            if (pos == n * n) {
                val ok = cp.cages.all { cg ->
                    val vals = cg.cells.map { board[it.r][it.c] }
                    when (cg.op) {
                        "=" -> vals[0] == cg.target
                        "+" -> vals.sum() == cg.target
                        "*" -> vals.fold(1) { a, b -> a * b } == cg.target
                        "-" -> kotlin.math.abs(vals[0] - vals[1]) == cg.target
                        "/" -> maxOf(vals[0], vals[1]) / minOf(vals[0], vals[1]) == cg.target &&
                            maxOf(vals[0], vals[1]) % minOf(vals[0], vals[1]) == 0
                        else -> false
                    }
                }
                if (ok) sols++
                return
            }
            val r = pos / n; val c = pos % n
            for (d in 1..n) {
                if ((0 until n).any { board[r][it] == d || board[it][c] == d }) continue
                board[r][c] = d
                dfs(pos + 1)
                board[r][c] = 0
            }
        }
        dfs(0)
        return sols == 1
    }

    private data class TemplateSpec(
        val name: String,
        val rows: Int,
        val cols: Int,
        val operands: List<Coord>,
        val eqs: List<EqTpl>
    )

    private data class EqTpl(
        val id: String,
        val dir: String,
        val opCoords: List<Coord>,
        val symCoords: List<Coord>,
        val eqCoord: Coord,
        val resCoord: Coord
    )

    private val TPL_BOX = TemplateSpec(
        "BOX_2X2", 5, 5,
        listOf(Coord(0, 0), Coord(0, 2), Coord(2, 0), Coord(2, 2)),
        listOf(
            EqTpl("H1", "H", listOf(Coord(0, 0), Coord(0, 2)), listOf(Coord(0, 1)), Coord(0, 3), Coord(0, 4)),
            EqTpl("H2", "H", listOf(Coord(2, 0), Coord(2, 2)), listOf(Coord(2, 1)), Coord(2, 3), Coord(2, 4)),
            EqTpl("V1", "V", listOf(Coord(0, 0), Coord(2, 0)), listOf(Coord(1, 0)), Coord(3, 0), Coord(4, 0)),
            EqTpl("V2", "V", listOf(Coord(0, 2), Coord(2, 2)), listOf(Coord(1, 2)), Coord(3, 2), Coord(4, 2))
        )
    )

    private val TPL_PEMDAS = TemplateSpec(
        "PEMDAS_3X2", 5, 7,
        listOf(Coord(0, 0), Coord(0, 2), Coord(0, 4), Coord(2, 0), Coord(2, 2), Coord(2, 4)),
        listOf(
            EqTpl("H1", "H", listOf(Coord(0, 0), Coord(0, 2), Coord(0, 4)), listOf(Coord(0, 1), Coord(0, 3)), Coord(0, 5), Coord(0, 6)),
            EqTpl("H2", "H", listOf(Coord(2, 0), Coord(2, 2), Coord(2, 4)), listOf(Coord(2, 1), Coord(2, 3)), Coord(2, 5), Coord(2, 6)),
            EqTpl("V1", "V", listOf(Coord(0, 0), Coord(2, 0)), listOf(Coord(1, 0)), Coord(3, 0), Coord(4, 0)),
            EqTpl("V2", "V", listOf(Coord(0, 2), Coord(2, 2)), listOf(Coord(1, 2)), Coord(3, 2), Coord(4, 2)),
            EqTpl("V3", "V", listOf(Coord(0, 4), Coord(2, 4)), listOf(Coord(1, 4)), Coord(3, 4), Coord(4, 4))
        )
    )

    private val TPL_PEMDAS_2X3 = TemplateSpec(
        "PEMDAS_2X3", 7, 5,
        listOf(Coord(0, 0), Coord(0, 2), Coord(2, 0), Coord(2, 2), Coord(4, 0), Coord(4, 2)),
        listOf(
            EqTpl("H1", "H", listOf(Coord(0, 0), Coord(0, 2)), listOf(Coord(0, 1)), Coord(0, 3), Coord(0, 4)),
            EqTpl("H2", "H", listOf(Coord(2, 0), Coord(2, 2)), listOf(Coord(2, 1)), Coord(2, 3), Coord(2, 4)),
            EqTpl("H3", "H", listOf(Coord(4, 0), Coord(4, 2)), listOf(Coord(4, 1)), Coord(4, 3), Coord(4, 4)),
            EqTpl("V1", "V", listOf(Coord(0, 0), Coord(2, 0), Coord(4, 0)), listOf(Coord(1, 0), Coord(3, 0)), Coord(5, 0), Coord(6, 0)),
            EqTpl("V2", "V", listOf(Coord(0, 2), Coord(2, 2), Coord(4, 2)), listOf(Coord(1, 2), Coord(3, 2)), Coord(5, 2), Coord(6, 2))
        )
    )

    private val TPL_LATTICE_5EQ = TemplateSpec(
        "LATTICE_5EQ", 7, 7,
        listOf(
            Coord(0, 0), Coord(0, 2), Coord(0, 4),
            Coord(2, 0), Coord(2, 2), Coord(2, 4),
            Coord(4, 0), Coord(4, 2), Coord(4, 4)
        ),
        listOf(
            EqTpl("H1", "H", listOf(Coord(0, 0), Coord(0, 2), Coord(0, 4)), listOf(Coord(0, 1), Coord(0, 3)), Coord(0, 5), Coord(0, 6)),
            EqTpl("H2", "H", listOf(Coord(2, 0), Coord(2, 2), Coord(2, 4)), listOf(Coord(2, 1), Coord(2, 3)), Coord(2, 5), Coord(2, 6)),
            EqTpl("H3", "H", listOf(Coord(4, 0), Coord(4, 2), Coord(4, 4)), listOf(Coord(4, 1), Coord(4, 3)), Coord(4, 5), Coord(4, 6)),
            EqTpl("V1", "V", listOf(Coord(0, 0), Coord(2, 0), Coord(4, 0)), listOf(Coord(1, 0), Coord(3, 0)), Coord(5, 0), Coord(6, 0)),
            EqTpl("V2", "V", listOf(Coord(0, 2), Coord(2, 2), Coord(4, 2)), listOf(Coord(1, 2), Coord(3, 2)), Coord(5, 2), Coord(6, 2))
        )
    )

    private val TPL_LATTICE = TemplateSpec(
        "LATTICE_3X3", 7, 7,
        listOf(
            Coord(0, 0), Coord(0, 2), Coord(0, 4),
            Coord(2, 0), Coord(2, 2), Coord(2, 4),
            Coord(4, 0), Coord(4, 2), Coord(4, 4)
        ),
        listOf(
            EqTpl("H1", "H", listOf(Coord(0, 0), Coord(0, 2), Coord(0, 4)), listOf(Coord(0, 1), Coord(0, 3)), Coord(0, 5), Coord(0, 6)),
            EqTpl("H2", "H", listOf(Coord(2, 0), Coord(2, 2), Coord(2, 4)), listOf(Coord(2, 1), Coord(2, 3)), Coord(2, 5), Coord(2, 6)),
            EqTpl("H3", "H", listOf(Coord(4, 0), Coord(4, 2), Coord(4, 4)), listOf(Coord(4, 1), Coord(4, 3)), Coord(4, 5), Coord(4, 6)),
            EqTpl("V1", "V", listOf(Coord(0, 0), Coord(2, 0), Coord(4, 0)), listOf(Coord(1, 0), Coord(3, 0)), Coord(5, 0), Coord(6, 0)),
            EqTpl("V2", "V", listOf(Coord(0, 2), Coord(2, 2), Coord(4, 2)), listOf(Coord(1, 2), Coord(3, 2)), Coord(5, 2), Coord(6, 2)),
            EqTpl("V3", "V", listOf(Coord(0, 4), Coord(2, 4), Coord(4, 4)), listOf(Coord(1, 4), Coord(3, 4)), Coord(5, 4), Coord(6, 4))
        )
    )

    fun generateSeededPuzzle(
        virtualLevelId: Int,
        seed: Long,
        tier: Int,
        worldName: String,
        targetMechanicTag: String?,
        category: PuzzleCategory = PuzzleCategory.HYBRID_CONDUIT
    ): PuzzleSpec {
        val rng = Random(seed)
        val tpl = when {
            targetMechanicTag == "pemdas_precedence" -> if (rng.nextBoolean()) TPL_PEMDAS else TPL_PEMDAS_2X3
            tier == 1 -> TPL_BOX
            tier == 2 -> if (rng.nextBoolean()) TPL_PEMDAS else TPL_PEMDAS_2X3
            else -> if (rng.nextBoolean()) TPL_LATTICE else TPL_LATTICE_5EQ
        }

        val maxVal = when (tier) {
            1 -> 14
            2 -> 20
            else -> 26
        }

        for (attempt in 0 until 250) {
            val opVals = tpl.operands.associateWith { 2 + rng.nextInt(maxVal - 1) }
            val eqsOut = ArrayList<PuzzleEquation>()
            var allEqsOk = true

            for ((idx, eqTpl) in tpl.eqs.withIndex()) {
                var built: PuzzleEquation? = null
                for (t in 0 until 35) {
                    val ops = pickOps(eqTpl.symCoords.size, targetMechanicTag, idx == 0, rng)
                    val vals = eqTpl.opCoords.map { opVals[it]!! }
                    val res = MathEvaluator.evalEquation(vals, ops)
                    if (res != null && res in 1..250) {
                        built = PuzzleEquation(
                            id = eqTpl.id,
                            direction = eqTpl.dir,
                            operandCells = eqTpl.opCoords,
                            opCells = eqTpl.symCoords,
                            ops = ops,
                            equalsCell = eqTpl.eqCoord,
                            resultCell = eqTpl.resCoord,
                            result = res,
                            pemdasRight = MathEvaluator.hasPemdasPriorityRight(ops)
                        )
                        break
                    }
                }
                if (built == null) {
                    allEqsOk = false
                    break
                }
                eqsOut.add(built)
            }
            if (!allEqsOk) continue
            if (targetMechanicTag == "exact_division" && eqsOut.none { "/" in it.ops }) continue
            if (targetMechanicTag == "pemdas_precedence" && eqsOut.none { it.pemdasRight }) continue

            val shuffled = tpl.operands.shuffled(rng)
            val blanksCount = when (tier) {
                1 -> 3
                2 -> 4
                else -> 6
            }.coerceAtMost(shuffled.size)

            val blanks = shuffled.take(blanksCount)
            val feedCoord = blanks[0]
            val feedVal = opVals[feedCoord]!!
            val trayBlanks = blanks
            val useBidir = true

            val node = buildNode(
                desiredOut = null,
                feedCoord = feedCoord,
                feedVal = feedVal,
                linkedCoord = null,
                tier = tier,
                rng = rng
            ) ?: continue

            val tray = trayBlanks.map { opVals[it]!! }.sorted()
            val fixedSet = tpl.operands.toSet() - blanks.toSet()

            val cellsOut = ArrayList<PuzzleCell>()
            for (coord in tpl.operands) {
                if (coord in fixedSet) {
                    cellsOut.add(
                        PuzzleCell(coord, CellType.NUMBER_FIXED, value = opVals[coord], answer = opVals[coord])
                    )
                } else {
                    cellsOut.add(
                        PuzzleCell(
                            coord, CellType.NUMBER_INPUT, value = null, answer = opVals[coord],
                            feedsNodeId = if (coord == feedCoord) "N1" else null
                        )
                    )
                }
            }

            val addedSpecial = HashSet<Coord>()
            for (eq in eqsOut) {
                eq.opCells.forEachIndexed { i, c ->
                    if (addedSpecial.add(c)) {
                        cellsOut.add(PuzzleCell(c, CellType.OPERATOR, op = eq.ops[i]))
                    }
                }
                if (addedSpecial.add(eq.equalsCell)) {
                    cellsOut.add(PuzzleCell(eq.equalsCell, CellType.EQUALS))
                }
                if (addedSpecial.add(eq.resultCell)) {
                    cellsOut.add(PuzzleCell(eq.resultCell, CellType.RESULT, value = eq.result))
                }
            }

            val tags = ArrayList<String>()
            if (eqsOut.any { it.pemdasRight }) tags.add("pemdas_precedence")
            if (eqsOut.any { "/" in it.ops }) tags.add("exact_division")
            if (useBidir) tags.add("bidirectional_conduit")
            if (tags.isEmpty()) tags.add("core_hybrid")

            val spec = PuzzleSpec(
                levelId = virtualLevelId,
                worldId = 11,
                worldName = worldName,
                category = category,
                seed = seed + attempt,
                isBoss = false,
                template = tpl.name,
                rows = tpl.rows,
                cols = tpl.cols,
                cells = cellsOut,
                equations = eqsOut,
                nodes = listOf(node),
                tray = tray,
                decoys = emptyList(),
                parMoves = blanksCount + 1,
                difficultyScore = (30 + tier * 22).coerceAtMost(98),
                mechanicTags = tags
            )

            if (hasUniqueSolution(spec)) {
                return spec
            }
        }
        // Fallback deterministic safe seed if rare attempt loop exhausts
        return generateSeededPuzzle(virtualLevelId, seed + 99991L, 1, worldName, null)
    }

    private fun pickOps(count: Int, tag: String?, forceSpecial: Boolean, rng: Random): List<String> {
        val pool = arrayOf("+", "-", "*", "/")
        if (count == 1) {
            return if (tag == "exact_division" && forceSpecial) listOf("/") else listOf(pool[rng.nextInt(pool.size)])
        }
        val op1 = if (rng.nextInt(10) < 7) (if (rng.nextBoolean()) "+" else "-") else pool[rng.nextInt(pool.size)]
        val op2 = if (tag == "pemdas_precedence" || rng.nextInt(10) < 7) {
            if (rng.nextBoolean()) "*" else "/"
        } else {
            pool[rng.nextInt(pool.size)]
        }
        return listOf(op1, op2)
    }

    private fun buildNode(
        desiredOut: Int?,
        feedCoord: Coord?,
        feedVal: Int?,
        linkedCoord: Coord?,
        tier: Int,
        rng: Random
    ): ClueNode? {
        val candidates = MathEvaluator.NODE_RULES.filter {
            (it.arity == 3 || (tier >= 3 && it.arity == 4)) && it.minWorld <= tier * 3
        }.shuffled(rng)
        for (rule in candidates) {
            var inputs: List<Int>? = null
            var actualOut = desiredOut
            for (t in 0 until 60) {
                val cand = (0 until rule.arity).map { idx ->
                    if (idx == 0 && feedVal != null) feedVal else (2 + rng.nextInt(9))
                }
                val ev = rule.eval(cand)
                if (desiredOut == null) {
                    if (ev != null && ev in 2..120) {
                        inputs = cand
                        actualOut = ev
                        break
                    }
                } else if (ev == desiredOut) {
                    inputs = cand
                    break
                }
            }
            if (inputs == null || actualOut == null) continue

            val examples = ArrayList<ClueExample>()
            for (t in 0 until 50) {
                if (examples.size == 2) break
                val ei = (0 until rule.arity).map { 2 + rng.nextInt(8) }
                if (ei == inputs || examples.any { it.inputs == ei }) continue
                val eo = rule.eval(ei)
                if (eo != null && eo in 2..95) {
                    examples.add(ClueExample(ei, eo))
                }
            }
            if (examples.size < 2) continue

            // Unambiguity check across same-shape rules
            val ambiguous = MathEvaluator.NODE_RULES.any { other ->
                other.ruleId != rule.ruleId &&
                    other.shape == rule.shape &&
                    other.arity == rule.arity &&
                    examples.all { other.eval(it.inputs) == it.output } &&
                    other.eval(inputs) != actualOut
            }
            if (ambiguous) continue

            val targetSlots = inputs.mapIndexed { i, v ->
                if (i == 0 && feedCoord != null) NodeInputSlot.CellFeed(feedCoord)
                else NodeInputSlot.Literal(v)
            }
            return ClueNode(
                id = "N1",
                shape = rule.shape,
                ruleId = rule.ruleId,
                formulaText = rule.formulaDesc,
                direction = if (feedCoord != null) NodeDirection.GRID_TO_NODE_TO_GRID else NodeDirection.NODE_TO_GRID,
                examples = examples,
                targetInputs = targetSlots,
                targetAnswer = actualOut,
                linkedGridCell = linkedCoord,
                linkedNodeId = null,
                feedGridCell = feedCoord
            )
        }
        return null
    }

    /**
     * Verifies unique solvability over all supported Endless/Practice categories.
     */
    fun hasUniqueSolution(spec: PuzzleSpec): Boolean {
        if (spec.category == PuzzleCategory.CAGE_DEDUCTION) return hasUniqueCageSolution(spec)
        if (spec.category == PuzzleCategory.CHAIN_PATH) return hasUniqueChainSolution(spec)
        if (spec.category == PuzzleCategory.PATTERN_SIGIL) return spec.nodes.isNotEmpty()
        val fixed = spec.cells.filter { it.type == CellType.NUMBER_FIXED }.associate { it.coord to it.value!! }
        val inputCoords = spec.cells.filter { it.type == CellType.NUMBER_INPUT }.map { it.coord }
        val conduitCell = spec.cells.firstOrNull { it.type == CellType.CONDUIT }
        val node = spec.nodes.firstOrNull() ?: return false
        val rule = MathEvaluator.getRule(node.ruleId) ?: return false

        val trayCounts = HashMap<Int, Int>()
        for (v in spec.tray) trayCounts[v] = (trayCounts[v] ?: 0) + 1
        val distinct = trayCounts.keys.sorted()

        var solCount = 0

        fun dfs(idx: Int, assigned: MutableMap<Coord, Int>) {
            if (solCount >= 2) return
            if (idx == inputCoords.size) {
                val nodeInputs = node.targetInputs.map { slot ->
                    when (slot) {
                        is NodeInputSlot.Literal -> slot.value
                        is NodeInputSlot.CellFeed -> assigned[slot.coord] ?: return
                        is NodeInputSlot.NodeFeed -> return
                    }
                }
                val nOut = rule.eval(nodeInputs) ?: return
                if (nOut <= 0) return
                if (conduitCell != null) assigned[conduitCell.coord] = nOut
                val ok = spec.equations.all { eq ->
                    val vals = eq.operandCells.map { assigned[it] ?: return@all false }
                    MathEvaluator.evalEquation(vals, eq.ops) == eq.result
                }
                if (conduitCell != null) assigned.remove(conduitCell.coord)
                if (ok) solCount++
                return
            }

            val coord = inputCoords[idx]
            for (v in distinct) {
                val rem = trayCounts[v] ?: 0
                if (rem <= 0) continue
                trayCounts[v] = rem - 1
                assigned[coord] = v
                dfs(idx + 1, assigned)
                assigned.remove(coord)
                trayCounts[v] = rem
                if (solCount >= 2) return
            }
        }

        dfs(0, fixed.toMutableMap())
        return solCount == 1
    }
}
