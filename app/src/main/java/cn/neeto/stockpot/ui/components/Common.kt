package cn.neeto.stockpot.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle
import cn.neeto.stockpot.ui.theme.PorcelainDeck
import cn.neeto.stockpot.ui.theme.PotCardShape

/**
 * 二级页面（叠加页）的列表底部留白。
 *
 * 这些页面没有底下那条 tab 胶囊——进去的时候它就滑走了，所以不用再给 108dp 那种
 * 「胶囊 + 手势条」的固定留白；只要避开系统导航条，再加一点呼吸就够了。
 * [extra] 是给页面自己浮在底部的操作条让位用的。
 */
@Composable
fun overlayBottomPadding(extra: Dp = 0.dp): Dp =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp + extra

/**
 * 一张「瓷白卡」的底：白面 / 深色面 + 0.5dp 发丝线 + 很淡的投影 + 26 圆角。
 *
 * 自己手写卡片形状的地方（日期分块、持仓行……）都套这个，别各写各的留白和描边。
 */
@Composable
fun Modifier.potCard(shape: Shape = PotCardShape): Modifier {
    val colors = LocalPotColors.current
    return this
        .shadow(
            elevation = 5.dp,
            shape = shape,
            clip = false,
            ambientColor = colors.cardShadow,
            spotColor = colors.cardShadow,
        )
        .clip(shape)
        .background(colors.panel, shape)
        .border(PorcelainDeck.Size.hairline, colors.lineStrong, shape)
}

@Composable
fun PotCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout.PaddingValues(PorcelainDeck.Space.cardPadding),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = LocalPotColors.current
    // Porcelain Deck 的卡片：白面 + 0.5dp 发丝线 + 几乎看不见的投影（读作「浮起」而不是「厚度」）。
    // 投影每张卡都有，不只是可点的——参考图里并排几张卡，只给其中一张投影会像没对齐的贴纸。
    val base = modifier
        .fillMaxWidth()
        .potCard()
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(padding)
    Column(modifier = base, content = content)
}

/**
 * 底部弹层的抓手。
 *
 * 弹层内容长到顶满屏幕时，标题会顶到状态栏上，所以这里自己把状态栏高度让出来，
 * 同时让面板的底色继续铺到屏幕最上沿（配合 contentWindowInsets = 0）。
 */
@Composable
fun SheetGrabber() {
    val colors = LocalPotColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp, bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(colors.lineStrong),
        )
    }
}

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = PorcelainDeck.Section,
            color = colors.ink2,
        )
        trailing?.invoke()
    }
}

/** 只有两个到四个选项的胶囊切换器。 */
@Composable
fun Segmented(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    // 底槽是瓷井色，选中那块是浮在上面的白片（同底栏胶囊的语言）
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(colors.panel2)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) colors.panel else Color.Transparent)
                    .then(if (active) Modifier.border(0.5.dp, colors.lineStrong, RoundedCornerShape(50)) else Modifier)
                    .clickable {
                        // 已经选中的那格不再震，免得点了个寂寞
                        if (!active) haptics(Haptic.Tap)
                        onSelect(value)
                    }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) colors.ink else colors.ink2,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun Chip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    // 用 Surface 的 onClick 重载，不要在外面套 Modifier.clickable：
    // 那样水波纹按矩形边界画，圆角胶囊上会露出一块方的点击底色。
    Surface(
        onClick = {
            haptics(Haptic.Tap)
            onClick()
        },
        modifier = modifier,
        shape = CircleShape,
        // 只走墨黑 / 白两种：选中是实黑胶囊，没选中是白底发丝线
        color = if (active) colors.ink else colors.panel,
        border = BorderStroke(0.5.dp, if (active) Color.Transparent else colors.lineStrong),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dotColor != null) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                fontSize = 13.sp,
                color = if (active) colors.onBrand else colors.ink2,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

