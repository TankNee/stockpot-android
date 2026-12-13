package cn.neeto.stockpot.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.PotColors

/**
 * Markdown 渲染。
 *
 * 一开始只够更新说明用（标题、列表、粗体、代码），后来 AI 的回答也要它：
 * 模型会输出表格、删除线、嵌套列表这些东西，原样糊出来就是一堆竖线。
 * 现在认这一套：
 *
 * - 块级：标题（1~6 级）、有序/无序/嵌套列表、任务列表、引用、围栏代码、分隔线、**表格**、段落
 * - 行内：**粗体**、*斜体*、~~删除线~~、`代码`、[链接](url)、![图片](url)（只显示说明文字）
 *
 * 依然不引第三方 Markdown 库：这里要的是一种能随界面调的手感（表格要横滑、
 * 字号要跟 large 开关走），引进来反而处处跟主题打架。
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    /** 正文放大一档：AI 的回答是这一页的主体，用版本说明那套 13sp 太小了 */
    large: Boolean = false,
) {
    val colors = LocalPotColors.current
    val blocks = remember(text) { parseMarkdown(text) }
    // 大小两套字号，其余排版逻辑完全一样，不为了 AI 再复制一份解析
    val bodySize = if (large) 15.5.sp else 13.sp
    val bodyLine = if (large) 25.sp else 19.sp
    // AI 的回答是正文，用最深那档墨；版本说明那种辅助文本才用 ink2，免得抢眼
    val bodyInk = if (large) colors.ink else colors.ink2
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) {
                Spacer(
                    Modifier.height(
                        when (block) {
                            is MdBlock.Heading -> 14.dp
                            is MdBlock.Rule -> 10.dp
                            // 表格自己带边框，上下多留一点才不贴着上一段
                            is MdBlock.Table -> 10.dp
                            else -> 8.dp
                        },
                    ),
                )
            }
            when (block) {
                is MdBlock.Heading -> Text(
                    text = inline(block.text, colors),
                    fontSize = (when (block.level) {
                        1 -> 17f
                        2 -> 15f
                        3 -> 14f
                        else -> 13f
                    } * if (large) 1.12f else 1f).sp,
                    lineHeight = if (large) 26.sp else 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )

                is MdBlock.Bullet -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEachIndexed { order, item ->
                        val check = taskMark(item)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = (block.depths.getOrElse(order) { 0 } * 16).dp),
                        ) {
                            if (check != null) {
                                // 任务列表：方框顶到第一行字的中线
                                Text(
                                    text = check,
                                    fontSize = if (large) 13.sp else 11.5.sp,
                                    color = if (check == "☑") colors.brandInk else colors.ink3,
                                    lineHeight = bodyLine,
                                )
                                Spacer(Modifier.width(7.dp))
                            } else {
                                Box(
                                    Modifier
                                        .padding(top = if (large) 10.dp else 8.dp)
                                        .size(if (block.depths.getOrElse(order) { 0 } == 0) 4.dp else 3.5.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (block.depths.getOrElse(order) { 0 } == 0) colors.ink3
                                            else colors.ink3.copy(alpha = 0.62f),
                                        ),
                                )
                                Spacer(Modifier.width(9.dp))
                            }
                            Text(
                                text = inline(check?.let { item.drop(4) } ?: item, colors),
                                fontSize = bodySize,
                                color = bodyInk,
                                lineHeight = bodyLine,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MdBlock.Ordered -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    block.items.forEachIndexed { order, item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = (block.depths.getOrElse(order) { 0 } * 16).dp),
                        ) {
                            Text(
                                text = "${block.start + order}.",
                                fontSize = if (large) 14.sp else 12.sp,
                                color = colors.ink3,
                                modifier = Modifier.width(18.dp),
                            )
                            Text(
                                text = inline(item, colors),
                                fontSize = bodySize,
                                color = bodyInk,
                                lineHeight = bodyLine,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MdBlock.Quote -> Row(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.brand.copy(alpha = 0.4f)),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = inline(block.text, colors),
                        fontSize = if (large) 14.5.sp else 13.sp,
                        color = if (large) colors.ink2 else colors.ink3,
                        lineHeight = if (large) 23.sp else 19.sp,
                        modifier = Modifier.weight(1f),
                    )
                }

                is MdBlock.Code -> Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.panel2)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = block.lines.joinToString("\n"),
                        fontSize = if (large) 13.sp else 12.sp,
                        lineHeight = if (large) 19.sp else 18.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.ink2,
                    )
                }

                is MdBlock.Table -> MdTableBlock(block, large)

                is MdBlock.Para -> Text(
                    text = inline(block.text, colors),
                    fontSize = bodySize,
                    color = bodyInk,
                    lineHeight = bodyLine,
                )

                MdBlock.Rule -> Hairline()
            }
        }
    }
}

