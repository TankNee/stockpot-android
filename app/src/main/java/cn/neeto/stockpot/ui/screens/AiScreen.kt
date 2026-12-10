package cn.neeto.stockpot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.core.ai.AiState
import cn.neeto.stockpot.core.ai.Block
import cn.neeto.stockpot.core.ai.ChatMessage
import cn.neeto.stockpot.core.ai.MsgStatus
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.MarkdownText
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.ai.AiBlockGap
import cn.neeto.stockpot.ui.components.ai.AiReasoningPanel
import cn.neeto.stockpot.ui.components.ai.AiToolCard
import cn.neeto.stockpot.ui.components.ai.AiTypingDots
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.PotCardShape

/**
 * AI 这一页。
 *
 * 有意的取舍：
 * - 助手的话不套气泡。整页宽度、左边一个头像，读起来像一份随时能往下翻的答复，
 *   而不是一屏绿白相间的小方块。用户自己说的话才套气泡——一眼能分出「谁说的」。
 * - 过程摊在明面上：思考、查了什么、结果多少，都在正文上方按发生顺序排着。
 *   这是它跟「聊天机器人」的分水岭：机器人只给你答案，它给你答案的来路。
 */
@Composable
fun AiScreen(
    vm: PotViewModel,
    onOpenSettings: () -> Unit,
) {
    val state by vm.ai.state.collectAsStateWithLifecycle()
    val settings by vm.aiPrefs.collectAsStateWithLifecycle()
    val colors = LocalPotColors.current

    val configured = settings.baseUrl.isNotBlank() && settings.apiKey.isNotBlank()
    val density = LocalDensity.current
    // 键盘弹起来的时候底栏会自动让位（见 PotRoot），输入框也就跟着落到键盘上沿
    val keyboardOpen = with(density) { WindowInsets.ime.getBottom(this) } > 0

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when {
                !configured -> AiSetupPrompt(onOpenSettings = onOpenSettings)
                state.messages.isEmpty() -> AiWelcome(
                    model = settings.model,
                    onPick = { vm.ai.send(it) },
                )

                else -> AiTranscript(
                    state = state,
                    showReasoning = settings.showReasoning,
                    foldReasoning = settings.foldReasoning,
                    onRetry = { vm.ai.retry() },
                )
            }
        }

        AiComposer(
            busy = state.busy,
            activity = state.activity,
            enabled = configured,
            keyboardOpen = keyboardOpen,
            model = settings.model,
            onSend = { vm.ai.send(it) },
            onStop = { vm.ai.stop() },
            onNewChat = { vm.ai.newChat() },
            onOpenSettings = onOpenSettings,
            // 走到设置里换接口是最常见的下一步，把它放在输入框左边，不用退出去翻半天
        )
    }
}

/* ------------------------------ 消息流 ------------------------------ */

@Composable
private fun AiTranscript(
    state: AiState,
    showReasoning: Boolean,
    foldReasoning: Boolean,
    onRetry: () -> Unit,
) {
    val listState = rememberLazyListState()
    val last = state.messages.lastOrNull()
    // 流式输出时跟着往下滚。判据是「已经贴着底」——用户主动往上翻看历史时不能把他拽回来
    LaunchedEffect(last?.blocks?.size, state.messages.size) {
        if (state.messages.isEmpty()) return@LaunchedEffect
        if (!listState.canScrollForward) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(state.messages, key = { it.id }) { message ->
            if (message.isUser) {
                AiUserBubble(message)
            } else {
                AiAssistantTurn(
                    message = message,
                    showReasoning = showReasoning,
                    foldReasoning = foldReasoning,
                    // 只有最后一条还在跑的时候才显示打字点/光标，翻历史时不该有活的东西在闪
                    live = message.status == MsgStatus.STREAMING && message.id == last?.id,
                    onRetry = onRetry,
                )
            }
        }
    }
}

