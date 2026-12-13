package cn.neeto.stockpot.core.ai

import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.LedgerOps
import cn.neeto.stockpot.core.item.ItemMath
import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemStatus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicLong

/**
 * 物品（实物资产）的工具。
 *
 * 两件事和别的工具不一样：
 * 1. **能带图**。用户拍了张照片说「把这个记进来」，[add_item] 默认把这一轮的
 *    最后一张图当照片，先在本机抠成白边图再进待确认箱——和界面里加一件走的是
 *    同一条处理管线（[ItemCutout]），所以两边出来的图一模一样。
 * 2. **写入照样进待确认箱**。价格、日期这些听错了，人在确认页上改一下就好。
 */
object ItemTools {

    private val ids = AtomicLong(System.currentTimeMillis())

    fun all(ctx: ToolContext): List<AiTool> = listOf(
        listItems(ctx),
        itemDetail(ctx),
        addItem(ctx),
        updateItem(ctx),
        deleteItem(ctx),
    )

    private fun nextId(prefix: String) = "${prefix}_${ids.incrementAndGet()}"

    /* ------------------------------ 读 ------------------------------ */

    private fun listItems(ctx: ToolContext) = AiTool(
        name = "list_items",
        title = "看物品",
        desc = "列出用户登记的实物（相机、电脑、家电、球鞋…）：买入价、持有多少天、" +
            "每天摊多少钱、状态和类型。用户问「我有哪些东西」「相机每天多少钱」时用它。",
        params = buildJsonObject { },
        kind = ToolKind.LOCAL,
        run = { _, context ->
            val items = context.ledger().items
            if (items.isEmpty()) {
                ToolResult.Ok("物品栏是空的。用户还没登记过实物资产。", "0 件物品")
            } else {
                val body = items.sortedWith(
                    compareBy<Item>({ it.status == ItemStatus.RETIRED }, { it.status == ItemStatus.WISH })
                        .thenByDescending { it.price },
                ).joinToString("\n") { item ->
                    val line = buildString {
                        append("· ${item.name}")
                        append("（${ItemMath.kindLabel(item.kind)}，${ItemMath.statusLabel(item.status)}）")
                        append(" ${Fmt.yuan(item.price)}")
                        val days = ItemMath.daysOwned(item)
                        if (days > 0) append(" · $days 天")
                        if (item.status != ItemStatus.WISH) {
                            val daily = ItemMath.dailyCost(item)
                            if (daily > 0) append(" · ${Fmt.yuan(daily)}/天")
                        }
                        val perUse = ItemMath.costPerUse(item)
                        if (perUse > 0) append(" · ${Fmt.yuan(perUse)}/次（用了 ${item.uses} 次）")
                        if (item.note.isNotBlank()) append(" · ${item.note}")
                    }
                    line
                }
                val total = ItemMath.totalValue(items)
                val daily = ItemMath.totalDailyCost(items)
                ToolResult.Ok(
                    "共 ${items.size} 件，总值 ${Fmt.yuan(total)}，每天合计 ${Fmt.yuan(daily)}：\n$body",
                    "${items.size} 件 · 每天 ${Fmt.yuan(daily)}",
                )
            }
        },
    )

