package com.openapi.app.fxlab

/**
 * AGSL alpha 探针（**只在 testDebug**）：把 shader `main()` 里那条标量 `float alpha = …;`
 * 在给定像素坐标上真的求值出来。
 *
 * 为什么需要它：本机没有 API 33+ 设备，AGSL 的正向画面无法真机验证。而 specs 的硬口径
 * （「边缘/四角 alpha 收敛到 0，不能糊成一张板」「中心有画面」）光靠 grep `0.0` 是假证据 ——
 * 只有把 alpha 表达式求出来才算。
 *
 * 实现边界：只支持 Lab 里这几条 shader 用到的 AGSL 标量 + float2 子集；语句必须是扁平的
 * `T name = expr;`（没有 if/for）。任何认不出的标识符、函数或语句一律抛
 * [IllegalStateException]，绝不返回 0 —— 猜 0 会让「边缘为 0」的断言假绿，比红更糟。
 */
class AgslAlphaProbe(source: String) {

    private val statements: List<String> = mainBodyStatements(source)

    /**
     * @param px/py 像素坐标（AGSL `main(float2 coord)` 收到的就是像素坐标，不是 0..1）
     * @param uniforms shader 声明的 float uniform 值
     */
    fun alphaAt(px: Double, py: Double, uniforms: Map<String, Double>): Double {
        val env = HashMap<String, Any>()
        uniforms.forEach { (k, v) -> env[k] = v }
        env["coord"] = doubleArrayOf(px, py)
        var alpha: Double? = null
        for (raw in statements) {
            val stmt = raw.trim()
            if (stmt.isEmpty() || stmt.startsWith("return")) continue
            val decl = DECL.matchEntire(stmt)
                ?: throw IllegalStateException("unsupported statement: $stmt")
            val value = Parser(decl.groupValues[3], env).parse()
            if (decl.groupValues[2] == "alpha") {
                check(value is Double) { "alpha must be scalar, got vector: $stmt" }
                alpha = value
            } else {
                env[decl.groupValues[2]] = value
            }
        }
        return requireNotNull(alpha) { "shader has no 'float alpha = ...' statement" }
    }

