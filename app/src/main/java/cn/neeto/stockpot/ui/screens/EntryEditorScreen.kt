package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.EntryInput
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.core.model.CategoryDef
import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Project
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.LinkOff
import cn.neeto.stockpot.ui.components.CategoryGlyph
import cn.neeto.stockpot.ui.components.categoryIcon
import cn.neeto.stockpot.ui.components.effectiveIcon
import cn.neeto.stockpot.ui.components.IconSegmented
import cn.neeto.stockpot.ui.components.IconOption
import cn.neeto.stockpot.ui.components.InlineField
import cn.neeto.stockpot.ui.components.PrimaryButton
import cn.neeto.stockpot.ui.components.DEFAULT_PROJECT_ICON
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.PillTone
import cn.neeto.stockpot.ui.components.Amount
import cn.neeto.stockpot.ui.components.Chip
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.Segmented
import cn.neeto.stockpot.ui.components.SheetHeader
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.potCard
import cn.neeto.stockpot.ui.components.PotConfirmSheet
import cn.neeto.stockpot.ui.components.SheetActions
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle

/**
 * 记一笔 / 改一笔。同一个表单，`existing` 为空就是新建。
 *
 * 版式参考 iCost：顶部关闭 + 支出/收入/转账分段；中间一排顶级分类与五列子分类面板；
 * 底部面板放账户/时间/退款等快捷条、大金额、日期与备注、以及自带的数字键盘。
 * 视觉按 Porcelain Deck：暖瓷底、白卡 26 圆角、墨黑选中与主按钮、发丝线分隔。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntryEditorScreen(
    ledger: Ledger,
    existing: Entry?,
    initialDate: String,
    onDismiss: () -> Unit,
    onSave: (EntryInput) -> Unit,
    onUpdate: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onAddCategory: ((String) -> Unit)? = null,
    /** 点退款关联跳到对面那条（支出 ⇄ 退款）。 */
    onOpenEntry: ((Entry) -> Unit)? = null,
    onLinkRefund: ((String, String) -> Unit)? = null,
    onUnlinkRefund: ((String) -> Unit)? = null,
    /** 清掉悬空的退款金额（对应的退款行已经不在了）。 */
    onClearRefund: ((String) -> Unit)? = null,
    /** 打开整页的「挑一笔」：从一堆退款/消费里挑出对面那条。 */
    onPickRefund: ((Entry) -> Unit)? = null,
    /** 从关联跳过来之后，左上角退回上一条。 */
    onBack: (() -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()

    // 整页打开，系统返回键自己接。从关联的那一条跳过来的，先退回到上一条，再退才是关掉。
    BackHandler {
        if (onBack != null) onBack() else onDismiss()
    }

    var kind by remember(existing?.id) { mutableStateOf(existing?.kind ?: Kind.EXPENSE) }
    var amountText by remember(existing?.id) { mutableStateOf(existing?.let { Fmt.editYuan(it.amount) } ?: "") }
    var date by remember(existing?.id) { mutableStateOf(existing?.date ?: initialDate) }
    // 手记通常不填时间；导入来的带着几个点，编辑时能改、能清掉
    var time by remember(existing?.id) { mutableStateOf(existing?.time ?: "") }
    var category by remember(existing?.id) { mutableStateOf(existing?.category ?: "") }
    var account by remember(existing?.id) { mutableStateOf(existing?.account ?: "") }
    var counterparty by remember(existing?.id) { mutableStateOf(existing?.counterparty ?: "") }
    var note by remember(existing?.id) { mutableStateOf(existing?.note ?: "") }
    var projectId by remember(existing?.id) { mutableStateOf(existing?.projectId ?: "") }
    // 当前翻开的顶级分类（点它的子分类时也跟着定在这一组）
    var openGroup by remember(existing?.id, kind) { mutableStateOf("") }
    var showDetails by remember { mutableStateOf(false) }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showAccountPicker by remember { mutableStateOf(false) }
    var showProjectPicker by remember(existing?.id) { mutableStateOf(false) }
    // 清除悬空退款是个改数字的动作，先问一句
    var confirmClearRefund by remember(existing?.id) { mutableStateOf(false) }

    // 对面那条实时取：刚关联完 ledger 就变了，卡片要立刻显示成已关联
    val linkedEntry = remember(existing?.id, existing?.refundLinkId, ledger.entries) {
        val id = existing?.refundLinkId.orEmpty()
        if (existing == null || id.isEmpty()) null else ledger.entries.firstOrNull { it.id == id }
    }
    // 退款行：已经配上的、分类写着退款的，以及老版本导入留下的「不计收支」行。
    val isRefundRow = existing != null && LedgerOps.isRefundRow(existing)
    // 手工配对对所有账目开放
    val canLinkRefund = existing != null && onLinkRefund != null && onPickRefund != null &&
        existing.kind != Kind.TRANSFER

    // 账户候选：资产页里勾了「记账时可被选择」的账户优先，再补上历史导入留下的账户名
    val accountCandidates = remember(ledger.wallets, ledger.accounts) {
        (ledger.wallets.filter { it.selectable }.map { it.name } + ledger.accounts)
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)
    }

    val amount = Fmt.parseYuan(amountText) ?: 0L
    // 已经退过的钱不可能比这单还多：放过去会让这笔的净支出变成负数
    val refundedFloor = existing?.refundedAmount ?: 0L
    val belowRefund = refundedFloor > 0 && amount in 1 until refundedFloor
    val canSave = amount > 0 && !belowRefund

    val today = Fmt.today()
    val dateLabel = when (date) {
        today -> "今天"
        Fmt.fromEpochMillis(Fmt.epochMillis(today) - 86_400_000L) -> "昨天"
        else -> Fmt.shortDate(date)
    }

    fun submit() {
        if (!canSave) return
        val finalCategory = category.ifEmpty { "其他" }
        if (existing == null) {
            onSave(
                EntryInput(
                    date = date,
                    time = time,
                    kind = kind,
                    amount = amount,
                    category = finalCategory,
                    account = account,
                    counterparty = counterparty,
                    note = note,
                    projectId = projectId,
                ),
            )
        } else {
            onUpdate(
                existing.copy(
                    date = date,
                    time = time,
                    kind = kind,
                    amount = amount,
                    category = finalCategory,
                    account = account.trim(),
                    counterparty = counterparty.trim(),
                    note = note.trim(),
                    projectId = projectId,
                    categoryLocked = category != existing.category || existing.categoryLocked,
                ),
            )
        }
        onDismiss()
    }

    // 自带键盘：最多 9 位整数、2 位小数，只留数字和一个小数点
    fun pressDigit(digit: String) {
        if (amountText == "0") {
            amountText = digit
            return
        }
        val dot = amountText.indexOf('.')
        if (dot >= 0) {
            if (amountText.length - dot - 1 >= 2) return
        } else if (amountText.length >= 9) {
            return
        }
        amountText += digit
    }

    fun pressDot() {
        if (amountText.contains('.')) return
        amountText = if (amountText.isEmpty()) "0." else "$amountText."
    }

    // 分类树随收支切换：转账能看到全部，其余只看本类或通用分类
    val tree = remember(ledger.categories, kind) { categoryTreeFor(ledger, kind) }
    val selectedGroup = remember(tree, category) {
        tree.firstOrNull { (group, _) -> category == group.path || category.startsWith(group.path + "/") }?.first
    }
    val current = remember(tree, openGroup, selectedGroup?.path) {
        tree.firstOrNull { openGroup.isNotEmpty() && it.first.name == openGroup }
            ?: tree.firstOrNull { selectedGroup != null && it.first.name == selectedGroup.name }
            ?: tree.firstOrNull()
    }

    fun selectKind(next: String) {
        if (next == kind) return
        kind = next
        openGroup = ""
        // 换到另一类时，原来选中的分类如果不在新树里就清掉，免得保存出一条错类账目
        if (category.isNotEmpty()) {
            val nextTree = categoryTreeFor(ledger, next)
            val stillThere = nextTree.any { (group, children) ->
                group.path == category || children.any { it.path == category }
            }
            if (!stillThere) category = ""
        }
    }

    // 整页铺开（缩放由外面的 ZoomReveal 做，这里只管按最终尺寸布局）
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .imePadding(),
    ) {
        // 顶栏钉在顶上：关闭在最左，分段居中，保存（或返回上一条的返回键）在两侧
        Box(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.align(Alignment.CenterStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onBack != null) {
                    EditorRoundButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        hint = "返回上一条",
                        onClick = onBack,
                    )
                }
                EditorRoundButton(
                    icon = Icons.Outlined.Close,
                    hint = "关闭",
                    onClick = onDismiss,
                )
            }
            Segmented(
                options = listOf(
                    Kind.EXPENSE to "支出",
                    Kind.INCOME to "收入",
                    Kind.TRANSFER to "转账",
                ),
                selected = kind,
                onSelect = { selectKind(it) },
                modifier = Modifier.align(Alignment.Center).width(200.dp),
            )
            Box(Modifier.align(Alignment.CenterEnd)) {
                SaveChip(enabled = canSave) { submit() }
            }
        }

        // 顶级分类横排：圆头像 + 名字，选中的那组墨黑实心
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            // 顶对齐：每格自己带 4dp 上边距，搜索圆钮这样才能和分类圆片齐平（之前居中偏下）
            verticalAlignment = Alignment.Top,
        ) {
            if (tree.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "还没有分类，点右边搜一个或新建",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 18.dp),
                    )
                }
            }
            items(count = tree.size, key = { tree[it].first.path }) { index ->
                val group = tree[index].first
                val children = tree[index].second
                RootCategoryItem(
                    def = group,
                    active = current?.first?.path == group.path,
                    onClick = {
                        haptics(Haptic.Tap)
                        if (children.isEmpty()) {
                            category = group.path
                            openGroup = group.name
                        } else {
                            openGroup = group.name
                        }
                    },
                )
            }
            item(key = "search") {
                // 跟分类圆片同尺寸（50dp）的圆钮，装进同样的 62dp 格子里，圆心和分类图标一条线
                Box(
                    modifier = Modifier.width(62.dp).padding(top = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EditorRoundButton(
                        icon = Icons.Outlined.Search,
                        hint = "搜索或新建分类",
                        size = 50.dp,
                        onClick = { showCategoryPicker = true },
                    )
                }
            }
        }

        // 子分类面板：白卡里五列铺开，滚动只在这张卡里
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            val group = current?.first
            if (group == null) {
                Box(
                    modifier = Modifier.fillMaxSize().potCard(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "这组还没有分类",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
            } else {
                val children = current.second
                val tiles = remember(group.path, children) {
                    listOf(group to "整个") + children.map { it to "" }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxSize().potCard(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(tiles, key = { it.first.path + "|" + it.second }) { (def, tileNote) ->
                        CategoryTile(
                            def = def,
                            note = tileNote,
                            active = category == def.path,
                            onClick = {
                                category = def.path
                                openGroup = group.name
                            },
                        )
                    }
                }
            }
        }

        // 底部面板：白底上圆角，快捷条 / 金额 / 日期备注 / 自带键盘
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(colors.panel)
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 10.dp),
        ) {
            // 快捷条：账户 / 项目 / 时间 / 对方 / 退款 / 更多
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorChip(
                    icon = Icons.Outlined.AccountBalanceWallet,
                    label = account.ifEmpty { "选择账户" },
                    active = account.isNotEmpty(),
                    onClick = { showAccountPicker = true },
                )
                if (ledger.projects.isNotEmpty()) {
                    EditorChip(
                        icon = Icons.Outlined.Folder,
                        label = ledger.projects.firstOrNull { it.id == projectId }?.name ?: "项目",
                        active = projectId.isNotEmpty(),
                        onClick = { showProjectPicker = true },
                    )
                }
                EditorChip(
                    icon = Icons.Outlined.Schedule,
                    label = time.ifEmpty { "时间" },
                    active = time.isNotEmpty(),
                    onClick = { showTimePicker = true },
                )
                EditorChip(
                    icon = Icons.Outlined.EditNote,
                    label = counterparty.ifEmpty { "对方" },
                    active = counterparty.isNotEmpty(),
                    onClick = { showDetails = true },
                )
                if (existing != null && (canLinkRefund || linkedEntry != null || isRefundRow)) {
                    EditorChip(
                        icon = Icons.Outlined.SwapHoriz,
                        label = if (linkedEntry != null) "已关联退款" else "退款关联",
                        active = linkedEntry != null,
                        onClick = {
                            if (onPickRefund != null) onPickRefund.invoke(existing) else showDetails = true
                        },
                    )
                }
                EditorChip(
                    icon = Icons.Outlined.Tune,
                    label = "更多",
                    active = false,
                    onClick = { showDetails = true },
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "¥",
                    fontSize = 24.sp,
                    color = if (amountText.isEmpty()) colors.ink3 else colors.ink2,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(end = 6.dp),
                )
                Text(
                    text = formatAmountDisplay(amountText),
                    style = MoneyStyle.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold),
                    color = if (amountText.isEmpty()) colors.ink3 else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (belowRefund) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "这笔已经退了 ${Fmt.yuan(refundedFloor)}，金额不能比它小；先解开退款关联再改",
                    fontSize = 11.sp,
                    color = colors.danger,
                )
            }
            Spacer(Modifier.height(6.dp))
            Hairline()
            Spacer(Modifier.height(8.dp))

            // 日期 + 备注：点日期选日子，点备注去「补充信息」里改
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(colors.panel2)
                        .clickable { showDatePicker = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = colors.ink3,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = dateLabel,
                        fontSize = 12.5.sp,
                        color = colors.ink,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptics(Haptic.Tap)
                            showDetails = true
                        }
                        .padding(vertical = 6.dp),
                ) {
                    Text(
                        text = note.ifBlank { "点击填写备注" },
                        fontSize = 13.5.sp,
                        color = if (note.isBlank()) colors.ink3 else colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (time.isNotBlank()) {
                    Icon(
                        Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = colors.ink3,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(time, fontSize = 12.sp, color = colors.ink3, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.panel2)
                        .clickable {
                            haptics(Haptic.Tap)
                            showDetails = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Tune,
                        contentDescription = "补充信息",
                        tint = colors.ink2,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            // 快速填金额：10 / 20 / 50 / 100 元，少按几下
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(1000L, 2000L, 5000L, 10000L).forEach { cents ->
                    QuickAmountChip(
                        text = "¥${Fmt.compact(cents)}",
                        active = amount == cents,
                        onClick = { amountText = Fmt.editYuan(cents) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            EditorKeypad(
                canSave = canSave,
                onDigit = { pressDigit(it) },
                onDot = { pressDot() },
                onBackspace = { amountText = amountText.dropLast(1) },
                onClear = { amountText = "" },
                onDone = { submit() },
            )
        }
        // 底部手势条：面板下面垫一条，免得键盘贴着导航条
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }

    // 补充信息：对方 / 备注 / 退款关联 / 来源 / 删除，都收进这张弹层里
    if (showDetails) {
        PotSheet(onDismiss = { showDetails = false }) {
            Text("补充信息", style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                FieldLabel("对方 / 商家")
                PlainField(
                    value = counterparty,
                    placeholder = "比如 瑞幸咖啡",
                    onValueChange = { counterparty = it },
                )
                Spacer(Modifier.height(14.dp))
                FieldLabel("备注")
                PlainField(
                    value = note,
                    placeholder = "写点什么",
                    onValueChange = { note = it },
                )
                if (existing != null) {
                    // 退款配对：支出看「退回来的那笔」，退款行看「原来是哪笔消费」
                    if (canLinkRefund || linkedEntry != null || existing.refundedAmount > 0 || isRefundRow) {
                        Spacer(Modifier.height(20.dp))
                        RefundLinkCard(
                            entry = existing,
                            linked = linkedEntry,
                            isRefundRow = isRefundRow,
                            onOpen = {
                                showDetails = false
                                linkedEntry?.let { onOpenEntry?.invoke(it) }
                            },
                            onLink = {
                                showDetails = false
                                onPickRefund?.invoke(existing)
                            },
                            onUnlink = if (linkedEntry != null && onUnlinkRefund != null) {
                                { onUnlinkRefund.invoke(existing.id) }
                            } else {
                                null
                            },
                            // 有退款金额却找不到那笔退款：给一条清掉的路
                            onClear = if (
                                linkedEntry == null &&
                                existing.refundedAmount > 0 &&
                                onClearRefund != null
                            ) {
                                {
                                    showDetails = false
                                    confirmClearRefund = true
                                }
                            } else {
                                null
                            },
                            linkEnabled = onPickRefund != null,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    MetaCard(existing)
                    Spacer(Modifier.height(14.dp))
                    PotPillButton(
                        text = "删除这笔",
                        icon = Icons.Outlined.DeleteOutline,
                        tone = PillTone.Danger,
                        fullWidth = true,
                        onClick = {
                            showDetails = false
                            onDelete(existing)
                            onDismiss()
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "完成",
                icon = Icons.Outlined.Check,
                onClick = { showDetails = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val clearTarget = existing
    if (confirmClearRefund && clearTarget != null && onClearRefund != null) {
        PotConfirmSheet(
            title = "清除退款标记？",
            body = "这笔对应的退款记录已经不在了，没办法还原成一条独立的退款。" +
                "清除之后这笔按全额 ${Fmt.yuan(clearTarget.amount)} 计入支出，" +
                "之前的 ${Fmt.yuan(clearTarget.refundedAmount)} 不再扣减。",
            confirmText = "清除",
            onDismiss = { confirmClearRefund = false },
            onConfirm = {
                onClearRefund.invoke(clearTarget.id)
                confirmClearRefund = false
            },
        )
    }

    if (showCategoryPicker) {
        CategoryPickerDialog(
            ledger = ledger,
            kind = kind,
            selected = category,
            onDismiss = { showCategoryPicker = false },
            onPick = {
                category = it
                openGroup = ""
                showCategoryPicker = false
            },
            onAddCategory = onAddCategory,
        )
    }

    if (showAccountPicker) {
        AccountPickerDialog(
            options = accountCandidates,
            selected = account,
            onDismiss = { showAccountPicker = false },
            onPick = {
                account = it
                showAccountPicker = false
            },
        )
    }

    if (showProjectPicker) {
        ProjectPickerSheet(
            projects = ledger.projects,
            selectedId = projectId,
            onDismiss = { showProjectPicker = false },
            onPick = { projectId = it; showProjectPicker = false },
        )
    }

    if (showTimePicker) {
        TimePickerSheet(
            initial = time,
            onDismiss = { showTimePicker = false },
            onPick = {
                time = it
                showTimePicker = false
            },
        )
    }

    if (showDatePicker) {
        DatePickerSheet(
            value = date,
            onDismiss = { showDatePicker = false },
            onPick = {
                date = it
                showDatePicker = false
            },
        )
    }
}

/** 圆钮：关闭、返回、搜索共用，白底发丝线圆片；搜索那颗跟分类圆片一样大（50dp）。 */
@Composable
private fun EditorRoundButton(
    icon: ImageVector,
    hint: String,
    onClick: () -> Unit,
    size: Dp = 38.dp,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.panel)
            .border(0.5.dp, colors.lineStrong, CircleShape)
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = hint,
            tint = colors.ink2,
            modifier = Modifier.size(size * 0.46f),
        )
    }
}

/** 顶级分类：圆形图标 + 名字，正在看的那组用墨黑实心圆标出来。 */
@Composable
private fun RootCategoryItem(
    def: CategoryDef,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Column(
        modifier = Modifier
            .width(62.dp)
            // 点下去只给震动反馈，不铺一层灰色水波遮罩（会像个莫名其妙的圆角方块）
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(if (active) colors.ink else colors.panel)
                .border(
                    0.5.dp,
                    if (active) Color.Transparent else colors.lineStrong,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val iconKey = def.effectiveIcon()
            if (categoryIcon(iconKey) != null) {
                CategoryGlyph(
                    key = iconKey,
                    size = 22.dp,
                    tint = if (active) colors.onBrand else colors.ink2,
                )
            } else {
                // 没配图标（或名字猜不出图标）的分类退回首字，别留一个空圈
                Text(
                    text = def.name.take(1),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (active) colors.onBrand else colors.ink2,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = def.name,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = if (active) colors.ink else colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 快捷条上的一颗小胶囊：账户、项目、时间、退款…… */
@Composable
private fun EditorChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) colors.panel else colors.panel2)
            .then(if (active) Modifier.border(0.5.dp, colors.lineStrong, shape) else Modifier)
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) colors.ink else colors.ink3,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = if (active) colors.ink else colors.ink2,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/** 快捷金额小胶囊（10 / 20 / 50 / 100 元）。 */
@Composable
private fun QuickAmountChip(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) colors.ink else colors.panel2)
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = if (active) colors.onBrand else colors.ink2,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

private val PadKeyHeight = 46.dp
private val PadGap = 7.dp

/** 自带数字键盘：左边 3 列（1-9、.、0、退格），右边一列清空 + 整高的「完成」。 */
@Composable
private fun EditorKeypad(
    canSave: Boolean,
    onDigit: (String) -> Unit,
    onDot: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "⌫"),
    )
    Row(
        modifier = Modifier.fillMaxWidth().height(PadKeyHeight * 4 + PadGap * 3),
        horizontalArrangement = Arrangement.spacedBy(PadGap),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(PadGap),
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PadGap),
                ) {
                    row.forEach { key ->
                        PadKey(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptics(Haptic.Tap)
                                when (key) {
                                    "." -> onDot()
                                    "⌫" -> onBackspace()
                                    else -> onDigit(key)
                                }
                            },
                        ) {
                            if (key == "⌫") {
                                Icon(
                                    Icons.Outlined.Backspace,
                                    contentDescription = "退格",
                                    tint = colors.ink2,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Text(
                                    text = key,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.ink,
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier.width(84.dp),
            verticalArrangement = Arrangement.spacedBy(PadGap),
        ) {
            PadKey(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    haptics(Haptic.Tap)
                    onClear()
                },
            ) {
                Text("清空", fontSize = 13.sp, color = colors.ink2, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (canSave) colors.ink else colors.panel2)
                    .clickable(enabled = canSave) {
                        if (canSave) haptics(Haptic.Confirm)
                        onDone()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "完成",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canSave) colors.onBrand else colors.ink3,
                )
            }
        }
    }
}

@Composable
private fun PadKey(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalPotColors.current
    Box(
        modifier = modifier
            .height(PadKeyHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.panel2)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 输入中的金额（1234.5）→ 展示用的字串（1,234.5）；空串按 0.00 展示。 */
private fun formatAmountDisplay(raw: String): String {
    if (raw.isEmpty()) return "0.00"
    val dot = raw.indexOf('.')
    val intRaw = if (dot >= 0) raw.substring(0, dot) else raw
    val frac = if (dot >= 0) raw.substring(dot + 1) else null
    val intClean = intRaw.trimStart('0').ifEmpty { "0" }
    val grouped = buildString {
        intClean.forEachIndexed { index, ch ->
            if (index > 0 && (intClean.length - index) % 3 == 0) append(',')
            append(ch)
        }
    }
    return if (frac == null) grouped else "$grouped.$frac"
}

/** 分类树按收支过滤：转账看全部，其余只看本类或通用分类。面板和搜索弹层共用。 */
private fun categoryTreeFor(ledger: Ledger, kind: String): List<Pair<CategoryDef, List<CategoryDef>>> =
    ledger.categoryTree()
        .filter { (group, _) -> kind == Kind.TRANSFER || group.kind.isEmpty() || group.kind == kind }
        .map { (group, children) ->
            group to children.filter { child -> kind == Kind.TRANSFER || child.kind.isEmpty() || child.kind == kind }
        }

/**
 * 选日期。
 *
 * 编辑页和 AI 的确认页共用同一张表：日期这种字段必须是同一种交互，
 * 不然用户在两处看到两种日历，会以为其中一处不生效。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun DatePickerSheet(
    value: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = Fmt.epochMillis(value.ifBlank { Fmt.today() }),
    )
    val colors = LocalPotColors.current
    PotSheet(onDismiss = onDismiss) {
        Text("选择日期", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(6.dp))
        DatePicker(
            state = pickerState,
            title = null,
            headline = null,
            showModeToggle = false,
            colors = DatePickerDefaults.colors(containerColor = colors.panel),
        )
        SheetActions(
            confirmText = "确定",
            danger = false,
            onConfirm = {
                pickerState.selectedDateMillis?.let { onPick(Fmt.fromEpochMillis(it)) }
            },
            onCancel = onDismiss,
        )
    }
}

/** 右上角的保存。金额没填时是灰的，按不动。 */
@Composable
internal fun SaveChip(enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) colors.ink else colors.panel2)
            .clickable(enabled = enabled) {
                haptics(Haptic.Confirm)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = "保存",
            color = if (enabled) colors.onBrand else colors.ink3,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/**
 * 「这笔钱退回来了」/「这笔钱退的是哪一单」。
 *
 * 支出行看的是它对应的那条退款：标题、日期、金额都在，点一下跳到退款那条；
 * 还没配上的给一个入口，从候选里挑。退款行反过来指向原消费。
 * 关联错了能当场解开，不用去翻列表。
 */
@Composable
private fun RefundLinkCard(
    entry: Entry,
    linked: Entry?,
    isRefundRow: Boolean,
    onOpen: () -> Unit,
    onLink: () -> Unit,
    onUnlink: (() -> Unit)?,
    onClear: (() -> Unit)?,
    linkEnabled: Boolean,
) {
    val colors = LocalPotColors.current
    FieldLabel("退款关联")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel2),
    ) {
        if (linked != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isRefundRow) "退款自" else "退款记录",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = entryTitle(linked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = Fmt.dayLabel(linked.date) + if (linked.time.isBlank()) "" else " · ${linked.time}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        maxLines = 1,
                    )
                    // 分几次退的时候，卡片上这条是「最近一笔」，总额另说一句
                    if (!isRefundRow && entry.refundedAmount > linked.amount) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "累计已退 ${Fmt.yuan(entry.refundedAmount)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Amount(linked.amount, linked.kind, fontSize = 15)
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = colors.ink3,
                    modifier = Modifier.size(17.dp),
                )
            }
            if (onUnlink != null) {
                Hairline()
                PotPillButton(
                    text = "解除关联",
                    icon = Icons.Outlined.LinkOff,
                    tone = PillTone.Ghost,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                    onClick = onUnlink,
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = linkEnabled) { onLink() }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isRefundRow -> "这笔记账还没和对应那条配对"
                            entry.refundedAmount > 0 -> {
                                val at = if (entry.refundedAt.isBlank()) "" else " · 退款于 ${Fmt.shortDate(entry.refundedAt)}"
                                "已退 ${Fmt.yuan(entry.refundedAmount)}$at"
                            }
                            else -> "没有关联退款"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            isRefundRow -> "挑出它对应的是哪一条，两条就能互相跳"
                            // 有金额没来源：说清这笔的退款记录已经不在了，别让人以为还能点到对面
                            entry.refundedAmount > 0 ->
                                "对应的退款记录已经不在了，清除后这笔按全额 ${Fmt.yuan(entry.amount)} 计入"
                            else -> "这笔退过钱的话，挑一条退款记录来配对"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        maxLines = 2,
                    )
                }
                if (linkEnabled) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = colors.brand,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (onClear != null) {
                Hairline()
                PotPillButton(
                    text = "清除退款标记",
                    icon = Icons.Outlined.LinkOff,
                    tone = PillTone.Danger,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                    onClick = onClear,
                )
            }
        }
    }
}

/** 一条账目的显示名，和列表行用的是同一套回退顺序。 */
private fun entryTitle(entry: Entry): String = entry.counterparty.ifEmpty {
    entry.note.ifEmpty { entry.category.ifEmpty { "未命名" } }
}

/**
 * 「这条的来历」：来源、具体时间、退款、交易单号、记录时间。
 * 这些都是表单改不了、但看账时想知道的信息，集中放在删除按钮上面。
 */
@Composable
private fun MetaCard(entry: Entry) {
    val colors = LocalPotColors.current
    val rows = buildList {
        add("时间" to if (entry.time.isBlank()) "未记录具体时间" else entry.time)
        add("来源" to sourceLabel(entry.source))
        // 退款金额和日期归上面那张「退款关联」卡管，这里不重复
        val status = when {
            entry.archived -> "已收起，列表和合计里都不算"
            entry.excluded && entry.kind == Kind.EXPENSE -> "退款记录，不计入合计"
            entry.excluded -> "不计入合计"
            else -> ""
        }
        if (status.isNotEmpty()) add("状态" to status)
        if (entry.externalId.isNotBlank()) add("单号" to entry.externalId)
        if (entry.createdAt.isNotBlank()) add("记录于" to Fmt.stampLabel(entry.createdAt))
    }

    FieldLabel("这条的来历")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel2)
            .padding(horizontal = 14.dp, vertical = 2.dp),
    ) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) Hairline()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    modifier = Modifier.width(52.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink2,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    val colors = LocalPotColors.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = colors.ink3,
        modifier = Modifier.padding(bottom = 7.dp),
    )
}

/** 点开列表挑一项（账户、项目共用）：一行里只显示当前值，不铺一排 chip。 */
@Composable
private fun PickerField(
    value: String,
    placeholder: String,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel2)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = value.ifEmpty { placeholder },
            style = MaterialTheme.typography.bodyMedium,
            color = if (value.isEmpty()) colors.ink3 else colors.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = colors.ink3,
            modifier = Modifier.size(17.dp),
        )
    }
}

