package cn.neeto.stockpot.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.item.ItemFiles
import cn.neeto.stockpot.core.item.ItemMath
import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemStatus
import cn.neeto.stockpot.ui.components.EmptyState
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 资产页顶部那两栏的值：钱和东西分开看 */
internal const val PANE_FUNDS = "funds"
internal const val PANE_ITEMS = "items"

/**
 * 物品栏：实物资产。
 *
 * 一张卡一件事：上面是白边展示图，下面价格 / 持有天数 / 每天成本。
 * 参考图那种「每天 ¥14.58」是这个页面的主角——买贵不贵看价格，
 * 值不值看每天摊下来多少。
 */
@Composable
internal fun ItemsContent(
    items: List<Item>,
    costMode: String,
    onAdd: () -> Unit,
    onOpen: (Item) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalPotColors.current
    var query by rememberSaveable { mutableStateOf("") }
    val keyword = query.trim()
    val shown = remember(items, keyword) {
        if (keyword.isEmpty()) {
            items
        } else {
            items.filter {
                it.name.contains(keyword, ignoreCase = true) ||
                    ItemMath.kindLabel(it.kind).contains(keyword) ||
                    it.note.contains(keyword, ignoreCase = true)
            }
        }
    }
    val activeCount = remember(items) {
        items.count { it.status == ItemStatus.IN_USE || it.status == ItemStatus.IDLE }
    }
    val daily = remember(items) { ItemMath.totalDailyCost(items) }
    val total = remember(items) { ItemMath.totalValue(items) }
    val rows = remember(shown) { shown.chunked(2) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "item-hero", contentType = "card") {
            PotCard(padding = PaddingValues(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("每天成本", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "${Fmt.yuan(daily, signed = false)}/天",
                            style = MoneyStyle.copy(fontSize = 28.sp, fontWeight = FontWeight.SemiBold),
                            color = colors.ink,
                            maxLines = 1,
                        )
                    }
                    PotPillButton(text = "加一件", icon = Icons.Outlined.Add, onClick = onAdd)
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = if (items.isEmpty()) {
                        "拍张照，看看每件东西每天摊你多少钱"
                    } else {
                        "$activeCount 件在用 · 都是自己登记的实物，不联网、不上传"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(14.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    ItemStat("件数", "${items.size}", Modifier.weight(1f))
                    ItemStat("在用", "$activeCount", Modifier.weight(1f))
                    ItemStat("总值", Fmt.yuan(total), Modifier.weight(1f))
                }
            }
        }

        item(key = "item-search", contentType = "row") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ItemSearchField(
                    value = query,
                    hint = "搜名字、类型",
                    modifier = Modifier.weight(1f),
                    onChange = { query = it },
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.panel2)
                        .clickable { onOpenSettings() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = "物品设置", tint = colors.ink3, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (shown.isEmpty()) {
            item(key = "item-empty") {
                EmptyState(
                    title = if (items.isEmpty()) "还没有登记物品" else "没找到「$keyword」",
                    body = if (items.isEmpty()) {
                        "把相机、电脑、球鞋这些拍下来，填上买的时候花了多少、什么时候买的，" +
                            "就能看到它们每天摊下来多少钱。"
                    } else {
                        "换个词试试，或者点上面的「加一件」直接登记。"
                    },
                ) {
                    if (items.isEmpty()) {
                        PotPillButton(text = "拍照加一件", icon = Icons.Outlined.Add, onClick = onAdd)
                    }
                }
            }
        } else {
            itemsIndexed(rows, key = { index, _ -> "row-$index" }) { _, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { item ->
                        ItemCard(
                            item = item,
                            costMode = costMode,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpen(item) },
                        )
                    }
                    // 单数最后一行补个空位，卡片不会被拉宽
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ItemStat(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = MoneyStyle.copy(fontSize = 15.sp),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ItemSearchField(
    value: String,
    hint: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel2)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.ink3, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(hint, fontSize = 14.sp, color = colors.ink3)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                singleLine = true,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.brand),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Text(
                "清空",
                fontSize = 12.sp,
                color = colors.ink3,
                modifier = Modifier.clickable { onChange("") },
            )
        }
    }
}

/**
 * 物品卡。图在上面（白边展示图，透明底），下面是名称、状态、价格和成本。
 * 卡片整体可点，进详情。
 */
@Composable
private fun ItemCard(
    item: Item,
    costMode: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val days = remember(item.boughtAt, item.status, item.retiredAt) { ItemMath.daysOwned(item) }
    val daily = remember(item.price, item.boughtAt, item.status, item.retiredAt) { ItemMath.dailyCost(item) }
    val perUse = remember(item.price, item.uses) { ItemMath.costPerUse(item) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.panel)
            .clickable {
                haptics(Haptic.Tap)
                onClick()
            }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            ItemStatusBadge(item.status)
        }
        Spacer(Modifier.height(8.dp))
        // 图区不另铺底色：白边图自带留白、原图直接铺开，
        // 再垫一层 panel2 就会变成「卡片里又套一块色块」，看着背景叠背景
        Box(
            Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            ItemPhoto(
                name = item.cutout.ifEmpty { item.photo },
                fallback = item.photo,
                modifier = Modifier.fillMaxWidth().height(92.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = listOfNotNull(
                Fmt.yuan(item.price),
                if (item.status == ItemStatus.WISH || days <= 0) null else "$days 天",
            ).joinToString("  ·  "),
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = itemCostLine(item, daily, perUse, costMode),
            style = MoneyStyle.copy(fontSize = 16.sp),
            color = if (item.status == ItemStatus.RETIRED) colors.ink3 else colors.ink,
            maxLines = 1,
        )
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ItemKindBadge(ItemMath.kindLabel(item.kind))
            if (item.uses > 0) {
                Spacer(Modifier.width(6.dp))
                Text("用过 ${item.uses} 次", fontSize = 11.sp, color = colors.ink3, maxLines = 1)
            }
        }
    }
}

