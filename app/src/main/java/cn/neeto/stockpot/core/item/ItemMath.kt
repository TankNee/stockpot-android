package cn.neeto.stockpot.core.item

import cn.neeto.stockpot.core.model.Item
import cn.neeto.stockpot.core.model.ItemKind
import cn.neeto.stockpot.core.model.ItemStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 物品的几个数：持有多少天、每天摊多少钱、一次多少钱。
 *
 * 纯计算，不碰 Android——这样单测能直接跑，界面和 AI 用的也是同一套口径。
 * 金额一律分。
 */
object ItemMath {

    /** 类型的显示名，顺序就是编辑页里那一排的顺序。 */
    val kinds: List<Pair<String, String>> = listOf(
        ItemKind.DIGITAL to "数码",
        ItemKind.HOME to "家电",
        ItemKind.FURNITURE to "家具",
        ItemKind.CLOTHING to "服饰",
        ItemKind.TRANSPORT to "出行",
        ItemKind.HOBBY to "兴趣",
        ItemKind.BOOK to "书籍",
        ItemKind.OTHER to "其他",
    )

    /** 状态的显示名，顺序就是卡片上那个小标签的优先级。 */
    val statuses: List<Pair<String, String>> = listOf(
        ItemStatus.IN_USE to "使用中",
        ItemStatus.IDLE to "闲置",
        ItemStatus.RETIRED to "已退役",
        ItemStatus.WISH to "愿望",
    )

    fun kindLabel(kind: String): String =
        kinds.firstOrNull { it.first == kind }?.second ?: "其他"

    fun statusLabel(status: String): String =
        statuses.firstOrNull { it.first == status }?.second ?: "使用中"

    /**
     * 持有天数，含买入当天。
     *
     * 退役的算到退役那天为止——退役之后还按天摊成本，等于把已经卖掉的东西
     * 一直算在你头上，看着会越来越便宜，其实是假的。
     */
    fun daysOwned(item: Item, today: LocalDate = LocalDate.now()): Long {
        val start = runCatching { LocalDate.parse(item.boughtAt) }.getOrNull() ?: return 0
        val end = if (item.status == ItemStatus.RETIRED) {
            runCatching { LocalDate.parse(item.retiredAt) }.getOrNull() ?: today
        } else {
            today
        }
        return ChronoUnit.DAYS.between(start, end).coerceAtLeast(0) + 1
    }

    /**
     * 每天成本（分/天）。四舍五入，5 进 1——2.5 分该显示 3 分，
     * `kotlin.math.round` 的「.5 取偶」会让 2.5 掉回 2。
     *
     * 愿望清单还没买，不摊成本，返回 0。
     */
    fun dailyCost(item: Item, today: LocalDate = LocalDate.now()): Long {
        if (item.status == ItemStatus.WISH) return 0
        if (item.price <= 0) return 0
        val days = daysOwned(item, today)
        if (days <= 0) return 0
        return (item.price + days / 2) / days
    }

    /** 按次摊（分/次）。一次都没用过就只能返回 0，界面上不显示这一行。 */
    fun costPerUse(item: Item): Long {
        if (item.uses <= 0 || item.price <= 0) return 0
        return (item.price + item.uses / 2) / item.uses
    }

    /**
     * 物品总值（分）。默认不含已退役和愿望清单——
     * 卖掉的和还没买的都不是「现在拥有的东西」。
     */
    fun totalValue(
        items: List<Item>,
        includeRetired: Boolean = false,
        includeWish: Boolean = false,
    ): Long = items.sumOf { item ->
        when {
            item.status == ItemStatus.RETIRED && !includeRetired -> 0
            item.status == ItemStatus.WISH && !includeWish -> 0
            else -> item.price
        }
    }

    /** 每天成本合计：只算还在用的，退役的和愿望的不进这个数。 */
    fun totalDailyCost(items: List<Item>, today: LocalDate = LocalDate.now()): Long =
        items.filter { it.status == ItemStatus.IN_USE || it.status == ItemStatus.IDLE }
            .sumOf { dailyCost(it, today) }
}