/** 账户列表：钱包里勾了「记账时可被选择」的在前，导入识别的账户名垫后。 */
@Composable
internal fun AccountPickerDialog(
    options: List<String>,
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(options, query) {
        val needle = query.trim()
        if (needle.isEmpty()) options else options.filter { it.contains(needle, ignoreCase = true) }
    }
    val canCreate = query.isNotBlank() && options.none { it.equals(query.trim(), ignoreCase = true) }

    PotSheet(onDismiss = onDismiss) {
        Text("选择账户", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth()) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索，或输入新账户名", color = colors.ink3, fontSize = 14.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.panel2,
                        unfocusedContainerColor = colors.panel2,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = colors.brand,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .height(300.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (canCreate) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.brandTint)
                                .clickable { onPick(query.trim()) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "使用「${query.trim()}」",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.brandInk,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    filtered.forEach { name ->
                        val active = name == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) colors.brandTint else Color.Transparent)
                                .clickable { onPick(name) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (active) colors.brandInk else colors.ink2,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (active) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = colors.brandInk,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    if (filtered.isEmpty() && !canCreate) {
                        Text(
                            "没有匹配的账户，上面的输入框里可以直接新建一个。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
}

/** 项目选择：项目名可以很长，一行一个，选中的打勾。 */
@Composable
internal fun ProjectPickerSheet(
    projects: List<Project>,
    selectedId: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    PotSheet(onDismiss = onDismiss) {
        Text("选择项目", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "项目只给账目分组，不影响合计。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            ProjectPickRow(
                name = "不归项目",
                subtitle = "这笔不算在任何项目里",
                icon = "dots",
                active = selectedId.isEmpty(),
                onClick = { onPick("") },
            )
            projects.filterNot { it.archived }.forEach { project ->
                Hairline()
                ProjectPickRow(
                    name = project.name,
                    subtitle = listOf(project.note, projectRange(project))
                        .filter { it.isNotBlank() }
                        .joinToString("  ·  "),
                    icon = project.icon.ifBlank { DEFAULT_PROJECT_ICON },
                    active = project.id == selectedId,
                    onClick = { onPick(project.id) },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ProjectPickRow(
    name: String,
    subtitle: String,
    icon: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) colors.brandTint else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryGlyph(icon, size = 17.dp, tint = if (active) colors.brandInk else colors.ink3)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) colors.brandInk else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (active) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = colors.brandInk,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** 项目的起止日期；只填了一头就写一头。 */
private fun projectRange(project: Project): String = when {
    project.startDate.isNotBlank() && project.endDate.isNotBlank() ->
        "${Fmt.shortDate(project.startDate)} – ${Fmt.shortDate(project.endDate)}"
    project.startDate.isNotBlank() -> "${Fmt.shortDate(project.startDate)} 起"
    project.endDate.isNotBlank() -> "到 ${Fmt.shortDate(project.endDate)}"
    else -> ""
}

@Composable
private fun PlainField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = colors.ink3, fontSize = 15.sp) },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.panel2,
            unfocusedContainerColor = colors.panel2,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = colors.ink,
            unfocusedTextColor = colors.ink,
            cursorColor = colors.brand,
        ),
    )
}

/**
 * 分类弹层里的一屏：顶级分类、某一组、或者搜索结果。
 *
 * `key` 只看屏，不看内容——在搜索框里打字会一直换结果，但屏还是那一屏，
 * 不该整块重新做一次过渡动画。
 */
private data class CategoryStage(
    val key: String,
    val group: CategoryDef?,
    val tiles: List<Pair<CategoryDef, String>>,
    val searching: Boolean,
)

/**
 * 分类选择：网格平铺，先只看顶级分类，进组之后才是子分类。
 *
 * 之前是一棵树：一行一个名字，分类一多就得一路滑，一屏还看不到几个。
 * 现在 4 列铺格子，顶上只放顶级分类；点到有子分类的那格就换成这一组的子分类，
 * 第一格是「整个」——不挑子分类就点它。
 * 搜索时不分层，分组和子分类混在一起平铺，靠下面那行小字标出属于哪一组。
 *
 * 面板高度是算好的固定值：内容多少、键盘起落都不再影响它。
 * 之前高度跟着内容走，点一下输入框整块面板窜到全屏、打一个字又缩回半屏。
 *
 * 进组和退出组走一次横向滑动的过渡：进组内容从右边来、旧内容往左走；
 * 退组反过来。不然一格点下去整片分类瞬间换掉，眼睛跟不上变了什么。
 */
@Composable
fun CategoryPickerDialog(
    ledger: Ledger,
    kind: String,
    selected: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onAddCategory: ((String) -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    var query by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    // 进到了哪一组；null 表示还停在顶级分类那一屏
    var openGroup by remember { mutableStateOf<String?>(null) }
    val needle = query.trim()

    val tree = remember(ledger.categories, kind) {
        ledger.categoryTree()
            .filter { (group, _) -> kind == Kind.TRANSFER || group.kind.isEmpty() || group.kind == kind }
            .map { (group, children) ->
                group to children.filter { child ->
                    kind == Kind.TRANSFER || child.kind.isEmpty() || child.kind == kind
                }
            }
    }
    val current = tree.firstOrNull { (group, _) -> group.name == openGroup }
    val searching = needle.isNotEmpty()

    // 每一格：分类本身 + 副标题。子分类在搜索里标出所属分组，进组后第一格是「整个」。
    val stage: CategoryStage = when {
        searching -> CategoryStage(
            key = "search",
            group = null,
            searching = true,
            tiles = buildList {
                tree.forEach { (group, children) ->
                    if (group.name.contains(needle)) add(group to "")
                    children
                        .filter { it.name.contains(needle) || group.name.contains(needle) }
                        .forEach { add(it to group.name) }
                }
            },
        )
        current != null -> CategoryStage(
            key = current.first.path,
            group = current.first,
            searching = false,
            tiles = listOf(current.first to "整个") + current.second.map { it to "" },
        )
        else -> CategoryStage(
            key = "root",
            group = null,
            searching = false,
            tiles = tree.map { it.first to "" },
        )
    }
    val tiles = stage.tiles

    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val ime = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    // 有键盘时铺满键盘上方，没有键盘时占屏幕三分之二。两个值都只跟屏幕和键盘有关，
    // 跟命中了多少条无关，所以打字过程中面板不会忽高忽低。
    val panelHeight = if (ime > 0.dp) {
        (screenHeight - ime - 44.dp).coerceAtLeast(300.dp)
    } else {
        screenHeight * 0.66f
    }

    PotSheet(onDismiss = onDismiss, height = panelHeight) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("选择分类", style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    searching -> "${tiles.size} 个结果"
                    current != null -> "${current.second.size} 个子分类"
                    else -> "${tree.size} 个分类"
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
            )
        }
        Spacer(Modifier.height(12.dp))
        InlineField(
            value = query,
            onValueChange = {
                query = it
                // 一开始搜就退回顶级那一屏，不然清空关键词后会莫名其妙停在上次那组里
                if (it.isNotEmpty()) openGroup = null
            },
            placeholder = "搜索分类",
            leadingIcon = Icons.Outlined.Search,
            modifier = Modifier.fillMaxWidth(),
        )

        if (onAddCategory != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InlineField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "新建分类",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                PrimaryButton(
                    text = "添加",
                    icon = Icons.Outlined.Add,
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.height(46.dp),
                    onClick = {
                        val name = newName.trim()
                        onAddCategory(name)
                        onPick(name)
                    },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        // 换屏（进组 / 退组 / 开始搜索）时滑一次，同一屏里换内容不动
        AnimatedContent(
            targetState = stage,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentKey = { it.key },
            transitionSpec = {
                val forward = targetState.group != null && initialState.group == null
                val backward = targetState.group == null && initialState.group != null
                when {
                    // 进组：新的一屏从右边进来，旧的往左让开
                    forward -> (
                        slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } +
                            fadeIn(tween(180))
                        ) togetherWith (
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeOut(tween(120))
                        )
                    // 退组：反过来
                    backward -> (
                        slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } +
                            fadeIn(tween(180))
                        ) togetherWith (
                        slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 6 } +
                            fadeOut(tween(120))
                        )
                    else -> fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                }
            },
            label = "categoryStage",
        ) { shown ->
            if (shown.tiles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (shown.searching) "没有叫「$needle」的分类" else "还没有分类",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink3,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 4.dp),
                ) {
                    // 进组之后顶上给一条返回，别让人只能靠系统返回键
                    if (shown.group != null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            GroupHeader(
                                group = shown.group,
                                onBack = { openGroup = null },
                            )
                        }
                    }
                    items(shown.tiles, key = { it.first.path }) { (def, note) ->
                        val children = tree.firstOrNull { it.first.path == def.path }?.second
                        CategoryTile(
                            def = def,
                            note = note,
                            active = selected == def.path,
                            // 点带子分类的那格是「进去看看」，不是选中；
                            // 里面的第一格「整个」才是用它自己
                            onClick = {
                                if (!shown.searching && note.isEmpty() && !children.isNullOrEmpty()) {
                                    openGroup = def.name
                                } else {
                                    onPick(def.path)
                                }
                            },
                        )
                    }
                }
            }
        }

        // 在子分类里按返回，退回到顶级那一屏，而不是把整个弹层关掉
        BackHandler(enabled = openGroup != null) { openGroup = null }
    }
}

