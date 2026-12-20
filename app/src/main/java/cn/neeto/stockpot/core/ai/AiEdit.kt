package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.EntryInput
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.core.model.CategoryDef
import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemKind
import cn.neeto.stockpot.core.model.ItemStatus
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Project
import cn.neeto.stockpot.core.model.Wallet
import kotlin.math.roundToLong

/**
 * AI 想改的一处改动。
 *
 * **不直接落账本**：模型改账和用户点保存不一样，它可能把「38.5」听成「385」，
 * 也可能把两笔合成一笔。所以先放进这个待确认箱，页面上摊开给人看、能逐条改，
 * 点了「应用」才真的写进去。
 *
 * 字段用字符串存（而不是直接存模型对象），是为了让确认页上的输入框能直接绑它——
 * 用户改的是字，应用的时候才转成分、转成枚举。
 */
@kotlinx.serialization.Serializable
data class AiEdit(
    val id: String,
    /** add | update | delete */
    val action: String,
    /** entry | wallet | project | category | rule */
    val entity: String,
    /** 一句话标题，列表里显示，比如「记一笔」「改账户余额」 */
    val title: String,
    /** 可编辑的字段：key → 值（金额一律是元） */
    val fields: Map<String, String> = emptyMap(),
    /** 更新/删除时指向谁 */
    val targetId: String = "",
) {
    val isAdd: Boolean get() = action == ACTION_ADD
    val isDelete: Boolean get() = action == ACTION_DELETE

    fun with(field: String, value: String): AiEdit = copy(fields = fields + (field to value))

    companion object {
        const val ACTION_ADD = "add"
        const val ACTION_UPDATE = "update"
        const val ACTION_DELETE = "delete"
    }
}

/**
 * 待确认改动的 id 发号器。
 *
 * 以前 WriteTools 和 ItemTools 各养一个 `AtomicLong(System.currentTimeMillis())`：
 * 两处都在打开 AI 页时同一毫秒里初始化，第一条改动的 id 就撞成同一个
 * `edit_<毫秒>`。确认页的 LazyColumn 拿 id 当 key，一撞直接崩。
 * 现在只有这一个发号器；老版本留在 pending.json 里的重复 id 由引擎加载时补新号。
 */
object AiEditIds {
    private val seq = java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis())

    fun next(): String = "edit_${seq.incrementAndGet()}"
}

/** 实体类型与可编辑字段的说明书，确认页照着它画输入框 */
data class FieldSpec(val key: String, val label: String, val hint: String = "")

object AiEdits {

    val ENTITY_ENTRY = "entry"
    val ENTITY_WALLET = "wallet"
    val ENTITY_PROJECT = "project"
    val ENTITY_CATEGORY = "category"
    val ENTITY_RULE = "rule"

    /** 物品：实物资产 */
    val ENTITY_ITEM = "item"

    /** 退款配对：把一条退款抵到某笔支出上 */
    val ENTITY_REFUND = "refund"

