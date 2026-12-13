package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.ui.components.DEFAULT_PROJECT_ICON
import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicLong

/**
 * 能改账本的那一组工具。
 *
 * 三个原则：
 * 1. **不直接落账**。每次改动都塞进「待确认箱」，用户点了应用才写。
 *    模型听错一个数字、把两笔合成一笔，是很常见的事；让人过一眼比事后撤销便宜。
 * 2. **字段用元**。账本内部是分，模型只在「三千八」这种话上对得上。
 * 3. **一条只改一件事**。批量改最容易出错，也最难在确认页上说清楚。
 */
object WriteTools {

    private val ids = AtomicLong(System.currentTimeMillis())

    fun all(ctx: ToolContext): List<AiTool> = listOf(
        addEntry(), updateEntry(), deleteEntry(),
        assignProject(), setEntryFlags(), recategorize(),
        addWallet(), updateWallet(), deleteWallet(),
        addProject(), updateProject(), deleteProject(),
        addCategory(), updateCategory(), deleteCategory(),
        addRule(), updateRule(), deleteRule(),
        linkRefund(), unlinkRefund(),
    )

    private fun nextId(prefix: String) = "${prefix}_${ids.incrementAndGet()}"

    private fun stage(
        ctx: ToolContext,
        action: String,
        entity: String,
        title: String,
        fields: Map<String, String>,
        targetId: String = "",
    ): ToolResult {
        val sink = ctx.stage ?: return ToolResult.Fail("这个版本还不能改账本")
        val edit = AiEdit(
            id = nextId("edit"),
            action = action,
            entity = entity,
            title = title,
            fields = fields,
            targetId = targetId,
        )
        sink(edit)
        val line = AiEdits.after(ctx.ledger(), edit)
        return ToolResult.Ok(
            "已放进待确认：$title → $line。用户还要在页面上确认，别当成已经改好了。",
            "待确认 · $title",
        )
    }

    /* ------------------------------ 账目 ------------------------------ */

