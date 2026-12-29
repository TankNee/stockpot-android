package cn.neeto.stockpot.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.contentOrNull

/**
 * 账本模型。字段名与桌面端 `ledger.json` 完全一致（camelCase），
 * 因此手机导出的文件可以直接丢回桌面端打开，反过来也一样。
 *
 * 金额一律用 **分**（Long）存储：浮点元在几千行汇总后必然漂移，
 * 差一分钱的账本没人敢信。
 */

object Kind {
    const val EXPENSE = "expense"
    const val INCOME = "income"
    const val TRANSFER = "transfer"
}

object Source {
    const val MANUAL = "manual"
    const val WECHAT = "wechat"
    const val ALIPAY = "alipay"
    const val ICOST = "icost"
    const val GENERIC = "generic"
    const val IMPORTED = "imported"

    /** AI 读表整理后导入的账单（Excel / CSV 列映射） */
    const val AI = "ai"
}

@Serializable
@Immutable
data class Entry(
    val id: String,
    /** `YYYY-MM-DD` */
    val date: String,
    /** `HH:MM`，手工记账通常为空 */
    val time: String = "",
    /** expense | income | transfer */
    val kind: String = Kind.EXPENSE,
    /** 分，永远为正 */
    val amount: Long = 0,
    val category: String = "",
    val account: String = "",
    val counterparty: String = "",
    val note: String = "",
    val source: String = Source.MANUAL,
    /** 平台交易单号，用于重复导入去重 */
    val externalId: String = "",
    /** 不计入合计：退款行、账户互转 */
    val excluded: Boolean = false,
    /** 被整理功能收起的行：仍保留在文件里，但不出现在列表和合计中 */
    val archived: Boolean = false,
    /** 已退回的金额（分），实际成本 = amount - refundedAmount */
    val refundedAmount: Long = 0,
    val refundedAt: String = "",
    /**
     * 退款配对：支出行存退款行的 id，退款行存原支出的 id，两边互相指认。
     * 只存单条（桌面端的 refundedAmount 也只记总额和最新日期），
     * 有了它点一下就能跳到对面那条，不用再按金额日期去猜。
     * 桌面端读到这个未知字段会忽略，导出回去也不影响它的账。
     */
    val refundLinkId: String = "",
    /** 人工确认过的分类，自动重排不会覆盖 */
    val categoryLocked: Boolean = false,
    val projectId: String = "",
    val createdAt: String = "",
) {
    /** 计入统计时这一行真正花掉的钱。 */
    val effectiveAmount: Long
        get() = if (kind == Kind.EXPENSE) (amount - refundedAmount).coerceAtLeast(0) else amount

    val countsTowardTotals: Boolean
        get() = !excluded && !archived
}

@Serializable
@Immutable
data class CategoryDef(
    val name: String,
    /** 空表示顶级分类 */
    val parent: String = "",
    /** expense | income | 空（两者皆可） */
    val kind: String = "",
    val icon: String = "",
    val description: String = "",
) {
    val path: String
        get() = if (parent.isEmpty()) name else "$parent/$name"

    val isGroup: Boolean get() = parent.isEmpty()
}

/**
 * 老账本里分类是一个纯字符串数组（`["餐饮", "交通"]`），新格式是对象。
 * 两种都读得进来。
 */
object CategoryListSerializer :
    JsonTransformingSerializer<List<CategoryDef>>(ListSerializer(CategoryDef.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonArray) {
            JsonArray(
                element.map { item ->
                    (item as? JsonPrimitive)?.contentOrNull
                        ?.let { JsonObject(mapOf("name" to JsonPrimitive(it))) }
                        ?: item
                },
            )
        } else {
            element
        }
}

@Serializable
@Immutable
data class Rule(
    val id: String,
    val pattern: String,
    val category: String,
)

@Serializable
@Immutable
data class Project(
    val id: String,
    val name: String,
    val note: String = "",
    val startDate: String = "",
    val endDate: String = "",
    val archived: Boolean = false,
    val createdAt: String = "",
    /** 图标 key，和分类共用一套；空就是默认的文件夹 */
    val icon: String = "",
)

/** 物品类型。存字符串，和分类一样不做成枚举——加一类不用动库结构。 */
object ItemKind {
    const val DIGITAL = "digital"
    const val HOME = "home"
    const val CLOTHING = "clothing"
    const val FURNITURE = "furniture"
    const val TRANSPORT = "transport"
    const val HOBBY = "hobby"
    const val BOOK = "book"
    const val OTHER = "other"
}

object ItemStatus {
    /** 天天在用 */
    const val IN_USE = "in_use"

