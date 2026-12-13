package cn.neeto.stockpot.core.ai

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * 一个很小的算式脚本。
 *
 * 模型心算三位数以上就靠不住：把 13 笔金额加起来，它经常差几十块，而且是「看起来很像」
 * 的那种差。所以给它一个能真算的东西，让它把算式写出来，答案由这里给。
 *
 * 为什么不是嵌一个 JS 引擎（Rhino/QuickJS）：那要几兆体积、要处理超时和死循环，
 * 还要防它读文件、发网络请求。而真正需要的只是加减乘除、几个统计函数——
 * 自己写一个 300 行的解释器，安全边界清清楚楚。
 *
 * 认这些：
 * - 数：`38.5`、`1e3`；货币符号 `¥ ￥ $` 自动去掉
 * - 运算符：`+ - * / % ^`、括号、一元负号
 * - 变量：`交通 = 38.5`，后面直接用
 * - 列表：`[38.5, 12, 600]`，配 `sum/avg/min/max/count`
 * - 函数：`sum avg min max count abs round(x,n) floor ceil sqrt pct(a,b) of(百分比,总数)`
 * - 注释：`#` 到行尾；一行一条语句，也可以拿 `;` 隔开
 *
 * 不认分支和循环：算账用不上，反而是死循环的来源。
 */
object CalcTool {

    fun all(): List<AiTool> = listOf(calc())

    private fun calc() = AiTool(
        name = "calc",
        title = "算数",
        desc = "精确计算，别心算。把算式写成脚本，它会算出准确结果：" +
            "可以定义变量、用括号、乘方，也能 sum/avg/min/max/round。" +
            "百分比两个方向都有：pct(部分, 总数) 求占比，of(百分比, 总数) 求那部分是多少。" +
            "凡是要把几笔金额相加、算占比、算平均值、算差额，先调它再回答。",
        params = buildJsonObject {
            putJsonObject("script") {
                put("type", "string")
                put(
                    "description",
                    "多行脚本，一行一条语句。示例：\n" +
                        "交通 = 38.5\n" +
                        "餐饮 = 600\n" +
                        "合计 = 交通 + 餐饮\n" +
                        "pct(餐饮, 合计)   # 餐饮占合计的百分之几\n" +
                        "也可以直接写表达式：sum([38.5, 12, 600])",
                )
            }
            putJsonObject("expression") {
                put("type", "string")
                put("description", "只想算一条式子时可以只传它，等价于 script")
            }
        },
        kind = ToolKind.LOCAL,
        run = { args, _ ->
            val script = args.raw("script")?.takeIf { it.isNotBlank() }
                ?: args.raw("expression")?.takeIf { it.isNotBlank() }
                ?: return@AiTool ToolResult.Fail("没给算式")
            when (val result = CalcScript.run(script)) {
                is CalcScript.Result.Ok -> ToolResult.Ok(result.text, result.summary)
                is CalcScript.Result.Fail -> ToolResult.Fail(result.message)
            }
        },
    )
}

/** 解释器本体。纯函数，喂一段脚本，吐结果或者一句能照着改的错话。 */
internal object CalcScript {

    sealed interface Result {
        data class Ok(val text: String, val summary: String) : Result
        data class Fail(val message: String) : Result
    }

    private class CalcError(val line: Int, val detail: String) : Exception(detail) {
        val human: String get() = if (line > 0) "第 $line 行：$detail" else detail
    }

    fun run(source: String): Result {
        if (source.isBlank()) return Result.Fail("脚本是空的")
        if (source.length > 4000) return Result.Fail("脚本太长了，拆成几条问吧")
        val stripped = source.replace("¥", "").replace("￥", "").replace("$", "")
        return try {
            val parser = Parser(tokenize(stripped))
            parser.parseScript()
        } catch (e: CalcError) {
            Result.Fail(e.human)
        }
    }

    /* ------------------------------ 词法 ------------------------------ */

    private enum class Kind { NUMBER, NAME, OP, LP, RP, LB, RB, COMMA, ASSIGN, SEP, EOF }

    private data class Token(val kind: Kind, val text: String, val line: Int)

