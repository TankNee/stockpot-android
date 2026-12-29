package cn.neeto.stockpot.ui.components.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.Block
import cn.neeto.stockpot.core.ai.ImportTools
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.PillTone
import cn.neeto.stockpot.ui.components.PrimaryButton
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle

/**
 * 对话里的「整理好的导入预览」卡片。
 *
 * 它是 AI 与账本之间那道闸门：上面看得到文件、笔数、收支合计、列映射和样例，
 * 点「导入」才真的写进账本（走设置页导入同一套引擎）。导入后卡片原地翻成结果，
 * 不许诺、不静默——导入了几笔、跳过了几笔重复，都写在这张卡上。
 */
@Composable
fun AiImportCard(
    block: Block.Import,
    onImport: (String) -> Unit,
    onDismiss: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(20.dp)

    // 已经被后来的一版替换、或者用户放弃了：只留一行淡的说明，不再占版面
    if (block.superseded || block.dismissed) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.panel2)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.ReceiptLong,
                contentDescription = null,
                tint = colors.ink3,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    block.fileName,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (block.superseded) "这份预览已被新的整理替换" else "已放弃导入，账本没有改动",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
        }
        return
    }

    val fresh = (block.rows - block.duplicates).coerceAtLeast(0)
    var showAllMapping by rememberSaveable(block.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.panel)
            .border(1.dp, colors.line, shape),
    ) {
        /* ---------------- 文件与状态 ---------------- */
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 13.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.brandTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = colors.brandInk,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    block.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        block.imported -> "${ImportTools.sourceName(block.source)} · 已写进账本"
                        block.importing -> "正在写入账本…"
                        block.error.isNotBlank() -> "导入没成功，可以再试一次"
                        else -> "${ImportTools.sourceName(block.source)} · AI 整理，等你确认"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (block.error.isNotBlank() && !block.imported) colors.danger else colors.ink3,
                )
            }
            Spacer(Modifier.width(8.dp))
            ImportStatusPill(block)
        }

        Hairline(Modifier.padding(horizontal = 14.dp))

        /* ---------------- 三个数：可导入 / 重复 / 忽略 ---------------- */
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            ImportStat("可导入", "$fresh", colors.ink, Modifier.weight(1f))
            ImportStat(
                "重复",
                "${block.duplicates}",
                if (block.duplicates > 0) colors.ink2 else colors.ink3,
                Modifier.weight(1f),
            )
            ImportStat(
                "忽略",
                "${block.ignored}",
                if (block.ignored > 0) colors.ink2 else colors.ink3,
                Modifier.weight(1f),
            )
        }

        /* ---------------- 金额与日期范围 ---------------- */
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 13.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("支出合计", fontSize = 11.5.sp, color = colors.ink3)
                Spacer(Modifier.height(3.dp))
                Text(
                    Fmt.yuan(block.expense),
                    style = MoneyStyle.copy(fontSize = 16.sp),
                    color = if (block.expense > 0) colors.expense else colors.ink3,
                )
            }
            Column(Modifier.weight(1f)) {
                Text("收入合计", fontSize = 11.5.sp, color = colors.ink3)
                Spacer(Modifier.height(3.dp))
                Text(
                    Fmt.yuan(block.income),
                    style = MoneyStyle.copy(fontSize = 16.sp),
                    color = if (block.income > 0) colors.income else colors.ink3,
                )
            }
            Column(Modifier.weight(1.25f)) {
                Text("日期范围", fontSize = 11.5.sp, color = colors.ink3)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (block.firstDate.isEmpty()) "—" else "${Fmt.shortDate(block.firstDate)}–${Fmt.shortDate(block.lastDate)}",
                    style = MoneyStyle.copy(fontSize = 15.sp),
                    color = colors.ink,
                )
            }
        }

        /* ---------------- 列映射：用一行行小标签展示「哪列变成什么」 ---------------- */
        if (block.mapping.isNotEmpty()) {
            Hairline(Modifier.padding(horizontal = 14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("列映射", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
                    Spacer(Modifier.weight(1f))
                    if (block.mapping.size > MAPPING_PREVIEW) {
                        Text(
                            if (showAllMapping) "收起" else "全部 ${block.mapping.size} 项",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.brandInk,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    haptics(Haptic.Tap)
                                    showAllMapping = !showAllMapping
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                MappingTags(
                    notes = if (showAllMapping) block.mapping else block.mapping.take(MAPPING_PREVIEW),
                )
            }
        }

        /* ---------------- 样例 ---------------- */
        if (block.samples.isNotEmpty()) {
            Hairline(Modifier.padding(horizontal = 14.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text("先看几笔", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
                Spacer(Modifier.height(5.dp))
                block.samples.take(4).forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.date.let { if (it.length >= 10) it.take(5) + if (row.time.length >= 5) " ${row.time.take(5)}" else "" else it },
                            fontSize = 11.5.sp,
                            color = colors.ink3,
                            modifier = Modifier.width(if (row.time.isNotBlank()) 78.dp else 40.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                row.counterparty.ifEmpty { row.note.ifEmpty { row.category.ifEmpty { "—" } } },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (row.counterparty.isNotEmpty() && (row.note.isNotEmpty() || row.account.isNotEmpty())) {
                                Text(
                                    listOf(row.note, row.account).filter { it.isNotEmpty() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        val sign = when (row.kind) {
                            Kind.EXPENSE -> "-"
                            Kind.INCOME -> "+"
                            else -> ""
                        }
                        Text(
                            "$sign${Fmt.yuan(row.amount)}",
                            style = MoneyStyle.copy(fontSize = 13.sp),
                            color = when (row.kind) {
                                Kind.EXPENSE -> colors.expense
                                Kind.INCOME -> colors.income
                                else -> colors.ink2
                            },
                        )
                    }
                }
            }
        }

        if (block.ignored > 0 && !block.imported) {
            Text(
                "有 ${block.ignored} 行没读成账" +
                    if (block.ignoredSamples.isNotEmpty()) "（文件里第 ${block.ignoredSamples.take(5).joinToString("、")} 行附近）" else "" +
                    "，通常是合计行、日期或金额为空、或状态是交易关闭。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
                lineHeight = 16.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 10.dp),
            )
        }

        if (block.error.isNotBlank() && !block.imported) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.danger.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    block.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.danger,
                    lineHeight = 18.sp,
                )
            }
        }

        /* ---------------- 结果 / 操作 ---------------- */
        if (block.imported) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(colors.success.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(colors.success.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.success,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "已导入 ${block.added} 笔",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        buildString {
                            append(ImportTools.sourceName(block.source))
                            if (block.skippedDuplicates > 0) append(" · 跳过重复 ${block.skippedDuplicates}")
                            if (block.ignored > 0) append(" · 忽略 ${block.ignored}")
                            if (block.linkedRefunds > 0) append(" · 关联退款 ${block.linkedRefunds}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PotPillButton(
                    text = "放弃",
                    icon = Icons.Filled.Close,
                    tone = PillTone.Ghost,
                    enabled = !block.importing,
                    onClick = {
                        haptics(Haptic.Tap)
                        onDismiss(block.id)
                    },
                )
                Spacer(Modifier.weight(1f))
                if (block.importing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = colors.brand,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "正在写入账本…",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink2,
                        )
                    }
                } else {
                    PrimaryButton(
                        text = if (fresh > 0) "导入 $fresh 笔" else "没有新记录",
                        icon = Icons.Filled.Check,
                        enabled = fresh > 0,
                        onClick = {
                            haptics(Haptic.Confirm)
                            onImport(block.id)
                        },
                    )
                }
            }
            Text(
                "点导入后才会写进账本；重复的账会自动跳过，分类按账本规则自动归。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3.copy(alpha = 0.85f),
                lineHeight = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(top = 8.dp, bottom = 13.dp),
            )
        }
    }
}

private const val MAPPING_PREVIEW = 6

@Composable
private fun ImportStatusPill(block: Block.Import) {
    val colors = LocalPotColors.current
    val (label, fg, bg) = when {
        block.imported -> Triple("已导入", colors.success, colors.success.copy(alpha = 0.12f))
        block.importing -> Triple("导入中", colors.brandInk, colors.brandTint)
        block.error.isNotBlank() -> Triple("失败", colors.danger, colors.danger.copy(alpha = 0.10f))
        else -> Triple("待导入", colors.brandInk, colors.brandTint)
    }
    Text(
        label,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun ImportStat(label: String, value: String, tint: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, fontSize = 11.5.sp, color = colors.ink3)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MoneyStyle.copy(fontSize = 18.sp), color = tint)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MappingTags(notes: List<String>) {
    val colors = LocalPotColors.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        notes.forEach { note ->
            Text(
                note,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = colors.ink2,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.panel2)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
}

/**
 * 对话里留下的问答记录：AI 当时问了什么、用户选了什么。
 * 收在过程里会让人忘了自己答过什么，所以一直摆着，但做得很轻。
 */
@Composable
fun AiAskCard(block: Block.Ask) {
    val colors = LocalPotColors.current
    val unanswered = block.skipped || block.answers.isEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel2)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = colors.brandInk,
                modifier = Modifier.size(12.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "AI 问过你",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.weight(1f))
            if (unanswered) {
                Text("已跳过", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
            }
        }
        block.questions.forEach { q ->
            Column {
                Text(
                    q.question,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = colors.ink2,
                )
                Spacer(Modifier.height(3.dp))
                val picked = block.answers[q.id].orEmpty().filter { it.isNotBlank() }
                Text(
                    if (picked.isEmpty()) "没有回答" else picked.joinToString("、"),
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (picked.isEmpty()) FontWeight.Normal else FontWeight.Medium,
                    color = if (picked.isEmpty()) colors.ink3 else colors.ink,
                )
            }
        }
    }
}