    private fun addEntry() = AiTool(
        name = "add_entry",
        title = "记一笔",
        desc = "给用户记一笔账（先进待确认箱，用户确认后才真的写入）。" +
            "用户明确说「记一下」「帮我加上」时才调用。金额单位是元，日期不传就是今天。",
        params = buildJsonObject {
            putJsonObject("amount_yuan") { put("type", "number"); put("description", "金额，单位元，如 38.5") }
            putJsonObject("kind") { put("type", "string"); put("description", "expense 支出（默认）/ income 收入 / transfer 转账") }
            putJsonObject("date") { put("type", "string"); put("description", "YYYY-MM-DD，不传就是今天") }
            putJsonObject("category") { put("type", "string"); put("description", "分类名，如 餐饮/外卖") }
            putJsonObject("account") { put("type", "string"); put("description", "账户名，如 微信") }
            putJsonObject("counterparty") { put("type", "string"); put("description", "对方，如 瑞幸咖啡") }
            putJsonObject("note") { put("type", "string"); put("description", "备注") }
            putJsonObject("project") { put("type", "string"); put("description", "归到哪个项目（项目名或 id）") }
        },
        required = listOf("amount_yuan"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val amount = args.money("amount_yuan") ?: return@AiTool ToolResult.Fail("金额没给")
            if (amount <= 0) return@AiTool ToolResult.Fail("金额得大于 0")
            val projectRef = args.str("project")
            val projectName = projectNameOf(ctx.ledger(), projectRef)
            if (projectRef != null && projectName.isEmpty()) {
                return@AiTool ToolResult.Fail("没有叫「$projectRef」的项目，先 list_projects 看名字。")
            }
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_ENTRY,
                title = "记一笔",
                fields = mapOf(
                    "date" to (args.str("date")?.takeIf { it.length == 10 } ?: Fmt.today()),
                    "amount" to Fmt.cents(amount).replace(",", ""),
                    "kind" to (args.str("kind") ?: Kind.EXPENSE),
                    "category" to args.str("category").orEmpty(),
                    "account" to args.str("account").orEmpty(),
                    "counterparty" to args.str("counterparty").orEmpty(),
                    "note" to args.str("note").orEmpty(),
                    "project" to projectName,
                ),
            )
        },
    )

    private fun updateEntry() = AiTool(
        name = "update_entry",
        title = "改一笔",
        desc = "改一笔已有账单（先进待确认箱）。id 用 search_entries 里的短 id，只传要改的字段。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账单短 id，如 e3f9a1c2") }
            putJsonObject("amount_yuan") { put("type", "number"); put("description", "新金额（元）") }
            putJsonObject("date") { put("type", "string"); put("description", "新日期 YYYY-MM-DD") }
            putJsonObject("category") { put("type", "string"); put("description", "新分类") }
            putJsonObject("account") { put("type", "string"); put("description", "新账户") }
            putJsonObject("counterparty") { put("type", "string"); put("description", "新对方") }
            putJsonObject("note") { put("type", "string"); put("description", "新备注") }
            putJsonObject("project") { put("type", "string"); put("description", "归到哪个项目（项目名或 id），传空字符串表示取消分组") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val found = ledger.findEntry(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条账单，先用 search_entries 看一眼 id")
            // 项目要显式传了才动它：没传保留原值，传空串就是取消分组
            val projectName = args.raw("project")?.let { ref ->
                if (ref.isBlank()) {
                    ""
                } else {
                    val id = AiEdits.projectIdOf(ledger, ref)
                        ?: return@AiTool ToolResult.Fail("没有叫「$ref」的项目，先 list_projects 看名字。")
                    ledger.projects.firstOrNull { it.id == id }?.name.orEmpty()
                }
            } ?: ledger.projects.firstOrNull { it.id == found.projectId }?.name.orEmpty()
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_UPDATE,
                entity = AiEdits.ENTITY_ENTRY,
                title = "改一笔",
                targetId = found.id,
                // 全字段带上：确认页上能直接改，应用时也不用再回查原值
                fields = mapOf(
                    "date" to (args.str("date") ?: found.date),
                    "amount" to Fmt.cents(args.money("amount_yuan") ?: found.amount).replace(",", ""),
                    "kind" to found.kind,
                    "category" to (args.str("category") ?: found.category),
                    "account" to (args.str("account") ?: found.account),
                    "counterparty" to (args.str("counterparty") ?: found.counterparty),
                    "note" to (args.str("note") ?: found.note),
                    "project" to projectName,
                    "excluded" to found.excluded.toString(),
                    "archived" to found.archived.toString(),
                ),
            )
        },
    )

    private fun deleteEntry() = AiTool(
        name = "delete_entry",
        title = "删一笔",
        desc = "删掉一笔账单（先进待确认箱）。不可逆，用户说得含糊就先问清楚是哪一笔。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账单短 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val found = ctx.ledger().findEntry(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条账单，先用 search_entries 看一眼 id")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_ENTRY,
                title = "删一笔",
                targetId = found.id,
                fields = mapOf(
                    "date" to found.date,
                    "amount" to Fmt.cents(found.amount).replace(",", ""),
                    "category" to found.category,
                    "counterparty" to found.counterparty,
                ),
            )
        },
    )

    /* ------------------------------ 账目的归属与标记 ------------------------------ */

    /**
     * 把几笔账归到一个项目（或取消分组）。
     *
     * 桌面端 CLI 有 `entries.project ID_A,ID_B PROJECT_ID`，手机上的 agent 也必须有：
     * 用户问「这几笔是哪次旅行的」时，光能看不能归，就只能干看着。
     * 每笔单独进待确认箱，确认页上一条一行，改错一条也能单独扔掉。
     */
    private fun assignProject() = AiTool(
        name = "assign_project",
        title = "归到项目",
        desc = "把若干笔账归到某个项目，或取消分组。ids 是逗号分隔的短 id（从 search_entries 拿），" +
            "project 传项目名或 id；project 传空字符串就是「不归任何项目」。",
        params = buildJsonObject {
            putJsonObject("ids") { put("type", "string"); put("description", "逗号分隔的账单短 id，如 a1b2c3d4,e5f6a7b8") }
            putJsonObject("project") { put("type", "string"); put("description", "项目名或 id；空字符串 = 取消分组") }
        },
        required = listOf("ids"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val ref = args.raw("project").orEmpty().trim()
            val projectId = if (ref.isEmpty()) "" else AiEdits.projectIdOf(ledger, ref)
                ?: return@AiTool ToolResult.Fail("没有叫「$ref」的项目，先 list_projects 看名字。")
            val projectName = ledger.projects.firstOrNull { it.id == projectId }?.name.orEmpty()
            val rows = resolveEntries(ledger, args.str("ids").orEmpty())
                ?: return@AiTool ToolResult.Fail("有 id 对不上，先用 search_entries 确认一遍。")

            rows.forEach { entry ->
                stage(
                    ctx = ctx,
                    action = AiEdit.ACTION_UPDATE,
                    entity = AiEdits.ENTITY_ENTRY,
                    title = if (projectName.isEmpty()) "取消项目分组" else "归到项目 · $projectName",
                    targetId = entry.id,
                    fields = entryFields(ledger, entry, mapOf("project" to projectName)),
                )
            }
            ToolResult.Ok(
                "已放进待确认：${rows.size} 笔" + if (projectName.isEmpty()) "取消分组" else "归到「$projectName」",
                "待确认 · ${rows.size} 笔归组",
            )
        },
    )

    /**
     * 标记「不计入合计」或「收起」。
     *
     * 这两面旗子在界面上是每行右边的小开关，CLI 里是 `entries.exclude` / `entries.archive`。
     * 不计入合计用于信用卡还款、账户互转这种「钱动了但没花」；收起用于重复导入的副本。
     */
    private fun setEntryFlags() = AiTool(
        name = "set_entry_flags",
        title = "改账目标记",
        desc = "改账目的两面旗子：exclude = 不计入合计（还款、互转），archive = 收起（不当成日常记录）。" +
            "值传 true/false；只传要改的那个就行。",
        params = buildJsonObject {
            putJsonObject("ids") { put("type", "string"); put("description", "逗号分隔的短 id") }
            putJsonObject("exclude") { put("type", "boolean"); put("description", "true = 不计入合计") }
            putJsonObject("archive") { put("type", "boolean"); put("description", "true = 收起") }
        },
        required = listOf("ids"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val exclude = args.bool("exclude")
            val archive = args.bool("archive")
            if (exclude == null && archive == null) {
                return@AiTool ToolResult.Fail("exclude 和 archive 至少给一个。")
            }
            val rows = resolveEntries(ledger, args.str("ids").orEmpty())
                ?: return@AiTool ToolResult.Fail("有 id 对不上，先用 search_entries 确认一遍。")

            val overrides = buildMap {
                exclude?.let { put("excluded", it.toString()) }
                archive?.let { put("archived", it.toString()) }
            }
            val title = when {
                exclude == true -> "不计入合计"
                exclude == false -> "重新计入合计"
                archive == true -> "收起账目"
                else -> "恢复账目"
            }
            rows.forEach { entry ->
                stage(
                    ctx = ctx,
                    action = AiEdit.ACTION_UPDATE,
                    entity = AiEdits.ENTITY_ENTRY,
                    title = title,
                    targetId = entry.id,
                    fields = entryFields(ledger, entry, overrides),
                )
            }
            ToolResult.Ok("已放进待确认：${rows.size} 笔 · $title", "待确认 · ${rows.size} 笔")
        },
    )

    /** 批量改分类。跟「重新分类」不同，这里只动指定的这几笔，不跑规则 */
    private fun recategorize() = AiTool(
        name = "recategorize",
        title = "改分类",
        desc = "把若干笔账的分类改成同一个（不跑规则，只动这几笔）。分类名要跟 list_categories 里的一致。",
        params = buildJsonObject {
            putJsonObject("ids") { put("type", "string"); put("description", "逗号分隔的短 id") }
            putJsonObject("category") { put("type", "string"); put("description", "新分类名，如 餐饮/咖啡") }
        },
        required = listOf("ids", "category"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val category = args.str("category")?.trim().orEmpty()
            if (category.isEmpty()) return@AiTool ToolResult.Fail("分类没给")
            val rows = resolveEntries(ledger, args.str("ids").orEmpty())
                ?: return@AiTool ToolResult.Fail("有 id 对不上，先用 search_entries 确认一遍。")
            rows.forEach { entry ->
                stage(
                    ctx = ctx,
                    action = AiEdit.ACTION_UPDATE,
                    entity = AiEdits.ENTITY_ENTRY,
                    title = "改分类 · $category",
                    targetId = entry.id,
                    fields = entryFields(ledger, entry, mapOf("category" to category)),
                )
            }
            ToolResult.Ok("已放进待确认：${rows.size} 笔改成「$category」", "待确认 · ${rows.size} 笔")
        },
    )

    /* ------------------------------ 规则 ------------------------------ */

    private fun addRule() = AiTool(
        name = "add_rule",
        title = "加规则",
        desc = "加一条关键词规则：以后导入账单时，命中关键词就归到这个分类。规则不会回头改已有账目。",
        params = buildJsonObject {
            putJsonObject("pattern") { put("type", "string"); put("description", "关键词，如 瑞幸") }
            putJsonObject("category") { put("type", "string"); put("description", "归到哪个分类，如 餐饮/咖啡") }
        },
        required = listOf("pattern", "category"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val pattern = args.str("pattern")?.trim().orEmpty()
            val category = args.str("category")?.trim().orEmpty()
            if (pattern.isEmpty() || category.isEmpty()) {
                return@AiTool ToolResult.Fail("关键词和分类都要给")
            }
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_RULE,
                title = "加规则 · $pattern",
                fields = mapOf("pattern" to pattern, "category" to category),
            )
        },
    )

    private fun updateRule() = AiTool(
        name = "update_rule",
        title = "改规则",
        desc = "改一条规则的关键词或目标分类。id 用 list_rules 里的短 id，只传要改的字段。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "规则短 id") }
            putJsonObject("pattern") { put("type", "string"); put("description", "新关键词") }
            putJsonObject("category") { put("type", "string"); put("description", "新分类") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val rule = ctx.ledger().findRule(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条规则，先用 list_rules 看 id")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_UPDATE,
                entity = AiEdits.ENTITY_RULE,
                title = "改规则",
                targetId = rule.id,
                fields = mapOf(
                    "pattern" to (args.str("pattern") ?: rule.pattern),
                    "category" to (args.str("category") ?: rule.category),
                ),
            )
        },
    )

    private fun deleteRule() = AiTool(
        name = "delete_rule",
        title = "删规则",
        desc = "删掉一条关键词规则。已有账目的分类不会跟着变。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "规则短 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val rule = ctx.ledger().findRule(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条规则")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_RULE,
                title = "删规则 · ${rule.pattern}",
                targetId = rule.id,
                fields = mapOf("pattern" to rule.pattern, "category" to rule.category),
            )
        },
    )

    /* ------------------------------ 退款配对 ------------------------------ */

    private fun linkRefund() = AiTool(
        name = "link_refund",
        title = "配对退款",
        desc = "把一条退款抵到某笔支出上（金额只算一次）。expense 是支出短 id，refund 是退款短 id，" +
            "两个都从 search_entries 或 refund_pending 拿。先确认金额没超过那笔支出。",
        params = buildJsonObject {
            putJsonObject("expense") { put("type", "string"); put("description", "那笔支出的短 id") }
            putJsonObject("refund") { put("type", "string"); put("description", "那条退款的短 id") }
        },
        required = listOf("expense", "refund"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val ledger = ctx.ledger()
            val expense = ledger.findEntry(args.str("expense").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到那笔支出")
            val refund = ledger.findEntry(args.str("refund").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到那条退款")
            // 先按账本规则验一遍：超过可退额度、类型不对，都在这儿拦住
            LedgerOps.refundLinkBlock(ledger, expense.id, refund.id)?.let {
                return@AiTool ToolResult.Fail(it)
            }
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_REFUND,
                title = "配对退款",
                targetId = refund.id,
                fields = mapOf("expense" to expense.id, "refund" to refund.id),
            )
        },
    )

    private fun unlinkRefund() = AiTool(
        name = "unlink_refund",
        title = "解除退款",
        desc = "解除一笔记录上的退款关联，钱会回到各自的位置。id 用 search_entries 里的短 id。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "支出或退款任一边的短 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val entry = ctx.ledger().findEntry(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这条记录")
            if (entry.refundLinkId.isBlank()) {
                return@AiTool ToolResult.Fail("这条没有关联退款")
            }
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_REFUND,
                title = "解除退款关联",
                targetId = entry.id,
                fields = mapOf("refund" to entry.refundLinkId),
            )
        },
    )

    /* ------------------------------ 账户 ------------------------------ */

    private fun addWallet() = AiTool(
        name = "add_wallet",
        title = "加账户",
        desc = "新增一个资金账户（先进待确认箱）。余额单位元，信用卡填欠款为负数。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "账户名，如 招行储蓄卡") }
            putJsonObject("kind") {
                put("type", "string")
                put("description", "debit 储蓄 / credit 信用卡 / cash 现金 / investment 投资 / other")
            }
            putJsonObject("balance_yuan") { put("type", "number"); put("description", "余额（元），信用卡是负数") }
            putJsonObject("institution") { put("type", "string"); put("description", "机构，如 招商银行") }
            putJsonObject("note") { put("type", "string"); put("description", "备注") }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val name = args.str("name")?.trim().orEmpty()
            if (name.isEmpty()) return@AiTool ToolResult.Fail("账户名没给")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_WALLET,
                title = "加账户",
                fields = mapOf(
                    "name" to name,
                    "kind" to (args.str("kind") ?: "debit"),
                    "balance" to Fmt.cents(args.money("balance_yuan") ?: 0).replace(",", ""),
                    "institution" to args.str("institution").orEmpty(),
                    "note" to args.str("note").orEmpty(),
                ),
            )
        },
    )

    private fun updateWallet() = AiTool(
        name = "update_wallet",
        title = "改账户",
        desc = "改账户信息或余额（先进待确认箱）。id 用 list_accounts 里的短 id。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账户短 id") }
            putJsonObject("name") { put("type", "string"); put("description", "新名称") }
            putJsonObject("kind") { put("type", "string"); put("description", "新类型") }
            putJsonObject("balance_yuan") { put("type", "number"); put("description", "新余额（元）") }
            putJsonObject("institution") { put("type", "string"); put("description", "新机构") }
            putJsonObject("note") { put("type", "string"); put("description", "新备注") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val wallet = ctx.ledger().findWallet(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这个账户，先用 list_accounts 看 id")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_UPDATE,
                entity = AiEdits.ENTITY_WALLET,
                title = "改账户",
                targetId = wallet.id,
                fields = mapOf(
                    "name" to (args.str("name") ?: wallet.name),
                    "kind" to (args.str("kind") ?: wallet.kind),
                    "balance" to Fmt.cents(args.money("balance_yuan") ?: wallet.balance).replace(",", ""),
                    "institution" to (args.str("institution") ?: wallet.institution),
                    "note" to (args.str("note") ?: wallet.note),
                ),
            )
        },
    )

    private fun deleteWallet() = AiTool(
        name = "delete_wallet",
        title = "删账户",
        desc = "删掉一个账户（先进待确认箱）。账目不会跟着删，只是不再有这个账户。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "账户短 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val wallet = ctx.ledger().findWallet(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这个账户")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_WALLET,
                title = "删账户",
                targetId = wallet.id,
                fields = mapOf("name" to wallet.name, "balance" to Fmt.cents(wallet.balance).replace(",", "")),
            )
        },
    )

    /* ------------------------------ 项目 ------------------------------ */

    private fun addProject() = AiTool(
        name = "add_project",
        title = "建项目",
        desc = "新建一个项目（先进待确认箱），用来把相关的账目归到一起。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "项目名，如 装修") }
            putJsonObject("note") { put("type", "string"); put("description", "备注") }
            putJsonObject("start") { put("type", "string"); put("description", "开始日期 YYYY-MM-DD") }
            putJsonObject("end") { put("type", "string"); put("description", "结束日期 YYYY-MM-DD") }
            putJsonObject("icon") {
                put("type", "string")
                put("description", "图标 key（可选）：folder 文件夹 / travel 旅行 / home 家 / work 工作 / move 搬迁 / gift 礼物 / school 学习 / fun 玩乐 / dots 其他")
            }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val name = args.str("name")?.trim().orEmpty()
            if (name.isEmpty()) return@AiTool ToolResult.Fail("项目名没给")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_PROJECT,
                title = "建项目",
                fields = mapOf(
                    "name" to name,
                    "note" to args.str("note").orEmpty(),
                    "start" to args.str("start").orEmpty(),
                    "end" to args.str("end").orEmpty(),
                    "icon" to (args.str("icon") ?: DEFAULT_PROJECT_ICON),
                ),
            )
        },
    )

    private fun updateProject() = AiTool(
        name = "update_project",
        title = "改项目",
        desc = "改项目名、备注或起止日期（先进待确认箱）。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "项目 id") }
            putJsonObject("name") { put("type", "string"); put("description", "新名称") }
            putJsonObject("note") { put("type", "string"); put("description", "新备注") }
            putJsonObject("start") { put("type", "string"); put("description", "新开始日期") }
            putJsonObject("end") { put("type", "string"); put("description", "新结束日期") }
            putJsonObject("icon") {
                put("type", "string")
                put("description", "新图标 key：folder / travel / home / work / move / gift / school / fun / dots")
            }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val project = ctx.ledger().findProject(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这个项目，先用 list_projects 看 id")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_UPDATE,
                entity = AiEdits.ENTITY_PROJECT,
                title = "改项目",
                targetId = project.id,
                fields = mapOf(
                    "name" to (args.str("name") ?: project.name),
                    "note" to (args.str("note") ?: project.note),
                    "start" to (args.str("start") ?: project.startDate),
                    "end" to (args.str("end") ?: project.endDate),
                    "icon" to (args.str("icon") ?: project.icon),
                ),
            )
        },
    )

    private fun deleteProject() = AiTool(
        name = "delete_project",
        title = "删项目",
        desc = "删掉一个项目（先进待确认箱）。账目不会跟着删，只是解除分组。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "项目 id") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val project = ctx.ledger().findProject(args.str("id").orEmpty())
                ?: return@AiTool ToolResult.Fail("找不到这个项目")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_PROJECT,
                title = "删项目",
                targetId = project.id,
                fields = mapOf("name" to project.name),
            )
        },
    )

    /* ------------------------------ 分类 ------------------------------ */

    private fun addCategory() = AiTool(
        name = "add_category",
        title = "加分类",
        desc = "新增一个分类（先进待确认箱）。只支持两层：parent 是分组，name 是子分类。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "分类名") }
            putJsonObject("parent") { put("type", "string"); put("description", "上级分组，不填就是顶级") }
            putJsonObject("kind") { put("type", "string"); put("description", "expense / income / 空（都行）") }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val name = args.str("name")?.trim().orEmpty()
            if (name.isEmpty()) return@AiTool ToolResult.Fail("分类名没给")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_ADD,
                entity = AiEdits.ENTITY_CATEGORY,
                title = "加分类",
                fields = mapOf(
                    "name" to name,
                    "parent" to args.str("parent").orEmpty(),
                    "kind" to args.str("kind").orEmpty(),
                    "path" to "",
                ),
            )
        },
    )

    private fun updateCategory() = AiTool(
        name = "update_category",
        title = "改分类",
        desc = "给分类改名或换上级（先进待确认箱），相关账目会跟着改。path 用 list_categories 里的全路径。",
        params = buildJsonObject {
            putJsonObject("path") { put("type", "string"); put("description", "分类全路径，如 餐饮/外卖") }
            putJsonObject("name") { put("type", "string"); put("description", "新名字") }
            putJsonObject("parent") { put("type", "string"); put("description", "新上级分组") }
            putJsonObject("kind") { put("type", "string"); put("description", "expense / income") }
        },
        required = listOf("path"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val path = args.str("path")?.trim().orEmpty()
            val old = ctx.ledger().categories.firstOrNull { it.path == path }
                ?: return@AiTool ToolResult.Fail("没有这个分类，先用 list_categories 看路径")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_UPDATE,
                entity = AiEdits.ENTITY_CATEGORY,
                title = "改分类",
                targetId = old.path,
                fields = mapOf(
                    "path" to old.path,
                    "name" to (args.str("name") ?: old.name),
                    "parent" to (args.str("parent") ?: old.parent),
                    "kind" to (args.str("kind") ?: old.kind),
                ),
            )
        },
    )

    private fun deleteCategory() = AiTool(
        name = "delete_category",
        title = "删分类",
        desc = "删掉一个分类（先进待确认箱）。名下的账目会归到「其他」，不会丢。",
        params = buildJsonObject {
            putJsonObject("path") { put("type", "string"); put("description", "分类全路径") }
        },
        required = listOf("path"),
        kind = ToolKind.LOCAL,
        run = { args, ctx ->
            val path = args.str("path")?.trim().orEmpty()
            val old = ctx.ledger().categories.firstOrNull { it.path == path }
                ?: return@AiTool ToolResult.Fail("没有这个分类")
            stage(
                ctx = ctx,
                action = AiEdit.ACTION_DELETE,
                entity = AiEdits.ENTITY_CATEGORY,
                title = "删分类",
                targetId = old.path,
                fields = mapOf("path" to old.path, "name" to old.name),
            )
        },
    )

    /* ------------------------------ 辅助 ------------------------------ */

    /** 一条账目的完整字段（确认页靠它显示「改之后」，应用时也能原样保留没改的部分） */
    private fun entryFields(
        ledger: Ledger,
        entry: Entry,
        overrides: Map<String, String> = emptyMap(),
    ): Map<String, String> {
        val project = ledger.projects.firstOrNull { it.id == entry.projectId }?.name.orEmpty()
        return linkedMapOf(
            "date" to entry.date,
            "amount" to Fmt.cents(entry.amount).replace(",", ""),
            "kind" to entry.kind,
            "category" to entry.category,
            "account" to entry.account,
            "counterparty" to entry.counterparty,
            "note" to entry.note,
            "project" to project,
            "excluded" to entry.excluded.toString(),
            "archived" to entry.archived.toString(),
        ) + overrides
    }

    /** "a1b2,c3d4" → 对应的账目；有一个对不上就整体失败，别改一半 */
    private fun resolveEntries(ledger: Ledger, ids: String): List<Entry>? {
        val refs = ids.split(',', '，', '、', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (refs.isEmpty()) return null
        val out = mutableListOf<Entry>()
        for (ref in refs) {
            val hit = ledger.findEntry(ref) ?: return null
            if (out.none { it.id == hit.id }) out += hit
        }
        return out
    }

    private fun projectNameOf(ledger: Ledger, ref: String?): String {
        if (ref.isNullOrBlank()) return ""
        val id = AiEdits.projectIdOf(ledger, ref) ?: return ""
        return ledger.projects.firstOrNull { it.id == id }?.name.orEmpty()
    }

    /** 参数里传了布尔就认，传了 "true"/"false" 字符串也认 */
    private fun kotlinx.serialization.json.JsonObject.bool(key: String): Boolean? {
        val value = this[key] ?: return null
        val text = value.jsonPrimitive.contentOrNull?.trim()?.lowercase() ?: return null
        return when (text) {
            "true", "1", "yes", "是", "开" -> true
            "false", "0", "no", "否", "关" -> false
            else -> null
        }
    }

    /* ------------------------------ 短 id 解析 ------------------------------ */

    /** 模型只抄得动前八位，这里按前缀认；撞上了就让它说清楚点 */
    private fun Ledger.findEntry(ref: String): Entry? = match(ref) { entries.map { it.id } }
        ?.let { id -> entries.firstOrNull { it.id == id } }

    private fun Ledger.findWallet(ref: String) = match(ref) { wallets.map { it.id } }
        ?.let { id -> wallets.firstOrNull { it.id == id } }

    private fun Ledger.findProject(ref: String) = match(ref) { projects.map { it.id } }
        ?.let { id -> projects.firstOrNull { it.id == id } }

    private fun Ledger.findRule(ref: String) = match(ref) { rules.map { it.id } }
        ?.let { id -> rules.firstOrNull { it.id == id } }

    /** 前缀唯一命中才算数：抄八位撞车了就让它重看一遍，不要瞎猜 */
    private fun match(ref: String, pool: () -> List<String>): String? {
        val clean = ref.trim().removePrefix("#").lowercase()
        if (clean.isEmpty()) return null
        return pool().filter { it.lowercase().startsWith(clean) }.singleOrNull()
    }
}