/** 分类头像：取名字最后一个字，颜色由名字决定，稳定且不用维护图标表。 */
@Composable
fun CategoryAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Int = 38,
) {
    val colors = LocalPotColors.current
    // 粉彩内容片（黄油 / 鼠尾草 / 薄雾三色循环），配同色系深字；不再临时算透明色
    val chips = colors.chips
    val key = name.substringAfterLast('/').ifEmpty { name }
    val chip = chips[(key.hashCode().let { if (it < 0) -it else it }) % chips.size]
    val color = chip.second
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape(PorcelainDeck.Radius.chip))
            .background(chip.first),
        contentAlignment = Alignment.Center,
    ) {
        // 分类配了图标就画图标，同色系；没配就退回首字
        val iconKey = LocalCategoryIcons.current[name].orEmpty()
        if (categoryIcon(iconKey) != null) {
            CategoryGlyph(iconKey, size = (size * 0.52f).dp, tint = color)
        } else {
            Text(
                text = key.take(1),
                fontSize = (size * 0.42f).sp,
                fontWeight = FontWeight.Medium,
                color = color,
            )
        }
    }
}

/** 金额。支出红、收入绿、转账灰，符号永远在。 */
@Composable
fun Amount(
    cents: Long,
    kind: String,
    modifier: Modifier = Modifier,
    signed: Boolean = true,
    fontSize: Int = 16,
    /** 全额退款的原单：划掉，一眼看出这笔钱回来了 */
    strikethrough: Boolean = false,
) {
    val colors = LocalPotColors.current
    val color = when (kind) {
        Kind.EXPENSE -> colors.expense
        Kind.INCOME -> colors.income
        else -> colors.ink3
    }
    val sign = when {
        kind == Kind.EXPENSE -> "-"
        kind == Kind.INCOME -> if (signed) "+" else ""
        else -> ""
    }
    Text(
        text = "$sign${Fmt.yuan(kotlin.math.abs(cents))}",
        modifier = modifier,
        color = color,
        style = MoneyStyle.copy(fontSize = fontSize.sp),
        textDecoration = if (strikethrough) TextDecoration.LineThrough else null,
        maxLines = 1,
    )
}

@Composable
fun MonthStepper(
    month: String,
    onShift: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** 换掉中间的月份文案（流水页筛了自定义时间区间时显示区间），翻月会回到按月浏览。 */
    label: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onShift(-1) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "上个月", tint = colors.ink2, modifier = Modifier.size(19.dp))
        }
        Text(
            text = label ?: Fmt.monthLabel(month),
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        IconButton(onClick = { onShift(1) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = "下个月", tint = colors.ink2, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    // 空状态就是「牌堆已经清空」：一张白卡，衬线说结论，无衬线补一句解释
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 28.dp)
            .clip(PotCardShape)
            .background(colors.panel)
            .border(PorcelainDeck.Size.hairline, colors.lineStrong, PotCardShape)
            .padding(horizontal = 26.dp, vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.panel)
                .border(PorcelainDeck.Size.hairline, colors.lineStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = PorcelainDeck.Question,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = PorcelainDeck.Body,
            color = colors.ink2,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun SheetHeader(
    title: String,
    subtitle: String? = null,
    onClose: (() -> Unit)? = null,
    /** 右上角的动作，比如「保存」。排在最右边，关闭按钮在它后面。 */
    trailing: (@Composable () -> Unit)? = null,
    /** 标题左边的返回。从一条账目跳到它关联的那条时，用它退回上一条。 */
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = PorcelainDeck.Question, color = colors.ink)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
            Spacer(Modifier.width(2.dp))
        }
        if (onClose != null) {
            IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "关闭", tint = colors.ink3, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val colors = LocalPotColors.current
    Box(
        modifier
            .fillMaxWidth()
            .height(PorcelainDeck.Size.hairline)
            .background(colors.line),
    )
}

@Composable
fun StatBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: Color? = null,
    hint: String? = null,
    valueSize: Int = 21,
) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = tone ?: colors.ink,
            style = MoneyStyle.copy(fontSize = valueSize.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hint != null) {
            Spacer(Modifier.height(3.dp))
            Text(hint, style = MaterialTheme.typography.labelSmall, color = colors.ink3, maxLines = 1)
        }
    }
}