    /** 闲置：还在，但这阵子没怎么碰 */
    const val IDLE = "idle"

    /** 已退役：卖掉了、坏了、送人了，不再算持有成本 */
    const val RETIRED = "retired"

    /** 愿望清单：还没买，用来算「买下来每天多少钱」 */
    const val WISH = "wish"
}

/**
 * 一件实物资产。
 *
 * 和账户的区别：账户是「有多少钱」，物品是「买了什么、每天摊下来多少钱」。
 * 价格是**分**；图片只存文件名，真图躺在 `filesDir/items/`，同步的是账本 JSON，
 * 不把几 MB 的照片塞进去。
 */
@Serializable
@Immutable
data class Item(
    val id: String,
    val name: String,
    /** 见 [ItemKind] */
    val kind: String = ItemKind.OTHER,
    /** 分 */
    val price: Long = 0,
    /** `YYYY-MM-DD`；愿望清单可以留空 */
    val boughtAt: String = "",
    /** 见 [ItemStatus] */
    val status: String = ItemStatus.IN_USE,
    val note: String = "",
    /** 原图文件名 */
    val photo: String = "",
    /** 白边展示图文件名（抠图 + 白边那版） */
    val cutout: String = "",
    /** 用了几次。按次摊成本时用它 */
    val uses: Int = 0,
    /** 退役/处置日期 */
    val retiredAt: String = "",
    val createdAt: String = "",
)

/**
 * 余额改过一次的记录。账户余额是手填的，改完之后只看得见最后一个数，
 * 想不起来「上次填的是多少」——尤其是填错一位小数点的时候。
 * 只在 [Wallet] 里留最近几条，不参与任何统计。
 */
@Serializable
@Immutable
data class BalanceChange(
    /** ISO 时间戳（`Fmt.stamp()`） */
    val at: String = "",
    /** 分，改之前 */
    val from: Long = 0,
    /** 分，改之后 */
    val to: Long = 0,
)

@Serializable
@Immutable
data class Wallet(
    val id: String,
    val name: String,
    /** debit | credit | cash | investment | fund | insurance | lending | deposit | pension | provident | medical | other */
    val kind: String = "debit",
    val institution: String = "",
    /** 分。信用卡把欠款记成负数，净资产就不用特判 */
    val balance: Long = 0,
    val note: String = "",
    /** 关掉之后余额只在本页显示，不进净资产和资产构成 */
    val countInAssets: Boolean = true,
    /** 记账时的账户候选里是否出现 */
    val selectable: Boolean = true,
    val updatedAt: String = "",
    /** 余额（信用卡是待还）最近几次改动，新的在前，最多十来条 */
    val history: List<BalanceChange> = emptyList(),
)

@Serializable
@Immutable
data class ImportRecord(
    val id: String,
    val file: String,
    val source: String,
    val added: Int,
    val skipped: Int,
    val importedAt: String,
)

@Serializable
@Immutable
data class Ledger(
    val entries: List<Entry> = emptyList(),
    @Serializable(with = CategoryListSerializer::class)
    val categories: List<CategoryDef> = emptyList(),
    val accounts: List<String> = emptyList(),
    val imports: List<ImportRecord> = emptyList(),
    val wallets: List<Wallet> = emptyList(),
    val projects: List<Project> = emptyList(),
    val rules: List<Rule> = emptyList(),
    /** 实物资产（物品页）。图片文件不在账本里，只记文件名 */
    val items: List<Item> = emptyList(),
    val ignoredDuplicates: List<String> = emptyList(),
    val ignoredRepayments: List<String> = emptyList(),
    /** 股票池与券商账户，结构对着桌面端的 stockpot.json */
    val stocks: List<Stock> = emptyList(),
    val stockAccounts: List<StockAccount> = emptyList(),
    val schemaVersion: Int = SCHEMA_VERSION,
) {
    fun categoryKind(path: String): String {
        val direct = categories.firstOrNull { it.path == path }?.kind.orEmpty()
        if (direct.isNotEmpty()) return direct
        val group = path.substringBefore('/')
        return categories.firstOrNull { it.name == group && it.parent.isEmpty() }?.kind.orEmpty()
    }

    fun projectOf(entry: Entry): Project? =
        if (entry.projectId.isEmpty()) null else projects.firstOrNull { it.id == entry.projectId }

    /** 分类树：支出分组在前、通用居中、收入最后，叶子跟在父级后面。 */
    /**
     * 两层分类树。按 path 去重：同步/导入或者桌面端改名撞车时，账本里可能出现
     * 两个同名分组；列表用 path 当 key，重复一条就会让 LazyColumn 抛
     * 「Key was already used」直接崩，所以这里先兜住。
     */
    fun categoryTree(): List<Pair<CategoryDef, List<CategoryDef>>> {
        val seen = HashSet<String>()
        val groups = categories
            .filter { it.parent.isEmpty() }
            .filter { seen.add(it.path) }
            .sortedBy { def -> when (def.kind) { Kind.EXPENSE -> 0; "" -> 1; else -> 2 } }
        return groups.map { group ->
            group to categories.filter { it.parent == group.name }.distinctBy { it.path }
        }
    }

    companion object {
        const val SCHEMA_VERSION = 4
    }
}

