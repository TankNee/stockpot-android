package cn.neeto.stockpot.ui.components.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.Block
import cn.neeto.stockpot.core.ai.ToolState
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import kotlinx.coroutines.delay

/* ------------------------------ 过程条 ------------------------------ */

/**
 * 一次回答的「过程条」：思考了多久、查了几步，点一下看明细。
 *
 * 跑的时候是摊开的，答案一出来就收起来——要看的是答案，
 * 过程是「我凭什么这么说」的凭据，需要较真时再翻。
 */
@Composable
fun AiProcessBar(
    running: Boolean,
    seconds: String,
    steps: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = LocalPotColors.current
    val label = when {
        running && steps > 0 -> "正在查 · 已 $steps 步"
        running -> "正在思考"
        steps > 0 -> "已思考 $seconds · 查了 $steps 步"
        else -> "已思考 $seconds"
    }
    // 不用 ripple：点了之后一层灰白的水波会漫过整行，看着像蒙了块雾。
    // 按下时把字色压深一点就够了，反馈还在，但没有那层"阴影"
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics(Haptic.Tap)
                onToggle()
            }
            .padding(vertical = 6.dp),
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
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                running -> colors.brandInk
                pressed -> colors.ink2
                else -> colors.ink3
            },
        )
        Spacer(Modifier.width(4.dp))
        val arrow by animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = tween(180),
            label = "processArrow",
        )
        Icon(
            Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "收起过程" else "展开过程",
            tint = colors.ink3,
            modifier = Modifier
                .size(16.dp)
                .rotate(arrow),
        )
    }
}

/** 思考正文：左边一条细线，比正文小一号——它是旁白，不是结论 */
@Composable
fun AiReasoningText(text: String) {
    val colors = LocalPotColors.current
    Row(Modifier.fillMaxWidth()) {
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
            fontSize = 12.5.sp,
            lineHeight = 19.sp,
            color = colors.ink3,
            modifier = Modifier
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
        )
    }
}

/** 收进来的永远是毫秒。一秒以内不报精确值——「不到 1 秒」比「743ms」像人话 */
private fun formatSeconds(ms: Long): String = when {
    ms <= 0 -> "不到 1 秒"
    ms < 1000 -> "不到 1 秒"
    ms < 10_000 -> "%.1f 秒".format(ms / 1000.0)
    else -> "${ms / 1000} 秒"
}

/** 把毫秒翻成那句人话，界面直接用 */
fun formatElapsed(ms: Long): String = formatSeconds(ms)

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
 *
 * 展开不用 AnimatedVisibility：高度交给 animateContentSize，一层就够。
 * 之前两层动画套在一起，点一下会先抖一张半透明的底再长出来，看着像点坏了。
 */
@Composable
fun AiToolCard(block: Block.Tool) {
    val colors = LocalPotColors.current
    var open by rememberSaveable(block.id) { mutableStateOf(false) }
    val running = block.state == ToolState.RUNNING

    // 点一下不铺水波：那张半透明的圆形波纹铺在卡上会被当成"阴影"，
    // 而这张卡本身没有投影。按下时只把底色压深半档，轻但够用
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberHaptics()
    val cardColor by animateColorAsState(
        targetValue = if (pressed) colors.panel else colors.panel2,
        animationSpec = tween(120),
        label = "toolCardTint",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardColor)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                haptics(Haptic.Tap)
                open = !open
            }
            .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 420f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolIconBadge(name = block.name, running = running, failed = block.state == ToolState.FAILED)
            Spacer(Modifier.width(10.dp))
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
            ToolStateMark(state = block.state)
            if (block.millis > 0 && !running) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "%.1fs".format(block.millis / 1000.0),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
            Spacer(Modifier.width(2.dp))
            val arrow by animateFloatAsState(
                targetValue = if (open) 180f else 0f,
                animationSpec = tween(180),
                label = "toolArrow",
            )
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = if (open) "收起" else "展开",
                tint = colors.ink3,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(arrow),
            )
        }

        if (open) {
            // 明细区用浅一档的底铺满整张卡：不是浮在上面的一层，是这张卡的下半截
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.panel.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (block.args.isNotBlank() && block.args != "{}") {
                    LabeledBlock(label = "入参", text = block.args)
                }
                if (block.result.isNotBlank()) {
                    if (block.args.isNotBlank() && block.args != "{}") Spacer(Modifier.height(8.dp))
                    LabeledBlock(
                        label = if (block.state == ToolState.FAILED) "错误" else "结果",
                        text = block.result,
                        tint = if (block.state == ToolState.FAILED) colors.danger else colors.ink2,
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
    Spacer(Modifier.height(4.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel2)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = text.take(1500),
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            color = tint ?: colors.ink2,
            modifier = Modifier
                .heightIn(max = 200.dp)
                .verticalScroll(rememberScrollState()),
        )
    }
}

/**
 * 工具图标：一眼看出这次调的是什么。
 *
 * 查账、看持仓、上网、读手册、调 MCP、记事，形状都不一样——一串同名的小卡片
 * 读起来像日志，有图标才是「它刚才干了件什么事」。
 */
@Composable
private fun ToolIconBadge(name: String, running: Boolean, failed: Boolean) {
    val colors = LocalPotColors.current
    val write = name.startsWith("add_") || name.startsWith("update_") || name.startsWith("delete_")
    val tint = when {
        failed -> colors.danger
        write -> colors.brandInk
        else -> colors.ink2
    }
    val background = when {
        failed -> colors.danger.copy(alpha = 0.10f)
        write -> colors.brand.copy(alpha = 0.12f)
        else -> colors.panel2
    }
    Box(
        Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            toolIcon(name),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
    }
}

internal fun toolIcon(name: String): ImageVector = when {
    name.startsWith("mcp_") -> Icons.Outlined.Extension
    name == "web_search" || name == "read_url" -> Icons.Outlined.Language
    name == "load_skill" -> Icons.Outlined.MenuBook
    name == "ask_user_question" -> Icons.Outlined.HelpOutline
    name == "stage_import" -> Icons.Outlined.ReceiptLong
    name == "remember" || name == "forget" -> Icons.Outlined.Psychology
    name.startsWith("add_") || name.startsWith("update_") || name.startsWith("delete_") -> Icons.Outlined.Edit
    name.contains("wallet") || name.contains("account") -> Icons.Outlined.AccountBalanceWallet
    name.contains("project") -> Icons.Outlined.FolderOpen
    name.contains("categor") -> Icons.Outlined.Category
    name.contains("stock") -> Icons.Outlined.ShowChart
    else -> Icons.Outlined.ReceiptLong
}

/** 状态：转圈 / 打勾 / 叉 / 停止。切换时用 scale 弹一下，不然「跑完」这一下没人注意到 */
@Composable
private fun ToolStateMark(state: ToolState) {
    val colors = LocalPotColors.current
    Box(
        modifier = Modifier.size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            ToolState.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(11.dp),
                strokeWidth = 1.6.dp,
                color = colors.brand,
            )

            ToolState.DONE -> Box(
                Modifier
                    .size(14.dp)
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
