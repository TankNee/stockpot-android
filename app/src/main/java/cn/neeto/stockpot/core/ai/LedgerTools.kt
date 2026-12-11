package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.EntryInput
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerMath
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.core.data.StockMath
import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Wallet
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToLong

/**
 * 账本工具集：AI 能不能真的查账，全看这几个函数写得好不好。
 *
 * 几条原则：
 * 1. **只读**。模型不该悄悄改账本。要不要记账由人在编辑页里点，AI 最多告诉他怎么做。
 * 2. **说人话**。返回给模型的是排好版的文本，不是 JSON 树——模型读文本比读嵌套对象准，
 *    而且同样的信息少一半 token。
 * 3. **金额用元**。账本内部是分，但模型只在算「三千八」这种话时才对得上，
 *    拿分去让它心算，十次有八次会把小数点挪错。
 */
object LedgerTools {

    fun all(ctx: ToolContext): List<AiTool> = listOf(
        summarizeMonth(),
        searchEntries(),
        listAccounts(),
        netWorth(ctx),
        stockPortfolio(ctx),
        listCategories(),
        refundPending(),
    ) + writeTools()

    /* ------------------------------ 写 ------------------------------ */

    /**
     * 能改账本的那几个工具。
     *
     * 和读工具分开成一组，是为了在界面上能把它们标出来（写操作要让人看见），
     * 也是为了这条底线能写在最显眼的地方：**只有用户说了才记，不替他决定**。
     */
    fun writeTools(): List<AiTool> = listOf(addEntryTool(), updateEntryTool(), deleteEntryTool())

    private fun addEntryTool() = AiTool(
        name = "add_entry",
        title = "记一笔",
        desc = "给用户记一笔账。只有用户明确说「记一下」「帮我加上」时才调用，不要自己替他记。" +
            "金额单位是元，日期不传就是今天。记完把记了什么说清楚。",
        params = buildJsonObject {
            putJsonObject("amount_yuan") {
                put("type", "number")
                put("description", "金额，单位元，比如 38.5")
            }
            putJsonObject("kind") {
                put("type", "string")
                put("description", "expense 支出（默认）/ income 收入 / transfer 转账")
            }
            putJsonObject("date") { put("type", "string"); put("description", "YYYY-MM-DD，不传就是今天") }
            putJsonObject("category") { put("type", "string"); put("description", "分类名，比如 餐饮 / 交通") }
            putJsonObject("account") { put("type", "string"); put("description", "账户名，比如 微信 / 招行储蓄卡") }
            putJsonObject("counterparty") { put("type", "string"); put("description", "对方，比如 瑞幸咖啡") }
            putJsonObject("note") { put("type", "string"); put("description", "备注") }
        },
        required = listOf("amount_yuan"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val writer = ctx.write ?: return@AiTool ToolResult.Fail("这个版本还不能改账本")
            val amount = args.money("amount_yuan")
                ?: return@AiTool ToolResult.Fail("金额没给")
            if (amount <= 0) return@AiTool ToolResult.Fail("金额得大于 0")
            val kind = when (args.str("kind")?.lowercase()) {
                "income" -> Kind.INCOME
                "transfer" -> Kind.TRANSFER
                else -> Kind.EXPENSE
            }
            val entry = LedgerOps.entry(
                EntryInput(
                    date = args.str("date")?.takeIf { it.length == 10 } ?: Fmt.today(),
                    kind = kind,
                    amount = amount,
                    category = args.str("category").orEmpty(),
                    account = args.str("account").orEmpty(),
                    counterparty = args.str("counterparty").orEmpty(),
                    note = args.str("note").orEmpty(),
                ),
            )
            writer(LedgerOps.withEntry(ctx.ledger(), entry))
            val label = when (kind) {
                Kind.INCOME -> "收入"
                Kind.TRANSFER -> "转账"
                else -> "支出"
            }
            ToolResult.Ok(
                "已记：${entry.date} $label ${Fmt.yuan(entry.amount)} " +
                    "${entry.category.ifBlank { "未分类" }} ${entry.counterparty}".trim(),
                "记了 ${Fmt.yuan(entry.amount)} · ${entry.category.ifBlank { "未分类" }}",
            )
        },
    )

