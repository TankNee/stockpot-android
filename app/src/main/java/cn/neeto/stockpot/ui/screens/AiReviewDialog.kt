package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.AiEdit
import cn.neeto.stockpot.core.ai.AiEdits
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.SheetField
import cn.neeto.stockpot.ui.theme.LocalPotColors

/**
 * 确认页：AI 改完账之后摆给人看的一页。
 *
 * 为什么不是「改完给个撤销」：撤销只能事后反悔，而且一旦它改错了三处，
 * 用户得先看懂改了什么才能撤。摆在这儿的是**改之前 / 改之后**的对照，
 * 可以逐条改、逐条丢，点「应用」才真的写进账本。
 */
@Composable
fun AiReviewOverlay(
    ledger: Ledger,
    edits: List<AiEdit>,
    onUpdate: (AiEdit) -> Unit,
    onRemove: (String) -> Unit,
    onApply: () -> Unit,
    onReject: () -> Unit,
    onDismiss: () -> Unit,
    /** 分类选择器里「新建」走的是外层那条路：直接写账本，和编辑页一致 */
    onAddCategory: (String) -> Unit = {},
) {
    val colors = LocalPotColors.current
    var editing by remember { mutableStateOf<AiEdit?>(null) }
    val noRipple = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()

    // 不用 Dialog：Dialog 的窗口画不到状态栏后面，顶上会留一条灰带。
    // 直接在当前这棵树上压一层，状态栏、手势条都能自己接管
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding(),
    ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("确认改动", style = MaterialTheme.typography.titleLarge, color = colors.ink)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "AI 准备了 ${edits.size} 处改动，账本还没动。过一眼，不对就改或丢掉。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                    )
                }
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(interactionSource = noRipple, indication = null) {
                            haptics(Haptic.Tap)
                            onDismiss()
                        },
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

            if (edits.isEmpty()) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        "没有待确认的改动了。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink3,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // key 带上位置：万一某份老存档里还有重复 id，也不能把整页崩掉
                    itemsIndexed(edits, key = { index, edit -> "${edit.id}@$index" }) { _, edit ->
                        EditCard(
                            ledger = ledger,
                            edit = edit,
                            onEdit = { editing = edit },
                            onRemove = { onRemove(edit.id) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    PotPillButton(
                        text = "全部放弃",
                        icon = Icons.Filled.Close,
                        onClick = onReject,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(Modifier.weight(1f)) {
                    PotPillButton(
                        text = if (edits.isEmpty()) "关闭" else "应用 ${edits.size} 处",
                        icon = Icons.Outlined.Edit,
                        onClick = {
                            // 应用是「落定」的动作，给一下沉的
                            haptics(Haptic.Confirm)
                            if (edits.isEmpty()) onDismiss() else onApply()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
    }

    val target = editing
    if (target != null) {
        EditFieldsSheet(
            ledger = ledger,
            edit = target,
            onDismiss = { editing = null },
            onSave = { next ->
                onUpdate(next)
                editing = null
            },
            onAddCategory = onAddCategory,
        )
    }
}

@Composable
private fun EditCard(
    ledger: Ledger,
    edit: AiEdit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val before = remember(ledger, edit) { AiEdits.before(ledger, edit) }
    val after = remember(ledger, edit) { AiEdits.after(ledger, edit) }
    val danger = edit.isDelete

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel)
            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = AiEdits.actionLabel(edit.action),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (danger) colors.danger else colors.brandInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (danger) colors.danger.copy(alpha = 0.12f)
                        else colors.brand.copy(alpha = 0.14f),
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${edit.title} · ${AiEdits.entityLabel(edit.entity)}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = before,
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
            lineHeight = 19.sp,
        )
        if (!edit.isDelete) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = after,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                lineHeight = 21.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 退款配对改的是两条记录的关系，没有单字段可填，就别给一个点开是空的表单
            if (AiEdits.fieldsFor(edit.entity).isNotEmpty()) {
                Text(
                    text = "改一下",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.brandInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptics(Haptic.Tap)
                            onEdit()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Text(
                text = "不要这处",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink3,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        haptics(Haptic.Tap)
                        onRemove()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * 改一处的字段表单。
 *
 * 关键点：**字段不能是一个纯输入框**。分类、账户、项目、日期在编辑页里都有自己的选择器
 * （分类还带图标和新建），在这里退化成打字，用户既不知道该打什么，也打不进一个合法值。
 * 所以这一层只负责「调用外层的选择器」，选完把值写回字段。
 */
@Composable
private fun EditFieldsSheet(
    ledger: Ledger,
    edit: AiEdit,
    onDismiss: () -> Unit,
    onSave: (AiEdit) -> Unit,
    onAddCategory: (String) -> Unit = {},
) {
    val colors = LocalPotColors.current
    val specs = AiEdits.fieldsFor(edit.entity)
    var draft by remember(edit.id) { mutableStateOf(edit.fields) }
    // 正在用哪个选择器；空串表示没开
    var picking by remember(edit.id) { mutableStateOf("") }

    PotSheet(onDismiss = onDismiss) {
        Text("改这处", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "${AiEdits.actionLabel(edit.action)}${AiEdits.entityLabel(edit.entity)} · ${edit.title}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(12.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .height(380.dp),
        ) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(specs, key = { _, spec -> spec.key }) { _, spec ->
                    when {
                        // 这四个字段一律走选择器，不给人打字的机会
                        spec.key in setOf("date", "category", "account", "project") -> PickerField(
                            label = spec.label,
                            value = draft[spec.key].orEmpty(),
                            placeholder = spec.hint,
                            onClick = { picking = spec.key },
                        )

                        spec.key == "kind" -> KindPicker(
                            entity = edit.entity,
                            value = draft[spec.key].orEmpty(),
                            onChange = { draft = draft + (spec.key to it) },
                        )

                        else -> SheetField(
                            label = spec.label,
                            value = draft[spec.key].orEmpty(),
                            placeholder = spec.hint,
                            onValueChange = { draft = draft + (spec.key to it) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            PotPillButton(
                text = "保存",
                icon = Icons.Outlined.Edit,
                onClick = { onSave(edit.copy(fields = draft)) },
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    when (picking) {
        "date" -> DatePickerSheet(
            value = draft["date"].orEmpty(),
            onDismiss = { picking = "" },
            onPick = { picked ->
                draft = draft + ("date" to picked)
                picking = ""
            },
        )

        "category" -> CategoryPickerDialog(
            ledger = ledger,
            // 收入那笔要给收入的分类树；规则不分收支，用 TRANSFER 让它把整棵树都列出来
            kind = when (edit.entity) {
                AiEdits.ENTITY_RULE -> Kind.TRANSFER
                else -> draft["kind"].orEmpty().ifBlank { Kind.EXPENSE }
            },
            selected = draft["category"].orEmpty(),
            onDismiss = { picking = "" },
            onPick = { path ->
                draft = draft + ("category" to path)
                picking = ""
            },
            onAddCategory = { name ->
                // 新建分类和编辑页一样：先落账本，再把它选上
                onAddCategory(name)
                draft = draft + ("category" to name)
                picking = ""
            },
        )

        "account" -> AccountPickerDialog(
            options = ledger.wallets.map { it.name }.distinct().sorted(),
            selected = draft["account"].orEmpty(),
            onDismiss = { picking = "" },
            onPick = { name ->
                draft = draft + ("account" to name)
                picking = ""
            },
        )

        "project" -> ProjectPickerSheet(
            projects = ledger.projects,
            selectedId = AiEdits.projectIdOf(ledger, draft["project"].orEmpty()).orEmpty(),
            onDismiss = { picking = "" },
            onPick = { id ->
                val name = ledger.projects.firstOrNull { it.id == id }?.name.orEmpty()
                draft = draft + ("project" to name)
                picking = ""
            },
        )
    }
}

/** 只读的一行：点开去选，不在这儿打字 */
@Composable
private fun PickerField(
    label: String,
    value: String,
    placeholder: String,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.panel2)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value.replace("/", " · ").ifBlank { placeholder },
                fontSize = 14.sp,
                color = if (value.isBlank()) colors.ink3 else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = colors.ink3,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** 类型：账目三选一，账户是一串账户种类，都做成胶囊 */
@Composable
private fun KindPicker(entity: String, value: String, onChange: (String) -> Unit) {
    val colors = LocalPotColors.current
    val choices = if (entity == AiEdits.ENTITY_WALLET) {
        listOf(
            "debit" to "储蓄卡", "credit" to "信用卡", "cash" to "现金", "investment" to "投资",
            "fund" to "基金", "insurance" to "保险", "lending" to "借出", "deposit" to "押金",
            "pension" to "养老", "provident" to "公积金", "medical" to "医保", "other" to "其他",
        )
    } else if (entity == AiEdits.ENTITY_CATEGORY) {
        // 分类只有收支两种，外加「都行」
        listOf(Kind.EXPENSE to "支出", Kind.INCOME to "收入", "" to "都行")
    } else {
        listOf(
            Kind.EXPENSE to "支出", Kind.INCOME to "收入", Kind.TRANSFER to "转账",
        )
    }
    Column {
        Text("类型", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            choices.forEach { (key, label) ->
                val active = key == value
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    color = if (active) colors.brandInk else colors.ink3,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) colors.brandTint else colors.panel2)
                        .clickable { onChange(key) }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                )
            }
        }
    }
}

