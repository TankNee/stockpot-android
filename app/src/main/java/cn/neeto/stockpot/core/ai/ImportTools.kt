package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.importer.BillParser
import cn.neeto.stockpot.core.importer.ImportEngine
import cn.neeto.stockpot.core.importer.TableBuild
import cn.neeto.stockpot.core.importer.TableImport
import cn.neeto.stockpot.core.importer.TableImportSpec
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Source
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.UUID

/**
 * `stage_import`：把用户发来的 Excel / CSV 整理成一份「待导入账单」。
 *
 * 模型只提交列映射（哪列是日期、哪列是金额、正数为支出还是收入…），
 * 具体每一行由本地 [TableImport] 去读，几百上千行也能一次导完——
 * 不让模型逐行抄账单：又费 token 又容易抄错。
 * 生成的结果是对话里一张导入预览卡，点「导入」才真的写账本，走的是和设置页导入同一套引擎。
 */
object ImportTools {

    const val STAGE_IMPORT = "stage_import"

    fun all(ctx: ToolContext): List<AiTool> = listOf(stageImport(ctx))

    private fun stageImport(ctx: ToolContext): AiTool = AiTool(
        name = STAGE_IMPORT,
        title = "整理导入账单",
        desc = "把用户发来的 Excel / CSV 表格按列映射整理成一份「待导入账单预览卡」，用户点卡片上的「导入」后才会写入账本。" +
            "两种用法：1) 其他软件的导出表（银行流水、别的记账 App、自己做的表）——传 mode=map 和列映射；" +
            "2) 微信支付 / 支付宝 / iCost / 带标准表头的通用 CSV 原始导出——传 mode=auto（或列映射）。" +
            "拿不准任何一列或金额正负含义时，先用 ask_user_question 问用户，不要猜。" +
            "本工具不直接改账本；成功后告诉用户预览在下面、确认后点导入，不要在正文里逐行抄账单。",
        params = buildJsonObject {
            putJsonObject("file") { put("type", "string"); put("description", "表格附件的文件名或其中一部分（可选；对话里只有一份表格时可以省略）") }
            putJsonObject("mode") {
                put("type", "string")
                put("enum", buildJsonArray { add("map"); add("auto") })
                put("description", "map=按下面列映射解析（默认）；auto=用内置解析器自动识别微信/支付宝/iCost/通用 CSV")
            }
            putJsonObject("header_row") { put("type", "integer"); put("description", "表头所在行号（1 基，对应摘要里的行号）；0 或不传=自动探测") }
            putJsonObject("data_start_row") { put("type", "integer"); put("description", "第一条数据在第几行（1 基）；不传=表头下一行") }
            colDesc("date_col", "日期列（必填）")
            colDesc("time_col", "时间列")
            colDesc("kind_col", "收支方向列（如「收/支」「借贷标志」「收入/支出」）")
            colDesc("amount_col", "金额列（单列金额）")
            colDesc("expense_col", "支出金额列（与 income_col 成对出现）")
            colDesc("income_col", "收入金额列（与 expense_col 成对出现）")
            colDesc("category_col", "分类 / 类别列")
            colDesc("account_col", "账户 / 付款方式 / 银行卡列")
            colDesc("counterparty_col", "交易对方 / 商户 / 户名列")
            colDesc("note_col", "备注 / 摘要 / 商品说明列")
            colDesc("status_col", "状态列（交易状态 / 当前状态；含「关闭/退款/取消」的行会按内置规则处理）")
            colDesc("external_id_col", "交易单号 / 流水号列（用于去重）")
            putJsonObject("kind_map") {
                put("type", "object")
                put("additionalProperties", JsonPrimitive("string"))
                put(
                    "description",
                    "收支列取值 → expense / income / transfer / skip 的映射，例如 {\"收入\":\"income\",\"支出\":\"expense\",\"不计收支\":\"transfer\"}；" +
                        "skip 表示这类行不导入",
                )
            }
            putJsonObject("sign_rule") {
                put("type", "string")
                put("enum", buildJsonArray { add("positive_expense"); add("positive_income") })
                put("description", "没有收支列、只有一列带正负号的金额时必填：正数是支出（positive_expense）还是收入（positive_income）")
            }
            putJsonObject("unit") {
                put("type", "string")
                put("enum", buildJsonArray { add("yuan"); add("cent") })
                put("description", "金额单位：yuan（元，默认）/ cent（分）")
            }
            putJsonObject("default_account") { put("type", "string"); put("description", "表格没有账户列时，这些账统一记到哪个账户（如「招商银行」）") }
            putJsonObject("category_map") {
                put("type", "object")
                put("additionalProperties", JsonPrimitive("string"))
                put("description", "原始分类 → 账本分类的映射，例如 {\"餐饮美食\":\"餐饮\"}；没映射的会对不上就走自动归类")
            }
            putJsonObject("use_category") {
                put("type", "boolean")
                put("description", "是否沿用表格的分类列（能对上账本现有分类才用，默认 true）")
            }
        },
        required = emptyList(),
        kind = ToolKind.LOCAL,
        run = { args, ctx -> run(args, ctx) },
    )