@Composable
private fun AiUserBubble(message: ChatMessage) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            text = message.answer,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
            lineHeight = 21.sp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(18.dp, 18.dp, 5.dp, 18.dp))
                .background(colors.brandTint)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AiAssistantTurn(
    message: ChatMessage,
    showReasoning: Boolean,
    foldReasoning: Boolean,
    live: Boolean,
    onRetry: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(Modifier.fillMaxWidth()) {
        AiAvatar()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            message.blocks.forEachIndexed { index, block ->
                if (index > 0) Spacer(Modifier.height(AiBlockGap))
                when (block) {
                    // 关掉思考显示之后，过程还在跑，只是不占版面
                    is Block.Reasoning -> if (showReasoning) {
                        AiReasoningPanel(
                            text = block.text,
                            millis = block.millis,
                            running = live && index == message.blocks.lastIndex,
                            foldWhenDone = foldReasoning,
                        )
                    }

                    is Block.Tool -> AiToolCard(block)

                    is Block.Text -> {
                        val streamingText = live && index == message.blocks.lastIndex
                        MarkdownText(
                            text = if (streamingText) block.text + "▍" else block.text,
                        )
                    }

                    is Block.Error -> Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.danger.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row {
                            Text(
                                text = "⚠",
                                fontSize = 13.sp,
                                color = colors.danger,
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = block.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger,
                                lineHeight = 19.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 还没吐出第一个字：三个点在标题下面跳，说明请求已经出去了
            if (live && message.blocks.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    AiTypingDots(color = colors.ink3)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "正在想…",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                    )
                }
            }

            if (message.status == MsgStatus.FAILED) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onRetry() }
                        .padding(vertical = 4.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = colors.brandInk,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "再试一次",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.brandInk,
                    )
                }
            }
        }
    }
}

@Composable
private fun AiAvatar() {
    val colors = LocalPotColors.current
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(colors.brand),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = colors.onBrand,
            modifier = Modifier.size(14.dp),
        )
    }
}

/* ------------------------------ 空态 ------------------------------ */

/** 建议问题：直接点就发，省掉「我该问什么」这道坎 */
private val aiSuggestions: List<Pair<String, String>> = listOf(
    "这个月花了多少，跟上月比呢" to "月度体检",
    "钱主要花在哪了" to "花销透视",
    "我的净资产有多少" to "资产与负债",
    "股票现在赚了多少" to "持仓盈亏",
)

