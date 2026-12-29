package cn.neeto.stockpot.core.importer

import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Source
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 把「别的软件导出的 Excel / CSV」映射成账本认识的一行一行。
 *
 * 内置的 [BillParser] 只认微信 / 支付宝 / iCost / 标准通用 CSV 这几张脸；
 * 用户在别的记账软件、网银、笔记表格里导出的东西，表头千奇百怪，
 * 光靠猜列名会静默错位——所以这里不猜：
 * **列的含义由 AI 和用户确认后写在 [TableImportSpec] 里**，本地按这份映射把全部行读出来。
 *
 * 映射只描述「哪一列是什么」，不搬数据：几百上千行照样全量导入，模型不用逐行抄表。
 */
@Serializable
data class TableImportSpec(
    /** map：按下面的列映射解析；auto：直接交给内置解析器（微信 / 支付宝 / iCost / 通用 CSV） */
    val mode: String = "map",
    /** 表头在第几行（1 基，从 1 开始数）；0 表示自动探测 */
    val headerRow: Int = 0,
    /** 第一条数据在第几行（1 基）；0 表示表头下一行 */
    val dataStart: Int = 0,
    val dateCol: String = "",
    val timeCol: String = "",
    val kindCol: String = "",
    val amountCol: String = "",
    val expenseCol: String = "",
    val incomeCol: String = "",
    val categoryCol: String = "",
    val accountCol: String = "",
    val counterpartyCol: String = "",
    val noteCol: String = "",
    val statusCol: String = "",
    val externalIdCol: String = "",
    /** 收支列取值 → expense / income / transfer / skip（键忽略大小写与首尾空格） */
    val kindMap: Map<String, String> = emptyMap(),
    /** 只有一列金额且没有收支列时，正数代表什么：positive_expense / positive_income */
    val signRule: String = "",
    /** 金额单位：yuan（元，默认）/ cent（分） */
    val unit: String = "yuan",
    /** 没有账户列、或账户列空着时统一记到哪个账户 */
    val defaultAccount: String = "",
    /** 原始分类 → 账本里的分类（键忽略大小写） */
    val categoryMap: Map<String, String> = emptyMap(),
    /** 是否沿用表格里的分类列（能对上账本分类才用，对不上照旧走规则 / 猜测） */
    val useCategory: Boolean = true,
) {
    val isAuto: Boolean get() = mode.equals("auto", ignoreCase = true)
}

/** 读表结果：账单 + 给人看的映射说明 + 没读出来的行号（1 基）。 */
data class TableBuild(
    val bill: ParsedBill,
    val headerRow: Int,
    val header: List<String>,
    val totalRows: Int,
    val mappingNotes: List<String>,
    val ignoredSamples: List<Int>,
) {
    val ignored: Int get() = bill.ignored
}

object TableImport {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    /** 文件上限：再大的「账单」只会是导错了文件，读进内存也解析不动 */
    const val MAX_BYTES = 12 * 1024 * 1024
    private const val DIGEST_BUDGET = 11_000

    fun specToJson(spec: TableImportSpec): String = json.encodeToString(spec)

    fun specFromJson(raw: String): TableImportSpec? =
        runCatching { json.decodeFromString<TableImportSpec>(raw) }.getOrNull()

    /* ------------------------------ 读表 ------------------------------ */

    /** 旧版二进制 .xls（OLE2 复合文档），现有读取器只认识 .xlsx 的 zip */
    fun looksLikeLegacyXls(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

    fun looksLikeXlsx(bytes: ByteArray): Boolean = BillParser.isZip(bytes)

    /**
     * 把文件字节读成行 × 列。读不了（旧版 xls、坏压缩包、空文件）返回 null。
     * xlsx 只读第一张表（[XlsxReader] 的既有约定）。
     */
    fun readTable(bytes: ByteArray, fileName: String = ""): List<List<String>>? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        if (looksLikeLegacyXls(bytes)) return null
        if (looksLikeXlsx(bytes)) {
            val rows = XlsxReader.read(bytes) ?: return null
            return rows.ifEmpty { null }
        }
        val text = BillParser.decode(bytes)
        if (text.isBlank()) return null
        val trimmed = text.trimStart()
        // 账本 JSON / 其它结构化文本不走表格解析
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return null
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = if (firstLine.count { it == '\t' } > firstLine.count { it == ',' }) '\t' else ','
        val rows = Csv.rows(text, delimiter)
        return rows.ifEmpty { null }
    }

