package cn.neeto.stockpot.ui.components

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import cn.neeto.stockpot.ui.theme.PotPalette
import cn.neeto.stockpot.ui.theme.previewColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Markdown 只做更新说明够用的那一小撮语法。
 * 这里守两件事：该分块的要分开，认不出来的字一个都不能丢。
 */
class MarkdownTest {

    @Test
    fun `headings bullets and paragraphs`() {
        val blocks = parseMarkdown(
            """
            ## 0.18.2

            挑一笔退款变成了整页。

            - 能搜
            - 能筛日期
            - 能看细节

            最后一段。
            """.trimIndent(),
        )
        assertEquals(4, blocks.size)
        assertEquals(MdBlock.Heading(2, "0.18.2"), blocks[0])
        assertEquals(MdBlock.Para("挑一笔退款变成了整页。"), blocks[1])
        assertEquals(MdBlock.Bullet(listOf("能搜", "能筛日期", "能看细节")), blocks[2])
        assertEquals(MdBlock.Para("最后一段。"), blocks[3])
    }

    @Test
    fun `ordered list keeps the number it was written with`() {
        val blocks = parseMarkdown("3. 第三\n4. 第四")
        val list = blocks.single() as MdBlock.Ordered
        assertEquals(3, list.start)
        assertEquals(listOf("第三", "第四"), list.items)
    }

    @Test
    fun `code fence keeps its lines and knows where it ends`() {
        val blocks = parseMarkdown("```\nval a = 1\nval b = 2\n```\n\n后面还有字")
        assertEquals(MdBlock.Code(listOf("val a = 1", "val b = 2")), blocks[0])
        assertEquals(MdBlock.Para("后面还有字"), blocks[1])
    }

    @Test
    fun `a broken block never swallows text`() {
        // 只有开头没有结尾的围栏：剩下的行当代码收着，也不丢
        val blocks = parseMarkdown("```\n孤零零一行")
        assertEquals(MdBlock.Code(listOf("孤零零一行")), blocks.single())
    }

    @Test
    fun `rule and quote`() {
        val blocks = parseMarkdown("---\n\n> 一句提醒")
        assertEquals(MdBlock.Rule, blocks[0])
        assertEquals(MdBlock.Quote("一句提醒"), blocks[1])
    }

    @Test
    fun `table is a table, not a wall of pipes`() {
        val blocks = parseMarkdown(
            """
            确认重复（同日同额）

            | 日期 | 金额 | 对方 |
            |------|-----:|:----:|
            | 10-22 | ¥22.00 | 瑞幸 |
            | 10-23 | ¥38.00 | 星巴克 |

            后面还有字
            """.trimIndent(),
        )
        assertEquals(3, blocks.size)
        val table = blocks[1] as MdBlock.Table
        assertEquals(listOf("日期", "金额", "对方"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("10-22", "¥22.00", "瑞幸"), table.rows[0])
        // 写了 :---: 的那列居中，写了 ---: 的靠右
        assertEquals(listOf('l', 'r', 'c'), table.align)
        // 表格结束之后的那段字没有被吞进表格
        assertEquals(MdBlock.Para("后面还有字"), blocks[2])
    }

    @Test
    fun `numeric column is right aligned even without a colon`() {
        val table = parseMarkdown(
            """| 项目 | 笔数 |
            |---|---|
            | 餐饮 | 13 |
            | 交通 | 4 |""",
        ).single() as MdBlock.Table
        assertEquals('l', table.align[0])
        assertEquals('r', table.align[1])
    }

    @Test
    fun `escaped pipe stays inside the cell`() {
        val table = parseMarkdown(
            "| 写法 | 意思 |\n|---|---|\n| a \\| b | 一条格子 |",
        ).single() as MdBlock.Table
        assertEquals(listOf("a | b", "一条格子"), table.rows.single())
    }

    @Test
    fun `row with missing cells is padded, extra cells are kept`() {
        val table = parseMarkdown(
            """| 日期 | 金额 |
            |---|---|
            | 10-22 |
            | 10-23 | ¥9.90 | 备注 |""",
        ).single() as MdBlock.Table
        assertEquals(listOf("10-22", ""), table.rows[0])
        assertEquals("10-23", table.rows[1][0])
        // 多出来的一格拼在最后一列里，不丢
        assertTrue(table.rows[1][1].contains("备注"))
    }

    @Test
    fun `nested bullets keep their depth`() {
        val list = parseMarkdown("- 一级\n  - 二级\n    - 三级").single() as MdBlock.Bullet
        assertEquals(listOf(0, 1, 2), list.depths)
        assertEquals(listOf("一级", "二级", "三级"), list.items)
    }

    @Test
    fun `inline keeps bold italic strike and link`() {
        val colors = previewColors(PotPalette.Pistachio, dark = false)
        val line = inline("**粗** *斜* ~~删~~ `码` [链](https://a.b)", colors)
        // 文字一个不少，标记一个不留
        assertEquals("粗 斜 删 码 链", line.text)

        val styles = line.spanStyles.map { it.item }
        assertTrue(styles.any { it.fontWeight == FontWeight.SemiBold })
        assertTrue(styles.any { it.fontStyle == FontStyle.Italic })
        assertTrue(styles.any { it.textDecoration == TextDecoration.LineThrough })
    }

    @Test
    fun `italic right before a chinese character still closes`() {
        val colors = previewColors(PotPalette.Pistachio, dark = false)
        // 中文句子里没有空格，收尾的星号后面直接就是汉字
        val line = inline("*斜体*表示补充说明", colors)
        assertEquals("斜体表示补充说明", line.text)
        assertTrue(line.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun `underscores inside a word are not italic`() {
        val colors = previewColors(PotPalette.Pistachio, dark = false)
        // 账本字段名、文件名里常有下划线，不能被吃成斜体
        val line = inline("字段 account_name 和 1_000 元", colors)
        assertEquals("字段 account_name 和 1_000 元", line.text)
        assertTrue(line.spanStyles.isEmpty())
    }

    @Test
    fun `plain text with no markdown is one paragraph`() {
        val blocks = parseMarkdown("就一句话，没有别的。")
        assertTrue(blocks.single() is MdBlock.Para)
    }
}