/** 一行成本：按天 / 按次（设置里切） */
private fun itemCostLine(item: Item, daily: Long, perUse: Long, costMode: String): String {
    if (item.status == ItemStatus.WISH) return "想买 · 还没入手"
    if (costMode == "use") {
        return if (perUse > 0) "${Fmt.yuan(perUse)}/次 · 用了 ${item.uses} 次" else "还没记过使用次数"
    }
    return if (daily > 0) "${Fmt.yuan(daily)}/天" else "没填价格"
}

@Composable
internal fun ItemPhoto(name: String, modifier: Modifier = Modifier) {
    ItemPhoto(name, fallback = "", modifier = modifier)
}

/**
 * 展示图。`name` 读不出来时试 `fallback`——
 * 之前「重新生成但没保存」会留下一份失效的 cutout 名，这里兜一层，
 * 至少还能看到原图，而不是一个 📦。
 */
@Composable
internal fun ItemPhoto(name: String, fallback: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(initialValue = null, name, fallback) {
        value = withContext(Dispatchers.IO) {
            (ItemFiles.load(context, name) ?: ItemFiles.load(context, fallback))?.asImageBitmap()
        }
    }
    val bitmap = image
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("📦", fontSize = 26.sp, color = Color.Unspecified)
        }
    }
}

@Composable
internal fun ItemStatusBadge(status: String, modifier: Modifier = Modifier) {
    val colors = LocalPotColors.current
    val (bg, fg) = when (status) {
        ItemStatus.IN_USE -> colors.brandTint to colors.brandInk
        ItemStatus.WISH -> colors.brand.copy(alpha = 0.10f) to colors.brand
        ItemStatus.RETIRED -> colors.panel2 to colors.ink3
        else -> colors.panel2 to colors.ink2
    }
    Box(
        modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(ItemMath.statusLabel(status), fontSize = 10.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun ItemKindBadge(label: String) {
    val colors = LocalPotColors.current
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.brandTint)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label, fontSize = 10.sp, color = colors.brandInk, maxLines = 1)
    }
}
