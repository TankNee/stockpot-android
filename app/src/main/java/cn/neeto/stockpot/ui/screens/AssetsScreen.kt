package cn.neeto.stockpot.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerPhase
import cn.neeto.stockpot.core.data.LedgerMath
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Wallet
import cn.neeto.stockpot.core.model.signedBalance
import androidx.compose.material.icons.outlined.Add
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.EmptyState
import cn.neeto.stockpot.ui.components.LedgerLoading
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.GhostButton
import cn.neeto.stockpot.ui.components.PrimaryButton
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.SectionTitle
import cn.neeto.stockpot.ui.components.Segmented
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.MoneyStyle

/** 负债：信用卡或余额为负。 */
private fun isLiability(wallet: Wallet): Boolean = wallet.kind == "credit" || wallet.balance < 0

private data class KindTotal(val kind: String, val label: String, val total: Long, val share: Float)

@Composable
fun AssetsScreen(
    vm: cn.neeto.stockpot.ui.PotViewModel,
    ledger: Ledger,
    /** 还在读库/等第一轮同步时别摆空状态，见 [LedgerPhase] */
    phase: LedgerPhase,
    stockValue: Long,
    stockPnl: Long,
    stockAccountCount: Int,
    /** 物品总值里「算进净资产」的那部分（设置里关掉就是 0） */
    itemValue: Long,
    itemCostMode: String,
    onOpenStocks: () -> Unit,
    onAdd: () -> Unit,
    onOpenWallet: (Wallet?) -> Unit,
    onOpenItemSettings: () -> Unit,
) {
    val colors = LocalPotColors.current
    var pane by rememberSaveable { mutableStateOf(PANE_FUNDS) }
    var adding by remember { mutableStateOf(false) }
    var openItemId by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth()) {
        // 资金 / 物品：钱和东西是两套账，分开放。
        // 只有两格，不用铺满一行——做成右上角一颗小胶囊，把整条横向空间留给内容
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            PaneSwitch(pane = pane, onSelect = { pane = it })
        }
        when (pane) {
            PANE_ITEMS -> ItemsContent(
                items = ledger.items,
                costMode = itemCostMode,
                onAdd = { adding = true },
                onOpen = { openItemId = it.id },
                onOpenSettings = onOpenItemSettings,
            )
            else -> FundsContent(
                ledger = ledger,
                phase = phase,
                stockValue = stockValue,
                stockPnl = stockPnl,
                stockAccountCount = stockAccountCount,
                itemValue = itemValue,
                onOpenStocks = onOpenStocks,
                onAdd = onAdd,
                onOpenWallet = onOpenWallet,
            )
        }
    }

    if (adding) {
        ItemEditorSheet(vm = vm, item = null, onDismiss = { adding = false })
    }
    val open = openItemId?.let { id -> ledger.items.firstOrNull { it.id == id } }
    if (open != null) {
        ItemDetailSheet(
            vm = vm,
            item = open,
            onDismiss = { openItemId = null },
            onEdit = { openItemId = null },
        )
    }
}

