package cn.neeto.stockpot.ui.components.ai

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.Conversation
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 侧边栏宽度。够放下两行标题，又留出后面那一页做参照 */
private val DrawerWidth = 300.dp

/**
 * 对话记录侧边栏。
 *
 * 从左边推出来，压暗后面那一页：它是「换个话题」，不是「问一句话」，
 * 所以不占半屏底部，也不该让底下那页跟着动。
 *
 * 收起时不画任何东西（progress 归零直接 return），不在后台留一层透明遮罩。
 */
@Composable
fun AiHistoryDrawer(
    open: Boolean,
    conversations: List<Conversation>,
    currentId: String?,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onNew: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val progress by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(230, easing = FastOutSlowInEasing),
        label = "drawer",
    )
    if (progress <= 0.001f) return

    val density = LocalDensity.current
    val widthPx = with(density) { DrawerWidth.toPx() }
    val noRipple = remember { MutableInteractionSource() }

    Box(Modifier.fillMaxSize()) {
        // 压暗后面那页。点它也能收起，符合直觉
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.34f * progress }
                .background(Color.Black)
                .clickable(interactionSource = noRipple, indication = null) { onDismiss() },
        )

        Column(
            modifier = Modifier
                .width(DrawerWidth)
                .fillMaxHeight()
                .graphicsLayer { translationX = -widthPx * (1f - progress) }
                .background(colors.canvas)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "对话记录",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(interactionSource = noRipple, indication = null) { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "收起",
                        tint = colors.ink3,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.brandTint)
                    .clickable(interactionSource = noRipple, indication = null) {
                        haptics(Haptic.Tap)
                        onNew()
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.AddComment,
                    contentDescription = null,
                    tint = colors.brandInk,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "开始新对话",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.brandInk,
                )
            }

            Text(
                text = if (conversations.isEmpty()) "还没有聊过" else "共 ${conversations.size} 段",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
                modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(conversations, key = { it.id }) { conv ->
                    val active = conv.id == currentId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (active) Modifier.background(colors.brandTint)
                                else Modifier,
                            )
                            .clickable(interactionSource = noRipple, indication = null) {
                                haptics(Haptic.Tap)
                                onOpen(conv.id)
                            }
                            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = conv.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) colors.brandInk else colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${conv.messages.size} 条 · ${drawerTime(conv.updatedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) colors.brandInk else colors.ink3,
                            )
                        }
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable(interactionSource = noRipple, indication = null) {
                                    haptics(Haptic.Confirm)
                                    onDelete(conv.id)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = "删除这段对话",
                                tint = colors.ink3,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val drawerFormat = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)

private fun drawerTime(at: Long): String = if (at <= 0L) "" else drawerFormat.format(Date(at))