/* ------------------------------ 解析 ------------------------------ */

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock

    /** depths：每条的缩进层级，用来把嵌套列表排进去 */
    data class Bullet(val items: List<String>, val depths: List<Int> = List(items.size) { 0 }) : MdBlock

    data class Ordered(
        val items: List<String>,
        val start: Int,
        val depths: List<Int> = List(items.size) { 0 },
    ) : MdBlock

    data class Para(val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val lines: List<String>) : MdBlock
    data object Rule : MdBlock

    /**
     * 表格。align 每列一个字符：l 左、c 中、r 右。
     * 表格太长时渲染层会横滑，不在这里折行——折成两三行读起来更糟。
     */
    data class Table(
        val header: List<String>,
        val rows: List<List<String>>,
        val align: List<Char> = emptyList(),
    ) : MdBlock
}

private val orderedLine = Regex("^(\\d{1,2})[.)]\\s+(.*)$")

/** 表格的分隔行：`|---|:---:|---:|` 这种 */
private val separatorCell = Regex("^:?-+:?$")

/** 一眼能当数字看的格子：带币种符号、千分位、百分号、单位都算 */
private val numericCell = Regex("^[¥￥$€£+-]?\\d[\\d,.]*(%|元|万|亿|个|笔|次|天|月)?$")

/**
 * 切成块。空行分段，连续的列表条目并成一组。
 * 认不出来的行就当普通段落，不会丢字——说明写坏了也得让人看得见。
 */
internal fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i].trimEnd()
        val text = raw.trim()
        val align = if (text.contains('|')) tableSeparator(lines.getOrNull(i + 1).orEmpty()) else null
        when {
            text.isEmpty() -> i++

            // 表格必须在「分隔线」前面判：`|---|` 也算一行横线，但它是表格的第二行
            align != null -> {
                val header = splitRow(text)
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size) {
                    val row = lines[i].trim()
                    // 空行、或者已经出了表格（不含竖线）就结束
                    if (row.isEmpty() || !row.contains('|')) break
                    rows += splitRow(row)
                    i++
                }
                // 每行都补齐到表头的列数：少写的格子留空，多写的留着不丢
                val width = header.size
                val fixed = rows.map { row ->
                    if (row.size == width) row
                    else if (row.size < width) row + List(width - row.size) { "" }
                    else row.take(width - 1) + row.drop(width - 1).joinToString(" ")
                }
                blocks += MdBlock.Table(
                    header = header,
                    rows = fixed,
                    align = resolveAlign(align, width, fixed),
                )
            }

            text.startsWith("```") -> {
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    body += lines[i].trimEnd()
                    i++
                }
                if (i < lines.size) i++
                blocks += MdBlock.Code(body)
            }

            text == "---" || text == "***" || text == "___" -> {
                blocks += MdBlock.Rule
                i++
            }

            text.startsWith("#") -> {
                val level = text.takeWhile { it == '#' }.length.coerceIn(1, 4)
                val title = text.drop(level).trim()
                blocks += MdBlock.Heading(level, title)
                i++
            }

            isBulletLine(text) -> {
                val items = mutableListOf<String>()
                val depths = mutableListOf<Int>()
                while (i < lines.size) {
                    val line = lines[i].replace("\t", "  ")
                    val body = line.trimStart()
                    if (!isBulletLine(body)) break
                    depths += ((line.length - body.length) / 2).coerceIn(0, 4)
                    items += taskBody(body.drop(2).trim())
                    i++
                }
                blocks += MdBlock.Bullet(items, depths)
            }

            orderedLine.matches(text) -> {
                val items = mutableListOf<String>()
                val depths = mutableListOf<Int>()
                var start = 1
                while (i < lines.size) {
                    val line = lines[i].replace("\t", "  ")
                    val body = line.trimStart()
                    val match = orderedLine.find(body) ?: break
                    if (items.isEmpty()) start = match.groupValues[1].toIntOrNull() ?: 1
                    depths += ((line.length - body.length) / 2).coerceIn(0, 4)
                    items += match.groupValues[2].trim()
                    i++
                }
                blocks += MdBlock.Ordered(items, start, depths)
            }

            text.startsWith("> ") -> {
                val quote = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quote += lines[i].trim().removePrefix(">").trim()
                    i++
                }
                blocks += MdBlock.Quote(quote.joinToString(" "))
            }

            else -> {
                val para = mutableListOf<String>()
                while (i < lines.size) {
                    val line = lines[i].trim()
                    if (line.isEmpty() || line.startsWith("#") || isBulletLine(line) ||
                        line.startsWith("> ") || line.startsWith("```") ||
                        orderedLine.matches(line) ||
                        // 下一行是表格分隔行时，这一行是表头，得断开给表格
                        (line.contains('|') && tableSeparator(lines.getOrNull(i + 1).orEmpty()) != null)
                    ) {
                        break
                    }
                    para += line
                    i++
                }
                // 兜底：什么都没吃掉的话至少前进一行，别在这儿转圈
                if (para.isEmpty()) {
                    blocks += MdBlock.Para(lines[i].trim())
                    i++
                } else {
                    blocks += MdBlock.Para(para.joinToString(" "))
                }
            }
        }
    }
    return blocks
}

