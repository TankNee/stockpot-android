package cn.neeto.stockpot.core.data

import cn.neeto.stockpot.core.importer.BillParser
import cn.neeto.stockpot.core.importer.ImportEngine
import cn.neeto.stockpot.core.importer.ParsedBill
import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Holding
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Stock
import cn.neeto.stockpot.core.model.StockAccount
import cn.neeto.stockpot.core.model.Wallet
import cn.neeto.stockpot.core.model.emptyLedger
import cn.neeto.stockpot.core.model.normalized
import cn.neeto.stockpot.core.model.signedBalance
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {

    private val header = listOf(
        "交易时间", "交易对方", "商品", "收/支", "金额", "支付方式", "当前状态", "交易单号",
    )

    private fun rows(vararg data: List<String>) = ParsedBill(
        source = "wechat",
        rows = data.mapNotNull { row ->
            BillParser.parseRows(listOf(header, row)).rows.firstOrNull()
        },
        detected = true,
    )

    @Test
    fun `refunds reduce the effective cost without a second row`() {
        val bill = rows(
            listOf("2026-11-01 10:00", "淘宝", "耳机", "支出", "99.00", "零钱", "已全额退款", "W1"),
        )
        val entry = ImportEngine.apply(emptyLedger(), bill, "a.xlsx").ledger.entries.first()
        assertEquals(9900L, entry.amount)
        assertEquals(9900L, entry.refundedAmount)
        assertEquals(0L, entry.effectiveAmount)
    }

    @Test
    fun `separate refund row is matched to the purchase`() {
        val ledger = emptyLedger()
        val purchase = rows(
            listOf("2026-11-01 10:00", "京东", "键盘", "支出", "300.00", "零钱", "支付成功", "W1"),
        )
        val afterPurchase = ImportEngine.apply(ledger, purchase, "a.xlsx").ledger
        val refund = rows(
            listOf("2026-11-03 09:00", "京东", "键盘", "收入", "300.00", "零钱", "退款", "W2"),
        )
        val outcome = ImportEngine.apply(afterPurchase, refund, "b.xlsx")
        assertEquals(1, outcome.refundsLinked)
        assertEquals(2, outcome.ledger.entries.size)
        val linked = outcome.ledger.entries.first { it.externalId == "W1" }
        assertEquals(30000L, linked.refundedAmount)
        // 退款行留着，两边互相指认，点一下能跳到对面
        val refundRow = outcome.ledger.entries.first { it.externalId == "W2" }
        assertEquals(linked.id, refundRow.refundLinkId)
        assertEquals(refundRow.id, linked.refundLinkId)
        assertTrue(refundRow.excluded)
        // 钱只算一次：合计是 0，不是 -300 + 300
        assertEquals(0L, LedgerMath.summarize(outcome.ledger.entries, "2026-11").expense)
        assertEquals(0L, LedgerMath.summarize(outcome.ledger.entries, "2026-11").income)
    }

    @Test
    fun `linking a refund by hand keeps the net the same and unlinking restores it`() {
        fun spend(id: String, amount: Long) = Entry(
            id = id, date = "2026-11-01", kind = Kind.EXPENSE, amount = amount, category = "购物",
        )
        fun refund(id: String, amount: Long) = Entry(
            id = id, date = "2026-11-05", kind = Kind.INCOME, amount = amount, category = "退款",
        )
        val ledger = emptyLedger().copy(entries = listOf(spend("e1", 30_000), refund("r1", 10_000)))
        val before = LedgerMath.allTimeNet(ledger.entries)
        assertEquals(-30_000L + 10_000L, before)

        val linked = LedgerOps.linkRefund(ledger, "e1", "r1")
        assertEquals("r1", linked.entries.first { it.id == "e1" }.refundLinkId)
        assertEquals("e1", linked.entries.first { it.id == "r1" }.refundLinkId)
        assertEquals(10_000L, linked.entries.first { it.id == "e1" }.refundedAmount)
        // 退款行改为不计入，支出只算剩下的 200：净额还是 -200
        assertEquals(-20_000L, LedgerMath.allTimeNet(linked.entries))

        val unlinked = LedgerOps.unlinkRefund(linked, "r1")
        assertEquals("", unlinked.entries.first { it.id == "e1" }.refundLinkId)
        assertEquals(0L, unlinked.entries.first { it.id == "e1" }.refundedAmount)
        assertEquals(-20_000L, LedgerMath.allTimeNet(unlinked.entries))
    }

    @Test
    fun `refund overview splits pending refunds, refundable expenses and pairs`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 30_000),
                // 已经退完的支出不该出现在「可退」里
                Entry(id = "e2", date = "2026-11-02", kind = Kind.EXPENSE, amount = 5_000, refundedAmount = 5_000),
                Entry(
                    id = "e3", date = "2026-11-03", kind = Kind.EXPENSE, amount = 12_000,
                    refundedAmount = 6_000, refundLinkId = "r2",
                ),
                Entry(id = "r1", date = "2026-11-05", kind = Kind.INCOME, amount = 10_000, category = "退款", excluded = true),
                Entry(
                    id = "r2", date = "2026-11-06", kind = Kind.INCOME, amount = 6_000,
                    category = "退款", excluded = true, refundLinkId = "e3",
                ),
                // 账户互转也是「不计入合计」，但它不是退款
                Entry(id = "t1", date = "2026-11-07", kind = Kind.TRANSFER, amount = 1_000, excluded = true),
            ),
        )
        val overview = LedgerOps.refundOverview(ledger)
        assertEquals(listOf("r1"), overview.pendingRefunds.map { it.id })
        assertEquals(listOf("e3", "e1"), overview.openExpenses.map { it.id })
        assertEquals(listOf("e3"), overview.pairs.map { it.expense.id })
        assertEquals("r2", overview.pairs.single().refund.id)
    }

    @Test
    fun `manual pairing can look past a mismatched amount`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 25_000),
                Entry(id = "r1", date = "2026-11-03", kind = Kind.INCOME, amount = 30_000, category = "退款", excluded = true),
            ),
        )
        val expense = ledger.entries.first { it.id == "e1" }
        // 默认只认分毫不差的；多退的 50 块得人来判断
        assertTrue(LedgerOps.refundCandidates(ledger, expense).isEmpty())
        assertTrue(LedgerOps.refundCandidates(ledger, expense, match = LedgerOps.RefundMatch.Partial).isEmpty())
        assertEquals(
            listOf("r1"),
            LedgerOps.refundCandidates(ledger, expense, match = LedgerOps.RefundMatch.Any).map { it.id },
        )
    }

    @Test
    fun `auto pairing only takes unambiguous exact matches`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 10_000),
                Entry(id = "e2", date = "2026-11-02", kind = Kind.EXPENSE, amount = 20_000),
                Entry(id = "r1", date = "2026-11-03", kind = Kind.INCOME, amount = 10_000, category = "退款", excluded = true),
                Entry(id = "r2", date = "2026-11-04", kind = Kind.INCOME, amount = 15_000, category = "退款", excluded = true),
            ),
        )
        val (next, count) = LedgerOps.autoPairRefunds(ledger)
        assertEquals(1, count)
        assertEquals("r1", next.entries.first { it.id == "e1" }.refundLinkId)
        assertEquals(10_000L, next.entries.first { it.id == "e1" }.refundedAmount)
        // 150 那笔没有金额刚好的消费，留着让人挑
        assertEquals("", next.entries.first { it.id == "r2" }.refundLinkId)
        assertEquals(-20_000L, LedgerMath.allTimeNet(next.entries))
    }

    @Test
    fun `auto pairing skips the refund when two expenses look the same`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 10_000),
                Entry(id = "e2", date = "2026-11-02", kind = Kind.EXPENSE, amount = 10_000),
                Entry(id = "r1", date = "2026-11-03", kind = Kind.INCOME, amount = 10_000, category = "退款", excluded = true),
            ),
        )
        val (next, count) = LedgerOps.autoPairRefunds(ledger)
        assertEquals(0, count)
        assertEquals("", next.entries.first { it.id == "r1" }.refundLinkId)
    }

    @Test
    fun `deleting a refund row gives the money back to the purchase`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 30_000),
                Entry(id = "r1", date = "2026-11-05", kind = Kind.INCOME, amount = 10_000),
            ),
        )
        val linked = LedgerOps.linkRefund(ledger, "e1", "r1")
        val after = LedgerOps.deleteEntry(linked, "r1")
        assertEquals(1, after.entries.size)
        val expense = after.entries.single()
        assertEquals(0L, expense.refundedAmount)
        assertEquals("", expense.refundLinkId)
        assertEquals(-30_000L, LedgerMath.allTimeNet(after.entries))
    }

    @Test
    fun `refund candidates only show unlinked rows that fit`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 30_000),
                Entry(id = "small", date = "2026-11-02", kind = Kind.INCOME, amount = 10_000),
                Entry(id = "big", date = "2026-11-02", kind = Kind.INCOME, amount = 50_000),
                // 金额正好，但已经配给别人了
                Entry(id = "taken", date = "2026-11-03", kind = Kind.INCOME, amount = 30_000, refundLinkId = "x"),
            ),
        )
        val expense = ledger.entries.first { it.id == "e1" }
        // 默认只认金额分毫不差的：30 块这笔没有可配的（正好那笔已被占）
        assertTrue(LedgerOps.refundCandidates(ledger, expense).isEmpty())
        // 放宽到部分退款，10 块那笔才出现；50 块比花的还多，只在「全部」里
        assertEquals(
            listOf("small"),
            LedgerOps.refundCandidates(ledger, expense, match = LedgerOps.RefundMatch.Partial).map { it.id },
        )
        assertEquals(
            listOf("small", "big"),
            LedgerOps.refundCandidates(ledger, expense, match = LedgerOps.RefundMatch.Any).map { it.id },
        )

        // 退款行反过来：默认挑剩下余额正好等于这笔退款的消费
        val refundRow = ledger.entries.first { it.id == "small" }
        assertTrue(LedgerOps.refundCandidates(ledger, refundRow).isEmpty())
        assertEquals(
            listOf("e1"),
            LedgerOps.refundCandidates(ledger, refundRow, match = LedgerOps.RefundMatch.Partial).map { it.id },
        )
    }

    @Test
    fun `a refund never picks an expense smaller than itself`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                // 比退款还小的那笔永远配不上，连「全部」档也得挡掉
                Entry(id = "small", date = "2026-11-01", kind = Kind.EXPENSE, amount = 5_000),
                Entry(id = "same", date = "2026-11-02", kind = Kind.EXPENSE, amount = 20_000),
                Entry(id = "big", date = "2026-11-01", kind = Kind.EXPENSE, amount = 30_000),
                Entry(
                    id = "refund", date = "2026-11-05", kind = Kind.INCOME,
                    amount = 20_000, category = "退款",
                ),
            ),
        )
        val refund = ledger.entries.first { it.id == "refund" }

        // 金额一致：只有剩下的钱正好等于退款的那笔
        assertEquals(listOf("same"), LedgerOps.refundCandidates(ledger, refund).map { it.id })
        // 全部：50 块那笔不出现；正好对上的排前面，其次花得多的
        assertEquals(
            listOf("same", "big"),
            LedgerOps.refundCandidates(ledger, refund, match = LedgerOps.RefundMatch.Any).map { it.id },
        )
        assertEquals(
            listOf("same", "big"),
            LedgerOps.refundCandidates(ledger, refund, match = LedgerOps.RefundMatch.Partial).map { it.id },
        )
    }

    @Test
    fun `fund earnings and money moving are not refunds`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 10_000),
                // 余额宝的收益发放：是收入、也不计入合计，但它是本金在生息
                Entry(
                    id = "y1", date = "2026-11-02", kind = Kind.INCOME, amount = 128,
                    category = "理财收益", counterparty = "余额宝", excluded = true,
                ),
                // 换个口袋放钱，也不是退款
                Entry(
                    id = "y2", date = "2026-11-03", kind = Kind.INCOME, amount = 5_000,
                    category = "其他", note = "余额宝转出", excluded = true,
                ),
                // 标了不计入、但既不是退款也不像退款的收入，不该混进来
                Entry(id = "y3", date = "2026-11-03", kind = Kind.INCOME, amount = 2_000, excluded = true),
                // 真退款还留着
                Entry(id = "r1", date = "2026-11-04", kind = Kind.INCOME, amount = 3_000, category = "退款", excluded = true),
            ),
        )
        assertEquals(listOf("r1"), LedgerOps.refundOverview(ledger).pendingRefunds.map { it.id })

        // 挑对面的时候也不该把余额宝的收益摆出来（没写分类的 y3 还能当候选，让人自己认）
        val expense = ledger.entries.first { it.id == "e1" }
        val loose = LedgerOps.refundCandidates(ledger, expense, match = LedgerOps.RefundMatch.Any).map { it.id }
        assertTrue(loose.none { it == "y1" || it == "y2" })
        assertTrue(loose.contains("r1"))
    }

    @Test
    fun `reimporting the same bill adds nothing`() {
        val bill = rows(
            listOf("2026-11-01 10:00", "瑞幸", "咖啡", "支出", "19.50", "零钱", "支付成功", "W9"),
        )
        val first = ImportEngine.apply(emptyLedger(), bill, "a.xlsx")
        val second = ImportEngine.apply(first.ledger, bill, "a.xlsx")
        assertEquals(1, first.added)
        assertEquals(0, second.added)
        assertEquals(1, second.duplicates)
        assertEquals(1, second.ledger.entries.size)
    }

    @Test
    fun `keywords file the row into a leaf category`() {
        val bill = rows(
            listOf("2026-11-01 08:00", "瑞幸咖啡", "生椰拿铁", "支出", "19.50", "零钱", "支付成功", "W1"),
        )
        val entry = ImportEngine.apply(emptyLedger(), bill, "a.xlsx").ledger.entries.first()
        assertEquals("餐饮/咖啡", entry.category)
        assertTrue(entry.categoryLocked.not())
    }

    @Test
    fun `summary ignores excluded and archived rows`() {
        val ledger = emptyLedger()
        var next = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(
                EntryInput(date = "2026-11-01", amount = 10000, category = "餐饮", kind = "expense"),
            ),
        )
        next = LedgerOps.withEntry(
            next,
            LedgerOps.entry(
                EntryInput(date = "2026-11-02", amount = 5000, category = "餐饮", kind = "expense", excluded = true),
            ),
        )
        next = LedgerOps.withEntry(
            next,
            LedgerOps.entry(
                EntryInput(date = "2026-11-03", amount = 200000, category = "工资", kind = "income"),
            ),
        )
        val summary = LedgerMath.summarize(next.entries, "2026-11")
        assertEquals(10000L, summary.expense)
        assertEquals(200000L, summary.income)
        assertEquals(190000L, summary.net)
        assertEquals(2, summary.count)
    }

    @Test
    fun `daily trend buckets by day and ignores other months`() {
        var ledger = emptyLedger()
        ledger = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(EntryInput(date = "2026-11-01", amount = 1000, category = "餐饮", kind = "expense")),
        )
        ledger = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(EntryInput(date = "2026-11-01", amount = 2500, category = "交通", kind = "expense")),
        )
        ledger = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(EntryInput(date = "2026-12-01", amount = 9900, category = "餐饮", kind = "expense")),
        )
        val trend = LedgerMath.dailyTrend(ledger.entries, "2026-11")
        assertEquals(30, trend.size)
        assertEquals(3500L, trend[0].expense)
        assertEquals(0L, trend[1].expense)
    }

    @Test
    fun `deleting a project detaches rows but keeps them`() {
        var ledger = emptyLedger()
        ledger = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(EntryInput(date = "2026-11-01", amount = 1000, category = "餐饮", kind = "expense")),
        )
        val (projects, id) = LedgerOps.addProject(ledger.projects, "出差", "", "", "")
        ledger = ledger.copy(projects = projects)
        ledger = LedgerOps.attach(ledger, id, setOf(ledger.entries.first().id))
        assertEquals(id, ledger.entries.first().projectId)
        ledger = LedgerOps.deleteProject(ledger, id)
        assertEquals(1, ledger.entries.size)
        assertEquals("", ledger.entries.first().projectId)
        assertTrue(ledger.projects.isEmpty())
    }

    @Test
    fun `learn category creates the missing parent`() {
        val categories = LedgerOps.learnCategory(emptyLedger().categories, "宠物/猫粮", "expense")
        assertNotNull(categories.firstOrNull { it.path == "宠物" })
        assertNotNull(categories.firstOrNull { it.path == "宠物/猫粮" })
    }

    @Test
    fun `新建分类可以指定图标，不指定就按分类名兜一个`() {
        val picked = LedgerOps.addCategory(emptyLedger().categories, "猫粮", "宠物", "expense", "pet")
        assertEquals("pet", picked.first { it.path == "宠物/猫粮" }.icon)

        // 没指定时跟着分组走（宠物 → pet），和界面上的默认显示一致
        val auto = LedgerOps.addCategory(emptyLedger().categories, "猫粮", "宠物", "expense")
        assertEquals("pet", auto.first { it.path == "宠物/猫粮" }.icon)
    }

    @Test
    fun `改名撞上已有分类就原样不动`() {
        val ledger = emptyLedger()
        val dinner = ledger.categories.first { it.path == "餐饮/晚餐" }
        // 餐饮下面已经有「午餐」，改叫午餐会撞上
        val same = LedgerOps.renameCategory(ledger, dinner, "午餐", "餐饮", "expense")
        assertEquals(ledger.categories, same.categories)

        // 换个不撞的名字照常改
        val moved = LedgerOps.renameCategory(ledger, dinner, "夜宵", "餐饮", "expense")
        assertNotNull(moved.categories.firstOrNull { it.path == "餐饮/夜宵" })
    }

    @Test
    fun `分类树按路径去重，同名分组只出现一次`() {
        val ledger = emptyLedger()
        val dup = ledger.copy(
            categories = ledger.categories + ledger.categories.first { it.path == "餐饮" },
        )
        val tree = dup.categoryTree()
        assertEquals(1, tree.count { it.first.path == "餐饮" })
    }

    @Test
    fun `改分类时能换图标，不传就保留原来那个`() {
        var ledger = emptyLedger()
        ledger = ledger.copy(
            categories = ledger.categories.map {
                if (it.path == "餐饮/咖啡") it.copy(icon = "coffee") else it
            },
        )
        val coffee = ledger.categories.first { it.path == "餐饮/咖啡" }

        val kept = LedgerOps.renameCategory(ledger, coffee, "拿铁", "餐饮", "expense")
        assertEquals("coffee", kept.categories.first { it.path == "餐饮/拿铁" }.icon)

        val changed = LedgerOps.renameCategory(ledger, coffee, "拿铁", "餐饮", "expense", "drink")
        assertEquals("drink", changed.categories.first { it.path == "餐饮/拿铁" }.icon)
    }

    @Test
    fun `renaming a group moves its entries and rules`() {
        var ledger = emptyLedger()
        ledger = LedgerOps.withEntry(
            ledger,
            LedgerOps.entry(EntryInput(date = "2026-11-01", amount = 2200, category = "餐饮/咖啡", kind = "expense")),
        )
        val group = ledger.categories.first { it.path == "餐饮" }
        val renamed = LedgerOps.renameCategory(ledger, group, "吃饭", "", "expense")
        assertEquals("吃饭/咖啡", renamed.entries.first().category)
        assertNotNull(renamed.categories.firstOrNull { it.path == "吃饭/咖啡" })
        assertTrue(renamed.categories.none { it.path == "餐饮/咖啡" })
    }

    @Test
    fun `date picker millis round trip in utc`() {
        val date = "2026-11-23"
        assertEquals(date, Fmt.fromEpochMillis(Fmt.epochMillis(date)))
        // DatePicker 的毫秒是 UTC 零点：东八区的本地零点会少一天
        assertEquals(0L, Fmt.epochMillis(date) % 86_400_000L)
    }

    @Test
    fun `parse yuan accepts messy input`() {
        assertEquals(1250L, Fmt.parseYuan("12.5"))
        assertEquals(1250L, Fmt.parseYuan("¥12.50"))
        assertEquals(0L, Fmt.parseYuan("0"))
        assertEquals(null, Fmt.parseYuan(""))
        assertEquals(-23860L, Fmt.parseYuan("-238.6"))
        assertEquals(1250L, Fmt.parseYuan("12..5"))
    }

    @Test
    fun `money formatting keeps grouping and cents`() {
        assertEquals("0.00", Fmt.cents(0))
        assertEquals("0.05", Fmt.cents(5))
        assertEquals("12.50", Fmt.cents(1250))
        assertEquals("1,234.56", Fmt.cents(123456))
        assertEquals("1,000,000.00", Fmt.cents(100_000_000))
        assertEquals("¥12.50", Fmt.yuan(1250))
        assertEquals("+¥12.50", Fmt.yuan(1250, signed = true))
        assertEquals("-¥12.50", Fmt.yuan(-1250))
    }

    @Test
    fun `compact amount reads well on calendar cells`() {
        assertEquals("0", Fmt.compact(0))
        assertEquals("8", Fmt.compact(800))
        assertEquals("8.5", Fmt.compact(850))
        assertEquals("123", Fmt.compact(12_300))
        assertEquals("123.5", Fmt.compact(12_345))
        assertEquals("1.2k", Fmt.compact(123_456))
        assertEquals("23k", Fmt.compact(2_300_000))
        assertEquals("1.2m", Fmt.compact(123_456_789))
    }

    @Test
    fun `short date and day label stay cheap but correct`() {
        assertEquals("11-23", Fmt.shortDate("2026-11-23"))
        assertEquals("坏日期", Fmt.shortDate("坏日期"))
        assertEquals("11月23日 周一", Fmt.dayLabel("2026-11-23"))
        assertEquals("周一", Fmt.weekday("2026-11-23"))
    }

    @Test
    fun `desktop ledger json opens, keeps unknown fields ignorable and round trips`() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }
        val legacy = """
            {
              "entries": [
                {"id":"e1","date":"2026-11-01","kind":"expense","amount":1234,
                 "category":"餐饮","createdAt":"2026-11-01T10:00:00Z","unknownFutureField":1}
              ],
              "categories": ["餐饮", "交通"],
              "schemaVersion": 4
            }
        """.trimIndent()
        val ledger = json.decodeFromString<Ledger>(legacy)
        assertEquals(2, ledger.categories.size)
        assertEquals("餐饮", ledger.categories[0].name)
        assertEquals(1234L, ledger.entries[0].amount)

        val encoded = json.encodeToString(Ledger.serializer(), ledger)
        assertTrue(encoded.contains("\"amount\": 1234"))
        val again = json.decodeFromString<Ledger>(encoded)
        assertEquals(1, again.entries.size)
        assertEquals("餐饮", again.entries[0].category)
    }

    // 信用卡填的是「下月待还」，用户不会自己加负号，载入时统一翻成负债
    @Test
    fun `信用卡填的正数在载入时翻成负债`() {
        val ledger = emptyLedger().copy(
            wallets = listOf(
                Wallet(id = "w1", name = "招行信用卡", kind = "credit", balance = 884_142),
                Wallet(id = "w2", name = "储蓄卡", kind = "debit", balance = 100_000),
            ),
        )
        val fixed = ledger.normalized()
        assertEquals(-884_142L, fixed.wallets[0].balance)
        assertEquals(100_000L, fixed.wallets[1].balance)
        // 净资产把欠款扣掉
        assertEquals(100_000L - 884_142L, fixed.wallets.sumOf { it.balance })
        // 已经记成负数的原样保留
        assertEquals(-884_142L, fixed.normalized().wallets[0].balance)
        assertEquals(-884_142L, fixed.wallets[0].signedBalance())
        // 非信用卡的负余额（比如透支）不动
        assertEquals(-50_000L, Wallet(id = "w3", name = "余额", kind = "debit", balance = -50_000).signedBalance())
    }

    // 同步合并会留下「有持仓、没这只票」的孤儿：列表里看不到，市值和持仓数却还算着它
    @Test
    fun `找不到股票的持仓在载入时被清掉`() {
        val ledger = emptyLedger().copy(
            stocks = listOf(Stock(id = "sh601899", code = "601899", name = "紫金矿业")),
            stockAccounts = listOf(
                StockAccount(
                    id = "acc1",
                    name = "财通证券",
                    entries = mapOf(
                        "sh601899" to Holding(costE4 = 2_937_500, shares = 200.0),
                        "sh600000" to Holding(costE4 = 10_000_000, shares = 1000.0),
                    ),
                ),
            ),
        )
        val fixed = ledger.normalized().stockAccounts.single()
        assertEquals(setOf("sh601899"), fixed.entries.keys)
        assertEquals(1, fixed.holdingCount)
    }

    @Test
    fun `持仓都对得上时原样保留`() {
        val ledger = emptyLedger().copy(
            stocks = listOf(Stock(id = "sh601899", code = "601899")),
            stockAccounts = listOf(
                StockAccount(
                    id = "acc1",
                    name = "财通证券",
                    entries = mapOf("sh601899" to Holding(costE4 = 2_937_500, shares = 200.0)),
                ),
            ),
        )
        val fixed = ledger.normalized()
        assertEquals(200.0, fixed.stockAccounts.single().entries["sh601899"]!!.shares, 0.0)
    }

    // 导入时以前是「45 天内、余额够」就配，金额差一点也硬凑，结果消费总额被悄悄抹掉一块
    @Test
    fun `导入退款要求金额分毫不差并且是同一个商户`() {
        val purchase = rows(
            listOf("2026-11-01 10:00", "京东", "键盘", "支出", "300.00", "零钱", "支付成功", "W1"),
        )
        val bought = ImportEngine.apply(emptyLedger(), purchase, "a.xlsx").ledger

        // 少退 50：以前会配到那笔 300 上，现在留给「待配退款」
        val partial = rows(
            listOf("2026-11-03 09:00", "京东", "键盘", "收入", "250.00", "零钱", "退款", "W2"),
        )
        assertEquals(0, ImportEngine.apply(bought, partial, "b.xlsx").refundsLinked)

        // 金额正好，但不是同一家店：也不配
        val otherShop = rows(
            listOf("2026-11-03 09:00", "拼多多", "耳机", "收入", "300.00", "零钱", "退款", "W3"),
        )
        assertEquals(0, ImportEngine.apply(bought, otherShop, "c.xlsx").refundsLinked)

        // 金额一致、商户一致、账户一致才配
        val same = rows(
            listOf("2026-11-03 09:00", "京东", "键盘", "收入", "300.00", "零钱", "退款", "W4"),
        )
        assertEquals(1, ImportEngine.apply(bought, same, "d.xlsx").refundsLinked)
    }

    @Test
    fun `自动配对不看别的商户的等额退款`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-11-01", kind = Kind.EXPENSE,
                    amount = 3_800, counterparty = "星巴克", account = "招行",
                ),
                Entry(
                    id = "r1", date = "2026-11-02", kind = Kind.INCOME,
                    amount = 3_800, counterparty = "京东", account = "招行",
                    category = "退款", excluded = true,
                ),
            ),
        )
        val (next, count) = LedgerOps.autoPairRefunds(ledger)
        assertEquals(0, count)
        assertEquals("", next.entries.first { it.id == "r1" }.refundLinkId)
    }

    @Test
    fun `moving a refund to another purchase gives the money back to the first`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "a", date = "2026-11-01", kind = Kind.EXPENSE, amount = 20_000),
                Entry(id = "b", date = "2026-11-02", kind = Kind.EXPENSE, amount = 30_000),
                Entry(id = "r", date = "2026-11-05", kind = Kind.INCOME, amount = 8_000, category = "退款"),
            ),
        )
        val first = LedgerOps.linkRefund(ledger, "a", "r")
        assertEquals(8_000L, first.entries.first { it.id == "a" }.refundedAmount)

        // 改挂到另一笔：第一笔必须把钱吐回来，否则同一笔退款抵了两次
        val moved = LedgerOps.linkRefund(first, "b", "r")
        assertEquals(0L, moved.entries.first { it.id == "a" }.refundedAmount)
        assertEquals("", moved.entries.first { it.id == "a" }.refundLinkId)
        assertEquals(8_000L, moved.entries.first { it.id == "b" }.refundedAmount)
        assertEquals("b", moved.entries.first { it.id == "r" }.refundLinkId)
        assertEquals(-42_000L, LedgerMath.allTimeNet(moved.entries))
    }

    @Test
    fun `a refund larger than what is left is refused instead of trimmed`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 10_000),
                Entry(id = "r1", date = "2026-11-05", kind = Kind.INCOME, amount = 30_000, category = "退款"),
            ),
        )
        assertNotNull(LedgerOps.refundLinkBlock(ledger, "e1", "r1"))
        // 配不上就不动，绝不能悄悄截成 100
        assertEquals(ledger, LedgerOps.linkRefund(ledger, "e1", "r1"))
    }

    @Test
    fun `deleting a purchase leaves the refund counted again`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(id = "e1", date = "2026-11-01", kind = Kind.EXPENSE, amount = 30_000),
                Entry(id = "r1", date = "2026-11-05", kind = Kind.INCOME, amount = 10_000, category = "退款"),
            ),
        )
        val after = LedgerOps.deleteEntry(LedgerOps.linkRefund(ledger, "e1", "r1"), "e1")
        val refund = after.entries.single()
        assertEquals("", refund.refundLinkId)
        // 支出没了，这笔退款得重新算作收入，不能跟着一起消失
        assertTrue(!refund.excluded)
        assertEquals(10_000L, LedgerMath.allTimeNet(after.entries))
    }

    @Test
    fun `audit catches a refund used by more than one purchase`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                // 旧版本留下的痕迹：同一 (退款日期, 金额) 抵在两笔上，且都没有来源
                Entry(
                    id = "e1", date = "2026-11-10", kind = Kind.EXPENSE, amount = 25_000,
                    refundedAmount = 2_500, refundedAt = "2026-11-28",
                ),
                Entry(
                    id = "e2", date = "2026-11-22", kind = Kind.EXPENSE, amount = 36_500,
                    refundedAmount = 2_500, refundedAt = "2026-11-28",
                ),
                // 链接指向一条已经不在的行
                Entry(id = "e3", date = "2026-11-30", kind = Kind.EXPENSE, amount = 50_000, refundLinkId = "gone"),
            ),
        )
        val issues = LedgerOps.refundAudit(ledger)
        assertTrue(issues.any { it.entry.id == "e1" && it.reason.contains("同时抵了 2 笔") })
        assertTrue(issues.any { it.entry.id == "e2" })
        assertTrue(issues.any { it.entry.id == "e3" })
    }

    @Test
    fun `audit stays quiet when each refund has its own purchase`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-11-10", kind = Kind.EXPENSE, amount = 25_000,
                    refundedAmount = 2_500, refundedAt = "2026-11-28", refundLinkId = "r1",
                ),
                Entry(
                    id = "e2", date = "2026-11-22", kind = Kind.EXPENSE, amount = 25_000,
                    refundedAmount = 2_500, refundedAt = "2026-11-28", refundLinkId = "r2",
                ),
                Entry(
                    id = "r1", date = "2026-11-28", kind = Kind.INCOME, amount = 2_500,
                    category = "退款", excluded = true, refundLinkId = "e1",
                ),
                Entry(
                    id = "r2", date = "2026-11-28", kind = Kind.INCOME, amount = 2_500,
                    category = "退款", excluded = true, refundLinkId = "e2",
                ),
            ),
        )
        // 两笔真的各退了一次同额的钱，都指得明明白白，不该报
        assertTrue(LedgerOps.refundAudit(ledger).isEmpty())
    }

    @Test
    fun `clearing a dangling refund restores the full cost`() {
        // 旧版本关联时把退款行删掉了，同步过来只剩一个孤零零的已退金额
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-12-02", kind = Kind.EXPENSE, amount = 11_317,
                    refundedAmount = 8_317, refundedAt = "2026-12-02",
                ),
            ),
        )
        val cleared = LedgerOps.clearRefund(ledger, "e1")
        val entry = cleared.entries.single()
        assertEquals(0, entry.refundedAmount)
        assertEquals("", entry.refundedAt)
        assertEquals("", entry.refundLinkId)
        // 全额重新计入：之前少算的 83.17 回来了
        assertEquals(11_317, LedgerMath.summarize(cleared.entries, "2026-12").expense)
    }

    @Test
    fun `unlinking when the partner is gone also drops the phantom amount`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-12-02", kind = Kind.EXPENSE, amount = 11_317,
                    refundedAmount = 8_317, refundedAt = "2026-12-02", refundLinkId = "gone",
                ),
            ),
        )
        val fixed = LedgerOps.unlinkRefund(ledger, "e1")
        assertEquals(0, fixed.entries.single().refundedAmount)
        assertEquals("", fixed.entries.single().refundLinkId)
    }

    @Test
    fun `clearing releases a refund row that pointed back one way`() {
        // 单向链接的旧数据：退款行指着这笔支出、自己却不在合计里
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-12-02", kind = Kind.EXPENSE, amount = 11_317,
                    refundedAmount = 8_317, refundedAt = "2026-12-02",
                ),
                Entry(
                    id = "r1", date = "2026-12-02", kind = Kind.INCOME, amount = 8_317,
                    category = "退款", excluded = true, refundLinkId = "e1",
                ),
            ),
        )
        val cleared = LedgerOps.clearRefund(ledger, "e1")
        val refund = cleared.entries.single { it.id == "r1" }
        // 支出恢复全额，退款行也回来了：这笔钱只算一次，不会两头落空
        assertEquals(false, refund.excluded)
        assertEquals("", refund.refundLinkId)
        val summary = LedgerMath.summarize(cleared.entries, "2026-12")
        assertEquals(11_317, summary.expense)
        assertEquals(8_317, summary.income)
    }

    @Test
    fun `audit marks a sourceless refund as clearable`() {
        val ledger = emptyLedger().copy(
            entries = listOf(
                Entry(
                    id = "e1", date = "2026-12-02", kind = Kind.EXPENSE, amount = 11_317,
                    refundedAmount = 8_317, refundedAt = "2026-12-02",
                ),
            ),
        )
        val issue = LedgerOps.refundAudit(ledger).single()
        assertTrue(issue.fixable)
        assertTrue(issue.clearsAmount)
    }

    @Test
    fun `re-importing the same bill does not credit the refund twice`() {
        val purchase = rows(
            listOf("2026-11-01 10:00", "京东", "键盘", "支出", "300.00", "零钱", "支付成功", "W1"),
        )
        val refund = rows(
            listOf("2026-11-03 09:00", "京东", "键盘", "收入", "300.00", "零钱", "退款", "W2"),
        )
        val once = ImportEngine.apply(emptyLedger(), purchase, "a.xlsx").ledger
        val twice = ImportEngine.apply(once, refund, "b.xlsx")
        val again = ImportEngine.apply(twice.ledger, refund, "b.xlsx")
        assertEquals(0, again.added)
        assertEquals(1, again.duplicates)
        assertEquals(30_000L, again.ledger.entries.first { it.externalId == "W1" }.refundedAmount)
        assertEquals(0L, LedgerMath.summarize(again.ledger.entries, "2026-11").expense)
    }

    @Test
    fun `同一天同一家店两笔一样的钱都要留下`() {
        // 没有订单号的账单：上午下午各一杯 19 块的咖啡，只按 日期+金额+商户 去重
        // 会把下午那杯当成重复丢掉
        val bill = rows(
            listOf("2026-11-01 08:12", "瑞幸咖啡", "生椰拿铁", "支出", "19.00", "零钱", "支付成功", ""),
            listOf("2026-11-01 15:40", "瑞幸咖啡", "生椰拿铁", "支出", "19.00", "零钱", "支付成功", ""),
        )
        val outcome = ImportEngine.apply(emptyLedger(), bill, "a.csv")
        assertEquals(2, outcome.added)
        assertEquals(0, outcome.duplicates)
        assertEquals(3_800L, LedgerMath.summarize(outcome.ledger.entries, "2026-11").expense)

        // 再导一次同一份：两笔都该被判重
        val again = ImportEngine.apply(outcome.ledger, bill, "a.csv")
        assertEquals(0, again.added)
        assertEquals(2, again.duplicates)
    }

    @Test
    fun `旧数据没有时间也能认出重导`() {
        val bill = rows(
            listOf("2026-11-01 08:12", "瑞幸咖啡", "生椰拿铁", "支出", "19.00", "零钱", "支付成功", ""),
        )
        val first = ImportEngine.apply(emptyLedger(), bill, "a.csv").ledger
        // 模拟升级前的行：时间被抹掉
        val legacy = first.copy(entries = first.entries.map { it.copy(time = "", externalId = "") })
        val again = ImportEngine.apply(legacy, bill, "a.csv")
        assertEquals(0, again.added)
        assertEquals(1, again.duplicates)
    }

    @Test
    fun `改账户余额会留下一条记录`() {
        val added = LedgerOps.addWallet(
            emptyList(),
            Wallet(id = "", name = "招行储蓄卡", balance = 800_000),
        ).single()
        // 建账时填的余额也记一笔，之后能看到「一开始是多少」
        assertEquals(listOf(0L to 800_000L), added.history.map { it.from to it.to })

        val edited = LedgerOps.updateWallet(listOf(added), added.copy(balance = 850_000)).single()
        assertEquals(2, edited.history.size)
        assertEquals(800_000L, edited.history[0].from)
        assertEquals(850_000L, edited.history[0].to)

        // 只改名字不动余额，不该多出一条
        val renamed = LedgerOps.updateWallet(listOf(edited), edited.copy(name = "工资卡")).single()
        assertEquals(2, renamed.history.size)
        assertEquals("工资卡", renamed.name)

        // 记录留最近 12 条，再改也不会无限长
        var long = renamed
        repeat(30) { long = LedgerOps.updateWallet(listOf(long), long.copy(balance = long.balance + 100)).single() }
        assertEquals(LedgerOps.HISTORY_LIMIT, long.history.size)
        assertEquals(long.balance, long.history[0].to)
    }
}