    /** 确认页上这个实体能改哪些字段 */
    fun fieldsFor(entity: String): List<FieldSpec> = when (entity) {
        ENTITY_ENTRY -> listOf(
            FieldSpec("date", "日期", "2026-12-09"),
            FieldSpec("amount", "金额（元）", "38.5"),
            FieldSpec("kind", "类型", "expense / income / transfer"),
            FieldSpec("category", "分类", "餐饮/外卖"),
            FieldSpec("account", "账户", "微信"),
            FieldSpec("counterparty", "对方", "瑞幸咖啡"),
            FieldSpec("note", "备注", ""),
            FieldSpec("project", "所属项目", "装修（留空 = 不归任何项目）"),
        )

        ENTITY_WALLET -> listOf(
            FieldSpec("name", "名称", "招行储蓄卡"),
            FieldSpec("kind", "类型", "debit / credit / cash / other"),
            FieldSpec("balance", "余额（元）", "12000"),
            FieldSpec("institution", "机构", "招商银行"),
            FieldSpec("note", "备注", ""),
        )

        ENTITY_PROJECT -> listOf(
            FieldSpec("name", "名称", "装修"),
            FieldSpec("note", "备注", ""),
            FieldSpec("start", "开始", "2026-12-01"),
            FieldSpec("end", "结束", "2027-03-01"),
            FieldSpec("icon", "图标", "folder / travel / home / work …"),
        )

        ENTITY_CATEGORY -> listOf(
            FieldSpec("name", "名称", "咖啡"),
            FieldSpec("parent", "上级分组", "餐饮"),
            FieldSpec("kind", "类型", "expense / income"),
        )

        ENTITY_RULE -> listOf(
            FieldSpec("pattern", "关键词", "瑞幸"),
            FieldSpec("category", "分类", "餐饮/咖啡"),
        )

        ENTITY_ITEM -> listOf(
            FieldSpec("name", "名称", "MacBook Pro"),
            FieldSpec("kind", "类型", "数码 / 家电 / 家具 / 服饰 / 出行 / 兴趣 / 书籍 / 其他"),
            FieldSpec("price", "买入价（元）", "16999"),
            FieldSpec("boughtAt", "购入日期", "2026-11-20"),
            FieldSpec("status", "状态", "使用中 / 闲置 / 已退役 / 愿望"),
            FieldSpec("uses", "用过次数", "0"),
            FieldSpec("note", "备注", ""),
        )

        // 退款配对改的是「两条记录之间的关系」，没有单字段可填，确认页只显示对照
        ENTITY_REFUND -> emptyList()

        else -> emptyList()
    }

    /**
     * 给撞号的改动补新号。
     *
     * 老版本 WriteTools / ItemTools 各养一个发号器，同一毫秒初始化时第一条改动的 id
     * 会一模一样；确认页拿 id 当 LazyColumn 的 key，一撞就整页闪退。读盘和入箱时都用它
     * 过一遍：先到的保留，后来的换新号。
     */
    fun withUniqueIds(edits: List<AiEdit>, nextId: () -> String = AiEditIds::next): List<AiEdit> {
        val seen = mutableSetOf<String>()
        return edits.map { edit ->
            if (seen.add(edit.id)) {
                edit
            } else {
                var id = nextId()
                while (!seen.add(id)) id = nextId()
                edit.copy(id = id)
            }
        }
    }

    fun entityLabel(entity: String): String = when (entity) {
        ENTITY_ENTRY -> "账目"
        ENTITY_WALLET -> "账户"
        ENTITY_PROJECT -> "项目"
        ENTITY_CATEGORY -> "分类"
        ENTITY_RULE -> "规则"
        ENTITY_REFUND -> "退款"
        ENTITY_ITEM -> "物品"
        else -> entity
    }

    fun actionLabel(action: String): String = when (action) {
        AiEdit.ACTION_ADD -> "新增"
        AiEdit.ACTION_UPDATE -> "修改"
        AiEdit.ACTION_DELETE -> "删除"
        else -> action
    }

    /** 改之前是什么样、改完是什么样。确认页上左右两行就是它 */
    fun before(ledger: Ledger, edit: AiEdit): String = when (edit.entity) {
        ENTITY_ENTRY -> if (edit.isAdd) "（还没有这笔）" else entryOf(ledger, edit)
            ?.let { entryLine(ledger, it) } ?: "（找不到这笔了）"
        ENTITY_WALLET -> if (edit.isAdd) "（还没有这个账户）" else walletOf(ledger, edit)?.let(::walletLine) ?: "（找不到这个账户）"
        ENTITY_PROJECT -> if (edit.isAdd) "（还没有这个项目）" else projectOf(ledger, edit)?.let(::projectLine) ?: "（找不到这个项目）"
        ENTITY_CATEGORY -> if (edit.isAdd) "（还没有这个分类）" else categoryOf(ledger, edit)?.path ?: "（找不到这个分类）"
        ENTITY_RULE -> if (edit.isAdd) "（还没有这条规则）" else ruleOf(ledger, edit)
            ?.let { "关键词「${it.pattern}」→ ${it.category}" } ?: "（找不到这条规则）"

        ENTITY_ITEM -> if (edit.isAdd) "（还没有这件物品）" else
            itemOf(ledger, edit)?.let(::itemLine) ?: "（找不到这件物品）"

        ENTITY_REFUND -> refundLine(ledger, edit)
        else -> ""
    }