/** 顶级分类的默认图标键，UI 把它映射成字形。 */
fun builtinIcon(name: String): String = when (name) {
    // 分组级的默认值
    "餐饮", "吃喝" -> "food"
    "交通", "出行" -> "transport"
    "购物", "买" -> "shopping"
    "居住", "住" -> "home"
    "娱乐", "休闲" -> "fun"
    "医疗", "健康" -> "health"
    "教育", "学习", "成长" -> "book"
    "通讯" -> "phone"
    "人情", "社交" -> "gift"
    "其他" -> "dots"
    "工资", "收入" -> "salary"
    "理财", "投资" -> "invest"
    "转账" -> "transfer"
    "退款" -> "refund"
    // 具体一点的，子分类也能直接猜对
    "早餐", "午餐", "晚餐", "夜宵", "食堂" -> "food"
    "咖啡", "奶茶" -> "coffee"
    "外卖" -> "takeout"
    "零食" -> "snack"
    "酒", "酒水" -> "drink"
    "轻食", "沙拉" -> "salad"
    "地铁", "地铁公交", "公交" -> "bus"
    "打车", "出租车", "网约车" -> "taxi"
    "加油", "油费" -> "fuel"
    "停车" -> "parking"
    "骑行", "自行车" -> "bike"
    "日用", "日用品" -> "basket"
    "服饰", "衣服" -> "shirt"
    "数码", "电子" -> "device"
    "美妆", "化妆" -> "beauty"
    "房租", "房贷" -> "rent"
    "水电", "水电燃气", "电费", "水费", "燃气" -> "bolt"
    "维修", "修理" -> "repair"
    "电影" -> "film"
    "游戏" -> "game"
    "旅行", "旅游" -> "travel"
    "宠物" -> "pet"
    "孩子", "育儿" -> "kid"
    "药品", "药" -> "pill"
    "健身", "运动" -> "gym"
    "学费", "培训" -> "school"
    "网络", "宽带" -> "net"
    "红包" -> "redpacket"
    "奖金", "年终奖" -> "bonus"
    else -> ""
}

private val DEFAULT_CATEGORIES = listOf(
    Triple("餐饮", "", "expense"),
    Triple("早餐", "餐饮", "expense"),
    Triple("午餐", "餐饮", "expense"),
    Triple("晚餐", "餐饮", "expense"),
    Triple("咖啡", "餐饮", "expense"),
    Triple("外卖", "餐饮", "expense"),
    Triple("交通", "", "expense"),
    Triple("地铁公交", "交通", "expense"),
    Triple("打车", "交通", "expense"),
    Triple("加油", "交通", "expense"),
    Triple("购物", "", "expense"),
    Triple("日用", "购物", "expense"),
    Triple("服饰", "购物", "expense"),
    Triple("数码", "购物", "expense"),
    Triple("居住", "", "expense"),
    Triple("房租", "居住", "expense"),
    Triple("水电燃气", "居住", "expense"),
    Triple("娱乐", "", "expense"),
    Triple("影音", "娱乐", "expense"),
    Triple("旅行", "娱乐", "expense"),
    Triple("医疗", "", "expense"),
    Triple("教育", "", "expense"),
    Triple("通讯", "", "expense"),
    Triple("人情", "", "expense"),
    Triple("其他", "", ""),
    Triple("工资", "", "income"),
    Triple("奖金", "", "income"),
    Triple("理财收益", "", "income"),
    Triple("退款", "", "income"),
    Triple("转账", "", ""),
)