/** 进组后的那行：返回 + 组名。子分类数量在右上角，这里不再重复。 */
@Composable
private fun GroupHeader(group: CategoryDef, onBack: () -> Unit) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.panel2)
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "返回顶级分类",
                tint = colors.ink2,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(9.dp))
        CategoryGlyph(key = group.effectiveIcon(), size = 16.dp, tint = colors.brand)
        Spacer(Modifier.width(6.dp))
        Text(
            group.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 网格里的一格：墨黑或瓷井色圆角图标片 + 名字（+ 一行小字）。
 * 分类选择弹层和记一笔页的子分类面板共用，选中态是墨黑实心片。
 */
@Composable
private fun CategoryTile(
    def: CategoryDef,
    note: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val tight = PlatformTextStyle(includeFontPadding = false)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 同样不要水波遮罩：选中靠图标片变墨黑就够了
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(vertical = 5.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) colors.ink else colors.panel2),
            contentAlignment = Alignment.Center,
        ) {
            val iconKey = def.effectiveIcon()
            if (categoryIcon(iconKey) != null) {
                CategoryGlyph(
                    key = iconKey,
                    size = 19.dp,
                    tint = if (active) colors.onBrand else colors.ink2,
                )
            } else {
                Text(
                    text = def.name.take(1),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (active) colors.onBrand else colors.ink2,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = def.name,
            style = TextStyle(
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                platformStyle = tight,
            ),
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (note.isNotEmpty()) {
            Text(
                text = note,
                style = TextStyle(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    platformStyle = tight,
                ),
                color = if (active) colors.ink2 else colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 具体时间：24 小时表盘。
 *
 * 手工记账大多数时候只记到天，所以默认不填；从账单导进来的带着分钟，
 * 编辑时点开这个入口能改，也能「不记时间」清掉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerSheet(
    initial: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    val parts = initial.split(":")
    val state = rememberTimePickerState(
        initialHour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 12,
        initialMinute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0,
        is24Hour = true,
    )
    PotSheet(onDismiss = onDismiss) {
        Text("具体时间", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(2.dp))
        Text(
            "只影响显示顺序，不影响按天汇总。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = colors.panel2,
                    selectorColor = colors.brand,
                    containerColor = colors.panel,
                ),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PotPillButton(
                text = "不记时间",
                icon = Icons.Outlined.Schedule,
                tone = PillTone.Ghost,
                onClick = { onPick("") },
            )
            Spacer(Modifier.weight(1f))
        }
        SheetActions(
            confirmText = "确定",
            enabled = true,
            danger = false,
            onConfirm = { onPick(String.format("%02d:%02d", state.hour, state.minute)) },
            onCancel = onDismiss,
        )
    }
}
