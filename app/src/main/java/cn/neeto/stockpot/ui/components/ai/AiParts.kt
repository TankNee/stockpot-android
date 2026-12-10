package cn.neeto.stockpot.ui.components.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.Block
import cn.neeto.stockpot.core.ai.ToolState
import cn.neeto.stockpot.ui.theme.LocalPotColors
import kotlinx.coroutines.delay

/* ------------------------------ 思考 ------------------------------ */

/**
 * 思考面板。
 *
 * 模型在动脑子的时候，把过程摊开给人看——这是「agent」和「转圈等结果」最大的区别：
 * 前者让人知道它在想什么，后者只让人知道它还没死。
 *
 * 跑完之后自动折起来，只留一句「已思考 12 秒」。用户自己点过的话，以用户的为准，
 * 因为一次开合就是一次表态，不该在下一次刷新时被强行掰回去。
 */
@Composable
fun AiReasoningPanel(
    text: String,
    millis: Long,
    running: Boolean,
    foldWhenDone: Boolean,
) {
    val colors = LocalPotColors.current
    // null 表示「听默认的」，true/false 是用户点过之后的态度
    var choice by remember(running) { mutableStateOf<Boolean?>(null) }
    val expanded = choice ?: if (running) true else !foldWhenDone

    // 跑着的时候自己数秒：millis 要等这一轮结束才有值，中间那几秒不能空着
    val live by produceState(initialValue = 0L, key1 = running) {
        if (!running) {
            value = millis
            return@produceState
        }
        val started = System.currentTimeMillis()
        while (true) {
            value = System.currentTimeMillis() - started
            delay(200)
        }
    }
    // 跑着的时候用自己数的，跑完用这一轮真正花的时间
    val shownMs = if (running) live else millis

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { choice = !expanded }
                .padding(vertical = 6.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (running) {
                AiPulse(color = colors.brand)
            } else {
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(colors.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.brandInk,
                        modifier = Modifier.size(9.dp),
                    )
                }
            }
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (running) "思考中" else "已思考 " + formatSeconds(shownMs),
                style = MaterialTheme.typography.labelMedium,
                color = if (running) colors.brandInk else colors.ink3,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起思考" else "展开思考",
                tint = colors.ink3,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(if (expanded) 180f else 0f),
            )
        }

        AnimatedVisibility(
            visible = expanded && text.isNotBlank(),
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 320f),
                expandFrom = Alignment.Top,
            ) + fadeIn(tween(160)),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 400f),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(tween(120)),
        ) {
            Row(Modifier.fillMaxWidth()) {
                // 左边一条细线：思考是「旁白」，缩进去一格，和正文分得开
                Box(
                    Modifier
                        .width(2.dp)
                        .heightIn(min = 18.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(colors.line),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = text.trim(),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = colors.ink3,
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .animateContentSize(),
                )
            }
        }
    }
}

/** 收进来的永远是毫秒。一秒以内不报精确值——「不到 1 秒」比「743ms」像人话 */
private fun formatSeconds(ms: Long): String = when {
    ms <= 0 -> "不到 1 秒"
    ms < 1000 -> "不到 1 秒"
    ms < 10_000 -> "%.1f 秒".format(ms / 1000.0)
    else -> "${ms / 1000} 秒"
}

/** 一个会呼吸的圆点：正在干活时用它占「状态」那个位置 */
@Composable
fun AiPulse(color: Color, size: androidx.compose.ui.unit.Dp = 8.dp) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseScale",
    )
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha * 0.55f)),
    )
    Box(
        Modifier
            .size(size * scale)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}

/* ------------------------------ 工具卡 ------------------------------ */

/**
 * 一次工具调用。
 *
 * 三样东西必须有：**在干什么**（标题）、**干完了没**（左边那颗状态）、**用了多久**。
 * 展开才能看到入参和原始结果——平时挡着，需要较真的时候再翻。
 */
@Composable
fun AiToolCard(block: Block.Tool) {
    val colors = LocalPotColors.current
    var open by remember(block.id) { mutableStateOf(false) }
    val running = block.state == ToolState.RUNNING

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel2)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .clickable { open = !open }
            .animateContentSize(spring(dampingRatio = 0.86f, stiffness = 380f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolStateMark(state = block.state)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = block.title.ifBlank { block.name },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (running) colors.ink else colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (block.summary.isNotBlank() && !running) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = block.summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (block.state == ToolState.FAILED) colors.danger else colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (block.millis > 0 && !running) {
                Text(
                    text = "%.1fs".format(block.millis / 1000.0),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = if (open) "收起" else "展开",
                tint = colors.ink3,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(if (open) 180f else 0f),
            )
        }

        AnimatedVisibility(
            visible = open,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 360f)) + fadeIn(tween(120)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(90)),
        ) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                if (block.args.isNotBlank() && block.args != "{}") {
                    LabeledBlock(label = "入参", text = block.args)
                }
                if (block.result.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    LabeledBlock(
                        label = if (block.state == ToolState.FAILED) "错误" else "结果",
                        text = block.result,
                        tint = if (block.state == ToolState.FAILED) colors.danger else colors.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledBlock(label: String, text: String, tint: Color? = null) {
    val colors = LocalPotColors.current
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = colors.ink3,
    )
    Spacer(Modifier.height(3.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel)
            .padding(horizontal = 9.dp, vertical = 7.dp),
    ) {
        Text(
            text = text.take(1500),
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace,
            color = tint ?: colors.ink2,
            modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
        )
    }
}

/** 状态：转圈 / 打勾 / 叉 / 停止。切换时用 scale 弹一下，不然「跑完」这一下没人注意到 */
@Composable
private fun ToolStateMark(state: ToolState) {
    val colors = LocalPotColors.current
    Box(
        modifier = Modifier.size(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            ToolState.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.6.dp,
                color = colors.brand,
            )

            ToolState.DONE -> Box(
                Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.success.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(10.dp),
                )
            }

            ToolState.FAILED -> Box(
                Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.danger.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(10.dp),
                )
            }

            ToolState.CANCELLED -> Box(
                Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.ink3.copy(alpha = 0.5f)),
            )
        }
    }
}

/* ------------------------------ 打字点 ------------------------------ */

/** 三个点依次亮。第一次等模型回话时显示，让人知道请求已经发出去了 */
@Composable
fun AiTypingDots(color: Color) {
    val transition = rememberInfiniteTransition(label = "dots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    // 错开开始时间，三个点才会一个接一个亮，而不是一起闪
                    animation = tween(560, delayMillis = index * 150, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$index",
            )
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = alpha)),
            )
        }
    }
}

/** 流式输出时末尾那根闪的竖线：告诉人「还在写」，而不是「写完了但你看到一半」 */
@Composable
fun AiCaret(color: Color) {
    val transition = rememberInfiniteTransition(label = "caret")
    val alpha by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "caretAlpha",
    )
    Box(
        Modifier
            .padding(top = 2.dp)
            .width(2.dp)
            .heightIn(min = 13.dp, max = 13.dp)
            .background(color.copy(alpha = alpha), RoundedCornerShape(1.dp)),
    )
}

/** 消息之间那块留白用的常量：一条回答里块与块的间距 */
internal val AiBlockGap = 8.dp

/** 给标题用的小字重：不想每次都写一遍 */
internal val AiTitleWeight = FontWeight.Medium
