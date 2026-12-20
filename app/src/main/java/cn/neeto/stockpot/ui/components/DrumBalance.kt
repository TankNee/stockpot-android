package cn.neeto.stockpot.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 「3D 滚筒资产余额跳动」——从 stringers.io 的 Expo 参考实现
 * 「3D Drum Balance Pop-In」移植到 Compose，没有引入任何新依赖。
 *
 * 参考实现（Expo，1072 行）核心是每个数字各占一个 10 面滚筒：
 * - 每个数字位置一张 80° 一面的十面滚筒（FACE_STEP），按最短路径滚到新数字；
 * - 每张面按 cos/sin 做 3D 投影：透明度 cos^1.6、缩放 0.86+0.14cos、
 *   纵向位移 sin*radius（radius = cellH * 0.6）、rotateX 透视（perspective = cellH * 2）；
 * - 逐位级联：第 i 位延迟 i * 45ms 再起滚；
 * - 上下各 0.24 * cellH 的底色渐变，把滚出格子的半张脸融掉。
 *
 * 弹簧参数原样保留（SwiftUI response / dampingFraction → 质量-弹簧-阻尼系统）：
 * stiffness = (2π / response)^2，dampingRatio = dampingFraction，mass = 1。
 * 参考实现里的 5 个弹簧全部抄在这里；本组件在账本数值变化时用 ROLL，
 * 其余（选择器 / 拖动图表）留给项目里对应的交互，不改数值。
 */
private fun swiftSpring(response: Float, dampingFraction: Float): SpringSpec<Float> {
    val omega = 2.0 * PI / response
    return spring(
        dampingRatio = dampingFraction,
        stiffness = (omega * omega).toFloat(),
        visibilityThreshold = 0.001f,
    )
}

/** 参考实现：switch(1.7s) / 切周期 */
@Suppress("unused")
private val SPRING_SELECT = swiftSpring(0.78f, 0.84f)

/** 参考实现：每个数字滚到新面 */
private val SPRING_ROLL = swiftSpring(0.66f, 0.58f)

/** 参考实现：拖动图表时数字跟手滚 */
@Suppress("unused")
private val SPRING_ROLL_SCRUB = swiftSpring(0.30f, 0.82f)

/** 参考实现：图表拖动点的跟手弹簧 */
@Suppress("unused")
private val SPRING_SCRUB = swiftSpring(0.22f, 0.86f)

/** 参考实现：松手回弹 */
@Suppress("unused")
private val SPRING_RELEASE = swiftSpring(0.60f, 0.80f)

/** 参考实现：自动轮播间隔 1700ms（3 个状态 × 1.7s） */
@Suppress("unused")
private const val STEP_MS = 1700L

/** 参考实现：级联延迟 order * 45ms */
private const val DIGIT_DELAY_MS = 45L

/** 参考实现：FACE_STEP = 80π/180，相邻数字面夹角 80° */
private const val FACE_STEP = 80.0 * PI / 180.0

/** 参考实现：|delta| >= 1.12 的面完全透明 */
private const val FACE_VISIBLE_LIMIT = 1.12f

/** 参考实现：顶部/底部渐变高度 = cellH * 0.24 */
private const val FADE_FRACTION = 0.24f

/** 参考实现：滚筒半径 radius = cellH * 0.6 */
private const val RADIUS_FACTOR = 0.6f

/** 参考实现：cellH = fontSize * 56 / 42 ≈ 1.333 */
private const val CELL_HEIGHT_FACTOR = 1.3333f

private data class DrumToken(
    val ch: Char,
    /** 第几个数字（只数数字字符），符号为 -1 */
    val digitIndex: Int,
    /** 小数点之后的数字（参考实现 tone = 0.62） */
    val decimal: Boolean,
)

private fun tokenize(formatted: String): List<DrumToken> {
    var digitIndex = 0
    var afterDot = false
    return formatted.map { ch ->
        if (ch.isDigit()) {
            DrumToken(ch, digitIndex++, afterDot)
        } else {
            if (ch == '.') afterDot = true
            DrumToken(ch, -1, false)
        }
    }
}

private class DrumState(
    var lastValue: Long,
    var lastDigits: List<Int>,
)

private fun mod10(n: Int): Int = ((n % 10) + 10) % 10

