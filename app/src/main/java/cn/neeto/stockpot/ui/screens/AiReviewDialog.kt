package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.neeto.stockpot.core.ai.AiEdit
import cn.neeto.stockpot.core.ai.AiEdits
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.ui.components.PotPillButton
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
fun AiReviewDialog(
    ledger: Ledger,
    edits: List<AiEdit>,
    onUpdate: (AiEdit) -> Unit,
    onRemove: (String) -> Unit,
    onApply: () -> Unit,
    onReject: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalPotColors.current
    var editing by remember { mutableStateOf<AiEdit?>(null) }
    val noRipple = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // 铺到状态栏后面去：不然顶上那条会是半透明的灰，像没画完
            decorFitsSystemWindows = false,
        ),
    ) {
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
                    items(edits, key = { it.id }) { edit ->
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
                        onClick = { if (edits.isEmpty()) onDismiss() else onApply() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    val target = editing
    if (target != null) {
        EditFieldsSheet(
            edit = target,
            onDismiss = { editing = null },
            onSave = { next ->
                onUpdate(next)
                editing = null
            },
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
            Text(
                text = "改一下",
                style = MaterialTheme.typography.labelMedium,
                color = colors.brandInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onEdit() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Text(
                text = "不要这处",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink3,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onRemove() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** 改一处的字段表单：只画这个实体会用到的字段，金额一律按元 */
@Composable
private fun EditFieldsSheet(
    edit: AiEdit,
    onDismiss: () -> Unit,
    onSave: (AiEdit) -> Unit,
) {
    val colors = LocalPotColors.current
    val specs = AiEdits.fieldsFor(edit.entity)
    var draft by remember(edit.id) { mutableStateOf(edit.fields) }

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
                items(specs, key = { it.key }) { spec ->
                    SheetField(
                        label = spec.label,
                        value = draft[spec.key].orEmpty(),
                        placeholder = spec.hint,
                        onValueChange = { draft = draft + (spec.key to it) },
                    )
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
}