/** 内置关键词规则：导入时最先命中的最长模式胜出。 */
private val DEFAULT_RULES = listOf(
    "星巴克" to "餐饮/咖啡",
    "瑞幸" to "餐饮/咖啡",
    "咖啡" to "餐饮/咖啡",
    "麦当劳" to "餐饮",
    "肯德基" to "餐饮",
    "美团外卖" to "餐饮/外卖",
    "饿了么" to "餐饮/外卖",
    "外卖" to "餐饮/外卖",
    "餐厅" to "餐饮",
    "火锅" to "餐饮",
    "滴滴" to "交通/打车",
    "出租" to "交通/打车",
    "打车" to "交通/打车",
    "地铁" to "交通/地铁公交",
    "公交" to "交通/地铁公交",
    "高铁" to "交通",
    "机票" to "交通",
    "航空" to "交通",
    "加油" to "交通/加油",
    "停车" to "交通",
    "通行费" to "交通",
    "淘宝" to "购物",
    "天猫" to "购物",
    "京东" to "购物",
    "拼多多" to "购物",
    "超市" to "购物",
    "便利店" to "购物",
    "房租" to "居住/房租",
    "物业" to "居住",
    "水费" to "居住/水电燃气",
    "电费" to "居住/水电燃气",
    "燃气" to "居住/水电燃气",
    "电影" to "娱乐/影音",
    "游戏" to "娱乐",
    "会员" to "娱乐",
    "旅游" to "娱乐/旅行",
    "医院" to "医疗",
    "药房" to "医疗",
    "学费" to "教育",
    "书" to "教育",
    "话费" to "通讯",
    "工资" to "工资",
)

fun defaultCategories(): List<CategoryDef> = DEFAULT_CATEGORIES.map { (name, parent, kind) ->
    CategoryDef(name = name, parent = parent, kind = kind, icon = builtinIcon(name))
}

fun defaultRules(): List<Rule> = DEFAULT_RULES.mapIndexed { index, (pattern, category) ->
    Rule(id = "seed-$index", pattern = pattern, category = category)
}

/** 空账本带上默认分类与规则，新装应用即可用。 */
fun emptyLedger(): Ledger = Ledger(
    categories = defaultCategories(),
    rules = defaultRules(),
    schemaVersion = Ledger.SCHEMA_VERSION,
)

/**
 * 读入后的整理：
 * - 分类/规则为空时补默认值（老文件或首次启动）
 * - 补上顶级分类缺失的图标
 * - 过滤掉 id 为空的行
 * - 信用卡余额一律记成负数（欠款），老账本里填成正数的顺手翻过来
 * - 持仓如果找不到对应的股票（股票池里没有它），直接丢掉
 */
fun Ledger.normalized(): Ledger {
    val seededCategories = if (categories.isEmpty()) defaultCategories() else categories
    val withIcons = seededCategories.map { def ->
        if (def.icon.isEmpty() && def.parent.isEmpty()) def.copy(icon = builtinIcon(def.name)) else def
    }
    // 去重（同名同父只留一个），保持原顺序
    val deduped = withIcons.distinctBy { it.parent + "\u0000" + it.name }
    val kept = entries.filter { it.id.isNotEmpty() }
    val ids = kept.map { it.id }.toHashSet()
    // 持仓是挂在股票 id 上的，股票池里没有这只票就没有名字、也没有行情。
    // 这种「孤儿持仓」是同步合并留下的：一端删了持仓顺手把股票也清了，
    // 另一端的老快照把持仓补回来，票却没跟着回来——列表里看不见，市值和「N 个持仓」却还算着它。
    val stockIds = stocks.map { it.id }.toHashSet()
    val keptAccounts = stockAccounts.map { account ->
        if (account.entries.keys.all { it in stockIds }) {
            account
        } else {
            account.copy(entries = account.entries.filterKeys { it in stockIds })
        }
    }
    return copy(
        // 合并、删除之后可能留下指向不存在条目的退款配对，载入时一次性松开
        entries = kept.map { entry ->
            if (entry.refundLinkId.isNotEmpty() && entry.refundLinkId !in ids) {
                entry.copy(refundLinkId = "")
            } else {
                entry
            }
        },
        categories = deduped,
        rules = if (rules.isEmpty()) {
            defaultRules()
        } else {
            rules.filter { it.pattern.isNotEmpty() }
                // 界面用 id+关键词+分类 当列表 key；这里去重一次，
                // 老账本里空 id 的规则不会在滚动时把列表打崩
                .distinctBy { it.id + "\u0000" + it.pattern + "\u0000" + it.category }
        },
        wallets = wallets.map { if (it.kind == "credit" && it.balance > 0) it.copy(balance = -it.balance) else it },
        // 物品：id 空的行留不住（列表 key 会撞），同名同价的重复项只留一条
        items = items.filter { it.id.isNotEmpty() && it.name.isNotBlank() }
            .distinctBy { it.id },
        stockAccounts = keptAccounts,
        schemaVersion = Ledger.SCHEMA_VERSION,
    )
}

/** 信用卡的余额代表欠款，统一按负数记账；资产页显示时再取绝对值当「待还」。 */
fun Wallet.signedBalance(): Long = if (kind == "credit") -kotlin.math.abs(balance) else balance