/**
 * 参考实现里的「最短路径」：从上一目标 [base]（未取模的累计整数）滚到 [target]。
 * 超过 5 步就掉头；正好 5 步时上涨往前滚、下跌往后滚。
 */
internal fun drumNextPosition(base: Int, target: Int, rising: Boolean): Int {
    var step = mod10(target - mod10(base))
    if (step > 5 || (step == 5 && !rising)) step -= 10
    return base + step
}

/**
 * 余额数字滚筒。传进来的 [value] 变化时，每一位按参考实现的规则沿最短方向滚到新数字。
 *
 * @param maskColor 上下渐隐遮罩用的底色，必须是所在卡片的背景色（通常是 colors.panel）
 */
@Composable
fun DrumBalance(
    value: Long,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 42.sp,
    color: Color = LocalPotColors.current.ink,
    symbolColor: Color = LocalPotColors.current.ink3,
    maskColor: Color = LocalPotColors.current.panel,
) {
    val formatted = remember(value) { Fmt.yuan(value) }
    val tokens = remember(formatted) { tokenize(formatted) }
    val digits = remember(formatted) { formatted.filter { it.isDigit() }.map { it - '0' } }

    // 每个数字位一条连续位置值（模 10 有效；参考实现也是「未取模的累计整数」）
    val positions: List<Animatable<Float, AnimationVector1D>> = remember {
        List(24) { index ->
            Animatable(digits.getOrElse(index) { 0 }.toFloat())
        }
    }
    val state = remember { DrumState(value, digits) }

    LaunchedEffect(formatted) {
        // 参考实现：rising = 新值 >= 旧值；step = 5 这种正对面情况，上涨往前滚、下跌往后滚
        val rising = value >= state.lastValue
        val previous = state.lastDigits
        val orderOf = IntArray(digits.size)
        tokens.forEachIndexed { charIndex, token ->
            if (token.digitIndex >= 0 && token.digitIndex < orderOf.size) orderOf[token.digitIndex] = charIndex
        }
        for (index in digits.indices) {
            val base = previous.getOrElse(index) { digits[index] }
            val next = drumNextPosition(base, digits[index], rising)
            val delayMs = orderOf[index] * DIGIT_DELAY_MS
            launch {
                if (delayMs > 0) delay(delayMs)
                // 参考实现：withDelay(order*45, withSpring(target, SPRING_ROLL))
                positions[index].animateTo(next.toFloat(), SPRING_ROLL)
            }
        }
        state.lastDigits = digits
        state.lastValue = value
    }

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    val digitStyle: TextStyle = remember(fontSize) {
        // 金额统一 Barlow（跟列表里的金额同一个字形），不再用衬线大数字
        MoneyStyle.copy(
            fontSize = fontSize,
            lineHeight = fontSize,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        )
    }
    val digitLayouts: List<TextLayoutResult> = remember(fontSize, measurer) {
        (0..9).map { digit -> measurer.measure(digit.toString(), style = digitStyle, softWrap = false) }
    }
    val symbolLayouts: Map<Char, TextLayoutResult> = remember(fontSize, measurer) {
        val small = digitStyle.copy(fontSize = fontSize * 0.62f)
        val mid = digitStyle.copy(fontSize = fontSize * 0.8f)
        buildMap {
            put('¥', measurer.measure("¥", style = small, softWrap = false))
            put('-', measurer.measure("-", style = small, softWrap = false))
            put('+', measurer.measure("+", style = small, softWrap = false))
            put(',', measurer.measure(",", style = mid, softWrap = false))
            put('.', measurer.measure(".", style = mid, softWrap = false))
        }
    }

    // 度量（像素）：按基准字号算完，外层再加一次整体缩放来适配窄屏
    val cellH = with(density) { fontSize.toPx() } * CELL_HEIGHT_FACTOR
    val radius = cellH * RADIUS_FACTOR
    val digitCellW = digitLayouts.maxOf { it.size.width }.toFloat() + with(density) { 0.5.dp.toPx() }
    val cells = tokens.map { token ->
        if (token.digitIndex >= 0) {
            CellMetric(token, 0f, digitCellW, true)
        } else {
            val layout = symbolLayouts[token.ch]
            CellMetric(token, 0f, (layout?.size?.width ?: 0).toFloat() + with(density) { 1.dp.toPx() }, false)
        }
    }.let { list ->
        var x = 0f
        list.map { cell -> cell.copy(left = x).also { x += cell.width } }
    }
    val totalW = cells.lastOrNull()?.let { it.left + it.width } ?: 0f

    BoxWithConstraints(modifier = modifier) {
        val maxW = constraints.maxWidth.toFloat()
        val fit = if (totalW > 0f && maxW > 0f && maxW != Float.POSITIVE_INFINITY && totalW > maxW) {
            maxW / totalW
        } else {
            1f
        }
        Canvas(
            modifier = Modifier.size(
                width = with(density) { (totalW * fit).toDp() },
                height = with(density) { (cellH * fit).toDp() },
            ),
        ) {
            if (totalW <= 0f) return@Canvas
            val safeW = if (maxW > 0f && maxW != Float.POSITIVE_INFINITY) maxW else totalW
            // 适配后宽度按实际绘制；|totalW*fit| 取 min 防止浮点误差多出一个像素
            val drawScale = if (totalW > safeW) safeW / totalW else fit.coerceAtMost(1f)
            withTransform({ scale(drawScale, drawScale, pivot = Offset.Zero) }) {
                val cy = cellH / 2f
                cells.forEach { cell ->
                    val cx = cell.left + cell.width / 2f
                    if (cell.isDigit) {
                        val pos = positions[cell.token.digitIndex].value
                        val tone = if (cell.token.decimal) 0.62f else 1f
                        // 参考实现：每格 overflow hidden，滚出格子的部分切掉
                        clipRect(left = cell.left, top = 0f, right = cell.left + cell.width, bottom = cellH) {
                            for (face in 0..9) {
                                // 参考实现：最短有符号距离（模 10 滚筒）
                                val delta = ((((face - pos) % 10f) + 15f) % 10f) - 5f
                                if (abs(delta) < FACE_VISIBLE_LIMIT) {
                                    val theta = (delta * FACE_STEP).toFloat()
                                    val c = cos(theta).coerceAtLeast(0f)
                                    if (c > 0f) {
                                        val alpha = c.pow(1.6f) * tone
                                        val ty = sin(theta) * radius
                                        val scale = 0.86f + 0.14f * c
                                        val layout = digitLayouts[face]
                                        val lw = layout.size.width.toFloat()
                                        val lh = layout.size.height.toFloat()
                                        // 参考实现：translateY(sin*radius) + scale + perspective + rotateX(-theta)
                                        // Compose 里 rotateX(-theta) 的视觉是纵向按 cos 压扁，所以 sy = scale * c
                                        val sx = scale
                                        val sy = scale * c
                                        val left = cx - lw * sx / 2f
                                        val top = cy + ty - lh * sy / 2f
                                        withTransform({
                                            translate(left = left, top = top)
                                            scale(scaleX = sx, scaleY = sy, pivot = Offset.Zero)
                                        }) {
                                            drawText(
                                                textLayoutResult = layout,
                                                color = color,
                                                topLeft = Offset.Zero,
                                                alpha = alpha.coerceIn(0f, 1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val layout = symbolLayouts[cell.token.ch] ?: return@forEach
                        val lw = layout.size.width.toFloat()
                        val lh = layout.size.height.toFloat()
                        drawText(
                            textLayoutResult = layout,
                            color = symbolColor,
                            topLeft = Offset(cx - lw / 2f, cy - lh / 2f),
                        )
                    }
                }

                // 参考实现：上下各 0.24 * cellH 的卡片底色渐隐，滚筒的「筒口」感
                val fadeH = cellH * FADE_FRACTION
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to maskColor,
                        1f to maskColor.copy(alpha = 0f),
                        startY = 0f,
                        endY = fadeH,
                    ),
                    topLeft = Offset.Zero,
                    size = Size(totalW, fadeH),
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to maskColor.copy(alpha = 0f),
                        1f to maskColor,
                        startY = cellH - fadeH,
                        endY = cellH,
                    ),
                    topLeft = Offset(0f, cellH - fadeH),
                    size = Size(totalW, fadeH),
                )
            }
        }
    }
}

private data class CellMetric(
    val token: DrumToken,
    val left: Float,
    val width: Float,
    val isDigit: Boolean,
)