    private fun JsonObjectBuilder.colDesc(name: String, label: String) {
        putJsonObject(name) {
            put("type", "string")
            put("description", "$label：填表头文字，或 Excel 列字母（A、B…），或 #序号（1 基）")
        }
    }

    private fun run(args: JsonObject, ctx: ToolContext): ToolResult {
        val tables = ctx.tables()
        if (tables.isEmpty()) {
            return ToolResult.Fail("这次对话里没有表格附件（Excel / CSV）。请让用户点输入栏的加号，选「表格（Excel / CSV）」发一份过来。")
        }
        val wanted = args.str("file")
        val att = if (wanted.isNotEmpty()) {
            tables.lastOrNull { it.name.contains(wanted, ignoreCase = true) || wanted.contains(it.name, ignoreCase = true) }
                ?: return ToolResult.Fail(
                    "没找到文件名包含「$wanted」的表格附件。对话里的表格有：" +
                        tables.joinToString("、") { it.name },
                )
        } else {
            tables.last()
        }

        val bytes = runCatching { File(att.path).readBytes() }.getOrNull()
            ?: return ToolResult.Fail("表格文件「${att.name}」读不到（可能已被系统清理）。请让用户重新发一次。")

        val spec = specOf(args)
        val ledger = ctx.ledger()

        val bill: cn.neeto.stockpot.core.importer.ParsedBill
        val build: TableBuild?
        val mappingNotes: List<String>
        val ignoredSamples: List<Int>
        val source: String

        if (spec.isAuto || (args.str("mode").isEmpty() && looksAuto(args))) {
            val auto = runCatching { BillParser.parseBytes(bytes) }.getOrNull()
            if (auto == null || !auto.detected || auto.rows.isEmpty()) {
                return ToolResult.Fail(
                    "内置解析器没认出这份表格（自动识别只支持微信支付 .xlsx、支付宝 .csv、iCost 导出、带标准表头的通用 CSV）。" +
                        "请改用 mode=map，并给出 header_row、date_col、金额列、收支列等列映射；拿不准的先问用户。",
                )
            }
            bill = auto
            source = auto.source
            build = null
            mappingNotes = listOf("内置识别：${sourceName(auto.source)}", "按该格式的标准表头自动对齐，日期 / 金额 / 收支方向由内置规则解析")
            ignoredSamples = emptyList()
        } else {
            val rows = runCatching { TableImport.readTable(bytes, att.name) }.getOrNull()
                ?: return ToolResult.Fail(
                    "这个文件读不出来。旧版 .xls 不支持，请让用户另存为 .xlsx 或 CSV；也可能是文件空或损坏。",
                )
            val built = try {
                TableImport.buildBill(rows, spec, ledger.categories.map { it.path })
            } catch (e: IllegalArgumentException) {
                return ToolResult.Fail(e.message ?: "列映射对不上，表格读不出来")
            }
            build = built
            bill = built.bill
            source = bill.source
            mappingNotes = built.mappingNotes
            ignoredSamples = built.ignoredSamples
        }
        val fileName = att.name

        val preview = ImportEngine.preview(ledger, bill, fileName)
        val fresh = preview.rows - preview.duplicates
        if (fresh <= 0) {
            return ToolResult.Fail(
                "这份表格解析出 ${bill.rows.size} 行，但全部是已经导入过的重复记录（跳过 ${bill.ignored} 行忽略），没有新账可导。" +
                    "不必生成预览卡：直接告诉用户这些账已经在账本里了。",
            )
        }

        val block = Block.Import(
            id = "imp_" + UUID.randomUUID().toString().take(8),
            fileName = fileName,
            source = source,
            tablePath = att.path,
            mode = if (build == null) "auto" else "map",
            specJson = TableImport.specToJson(if (build == null) TableImportSpec(mode = "auto") else spec),
            rows = preview.rows,
            duplicates = preview.duplicates,
            ignored = preview.ignored,
            expense = preview.expense,
            income = preview.income,
            firstDate = preview.firstDate,
            lastDate = preview.lastDate,
            samples = preview.sample.map { s ->
                ImportSample(
                    date = s.date,
                    time = s.time,
                    kind = s.kind,
                    amount = s.amount,
                    counterparty = s.counterparty,
                    category = bill.rows.firstOrNull { it.date == s.date && it.amount == s.amount && it.counterparty == s.counterparty }?.category.orEmpty(),
                    account = s.account,
                    note = s.note,
                )
            },
            mapping = mappingNotes,
            ignoredSamples = ignoredSamples,
        )
        val sink = ctx.stageImport
            ?: return ToolResult.Fail("当前版本还不支持在对话里整理导入账单")

        // 预览是对「当前账本」算的；这里再核一遍，防止这一步之间账本被同步改过
        sink(block)

        val summary = buildSummary(block, bill, ignoredSamples)
        return ToolResult.Ok(
            text = summary,
            summary = "整理出 $fresh 笔 · 待用户点导入",
        )
    }

