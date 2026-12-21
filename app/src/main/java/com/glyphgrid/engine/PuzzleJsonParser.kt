package com.glyphgrid.engine

/**
 * Dependency-free recursive-descent JSON reader for all 5 GlyphGrid puzzle categories.
 */
object PuzzleJsonParser {

    private class Reader(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWs()
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON object")
        }

        private fun parseArray(): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON array")
        }

        private fun parseString(): String {
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    val esc = src[pos++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = src.substring(pos, pos + 4)
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else {
                pos += 5
                false
            }
        }

        private fun parseNull(): Any? {
            pos += 4
            return null
        }

        private fun parseNumber(): Long {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            val raw = src.substring(start, pos)
            return if (raw.contains('.')) raw.toDouble().toLong() else raw.toLong()
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun parseIndexPack(json: String): LevelIndexPack {
        val root = Reader(json).parseValue() as Map<String, Any?>
        val total = (root["totalLevels"] as Number).toInt()
        val worldsRaw = root["worlds"] as List<Map<String, Any?>>
        val levelsRaw = root["levels"] as List<Map<String, Any?>>
        val worlds = worldsRaw.map { w ->
            WorldSummary(
                worldId = (w["worldId"] as Number).toInt(),
                name = w["name"] as String,
                startLevel = (w["startLevel"] as Number).toInt(),
                endLevel = (w["endLevel"] as Number).toInt()
            )
        }
        val entries = levelsRaw.map { l ->
            LevelIndexEntry(
                levelId = (l["levelId"] as Number).toInt(),
                worldId = (l["worldId"] as Number).toInt(),
                category = PuzzleCategory.fromWire(l["category"] as String?),
                isBoss = l["isBoss"] as Boolean,
                difficultyScore = (l["difficultyScore"] as Number).toInt(),
                parMoves = (l["parMoves"] as Number).toInt(),
                mechanicTags = (l["mechanicTags"] as List<String>)
            )
        }
        return LevelIndexPack(total, worlds, entries)
    }

    @Suppress("UNCHECKED_CAST")
    fun parseWorldLevels(json: String): List<PuzzleSpec> {
        val root = Reader(json).parseValue() as Map<String, Any?>
        val levelsRaw = root["levels"] as List<Map<String, Any?>>
        return levelsRaw.map { parsePuzzleMap(it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parsePuzzleMap(m: Map<String, Any?>): PuzzleSpec {
        val cells = (m["cells"] as List<Map<String, Any?>>).map { c ->
            PuzzleCell(
                coord = Coord((c["r"] as Number).toInt(), (c["c"] as Number).toInt()),
                type = CellType.valueOf(c["type"] as String),
                value = (c["value"] as Number?)?.toInt(),
                answer = (c["answer"] as Number?)?.toInt(),
                op = c["op"] as String?,
                linkedNodeId = c["linkedNodeId"] as String?,
                feedsNodeId = c["feedsNodeId"] as String?
            )
        }

        val equations = (m["equations"] as List<Map<String, Any?>>).map { eq ->
            PuzzleEquation(
                id = eq["id"] as String,
                direction = eq["direction"] as String,
                operandCells = (eq["operandCells"] as List<List<Number>>).map { Coord(it[0].toInt(), it[1].toInt()) },
                opCells = (eq["opCells"] as List<List<Number>>).map { Coord(it[0].toInt(), it[1].toInt()) },
                ops = eq["ops"] as List<String>,
                equalsCell = (eq["equalsCell"] as List<Number>).let { Coord(it[0].toInt(), it[1].toInt()) },
                resultCell = (eq["resultCell"] as List<Number>).let { Coord(it[0].toInt(), it[1].toInt()) },
                result = (eq["result"] as Number).toInt(),
                pemdasRight = eq["pemdasRight"] as Boolean
            )
        }

        val nodes = (m["nodes"] as List<Map<String, Any?>>).map { n ->
            val examples = (n["examples"] as List<Map<String, Any?>>).map { ex ->
                ClueExample(
                    inputs = (ex["inputs"] as List<Number>).map { it.toInt() },
                    output = (ex["output"] as Number).toInt()
                )
            }
            val targetInputs = (n["targetInputs"] as List<Any?>).map { slot ->
                when (slot) {
                    is Number -> NodeInputSlot.Literal(slot.toInt())
                    is String -> {
                        if (slot.startsWith("CELL:")) {
                            val parts = slot.split(":")
                            NodeInputSlot.CellFeed(Coord(parts[1].toInt(), parts[2].toInt()))
                        } else if (slot.startsWith("NODE:")) {
                            NodeInputSlot.NodeFeed(slot.removePrefix("NODE:"))
                        } else {
                            throw IllegalArgumentException("Unknown node slot: $slot")
                        }
                    }
                    else -> throw IllegalArgumentException("Invalid slot $slot")
                }
            }
            val linkedGrid = (n["linkedGridCell"] as List<Number>?)?.let { Coord(it[0].toInt(), it[1].toInt()) }
            val feedGrid = (n["feedGridCell"] as List<Number>?)?.let { Coord(it[0].toInt(), it[1].toInt()) }
            ClueNode(
                id = n["id"] as String,
                shape = NodeShape.valueOf(n["shape"] as String),
                ruleId = n["ruleId"] as String,
                formulaText = n["formulaText"] as String,
                direction = NodeDirection.valueOf(n["direction"] as String),
                examples = examples,
                targetInputs = targetInputs,
                targetAnswer = (n["targetAnswer"] as Number).toInt(),
                linkedGridCell = linkedGrid,
                linkedNodeId = n["linkedNodeId"] as String?,
                feedGridCell = feedGrid
            )
        }

        val cageRaw = m["cagePuzzle"] as Map<String, Any?>?
        val cagePuzzle = cageRaw?.let { cp ->
            val cages = (cp["cages"] as List<Map<String, Any?>>).map { cg ->
                CageSpec(
                    id = cg["id"] as String,
                    cells = (cg["cells"] as List<List<Number>>).map { Coord(it[0].toInt(), it[1].toInt()) },
                    op = cg["op"] as String,
                    target = (cg["target"] as Number).toInt()
                )
            }
            val sol = (cp["solution"] as List<List<Number>>).map { row -> row.map { it.toInt() } }
            CagePuzzleSpec(size = (cp["size"] as Number).toInt(), cages = cages, solution = sol)
        }

        val chainRaw = m["chainPuzzle"] as Map<String, Any?>?
        val chainPuzzle = chainRaw?.let { ch ->
            val steps = (ch["steps"] as List<Map<String, Any?>>).map { st ->
                ChainStepSpec(
                    op = st["op"] as String,
                    operand = (st["operand"] as Number).toInt(),
                    isBlank = st["isBlank"] as Boolean,
                    answer = (st["answer"] as Number).toInt()
                )
            }
            ChainPuzzleSpec(
                startValue = (ch["startValue"] as Number).toInt(),
                targetValue = (ch["targetValue"] as Number).toInt(),
                steps = steps
            )
        }

        return PuzzleSpec(
            levelId = (m["levelId"] as Number).toInt(),
            worldId = (m["worldId"] as Number).toInt(),
            worldName = m["worldName"] as String,
            category = PuzzleCategory.fromWire(m["category"] as String?),
            seed = (m["seed"] as Number).toLong(),
            isBoss = m["isBoss"] as Boolean,
            template = m["template"] as String,
            rows = (m["rows"] as Number).toInt(),
            cols = (m["cols"] as Number).toInt(),
            cells = cells,
            equations = equations,
            nodes = nodes,
            cagePuzzle = cagePuzzle,
            chainPuzzle = chainPuzzle,
            tray = (m["tray"] as List<Number>).map { it.toInt() },
            decoys = (m["decoys"] as List<Number>).map { it.toInt() },
            parMoves = (m["parMoves"] as Number).toInt(),
            difficultyScore = (m["difficultyScore"] as Number).toInt(),
            mechanicTags = m["mechanicTags"] as List<String>
        )
    }
}