    /* ------------------------------ 摘要 ------------------------------ */

    private val HEADER_WORDS = listOf(
        "日期", "时间", "金额", "收入", "支出", "收支", "收/支", "类型", "分类", "类别",
        "交易", "摘要", "对方", "商户", "户名", "账户", "账号", "付款", "支付", "方式",
        "余额", "状态", "备注", "订单", "单号", "流水", "商品", "说明", "渠道", "币种",
        "借方", "贷方", "发生额", "记账", "消费", "用途", "附言",
    )

    /** 找表头行（0 基）。表头上方常有一堆标题和说明，靠「哪一行最像列名」来认。 */
    fun guessHeaderRow(rows: List<List<String>>): Int {
        var best = -1
        var bestScore = 0
        val limit = minOf(rows.size, 40)
        for (i in 0 until limit) {
            val cells = rows[i].map { it.trim() }.filter { it.isNotEmpty() }
            if (cells.size < 2) continue
            var score = 0
            var hits = 0
            for (cell in cells) {
                val keyword = HEADER_WORDS.any { cell == it || (cell.length <= 12 && cell.contains(it)) }
                when {
                    keyword -> { score += 3; hits++ }
                    looksLikeNumber(cell) || looksLikeDate(cell) -> score -= 3
                    cell.length <= 16 -> score += 1
                }
            }
            // 下一行得像个数据行，不然标题区里凑巧有一行长文字也会被当表头
            val next = rows.getOrNull(i + 1)?.count { it.isNotBlank() } ?: 0
            if (next >= 2 && hits >= 1 && score > bestScore) {
                bestScore = score
                best = i
            }
        }
        return best
    }

    private fun looksLikeNumber(text: String): Boolean {
        val t = text.trim().replace(",", "").replace("¥", "").replace("￥", "")
        if (t.isEmpty()) return false
        return t.toDoubleOrNull() != null
    }

    private fun looksLikeDate(text: String): Boolean = BillParser.normalizeDate(text) != null

    /**
     * 给模型的表格摘要：行数、前几行原样（带行号）、列概况。
     * 不把整张表塞进上下文——那是一份账单，不是一道题。
     */
    fun digest(rows: List<List<String>>, fileName: String = ""): String {
        if (rows.isEmpty()) return "【表格】空表"
        val colCount = minOf(rows.maxOf { it.size }, 16)
        val guessed = guessHeaderRow(rows)
        val headerIdx = if (guessed >= 0) guessed else 0
        val header = (0 until colCount).map { c -> cellAt(rows[headerIdx], c).ifEmpty { "（空）" } }

        fun line(i: Int): String {
            val cells = (0 until colCount).map { c ->
                val raw = cellAt(rows[i], c).replace("\n", " ").replace("|", "¦")
                if (raw.length > 28) raw.take(28) + "…" else raw.ifEmpty { "∅" }
            }
            val extra = if (rows[i].size > colCount) " …+${rows[i].size - colCount}列" else ""
            return "${i + 1}| " + cells.joinToString(" | ") + extra
        }

        // 列概况：每列有多少非空、最常出现的几个值
        val dataStart = headerIdx + 1
        val dataRows = (dataStart until rows.size).map { rows[it] }.filter { r -> r.any { it.isNotBlank() } }
        val profile = buildString {
            appendLine("列概况（以第 ${headerIdx + 1} 行为表头，下面共 ${dataRows.size} 行数据）：")
            for (c in 0 until colCount) {
                val values = dataRows.map { cellAt(it, c) }.filter { it.isNotEmpty() }
                val distinct = values.distinct()
                val samples = distinct.take(4).joinToString("、") { v -> if (v.length > 18) v.take(18) + "…" else v }
                append("第 ${c + 1} 列「${header[c]}」：非空 ${values.size}/${dataRows.size}")
                if (samples.isNotEmpty()) append("；例：$samples")
                if (distinct.size > 4) append(" 等 ${distinct.size} 种")
                appendLine()
            }
        }

        val out = StringBuilder()
        out.append("【表格摘要】")
        if (fileName.isNotBlank()) out.append("文件：").append(fileName).append(" · ")
        out.append("共 ${rows.size} 行 × 最多 ${rows.maxOf { it.size }} 列")
        if (guessed >= 0) out.append(" · 疑似表头在第 ${guessed + 1} 行") else out.append(" · 没找到明显的表头行")
        out.appendLine()
        out.appendLine("行号| 每列内容（∅ 表示空；超过 $colCount 列只显示前 $colCount 列）：")

        val budget = DIGEST_BUDGET - profile.length - 400
        var used = 0
        val sampleLineNumbers = LinkedHashSet<Int>()
        // 表头之前最多看 20 行，表头自己一定要给
        for (i in 0..minOf(headerIdx, rows.size - 1)) {
            if (i < headerIdx - 19) continue
            sampleLineNumbers += i
        }
        var taken = 0
        for (i in dataStart until rows.size) {
            if (rows[i].all { it.isBlank() }) continue
            sampleLineNumbers += i
            taken++
            if (taken >= 6) break
        }
        for (i in sampleLineNumbers.sorted()) {
            val text = line(i) + "\n"
            if (used + text.length > budget) {
                out.appendLine("…（后面的样例行略）")
                break
            }
            out.append(text)
            used += text.length
        }
        out.append(profile)
        return out.toString().take(DIGEST_BUDGET + 1000)
    }