    private fun itemDetail(ctx: ToolContext) = AiTool(
        name = "item_detail",
        title = "看一件物品",
        desc = "看单件物品的细节：价格、买入日期、持有天数、每天成本、按次成本、状态、备注。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "物品名，可以只写一部分") }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, context ->
            val key = args.str("name").orEmpty()
            val items = context.ledger().items
            val found = items.filter { it.name.contains(key, ignoreCase = true) }
            when {
                found.isEmpty() -> ToolResult.Fail("没有名字里带「$key」的物品，先 list_items 看看。")
                found.size > 1 -> ToolResult.Ok(
                    "有 ${found.size} 件都对得上：「${found.joinToString("、") { it.name }}」，挑一件再问。",
                    "${found.size} 件重名",
                )
                else -> {
                    val item = found.first()
                    val days = ItemMath.daysOwned(item)
                    val daily = ItemMath.dailyCost(item)
                    val perUse = ItemMath.costPerUse(item)
                    ToolResult.Ok(
                        buildString {
                            append("${item.name}（${ItemMath.kindLabel(item.kind)}）\n")
                            append("- 买入价 ${Fmt.yuan(item.price)}")
                            if (item.boughtAt.isNotEmpty()) append("，${item.boughtAt} 买入")
                            append("\n- 状态 ${ItemMath.statusLabel(item.status)}")
                            if (days > 0) append("，已持有 $days 天")
                            if (daily > 0) append("\n- 每天成本 ${Fmt.yuan(daily)}")
                            if (perUse > 0) append("\n- 每次 ${Fmt.yuan(perUse)}（共 ${item.uses} 次）")
                            if (item.note.isNotBlank()) append("\n- 备注 ${item.note}")
                        },
                        item.name,
                    )
                }
            }
        },
    )

    /* ------------------------------ 写 ------------------------------ */

    private fun addItem(ctx: ToolContext) = AiTool(
        name = "add_item",
        title = "加一件物品",
        desc = "把一件实物（相机、电脑、家电、球鞋…）记进物品栏。先进待确认箱，用户确认后才写入。" +
            "如果用户这一轮发了照片，默认用那张当照片并自动生成白边展示图；" +
            "不想用图就传 photo=false。价格单位是元。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "物品名，如 MacBook Pro") }
            putJsonObject("kind") {
                put("type", "string")
                put("description", "类型：数码 / 家电 / 家具 / 服饰 / 出行 / 兴趣 / 书籍 / 其他")
            }
            putJsonObject("price_yuan") { put("type", "number"); put("description", "买入价，单位元，如 16999") }
            putJsonObject("bought_at") { put("type", "string"); put("description", "购入日期 YYYY-MM-DD") }
            putJsonObject("status") { put("type", "string"); put("description", "使用中 / 闲置 / 已退役 / 愿望") }
            putJsonObject("uses") { put("type", "number"); put("description", "已经用过几次，按次摊成本用") }
            putJsonObject("note") { put("type", "string"); put("description", "备注：配置、在哪买的") }
            putJsonObject("photo") {
                put("type", "boolean")
                put("description", "要不要用这一轮的图片当照片，默认 true")
            }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, context ->
            val name = args.str("name")?.trim().orEmpty()
            if (name.isEmpty()) return@AiTool ToolResult.Fail("物品名没给")
            val id = LedgerOps.newId("item")
            val wantPhoto = args.str("photo")?.lowercase() != "false"
            val photoPath = if (wantPhoto) context.latestPhoto() else null
            var photoName = ""
            var cutoutName = ""
            var photoNote = ""
            if (photoPath != null) {
                val prepared = context.itemPhoto?.invoke(id, photoPath)
                if (prepared != null) {
                    photoName = prepared.first
                    cutoutName = prepared.second
                    photoNote = if (cutoutName.isNotEmpty()) "，照片已抠成白边图" else "，照片存好了"
                } else {
                    photoNote = "，但照片没能存下来"
                }
            }
            val status = args.str("status").orEmpty()
            val price = args.money("price_yuan")
            stageItem(
                ctx = context,
                action = AiEdit.ACTION_ADD,
                title = "加物品 · $name",
                targetId = id,
                extra = mapOf("%%photo_note" to photoNote),
                fields = buildMap {
                    put("name", name)
                    put("kind", args.str("kind").orEmpty())
                    put("price", price?.let { Fmt.cents(it).replace(",", "") }.orEmpty())
                    put("boughtAt", args.str("bought_at").orEmpty())
                    put("status", status)
                    put("uses", args.int("uses")?.toString().orEmpty())
                    put("note", args.str("note").orEmpty())
                    put("photo", photoName)
                    put("cutout", cutoutName)
                    put("createdAt", Fmt.stamp())
                },
            )
        },
    )

    private fun updateItem(ctx: ToolContext) = AiTool(
        name = "update_item",
        title = "改物品",
        desc = "改一件已有物品（先进待确认箱）。用 list_items 里的名字定位，只传要改的字段。" +
            "改状态为「已退役」会自动记下退役日期，之后每天成本就不再往上涨了。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "物品名，用来定位") }
            putJsonObject("new_name") { put("type", "string"); put("description", "新名字") }
            putJsonObject("kind") { put("type", "string"); put("description", "新类型") }
            putJsonObject("price_yuan") { put("type", "number"); put("description", "新的买入价（元）") }
            putJsonObject("bought_at") { put("type", "string"); put("description", "新的购入日期") }
            putJsonObject("status") { put("type", "string"); put("description", "新状态") }
            putJsonObject("uses") { put("type", "number"); put("description", "用过的次数") }
            putJsonObject("note") { put("type", "string"); put("description", "新备注") }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, context ->
            val key = args.str("name").orEmpty()
            val items = context.ledger().items
            val found = items.filter { it.name.contains(key, ignoreCase = true) }
            val item = when {
                found.isEmpty() -> return@AiTool ToolResult.Fail("没有名字里带「$key」的物品，先 list_items 看看。")
                found.size > 1 -> return@AiTool ToolResult.Fail(
                    "有 ${found.size} 件都对得上（${found.joinToString("、") { it.name }}），说得再具体点。",
                )
                else -> found.first()
            }
            val nextStatus = args.str("status").orEmpty()
            stageItem(
                ctx = context,
                action = AiEdit.ACTION_UPDATE,
                title = "改物品 · ${item.name}",
                targetId = item.id,
                extra = emptyMap(),
                fields = buildMap {
                    put("name", args.str("new_name") ?: item.name)
                    put("kind", args.str("kind") ?: item.kind)
                    put("price", args.money("price_yuan")?.let { Fmt.cents(it).replace(",", "") }
                        ?: Fmt.cents(item.price).replace(",", ""))
                    put("boughtAt", args.str("bought_at") ?: item.boughtAt)
                    put("status", nextStatus.ifBlank { item.status })
                    put("uses", args.int("uses")?.toString() ?: item.uses.toString())
                    put("note", args.str("note") ?: item.note)
                    // 状态改成「已退役」时记下今天：每天成本要在这儿停住
                    if (nextStatus.contains("退役") || nextStatus == "retired") {
                        put("retiredAt", item.retiredAt.ifEmpty { Fmt.today() })
                    }
                },
            )
        },
    )

    private fun deleteItem(ctx: ToolContext) = AiTool(
        name = "delete_item",
        title = "删物品",
        desc = "删掉一件物品（先进待确认箱，用户确认后才真删）。只是不再用了应该改状态为「已退役」，删掉是彻底不要了。",
        params = buildJsonObject {
            putJsonObject("name") { put("type", "string"); put("description", "物品名") }
        },
        required = listOf("name"),
        kind = ToolKind.LOCAL,
        run = { args, context ->
            val key = args.str("name").orEmpty()
            val found = context.ledger().items.filter { it.name.contains(key, ignoreCase = true) }
            when {
                found.isEmpty() -> ToolResult.Fail("没有名字里带「$key」的物品。")
                found.size > 1 -> ToolResult.Fail("有 ${found.size} 件都对得上，说得再具体点。")
                else -> stageItem(
                    ctx = context,
                    action = AiEdit.ACTION_DELETE,
                    title = "删物品 · ${found.first().name}",
                    targetId = found.first().id,
                    extra = emptyMap(),
                    fields = mapOf("name" to found.first().name),
                )
            }
        },
    )

    /**
     * 塞进待确认箱。物品这条还有个额外动作：让确认页能看出来「这张图是新拍的」，
     * 所以把照片说明作为一条副标题塞进 title（`%%photo_note` 是个约定字段，
     * 别的地方读不到它，只是用来在结果里说清楚）。
     */
    private fun stageItem(
        ctx: ToolContext,
        action: String,
        title: String,
        targetId: String,
        extra: Map<String, String>,
        fields: Map<String, String>,
    ): ToolResult {
        val sink = ctx.stage ?: return ToolResult.Fail("这个版本还不能改物品")
        val edit = AiEdit(
            id = nextId("edit"),
            action = action,
            entity = AiEdits.ENTITY_ITEM,
            title = title,
            fields = fields,
            targetId = targetId,
        )
        sink(edit)
        val line = AiEdits.after(ctx.ledger(), edit)
        val note = extra["%%photo_note"].orEmpty()
        return ToolResult.Ok(
            "已放进待确认：$title → $line$note。用户还要在页面上确认，别当成已经存好了。",
            "待确认 · $title",
        )
    }
}
