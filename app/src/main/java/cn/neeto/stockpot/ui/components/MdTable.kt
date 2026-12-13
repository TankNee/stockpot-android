package cn.neeto.stockpot.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.PotColors

/**
 * 表格。
 *
 * AI 查完账最爱输出表格，之前原样糊出来就是一片竖线。
 *
 * 三件事：
 * - **列宽按内容量**：每列取表头和所有格子里最宽的那个，再压到 58~200dp 之间。
 *   交给 Row 自己均分的话，日期列会浪费半屏，金额列反而挤出省略号。
 * - **放不下就横滑**：宁可让用户往左划一下，也不把一行折成三行——
 *   折过的表格读起来比竖线更糟。宽了会在底下提示一句「左右滑」。
 * - **数字靠右**：一列里大半是金额/笔数时自动右对齐，小数点自然排成一条。
 */
@Composable
internal fun MdTableBlock(block: MdBlock.Table, large: Boolean) {
    val colors = LocalPotColors.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val cellSize = if (large) 14.sp else 12.sp
    val cellLine = if (large) 20.sp else 17.sp
    val columns = block.header.size.coerceAtLeast(1)

    val natural = remember(block, large) {
        val style = TextStyle(fontSize = cellSize)
        List(columns) { index ->
            var candidate = ""
            var heaviest = -1
            val rows = sequence {
                yield(block.header)
                yieldAll(block.rows)
            }
            rows.forEach { row ->
                // 量的是去掉标记后的字：`**38.50**` 不该按星号算宽度
                val plain = row.getOrNull(index).orEmpty()
                    .replace("**", "").replace("~~", "").replace("`", "")
                val weight = plain.weight()
                if (weight > heaviest) {
                    heaviest = weight
                    candidate = plain
                }
            }
            // 只量每列最长的那个：流式输出时每来一个字都要重排，
            // 把 13×7 个格子全量一遍能吃掉好几毫秒，而列宽只需要一个上限
            val widest = if (candidate.isEmpty()) 0 else measurer.measure(
                AnnotatedString(candidate),
                style,
            ).size.width
            with(density) { (widest.toDp() + 26.dp).coerceIn(60.dp, 200.dp) }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val requested = natural.fold(0.dp) { acc, width -> acc + width }
        // 表格比屏幕窄时把余量均分掉，别缩在左上角一小块
        val spare = if (requested < maxWidth) (maxWidth - requested) / columns else 0.dp
        val widths = natural.map { it + spare }
        val total = widths.fold(0.dp) { acc, width -> acc + width }
        val scrollable = requested > maxWidth
        val scroll = rememberScrollState()

        Column {
            Column(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, colors.line, RoundedCornerShape(10.dp))
                    .horizontalScroll(scroll),
            ) {
                TableRow(
                    cells = block.header,
                    widths = widths,
                    align = block.align,
                    header = true,
                    colors = colors,
                    cellSize = cellSize,
                    cellLine = cellLine,
                    large = large,
                )
                TableDivider(total, colors.line)
                block.rows.forEachIndexed { index, row ->
                    if (index > 0) TableDivider(total, colors.line.copy(alpha = 0.5f))
                    TableRow(
                        cells = row,
                        widths = widths,
                        align = block.align,
                        header = false,
                        zebra = index % 2 == 1,
                        colors = colors,
                        cellSize = cellSize,
                        cellLine = cellLine,
                        large = large,
                    )
                }
            }
            if (scrollable) {
                Text(
                    text = "表格较宽，可以左右滑 →",
                    fontSize = 10.5.sp,
                    color = colors.ink3.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 5.dp, start = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun TableRow(
    cells: List<String>,
    widths: List<Dp>,
    align: List<Char>,
    header: Boolean,
    colors: PotColors,
    cellSize: androidx.compose.ui.unit.TextUnit,
    cellLine: androidx.compose.ui.unit.TextUnit,
    large: Boolean,
    zebra: Boolean = false,
) {
    // 表头压一档底色，隔行再压一档更浅的：数字多的表靠这两层才不至于看串行
    val background = when {
        header -> colors.panel2
        zebra -> colors.panel2.copy(alpha = 0.42f)
        else -> Color.Transparent
    }
    Row(Modifier.background(background)) {
        cells.forEachIndexed { index, cell ->
            val side = align.getOrElse(index) { 'l' }
            Box(
                modifier = Modifier
                    .width(widths.getOrElse(index) { 90.dp })
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                contentAlignment = when (side) {
                    'r' -> Alignment.CenterEnd
                    'c' -> Alignment.Center
                    else -> Alignment.CenterStart
                },
            ) {
                Text(
                    text = inline(cell, colors),
                    fontSize = cellSize,
                    lineHeight = cellLine,
                    fontWeight = if (header) FontWeight.Medium else FontWeight.Normal,
                    color = when {
                        header -> colors.ink2
                        large -> colors.ink
                        else -> colors.ink2
                    },
                    textAlign = when (side) {
                        'r' -> TextAlign.End
                        'c' -> TextAlign.Center
                        else -> TextAlign.Start
                    },
                )
            }
        }
    }
}

/** 表格的横线必须自己给宽度：横滑容器里 fillMaxWidth 是没有边界的 */
@Composable
private fun TableDivider(width: Dp, color: Color) {
    Box(
        Modifier
            .width(width)
            .height(1.dp)
            .background(color),
    )
}

/** 粗略的「占多宽」：一个汉字顶两个西文字符。只用来挑最长的那个格子 */
private fun String.weight(): Int {
    var total = 0
    for (ch in this) total += if (ch.code > 0x2E80) 2 else 1
    return total
}