    /* ------------------------------ 列定位 ------------------------------ */

    private fun cellAt(row: List<String>, index: Int): String =
        if (index < 0 || index >= row.size) "" else row[index].trim()

    private fun normHeader(text: String): String = text
        .trim()
        .removePrefix("\uFEFF")
        .lowercase()
        .replace(" ", "")
        .replace("\u3000", "")
        .replace("（", "(")
        .replace("）", ")")

    /** 把模型给的列引用（表头文字 / Excel 列字母 / #序号）落到 0 基列号；找不到抛异常。 */
    private fun resolveColumn(header: List<String>, maxCols: Int, ref: String, label: String): Int {
        val key = ref.trim()
        if (key.isEmpty()) return -1
        val nkey = normHeader(key)
        // 1) 表头文字完全相等
        header.forEachIndexed { i, name -> if (normHeader(name) == nkey) return i }
        // 2) 表头包含
        header.forEachIndexed { i, name ->
            val n = normHeader(name)
            if (n.isNotEmpty() && (n.contains(nkey) || nkey.contains(n))) return i
        }
        // 3) Excel 列字母 A / B / AA（只在上面都没对上时才算）
        if (Regex("^[A-Za-z]{1,3}$").matches(key)) {
            var value = 0
            for (ch in key.uppercase()) value = value * 26 + (ch - 'A' + 1)
            val idx = value - 1
            if (idx in 0 until maxCols) return idx
        }
        // 4) #3 / 3（1 基列号）
        val num = key.removePrefix("#").toIntOrNull()
        if (num != null && num in 1..maxCols) return num - 1

        throw IllegalArgumentException(
            "找不到 $label 对应的列「$key」。表头里能看到的列：" +
                header.mapIndexedNotNull { i, n -> n.takeIf { it.isNotBlank() }?.let { "第${i + 1}列「$it」" } }
                    .joinToString("、").ifEmpty { "（空）" },
        )
    }

    /* ------------------------------ 构建 ------------------------------ */

    private val skipWords = listOf("合计", "总计", "小计", "共", "汇总")