/* ------------------------------ 底部弹层 ------------------------------ */

/**
 * 全应用统一的底部弹层。原来这些小表单用的是 AlertDialog，键盘弹起来会把内容顶掉一半，
 * 也不符合手机上「从下面推上来」的习惯。现在统一走这里，边框、留白、键盘都一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PotSheet(
    onDismiss: () -> Unit,
    /** 面板高度。给了就固定住，内容多少、键盘起落都不再改变弹层高度。 */
    height: Dp? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPotColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.panel,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = PorcelainDeck.Radius.card, topEnd = PorcelainDeck.Radius.card),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { SheetGrabber() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 键盘和手势条取最大值，别叠两层留白
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                // 高度在 ime padding 之内：键盘弹起时整块面板抬起来，大小不变
                .then(if (height != null) Modifier.height(height) else Modifier)
                .padding(horizontal = 18.dp)
                .padding(bottom = 16.dp),
            content = content,
        )
    }
}

/** 弹层底部的一对按钮，比对话框里的文字按钮好点得多。 */
@Composable
fun SheetActions(
    confirmText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Porcelain Deck 的一对胶囊：描边「先不」+ 实黑「确定」，等宽、52 高、纯文字
        val pillShape = RoundedCornerShape(50)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(PorcelainDeck.Size.pillHeight)
                .clip(pillShape)
                .background(colors.panel)
                .border(PorcelainDeck.Size.hairline, colors.lineStrong, pillShape)
                .clickable {
                    haptics(Haptic.Tap)
                    onCancel()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("取消", style = PorcelainDeck.Pill, color = colors.ink, maxLines = 1)
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(PorcelainDeck.Size.pillHeight)
                .clip(pillShape)
                .background(if (enabled) colors.ink else colors.panel2)
                .clickable(enabled = enabled) {
                    haptics(Haptic.Confirm)
                    onConfirm()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = confirmText,
                style = PorcelainDeck.Pill,
                color = if (enabled) colors.onBrand else colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 确认类弹层：删除、清空、重置都走这一个，不用每个页面再写一遍对话框。 */
@Composable
fun PotConfirmSheet(
    title: String,
    body: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    danger: Boolean = true,
) {
    val colors = LocalPotColors.current
    PotSheet(onDismiss = onDismiss) {
        Text(title, style = PorcelainDeck.Question, color = colors.ink)
        Spacer(Modifier.height(8.dp))
        Text(body, style = PorcelainDeck.Body, color = colors.ink2)
        SheetActions(
            confirmText = confirmText,
            onConfirm = onConfirm,
            onCancel = onDismiss,
            danger = danger,
        )
    }
}

/** 弹层里的一行标签 + 输入框，替换掉对话框里那种紧凑的 TextField。 */
@Composable
fun SheetField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: androidx.compose.ui.text.input.KeyboardType =
        androidx.compose.ui.text.input.KeyboardType.Text,
    password: Boolean = false,
) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = PorcelainDeck.Section, color = colors.ink2)
        Spacer(Modifier.height(6.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(PorcelainDeck.Radius.field))
                .background(colors.panel2)
                .border(0.5.dp, colors.line, RoundedCornerShape(PorcelainDeck.Radius.field))
                .padding(horizontal = 14.dp, vertical = 13.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.brand),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = if (password) {
                androidx.compose.ui.text.input.PasswordVisualTransformation()
            } else {
                androidx.compose.ui.text.input.VisualTransformation.None
            },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.bodySmall, color = colors.ink3)
                    }
                    inner()
                }
            },
        )
    }
}

