package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Holding
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Project
import cn.neeto.stockpot.core.model.Rule
import cn.neeto.stockpot.core.model.Rates
import cn.neeto.stockpot.core.model.Stock
import cn.neeto.stockpot.core.model.StockAccount
import cn.neeto.stockpot.core.model.Wallet
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 这一层的单测：只测「喂进去什么、吐出来什么」的纯逻辑。
 * 网络、界面、MCP 握手都不在这儿——那些得靠真机跑，但拼报文和筛账这两件事必须先钉住：
 * 报错的时候最贵的不是修一次，是不知道错在哪儿。
 */
class AiTest {

    /* ------------------------------ SSE ------------------------------ */

    @Test
    fun `正文和思考分开收`() {
        val acc = StreamAccumulator()
        listOf(
            """data: {"choices":[{"delta":{"reasoning_content":"先看"}}]}""",
            """data: {"choices":[{"delta":{"reasoning_content":"账单"}}]}""",
            """data: {"choices":[{"delta":{"content":"这个月"}}]}""",
            """data: {"choices":[{"delta":{"content":"花了 1200"}}]}""",
        ).forEach { line -> parseSseLine(line)?.let(acc::apply) }

        assertEquals("先看账单", acc.reasoningText)
        assertEquals("这个月花了 1200", acc.contentText)
        assertTrue(acc.toolCalls().isEmpty())
    }

