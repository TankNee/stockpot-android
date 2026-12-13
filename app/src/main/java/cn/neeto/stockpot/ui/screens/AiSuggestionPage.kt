package cn.neeto.stockpot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors

/**
 * 空态里的一张建议。
 *
 * 点开不是直接把提示词发出去：先让人看清「它会怎么做」「会用到什么」「发出去是哪句话」，
 * 再决定要不要问。这跟桌面 agent 的「先看计划再执行」是同一个道理。
 */
data class AiSuggestion(
    val label: String,
    val title: String,
    val prompt: String,
    val icon: ImageVector,
    val points: List<String>,
    val tools: List<String>,
)

/**
 * 建议的二级页。
 *
 * 整页盖住外壳（顶栏、tab 胶囊一起盖），从右边推进来——和「挑一笔」那一层同样的过场。
 * 不再用「在内容区里叠一块」的做法：那样顶栏还露在上面，看着像弹层，不像进去了。
 */
@Composable
fun AiSuggestionPage(
    item: AiSuggestion,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    var shown by remember(item.label) { mutableStateOf(false) }
    LaunchedEffect(item.label) { shown = true }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            // 吃掉点击：整页盖住的地方不该把手指传给底下那层
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {},
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AiCircleButton(
                icon = Icons.Outlined.ArrowBack,
                hint = "返回",
                onClick = {
                    haptics(Haptic.Tap)
                    onBack()
                },
            )
            Spacer(Modifier.width(10.dp))
            Text(item.label, style = MaterialTheme.typography.labelMedium, color = colors.ink3)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(18.dp))
            AiPopIn(shown = shown, delay = 0) {
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.brandTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = colors.brandInk,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            AiPopIn(shown = shown, delay = 40) {
                Text(
                    text = item.title,
                    fontSize = 22.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.ink,
                )
            }
            Spacer(Modifier.height(8.dp))
            AiPopIn(shown = shown, delay = 80) {
                Text(
                    text = "发出去之前可以先回输入框改措辞。它只会查账本，不会动任何数据。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = colors.ink3,
                )
            }

            Spacer(Modifier.height(22.dp))
            AiPopIn(shown = shown, delay = 110) { SectionCaption("它会这么做") }
            item.points.forEachIndexed { index, point ->
                AiPopIn(shown = shown, delay = 140 + index * 55) {
                    Row(Modifier.padding(vertical = 5.dp)) {
                        Box(
                            Modifier
                                .padding(top = 1.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(colors.panel2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${index + 1}", fontSize = 10.5.sp, color = colors.ink3)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = point,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = colors.ink2,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            AiPopIn(shown = shown, delay = 320) {
                SectionCaption("会用到")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.tools.forEach { tool ->
                        Text(
                            text = tool,
                            fontSize = 11.5.sp,
                            color = colors.ink3,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.panel2)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            AiPopIn(shown = shown, delay = 360) {
                SectionCaption("将发送")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Box(
                        Modifier
                            .width(2.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(colors.brand.copy(alpha = 0.5f)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "「${item.prompt}」",
                        fontSize = 14.5.sp,
                        lineHeight = 22.sp,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }

        // 底部主按钮。这一页盖住了 tab 胶囊，只需要避开手势条
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 20.dp),
        ) {
            AiPrimaryButton(
                text = "就这样问",
                onClick = {
                    haptics(Haptic.Confirm)
                    onStart()
                },
            )
        }
    }
}

@Composable
private fun SectionCaption(text: String) {
    val colors = LocalPotColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = colors.ink3,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/** 进入时一段一段浮上来：和空态那排建议卡同一个节奏，不整页糊上去 */
@Composable
private fun AiPopIn(shown: Boolean, delay: Int, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(260, delayMillis = delay, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(260, delayMillis = delay, easing = FastOutSlowInEasing)) { it / 4 },
    ) {
        content()
    }
}

/** 顶栏那颗圆钮：按下去缩到 0.9，松手弹回来 */
@Composable
private fun AiCircleButton(icon: ImageVector, hint: String, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 800f),
        label = "circleScale",
    )
    Box(
        modifier = Modifier
            .size(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (pressed) colors.panel2 else colors.panel)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = hint, tint = colors.ink2, modifier = Modifier.size(19.dp))
    }
}

/** 主按钮：按下去缩一点、颜色压深一点，松手弹回来 */
@Composable
private fun AiPrimaryButton(text: String, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "primaryScale",
    )
    val background by animateColorAsState(
        targetValue = if (pressed) colors.brandInk else colors.brand,
        animationSpec = tween(120),
        label = "primaryTint",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onBrand,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ArrowUpward,
            contentDescription = null,
            tint = colors.onBrand,
            modifier = Modifier.size(18.dp),
        )
    }
}