    private fun looksAuto(args: JsonObject): Boolean {
        val keys = listOf(
            "date_col", "time_col", "kind_col", "amount_col", "expense_col", "income_col",
            "category_col", "account_col", "counterparty_col", "note_col", "status_col",
            "external_id_col", "sign_rule", "header_row", "data_start_row",
        )
        return keys.none { args.str(it).isNotEmpty() } && args["kind_map"] == null &&
            args["category_map"] == null && !args.containsKey("default_account")
    }

    private fun buildSummary(block: Block.Import, bill: cn.neeto.stockpot.core.importer.ParsedBill, ignoredSamples: List<Int>): String = buildString {
        appendLine("已生成导入预览卡片（等用户在卡片上点「导入」，你还没有写入账本）：")
        appendLine("- 文件：${block.fileName}（${sourceName(block.source)}）")
        appendLine(
            "- 解析出 ${bill.rows.size} 行：可导入 ${block.rows - block.duplicates} 行，重复 ${block.duplicates} 行，忽略 ${block.ignored} 行" +
                if (block.ignored > 0) "；忽略的是文件里第 ${ignoredSamples.joinToString("、")} 行附近（读不出日期或金额 / 状态是关闭）" else "",
        )
        appendLine("- 支出合计 ${Fmt.yuan(block.expense)}，收入合计 ${Fmt.yuan(block.income)}")
        if (block.firstDate.isNotEmpty()) appendLine("- 日期范围：${block.firstDate} ~ ${block.lastDate}")
        appendLine("- 列映射：${block.mapping.joinToString("；")}")
        if (block.samples.isNotEmpty()) {
            val samples = block.samples.take(3).joinToString("；") { s ->
                val sign = if (s.kind == Kind.EXPENSE) "-" else if (s.kind == Kind.INCOME) "+" else "±"
                val who = s.counterparty.ifEmpty { s.note }.ifEmpty { "—" }
                "${s.date}${if (s.time.isNotBlank()) " ${s.time}" else ""} $who $sign${Fmt.yuan(s.amount)}"
            }
            appendLine("- 样例：$samples")
        }
        append("告诉用户预览在下面、核对后点卡片上的「导入」；如果用户觉得列对不上，再调整映射重新调用 ${STAGE_IMPORT}。不要在正文里逐条复述账单。")
    }

    private fun specOf(args: JsonObject): TableImportSpec {
        val mode = args.str("mode").ifEmpty { if (looksAuto(args)) "auto" else "map" }
        return TableImportSpec(
            mode = mode,
            headerRow = args.int("header_row"),
            dataStart = args.int("data_start_row"),
            dateCol = args.str("date_col"),
            timeCol = args.str("time_col"),
            kindCol = args.str("kind_col"),
            amountCol = args.str("amount_col"),
            expenseCol = args.str("expense_col"),
            incomeCol = args.str("income_col"),
            categoryCol = args.str("category_col"),
            accountCol = args.str("account_col"),
            counterpartyCol = args.str("counterparty_col"),
            noteCol = args.str("note_col"),
            statusCol = args.str("status_col"),
            externalIdCol = args.str("external_id_col"),
            kindMap = args.map("kind_map"),
            signRule = args.str("sign_rule"),
            unit = args.str("unit").ifEmpty { "yuan" },
            defaultAccount = args.str("default_account"),
            categoryMap = args.map("category_map"),
            useCategory = args.bool("use_category", default = true),
        )
    }

    fun sourceName(source: String): String = when (source) {
        Source.WECHAT -> "微信支付"
        Source.ALIPAY -> "支付宝"
        Source.ICOST -> "iCost"
        Source.GENERIC -> "通用 CSV"
        Source.AI -> "AI 整理"
        Source.IMPORTED -> "账本 JSON"
        Source.MANUAL -> "手工记账"
        else -> source.ifBlank { "表格" }
    }

    /* ------------------------------ 参数读取 ------------------------------ */

    private fun JsonObject.str(key: String): String {
        val raw = this[key] ?: return ""
        return (raw as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    }

    private fun JsonObject.int(key: String): Int {
        val raw = this[key] ?: return 0
        val text = (raw as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return text.toIntOrNull() ?: text.toDoubleOrNull()?.toInt() ?: 0
    }

    private fun JsonObject.bool(key: String, default: Boolean): Boolean {
        val raw = this[key] ?: return default
        val text = (raw as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return when (text.lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> default
        }
    }

    private fun JsonObject.map(key: String): Map<String, String> {
        val obj = this[key] as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        obj.entries.forEach { (k, v) ->
            val text = (v as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (k.isNotBlank() && text.isNotEmpty()) out[k.trim()] = text
        }
        return out
    }
}
