package cn.neeto.stockpot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.core.ai.AiAttachment
import cn.neeto.stockpot.core.ai.AiFiles
import cn.neeto.stockpot.core.ai.AiState
import cn.neeto.stockpot.core.ai.Block
import cn.neeto.stockpot.core.ai.ChatMessage
import cn.neeto.stockpot.core.ai.Conversation
import cn.neeto.stockpot.core.ai.MsgStatus
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.MarkdownText
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.ai.AiAskCard
import cn.neeto.stockpot.ui.components.ai.AiAskSheet
import cn.neeto.stockpot.ui.components.ai.AiImportCard
import cn.neeto.stockpot.ui.components.ai.AiProcessBar
import cn.neeto.stockpot.ui.components.ai.AiReasoningText
import cn.neeto.stockpot.ui.components.ai.AiToolCard
import cn.neeto.stockpot.ui.components.ai.AiTypingDots
import cn.neeto.stockpot.ui.components.ai.formatElapsed
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.PorcelainDeck
import cn.neeto.stockpot.ui.theme.PotCardShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    onToast: (String) -> Unit = {},
    onOpenReview: () -> Unit = {},
    /** 点开一张建议卡：交给根布局去开二级页（那一层才盖得住顶栏和底栏） */
    onOpenSuggestion: (AiSuggestion) -> Unit = {},
) {
    val state by vm.ai.state.collectAsStateWithLifecycle()
    val settings by vm.aiPrefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val focusManager = LocalFocusManager.current
    // 输入栏在窗口里的位置：用来判断这一下点在输入栏里还是点到别处了。
    // 只有点到别处才收焦点；点输入栏自己不能先清再找回，不然键盘会闪一下。
    val boxCoords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val composerBounds = remember { mutableStateOf(Rect.Zero) }

    val configured = settings.baseUrl.isNotBlank() && settings.apiKey.isNotBlank()
    val density = LocalDensity.current
    // 键盘弹起来的时候底栏会自动让位（见 PotRoot），输入框也就跟着落到键盘上沿
    val imeDp = with(density) { WindowInsets.ime.getBottom(this).toDp() }

    // 回答跑完震一下：人可能正把手机放在桌上等结果，盯着屏幕等和抬头看结果完全两种体验。
    // 只对「这一轮新生成的回答」震——翻历史、切会话时不该响
    val lastReply = state.messages.lastOrNull { !it.isUser }
    var announcedReply by remember { mutableStateOf("") }
    var watchedConversation by remember { mutableStateOf(state.currentId) }
    LaunchedEffect(state.currentId) {
        if (state.currentId != watchedConversation) {
            watchedConversation = state.currentId
            announcedReply = state.messages.lastOrNull { !it.isUser }?.id.orEmpty()
        }
    }
    LaunchedEffect(lastReply?.id, lastReply?.status) {
        val reply = lastReply ?: return@LaunchedEffect
        if (announcedReply.isEmpty()) {
            // 刚进这一页时最后一条已经是完成态，不算「刚刚跑完」
            announcedReply = reply.id
            return@LaunchedEffect
        }
        if (reply.status == MsgStatus.DONE && reply.id != announcedReply) {
            announcedReply = reply.id
            haptics(Haptic.Confirm)
        }
    }

    // 待发送的附件。发送之后清空；没发就离开这页也不该留着，所以不放 rememberSaveable
    var pending by remember { mutableStateOf<List<AiAttachment>>(emptyList()) }
    var attachSheet by remember { mutableStateOf(false) }

    // 点开看大图的那张
    var viewer by remember { mutableStateOf<AiAttachment?>(null) }


    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val att = AiFiles.importImage(context, uri)
        if (att == null) onToast("这张图读不出来，换一张试试") else pending = pending + att
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // 表格（xlsx / csv）走表格通道：原文件留在本地，模型只拿表头+样例摘要；
        // 文本仍走文本通道。旧版 .xls 读不了，在提示里说清怎么办
        val att = AiFiles.importAny(context, uri)
        if (att == null) {
            onToast("这个文件读不了。支持 xlsx / csv 表格和 txt / md 文本；旧版 .xls 请另存为 .xlsx")
        } else {
            pending = pending + att
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { boxCoords.value = it }
            // 在 Initial 阶段只旁听、不 consume：点到输入栏外的任何地方就收掉焦点，
            // 光标和键盘一起退场；列表滚动和卡片点击照旧。
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val coords = boxCoords.value
                    val at = coords?.localToWindow(down.position) ?: down.position
                    if (!composerBounds.value.contains(at)) focusManager.clearFocus()
                }
            },
    ) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when {
                !configured -> AiSetupPrompt()
                state.messages.isEmpty() -> AiWelcome(
                    model = settings.model,
                    onOpen = onOpenSuggestion,
                )

                else -> AiTranscript(
                    state = state,
                    showReasoning = settings.showReasoning,
                    showUsage = settings.showUsage,
                    onRetry = { vm.ai.retry() },
                    onOpenImage = { viewer = it },
                    onImport = { id -> vm.ai.importBlock(id) },
                    onDismissImport = { id -> vm.ai.dismissImport(id) },
                )
            }
        }

        // 有待确认的改动时，输入框上面压一条：不点开就一直在这儿，别让人以为已经改好了
        AnimatedVisibility(
            visible = state.pending.isNotEmpty(),
            enter = fadeIn(tween(140)) + expandVertically(tween(160)),
            exit = fadeOut(tween(90)) + shrinkVertically(tween(140)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.brandTint)
                    .clickable {
                        haptics(Haptic.Tap)
                        onOpenReview()
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = colors.brandInk,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "AI 准备了 ${state.pending.size} 处改动，等你确认",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.brandInk,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "查看",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.brandInk,
                )
            }
        }

        AiComposer(
            busy = state.busy,
            activity = state.activity,
            enabled = configured,
            imeDp = imeDp,
            attachments = pending,
            onAttach = { attachSheet = true },
            onRemove = { att ->
                AiFiles.delete(att.path)
                pending = pending - att
            },
            onPreview = { viewer = it },
            onSend = { text, files ->
                vm.ai.send(text, files)
                pending = emptyList()
            },
            onStop = { vm.ai.stop() },
            onBounds = { composerBounds.value = it },
        )
    }
    }

    // 点图看大图：整屏黑底，点哪儿都关
    val viewing = viewer
    if (viewing != null) {
        Dialog(
            onDismissRequest = { viewer = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { viewer = null },
                contentAlignment = Alignment.Center,
            ) {
                FullImage(att = viewing)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { viewer = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "关闭",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }

    if (attachSheet) {
        PotSheet(onDismiss = { attachSheet = false }) {
            Text("加点什么", style = MaterialTheme.typography.titleLarge, color = LocalPotColors.current.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "图片会先压到长边 1400 再发；表格只把表头和样例给模型，导入时在本机读原表；文本直接读正文。",
                style = MaterialTheme.typography.labelSmall,
                color = LocalPotColors.current.ink3,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(12.dp))
            SheetAction(
                icon = Icons.Outlined.Image,
                label = "从相册选图片",
                note = "截图、账单照片都行",
                onClick = {
                    attachSheet = false
                    imagePicker.launch("image/*")
                },
            )
            SheetAction(
                icon = Icons.Outlined.ReceiptLong,
                label = "选一份表格（Excel / CSV）",
                note = "银行流水、别的记账软件导出的表，AI 读表后整理成可导入的账单",
                onClick = {
                    attachSheet = false
                    filePicker.launch("*/*")
                },
            )
            SheetAction(
                icon = Icons.Outlined.Description,
                label = "选一个文本文件",
                note = "txt、md 这类文字；表格也从这里选也行",
                onClick = {
                    attachSheet = false
                    filePicker.launch("*/*")
                },
            )
            SheetAction(
                icon = Icons.Outlined.AddComment,
                label = "开始新对话",
                note = "换一段聊，上一段留在对话记录里",
                onClick = {
                    vm.ai.newChat()
                    attachSheet = false
                },
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    // AI 拿不准时的底部选择面板：开着的时候对话挂起，用户选完才继续往下跑
    val asking = state.ask
    if (asking != null) {
        AiAskSheet(
            request = asking,
            onSubmit = { answers -> vm.ai.answerAsk(answers) },
            onSkip = { vm.ai.skipAsk() },
        )
    }
}

/* ------------------------------ 消息流 ------------------------------ */

@Composable
private fun AiTranscript(
    state: AiState,
    showReasoning: Boolean,
    showUsage: Boolean,
    onRetry: () -> Unit,
    onOpenImage: (AiAttachment) -> Unit,
    onImport: (String) -> Unit,
    onDismissImport: (String) -> Unit,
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
                AiUserBubble(message, onOpenImage)
            } else {
                AiAssistantTurn(
                    message = message,
                    showReasoning = showReasoning,
                    showUsage = showUsage,
                    // 只有最后一条还在跑的时候才显示打字点/光标，翻历史时不该有活的东西在闪
                    live = message.status == MsgStatus.STREAMING && message.id == last?.id,
                    onRetry = onRetry,
                    onImport = onImport,
                    onDismissImport = onDismissImport,
                )
            }
        }
    }
}

@Composable
private fun AiUserBubble(message: ChatMessage, onOpenImage: (AiAttachment) -> Unit) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        // 图先摆出来：人发图的时候，图本身就是那句话
        message.attachments.filter { it.isImage }.forEach { att ->
            AttachmentImage(
                att = att,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        haptics(Haptic.Tap)
                        onOpenImage(att)
                    }
                    .padding(bottom = 6.dp),
            )
        }
        message.attachments.filter { !it.isImage }.forEach { att ->
            Row(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Description,
                    contentDescription = null,
                    tint = colors.ink3,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (att.isTable && att.rows > 0) "${att.name} · ${att.rows} 行" else att.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (message.answer.isNotBlank()) {
            // 用户的话是实黑气泡、白字（Porcelain Deck 里黑就是「我说的 / 要做的」）
            Text(
                text = message.answer,
                style = PorcelainDeck.Bubble.copy(fontSize = 15.5.sp, lineHeight = 22.sp),
                color = colors.onBrand,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .background(colors.ink)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun AiAssistantTurn(
    message: ChatMessage,
    showReasoning: Boolean,
    showUsage: Boolean,
    live: Boolean,
    onRetry: () -> Unit,
    onImport: (String) -> Unit,
    onDismissImport: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    val blocks = message.blocks
    // 最后一段正文是「答案」，前面那些散在工具之间的都是旁白。
    // 这样一轮问答读起来就是：想 → 查 → 说一句 → 再查 → 答，而不是把所有过程
    // 堆在顶上、所有正文并成一块。pi agent 那种时间线也是这个形状。
    val lastTextIndex = blocks.indexOfLast { it is Block.Text }
    val finalText = (blocks.getOrNull(lastTextIndex) as? Block.Text)?.text.orEmpty()
    // 问答卡与导入预览卡是「要人参与」的，不跟着过程折叠：
    // 折起来之后用户既看不到自己答过什么，也找不到点导入的按钮
    val asks = blocks.filterIsInstance<Block.Ask>()
    val imports = blocks.filterIsInstance<Block.Import>()
    val process = blocks.filterIndexed { index, block ->
        index != lastTextIndex && block !is Block.Ask && block !is Block.Import
    }

    val tools = process.filterIsInstance<Block.Tool>()
    val reasonMs = process.filterIsInstance<Block.Reasoning>().sumOf { it.millis }
    val running = live && message.status == MsgStatus.STREAMING

    var choice by rememberSaveable(message.id) { mutableStateOf<Boolean?>(null) }
    // 跑的时候摊开：过程是一步步发生的，边跑边看才有意义；
    // 正文一开始出字就收起来，把版面还给答案
    val expanded = choice ?: (running && finalText.isBlank())

    Column(Modifier.fillMaxWidth()) {
        if (process.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AiAvatar()
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    AiProcessBar(
                        running = running,
                        seconds = formatElapsed(reasonMs),
                        steps = tools.size,
                        expanded = expanded,
                        onToggle = { choice = !expanded },
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(140)) + expandVertically(tween(180)),
                exit = fadeOut(tween(90)) + shrinkVertically(tween(150)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 按发生顺序排：思考、旁白、工具卡，交替出现
                    process.forEach { block ->
                        when (block) {
                            is Block.Reasoning -> if (showReasoning && block.text.isNotBlank()) {
                                AiReasoningText(block.text)
                            }

                            is Block.Text -> if (block.text.isNotBlank()) {
                                // 旁白：模型在动手前说的那句人话，比正文小一号、淡一档
                                Text(
                                    text = block.text.trim(),
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = colors.ink3,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            is Block.Tool -> AiToolCard(block)
                            else -> Unit
                        }
                    }
                }
            }
        }

        if (asks.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = if (process.isEmpty()) 0.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                asks.forEach { AiAskCard(it) }
            }
        }

        if (live && blocks.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = if (process.isEmpty()) 0.dp else 6.dp),
            ) {
                if (process.isEmpty()) {
                    AiAvatar()
                    Spacer(Modifier.width(10.dp))
                }
                AiTypingDots(color = colors.ink3)
                Spacer(Modifier.width(8.dp))
                Text(
                    "正在想…",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
        }

        if (finalText.isNotBlank()) {
            if (process.isNotEmpty()) Spacer(Modifier.height(12.dp))
            // 助手的气泡：软灰 #ECEAE5、22 圆角、无描边无尾巴，16.5sp 无衬线
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .clip(RoundedCornerShape(PorcelainDeck.Radius.bubble))
                    .background(colors.bubble)
                    .padding(horizontal = PorcelainDeck.Space.bubbleH, vertical = PorcelainDeck.Space.bubbleV),
            ) {
                MarkdownText(
                    text = if (running && lastTextIndex == blocks.lastIndex) finalText + "▍" else finalText,
                    large = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (imports.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                imports.forEach { block ->
                    AiImportCard(
                        block = block,
                        onImport = onImport,
                        onDismiss = onDismissImport,
                    )
                }
            }
        }

        // 用量：入/出 token、缓存命中、生成速度。看不懂的人也不该被它打扰，所以很小很淡
        if (showUsage && message.status == MsgStatus.DONE && message.outputTokens > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = usageLine(message),
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = colors.ink3.copy(alpha = 0.55f),
            )
        }

        blocks.filterIsInstance<Block.Error>().forEach { block ->
            Spacer(Modifier.height(8.dp))
            BlockError(block.text, colors.danger)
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

/** 「入 1.2k · 出 320 · 缓存 78% · 42 tok/s」 */
private fun usageLine(message: ChatMessage): String {
    fun k(n: Int): String = if (n < 1000) "$n" else "%.1fk".format(n / 1000.0)
    val parts = mutableListOf<String>()
    if (message.inputTokens > 0) parts += "入 ${k(message.inputTokens)}"
    if (message.outputTokens > 0) parts += "出 ${k(message.outputTokens)}"
    if (message.cachedTokens > 0 && message.inputTokens > 0) {
        parts += "缓存 ${(message.cachedTokens * 100.0 / message.inputTokens).roundToInt()}%"
    }
    if (message.elapsedMs > 0 && message.outputTokens > 0) {
        parts += "%.0f tok/s".format(message.outputTokens * 1000.0 / message.elapsedMs)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun BlockError(text: String, tint: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row {
            Text("⚠", fontSize = 13.sp, color = tint)
            Spacer(Modifier.width(7.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = tint,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 助手头像：白圆 + 发丝线环，中间一颗陶土点（全屏唯一的暖色标记） */
@Composable
private fun AiAvatar() {
    val colors = LocalPotColors.current
    val ring = CircleShape
    Box(
        Modifier
            .size(28.dp)
            .clip(ring)
            .background(colors.panel)
            .border(PorcelainDeck.Size.hairline, colors.lineStrong, ring),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(colors.accent),
        )
    }
}

/* ------------------------------ 空态 ------------------------------ */

/** 建议问题：直接点就发，省掉「我该问什么」这道坎 */
private val aiSuggestions = listOf(
    AiSuggestion(
        label = "月度体检",
        title = "这个月花得怎么样",
        prompt = "这个月花了多少，跟上月比呢",
        icon = Icons.Outlined.CalendarMonth,
        points = listOf(
            "把这个月和上个月的收支并排放，先算出差额",
            "挑出涨跌最大的三个分类，再钻到具体的几笔",
            "最后只给一条能落地的建议",
        ),
        tools = listOf("翻账单", "算数"),
    ),
    AiSuggestion(
        label = "花销透视",
        title = "钱主要花在哪了",
        prompt = "钱主要花在哪了",
        icon = Icons.Outlined.DonutLarge,
        points = listOf(
            "按分类拆出占比，指出最大的三类",
            "把最大的那类按商户归堆，看是不是固定消费",
            "退款已抵在原消费上，不会重复计算",
        ),
        tools = listOf("翻账单", "算数"),
    ),
    AiSuggestion(
        label = "资产与负债",
        title = "我的净资产有多少",
        prompt = "我的净资产有多少",
        icon = Icons.Outlined.AccountBalance,
        points = listOf(
            "汇总各账户余额，信用卡欠款算负债",
            "加上券商持仓的市值和账户现金",
            "按账户类型给出资产构成",
        ),
        tools = listOf("看账户", "持仓", "算数"),
    ),
    AiSuggestion(
        label = "持仓盈亏",
        title = "股票现在赚了多少",
        prompt = "股票现在赚了多少",
        icon = Icons.Outlined.TrendingUp,
        points = listOf(
            "算总市值、成本、浮动盈亏和今日盈亏",
            "逐个账户列出市值和持仓只数",
            "单只占比过高时提醒集中度",
        ),
        tools = listOf("持仓", "算数", "行情"),
    ),
)

@Composable
private fun AiWelcome(model: String, onOpen: (AiSuggestion) -> Unit) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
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
                        label = item.label,
                        prompt = item.prompt,
                        primary = index == 0,
                        onClick = {
                            haptics(Haptic.Tap)
                            onOpen(item)
                        },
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
    // 按下去缩一点点、底色压深一点：这一步既是反馈，也是「要进下一页」的预告
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 900f),
        label = "suggestionScale",
    )
    val background by animateColorAsState(
        targetValue = when {
            primary && pressed -> colors.brand.copy(alpha = 0.22f)
            primary -> colors.brandTint
            pressed -> colors.panel2
            else -> colors.panel
        },
        animationSpec = tween(120),
        label = "suggestionTint",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PotCardShape)
            .background(background)
            .border(
                width = 1.dp,
                color = if (primary) colors.brand.copy(alpha = 0.22f) else colors.line,
                shape = PotCardShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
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

/**
 * 还没配接口时的样子。
 *
 * 这里不放「去设置」按钮：AI 这一页上的入口全撤了，配置统一在底栏最后一个「设置」里，
 * 页面上只把「去哪儿填」说清楚。少一个能点的东西，也就少一条「点了没反应」的路。
 */
@Composable
private fun AiSetupPrompt() {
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
        Spacer(Modifier.height(16.dp))
        // 指路而不是给按钮：底栏最后那一格「设置」里找 AI
        Text(
            "去哪儿填：底栏的「设置」→ AI → 接口与能力",
            style = MaterialTheme.typography.labelMedium,
            color = colors.brandInk,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
        )
    }
}

/* ------------------------------ 输入框 ------------------------------ */

/** 输入栏的统一尺寸：胶囊、里面的圆、发送键都按这个算，不再各自一套大小 */
private val ComposerHeight = 44.dp
private val ComposerButton = 36.dp
private val ComposerShape = RoundedCornerShape(percent = 50)

@Composable
private fun AiComposer(
    busy: Boolean,
    activity: String,
    enabled: Boolean,
    imeDp: androidx.compose.ui.unit.Dp,
    attachments: List<AiAttachment> = emptyList(),
    onAttach: () -> Unit = {},
    onRemove: (AiAttachment) -> Unit = {},
    onPreview: (AiAttachment) -> Unit = {},
    onSend: (String, List<AiAttachment>) -> Unit,
    onStop: () -> Unit,
    onBounds: (Rect) -> Unit = {},
) {
    val colors = LocalPotColors.current
    var draft by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun submit() {
        val text = draft.trim()
        if ((text.isEmpty() && attachments.isEmpty()) || busy || !enabled) return
        if (text.isEmpty() && attachments.none { !it.isImage }) return
        draft = ""
        keyboard?.hide()
        focusManager.clearFocus()
        onSend(text, attachments)
    }

    // 输入栏底下要留多少，只看一个数：键盘高度和底栏高度里更大的那个。
    // 不再自己算动画——键盘收起时 ime 是一路变小的，这个值跟着连续变小，
    // 输入框就是一路落到底栏上方，不会先掉到最底再抬回来（那是两段动画抢出来的）
    val navDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 76 = 底栏自身高度，再留 8 让输入框和它之间有点缝
    val barSpace = 84.dp + navDp
    // 直接跟，不做动画：键盘弹起/收起时 ime 采样本就是逐帧变的，
    // 再叠一层 tween 只会让输入框慢半拍——弹起时"延迟出现"，收起时"慢慢往下爬"。
    // 系统给的曲线已经够顺，手动再补一段就是画蛇添足
    val lift = maxOf(imeDp + 8.dp, barSpace)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 底部留白全交给 lift：它已经把键盘和底栏一起算过了，
            // 这里再加一层 ime padding 就会变成双份，键盘一收一跳
            .padding(bottom = lift),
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

        // 已经挑好的附件先摆一排，能看见是什么、能撤掉
        AnimatedVisibility(
            visible = attachments.isNotEmpty(),
            enter = fadeIn(tween(140)) + expandVertically(tween(160)),
            exit = fadeOut(tween(90)) + shrinkVertically(tween(140)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                attachments.forEach { att ->
                    AttachmentChip(
                        att = att,
                        onPreview = { onPreview(att) },
                        onRemove = { onRemove(att) },
                    )
                }
            }
        }

        // 一整条胶囊把所有东西装进去：左边的「加号」、输入区、右边的发送。
        // 三样都是 36dp 高、都在 44dp 的胶囊里上下各留 4dp，所以中线天然对齐，
        // 不会出现「圆比输入框矮一截、发送键又矮一截」那种参差。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .heightIn(min = ComposerHeight)
                .onGloballyPositioned { onBounds(it.boundsInWindow()) }
                .clip(ComposerShape)
                .background(colors.panel)
                .border(PorcelainDeck.Size.hairline, colors.lineStrong, ComposerShape)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            // 换行变高时按钮贴着底，不跟着往上飘
            verticalAlignment = Alignment.Bottom,
        ) {
            ComposerRoundButton(
                icon = Icons.Outlined.Add,
                hint = "图片、文件",
                enabled = !busy,
                onClick = onAttach,
            )
            Spacer(Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    // 7 + 22 + 7 = 36，和两边按钮同高，占位字和正文都在中线附近
                    .padding(vertical = 7.dp),
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = if (enabled) "问点账本里的…" else "还没接模型，先去设置里填接口",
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
                        .heightIn(min = 22.dp)
                        .focusRequester(focus),
                )
            }
            Spacer(Modifier.width(6.dp))

            SendButton(
                busy = busy,
                armed = (draft.isNotBlank() || attachments.isNotEmpty()) && enabled,
                onSend = { submit() },
                onStop = onStop,
            )
        }

    }
}

/** 胶囊里的一颗圆钮：新对话用。底色比输入框深半档，看得出是个能点的东西 */
@Composable
private fun ComposerRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    hint: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Box(
        Modifier
            .size(ComposerButton)
            .clip(CircleShape)
            .background(colors.panel2)
            .clickable(enabled = enabled) {
                if (enabled) haptics(Haptic.Tap)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = hint,
            tint = colors.ink3.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(18.dp),
        )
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
    val haptics = rememberHaptics()
    val active = busy || armed
    val background by animateColorAsState(
        targetValue = when {
            busy -> colors.ink
            armed -> colors.ink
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
            .clickable(enabled = active) {
                if (active) haptics(Haptic.Tap)
                if (busy) onStop() else onSend()
            },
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


/* ------------------------------ 附件 ------------------------------ */

/** 整屏那张：只按屏幕宽度铺，高度按原图比例，超出部分自己居中裁在屏幕里 */
@Composable
private fun FullImage(att: AiAttachment) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, att.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                // 看大图也压到两千像素级就够了，原图直接解会吃掉几十兆
                val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 }
                android.graphics.BitmapFactory.decodeFile(att.path, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = att.name,
            contentScale = ContentScale.Fit,
            // 给一个有界的框，Fit 才知道往哪儿缩；只给宽度的话它会按原比例算出
            // 一个比屏幕还高的高度，再 Fit 回来就缩成一小块了
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
        )
    }
}

/** 本地图片：解码放 IO 线程，别在主线程读文件 */
@Composable
private fun AttachmentImage(att: AiAttachment, modifier: Modifier = Modifier) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, att.path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                android.graphics.BitmapFactory.decodeFile(att.path)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) {
        // 尺寸自己算：给死宽 220dp，高按原图比例，最长不超过 300dp。
        // 交给 widthIn 让 Image 自己量的话，一张 1080×2400 的截图会把整条消息撑得离谱
        val ratio = image.height.toFloat() / image.width.toFloat()
        Image(
            bitmap = image,
            contentDescription = att.name,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .width(220.dp)
                .height((220.dp * ratio).coerceAtMost(300.dp)),
        )
    } else {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(LocalPotColors.current.panel2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Image,
                contentDescription = null,
                tint = LocalPotColors.current.ink3,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 输入框上面那一排小卡：缩略图或文件名，右边一个叉 */
@Composable
private fun AttachmentChip(
    att: AiAttachment,
    onPreview: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(1.dp, colors.line, RoundedCornerShape(12.dp))
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (att.isImage) {
            AttachmentImage(
                att = att,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable { onPreview() },
            )
        } else {
            Icon(
                Icons.Outlined.Description,
                contentDescription = null,
                tint = colors.ink3,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .size(16.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.widthIn(max = 130.dp)) {
            Text(
                text = att.name,
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (att.isTable && att.rows > 0) {
                Text(
                    text = "${att.rows} 行 · 表格",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            } else if (!att.isImage && att.chars > 0) {
                Text(
                    text = "${att.chars} 字",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
        }
        Box(
            Modifier
                .size(32.dp)
                .clickable { onRemove() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Close,
                contentDescription = "移除",
                tint = colors.ink3,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 弹层里的一行：图标、标题、一句说明 */
@Composable
private fun SheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    note: String,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 11.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.ink2, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            Spacer(Modifier.height(1.dp))
            Text(note, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        }
    }
}