    @Test
    fun `工具调用的参数是分片来的 要按 index 拼回去`() {
        val acc = StreamAccumulator()
        listOf(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_a","function":{"name":"search_entries","arguments":"{\"query\":"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"咖啡\""}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"}"}}]}}]}""",
        ).forEach { line -> parseSseLine(line)?.let(acc::apply) }

        val calls = acc.toolCalls()
        assertEquals(1, calls.size)
        assertEquals("search_entries", calls[0].function.name)
        assertEquals("call_a", calls[0].id)
        // 拼出来的必须是一段合法 JSON——拼错一位，模型下一轮就会收到半截参数
        val args = Json.parseToJsonElement(calls[0].function.arguments).jsonObject
        assertEquals("咖啡", args["query"].toString().trim('"'))
    }

    @Test
    fun `同一条回复里两个工具调用不会串台`() {
        val acc = StreamAccumulator()
        listOf(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"a","function":{"name":"list_accounts","arguments":"{}"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"b","function":{"name":"net_worth","arguments":"{}"}}]}}]}""",
        ).forEach { line -> parseSseLine(line)?.let(acc::apply) }

        val calls = acc.toolCalls()
        assertEquals(listOf("list_accounts", "net_worth"), calls.map { it.function.name })
    }

    @Test
    fun `DONE 标记和非 data 行都被跳过`() {
        assertNull(parseSseLine("event: message"))
        assertNull(parseSseLine(": heartbeat"))
        assertNull(parseSseLine(""))
        assertEquals(true, parseSseLine("data: [DONE]")?.done)
    }

    @Test
    fun `网关把错误塞在流里 也要认出来`() {
        val delta = parseSseLine("""data: {"error":{"message":"model not found"}}""")
        assertEquals("model not found", delta?.error)
    }

    @Test
    fun `HTTP 错误翻成人话`() {
        assertTrue(humanHttpError(401, "{}").contains("密钥"))
        assertTrue(humanHttpError(404, "{}").contains("/v1"))
        assertTrue(humanHttpError(429, "{}").contains("限流"))
        // 服务端给了具体原因就带上，别只报个码
        assertTrue(humanHttpError(400, """{"error":{"message":"bad model"}}""").contains("bad model"))
    }

    @Test
    fun `记一笔先进待确认箱，应用之后才落账`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val real = ledger()
        val ctx = ToolContext(
            ledger = { real },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val add = WriteTools.all(ctx).first { it.name == "add_entry" }
        val result = add.run(
            args("""{"amount_yuan":38.5,"category":"餐饮","date":"2026-12-09","counterparty":"瑞幸"}"""),
            ctx,
        ) as ToolResult.Ok

        // 工具只负责「准备」，不碰账本
        assertEquals(1, staged.size)
        assertTrue(result.text.contains("待确认"))
        assertEquals(0, real.entries.count { it.date == "2026-12-09" })

        val edit = staged.first()
        assertEquals(AiEdits.ENTITY_ENTRY, edit.entity)
        assertEquals(3_850L, AiEdits.amountCents(edit.fields["amount"]))

        // 应用（用户点了确认）才真的多一笔
        val next = AiEdits.apply(real, edit)
        assertEquals(1, next.entries.count { it.date == "2026-12-09" })
        assertEquals(3_850L, next.entries.first { it.date == "2026-12-09" }.amount)
    }

    @Test
    fun `改和删都按 id 落到那一笔上`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val real = ledger()
        val original = real.entries.size
        val ctx = ToolContext(
            ledger = { real },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tools = WriteTools.all(ctx)

        tools.first { it.name == "update_entry" }
            .run(args("""{"id":"e1","amount_yuan":50}"""), ctx)
        tools.first { it.name == "delete_entry" }
            .run(args("""{"id":"e2"}"""), ctx)

        assertEquals(2, staged.size)
        val afterUpdate = AiEdits.apply(real, staged[0])
        assertEquals(5_000L, afterUpdate.entries.first { it.id == "e1" }.amount)

        val afterDelete = AiEdits.apply(afterUpdate, staged[1])
        assertTrue(afterDelete.entries.none { it.id == "e2" })
        // 原账本一条没少
        assertEquals(original, real.entries.size)
    }

    /* ------------------------------ 项目 ------------------------------ */

    /** 夹具里加两个项目：e1/e3 归「云南旅行」，e4 归「装修」 */
    private fun projectLedger(): Ledger = ledger().let { base ->
        base.copy(
            projects = listOf(
                Project(id = "pj1", name = "云南旅行", startDate = "2026-12-01", endDate = "2026-12-31"),
                Project(id = "pj2", name = "装修"),
            ),
            entries = base.entries.map { row ->
                when (row.id) {
                    "e1", "e3" -> row.copy(projectId = "pj1")
                    "e4" -> row.copy(projectId = "pj2")
                    else -> row
                }
            },
        )
    }

    @Test
    fun `项目列表直接给出金额，不用再一笔笔加`() = runBlocking {
        val (tool, ctx) = tool("list_projects", projectLedger())
        val result = tool.run(args("{}"), ctx) as ToolResult.Ok
        // e1 38.50 + e3 600.00
        assertTrue(result.text.contains("¥638.50"))
        assertTrue(result.text.contains("云南旅行"))
        assertTrue(result.text.contains("2 笔"))
        // 没归组的也得提一句，否则「几个项目各花了多少」会漏掉这部分
        assertTrue(result.text.contains("没归到任何项目"))
    }

    @Test
    fun `项目细账能拆到分类和月份`() = runBlocking {
        val (tool, ctx) = tool("project_detail", projectLedger())
        val result = tool.run(args("""{"project":"云南"}"""), ctx) as ToolResult.Ok
        assertTrue(result.text.contains("按分类"))
        assertTrue(result.text.contains("数码"))
        assertTrue(result.text.contains("2026-12"))
        // 明细里带短 id，模型才能接着改
        assertTrue(result.text.contains("[#e1"))
    }

    @Test
    fun `按项目筛账，项目名对不上就直接说没有`() = runBlocking {
        val (tool, ctx) = tool("search_entries", projectLedger())
        val hit = tool.run(args("""{"project":"云南"}"""), ctx) as ToolResult.Ok
        assertTrue(hit.summary.contains("2 笔"))
        assertTrue(hit.text.contains("@云南旅行"))
        assertTrue(tool.run(args("""{"project":"火星"}"""), ctx) is ToolResult.Fail)
    }

    @Test
    fun `归组和标记都只进待确认箱`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val data = projectLedger()
        // 和引擎一样：工具读到的是「真实账本 + 已经进箱的改动」。
        // 少了这一层，后一条改动会用旧快照把前一条改过的字段盖回去
        val ctx = ToolContext(
            ledger = { staged.fold(data) { acc, edit -> AiEdits.apply(acc, edit) } },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tools = WriteTools.all(ctx)

        tools.first { it.name == "assign_project" }
            .run(args("""{"ids":"e2,e4","project":"云南旅行"}"""), ctx)
        tools.first { it.name == "set_entry_flags" }
            .run(args("""{"ids":"e2","exclude":true}"""), ctx)

        assertEquals(3, staged.size)
        // 只改归属的改动，确认页上也必须看得出「改成什么了」
        val assign = staged.first()
        assertTrue(AiEdits.before(data, assign).contains("盒马") || AiEdits.before(data, assign).isNotBlank())
        assertTrue(AiEdits.after(data, assign).contains("@云南旅行"))
        var next = data
        staged.forEach { next = AiEdits.apply(next, it) }
        // e2 原来没归组、e4 原来在装修，都被挪到云南
        assertEquals("pj1", next.entries.first { it.id == "e2" }.projectId)
        assertEquals("pj1", next.entries.first { it.id == "e4" }.projectId)
        assertTrue(next.entries.first { it.id == "e2" }.excluded)
        // 原账本一动没动
        assertTrue(data.entries.first { it.id == "e2" }.projectId.isEmpty())
    }

    @Test
    fun `项目图标跟着待确认改动一起落账`() = runBlocking {
        val data = projectLedger()
        val edit = AiEdit(
            id = "edit_icon",
            action = AiEdit.ACTION_UPDATE,
            entity = AiEdits.ENTITY_PROJECT,
            title = "改项目",
            targetId = "pj1",
            fields = mapOf("name" to "云南旅行", "icon" to "travel"),
        )
        val next = AiEdits.apply(data, edit)
        assertEquals("travel", next.projects.first { it.id == "pj1" }.icon)
        // 只改图标不该动别的字段
        assertEquals("云南旅行", next.projects.first { it.id == "pj1" }.name)
        assertEquals("2026-12-01", next.projects.first { it.id == "pj1" }.startDate)
    }

    @Test
    fun `退款配对先按账本规则验，配不上就别放进箱子`() = runBlocking {
        val base = ledger()
        val data = base.copy(
            entries = base.entries + Entry(
                id = "r1", date = "2026-12-06", kind = Kind.INCOME, amount = 60_000,
                category = "退款", counterparty = "京东", excluded = true,
            ),
        )
        val staged = mutableListOf<AiEdit>()
        val ctx = ToolContext(
            ledger = { data },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val link = WriteTools.all(ctx).first { it.name == "link_refund" }

        // 600 的退款抵到 38.50 那笔：超额，直接拒
        assertTrue(link.run(args("""{"expense":"e1","refund":"r1"}"""), ctx) is ToolResult.Fail)
        // 抵到 600 那笔：放行
        link.run(args("""{"expense":"e3","refund":"r1"}"""), ctx)
        assertEquals(1, staged.size)
        val next = AiEdits.apply(data, staged.first())
        assertEquals("r1", next.entries.first { it.id == "e3" }.refundLinkId)
        assertTrue(next.entries.first { it.id == "r1" }.excluded)
    }

    @Test
    fun `规则能改，已经记过的账不动`() = runBlocking {
        val data = ledger().copy(rules = listOf(Rule(id = "ru1", pattern = "瑞幸", category = "餐饮/咖啡")))
        val staged = mutableListOf<AiEdit>()
        val ctx = ToolContext(
            ledger = { data },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        WriteTools.all(ctx).first { it.name == "update_rule" }
            .run(args("""{"id":"ru1","pattern":"星巴克"}"""), ctx)

        val next = AiEdits.apply(data, staged.single())
        assertEquals("星巴克", next.rules.single().pattern)
        assertEquals("餐饮/咖啡", next.rules.single().category)
        // 规则改了不等于重新分类：已有账目一条不改
        assertEquals(data.entries, next.entries)
    }

    @Test
    fun `记住和忘掉都落在这份记忆上`() = runBlocking {
        val saved = mutableListOf<AiMemory>()
        val access = AiMemoryAccess(
            list = { saved.toList() },
            add = { text -> AiMemory("m1", text, 0L).also { saved += it } },
            remove = { id -> saved.removeAll { it.id == id } },
        )
        val tools = MemoryTools.all(access)
        val remember = tools.first { it.name == "remember" }
        val forgotten = tools.first { it.name == "forget" }

        val ok = remember.run(args("""{"fact":"不吃辣"}"""), context(ledger())) as ToolResult.Ok
        assertTrue(ok.text.contains("不吃辣"))
        assertEquals(1, saved.size)

        forgotten.run(args("""{"id":"m1"}"""), context(ledger()))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `历史被截断时不留下没前因的工具消息`() {
        val full = listOf(
            WireMessage(role = "user", content = "这个月花多少"),
            WireMessage(
                role = "assistant",
                content = null,
                tool_calls = listOf(WireToolCall(id = "call_1", function = WireFunction("summarize_month", "{}"))),
            ),
            WireMessage(role = "tool", content = "支出 718.05", tool_call_id = "call_1"),
            WireMessage(role = "assistant", content = "花了 718.05"),
        )
        // 完整的一问一答一组工具：原样保留
        assertEquals(4, sanitizeWire(full).size)

        // 从中间切断（真实场景：takeLast 正好切在工具调用里）：
        // 开头那条 tool 没有前因，必须被丢掉
        val cut = sanitizeWire(full.drop(2))
        assertEquals("assistant", cut.first().role)
        assertTrue(cut.none { it.role == "tool" })

        // 只留下了「说了要调工具」的 assistant、结果被切掉：它不能带着 tool_calls 发出去
        val orphanCall = sanitizeWire(listOf(full[1], full[3]))
        assertTrue(orphanCall.none { !it.tool_calls.isNullOrEmpty() })
    }

    @Test
    fun `流里最后那包 usage 能解析出来`() {
        // 网关把 finish_reason 和 usage 塞在同一包里，而且 delta 是空的
        val delta = parseSseLine(
            """data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":1200,"completion_tokens":345,"prompt_cache_hit_tokens":900}}""",
        )
        assertEquals(1200, delta?.usage?.input)
        assertEquals(345, delta?.usage?.output)
        assertEquals(900, delta?.usage?.cached)
        // 也有些实现只回一个纯 usage 包（choices 为空）
        val only = parseSseLine("""data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":0}}""")
        assertEquals(10, only?.usage?.input)
    }

    @Test
    fun `200 里包着的错误也要认出来`() {
        assertNull(bodyError("""{"choices":[{"message":{"content":"hi"}}]}"""))
        assertTrue(bodyError("""{"error":{"message":"no available channel"}}""")!!.contains("channel"))
        // 没有 error 也没有 choices：不是一次正常回答
        assertTrue(bodyError("""{"message":"quota exceeded"}""")!!.contains("quota"))
    }

    @Test
    fun `网关说没有这个模型时直接点出名字`() {
        // 中转网关不给 404，给的是 503 + No available channel for model xxx，
        // 原样显示等于什么都没说。这句翻译是用户能照着改的那一句
        val text = humanHttpError(
            503,
            """{"error":{"message":"No available channel for model deepseek/deepseek-flash under group default"}}""",
        )
        assertTrue(text.contains("deepseek/deepseek-flash"))
        assertTrue(text.contains("模型名") || text.contains("模型列表"))
    }

    /* ------------------------------ 查账 ------------------------------ */

    private fun ledger(): Ledger = Ledger(
        entries = listOf(
            Entry(
                id = "e1", date = "2026-12-01", kind = Kind.EXPENSE, amount = 3_850,
                category = "餐饮/外卖", counterparty = "美团", note = "午饭",
            ),
            Entry(
                id = "e2", date = "2026-12-03", kind = Kind.EXPENSE, amount = 12_000,
                category = "餐饮/堂食", counterparty = "海底捞",
            ),
            Entry(
                id = "e3", date = "2026-12-05", kind = Kind.EXPENSE, amount = 60_000,
                category = "数码", counterparty = "京东", note = "耳机",
            ),
            Entry(
                id = "e4", date = "2026-11-20", kind = Kind.EXPENSE, amount = 9_900,
                category = "餐饮/外卖", counterparty = "美团",
            ),
            Entry(
                id = "e5", date = "2026-12-10", kind = Kind.INCOME, amount = 2_000_000,
                category = "工资", counterparty = "公司",
            ),
        ),
        wallets = listOf(
            Wallet(id = "w1", name = "招商银行", kind = "debit", balance = 4_386_500),
            Wallet(id = "w2", name = "信用卡", kind = "credit", balance = -320_000),
        ),
        stocks = listOf(Stock(id = "sh600519", code = "600519", name = "贵州茅台")),
        stockAccounts = listOf(
            StockAccount(
                id = "a1", name = "华泰", cash = 500_000,
                entries = mapOf("sh600519" to Holding(costE4 = 150_000, shares = 100.0)),
            ),
        ),
    )

    private fun context(ledger: Ledger) = ToolContext(
        ledger = { ledger },
        quotes = { emptyMap() },
        rates = { Rates() },
        settings = { AiSettings() },
    )

    private fun tool(name: String, ledger: Ledger = ledger()): Pair<AiTool, ToolContext> {
        val ctx = context(ledger)
        return LedgerTools.all(ctx).first { it.name == name } to ctx
    }

    private fun args(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun `翻账单 按关键词和月份筛`() = runBlocking {
        val (tool, ctx) = tool("search_entries")
        val result = tool.run(args("""{"query":"美团","month":"2026-12"}"""), ctx) as ToolResult.Ok
        // 账本里金额是分：3850 分 = 38.50 元
        assertTrue(result.text.contains("38.50"))
        // 11 月那笔同商户的（99.00 元）不该进来
        assertTrue(!result.text.contains("99.00"))
        assertTrue(result.summary.contains("1 笔"))
    }

    @Test
    fun `翻账单 金额下限是元 换算成分再比`() = runBlocking {
        val (tool, ctx) = tool("search_entries")
        val result = tool.run(args("""{"min_yuan":500,"month":"2026-12"}"""), ctx) as ToolResult.Ok
        // 600 元的耳机命中，38.5 和 120 的不该出现
        assertTrue(result.text.contains("600.00"))
        assertTrue(!result.text.contains("38.50"))
        assertTrue(!result.text.contains("120.00"))
    }

    @Test
    fun `月度汇总 收入支出结余都对得上`() = runBlocking {
        val (tool, ctx) = tool("summarize_month")
        val result = tool.run(args("""{"month":"2026-12"}"""), ctx) as ToolResult.Ok
        // 支出 = 38.5 + 120 + 600 = 758.5，收入 20000
        assertTrue(result.text.contains("¥758.50"))
        assertTrue(result.text.contains("¥20,000.00"))
        assertTrue(result.text.contains("¥19,241.50"))
        assertTrue(result.text.contains("餐饮"))
    }

    @Test
    fun `净资产 信用卡欠款算负债`() = runBlocking {
        val (tool, ctx) = tool("net_worth")
        val result = tool.run(args("{}"), ctx) as ToolResult.Ok
        // 资产 = 43865 + (茅台按成本 1500 + 现金 5000) = 50365；负债 3200
        assertTrue(result.text.contains("¥3,200.00"))
        assertTrue(result.text.contains("净资产"))
    }

    @Test
    fun `持仓汇总把券商账户里的现金也算上`() = runBlocking {
        val (tool, ctx) = tool("stock_portfolio")
        val result = tool.run(args("{}"), ctx) as ToolResult.Ok
        assertTrue(result.text.contains("现金 ¥5,000.00"))
        assertTrue(result.text.contains("贵州茅台"))
    }

    @Test
    fun `没配接口时联网工具自己就拒绝`() = runBlocking {
        val ctx = context(ledger())
        val search = WebTools.all().first { it.name == "web_search" }
        val result = search.run(args("""{"query":"金价"}"""), ctx) as ToolResult.Fail
        assertTrue(result.text.contains("没打开"))
    }

    /* ------------------------------ 网页 ------------------------------ */

    @Test
    fun `地址或密钥没填时测试连接只回一句人话，不抛异常`() = runBlocking {
        // 以前空地址会走到 okhttp 的 url()，那儿抛的是 IllegalArgumentException，
        // 协程里没人接，用户看到的是闪退。这三条是那次的护栏
        val noUrl = LlmClient().ping(AiSettings(baseUrl = "", apiKey = "sk-1"))
        val noScheme = LlmClient().ping(AiSettings(baseUrl = "api.deepseek.com/v1", apiKey = "sk-1"))
        val noKey = LlmClient().ping(AiSettings(baseUrl = "https://api.deepseek.com/v1", apiKey = ""))
        assertTrue(noUrl!!.contains("接口地址"))
        assertTrue(noScheme!!.contains("https"))
        assertTrue(noKey!!.contains("密钥"))
    }

    @Test
    fun `抓下来的网页去掉标签和脚本`() {
        val html = """
            <html><head><title>x</title><style>body{color:red}</style></head>
            <body><script>alert(1)</script><h1>标题</h1><p>正文&nbsp;内容</p></body></html>
        """.trimIndent()
        val text = WebTools.htmlToText(html)
        assertTrue(text.contains("标题"))
        assertTrue(text.contains("正文 内容"))
        assertTrue(!text.contains("alert"))
        assertTrue(!text.contains("color:red"))
    }

    /* ------------------------------ 待确认箱 ------------------------------ */

    @Test
    fun `撞了 id 的待确认改动读回来会补新号，内容不动`() {
        // 0.19.51 及以前 WriteTools 和 ItemTools 各发各的号：同毫秒加载时一条账目和一件物品
        // 都叫 edit_<同一个数>，确认页 LazyColumn key 重复直接闪退。0.19.52 起读盘时补号
        val a = AiEdit("edit_1", AiEdit.ACTION_ADD, AiEdits.ENTITY_ENTRY, "记一笔", mapOf("amount" to "418.33"))
        val b = AiEdit("edit_1", AiEdit.ACTION_ADD, AiEdits.ENTITY_ITEM, "加一件物品", mapOf("name" to "吸尘器"))
        val c = AiEdit("edit_2", AiEdit.ACTION_ADD, AiEdits.ENTITY_ENTRY, "记一笔", mapOf("amount" to "12"))
        var n = 100
        val fixed = AiEdits.withUniqueIds(listOf(a, b, c)) { "edit_n${n++}" }

        assertEquals(listOf("edit_1", "edit_n100", "edit_2"), fixed.map { it.id })
        assertEquals(a, fixed[0])
        assertEquals(b.copy(id = "edit_n100"), fixed[1])
        assertEquals(c, fixed[2])
    }
}