    private fun tokenize(source: String): List<Token> {
        val out = mutableListOf<Token>()
        var i = 0
        var line = 1
        while (i < source.length) {
            val ch = source[i]
            when {
                ch == '\n' -> {
                    out += Token(Kind.SEP, "\n", line)
                    line++
                    i++
                }

                ch == ' ' || ch == '\t' || ch == '\r' -> i++

                // 注释到行尾；行尾本身还要留一个分隔符，不然上下两条语句会粘在一起
                ch == '#' -> {
                    while (i < source.length && source[i] != '\n') i++
                }

                ch == ';' || ch == '；' -> {
                    out += Token(Kind.SEP, ";", line)
                    i++
                }

                ch.isDigit() || (ch == '.' && i + 1 < source.length && source[i + 1].isDigit()) -> {
                    val start = i
                    while (i < source.length && (source[i].isDigit() || source[i] == '.')) i++
                    // 科学计数：1e3、2.5E-4
                    if (i < source.length && (source[i] == 'e' || source[i] == 'E')) {
                        val mark = i
                        i++
                        if (i < source.length && (source[i] == '+' || source[i] == '-')) i++
                        var digits = 0
                        while (i < source.length && source[i].isDigit()) {
                            i++
                            digits++
                        }
                        if (digits == 0) i = mark
                    }
                    out += Token(Kind.NUMBER, source.substring(start, i), line)
                }

                ch.isLetter() || ch == '_' || ch.code > 0x2E80 -> {
                    val start = i
                    while (i < source.length &&
                        (source[i].isLetterOrDigit() || source[i] == '_' || source[i].code > 0x2E80)
                    ) {
                        i++
                    }
                    out += Token(Kind.NAME, source.substring(start, i), line)
                }

                else -> {
                    val kind = when (ch) {
                        '+' , '-', '*', '/', '%', '^' -> Kind.OP
                        '（', '(' -> Kind.LP
                        '）', ')' -> Kind.RP
                        '【', '[' -> Kind.LB
                        '】', ']' -> Kind.RB
                        ',', '，' -> Kind.COMMA
                        '=' -> Kind.ASSIGN
                        else -> throw CalcError(line, "看不懂这个符号「$ch」")
                    }
                    out += Token(kind, ch.toString(), line)
                    i++
                }
            }
        }
        out += Token(Kind.EOF, "", line)
        return out
    }

    /* ------------------------------ 语法 ------------------------------ */

    private sealed interface Value {
        data class Num(val v: Double) : Value
        data class Items(val list: List<Double>) : Value
    }

    private class Parser(private val tokens: List<Token>) {
        private var index = 0
        private val vars = LinkedHashMap<String, Value>()
        private val steps = mutableListOf<String>()

        fun parseScript(): Result {
            var last: Value? = null
            while (!atEnd()) {
                skipSeparators()
                if (atEnd()) break
                val line = peek().line
                val name = if (peek().kind == Kind.NAME && peek(1).kind == Kind.ASSIGN) {
                    advance().text.also { advance() }
                } else {
                    null
                }
                val value = expression()
                last = value
                if (name != null) {
                    vars[name] = value
                    steps += "$name = ${render(value)}"
                } else {
                    steps += "= ${render(value)}"
                }
                if (!atEnd() && peek().kind != Kind.SEP) {
                    throw CalcError(peek().line, "多出来的内容「${peek().text}」，两条语句之间要换行")
                }
                if (line == 0) throw CalcError(0, "解析失败")
            }
            val answer = last ?: return Result.Fail("脚本里没有能算的式子")
            val text = buildString {
                append("结果：").append(render(answer))
                if (steps.size > 1) {
                    append("\n逐行：")
                    steps.forEachIndexed { order, step ->
                        append("\n  ").append(order + 1).append(". ").append(step)
                    }
                }
            }
            return Result.Ok(text, render(answer))
        }

        private fun expression(): Value {
            var left = term()
            while (!atEnd() && peek().kind == Kind.OP && (peek().text == "+" || peek().text == "-")) {
                val op = advance().text
                val right = term()
                left = Value.Num(number(left) + if (op == "+") number(right) else -number(right))
            }
            return left
        }

