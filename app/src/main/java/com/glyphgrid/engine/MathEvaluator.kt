package com.glyphgrid.engine

/**
 * Strict integer-exact PEMDAS and Geometric Clue Node evaluator.
 * Matches tools/generate_and_verify.py 1-to-1.
 */
object MathEvaluator {

    fun applyOp(a: Int, op: String, b: Int): Int? = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*" -> a * b
        "/" -> if (b == 0 || a % b != 0) null else a / b
        else -> null
    }

    /**
     * Evaluates a 2-term (a op1 b) or 3-term (a op1 b op2 c) equation under strict PEMDAS:
     * multiplication and division evaluate BEFORE addition and subtraction;
     * operators of equal precedence evaluate left-to-right.
     */
    fun evalEquation(operands: List<Int>, ops: List<String>): Int? {
        if (operands.size == 2 && ops.size == 1) {
            return applyOp(operands[0], ops[0], operands[1])
        }
        if (operands.size == 3 && ops.size == 2) {
            val a = operands[0]
            val b = operands[1]
            val c = operands[2]
            val op1 = ops[0]
            val op2 = ops[1]
            val rightPriority = (op1 == "+" || op1 == "-") && (op2 == "*" || op2 == "/")
            return if (rightPriority) {
                val right = applyOp(b, op2, c) ?: return null
                applyOp(a, op1, right)
            } else {
                val left = applyOp(a, op1, b) ?: return null
                applyOp(left, op2, c)
            }
        }
        return null
    }

    fun hasPemdasPriorityRight(ops: List<String>): Boolean =
        ops.size == 2 && (ops[0] == "+" || ops[0] == "-") && (ops[1] == "*" || ops[1] == "/")

    data class NodeRuleDef(
        val ruleId: String,
        val shape: NodeShape,
        val arity: Int,
        val minWorld: Int,
        val formulaDesc: String,
        val eval: (List<Int>) -> Int?
    )

    val NODE_RULES: List<NodeRuleDef> = listOf(
        NodeRuleDef("TRI_SUM", NodeShape.TRIANGLE, 3, 1, "Top + Left + Right = Core") { v ->
            v[0] + v[1] + v[2]
        },
        NodeRuleDef("TRI_MUL_ADD", NodeShape.TRIANGLE, 3, 1, "(Top × Left) + Right = Core") { v ->
            v[0] * v[1] + v[2]
        },
        NodeRuleDef("TRI_MUL_SUB", NodeShape.TRIANGLE, 3, 2, "(Top × Left) − Right = Core") { v ->
            val r = v[0] * v[1] - v[2]
            if (r > 0) r else null
        },
        NodeRuleDef("RING_ADD_SUB", NodeShape.RING, 3, 1, "(Top + Right) − Left = Core") { v ->
            val r = v[0] + v[1] - v[2]
            if (r > 0) r else null
        },
        NodeRuleDef("RING_SUM_MUL", NodeShape.RING, 3, 2, "(Top + Right) × Left = Core") { v ->
            val r = (v[0] + v[1]) * v[2]
            if (r > 0) r else null
        },
        NodeRuleDef("RING_MUL_SUB", NodeShape.RING, 3, 3, "(Top × Right) − Left = Core") { v ->
            val r = v[0] * v[1] - v[2]
            if (r > 0) r else null
        },
        NodeRuleDef("BRIDGE_DIFF_MUL", NodeShape.BRIDGE, 3, 4, "(Left − Mid) × Right = Core") { v ->
            if (v[0] <= v[1]) null else (v[0] - v[1]) * v[2]
        },
        NodeRuleDef("BRIDGE_MUL_DIV", NodeShape.BRIDGE, 3, 5, "(Left × Mid) ÷ Right = Core") { v ->
            if (v[2] == 0 || (v[0] * v[1]) % v[2] != 0) null else {
                val r = (v[0] * v[1]) / v[2]
                if (r > 0) r else null
            }
        },
        NodeRuleDef("BRIDGE_SQ_ADD", NodeShape.BRIDGE, 3, 6, "(Left² + Mid) − Right = Core") { v ->
            val r = v[0] * v[0] + v[1] - v[2]
            if (r > 0) r else null
        },
        NodeRuleDef("DIAMOND_CROSS_DIFF", NodeShape.DIAMOND, 4, 3, "(Top × Bottom) − (Left + Right) = Core") { v ->
            val r = v[0] * v[1] - (v[2] + v[3])
            if (r > 0) r else null
        },
        NodeRuleDef("DIAMOND_WEIGHTED", NodeShape.DIAMOND, 4, 5, "(Top × Left) + (Bottom × Right) = Core") { v ->
            v[0] * v[2] + v[1] * v[3]
        },
        NodeRuleDef("DIAMOND_PAIR_MUL", NodeShape.DIAMOND, 4, 7, "(Top + Bottom) × (Left − Right) = Core") { v ->
            if (v[2] <= v[3]) null else (v[0] + v[1]) * (v[2] - v[3])
        }
    )

    private val ruleMap: Map<String, NodeRuleDef> = NODE_RULES.associateBy { it.ruleId }

    fun evaluateNodeRule(ruleId: String, inputs: List<Int>): Int? {
        val rule = ruleMap[ruleId] ?: return null
        if (inputs.size != rule.arity) return null
        return rule.eval(inputs)
    }

    fun getRule(ruleId: String): NodeRuleDef? = ruleMap[ruleId]

    fun formatOp(op: String, divisionSymbol: String): String = when (op) {
        "*" -> "×"
        "-" -> "−"
        "/" -> divisionSymbol
        else -> op
    }
}