@Composable
private fun AiWelcome(model: String, onPick: (String) -> Unit) {
    val colors = LocalPotColors.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // 一条一条浮上来：整页一起出现显得生硬，错开一点就有了「招呼」的感觉
        aiSuggestions.forEachIndexed { index, item ->
            AnimatedVisibility(
                visible = shown,
                enter = fadeIn(tween(260, delayMillis = index * 55, easing = FastOutSlowInEasing)) +
                    expandVertically(tween(260, delayMillis = index * 55, easing = FastOutSlowInEasing)),
            ) {
                Column {
                    SuggestionRow(
                        label = item.second,
                        prompt = item.first,
                        primary = index == 0,
                        onClick = { onPick(item.first) },
                    )
                    if (index != aiSuggestions.lastIndex) Spacer(Modifier.height(8.dp))
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            text = "我能翻你的账单、算净资产、看持仓，也能上网查行情。\n查不到的和你说查不到，不会编。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = model.ifBlank { "还没选模型" },
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SuggestionRow(
    label: String,
    prompt: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PotCardShape)
            .background(if (primary) colors.brandTint else colors.panel)
            .border(
                width = 1.dp,
                color = if (primary) colors.brand.copy(alpha = 0.22f) else colors.line,
                shape = PotCardShape,
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (primary) colors.brandInk else colors.ink3,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                prompt,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                lineHeight = 20.sp,
            )
        }
        Text(
            "问",
            fontSize = 11.sp,
            color = if (primary) colors.brandInk else colors.ink3,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (primary) colors.brand.copy(alpha = 0.16f) else colors.panel2)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/* ------------------------------ 没配接口 ------------------------------ */

@Composable
private fun AiSetupPrompt(onOpenSettings: () -> Unit) {
    val colors = LocalPotColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(colors.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = colors.brandInk,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "先接一个模型",
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "填一个 OpenAI 兼容的接口地址和密钥就行：DeepSeek、Kimi、通义、智谱都能用，" +
                "也能填自己部署的。密钥只存在这台手机上。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier
                .clip(PotCardShape)
                .background(colors.brand)
                .clickable { onOpenSettings() }
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Settings,
                contentDescription = null,
                tint = colors.onBrand,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "去设置",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onBrand,
            )
        }
    }
}

/* ------------------------------ 输入框 ------------------------------ */

@Composable
private fun AiComposer(
    busy: Boolean,
    activity: String,
    enabled: Boolean,
    keyboardOpen: Boolean,
    model: String,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalPotColors.current
    var draft by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun submit() {
        val text = draft.trim()
        if (text.isEmpty() || busy || !enabled) return
        draft = ""
        keyboard?.hide()
        onSend(text)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 键盘和手势条取最大值，别叠两层；键盘在的时候底栏已经退场，只留一点点缝
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(bottom = if (keyboardOpen) 8.dp else 76.dp),
    ) {
        // 正在干活时那行小字：让人看见它此刻在干什么，而不是一个转圈
        AnimatedVisibility(
            visible = busy && activity.isNotBlank(),
            enter = fadeIn(tween(140)) + expandVertically(tween(140)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(100)),
        ) {
            Row(
                modifier = Modifier.padding(start = 24.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AiTypingDots(color = colors.brand)
                Spacer(Modifier.width(8.dp))
                Text(
                    activity,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // 左边这颗小圆：新建对话。位置固定在输入框外，不占输入宽度
            ComposerSideButton(
                icon = Icons.Outlined.AddComment,
                hint = "新对话",
                visible = !busy,
                onClick = onNewChat,
            )
            Spacer(Modifier.width(6.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.line, RoundedCornerShape(22.dp))
                    .padding(start = 15.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    if (draft.isEmpty()) {
                        Text(
                            text = if (enabled) "问点账本里的…" else "先去设置里接个模型",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink3.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { if (it.length <= 4000) draft = it },
                        enabled = enabled,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.ink,
                            lineHeight = 21.sp,
                        ),
                        cursorBrush = SolidColor(colors.brand),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 24.dp)
                            .focusRequester(focus),
                    )
                }
                Spacer(Modifier.width(4.dp))
                SendButton(
                    busy = busy,
                    armed = draft.isNotBlank() && enabled,
                    onSend = { submit() },
                    onStop = onStop,
                )
            }
            Spacer(Modifier.width(6.dp))
            ComposerSideButton(
                icon = Icons.Outlined.Settings,
                hint = "接口设置",
                visible = true,
                onClick = onOpenSettings,
            )
        }

        Text(
            text = model.ifBlank { "未配置" } + " · 只在需要时才查账，账本不外传",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3.copy(alpha = 0.55f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
    }
}

@Composable
private fun ComposerSideButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    hint: String,
    visible: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(80)),
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.panel)
                .border(1.dp, colors.line, CircleShape)
                .clickable { onClick() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = hint,
                tint = colors.ink3,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** 发送 / 停止：同一个位置换形状，用颜色和图标说明「现在按下去会发生什么」 */
@Composable
private fun SendButton(
    busy: Boolean,
    armed: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = LocalPotColors.current
    val active = busy || armed
    val background by animateColorAsState(
        targetValue = when {
            busy -> colors.ink
            armed -> colors.brand
            else -> colors.panel2
        },
        animationSpec = tween(180),
        label = "sendBg",
    )
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = active) { if (busy) onStop() else onSend() },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.onBrand),
            )
        } else {
            Icon(
                Icons.Filled.ArrowUpward,
                contentDescription = "发送",
                tint = if (armed) colors.onBrand else colors.ink3,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