    private fun mainBodyStatements(source: String): List<String> {
        val noComments = source.replace(LINE_COMMENT, "").replace(BLOCK_COMMENT, "")
        val open = noComments.indexOf("{", noComments.indexOf("main("))
        check(open >= 0) { "no main() body found" }
        var depth = 0
        var close = -1
        for (index in open..<noComments.length) {
            when (noComments[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) {
                        close = index
                        break
                    }
                }
            }
        }
        check(close > open) { "unbalanced main() body" }
        return splitStatements(noComments.substring(open + 1, close))
    }

    private fun splitStatements(body: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (c in body) {
            when (c) {
                '(' -> { depth++; current.append(c) }
                ')' -> { depth--; current.append(c) }
                ';' -> if (depth == 0) {
                    out += current.toString()
                    current.setLength(0)
                } else current.append(c)
                else -> current.append(c)
            }
        }
        if (current.toString().isNotBlank()) out += current.toString()
        return out
    }

    /** 递归下降：add := mul (('+'|'-') mul)*；mul := unary (('*'|'/') unary)*。 */
    private class Parser(private val text: String, private val env: Map<String, Any>) {
        private val tokens: List<String> = tokenize(text)
        private var i = 0

        fun parse(): Any {
            val value = parseAdd()
            check(i == tokens.size) { "trailing tokens in expression: $text" }
            return value
        }

        private fun parseAdd(): Any {
            var left = parseMul()
            while (peek() == "+" || peek() == "-") left = combine(next()!!, left, parseMul())
            return left
        }

        private fun parseMul(): Any {
            var left = parseUnary()
            while (peek() == "*" || peek() == "/") left = combine(next()!!, left, parseUnary())
            return left
        }

        private fun parseUnary(): Any {
            if (peek() == "-") {
                next()
                return mapValue(parseUnary()) { -it }
            }
            var value = parseAtom()
            while (peek() == ".") {
                next()
                value = swizzle(value, next()!!)
            }
            return value
        }

        private fun parseAtom(): Any {
            val tok = next() ?: throw IllegalStateException("empty expression in: $text")
            when {
                tok == "(" -> {
                    val value = parseAdd()
                    check(next() == ")") { "missing ) in: $text" }
                    return value
                }
                tok.first().isDigit() || tok.first() == '.' -> return tok.toDouble()
                tok in VECTOR_CTORS || tok in SCALAR_CTORS -> return ctor(tok, parseArgs(tok))
                tok in FUNCTION_NAMES -> return call(tok, parseArgs(tok))
                else -> return env[tok]
                    ?: throw IllegalStateException("unknown identifier '$tok' in: $text")
            }
        }

        private fun parseArgs(tok: String): List<Any> {
            check(peek() == "(") { "'$tok' must be called in: $text" }
            next()
            val args = mutableListOf<Any>()
            if (peek() != ")") {
                do {
                    args += parseAdd()
                } while (peek() == "," && next() == ",")
            }
            check(next() == ")") { "missing ) after $tok in: $text" }
            return args
        }

        private fun peek(): String? = tokens.getOrNull(i)
        private fun next(): String? = tokens.getOrNull(i++)
    }

    private companion object {
        val LINE_COMMENT = Regex("//[^\n]*")
        val BLOCK_COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val DECL = Regex(
            "(?s)^(float|half|float2|float3|float4|half2|half3|half4)\\s+([A-Za-z_][A-Za-z0-9_]*)\\s*=\\s*(.+)$",
        )
        val VECTOR_CTORS = setOf("float2", "float3", "float4", "half2", "half3", "half4")
        val SCALAR_CTORS = setOf("float", "half", "int")
        val FUNCTION_NAMES = setOf(
            "sin", "cos", "tan", "abs", "clamp", "min", "max", "mix", "smoothstep",
            "sqrt", "fract", "floor", "ceil", "pow", "exp", "log", "sign", "mod",
            "length", "distance", "normalize", "dot",
        )
        val TOKEN = Regex("""[A-Za-z_][A-Za-z0-9_]*|\d+\.\d*|\.\d+|\d+|[().,+\-*/]""")
        val SWIZZLE = mapOf('x' to 0, 'y' to 1, 'z' to 2, 'w' to 3)

        fun tokenize(text: String): List<String> =
            TOKEN.findAll(text).map { it.value }.toList()

        fun isVector(v: Any) = v is DoubleArray

        fun components(v: Any): DoubleArray = when (v) {
            is DoubleArray -> v
            is Double -> doubleArrayOf(v)
            else -> throw IllegalStateException("not a number: $v")
        }

        fun mapValue(v: Any, op: (Double) -> Double): Any = when (v) {
            is DoubleArray -> DoubleArray(v.size) { op(v[it]) }
            else -> op(components(v)[0])
        }

        fun combine(op: String, a: Any, b: Any): Any {
            val n = maxOf(components(a).size, components(b).size)
            val av = components(a)
            val bv = components(b)
            fun pick(arr: DoubleArray, idx: Int) = if (arr.size == 1) arr[0] else arr[idx]
            val out = DoubleArray(n) {
                val x = pick(av, it)
                val y = pick(bv, it)
                when (op) {
                    "+" -> x + y
                    "-" -> x - y
                    "*" -> x * y
                    "/" -> x / y
                    else -> throw IllegalStateException("unknown operator $op")
                }
            }
            return if (n == 1) out[0] else out
        }

        fun swizzle(value: Any, names: String): Any {
            val v = value as? DoubleArray
                ?: throw IllegalStateException("cannot .$names a scalar")
            val out = DoubleArray(names.length) {
                val axis = SWIZZLE[names[it]]
                    ?: throw IllegalStateException("bad swizzle .$names")
                v.getOrNull(axis) ?: throw IllegalStateException("bad swizzle .$names")
            }
            return if (out.size == 1) out[0] else out
        }

        fun ctor(name: String, args: List<Any>): Any {
            if (name in SCALAR_CTORS) return components(args.first())[0]
            val flat = args.flatMap { components(it).toList() }
            check(flat.isNotEmpty()) { "$name() needs arguments" }
            return if (flat.size == 1) flat[0] else DoubleArray(flat.size) { flat[it] }
        }

        /** xy 长度（AGSL 里 float2 用；标量按 (v,0) 处理）。 */
        fun xyLength(v: Any): Double {
            val c = components(v)
            return kotlin.math.hypot(c.getOrElse(0) { 0.0 }, c.getOrElse(1) { 0.0 })
        }

        fun call(name: String, args: List<Any>): Any = when (name) {
            "length" -> xyLength(args[0])
            "distance" -> xyLength(combine("-", args[0], args[1]))
            "normalize" -> {
                val v = components(args[0])
                val len = kotlin.math.hypot(v[0], v.getOrElse(1) { 0.0 })
                DoubleArray(v.size) { if (len == 0.0) 0.0 else v[it] / len }
            }
            "dot" -> {
                val a = components(args[0])
                val b = components(args[1])
                (0 until maxOf(a.size, b.size)).sumOf {
                    (if (a.size == 1) a[0] else a[it]) * (if (b.size == 1) b[0] else b[it])
                }
            }
            "sin" -> mapValue(args[0]) { kotlin.math.sin(it) }
            "cos" -> mapValue(args[0]) { kotlin.math.cos(it) }
            "tan" -> mapValue(args[0]) { kotlin.math.tan(it) }
            "abs" -> mapValue(args[0]) { kotlin.math.abs(it) }
            "sqrt" -> mapValue(args[0]) { kotlin.math.sqrt(it) }
            "fract" -> mapValue(args[0]) { it - kotlin.math.floor(it) }
            "floor" -> mapValue(args[0]) { kotlin.math.floor(it) }
            "ceil" -> mapValue(args[0]) { kotlin.math.ceil(it) }
            "exp" -> mapValue(args[0]) { kotlin.math.exp(it) }
            "log" -> mapValue(args[0]) { kotlin.math.ln(it) }
            "sign" -> mapValue(args[0]) { kotlin.math.sign(it) }
            "pow" -> combineBinary(args) { x, y -> Math.pow(x, y) }
            "mod" -> combineBinary(args) { x, y -> x - y * kotlin.math.floor(x / y) }
            "min" -> combineBinary(args) { x, y -> minOf(x, y) }
            "max" -> combineBinary(args) { x, y -> maxOf(x, y) }
            "mix" -> mix(args)
            "clamp" -> clampValue(args)
            "smoothstep" -> smoothstep(args)
            else -> throw IllegalStateException("unsupported function $name")
        }

        fun combineBinary(args: List<Any>, op: (Double, Double) -> Double): Any {
            val n = maxOf(components(args[0]).size, components(args[1]).size)
            val out = DoubleArray(n) {
                val a = components(args[0])
                val b = components(args[1])
                op(if (a.size == 1) a[0] else a[it], if (b.size == 1) b[0] else b[it])
            }
            return if (n == 1) out[0] else out
        }

        fun mix(args: List<Any>): Any = combineBinary(
            listOf(args[0], args[1]),
        ) { x, y -> x + (y - x) * components(args[2])[0] }

        fun clampValue(args: List<Any>): Any {
            val lo = components(args[1])[0]
            val hi = components(args[2])[0]
            return mapValue(args[0]) { it.coerceIn(lo, hi) }
        }

        fun smoothstep(args: List<Any>): Any {
            val e0 = components(args[0])[0]
            val e1 = components(args[1])[0]
            return mapValue(args[2]) { x ->
                val t = if (e1 == e0) 0.0 else ((x - e0) / (e1 - e0)).coerceIn(0.0, 1.0)
                t * t * (3.0 - 2.0 * t)
            }
        }
    }
}