private fun isBulletLine(text: String): Boolean =
    text.startsWith("- ") || text.startsWith("* ") || text.startsWith("+ ")

/** `[ ] 买牛奶` / `[x] 交房租` 换成方框；不是任务就原样返回 */
private fun taskBody(text: String): String = when {
    text.startsWith("[ ] ") || text == "[ ]" -> "[ ] " + text.removePrefix("[ ]").trimStart()
    text.startsWith("[x] ", ignoreCase = true) || text.equals("[x]", ignoreCase = true) ->
        "[x] " + text.drop(3).trimStart()
    else -> text
}

/** 任务列表那个小方框：勾了就换成实心对勾 */
private fun taskMark(item: String): String? = when {
    item.startsWith("[ ]") || item.startsWith("[x]", ignoreCase = true) ->
        if (item.startsWith("[ ]")) "☐" else "☑"
    else -> null
}

/**
 * 按 `|` 切单元格。`\|` 是转义，不当分隔符；
 * 首尾那对竖线可有可无——两种写法生成的表格到处都是。
 */
internal fun splitRow(line: String): List<String> {
    var body = line.trim()
    if (body.startsWith("|")) body = body.substring(1)
    if (body.endsWith("|") && !body.endsWith("\\|")) body = body.dropLast(1)

    val cells = mutableListOf<String>()
    val builder = StringBuilder()
    var i = 0
    while (i < body.length) {
        val ch = body[i]
        when {
            ch == '\\' && i + 1 < body.length && body[i + 1] == '|' -> {
                builder.append('|')
                i += 2
            }

            ch == '|' -> {
                cells += builder.toString().trim()
                builder.clear()
                i++
            }

            else -> {
                builder.append(ch)
                i++
            }
        }
    }
    cells += builder.toString().trim()
    return cells
}

/** 分隔行 → 每列对齐；不是分隔行返回 null（这一行不是表格的第二步） */
internal fun tableSeparator(line: String): List<Char>? {
    val text = line.trim()
    if (!text.contains('|')) return null
    val cells = splitRow(text)
    if (cells.size < 1) return null
    // 只有一列也算（`| --- |`），但要求每格都是短横
    if (!cells.all { separatorCell.matches(it.replace(" ", "").ifEmpty { return null }) }) return null
    return cells.map { cell ->
        val clean = cell.trim()
        when {
            clean.startsWith(":") && clean.endsWith(":") -> 'c'
            clean.endsWith(":") -> 'r'
            else -> 'l'
        }
    }
}

/**
 * 分列对齐。写 `:` 的按写的来；没写的看内容——
 * 一列里大半是金额/笔数，就该靠右，这样小数点才排得齐。
 */