    fun buildBill(
        rows: List<List<String>>,
        spec: TableImportSpec,
        ledgerCategories: List<String> = emptyList(),
    ): TableBuild {
        require(rows.isNotEmpty()) { "表格是空的" }
        val maxCols = rows.maxOf { it.size }
        val headerIndex = when {
            spec.headerRow > 0 -> {
                if (spec.headerRow > rows.size) {
                    throw IllegalArgumentException("表头行 ${spec.headerRow} 超出范围：表格一共只有 ${rows.size} 行")
                }
                spec.headerRow - 1
            }
            else -> guessHeaderRow(rows).also {
                if (it < 0) throw IllegalArgumentException("没找到表头行，请用 header_row 指定表头在第几行（行号从 1 开始）")
            }
        }
        val header = (0 until maxCols).map { i -> cellAt(rows[headerIndex], i) }
        val startIndex = when {
            spec.dataStart > 0 -> {
                if (spec.dataStart > rows.size) {
                    throw IllegalArgumentException("数据起始行 ${spec.dataStart} 超出范围：表格一共只有 ${rows.size} 行")
                }
                (spec.dataStart - 1).coerceAtLeast(headerIndex + 1)
            }
            else -> headerIndex + 1
        }

        fun col(ref: String, label: String) = resolveColumn(header, maxCols, ref, label)

        val dateIdx = col(spec.dateCol, "日期（date_col）")
        if (dateIdx < 0) throw IllegalArgumentException("缺少 date_col：请告诉我是哪一列日期")
        val timeIdx = col(spec.timeCol, "时间（time_col）")
        val kindIdx = col(spec.kindCol, "收支（kind_col）")
        val amountIdx = col(spec.amountCol, "金额（amount_col）")
        val expenseIdx = col(spec.expenseCol, "支出（expense_col）")
        val incomeIdx = col(spec.incomeCol, "收入（income_col）")
        val categoryIdx = col(spec.categoryCol, "分类（category_col）")
        val accountIdx = col(spec.accountCol, "账户（account_col）")
        val counterpartyIdx = col(spec.counterpartyCol, "对方（counterparty_col）")
        val noteIdx = col(spec.noteCol, "备注（note_col）")
        val statusIdx = col(spec.statusCol, "状态（status_col）")
        val externalIdIdx = col(spec.externalIdCol, "单号（external_id_col）")

        val hasSplit = expenseIdx >= 0 || incomeIdx >= 0
        if (kindIdx < 0 && !hasSplit && amountIdx < 0) {
            throw IllegalArgumentException("缺少金额列：请提供 amount_col，或者 expense_col / income_col")
        }
        if (kindIdx < 0 && !hasSplit && amountIdx >= 0 &&
            spec.signRule != "positive_expense" && spec.signRule != "positive_income"
        ) {
            throw IllegalArgumentException(
                "这张表只有一列金额、没有收支列。请先问清用户正数代表支出还是收入，" +
                    "再设置 sign_rule=positive_expense 或 positive_income",
            )
        }

        val notes = ArrayList<String>()
        notes += "日期 ← ${nameOf(header, dateIdx)}"
        if (timeIdx >= 0) notes += "时间 ← ${nameOf(header, timeIdx)}"
        if (kindIdx >= 0) {
            notes += "收支 ← ${nameOf(header, kindIdx)}" +
                if (spec.kindMap.isNotEmpty()) "（映射 ${spec.kindMap.entries.joinToString("、") { "${it.key}→${it.value}" }.take(80)}）" else ""
        }
        if (amountIdx >= 0) {
            notes += "金额 ← ${nameOf(header, amountIdx)}" + when {
                kindIdx >= 0 -> ""
                hasSplit -> ""
                spec.signRule == "positive_expense" -> "（正数=支出）"
                spec.signRule == "positive_income" -> "（正数=收入）"
                else -> ""
            } + if (spec.unit == "cent") "（单位：分）" else ""
        }
        if (expenseIdx >= 0) notes += "支出 ← ${nameOf(header, expenseIdx)}"
        if (incomeIdx >= 0) notes += "收入 ← ${nameOf(header, incomeIdx)}"
        if (categoryIdx >= 0 && spec.useCategory) notes += "分类 ← ${nameOf(header, categoryIdx)}"
        if (accountIdx >= 0) notes += "账户 ← ${nameOf(header, accountIdx)}"
        if (spec.defaultAccount.isNotBlank()) notes += "默认账户：${spec.defaultAccount}"
        if (counterpartyIdx >= 0) notes += "对方 ← ${nameOf(header, counterpartyIdx)}"
        if (noteIdx >= 0) notes += "备注 ← ${nameOf(header, noteIdx)}"
        if (statusIdx >= 0) notes += "状态 ← ${nameOf(header, statusIdx)}"
        if (externalIdIdx >= 0) notes += "单号 ← ${nameOf(header, externalIdIdx)}"

        val kindMapNorm = spec.kindMap.entries.associate { it.key.trim().lowercase() to it.value.trim() }
        val categoryMapNorm = spec.categoryMap.entries.associate { it.key.trim().lowercase() to it.value.trim() }

        val buffer = ArrayList<ParsedRow>()
        var ignored = 0
        var total = 0
        val ignoredRows = ArrayList<Int>()

        for (rowIndex in startIndex until rows.size) {
            val row = rows[rowIndex]
            if (row.all { it.isBlank() }) continue
            val dateRaw = cellAt(row, dateIdx)
            val dateStamp = BillParser.normalizeDate(dateRaw)

            // 表格尾部的合计 / 小计行：不是账，也不算「忽略」
            if (dateStamp == null && isSummaryRow(row, dateRaw)) continue

            total++
            val lineNo = rowIndex + 1
            if (dateStamp == null) {
                ignored++
                if (ignoredRows.size < 8) ignoredRows += lineNo
                continue
            }
            val (date, baseTime) = BillParser.splitDateTime(dateStamp)
            val time = if (timeIdx >= 0) timeFromCell(cellAt(row, timeIdx)) ?: baseTime else baseTime

            var kind: String? = null
            val kindRaw = if (kindIdx >= 0) cellAt(row, kindIdx) else ""
            if (kindIdx >= 0) {
                val mapped = kindMapNorm[kindRaw.trim().lowercase()]
                kind = when {
                    mapped == null -> inferKind(kindRaw)
                    else -> canonicalKind(mapped)
                }
                if (mapped != null && canonicalKind(mapped) == null) {
                    // 显式映射成了「跳过 / 忽略」
                    if (mapped.equals("skip", true) || mapped.equals("ignore", true) ||
                        mapped == "忽略" || mapped == "跳过"
                    ) {
                        total--
                        continue
                    }
                }
                if (kind == null && kindRaw.isNotBlank()) {
                    // 收支列写了认不出的词：宁可报忽略，也别猜成支出
                    ignored++
                    if (ignoredRows.size < 8) ignoredRows += lineNo
                    continue
                }
                if (kind == null && !hasSplit) {
                    // 微信 / 支付宝里空白的收支格就是「不计收支」
                    kind = Kind.TRANSFER
                }
            }

            val status = if (statusIdx >= 0) cellAt(row, statusIdx) else ""
            if (status.isNotEmpty() && BillParser.statusIsClosed(status)) {
                ignored++
                if (ignoredRows.size < 8) ignoredRows += lineNo
                continue
            }
            val refunded = status.isNotEmpty() && BillParser.statusIsRefund(status)

            // 金额 + 方向
            var signedCents: Long? = null
            val expRaw = if (expenseIdx >= 0) cellAt(row, expenseIdx) else ""
            val incRaw = if (incomeIdx >= 0) cellAt(row, incomeIdx) else ""
            val amtRaw = if (amountIdx >= 0) cellAt(row, amountIdx) else ""
            if (hasSplit && kind == null) {
                // 没有收支列，靠「支出金额 / 收入金额」两列里哪一列有数来分方向
                kind = when {
                    clean(expRaw).isNotEmpty() && clean(incRaw).isEmpty() -> Kind.EXPENSE
                    clean(incRaw).isNotEmpty() && clean(expRaw).isEmpty() -> Kind.INCOME
                    clean(expRaw).isNotEmpty() || clean(incRaw).isNotEmpty() -> Kind.EXPENSE
                    amtRaw.isNotBlank() -> Kind.EXPENSE
                    else -> null
                }
            }
            if (kind == null && amountIdx >= 0) {
                // 单列金额 + 正负号含义
                signedCents = parseSignedCents(amtRaw, spec.unit)
                if (signedCents == null || signedCents == 0L) {
                    ignored++
                    if (ignoredRows.size < 8) ignoredRows += lineNo
                    continue
                }
                val positive = signedCents > 0
                kind = when (spec.signRule) {
                    "positive_income" -> if (positive) Kind.INCOME else Kind.EXPENSE
                    else -> if (positive) Kind.EXPENSE else Kind.INCOME
                }
            }
            if (kind == null) {
                ignored++
                if (ignoredRows.size < 8) ignoredRows += lineNo
                continue
            }
            if (signedCents == null) {
                val chosen = when {
                    hasSplit && kind == Kind.EXPENSE && clean(expRaw).isNotEmpty() -> expRaw
                    hasSplit && kind == Kind.INCOME && clean(incRaw).isNotEmpty() -> incRaw
                    hasSplit && clean(expRaw).isNotEmpty() -> expRaw
                    hasSplit && clean(incRaw).isNotEmpty() -> incRaw
                    amtRaw.isNotBlank() -> amtRaw
                    else -> ""
                }
                signedCents = parseSignedCents(chosen, spec.unit)
            }
            if (signedCents == null || signedCents == 0L) {
                ignored++
                if (ignoredRows.size < 8) ignoredRows += lineNo
                continue
            }
            val amount = kotlin.math.abs(signedCents)

            val rawCat = if (categoryIdx >= 0) clean(cellAt(row, categoryIdx)) else ""
            val hintRaw = rawCat
            var category = ""
            if (rawCat.isNotEmpty() && spec.useCategory && ledgerCategories.isNotEmpty()) {
                val mapped = categoryMapNorm[rawCat.lowercase()] ?: rawCat
                category = matchCategory(mapped, ledgerCategories)
            }

            val counterparty = if (counterpartyIdx >= 0) clean(cellAt(row, counterpartyIdx)) else ""
            val note = if (noteIdx >= 0) clean(cellAt(row, noteIdx)) else ""
            val externalId = if (externalIdIdx >= 0) clean(cellAt(row, externalIdIdx)) else ""
            val account = (if (accountIdx >= 0) clean(cellAt(row, accountIdx)) else "")
                .ifEmpty { spec.defaultAccount.trim() }

            val haystack = listOf(counterparty, note, hintRaw).filter { it.isNotEmpty() }.joinToString(" ")
            buffer += ParsedRow(
                date = date,
                time = time,
                kind = kind,
                amount = amount,
                category = category,
                account = account,
                counterparty = counterparty,
                note = note,
                externalId = externalId,
                selfRefunded = refunded && kind == Kind.EXPENSE,
                refundIncoming = refunded && kind != Kind.EXPENSE,
                haystack = haystack,
                hint = hintRaw,
            )
        }

        if (buffer.isEmpty()) {
            throw IllegalArgumentException(
                "按这份映射没有读出任何有效行（共检查 $total 行，跳过 $ignored 行）。" +
                    "检查表头行号、日期列、金额列、收支列是否对得上，或先看摘要里各列的示例值",
            )
        }

        return TableBuild(
            bill = ParsedBill(source = Source.AI, rows = buffer, ignored = ignored, detected = true),
            headerRow = headerIndex + 1,
            header = header,
            totalRows = total,
            mappingNotes = notes,
            ignoredSamples = ignoredRows,
        )
    }