    fun after(ledger: Ledger, edit: AiEdit): String {
        if (edit.isDelete) return "（删掉）"
        return when (edit.entity) {
            ENTITY_ENTRY -> entryLine(ledger, entryFromFields(ledger, edit))
            ENTITY_WALLET -> walletLine(walletFromFields(ledger, edit))
            ENTITY_PROJECT -> projectLine(projectFromFields(ledger, edit))
            ENTITY_CATEGORY -> {
                val parent = edit.fields["parent"].orEmpty()
                val name = edit.fields["name"].orEmpty()
                if (parent.isEmpty()) name else "$parent/$name"
            }

            ENTITY_RULE -> "关键词「${edit.fields["pattern"].orEmpty()}」→ ${edit.fields["category"].orEmpty()}"

            ENTITY_ITEM -> itemLine(itemFromFields(edit))

            ENTITY_REFUND -> if (edit.isDelete) {
                "（解除退款关联）"
            } else {
                "退款 ${Fmt.yuan(amountOf(ledger, edit.fields["refund"]))} 抵到 "
                    .plus(entryOfId(ledger, edit.fields["expense"])?.let(::shortLine).orEmpty())
            }
            else -> ""
        }
    }

    /** 把一处改动套到账本上。纯函数：给旧账本，还新账本 */
    fun apply(ledger: Ledger, edit: AiEdit): Ledger = when (edit.entity) {
        ENTITY_ENTRY -> applyEntry(ledger, edit)
        ENTITY_WALLET -> applyWallet(ledger, edit)
        ENTITY_PROJECT -> applyProject(ledger, edit)
        ENTITY_CATEGORY -> applyCategory(ledger, edit)
        ENTITY_RULE -> applyRule(ledger, edit)
        ENTITY_REFUND -> applyRefund(ledger, edit)
        ENTITY_ITEM -> applyItem(ledger, edit)
        else -> ledger
    }

    /* ------------------------------ 物品 ------------------------------ */

    private fun itemOf(ledger: Ledger, edit: AiEdit): Item? =
        ledger.items.firstOrNull { it.id == edit.targetId }

    /**
     * 物品的增删改。
     *
     * 图片文件名也走 fields 传：「AI 加物品」时照片是这一轮的附件，工具那边
     * 会先把它处理成原图 + 白边图、把两个文件名塞进 fields，应用时一起落库。
     */
    private fun applyItem(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> ledger.copy(items = LedgerOps.addItem(ledger.items, itemFromFields(edit)).first)
        edit.isDelete -> ledger.copy(items = LedgerOps.deleteItem(ledger.items, edit.targetId))
        else -> {
            val old = itemOf(ledger, edit) ?: return ledger
            val next = itemFromFields(edit).copy(
                id = old.id,
                // 没重拍就沿用原来的图，别把已有照片清掉
                photo = edit.fields["photo"] ?: old.photo,
                cutout = edit.fields["cutout"] ?: old.cutout,
                createdAt = old.createdAt,
                retiredAt = edit.fields["retiredAt"] ?: old.retiredAt,
            )
            ledger.copy(items = LedgerOps.updateItem(ledger.items, next))
        }
    }