        private fun term(): Value {
            var left = power()
            while (!atEnd() && peek().kind == Kind.OP &&
                (peek().text == "*" || peek().text == "/" || peek().text == "%")
            ) {
                val op = advance().text
                val right = power()
                val a = number(left)
                val b = number(right)
                left = when (op) {
                    "*" -> Value.Num(a * b)
                    "/" -> {
                        if (b == 0.0) throw CalcError(peek().line, "除以 0 没意义")
                        Value.Num(a / b)
                    }
                    else -> {
                        if (b == 0.0) throw CalcError(peek().line, "对 0 取余没意义")
                        Value.Num(a % b)
                    }
                }
            }
            return left
        }

        /** 乘方从右往左结合：2^3^2 = 2^9 */
        private fun power(): Value {
            val base = unary()
            if (!atEnd() && peek().kind == Kind.OP && peek().text == "^") {
                advance()
                return Value.Num(number(base).pow(number(power())))
            }
            return base
        }

        private fun unary(): Value {
            if (!atEnd() && peek().kind == Kind.OP && (peek().text == "-" || peek().text == "+")) {
                val op = advance().text
                val inner = unary()
                return if (op == "-") Value.Num(-number(inner)) else inner
            }
            return primary()
        }

        private fun primary(): Value {
            if (atEnd()) throw CalcError(0, "式子没写完")
            val token = peek()
            return when (token.kind) {
                Kind.NUMBER -> {
                    advance()
                    Value.Num(token.text.toDoubleOrNull() ?: throw CalcError(token.line, "数字写坏了：${token.text}"))
                }

                Kind.NAME -> {
                    advance()
                    val name = token.text
                    if (!atEnd() && peek().kind == Kind.LP) {
                        advance()
                        val args = arguments()
                        call(name, args, token.line)
                    } else if (name == "pi") {
                        Value.Num(Math.PI)
                    } else if (name == "e") {
                        Value.Num(Math.E)
                    } else {
                        vars[name] ?: throw CalcError(token.line, "没有叫「$name」的变量")
                    }
                }

                Kind.LP -> {
                    advance()
                    val value = expression()
                    if (atEnd() || peek().kind != Kind.RP) throw CalcError(token.line, "括号没配上")
                    advance()
                    value
                }

                Kind.LB -> {
                    advance()
                    val items = mutableListOf<Double>()
                    if (!atEnd() && peek().kind == Kind.RB) {
                        advance()
                        return Value.Items(items)
                    }
                    while (true) {
                        val value = expression()
                        when (value) {
                            is Value.Num -> items += value.v
                            is Value.Items -> items += value.list
                        }
                        if (atEnd()) throw CalcError(token.line, "列表没关上")
                        if (peek().kind == Kind.COMMA) {
                            advance()
                            continue
                        }
                        if (peek().kind == Kind.RB) {
                            advance()
                            break
                        }
                        throw CalcError(peek().line, "列表里少了逗号")
                    }
                    Value.Items(items)
                }

                else -> throw CalcError(token.line, "式子在这里断了：「${token.text}」")
            }
        }

        private fun arguments(): List<Value> {
            val args = mutableListOf<Value>()
            if (!atEnd() && peek().kind == Kind.RP) {
                advance()
                return args
            }
            while (true) {
                args += expression()
                if (atEnd()) throw CalcError(0, "函数调用没关上")
                if (peek().kind == Kind.COMMA) {
                    advance()
                    continue
                }
                if (peek().kind == Kind.RP) {
                    advance()
                    return args
                }
                throw CalcError(peek().line, "函数参数之间要逗号")
            }
        }