    private fun nameOf(header: List<String>, index: Int): String =
        header.getOrNull(index)?.takeIf { it.isNotBlank() } ?: "第${index + 1}列"

    private fun isSummaryRow(row: List<String>, dateRaw: String): Boolean {
        if (BillParser.normalizeDate(dateRaw) != null) return false
        val cells = row.map { it.trim() }.filter { it.isNotEmpty() }
        if (cells.isEmpty()) return false
        // 全是「-」「/」「无数据」之类的占位行
        if (cells.all { it == "-" || it == "/" || it == "—" || it == "无" }) return true
        return cells.any { c -> skipWords.any { w -> c.replace(" ", "") == w || (c.length <= 8 && c.contains(w)) } }
    }

    /* ------------------------------ 解析小工具 ------------------------------ */

    /** 带符号的金额 → 分。`¥1,234.50`、`-32.5`、`(12.30)`、`32.50-` 都认。 */
    fun parseSignedCents(raw: String, unit: String = "yuan"): Long? {
        var text = raw.trim()
            .replace("\u00A0", "")
            .replace("，", ",")
            .replace("−", "-")
            .replace("－", "-")
            .replace("＋", "+")
        if (text.isEmpty()) return null
        var negative = false
        if (text.startsWith("(") && text.endsWith(")")) {
            negative = true
            text = text.substring(1, text.length - 1)
        }
        if (text.endsWith("-")) {
            negative = !negative
            text = text.dropLast(1)
        }
        val digits = text.filter { it.isDigit() || it == '.' || it == '-' || it == '+' }
        if (digits.isEmpty()) return null
        val minusCount = digits.count { it == '-' }
        if (minusCount > 1 || (minusCount == 1 && !digits.startsWith("-"))) return null
        val cleaned = digits.removePrefix("-").removePrefix("+")
        val value = cleaned.toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        if (digits.startsWith("-")) negative = !negative
        val sign = if (negative) -1.0 else 1.0
        return if (unit == "cent") Math.round(value * sign) else Math.round(value * 100.0 * sign)
    }