    private fun updateEntryTool() = AiTool(
        name = "update_entry",
        title = "改一笔",
        desc = "改一笔已有账单。id 用 search_entries 里那个方括号里的短 id。" +
            "只传要改的字段，没传的保持原样。用户没说改就别改。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账单的短 id，比如 e3f9a1c2") }
            putJsonObject("amount_yuan") { put("type", "number"); put("description", "新金额（元）") }
            putJsonObject("date") { put("type", "string"); put("description", "新日期 YYYY-MM-DD") }
            putJsonObject("category") { put("type", "string"); put("description", "新分类") }
            putJsonObject("account") { put("type", "string"); put("description", "新账户") }
            putJsonObject("counterparty") { put("type", "string"); put("description", "新对方") }
            putJsonObject("note") { put("type", "string"); put("description", "新备注") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val writer = ctx.write ?: return@AiTool ToolResult.Fail("这个版本还不能改账本")
            val ledger = ctx.ledger()
            val found = ledger.findByRef(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条账单，先用 search_entries 看一眼 id")
            val next = found.copy(
                date = args.str("date")?.takeIf { it.length == 10 } ?: found.date,
                amount = args.money("amount_yuan") ?: found.amount,
                category = args.str("category") ?: found.category,
                account = args.str("account") ?: found.account,
                counterparty = args.str("counterparty") ?: found.counterparty,
                note = args.str("note") ?: found.note,
            )
            writer(LedgerOps.updateEntry(ledger, next))
            ToolResult.Ok(
                "已改：${next.date} ${next.category.ifBlank { "未分类" }} ${Fmt.yuan(next.amount)}",
                "改好了",
            )
        },
    )

    private fun deleteEntryTool() = AiTool(
        name = "delete_entry",
        title = "删一笔",
        desc = "删掉一笔账单。id 用 search_entries 里的短 id。" +
            "这是不可逆的动作，只有用户明确说「删掉那笔」时才用；拿不准就先问他。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账单的短 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val writer = ctx.write ?: return@AiTool ToolResult.Fail("这个版本还不能改账本")
            val ledger = ctx.ledger()
            val found = ledger.findByRef(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条账单，先用 search_entries 看一眼 id")
            writer(LedgerOps.deleteEntry(ledger, found.id))
            ToolResult.Ok(
                "已删：${found.date} ${found.category.ifBlank { "未分类" }} ${Fmt.yuan(found.amount)}",
                "删掉了",
            )
        },
    )

    /** 短 id → 账单。模型只抄得动前八位，这里按前缀认，撞上了就让它说清楚点 */
    private fun Ledger.findByRef(ref: String): Entry? {
        val clean = ref.trim().removePrefix("#").lowercase()
        if (clean.isEmpty()) return null
        val hit = entries.filter { it.id.lowercase().startsWith(clean) }
        return hit.singleOrNull()
    }

    /* ------------------------------ 月度汇总 ------------------------------ */

    private fun summarizeMonth() = AiTool(
        name = "summarize_month",
        title = "月度收支",
        desc = "看某个月的收入、支出、结余和分类构成。问「这个月花了多少」「上个月比这个月多花在哪」用它。" +
            "不传月份就看最近有记账的那一个月。",
        params = buildJsonObject {
            putJsonObject("month") {
                put("type", "string")
                put("description", "YYYY-MM。不传则取最近有数据的月份")
            }
        },
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val month = args.str("month")?.takeIf { it.length == 7 }
                ?: LedgerMath.latestMonth(ledger.entries, Fmt.currentMonth())
            val summary = LedgerMath.summarize(ledger.entries, month)
            if (summary.count == 0) {
                ToolResult.Ok("$month 没有任何记账。", "$month 无数据")
            } else {
                val lines = buildString {
                    appendLine("$month 合计：支出 ${Fmt.yuan(summary.expense)}，收入 ${Fmt.yuan(summary.income)}，结余 ${Fmt.yuan(summary.net)}，${summary.count} 笔")
                    appendLine("按分类（前 10）：")
                    summary.byCategory.take(10).forEach { item ->
                        val percent = (item.share * 100).roundToLong()
                        appendLine("  ${item.category} ${Fmt.yuan(item.total)} 占 $percent%")
                    }
                    // 分类多于 10 个时把剩下的合成一行，别让模型以为只有这些
                    val rest = summary.byCategory.drop(10)
                    if (rest.isNotEmpty()) {
                        appendLine("  其余 ${rest.size} 类合计 ${Fmt.yuan(rest.sumOf { it.total })}")
                    }
                }.trimEnd()
                ToolResult.Ok(lines, "支出 ${Fmt.yuan(summary.expense)}，${summary.count} 笔")
            }
        },
    )

    /* ------------------------------ 账单检索 ------------------------------ */

    private fun searchEntries() = AiTool(
        name = "search_entries",
        title = "翻账单",
        desc = "按关键词、月份、日期区间、收支类型、分类、账户、金额区间查具体账单。要列明细、找某笔消费、" +
            "看某个商户一共花了多少，都用它。各条件是「并且」的关系。",
        params = buildJsonObject {
            putJsonObject("query") {
                put("type", "string")
                put("description", "关键词，匹配分类、对方、备注、账户，包含即可")
            }
            putJsonObject("month") { put("type", "string"); put("description", "YYYY-MM") }
            putJsonObject("from") { put("type", "string"); put("description", "起始日期 YYYY-MM-DD，含当天") }
            putJsonObject("to") { put("type", "string"); put("description", "结束日期 YYYY-MM-DD，含当天") }
            putJsonObject("kind") {
                put("type", "string")
                put("description", "expense 支出 / income 收入 / transfer 转账")
            }
            putJsonObject("category") { put("type", "string"); put("description", "分类名，包含即可，如「餐饮」") }
            putJsonObject("account") { put("type", "string"); put("description", "账户名，包含即可") }
            putJsonObject("min_yuan") { put("type", "number"); put("description", "金额下限（元）") }
            putJsonObject("max_yuan") { put("type", "number"); put("description", "金额上限（元）") }
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "最多返回几条，默认 20，上限 60")
            }
        },
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val query = args.str("query")?.lowercase()?.trim().orEmpty()
            val category = args.str("category")?.lowercase()?.trim().orEmpty()
            val account = args.str("account")?.lowercase()?.trim().orEmpty()
            val kind = args.str("kind")?.trim().orEmpty()
            val month = args.str("month")?.takeIf { it.length == 7 }
            val from = args.str("from")?.takeIf { it.length == 10 }
            val to = args.str("to")?.takeIf { it.length == 10 }
            val min = args.money("min_yuan")
            val max = args.money("max_yuan")
            val limit = (args.int("limit") ?: 20).coerceIn(1, 60)

            val matched = ledger.entries.filter { row ->
                if (row.archived) return@filter false
                if (month != null && Fmt.monthOf(row.date) != month) return@filter false
                if (from != null && row.date < from) return@filter false
                if (to != null && row.date > to) return@filter false
                if (kind.isNotEmpty() && row.kind != kind) return@filter false
                if (category.isNotEmpty() && !row.category.lowercase().contains(category)) return@filter false
                if (account.isNotEmpty() && !row.account.lowercase().contains(account)) return@filter false
                val amount = row.effectiveAmount
                if (min != null && amount < min) return@filter false
                if (max != null && amount > max) return@filter false
                if (query.isNotEmpty()) {
                    val haystack = (row.category + " " + row.counterparty + " " + row.note + " " + row.account).lowercase()
                    if (!haystack.contains(query)) return@filter false
                }
                true
            }.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.time })

            if (matched.isEmpty()) {
                return@AiTool ToolResult.Ok("没有符合条件的账单。", "没找到")
            }

            // 合计按「真正花掉的钱」算：退款行的金额已经抵在原消费上，再算一遍就是双份
            val expense = matched.filter { it.kind == Kind.EXPENSE && it.countsTowardTotals }
                .sumOf { it.effectiveAmount }
            val income = matched.filter { it.kind == Kind.INCOME && it.countsTowardTotals }
                .sumOf { it.amount }

            val shown = matched.take(limit)
            val body = buildString {
                appendLine("共 ${matched.size} 条" + if (matched.size > shown.size) "，下面是最新的 $limit 条：" else "：")
                shown.forEach { row ->
                    append(row.date.drop(2))
                    append(' ')
                    append(row.category.ifEmpty { "未分类" })
                    if (row.counterparty.isNotBlank()) {
                        append(' ')
                        append(row.counterparty)
                    }
                    append(' ')
                    append(if (row.kind == Kind.INCOME) "+" else "-")
                    append(Fmt.cents(row.effectiveAmount))
                    if (row.note.isNotBlank()) {
                        append("  ")
                        append(row.note.take(40))
                    }
                    if (row.refundedAmount > 0) append("（含退款 ${Fmt.cents(row.refundedAmount)}）")
                    // 短 id 给改/删用：模型抄得动八位，抄不动 36 位的 UUID
                    append("  [#")
                    append(row.id.take(8))
                    append(']')
                    appendLine()
                }
                append("合计：支出 ${Fmt.yuan(expense)}，收入 ${Fmt.yuan(income)}")
            }.trimEnd()

            ToolResult.Ok(body, "${matched.size} 笔，支出 ${Fmt.yuan(expense)}")
        },
    )

    /* ------------------------------ 账户 ------------------------------ */

    private fun listAccounts() = AiTool(
        name = "list_accounts",
        title = "看账户",
        desc = "列出所有资金账户：名称、类型、余额、是否计入资产。问「我有几张卡」「某个账户还有多少钱」用它。",
        params = buildJsonObject { },
        run = { _, ctx ->
            val wallets = ctx.ledger().wallets
            if (wallets.isEmpty()) {
                ToolResult.Ok("还没有添加任何账户。", "0 个账户")
            } else {
                val body = buildString {
                    wallets.sortedByDescending { it.balance }.forEach { wallet ->
                        append(wallet.name)
                        append("｜")
                        append(walletKindLabel(wallet.kind))
                        if (wallet.institution.isNotBlank()) {
                            append("｜")
                            append(wallet.institution)
                        }
                        append("｜")
                        append(Fmt.yuan(wallet.balance))
                        if (!wallet.countInAssets) append("（不计入资产）")
                        appendLine()
                    }
                }.trimEnd()
                val total = wallets.filter { it.countInAssets }.sumOf { it.balance }
                ToolResult.Ok("$body\n计入资产的合计 ${Fmt.yuan(total)}", "${wallets.size} 个账户")
            }
        },
    )

    private fun netWorth(ctx: ToolContext) = AiTool(
        name = "net_worth",
        title = "净资产",
        desc = "算净资产：资产、负债、以及按类型分组的构成。信用卡欠款算负债。" +
            "问「我有多少钱」「资产怎么分布」「净资产多少」用它。",
        params = buildJsonObject { },
        run = { _, c ->
            val ledger = c.ledger()
            // 信用卡的余额记成负数（欠款），所以正负一分，资产和负债就分开了
            val wallets = ledger.wallets.filter { it.countInAssets }
            val assets = wallets.filter { it.balance > 0 }
            val debts = wallets.filter { it.balance < 0 }
            val stocks = c.ledger().stockAccounts
            val stockTotals = StockMath.totals(stocks, ledger.stocks, c.quotes(), c.rates())

            val walletAssets = assets.sumOf { it.balance }
            val assetTotal = walletAssets + stockTotals.total
            val debtTotal = -debts.sumOf { it.balance }

            val byKind = wallets.groupBy { it.kind }
                .map { (kind, list) -> walletKindLabel(kind) to list.sumOf { it.balance } }
                .filter { it.second != 0L }
                .sortedByDescending { it.second }

            val body = buildString {
                appendLine("总资产 ${Fmt.yuan(assetTotal)}，总负债 ${Fmt.yuan(debtTotal)}，净资产 ${Fmt.yuan(assetTotal - debtTotal)}")
                appendLine("构成：")
                byKind.forEach { (label, value) -> appendLine("  $label ${Fmt.yuan(value)}") }
                if (stockTotals.total != 0L) {
                    appendLine("  其中券商持仓 ${Fmt.yuan(stockTotals.marketValue)} + 账户现金 ${Fmt.yuan(stockTotals.cash)}")
                }
                if (debts.isNotEmpty()) {
                    appendLine("欠款：")
                    debts.forEach { appendLine("  ${it.name} ${Fmt.yuan(-it.balance)}") }
                }
            }.trimEnd()
            ToolResult.Ok(body, "净资产 ${Fmt.yuan(assetTotal - debtTotal)}")
        },
    )

    private fun stockPortfolio(ctx: ToolContext) = AiTool(
        name = "stock_portfolio",
        title = "持仓与盈亏",
        desc = "看股票基金持仓：每个券商账户的市值、成本、浮动盈亏、账户现金，以及持仓明细（前 20 只）。" +
            "问「股票赚了多少」「我持了哪些」用它。行情可能不是最新的，回答时要说明。",
        params = buildJsonObject { },
        run = { _, c ->
            val ledger = c.ledger()
            if (ledger.stockAccounts.isEmpty()) {
                return@AiTool ToolResult.Ok("还没有添加券商账户。", "没有持仓")
            }
            val quotes = c.quotes()
            val rates = c.rates()
            val totals = StockMath.totals(ledger.stockAccounts, ledger.stocks, quotes, rates)
            val lines = ledger.stockAccounts.flatMap { StockMath.lines(it, ledger.stocks, quotes, rates) }
                .sortedByDescending { it.value }

            val body = buildString {
                appendLine(
                    "合计：市值 ${Fmt.yuan(totals.marketValue)}，现金 ${Fmt.yuan(totals.cash)}，" +
                        "成本 ${Fmt.yuan(totals.cost)}，浮盈 ${Fmt.yuan(totals.pnl, signed = true)}" +
                        "（${String.format("%.1f", totals.pnlPercent)}%），今日 ${Fmt.yuan(totals.dayPnl, signed = true)}",
                )
                appendLine("账户：")
                ledger.stockAccounts.forEach { account ->
                    val one = StockMath.forAccount(account, ledger.stocks.associateBy { it.id }, quotes, rates)
                    appendLine(
                        "  ${account.name}：市值 ${Fmt.yuan(one.marketValue)}，现金 ${Fmt.yuan(one.cash)}，" +
                            "浮盈 ${Fmt.yuan(one.pnl, signed = true)}，${one.holdingCount} 只",
                    )
                }
                if (lines.isNotEmpty()) {
                    appendLine("持仓（前 20）：")
                    lines.take(20).forEach { line ->
                        append("  ")
                        append(line.stock.name.ifBlank { line.stock.code })
                        append(' ')
                        append(line.holding.sharesText)
                        append(" 份/股，成本 ")
                        append(Fmt.cents(line.holding.costE4 / 100))
                        append("，市值 ")
                        append(Fmt.yuan(line.value))
                        if (line.quoted) {
                            append("，盈亏 ")
                            append(Fmt.yuan(line.pnl, signed = true))
                        } else {
                            append("（无行情，按成本价估）")
                        }
                        appendLine()
                    }
                }
            }.trimEnd()
            ToolResult.Ok(body, "浮盈 ${Fmt.yuan(totals.pnl, signed = true)}")
        },
    )

    /* ------------------------------ 分类 ------------------------------ */

    private fun listCategories() = AiTool(
        name = "list_categories",
        title = "分类表",
        desc = "列出用户自己的分类体系（哪些是一级、哪些是二级）。要按分类查账或判断某笔归哪儿时，先用它对齐名字。",
        params = buildJsonObject { },
        run = { _, ctx ->
            val groups = ctx.ledger().categories.filter { it.isGroup }
            val leaves = ctx.ledger().categories.filter { !it.isGroup }
            if (groups.isEmpty() && leaves.isEmpty()) {
                ToolResult.Ok("用户还没有自定义分类，用的是默认体系。", "无自定义分类")
            } else {
                val body = buildString {
                    groups.forEach { group ->
                        append(group.name)
                        if (group.kind.isNotEmpty()) append(if (group.kind == Kind.INCOME) "（收入）" else "（支出）")
                        val children = leaves.filter { it.parent == group.name }.map { it.name }
                        if (children.isNotEmpty()) append("：").append(children.joinToString("、"))
                        appendLine()
                    }
                    val orphans = leaves.filter { it.parent.isBlank() || groups.none { g -> g.name == it.parent } }
                    if (orphans.isNotEmpty()) {
                        append("其他：").append(orphans.joinToString("、") { it.name })
                    }
                }.trimEnd()
                ToolResult.Ok(body, "${groups.size} 个一级分类")
            }
        },
    )

    /* ------------------------------ 退款 ------------------------------ */

    private fun refundPending() = AiTool(
        name = "refund_pending",
        title = "待配退款",
        desc = "看还没配上原消费的退款，以及已经配上的。问「有退款没对上吗」用它——不要凭空猜哪笔是退款。",
        params = buildJsonObject { },
        run = { _, ctx ->
            val ledger = ctx.ledger()
            val linked = ledger.entries.filter { it.refundLinkId.isNotEmpty() || it.refundedAmount > 0 }
            val pending = ledger.entries.filter {
                it.kind == Kind.INCOME && it.excluded && it.refundLinkId.isBlank()
            }
            val body = buildString {
                if (pending.isEmpty() && linked.isEmpty()) {
                    append("没有退款记录。")
                } else {
                    if (pending.isNotEmpty()) {
                        appendLine("待配对 ${pending.size} 笔：")
                        pending.take(20).forEach { row ->
                            appendLine("  ${row.date} ${Fmt.yuan(row.amount)} ${row.counterparty.ifBlank { row.note }}")
                        }
                    }
                    if (linked.isNotEmpty()) {
                        appendLine("已配对/已退 ${linked.size} 笔")
                    }
                }
            }.trimEnd()
            ToolResult.Ok(body, "${pending.size} 笔待配对")
        },
    )

    /* ------------------------------ 小工具 ------------------------------ */

    private fun JsonObject.str(key: String): String? {
        val value = this[key] ?: return null
        return value.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.int(key: String): Int? {
        val value = this[key] ?: return null
        return value.jsonPrimitive.contentOrNull?.trim()?.toDoubleOrNull()?.toInt()
    }

    /** 模型给的金额是元，账本里是分；也容忍它把「1200元」这种带字的串塞进来 */
    private fun JsonObject.money(key: String): Long? {
        val raw = (this[key] ?: return null).jsonPrimitive.contentOrNull?.trim() ?: return null
        val digits = raw.filter { it.isDigit() || it == '.' || it == '-' }
        return digits.toDoubleOrNull()?.let { (it * 100).roundToLong() }
    }

    fun walletKindLabel(kind: String): String = when (kind) {
        "debit" -> "储蓄卡"
        "credit" -> "信用卡"
        "cash" -> "现金"
        "investment" -> "投资"
        "fund" -> "基金"
        "insurance" -> "保险"
        "lending" -> "借出"
        "deposit" -> "押金"
        "pension" -> "养老"
        "provident" -> "公积金"
        "medical" -> "医保"
        else -> "其他"
    }

    /** 给系统提示里垫一句「你这儿有多少数据」，模型才知道该不该先查一下 */
    fun coverage(ledger: Ledger): String = buildString {
        append("账本里现在有 ${ledger.entries.size} 条记录")
        val first = ledger.entries.minOfOrNull { it.date }
        val last = ledger.entries.maxOfOrNull { it.date }
        if (first != null && last != null) append("（$first ~ $last）")
        append("，${ledger.wallets.size} 个账户，")
        append("${ledger.stockAccounts.size} 个券商账户")
        if (ledger.categories.isNotEmpty()) append("，${ledger.categories.size} 个自定义分类")
    }
}
