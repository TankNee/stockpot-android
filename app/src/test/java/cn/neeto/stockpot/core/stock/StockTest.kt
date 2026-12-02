package cn.neeto.stockpot.core.stock

import cn.neeto.stockpot.core.data.StockCode
import cn.neeto.stockpot.core.data.StockMath
import cn.neeto.stockpot.core.model.Candle
import cn.neeto.stockpot.core.model.Holding
import cn.neeto.stockpot.core.model.Quote
import cn.neeto.stockpot.core.model.Stock
import cn.neeto.stockpot.core.model.StockAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StockTest {

    @Test
    fun `腾讯行情按波浪号切开`() {
        val body = "v_sh600396=\"1~华电辽能~600396~3.42~3.40~3.41~12345~6789~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~20261123113000~0.02~0.59\";" +
            "v_r_hk00700=\"100~腾讯控股~00700~418.000~420.000~419.000~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~0~2026/11/23 11:30:00\";"
        val quotes = QuoteClient.parse(body)

        val a = quotes["sh600396"]
        assertEquals("华电辽能", a?.name)
        assertEquals(34_200L, a?.priceE4)
        assertEquals(34_000L, a?.prevCloseE4)

        val hk = quotes["hk00700"]
        assertEquals(4_180_000L, hk?.priceE4)
        assertEquals(-0.47619, hk!!.changePercent, 0.0001)
    }

    @Test
    fun `价格按四位小数解析，ETF 不丢精度`() {
        assertEquals(4_720L, StockCode.parsePriceE4("0.472"))
        assertEquals(151_240L, StockCode.parsePriceE4("15.124"))
        assertEquals(342L, StockCode.parsePriceE4("0.0342"))
        assertEquals(1_000_000L, StockCode.parsePriceE4("100"))
        assertEquals(0L, StockCode.parsePriceE4("0"))
        assertEquals(null, StockCode.parsePriceE4(""))
        assertEquals("0.472", StockCode.priceText(4_720))
        assertEquals("3.42", StockCode.priceText(34_200))
        assertEquals("100.00", StockCode.priceText(1_000_000))
    }

    @Test
    fun `代码推断市场与行情 id`() {
        assertEquals("a", StockCode.guessMarket("600396"))
        assertEquals("a", StockCode.guessMarket("sh600396"))
        assertEquals("hk", StockCode.guessMarket("00700"))
        assertEquals("us", StockCode.guessMarket("AAPL"))

        assertEquals("sh600396", StockCode.stockIdFor("600396", "a"))
        assertEquals("sz000001", StockCode.stockIdFor("000001", "a"))
        assertEquals("hk00700", StockCode.stockIdFor("00700", "hk"))
        assertEquals("usaapl", StockCode.stockIdFor("aapl", "us"))
    }

    @Test
    fun `市值与盈亏按分计算`() {
        val stock = Stock(id = "sh600396", code = "600396", name = "华电辽能")
        val account = StockAccount(
            id = "a1",
            name = "华泰",
            entries = mapOf("sh600396" to Holding(costE4 = 30_000, shares = 1_000.0)),
        )
        val quotes = mapOf(
            "sh600396" to Quote(
                id = "sh600396",
                name = "华电辽能",
                priceE4 = 34_200,
                prevCloseE4 = 34_000,
            ),
        )
        val totals = StockMath.forAccount(account, mapOf(stock.id to stock), quotes)

        // 1000 股 × 3.42 元 = 3420 元 = 342000 分
        assertEquals(342_000L, totals.marketValue)
        assertEquals(300_000L, totals.cost)
        assertEquals(42_000L, totals.pnl)
        // (3.42 - 3.40) × 1000 股 = 20 元
        assertEquals(2_000L, totals.dayPnl)
        assertEquals(1, totals.holdingCount)
        assertEquals(1, totals.quotedCount)
    }

    @Test
    fun `没有行情时按成本算市值，盈亏为零`() {
        val stock = Stock(id = "sh600396", code = "600396", name = "华电辽能")
        val account = StockAccount(
            id = "a1",
            name = "华泰",
            entries = mapOf("sh600396" to Holding(costE4 = 30_000, shares = 1_000.0)),
        )
        val totals = StockMath.forAccount(account, mapOf(stock.id to stock), emptyMap())

        assertEquals(300_000L, totals.marketValue)
        assertEquals(0L, totals.pnl)
        assertEquals(0, totals.quotedCount)
        assertTrue(totals.marketValue == totals.cost)
    }

    @Test
    fun `多账户同一只票的市值相加`() {
        val stock = Stock(id = "sh600396", code = "600396", name = "华电辽能")
        val quotes = mapOf("sh600396" to Quote(id = "sh600396", priceE4 = 34_200, prevCloseE4 = 34_000))
        val accounts = listOf(
            StockAccount("a1", "华泰", mapOf("sh600396" to Holding(30_000, 1_000.0))),
            StockAccount("a2", "中信", mapOf("sh600396" to Holding(32_000, 500.0))),
        )
        val totals = StockMath.totals(accounts, listOf(stock), quotes)

        assertEquals(2, totals.holdingCount)
        assertEquals(513_000L, totals.marketValue)
    }

    @Test
    fun `账户现金算进总值，但不影响持仓盈亏`() {
        val stock = Stock(id = "sh600396", code = "600396", name = "华电辽能")
        val quotes = mapOf("sh600396" to Quote(id = "sh600396", priceE4 = 34_200, prevCloseE4 = 34_000))
        val account = StockAccount(
            id = "a1",
            name = "华泰",
            entries = mapOf("sh600396" to Holding(costE4 = 30_000, shares = 1_000.0)),
            cash = 125_000L,
        )
        val one = StockMath.forAccount(account, mapOf(stock.id to stock), quotes)
        assertEquals(342_000L, one.marketValue)
        assertEquals(125_000L, one.cash)
        assertEquals(467_000L, one.total)
        // 现金不参与盈亏，也不多算一个持仓
        assertEquals(42_000L, one.pnl)
        assertEquals(1, one.holdingCount)

        val all = StockMath.totals(listOf(account), listOf(stock), quotes)
        assertEquals(467_000L, all.total)
        assertEquals(125_000L, all.cash)
    }

    @Test
    fun `分时接口解析出时间和价格`() {
        val body = """
            {"code":0,"msg":"","data":{"sh600396":{"data":{"data":[
            "0930 3.40 1200 408000.00","0931 3.42 800 273600.00","1500 3.45 300 103500.00"
            ],"date":"20261123"}}}}
        """.trimIndent()
        val points = QuoteClient.parseMinute(body, "sh600396")

        assertEquals(3, points.size)
        assertEquals("0930", points.first().label)
        assertEquals(34_000L, points.first().value)
        assertEquals(34_500L, points.last().value)
        // 休市没数据就是空列表，不编造点
        assertTrue(QuoteClient.parseMinute("""{"code":0,"data":{"sh600396":{"data":{"data":[]}}}}""", "sh600396").isEmpty())
    }

    @Test
    fun `日K按前复权数组解析`() {
        val body = """
            {"code":0,"msg":"","data":{"sh600396":{"qfqday":[
            ["2026-11-20","3.30","3.35","3.38","3.28","123456"],
            ["2026-11-21","3.35","3.42","3.45","3.34","234567"]
            ],"qt":{}}}}
        """.trimIndent()
        val candles = QuoteClient.parseDaily(body, "sh600396")

        assertEquals(2, candles.size)
        assertEquals("2026-11-21", candles.last().day)
        assertEquals(33_500L, candles.last().openE4)
        assertEquals(34_200L, candles.last().closeE4)
        assertEquals(34_500L, candles.last().highE4)
        assertEquals(33_400L, candles.last().lowE4)
    }

    @Test
    fun `账户资产走势按每日收盘价累加`() {
        val stock = Stock(id = "sh600396", code = "600396", name = "华电辽能")
        val account = StockAccount("a1", "华泰", mapOf("sh600396" to Holding(costE4 = 30_000, shares = 1_000.0)))
        val candles = mapOf(
            "sh600396" to listOf(
                Candle("2026-11-20", 33_000, 33_500, 33_800, 32_800),
                Candle("2026-11-21", 33_500, 34_200, 34_500, 33_400),
            ),
        )
        val trend = StockMath.trend(listOf(account), mapOf(stock.id to stock), candles)

        assertEquals(2, trend.size)
        // 1000 股 × 3.35 / 3.42
        assertEquals(335_000L, trend.first().value)
        assertEquals(342_000L, trend.last().value)
        assertEquals(300_000L, trend.last().cost)
        assertEquals(42_000L, trend.last().pnl)
        assertEquals(14.0, trend.last().pnlPercent, 0.0001)
    }

    @Test
    fun `没有日K时走势为空，不编造曲线`() {
        val stock = Stock(id = "sh600396", code = "600396")
        val account = StockAccount("a1", "华泰", mapOf("sh600396" to Holding(30_000, 1_000.0)))
        assertEquals(0, StockMath.trend(listOf(account), mapOf(stock.id to stock), emptyMap()).size)
    }

    @Test
    fun `均线前 N 天为空，之后是收盘均价`() {
        val closes = listOf(1L, 2L, 3L, 4L, 5L)
        assertEquals(listOf(null, null, 2L, 3L, 4L), StockMath.movingAverage(closes, 3))
        // 数据不够一个窗口就全是 null，不要拿半截数据凑一条线
        assertEquals(listOf(null, null, null, null, null), StockMath.movingAverage(closes, 9))
        assertTrue(StockMath.movingAverage(emptyList(), 5).isEmpty())
    }

    @Test
    fun `行情代码从 id 推，手敲 hk 前缀也不出错`() {        assertEquals("hk00700", QuoteClient.wireCode(Stock("hk00700", "hk00700", "", "hk")))
        assertEquals("hk00700", QuoteClient.wireCode(Stock("hk00700", "00700", "", "hk")))
        assertEquals("usAAPL", QuoteClient.wireCode(Stock("usaapl", "usAAPL", "", "us")))
        assertEquals("sh600396", QuoteClient.wireCode(Stock("sh600396", "600396", "", "a")))
    }
}
