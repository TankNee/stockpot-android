package cn.neeto.stockpot.ui.components.ai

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.ai.AskQuestion
import cn.neeto.stockpot.core.ai.PendingAsk
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * ask_user_question 的界面：底部弹出一张面板，AI 问、用户点。
 *
 * 设计取向：
 * - 选项做成整行的卡片，点一下就有明确的选中态，不用在手机上敲字；
 * - 只有一个问题时回答完就收起，不逼用户找「确定」；多个问题一起列出来，一屏答完；
 * - 「其他」永远留着——选项覆盖不到的真实情况，用户可以自己写一句；
 * - 不想答可以「跳过」或下滑收起，AI 会收到「跳过了」，不会卡在这里。
 */
@Composable
fun AiAskSheet(
    request: PendingAsk,
    onSubmit: (Map<String, List<String>>) -> Unit,
    onSkip: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    val picks = remember(request.id) { mutableStateMapOf<String, List<String>>() }
    val otherOn = remember(request.id) { mutableStateMapOf<String, Boolean>() }
    val otherText = remember(request.id) { mutableStateMapOf<String, String>() }

    fun answerOf(q: AskQuestion): List<String> {
        val out = ArrayList<String>()
        out += picks[q.id].orEmpty()
        if (otherOn[q.id] == true) {
            val typed = otherText[q.id].orEmpty().trim()
            if (typed.isNotEmpty()) out += typed
        }
        return out
    }

    val allAnswered = request.questions.all { answerOf(it).isNotEmpty() }
    val answeredCount = request.questions.count { answerOf(it).isNotEmpty() }

    fun submit() {
        if (!allAnswered) return
        haptics(Haptic.Confirm)
        onSubmit(request.questions.associate { it.id to answerOf(it) })
    }

    PotSheet(onDismiss = onSkip) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.brandTint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = colors.brandInk,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (request.questions.size == 1) "想跟你确认一下" else "有个地方拿不准，想问你 ${request.questions.size} 件事",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    if (request.questions.size == 1) "选一个最接近的，AI 接着往下做" else "选完点「继续」，AI 接着往下做",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            }
            Text(
                "跳过",
                fontSize = 13.sp,
                color = colors.ink3,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        haptics(Haptic.Tap)
                        onSkip()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            request.questions.forEachIndexed { index, q ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (q.header.isNotBlank()) {
                            Text(
                                q.header,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink3,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.panel2)
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (request.questions.size > 1) {
                            Text(
                                "${index + 1}/${request.questions.size}",
                                fontSize = 11.sp,
                                color = colors.ink3,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        if (q.multi) {
                            Text(
                                "可多选",
                                fontSize = 11.sp,
                                color = colors.ink3,
                            )
                        }
                    }
                    if (q.header.isNotBlank() || request.questions.size > 1 || q.multi) Spacer(Modifier.height(5.dp))
                    Text(
                        q.question,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.ink,
                        lineHeight = 22.sp,
                    )
                    Spacer(Modifier.height(9.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        q.options.forEach { opt ->
                            val selected = picks[q.id].orEmpty().contains(opt.label)
                            AskOptionRow(
                                label = opt.label,
                                description = opt.description,
                                selected = selected,
                                multi = q.multi,
                                onClick = {
                                    haptics(Haptic.Tap)
                                    val cur = picks[q.id].orEmpty()
                                    if (q.multi) {
                                        picks[q.id] = if (selected) cur - opt.label else cur + opt.label
                                    } else {
                                        picks[q.id] = listOf(opt.label)
                                        otherOn[q.id] = false
                                    }
                                },
                            )
                        }
                        if (q.allowOther) {
                            val on = otherOn[q.id] == true
                            AskOtherRow(
                                active = on,
                                onClick = {
                                    haptics(Haptic.Tap)
                                    val next = !on
                                    otherOn[q.id] = next
                                    if (next && !q.multi) picks[q.id] = emptyList()
                                    if (next) {
                                        scope.launch {
                                            delay(120)
                                            scroll.animateScrollTo(scroll.maxValue)
                                        }
                                    }
                                },
                            )
                            if (on) {
                                val value = otherText[q.id].orEmpty()
                                BasicTextField(
                                    value = value,
                                    onValueChange = { if (it.length <= 200) otherText[q.id] = it },
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink, lineHeight = 20.sp),
                                    cursorBrush = SolidColor(colors.brand),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    maxLines = 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 7.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(colors.panel)
                                        .border(1.dp, colors.lineStrong, RoundedCornerShape(11.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    decorationBox = { inner ->
                                        Box {
                                            if (value.isEmpty()) {
                                                Text(
                                                    "用一句话写下你的答案…",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = colors.ink3.copy(alpha = 0.7f),
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        PotPillButton(
            text = when {
                !allAnswered -> if (request.questions.size == 1) "选一个选项继续" else "还有 ${request.questions.size - answeredCount} 个问题没选"
                request.questions.size == 1 -> "就这个"
                else -> "继续"
            },
            icon = Icons.Filled.Check,
            modifier = Modifier.fillMaxWidth(),
            fullWidth = true,
            enabled = allAnswered,
            onClick = { submit() },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "你的选择会原样发给 AI，对话从这里接着往下走。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3.copy(alpha = 0.8f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
        )
    }
}

@Composable
private fun AskOptionRow(
    label: String,
    description: String,
    selected: Boolean,
    multi: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.brandTint else colors.panel2)
            .border(
                width = if (selected) 1.dp else 0.5.dp,
                color = if (selected) colors.brand.copy(alpha = 0.42f) else colors.line,
                shape = shape,
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) colors.brandInk else colors.ink,
                lineHeight = 20.sp,
            )
            if (description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        val markShape = if (multi) RoundedCornerShape(5.dp) else CircleShape
        Box(
            Modifier
                .size(19.dp)
                .clip(markShape)
                .background(if (selected) colors.ink else colors.panel)
                .border(1.dp, if (selected) colors.ink else colors.lineStrong, markShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "已选",
                    tint = colors.onBrand,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    }
}

@Composable
private fun AskOtherRow(active: Boolean, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) colors.brandTint else colors.panel)
            .border(0.5.dp, if (active) colors.brand.copy(alpha = 0.42f) else colors.line, shape)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Edit,
            contentDescription = null,
            tint = if (active) colors.brandInk else colors.ink3,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (active) "自己写（在上面的框里填）" else "其他 / 都不对，我自己写",
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) colors.brandInk else colors.ink2,
        )
    }
}