@Composable
private fun FundsContent(
    ledger: Ledger,
    phase: LedgerPhase,
    stockValue: Long,
    stockPnl: Long,
    stockAccountCount: Int,
    itemValue: Long,
    onOpenStocks: () -> Unit,
    onAdd: () -> Unit,
    onOpenWallet: (Wallet?) -> Unit,
) {
    val colors = LocalPotColors.current

    val wallets = ledger.wallets
    // 关掉「计入总资产」的账户仍留在列表里，但不参与净资产和构成，只当备注看
    val counted = wallets.filter { it.countInAssets }
    val walletNet = remember(counted) { counted.sumOf { it.signedBalance() } }
    // 物品默认不进净资产：球鞋二手价说不清，把它们混进「我有多少钱」会让这个数不可信。
    // 想算进去的人去设置里打开。
    val net = walletNet + stockValue + itemValue
    val assets = remember(counted) { counted.filter { !isLiability(it) }.sumOf { it.signedBalance() } } +
        stockValue + itemValue
    val debts = remember(counted) { counted.filter { isLiability(it) }.sumOf { it.signedBalance() } }
    val entryNet = remember(ledger.entries) { LedgerMath.allTimeNet(ledger.entries) }

    // 一张环形图那种「按类型分」的口径，只统计资产侧，负债不进占比
    val kindOptions = remember(wallets) { walletKindOptions(wallets) }
    val kindTotals = remember(counted, kindOptions, stockValue, itemValue) {
        val positive = counted.filter { !isLiability(it) }.groupBy { it.kind }
        val base = (positive.values.sumOf { list -> list.sumOf { it.balance } } + stockValue + itemValue)
            .coerceAtLeast(1L)
        val walletRows = kindOptions.mapNotNull { (kind, label) ->
            val total = positive[kind]?.sumOf { it.balance } ?: 0L
            if (total <= 0L) null else KindTotal(kind, label, total, total.toFloat() / base)
        }
        val withStock = if (stockValue > 0) {
            walletRows + KindTotal("stock", "股票", stockValue, stockValue.toFloat() / base)
        } else {
            walletRows
        }
        val withItems = if (itemValue > 0) {
            withStock + KindTotal("items", "物品", itemValue, itemValue.toFloat() / base)
        } else {
            withStock
        }
        withItems.sortedByDescending { it.total }
    }

    val groups = remember(wallets, kindOptions) {
        kindOptions.map { (kind, label) ->
            label to wallets.filter { it.kind == kind }.sortedByDescending { it.signedBalance() }
        }.filter { it.second.isNotEmpty() }
    }

    if (wallets.isEmpty() && stockAccountCount == 0 && phase != LedgerPhase.LOADING) {
        EmptyState(
            title = "还没有账户",
            body = "添加银行卡、微信零钱或信用卡，这里就能看到总资产和净资产。余额自己维护，账本只记录钱的流动。",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("添加账户", onClick = onAdd)
                GhostButton("股票账户", onOpenStocks)
            }
        }
    } else if (wallets.isEmpty() && stockAccountCount == 0) {
        // 还没读出来：摆骨架，别说「还没有账户」
        LedgerLoading(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    } else {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero", contentType = "card") {
                PotCard(padding = PaddingValues(18.dp)) {
                    Text("净资产", style = MaterialTheme.typography.labelSmall, color = colors.ink3)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = Fmt.yuan(net),
                        style = MoneyStyle.copy(fontSize = 32.sp, fontWeight = FontWeight.SemiBold),
                        color = if (net < 0) colors.expense else colors.ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = buildString {
                            append("${wallets.size} 个账户")
                            if (stockAccountCount > 0) append(" + ${stockAccountCount} 个股票账户")
                            append(" · 余额手动维护，不随账目自动变")
                            if (itemValue > 0) append(" · 含物品 ${Fmt.yuan(itemValue)}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                    Spacer(Modifier.height(14.dp))
                    Hairline()
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatColumn("总资产", Fmt.yuan(assets), colors.ink, Modifier.weight(1f))
                        // 负债在账上存的是负数，给人看的时候翻成正的「欠多少」
                        StatColumn(
                            "总负债 · 待还",
                            Fmt.yuan(if (debts < 0) -debts else debts),
                            if (debts < 0) colors.expense else colors.ink,
                            Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "账本累计净 ${Fmt.yuan(entryNet, signed = true)} · 只算账目，不含上面这些余额",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        lineHeight = 19.sp,
                    )
                }
            }

            if (kindTotals.isNotEmpty()) {
                item(key = "mix", contentType = "card") {
                    CompositionCard(kindTotals = kindTotals, total = assets)
                }
            }

            if (stockAccountCount > 0) {
                item(key = "stock-card", contentType = "card") {
                    PotCard(onClick = onOpenStocks) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.brandTint),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("📈", fontSize = 18.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("股票账户", style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "$stockAccountCount 个账户 · 总值 ${Fmt.yuan(stockValue)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                )
                            }
                            Text(
                                text = (if (stockPnl > 0) "+" else if (stockPnl < 0) "-" else "") +
                                    Fmt.yuan(if (stockPnl < 0) -stockPnl else stockPnl),
                                style = MoneyStyle.copy(fontSize = 15.sp),
                                color = when {
                                    stockPnl > 0 -> colors.expense
                                    stockPnl < 0 -> colors.income
                                    else -> colors.ink3
                                },
                            )
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = colors.ink3,
                                modifier = Modifier.padding(start = 4.dp).size(17.dp),
                            )
                        }
                    }
                }
            }

            item(key = "add", contentType = "row") {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "账户",
                        // 这是页面一级的分节（下面还有「信用卡 / 储蓄卡 …」这些分组），
                        // 字号和字重都比分组重一档，靠这个区分层次而不是靠缩进
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp,
                        color = colors.ink2,
                        modifier = Modifier.weight(1f),
                    )
                    PotPillButton(
                        text = "添加账户",
                        icon = Icons.Outlined.Add,
                        onClick = onAdd,
                    )
                }
            }

            groups.forEach { (label, rows) ->
                item(key = "g-$label", contentType = "header") {
                    val subtotal = remember(rows) { rows.sumOf { it.signedBalance() } }
                    // 左右都不再加内边距：分组标题和上面的「账户」、下面的卡片左边缘对齐在一条线上
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            Fmt.yuan(subtotal),
                            style = MoneyStyle.copy(fontSize = 12.sp),
                            color = colors.ink3,
                        )
                    }
                }
                item(key = "c-$label", contentType = "card") {
                    PotCard(padding = PaddingValues(0.dp)) {
                        rows.forEachIndexed { index, wallet ->
                            WalletRow(wallet = wallet, onClick = { onOpenWallet(wallet) })
                            if (index < rows.lastIndex) {
                                Box(Modifier.padding(start = 60.dp)) { Hairline() }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, tone: Color, modifier: Modifier = Modifier) {
    val colors = LocalPotColors.current
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            style = MoneyStyle.copy(fontSize = 16.sp),
            color = tone,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 一条按类型的堆叠色带 + 图例。比环形图省事，一屏就能读完。 */
@Composable
private fun CompositionCard(kindTotals: List<KindTotal>, total: Long) {
    val colors = LocalPotColors.current
    val palette = colors.chartPalette
    PotCard {
        SectionTitle(
            "资产构成",
            trailing = {
                Text(
                    text = "${kindTotals.size} 类",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
        ) {
            kindTotals.forEachIndexed { index, item ->
                Box(
                    Modifier
                        .weight(item.share.coerceAtLeast(0.02f))
                        .height(10.dp)
                        .background(palette[index % palette.size]),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        kindTotals.forEachIndexed { index, item ->
            if (index > 0) Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(palette[index % palette.size]),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    item.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink2,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${(item.share * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    Fmt.yuan(item.total),
                    style = MoneyStyle.copy(fontSize = 14.sp),
                    color = colors.ink,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "合计 ${Fmt.yuan(total)}",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
        )
    }
}

@Composable
private fun WalletRow(wallet: Wallet, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(start = 14.dp, end = 10.dp, top = 13.dp, bottom = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(colors.panel2),
            contentAlignment = Alignment.Center,
        ) {
            Text(wallet.name.take(1), fontSize = 16.sp, color = colors.ink2)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                wallet.name,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                listOfNotNull(
                    if (wallet.kind == "credit") "信用卡 · 待还" else walletKindLabel(wallet.kind),
                    wallet.institution.ifEmpty { null },
                    if (wallet.countInAssets) null else "不计入总资产",
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Fmt.yuan(wallet.signedBalance()),
            style = MoneyStyle.copy(fontSize = 15.sp),
            color = when {
                wallet.signedBalance() < 0 -> colors.expense
                !wallet.countInAssets -> colors.ink3
                else -> colors.ink
            },
        )
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = colors.ink3,
            modifier = Modifier.size(17.dp),
        )
    }
}

/**
 * 「资金 / 物品」的小切换。
 *
 * 只有两格，不值得占满一行——原来那条整宽分段把第一张卡片往下压了 40dp，
 * 还显得比页面主体重。现在是右上角一颗小胶囊：图标 + 两个字，高 28dp。
 */
@Composable
private fun PaneSwitch(pane: String, onSelect: (String) -> Unit) {
    val colors = LocalPotColors.current
    val haptics = rememberHaptics()
    val options = listOf(
        Triple(PANE_FUNDS, "资金", Icons.Outlined.AccountBalanceWallet),
        Triple(PANE_ITEMS, "物品", Icons.Outlined.Inventory2),
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.panel2)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label, icon) ->
            val active = pane == value
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) colors.panel else Color.Transparent)
                    .clickable {
                        if (!active) haptics(Haptic.Tap)
                        onSelect(value)
                    }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (active) colors.brand else colors.ink3,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    label,
                    fontSize = 12.sp,
                    color = if (active) colors.ink else colors.ink3,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