    private fun itemFromFields(edit: AiEdit): Item = Item(
        id = edit.targetId,
        name = edit.fields["name"].orEmpty(),
        kind = itemKindOf(edit.fields["kind"]),
        price = amountCents(edit.fields["price"]) ?: 0,
        boughtAt = edit.fields["boughtAt"].orEmpty(),
        status = itemStatusOf(edit.fields["status"]),
        note = edit.fields["note"].orEmpty(),
        photo = edit.fields["photo"].orEmpty(),
        cutout = edit.fields["cutout"].orEmpty(),
        uses = edit.fields["uses"]?.trim()?.toIntOrNull() ?: 0,
        retiredAt = edit.fields["retiredAt"].orEmpty(),
        createdAt = edit.fields["createdAt"].orEmpty(),
    )

    private fun itemLine(item: Item): String = listOfNotNull(
        item.name.ifBlank { "未命名" },
        Fmt.yuan(item.price),
        item.boughtAt.ifEmpty { null },
        cn.neeto.stockpot.core.item.ItemMath.kindLabel(item.kind),
        cn.neeto.stockpot.core.item.ItemMath.statusLabel(item.status),
    ).joinToString(" · ")

    /** 类型接受中英文：模型有时候写「数码」有时候写 digital，两种都认 */
    private fun itemKindOf(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "digital", "数码", "电子", "电子产品" -> ItemKind.DIGITAL
        "home", "家电", "家用电器" -> ItemKind.HOME
        "furniture", "家具" -> ItemKind.FURNITURE
        "clothing", "服饰", "衣服" -> ItemKind.CLOTHING
        "transport", "出行", "交通" -> ItemKind.TRANSPORT
        "hobby", "兴趣", "爱好" -> ItemKind.HOBBY
        "book", "书籍", "书" -> ItemKind.BOOK
        else -> ItemKind.OTHER
    }

    private fun itemStatusOf(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "in_use", "使用中", "在用" -> ItemStatus.IN_USE
        "idle", "闲置" -> ItemStatus.IDLE
        "retired", "已退役", "退役", "卖掉" -> ItemStatus.RETIRED
        "wish", "愿望", "想买" -> ItemStatus.WISH
        else -> ItemStatus.IN_USE
    }

    /* ------------------------------ 账目 ------------------------------ */
    private fun applyEntry(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> LedgerOps.withEntry(ledger, LedgerOps.entry(entryInput(ledger, edit)))
        edit.isDelete -> LedgerOps.deleteEntry(ledger, entryOf(ledger, edit)?.id.orEmpty())
        else -> entryOf(ledger, edit)?.let { old ->
            LedgerOps.updateEntry(ledger, old.copy(
                date = edit.fields["date"] ?: old.date,
                amount = amountCents(edit.fields["amount"]) ?: old.amount,
                kind = kindOf(edit.fields["kind"]) ?: old.kind,
                category = edit.fields["category"] ?: old.category,
                account = edit.fields["account"] ?: old.account,
                counterparty = edit.fields["counterparty"] ?: old.counterparty,
                note = edit.fields["note"] ?: old.note,
                // 项目传的是名字，落账前换成 id；留空表示不归任何项目
                projectId = edit.fields["project"]?.let { projectIdOf(ledger, it) } ?: old.projectId,
                excluded = boolOf(edit.fields["excluded"]) ?: old.excluded,
                archived = boolOf(edit.fields["archived"]) ?: old.archived,
            ))
        } ?: ledger
    }

    private fun entryInput(ledger: Ledger, edit: AiEdit) = EntryInput(
        date = edit.fields["date"]?.takeIf { it.length == 10 } ?: Fmt.today(),
        kind = kindOf(edit.fields["kind"]) ?: Kind.EXPENSE,
        amount = amountCents(edit.fields["amount"]) ?: 0,
        category = edit.fields["category"].orEmpty(),
        account = edit.fields["account"].orEmpty(),
        counterparty = edit.fields["counterparty"].orEmpty(),
        note = edit.fields["note"].orEmpty(),
        projectId = edit.fields["project"]?.let { projectIdOf(ledger, it) }.orEmpty(),
        excluded = boolOf(edit.fields["excluded"]) ?: false,
    )

