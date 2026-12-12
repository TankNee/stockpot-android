package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.EntryInput
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.core.model.CategoryDef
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

/** 实体类型与可编辑字段的说明书，确认页照着它画输入框 */
data class FieldSpec(val key: String, val label: String, val hint: String = "")

object AiEdits {

    val ENTITY_ENTRY = "entry"
    val ENTITY_WALLET = "wallet"
    val ENTITY_PROJECT = "project"
    val ENTITY_CATEGORY = "category"
    val ENTITY_RULE = "rule"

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

        else -> emptyList()
    }

    fun entityLabel(entity: String): String = when (entity) {
        ENTITY_ENTRY -> "账目"
        ENTITY_WALLET -> "账户"
        ENTITY_PROJECT -> "项目"
        ENTITY_CATEGORY -> "分类"
        ENTITY_RULE -> "规则"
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
        ENTITY_ENTRY -> if (edit.isAdd) "（还没有这笔）" else entryOf(ledger, edit)?.let(::entryLine) ?: "（找不到这笔了）"
        ENTITY_WALLET -> if (edit.isAdd) "（还没有这个账户）" else walletOf(ledger, edit)?.let(::walletLine) ?: "（找不到这个账户）"
        ENTITY_PROJECT -> if (edit.isAdd) "（还没有这个项目）" else projectOf(ledger, edit)?.let(::projectLine) ?: "（找不到这个项目）"
        ENTITY_CATEGORY -> if (edit.isAdd) "（还没有这个分类）" else categoryOf(ledger, edit)?.path ?: "（找不到这个分类）"
        ENTITY_RULE -> if (edit.isAdd) "（还没有这条规则）" else "关键词「${edit.fields["pattern"].orEmpty()}」→ ${edit.fields["category"].orEmpty()}"
        else -> ""
    }

    fun after(ledger: Ledger, edit: AiEdit): String {
        if (edit.isDelete) return "（删掉）"
        return when (edit.entity) {
            ENTITY_ENTRY -> entryLine(entryFromFields(ledger, edit))
            ENTITY_WALLET -> walletLine(walletFromFields(ledger, edit))
            ENTITY_PROJECT -> projectLine(projectFromFields(ledger, edit))
            ENTITY_CATEGORY -> {
                val parent = edit.fields["parent"].orEmpty()
                val name = edit.fields["name"].orEmpty()
                if (parent.isEmpty()) name else "$parent/$name"
            }

            ENTITY_RULE -> "关键词「${edit.fields["pattern"].orEmpty()}」→ ${edit.fields["category"].orEmpty()}"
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
        else -> ledger
    }

    /* ------------------------------ 账目 ------------------------------ */

    private fun applyEntry(ledger: Ledger, edit: AiEdit): Ledger = when {
        edit.isAdd -> LedgerOps.withEntry(ledger, LedgerOps.entry(entryInput(edit)))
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
            ))
        } ?: ledger
    }

    private fun entryInput(edit: AiEdit) = EntryInput(
        date = edit.fields["date"]?.takeIf { it.length == 10 } ?: Fmt.today(),
        kind = kindOf(edit.fields["kind"]) ?: Kind.EXPENSE,
        amount = amountCents(edit.fields["amount"]) ?: 0,
        category = edit.fields["category"].orEmpty(),
        account = edit.fields["account"].orEmpty(),
        counterparty = edit.fields["counterparty"].orEmpty(),
        note = edit.fields["note"].orEmpty(),
    )

    private fun entryFromFields(ledger: Ledger, edit: AiEdit) = entryOf(ledger, edit)?.copy(
        date = edit.fields["date"] ?: edit.fields["date"].orEmpty(),
        amount = amountCents(edit.fields["amount"]) ?: 0,
        category = edit.fields["category"].orEmpty(),
        account = edit.fields["account"].orEmpty(),
        counterparty = edit.fields["counterparty"].orEmpty(),
        note = edit.fields["note"].orEmpty(),
    ) ?: cn.neeto.stockpot.core.model.Entry(
        id = edit.targetId,
        date = edit.fields["date"] ?: Fmt.today(),
        kind = kindOf(edit.fields["kind"]) ?: Kind.EXPENSE,
        amount = amountCents(edit.fields["amount"]) ?: 0,
        category = edit.fields["category"].orEmpty(),
        account = edit.fields["account"].orEmpty(),
        counterparty = edit.fields["counterparty"].orEmpty(),
        note = edit.fields["note"].orEmpty(),
    )

    private fun entryOf(ledger: Ledger, edit: AiEdit) = ledger.entries.firstOrNull { it.id == edit.targetId }

    private fun entryLine(entry: cn.neeto.stockpot.core.model.Entry): String {
        val sign = if (entry.kind == Kind.INCOME) "+" else "-"
        val who = listOf(entry.category, entry.counterparty).filter { it.isNotBlank() }.joinToString(" ")
        return "${entry.date} ${who.ifBlank { "未分类" }} $sign${Fmt.yuan(entry.amount)}"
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
        ) ?: Project(
            id = edit.targetId.ifBlank { "prj_preview" },
            name = edit.fields["name"].orEmpty(),
            note = edit.fields["note"].orEmpty(),
            startDate = edit.fields["start"].orEmpty(),
            endDate = edit.fields["end"].orEmpty(),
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
        else -> ledger
    }

    /* ------------------------------ 小工具 ------------------------------ */

    /** 「38.5」→ 3850 分。解析不出来就返回 null，让调用方保留原值 */
    fun amountCents(text: String?): Long? {
        val clean = text?.trim()?.replace(",", "")?.replace("¥", "")?.replace("￥", "") ?: return null
        if (clean.isEmpty()) return null
        return clean.toDoubleOrNull()?.let { (it * 100).roundToLong() }
    }

    private fun kindOf(text: String?): String? = when (text?.trim()?.lowercase()) {
        "expense", "支出", "花" -> Kind.EXPENSE
        "income", "收入", "进" -> Kind.INCOME
        "transfer", "转账" -> Kind.TRANSFER
        else -> null
    }
}
