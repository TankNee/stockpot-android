package cn.neeto.stockpot.core.importer

import cn.neeto.stockpot.core.model.CategoryDef
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TableImportTest {

    private val categories = listOf("餐饮", "餐饮/外卖", "交通", "购物", "工资", "退款")

    @Test
    fun `bank style table with title rows maps by header names`() {
        val rows = listOf(
            listOf("招商银行个人账户交易明细"),
            listOf("账号：6225********1234"),
            listOf("交易日期", "交易时间", "收入", "支出", "余额", "摘要", "对方户名", "流水号"),
            listOf("2026-11-01", "08:12", "", "32.50", "1234.00", "快捷支付", "瑞幸咖啡", "S001"),
            listOf("2026-11-01", "09:00", "8,000.00", "", "9234.00", "工资", "某公司", "S002"),
            listOf("合计", "", "8,000.00", "32.50", "9234.00", "", "", ""),
            listOf("", "", "", "", "", "", "", ""),
        )
        val spec = TableImportSpec(
            headerRow = 3,
            dateCol = "交易日期",
            timeCol = "交易时间",
            expenseCol = "支出",
            incomeCol = "收入",
            counterpartyCol = "对方户名",
            noteCol = "摘要",
            externalIdCol = "流水号",
            defaultAccount = "招商银行",
        )
        val build = TableImport.buildBill(rows, spec, categories)

        assertEquals(Source.AI, build.bill.source)
        assertEquals(3, build.headerRow)
        assertEquals(2, build.totalRows)
        assertEquals(0, build.ignored)
        assertEquals(2, build.bill.rows.size)

        val expense = build.bill.rows[0]
        assertEquals("2026-11-01", expense.date)
        assertEquals("08:12", expense.time)
        assertEquals(Kind.EXPENSE, expense.kind)
        assertEquals(3250L, expense.amount)
        assertEquals("瑞幸咖啡", expense.counterparty)
        assertEquals("快捷支付", expense.note)
        assertEquals("招商银行", expense.account)
        assertEquals("S001", expense.externalId)

        val income = build.bill.rows[1]
        assertEquals(Kind.INCOME, income.kind)
        assertEquals(800000L, income.amount)
        assertEquals("09:00", income.time)

        assertTrue(build.mappingNotes.any { it.contains("日期 ← 交易日期") })
        assertTrue(build.mappingNotes.any { it.startsWith("默认账户：招商银行") })
    }

    @Test
    fun `single signed amount column needs explicit sign rule`() {
        val rows = listOf(
            listOf("日期", "商户", "金额", "类别"),
            listOf("2026/11/05", "瑞幸", "-19.90", "餐饮美食"),
            listOf("2026/11/05", "工资", "8000", "工资收入"),
            listOf("2026/11/06", "退款", "20.50", "退款"),
        )
        val base = TableImportSpec(
            headerRow = 1,
            dateCol = "日期",
            amountCol = "金额",
            counterpartyCol = "商户",
            categoryCol = "类别",
        )
        try {
            TableImport.buildBill(rows, base, categories)
            fail("没写 sign_rule 应该报错，不能默认猜")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("sign_rule"))
        }

        val build = TableImport.buildBill(rows, base.copy(signRule = "positive_income"), categories)
        assertEquals(3, build.bill.rows.size)
        assertEquals(Kind.EXPENSE, build.bill.rows[0].kind)
        assertEquals(1990L, build.bill.rows[0].amount)
        assertEquals(Kind.INCOME, build.bill.rows[1].kind)
        assertEquals(800000L, build.bill.rows[1].amount)
        // 分类列对得上账本分类就沿用
        assertEquals("餐饮", build.bill.rows[0].category)
        assertEquals("工资", build.bill.rows[1].category)
        assertTrue(build.mappingNotes.any { it.contains("正数=收入") })

        // 反过来：正数是支出，负数才是收入
        val flipped = TableImport.buildBill(rows, base.copy(signRule = "positive_expense"), categories)
        assertEquals(Kind.INCOME, flipped.bill.rows[0].kind)
        assertEquals(Kind.EXPENSE, flipped.bill.rows[1].kind)
    }

    @Test
    fun `kind map can skip rows and closed status is ignored while refunds are kept`() {
        val rows = listOf(
            listOf("记账日", "金额(元)", "借贷", "交易摘要", "对方", "状态"),
            listOf("2026-11-03", "100.00", "借", "消费", "超市", "交易成功"),
            listOf("2026-11-03", "200.00", "贷", "工资", "公司", "交易成功"),
            listOf("2026-11-03", "50.00", "转", "内部划转", "本人", "交易成功"),
            listOf("2026-11-03", "30.00", "借", "消费", "便利店", "交易关闭"),
            listOf("2026-11-04", "20.00", "借", "退款", "某店", "退款成功"),
        )
        val spec = TableImportSpec(
            headerRow = 1,
            dateCol = "记账日",
            amountCol = "金额(元)",
            kindCol = "借贷",
            kindMap = mapOf("借" to "expense", "贷" to "income", "转" to "skip"),
            counterpartyCol = "对方",
            noteCol = "交易摘要",
            statusCol = "状态",
        )
        val build = TableImport.buildBill(rows, spec, categories)
        assertEquals(3, build.bill.rows.size)
        // 冲正是 skip（既不导入也不算忽略），关闭的那行算忽略
        assertEquals(1, build.ignored)
        assertEquals(listOf(5), build.ignoredSamples)
        assertEquals(Kind.EXPENSE, build.bill.rows[0].kind)
        assertEquals(Kind.INCOME, build.bill.rows[1].kind)
        assertTrue(build.bill.rows[2].selfRefunded)
        assertEquals(2000L, build.bill.rows[2].amount)
    }

    @Test
    fun `csv and tsv text and gbk bytes can be read`() {
        val tsv = "日期\t金额\t备注\n2026-11-01\t12.50\t早餐\n"
        val tsvRows = TableImport.readTable(tsv.toByteArray(), "a.tsv")
        assertNotNull(tsvRows)
        assertEquals(2, tsvRows!!.size)
        assertEquals("12.50", tsvRows[1][1])

        val gbk = "日期,商户,金额\n2026-11-01,瑞幸,19.90\n".toByteArray(charset("GB18030"))
        val gbkRows = TableImport.readTable(gbk, "b.csv")
        assertNotNull(gbkRows)
        assertEquals("瑞幸", gbkRows!![1][1])
        assertEquals("19.90", gbkRows[1][2])

        assertNull(TableImport.readTable(ByteArray(0), "empty.csv"))
        assertNull(TableImport.readTable(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()), "old.xls"))
    }

    @Test
    fun `digest shows line numbers header guess and column profile`() {
        val rows = listOf(
            listOf("某某记账 App 导出"),
            listOf("导出时间：2026-11-30"),
            listOf("日期", "金额", "备注"),
            listOf("2026-11-01", "12.50", "早餐"),
            listOf("2026-11-02", "88.00", "买菜"),
            listOf("2026-11-03", "6.00", "地铁"),
        )
        val header = TableImport.guessHeaderRow(rows)
        assertEquals(2, header)

        val text = TableImport.digest(rows, "某App.xlsx")
        assertTrue(text.contains("疑似表头在第 3 行"))
        assertTrue(text.contains("3| 日期 | 金额 | 备注"))
        assertTrue(text.contains("4| 2026-11-01 | 12.50 | 早餐"))
        assertTrue(text.contains("第 2 列「金额」"))
        assertTrue(text.contains("12.50、88.00、6.00"))
    }

    @Test
    fun `signed amounts times and category matching tolerate common formats`() {
        assertEquals(123450L, TableImport.parseSignedCents("\"¥1,234.50\""))
        assertEquals(-3250L, TableImport.parseSignedCents("(32.50)"))
        assertEquals(-1990L, TableImport.parseSignedCents("19.90-"))
        assertEquals(1234L, TableImport.parseSignedCents("1,234", "cent"))
        assertNull(TableImport.parseSignedCents("--"))
        assertNull(TableImport.parseSignedCents("abc"))

        assertEquals("08:12", TableImport.timeFromCell("8:12:30"))
        assertEquals("06:00", TableImport.timeFromCell("0.25"))
        assertNull(TableImport.timeFromCell("2.5"))

        assertEquals("餐饮", TableImport.matchCategory("餐饮美食", categories))
        assertEquals("餐饮/外卖", TableImport.matchCategory("外卖", categories))
        assertEquals("", TableImport.matchCategory("不存在的分类", categories))
    }

    @Test
    fun `apply keeps mapped category for ai source and adds new account`() {
        val ledger = Ledger(
            categories = listOf(
                CategoryDef("餐饮"),
                CategoryDef("外卖", parent = "餐饮"),
                CategoryDef("交通"),
            ),
        )
        val rows = listOf(
            listOf("日期", "金额", "方向", "分类", "账户", "商户"),
            listOf("2026-11-01", "25.00", "支出", "外卖", "零钱", "美团"),
        )
        val spec = TableImportSpec(
            headerRow = 1,
            dateCol = "日期",
            amountCol = "金额",
            kindCol = "方向",
            categoryCol = "分类",
            accountCol = "账户",
            counterpartyCol = "商户",
        )
        val bill = TableImport.buildBill(rows, spec, ledger.categories.map { it.path }).bill
        assertEquals("餐饮/外卖", bill.rows[0].category)
        assertEquals("零钱", bill.rows[0].account)

        val outcome = ImportEngine.apply(ledger, bill, "外卖账单.csv")
        assertEquals(1, outcome.added)
        assertEquals(Source.AI, outcome.source)
        assertEquals("餐饮/外卖", outcome.ledger.entries[0].category)
        assertEquals(Source.AI, outcome.ledger.entries[0].source)
        assertTrue(outcome.ledger.accounts.contains("零钱"))

        // 再导一遍同一份文件：按去重键全部跳过
        val again = ImportEngine.apply(outcome.ledger, bill, "外卖账单.csv")
        assertEquals(0, again.added)
        assertEquals(1, again.duplicates)
    }
}