    /**
     * 按字段拼一条「改完之后」的账目，只为了在确认页上显示。
     *
     * 项目也要在这儿换一次 id：不然「归到项目」这种只改归属的改动，
     * 前后两行会一模一样，用户根本看不出这处改动改了什么。
     */
    private fun entryFromFields(ledger: Ledger, edit: AiEdit): cn.neeto.stockpot.core.model.Entry {
        val existing = entryOf(ledger, edit)
        return existing?.copy(
            date = edit.fields["date"] ?: existing.date,
            amount = amountCents(edit.fields["amount"]) ?: existing.amount,
            category = edit.fields["category"] ?: existing.category,
            account = edit.fields["account"] ?: existing.account,
            counterparty = edit.fields["counterparty"] ?: existing.counterparty,
            note = edit.fields["note"] ?: existing.note,
            projectId = edit.fields["project"]?.let { projectIdOf(ledger, it) } ?: existing.projectId,
            excluded = boolOf(edit.fields["excluded"]) ?: existing.excluded,
            archived = boolOf(edit.fields["archived"]) ?: existing.archived,
        ) ?: cn.neeto.stockpot.core.model.Entry(
            id = edit.targetId,
            date = edit.fields["date"] ?: Fmt.today(),
            kind = kindOf(edit.fields["kind"]) ?: Kind.EXPENSE,
            amount = amountCents(edit.fields["amount"]) ?: 0,
            category = edit.fields["category"].orEmpty(),
            account = edit.fields["account"].orEmpty(),
            counterparty = edit.fields["counterparty"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
            projectId = edit.fields["project"]?.let { projectIdOf(ledger, it) }.orEmpty(),
            excluded = boolOf(edit.fields["excluded"]) ?: false,
            archived = boolOf(edit.fields["archived"]) ?: false,
        )
    }

    private fun entryOf(ledger: Ledger, edit: AiEdit) = ledger.entries.firstOrNull { it.id == edit.targetId }

    private fun entryLine(ledger: Ledger, entry: cn.neeto.stockpot.core.model.Entry): String {
        val sign = if (entry.kind == Kind.INCOME) "+" else "-"
        val who = listOf(entry.category, entry.counterparty).filter { it.isNotBlank() }.joinToString(" ")
        val project = ledger.projects.firstOrNull { it.id == entry.projectId }?.name
        val flags = buildList {
            if (entry.excluded) add("不计入合计")
            if (entry.archived) add("已收起")
        }
        return buildString {
            append(entry.date)
            append(' ')
            append(who.ifBlank { "未分类" })
            append(' ')
            append(sign)
            append(Fmt.yuan(entry.amount))
            if (project != null) append(" · @").append(project)
            if (flags.isNotEmpty()) append("（").append(flags.joinToString("、")).append("）")
        }
    }

    /* ------------------------------ 账户 ------------------------------ */

    private fun applyWallet(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> ledger.copy(wallets = LedgerOps.addWallet(ledger.wallets, walletFromFields(ledger, edit)))
        edit.isDelete -> ledger.copy(wallets = LedgerOps.deleteWallet(ledger.wallets, edit.targetId))
        else -> walletOf(ledger, edit)?.let { old ->
            ledger.copy(
                wallets = LedgerOps.updateWallet(
                    ledger.wallets,
                    old.copy(
                        name = edit.fields["name"] ?: old.name,
                        kind = edit.fields["kind"] ?: old.kind,
                        balance = amountCents(edit.fields["balance"]) ?: old.balance,
                        institution = edit.fields["institution"] ?: old.institution,
                        note = edit.fields["note"] ?: old.note,
                    ),
                ),
            )
        } ?: ledger
    }

    private fun walletFromFields(ledger: Ledger, edit: AiEdit) =
        walletOf(ledger, edit)?.copy(
            name = edit.fields["name"].orEmpty(),
            kind = edit.fields["kind"].orEmpty().ifBlank { "debit" },
            balance = amountCents(edit.fields["balance"]) ?: 0,
            institution = edit.fields["institution"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
        ) ?: Wallet(
            id = edit.targetId,
            name = edit.fields["name"].orEmpty(),
            kind = edit.fields["kind"].orEmpty().ifBlank { "debit" },
            balance = amountCents(edit.fields["balance"]) ?: 0,
            institution = edit.fields["institution"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
        )

    private fun walletOf(ledger: Ledger, edit: AiEdit) = ledger.wallets.firstOrNull { it.id == edit.targetId }

    private fun walletLine(wallet: Wallet): String =
        "${wallet.name}（${wallet.kind}）${Fmt.yuan(wallet.balance)}"

    /* ------------------------------ 项目 ------------------------------ */

    private fun applyProject(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> {
            val (projects, id) = LedgerOps.addProject(
                ledger.projects,
                edit.fields["name"].orEmpty(),
                edit.fields["note"].orEmpty(),
                edit.fields["start"].orEmpty(),
                edit.fields["end"].orEmpty(),
                edit.fields["icon"].orEmpty(),
            )
            ledger.copy(projects = projects).let { if (id.isEmpty()) it else it }
        }

        edit.isDelete -> LedgerOps.deleteProject(ledger, edit.targetId)
        else -> projectOf(ledger, edit)?.let { old ->
            ledger.copy(
                projects = LedgerOps.updateProject(
                    ledger.projects,
                    old.copy(
                        name = edit.fields["name"] ?: old.name,
                        note = edit.fields["note"] ?: old.note,
                        startDate = edit.fields["start"] ?: old.startDate,
                        endDate = edit.fields["end"] ?: old.endDate,
                        icon = edit.fields["icon"] ?: old.icon,
                    ),
                ),
            )
        } ?: ledger
    }

    private fun projectFromFields(ledger: Ledger, edit: AiEdit) =
        projectOf(ledger, edit)?.copy(
            name = edit.fields["name"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
            startDate = edit.fields["start"].orEmpty(),
            endDate = edit.fields["end"].orEmpty(),
            icon = edit.fields["icon"].orEmpty(),
        ) ?: Project(
            id = edit.targetId.ifBlank { "prj_preview" },
            name = edit.fields["name"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
            startDate = edit.fields["start"].orEmpty(),
            endDate = edit.fields["end"].orEmpty(),
            icon = edit.fields["icon"].orEmpty(),
        )

    private fun projectOf(ledger: Ledger, edit: AiEdit) = ledger.projects.firstOrNull { it.id == edit.targetId }

    private fun projectLine(project: Project): String =
        project.name + if (project.startDate.isBlank()) "" else "（${project.startDate} 起）"

    /* ------------------------------ 分类 ------------------------------ */

    private fun applyCategory(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> ledger.copy(
            categories = LedgerOps.addCategory(
                ledger.categories,
                edit.fields["name"].orEmpty(),
                edit.fields["parent"].orEmpty(),
                kindOf(edit.fields["kind"]).orEmpty(),
            ),
        )

        edit.isDelete -> categoryOf(ledger, edit)?.let { LedgerOps.deleteCategory(ledger, it) } ?: ledger
        else -> categoryOf(ledger, edit)?.let { old ->
            LedgerOps.renameCategory(
                ledger = ledger,
                old = old,
                name = edit.fields["name"] ?: old.name,
                parent = edit.fields["parent"] ?: old.parent,
                kind = edit.fields["kind"] ?: old.kind,
            )
        } ?: ledger
    }

    private fun categoryOf(ledger: Ledger, edit: AiEdit): CategoryDef? {
        val path = edit.fields["path"] ?: edit.targetId
        return ledger.categories.firstOrNull { it.path == path }
    }

    /* ------------------------------ 规则 ------------------------------ */

    private fun applyRule(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> ledger.copy(
            rules = LedgerOps.addRule(
                ledger.rules,
                edit.fields["pattern"].orEmpty(),
                edit.fields["category"].orEmpty(),
            ),
        )

        edit.isDelete -> ledger.copy(rules = LedgerOps.deleteRule(ledger.rules, edit.targetId))
        else -> ruleOf(ledger, edit)?.let { old ->
            ledger.copy(
                rules = LedgerOps.updateRule(
                    ledger.rules,
                    old.copy(
                        pattern = edit.fields["pattern"] ?: old.pattern,
                        category = edit.fields["category"] ?: old.category,
                    ),
                ),
            )
        } ?: ledger
    }

    private fun ruleOf(ledger: Ledger, edit: AiEdit) = ledger.rules.firstOrNull { it.id == edit.targetId }

    /* ------------------------------ 退款配对 ------------------------------ */

    private fun applyRefund(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isDelete -> LedgerOps.unlinkRefund(ledger, edit.targetId)
        else -> LedgerOps.linkRefund(
            ledger,
            edit.fields["expense"].orEmpty(),
            edit.fields["refund"].orEmpty(),
        )
    }

    private fun refundLine(ledger: Ledger, edit: AiEdit): String {
        val expense = entryOfId(ledger, edit.fields["expense"])
        val refund = entryOfId(ledger, edit.fields["refund"])
        if (expense == null || refund == null) return "（找不到这两条记录）"
        return "退款 ${Fmt.cents(refund.amount)}（${refund.date}）抵到 ${shortLine(expense)}"
    }

    private fun entryOfId(ledger: Ledger, id: String?) =
        id?.takeIf { it.isNotBlank() }?.let { key -> ledger.entries.firstOrNull { it.id == key } }

    private fun amountOf(ledger: Ledger, id: String?): Long = entryOfId(ledger, id)?.amount ?: 0

    private fun shortLine(entry: cn.neeto.stockpot.core.model.Entry): String {
        val who = listOf(entry.category, entry.counterparty).filter { it.isNotBlank() }.joinToString(" ")
        return "${entry.date} ${who.ifBlank { "未分类" }} ${Fmt.cents(entry.amount)}"
    }

    /* ------------------------------ 小工具 ------------------------------ */

    /** 「38.5」→ 3850 分。解析不出来就返回 null，让调用方保留原值 */
    fun amountCents(text: String?): Long? {
        val clean = text?.trim()?.replace(",", "")?.replace("¥", "")?.replace("￥", "") ?: return null
        if (clean.isEmpty()) return null
        return clean.toDoubleOrNull()?.let { (it * 100).roundToLong() }
    }

    /** 项目名 / 短 id → 项目 id；留空是「不归任何项目」，认不出来返回 null（保留原值） */
    fun projectIdOf(ledger: Ledger, ref: String): String? {
        val clean = ref.trim().removePrefix("#")
        if (clean.isEmpty()) return ""
        val key = clean.lowercase()
        ledger.projects.filter { it.id.lowercase().startsWith(key) }.singleOrNull()
            ?.let { return it.id }
        ledger.projects.filter { it.name == clean }.singleOrNull()
            ?.let { return it.id }
        return ledger.projects.filter { it.name.contains(clean) }.singleOrNull()?.id
    }

    private fun boolOf(text: String?): Boolean? = when (text?.trim()?.lowercase()) {
        "true", "1", "yes", "y", "是", "开" -> true
        "false", "0", "no", "n", "否", "关" -> false
        else -> null
    }

    private fun kindOf(text: String?): String? = when (text?.trim()?.lowercase()) {
        "expense", "支出", "花" -> Kind.EXPENSE
        "income", "收入", "进" -> Kind.INCOME
        "transfer", "转账" -> Kind.TRANSFER
        else -> null
    }
}