        private fun call(name: String, args: List<Value>, line: Int): Value {
            fun flat(): List<Double> = args.flatMap { arg ->
                when (arg) {
                    is Value.Num -> listOf(arg.v)
                    is Value.Items -> arg.list
                }
            }
            fun one(): Double = when (val first = args.firstOrNull()) {
                is Value.Num -> first.v
                is Value.Items -> first.list.firstOrNull()
                    ?: throw CalcError(line, "$name 需要一个数")
                null -> throw CalcError(line, "$name 少了一个参数")
            }
            return when (name.lowercase()) {
                "sum" -> Value.Num(flat().sum())
                "avg", "mean", "average" -> {
                    val items = flat()
                    if (items.isEmpty()) throw CalcError(line, "$name 没有可平均的数")
                    Value.Num(items.sum() / items.size)
                }

                "min" -> Value.Num(flat().minOrNull() ?: throw CalcError(line, "min 没有参数"))
                "max" -> Value.Num(flat().maxOrNull() ?: throw CalcError(line, "max 没有参数"))
                "count" -> Value.Num(flat().size.toDouble())
                "abs" -> Value.Num(abs(one()))
                "floor" -> Value.Num(floor(one()))
                "ceil" -> Value.Num(ceil(one()))
                "sqrt" -> {
                    val value = one()
                    if (value < 0) throw CalcError(line, "负数开平方没有实数解")
                    Value.Num(sqrt(value))
                }

                "round" -> {
                    val value = one()
                    val digits = (args.getOrNull(1) as? Value.Num)?.v?.toInt() ?: 0
                    Value.Num(roundHalfUp(value, digits.coerceIn(0, 10)))
                }

                // 占比：a 占 b 的百分之几。除数是 0 时不编一个数出来，直接说清楚
                "pct", "percent" -> {
                    val a = number(args.getOrNull(0) ?: throw CalcError(line, "pct 少了一个参数"))
                    val b = number(args.getOrNull(1) ?: throw CalcError(line, "pct 少了第二个参数"))
                    if (b == 0.0) throw CalcError(line, "分母是 0，算不出占比")
                    Value.Num(a / b * 100)
                }

                // 反方向：总数里占 rate% 的那部分是多少。人常说「17.5% 是多少钱」，用这个
                "of", "percent_of" -> {
                    val rate = number(args.getOrNull(0) ?: throw CalcError(line, "of 少了一个参数"))
                    val total = number(args.getOrNull(1) ?: throw CalcError(line, "of 少了第二个参数"))
                    Value.Num(total * rate / 100)
                }

                else -> throw CalcError(line, "没有叫「$name」的函数")
            }
        }

        private fun number(value: Value): Double = when (value) {
            is Value.Num -> value.v
            is Value.Items -> {
                if (value.list.size == 1) value.list.first()
                else throw CalcError(0, "这里需要一个数，给的是一个列表")
            }
        }

        private fun render(value: Value): String = when (value) {
            is Value.Num -> formatNumber(value.v)
            is Value.Items -> value.list.joinToString(", ", "[", "]") { formatNumber(it) }
        }

        private fun atEnd(): Boolean = peek().kind == Kind.EOF

        private fun peek(offset: Int = 0): Token =
            tokens[(index + offset).coerceAtMost(tokens.lastIndex)]

        private fun advance(): Token = tokens[index].also { if (index < tokens.lastIndex) index++ }

        private fun skipSeparators() {
            while (!atEnd() && peek().kind == Kind.SEP) advance()
        }
    }

    /**
     * 数字转成人能读的样子：6 位小数以内，去掉末尾的零。
     * 不按金额格式化（不补两位、不加千分位）——它也可能是比例、股数、天数。
     */
    /**
     * 四舍五入，而不是 kotlin.math.round 的「.5 取偶」。
     * 账目上 2.5 元该进到 3 元，不是 2 元——少一分钱用户也会发现。
     */
    internal fun roundHalfUp(value: Double, digits: Int): Double {
        val factor = 10.0.pow(digits)
        val scaled = value * factor
        val shifted = if (scaled >= 0) floor(scaled + 0.5) else ceil(scaled - 0.5)
        return shifted / factor
    }

    internal fun formatNumber(value: Double): String {
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
        if (abs(value) < 1e-12) return "0"
        val rounded = roundHalfUp(value, 6)
        if (abs(rounded) >= 1e15) return rounded.toString()
        val text = String.format("%.6f", rounded)
        return text.trimEnd('0').trimEnd('.')
    }
}
