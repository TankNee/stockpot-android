package cn.neeto.stockpot.core.item

import cn.neeto.stockpot.core.ai.AiEdit
import cn.neeto.stockpot.core.ai.AiEdits
import cn.neeto.stockpot.core.ai.AiSettings
import cn.neeto.stockpot.core.ai.ItemTools
import cn.neeto.stockpot.core.ai.ToolContext
import cn.neeto.stockpot.core.ai.ToolResult
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemKind
import cn.neeto.stockpot.core.model.ItemStatus
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Rates
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 物品那几个数 + AI 加物品这条链。
 *
 * 每天成本是这个功能的全部意义：算错一天，一件用了一年的东西价格能差出一半。
 * 所以天数、舍入、退役之后停不停，全都钉在测试里。
 */
class ItemTest {

    private fun item(
        id: String = "item-1",
        name: String = "相机",
        price: Long = 560_000,
        boughtAt: String = "2026-12-06",
        status: String = ItemStatus.IN_USE,
        retiredAt: String = "",
        uses: Int = 0,
    ) = Item(
        id = id,
        name = name,
        kind = ItemKind.DIGITAL,
        price = price,
        boughtAt = boughtAt,
        status = status,
        retiredAt = retiredAt,
        uses = uses,
    )

    private val today = LocalDate.of(2026, 12, 13)

    /* ------------------------------ 天数与成本 ------------------------------ */

    @Test
    fun `持有天数含买入当天`() {
        // 12-06 买、12-13 看：中间 7 天 + 当天 = 8 天
        assertEquals(8L, ItemMath.daysOwned(item(), today))
        // 今天刚买就是 1 天，不是 0——除零会让每天成本变成无穷大
        assertEquals(1L, ItemMath.daysOwned(item(boughtAt = "2026-12-13"), today))
    }

    @Test
    fun `没填日期就没有天数，每天成本也不硬算`() {
        val noDate = item(boughtAt = "")
        assertEquals(0L, ItemMath.daysOwned(noDate, today))
        assertEquals(0L, ItemMath.dailyCost(noDate, today))
    }

    @Test
    fun `每天成本四舍五入，5 进 1`() {
        // 5600 元 / 8 天 = 700.00
        assertEquals(70_000L, ItemMath.dailyCost(item(), today))
        // 100 元 / 3 天 = 33.333…，四舍五入到 33.33
        assertEquals(3_333L, ItemMath.dailyCost(item(price = 10_000, boughtAt = "2026-12-11"), today))
        // 10 元 / 4 天 = 2.50 —— kotlin 的 round 会取偶变 2，这里必须是 3
        assertEquals(250L, ItemMath.dailyCost(item(price = 1_000, boughtAt = "2026-12-10"), today))
    }

    @Test
    fun `退役之后成本停在退役那天`() {
        val retired = item(
            price = 100_000,
            boughtAt = "2026-12-01",
            status = ItemStatus.RETIRED,
            retiredAt = "2026-12-05",
        )
        // 12-01 到 12-05 = 5 天，不是到今天 13 天：卖掉的东西不该越算越便宜
        assertEquals(5L, ItemMath.daysOwned(retired, today))
        assertEquals(20_000L, ItemMath.dailyCost(retired, today))
    }

    @Test
    fun `愿望清单不摊成本`() {
        val wish = item(status = ItemStatus.WISH, boughtAt = "")
        assertEquals(0L, ItemMath.dailyCost(wish, today))
    }

    @Test
    fun `按次成本只在用过之后才有`() {
        assertEquals(0L, ItemMath.costPerUse(item(uses = 0)))
        assertEquals(70_000L, ItemMath.costPerUse(item(uses = 8)))
        // 100 元 / 3 次 = 33.33
        assertEquals(3_333L, ItemMath.costPerUse(item(price = 10_000, uses = 3)))
    }

    @Test
    fun `总值不算退役和愿望，每天成本只算在用的`() {
        val items = listOf(
            item(id = "a", price = 100_000),
            item(id = "b", price = 200_000, status = ItemStatus.RETIRED, retiredAt = "2026-12-10"),
            item(id = "c", price = 300_000, status = ItemStatus.WISH),
            item(id = "d", price = 50_000, status = ItemStatus.IDLE),
        )
        // 退役的（卖掉/坏了）和愿望（还没买）都不算「现在拥有的东西」，闲置的算
        assertEquals(150_000L, ItemMath.totalValue(items))
        assertEquals(650_000L, ItemMath.totalValue(items, includeRetired = true, includeWish = true))
        // 在用的 1000/8=125 元 + 闲置的 500/8=62.5 元，退役和愿望不算
        assertEquals(12_500L + 6_250L, ItemMath.totalDailyCost(items, today))
    }

    /* ------------------------------ AI 工具 ------------------------------ */