    /** `08:12:30`、`8:12`、Excel 时间小数 `0.34375` → `HH:mm`；认不出返回 null。 */
    fun timeFromCell(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.contains(':')) {
            val parts = text.split(':')
            val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
            val m = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            return "%02d:%02d".format(h, m)
        }
        val v = text.replace(',', '.').toDoubleOrNull() ?: return null
        if (v < 0.0 || v >= 1.0) return null
        val minutes = Math.round(v * 1440.0).toInt().coerceIn(0, 1439)
        return "%02d:%02d".format(minutes / 60, minutes % 60)
    }

    /** 收支列取值：先认英文 / 常见中文，认不出再按关键字猜。 */
    fun inferKind(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        BillParser.parseKind(t)?.let { return it }
        if (t == "/" || t == "-") return Kind.TRANSFER
        val lower = t.lowercase()
        return when {
            listOf("收入", "收款", "转入", "贷", "入账", "工资", "退款", "报销", "利息", "收益", "income", "credit", "cr").any { lower.contains(it) } -> Kind.INCOME
            listOf("支出", "付款", "消费", "转出", "借", "扣款", "还款", "缴费", "expense", "debit", "dr").any { lower.contains(it) } -> Kind.EXPENSE
            listOf("转账", "不计", "中性", "内部", "transfer").any { lower.contains(it) } -> Kind.TRANSFER
            else -> null
        }
    }

    private fun canonicalKind(raw: String): String? {
        val t = raw.trim().lowercase()
        return when {
            t in setOf("expense", "支出", "out", "debit", "dr", "借", "借方") -> Kind.EXPENSE
            t in setOf("income", "收入", "in", "credit", "cr", "贷", "贷方") -> Kind.INCOME
            t in setOf("transfer", "转账", "不计收支", "中性", "internal", "/", "-", "") -> Kind.TRANSFER
            else -> inferKind(raw)
        }
    }

    /** 原始分类 → 账本里的分类路径；对不上就返回空，让导入引擎走规则 / 猜测。 */
    fun matchCategory(raw: String, categories: List<String>): String {
        val t = raw.trim()
        if (t.isEmpty() || categories.isEmpty()) return ""
        categories.firstOrNull { it == t }?.let { return it }
        categories.firstOrNull { it.equals(t, ignoreCase = true) }?.let { return it }
        val norm = t.replace(" ", "")
        // 只写了叶子名（餐饮/外卖 → 外卖）
        val byLeaf = categories.filter { c ->
            val leaf = c.substringAfterLast('/')
            leaf == t || leaf.replace(" ", "") == norm || leaf.equals(t, ignoreCase = true)
        }
        if (byLeaf.size == 1) return byLeaf.first()
        // 平台分类写法不同但包含关键字（餐饮美食 → 餐饮）；要求至少两字，避免把单个字错配
        val byContains = categories.filter { c ->
            val leaf = c.substringAfterLast('/')
            val target = if (leaf.length >= 2) leaf else c
            target.length >= 2 && (t.contains(target, ignoreCase = true) || target.contains(t, ignoreCase = true))
        }
        return if (byContains.size == 1) byContains.first() else ""
    }

    private fun clean(raw: String): String {
        val trimmed = raw.trim().trim('\t').trim()
        return if (trimmed == "/" || trimmed == "-") "" else trimmed
    }
}