/**
 * 弹层里的一格输入框：没有标签，占位文字就是提示，高度固定 [height]。
 *
 * 之前弹层里直接塞 Material 的 TextField：默认 56dp 高、内部 16dp 内边距，
 * 而字只有 13~14sp，一个输入框比旁边的按钮高出一大截，占位文字和真正输入进去的
 * 字号还不一样。这里统一成 46dp、圆角 12dp、15sp，占位文字和正文同字号，
 * 旁边配的按钮也按这个高度做，一行三个元素才对得齐。
 */
@Composable
fun InlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    height: Dp = 46.dp,
) {
    val colors = LocalPotColors.current
    val textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink)
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(PorcelainDeck.Radius.field))
            .background(colors.panel2)
            .border(0.5.dp, colors.line, RoundedCornerShape(PorcelainDeck.Radius.field)),
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.brand),
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Icon(
                        leadingIcon,
                        contentDescription = null,
                        tint = colors.ink3,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        // 占位和正文同一个 style，只是颜色退一层
                        Text(placeholder, style = textStyle, color = colors.ink3, maxLines = 1)
                    }
                    inner()
                }
            }
        },
    )
}

/* --------------------------- 金额自动缩放 / 图标按钮 --------------------------- */

/**
 * 一行放得下的金额：先按 [maxSize] 量一次，放不下就按比例缩，缩到 [minSize] 为止。
 *
 * 首页「结余」那种三四位数带千分位加正负号的，17sp 在三分之一栏里必然溢出；
 * 用省略号截数字是最糟的处理方式（金额少一位没人看得出来），宁可字小一点。
 * 只量一次：宽度和字号近似线性，按比例缩就够准，不用反复试排。
 */