    private fun args(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun `AI 加物品进待确认箱，确认后才落库`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        var ledger = Ledger()
        val ctx = ToolContext(
            ledger = { ledger },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tool = ItemTools.all(ctx).first { it.name == "add_item" }
        val result = tool.run(
            args("""{"name":"MacBook Pro","kind":"数码","price_yuan":16999,"bought_at":"2026-11-20"}"""),
            ctx,
        ) as ToolResult.Ok

        assertEquals(1, staged.size)
        assertTrue(result.text.contains("待确认"))
        // 工具只准备，账本一条没动
        assertTrue(ledger.items.isEmpty())

        val edit = staged.first()
        assertEquals(AiEdits.ENTITY_ITEM, edit.entity)
        assertEquals("MacBook Pro", edit.fields["name"])
        assertEquals(1_699_900L, AiEdits.amountCents(edit.fields["price"]))

        ledger = AiEdits.apply(ledger, edit)
        assertEquals(1, ledger.items.size)
        val saved = ledger.items.first()
        assertEquals("MacBook Pro", saved.name)
        assertEquals(ItemKind.DIGITAL, saved.kind)
        assertEquals(1_699_900L, saved.price)
        assertEquals("2026-11-20", saved.boughtAt)
        assertEquals(ItemStatus.IN_USE, saved.status)
    }

    @Test
    fun `AI 加物品时用这一轮的图片，文件名写进待确认`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val ctx = ToolContext(
            ledger = { Ledger() },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
            latestPhoto = { "/tmp/shot.jpg" },
            itemPhoto = { itemId, path ->
                // 真机上这一步是「缩图 → 存原图 → 抠图 → 存展示图」
                assertEquals("shot.jpg", path.substringAfterLast('/'))
                "${itemId}-src.jpg" to "${itemId}-card-1.png"
            },
        )
        val tool = ItemTools.all(ctx).first { it.name == "add_item" }
        val result = tool.run(args("""{"name":"键盘","price_yuan":899}"""), ctx) as ToolResult.Ok

        val edit = staged.first()
        val itemId = edit.targetId
        assertEquals("$itemId-src.jpg", edit.fields["photo"])
        assertEquals("$itemId-card-1.png", edit.fields["cutout"])
        assertTrue(result.text.contains("白边图"))

        val next = AiEdits.apply(Ledger(), edit)
        assertEquals("$itemId-card-1.png", next.items.first().cutout)
    }

    @Test
    fun `说 photo=false 就不用图`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val ctx = ToolContext(
            ledger = { Ledger() },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
            latestPhoto = { "/tmp/shot.jpg" },
            itemPhoto = { _, _ -> "a.jpg" to "b.png" },
        )
        val tool = ItemTools.all(ctx).first { it.name == "add_item" }
        tool.run(args("""{"name":"球鞋","price_yuan":1299,"photo":false}"""), ctx)
        val edit = staged.first()
        assertEquals("", edit.fields["photo"])
        assertEquals("", edit.fields["cutout"])
    }

    @Test
    fun `改物品按名字定位，退役自动记日期`() = runBlocking {
        val existing = item(id = "item-x", name = "AirPods", price = 100_000)
        val staged = mutableListOf<AiEdit>()
        val ledger = Ledger(items = listOf(existing))
        val ctx = ToolContext(
            ledger = { ledger },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tool = ItemTools.all(ctx).first { it.name == "update_item" }
        tool.run(args("""{"name":"AirPods","status":"已退役","price_yuan":800}"""), ctx)

        val edit = staged.first()
        assertEquals("item-x", edit.targetId)
        assertEquals(ItemStatus.IN_USE, ledger.items.first().status)
        assertNotNull(edit.fields["retiredAt"])

        val next = AiEdits.apply(ledger, edit)
        val saved = next.items.first()
        assertEquals(ItemStatus.RETIRED, saved.status)
        assertEquals(80_000L, saved.price)
        assertEquals(Fmt.today(), saved.retiredAt)
        // 没传的字段保持原样
        assertEquals("AirPods", saved.name)
    }

    @Test
    fun `删物品只删那一件`() = runBlocking {
        val staged = mutableListOf<AiEdit>()
        val a = item(id = "a", name = "相机")
        val b = item(id = "b", name = "烤箱")
        val ledger = Ledger(items = listOf(a, b))
        val ctx = ToolContext(
            ledger = { ledger },
            stage = { staged += it },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tool = ItemTools.all(ctx).first { it.name == "delete_item" }
        tool.run(args("""{"name":"烤箱"}"""), ctx)

        val next = AiEdits.apply(ledger, staged.first())
        assertEquals(1, next.items.size)
        assertEquals("相机", next.items.first().name)
    }

    @Test
    fun `list_items 带每天成本，问起来不用再算`() = runBlocking {
        val ledger = Ledger(items = listOf(item(id = "a", name = "相机", price = 560_000, boughtAt = "2026-12-06")))
        val ctx = ToolContext(
            ledger = { ledger },
            quotes = { emptyMap() },
            rates = { Rates() },
            settings = { AiSettings() },
        )
        val tool = ItemTools.all(ctx).first { it.name == "list_items" }
        val result = tool.run(args("{}"), ctx) as ToolResult.Ok
        assertTrue(result.text.contains("相机"))
        assertTrue(result.text.contains("/天"))
        assertTrue(result.text.contains("共 1 件"))
    }
}