private fun resolveAlign(spec: List<Char>, width: Int, rows: List<List<String>>): List<Char> =
    List(width) { index ->
        val declared = spec.getOrNull(index)
        if (declared != null && declared != 'l') {
            declared
        } else {
            val cells = rows.mapNotNull { it.getOrNull(index) }
                .map { it.replace("**", "").replace("*", "").replace("`", "").trim() }
                .filter { it.isNotEmpty() }
            val numeric = cells.count { numericCell.matches(it.replace(" ", "")) }
            if (cells.isNotEmpty() && numeric * 10 >= cells.size * 6) 'r' else (declared ?: 'l')
        }
    }

/**
 * 行内：粗体、斜体、删除线、行内代码、链接、图片。
 * 认不出来就原样输出，宁可多几个星号也别丢字。
 */
internal fun inline(text: String, colors: PotColors): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        when {
            // 粗体：**x** 或 __x__
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val marker = text.substring(i, i + 2)
                val end = text.indexOf(marker, i + 2)
                if (end <= i + 2) {
                    append(ch)
                    i++
                } else {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.ink))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                }
            }

            // 删除线
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end <= i + 2) {
                    append(ch)
                    i++
                } else {
                    pushStyle(
                        SpanStyle(
                            textDecoration = TextDecoration.LineThrough,
                            color = colors.ink3,
                        ),
                    )
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                }
            }

            ch == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end < 0) {
                    append(ch)
                    i++
                } else {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            background = colors.panel2,
                            color = colors.ink,
                        ),
                    )
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                }
            }

            // 图片：本地拿不到远程图，就把说明文字当链接显示，总比一个感叹号强
            ch == '!' && text.startsWith("[", i + 1) -> {
                val close = text.indexOf(']', i + 2)
                val open = if (close > 0) text.indexOf('(', close + 1) else -1
                val end = if (open > 0) text.indexOf(')', open + 1) else -1
                if (close > 0 && open == close + 1 && end > open) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.ink3))
                    append(text.substring(i + 2, close).ifBlank { "图片" })
                    pop()
                    i = end + 1
                } else {
                    append(ch)
                    i++
                }
            }

            ch == '[' -> {
                val close = text.indexOf(']', i + 1)
                val open = if (close > 0) text.indexOf('(', close + 1) else -1
                val end = if (open > 0) text.indexOf(')', open + 1) else -1
                if (close > 0 && open == close + 1 && end > open) {
                    pushStyle(
                        SpanStyle(color = colors.brandInk, textDecoration = TextDecoration.Underline),
                    )
                    append(text.substring(i + 1, close))
                    pop()
                    i = end + 1
                } else {
                    append(ch)
                    i++
                }
            }

            // 斜体：*x* 或 _x_。下划线夹在单词中间（snake_case）不算，不然账本字段会被拆成斜体
            ch == '*' || ch == '_' -> {
                // 星号只看「不贴空格」；下划线还要求前后不接字母数字。
                // 中文里 `*重点*表示…` 收尾后面直接就是汉字，按英文那套判断会全部失效
                val end = if (ch == '*') findItalicEnd(text, i, strict = false)
                else findItalicEnd(text, i, strict = true)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(ch)
                    i++
                }
            }

            else -> {
                append(ch)
                i++
            }
        }
    }
}

/**
 * 找斜体的收尾标记：同一字符、前面不贴空格。
 *
 * strict 的时候还要求「开头前一字符、收尾后一字符都不是字母数字」——
 * 这条是给 `_` 用的（`account_name` 不能被拆成斜体），`*` 不加，
 * 否则 `*重点*表示…` 这种中文写法永远配不上对。
 */
private fun findItalicEnd(text: String, start: Int, strict: Boolean): Int {
    val marker = text[start]
    if (start + 1 >= text.length || text[start + 1].isWhitespace()) return -1
    if (strict && start > 0 && text[start - 1].isLetterOrDigit()) return -1
    var index = start + 1
    while (index < text.length) {
        if (text[index] == marker) {
            val after = index + 1
            val tailOk = !strict || after >= text.length || !text[after].isLetterOrDigit()
            if (tailOk && !text[index - 1].isWhitespace()) return index
        }
        index++
    }
    return -1
}