@Composable
fun MoneyText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color,
    maxSize: TextUnit = 17.sp,
    minSize: TextUnit = 11.sp,
    weight: FontWeight = FontWeight.Medium,
) {
    val style = MoneyStyle.copy(fontSize = maxSize, fontWeight = weight)
    BoxWithConstraints(modifier) {
        val limit = constraints.maxWidth
        if (limit <= 0 || limit == Int.MAX_VALUE) {
            Text(text, style = style, color = color, maxLines = 1, softWrap = false)
            return@BoxWithConstraints
        }
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val measured = measurer.measure(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
        ).size.width
        val size = if (measured <= limit) {
            maxSize
        } else {
            val fitted = with(density) { (limit.toFloat() / measured * maxSize.toPx()).toSp() }
            // 兜底：真的长得离谱（十几位数）就到 minSize，再多也只能压到这儿
            if (fitted.value < minSize.value) minSize else fitted
        }
        Text(
            text = text,
            style = style.copy(fontSize = size),
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 胶囊按钮的语气。带图标、带底色，按下去能看出是一颗按钮而不是一行字。 */
enum class PillTone { Tinted, Ghost, Danger }

/**
 * 带图标的胶囊按钮。全站的小动作都用它：取消、返回、新建、查看全部……
 * 纯文字按钮在深色背景下几乎看不出可点，加个底色和图标才像按钮。
 */
@Composable
fun PotPillButton(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.Tinted,
    enabled: Boolean = true,
    /**
     * 铺满一行、内容居中。用来和上面的卡片左右对齐：只包着字的胶囊单独摆在
     * 一张整宽卡片下面，看着像掉了半截，长度和边距都对不上。
     */
    fullWidth: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    // 胶囊只有两种语气：实黑（主要）与白底描边（次要）；危险动作仍是白底描边，字色退到陶土
    val solid = tone == PillTone.Tinted
    val bg = when (tone) {
        PillTone.Tinted -> colors.ink
        PillTone.Ghost -> colors.panel
        PillTone.Danger -> colors.panel
    }
    val fg = when (tone) {
        PillTone.Tinted -> colors.onBrand
        PillTone.Ghost -> colors.ink
        PillTone.Danger -> colors.expense
    }
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .clip(shape)
            .background(bg)
            .then(
                if (solid) Modifier else Modifier.border(0.5.dp, colors.lineStrong, shape),
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(
                horizontal = if (fullWidth) 16.dp else 13.dp,
                // 整宽的那颗要跟旁边的卡片一样高（卡片是 14dp 上下内边距）
                vertical = if (fullWidth) 14.dp else 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (fullWidth) Arrangement.Center else Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = fg.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(15.dp))
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = fg.copy(alpha = if (enabled) 1f else 0.4f),
            // 长一点的按钮文案（「把账目从这个项目里全部移出」）在窄屏上折成两行，
            // 而不是被裁掉一截
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 图标分段控件的一个选项。 */
data class IconOption(
    val id: String,
    val label: String,
    val icon: ImageVector,
    /** 选中时的强调色。支出给红、收入给绿；不传就走品牌色 */
    val tint: Color? = null,
    /** 选中时的底色，一般给 tint 的淡版 */
    val tintSoft: Color? = null,
)

/**
 * 分段控件，每一格都是「图标 + 文字」。
 *
 * 设置页里那两个纯文字的分段（主题、打开条目的动画）光看字分不出深浅和方向，
 * 选中态也只有底色差一点点。这里每格给一个图标，选中那格铺品牌淡色、字和图标一起变深。
 */
@Composable
fun IconSegmented(
    options: List<IconOption>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.panel2)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val active = option.id == selected
            // 选中那块是浮在井色上的白片；语义色（支出红 / 收入绿）只落在字和图标上
            val activeInk = option.tint ?: colors.ink
            val shape = RoundedCornerShape(11.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (active) colors.panel else Color.Transparent)
                    .then(if (active) Modifier.border(0.5.dp, colors.lineStrong, shape) else Modifier)
                    .clickable {
                        if (!active) haptics(Haptic.Tap)
                        onSelect(option.id)
                    }
                    .padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    option.icon,
                    contentDescription = null,
                    tint = if (active) activeInk else colors.ink3,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = option.label,
                    fontSize = 12.5.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    color = if (active) activeInk else colors.ink2,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 主按钮：实心品牌色 + 图标。全站就这一种「确定要做的事」。
 * 图标不是装饰：同一个按钮在深色背景下，光靠文字几乎看不出边界。
 *
 * 内边距、圆角、图标尺寸和字号跟 [GhostButton] / [QuietButton] 完全一致，
 * 三颗并排时只有底色和字色不同，不会一个高一个矮、一个大一个小。
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = Icons.Outlined.Check,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(50)
    // 实黑胶囊：Porcelain Deck 里唯一的「确定要做」按钮
    Row(
        modifier = modifier
            .height(PorcelainDeck.Size.pillHeight)
            .clip(shape)
            .background(if (enabled) colors.ink else colors.panel2)
            .clickable(enabled = enabled) {
                haptics(Haptic.Confirm)
                onClick()
            }
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) colors.onBrand else colors.ink3,
                modifier = Modifier.size(17.dp),
            )
        }
        Text(
            text,
            color = if (enabled) colors.onBrand else colors.ink3,
            style = PorcelainDeck.Pill,
            maxLines = 1,
        )
    }
}

/** 次要按钮：面板底色 + 一圈细边 + 图标，和主按钮并排时主次分明。 */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .height(PorcelainDeck.Size.pillHeight)
            .clip(shape)
            .background(colors.panel)
            .border(PorcelainDeck.Size.hairline, colors.lineStrong, shape)
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(17.dp))
        }
        Text(text, style = PorcelainDeck.Pill, color = colors.ink, maxLines = 1)
    }
}

/**
 * 三级动作：没有底色，只有图标 + 字，字号和内边距与主/次按钮一致，只把颜色退一层。
 * 空账本那种「主 / 次 / 还有一件事」的三连，第三颗要是另起一套胶囊样式，
 * 三个按钮看着就是三套设计。
 */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.ink2, modifier = Modifier.size(16.dp))
        }
        Text(text, color = colors.ink2, style = PorcelainDeck.Meta, maxLines = 1)
    }
}
