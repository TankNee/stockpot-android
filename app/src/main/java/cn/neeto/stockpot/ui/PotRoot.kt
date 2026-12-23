package cn.neeto.stockpot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.core.ai.AiEdit
import cn.neeto.stockpot.core.telemetry.Telemetry
import cn.neeto.stockpot.core.data.Fmt
import cn.neeto.stockpot.core.data.StockMath
import cn.neeto.stockpot.AppShortcuts
import cn.neeto.stockpot.LaunchAction
import cn.neeto.stockpot.core.model.Entry
import cn.neeto.stockpot.core.model.Kind
import cn.neeto.stockpot.core.model.Ledger
import cn.neeto.stockpot.core.model.Wallet
import cn.neeto.stockpot.core.util.Documents
import androidx.compose.material.icons.outlined.Undo
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.ai.AiHistoryDrawer
import cn.neeto.stockpot.ui.components.EditorAnim
import cn.neeto.stockpot.ui.components.EditorReveal
import cn.neeto.stockpot.ui.components.Haptic
import cn.neeto.stockpot.ui.components.LocalRowAnchors
import cn.neeto.stockpot.core.util.Diag
import cn.neeto.stockpot.ui.components.LocalCategoryIcons
import cn.neeto.stockpot.ui.components.effectiveIcon
import cn.neeto.stockpot.ui.components.PotConfirmSheet
import cn.neeto.stockpot.ui.components.RowAnchors
import cn.neeto.stockpot.ui.components.rowAnchor
import cn.neeto.stockpot.ui.components.rememberHaptics
import cn.neeto.stockpot.ui.screens.AccountScreen
import cn.neeto.stockpot.ui.screens.AiReviewOverlay
import cn.neeto.stockpot.ui.screens.AiScreen
import cn.neeto.stockpot.ui.screens.AiSuggestion
import cn.neeto.stockpot.ui.screens.AiSuggestionPage
import cn.neeto.stockpot.ui.screens.AiSettingsScreen
import cn.neeto.stockpot.ui.screens.AssetsScreen
import cn.neeto.stockpot.ui.screens.CategoriesScreen
import cn.neeto.stockpot.ui.screens.DataScreen
import cn.neeto.stockpot.ui.screens.RefundPickScreen
import cn.neeto.stockpot.ui.screens.RefundScreen
import cn.neeto.stockpot.ui.screens.EntriesScreen
import cn.neeto.stockpot.ui.screens.EntryEditorScreen
import cn.neeto.stockpot.ui.screens.ImportScreen
import cn.neeto.stockpot.ui.screens.PANE_FUNDS
import cn.neeto.stockpot.ui.screens.PaneSwitch
import cn.neeto.stockpot.ui.screens.ItemSettingsScreen
import cn.neeto.stockpot.ui.screens.OverviewScreen
import cn.neeto.stockpot.ui.screens.RulesScreen
import cn.neeto.stockpot.ui.screens.ProjectDetailScreen
import cn.neeto.stockpot.ui.screens.ProjectsScreen
import cn.neeto.stockpot.ui.screens.SettingsScreen
import cn.neeto.stockpot.ui.screens.StockAccountScreen
import cn.neeto.stockpot.ui.screens.HoldingEditorScreen
import cn.neeto.stockpot.ui.screens.StockDetailScreen
import cn.neeto.stockpot.ui.screens.StocksScreen
import cn.neeto.stockpot.ui.screens.ThemeScreen
import cn.neeto.stockpot.ui.screens.TitleSwapScreen
import cn.neeto.stockpot.ui.screens.WalletEditorScreen
import cn.neeto.stockpot.ui.screens.WalletKindScreen
import cn.neeto.stockpot.ui.theme.LocalPotColors
import cn.neeto.stockpot.ui.theme.PorcelainDeck
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class PotTab(
    val id: String,
    val label: String,
    val icon: ImageVector,
    /** 选中时换成实心图标，跟 BiliPai 一样 */
    val iconActive: ImageVector,
    val hint: String,
)

/**
 * 全部 tab。AI 这一格可以关掉（设置里），关掉之后它连同设置入口一起从底栏消失；
 * 但序号还按这张全表算——关掉一格不该让别的页面的进出方向反过来。
 */
private val tabs = listOf(
    PotTab("overview", "总览", Icons.Outlined.PieChart, Icons.Filled.PieChart, "本地记账 · 登录后可同步到自己的服务器"),
    PotTab("entries", "流水", Icons.Outlined.ReceiptLong, Icons.Filled.ReceiptLong, "每一笔都可以改，也可以删"),
    PotTab("assets", "资产", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet, "账户余额与净资产，余额自己维护"),
    PotTab("ai", "AI", Icons.Outlined.AutoAwesome, Icons.Outlined.AutoAwesome, "会自己翻账本、算资产、看持仓的助手"),
    PotTab("settings", "设置", Icons.Outlined.Settings, Icons.Filled.Settings, "外观、分类、规则、导入与云同步"),
)

/** 底栏上真正画哪几格。排序跟 [tabs] 一致，只是少一个。 */
private fun shownTabs(showAi: Boolean): List<PotTab> =
    if (showAi) tabs else tabs.filter { it.id != TAB_AI }

/** 压在 tab 之上的页面：导入、项目列表、项目详情、账户添加。 */
private const val ROUTE_IMPORT = "import"
private const val ROUTE_PROJECTS = "projects"
private const val PROJECT_PREFIX = "project/"
private const val ROUTE_WALLET_EDIT = "wallet-edit"
private const val ROUTE_WALLET_KIND = "wallet-kind"
private const val ROUTE_STOCKS = "stocks"
private const val ROUTE_TITLE_SWAP = "title-swap"
/** 设置里的「账号」是独立的一页，不再塞在设置页的弹层里 */
private const val ROUTE_ACCOUNT = "settings/account"
/** 分类管理、关键词规则也各占一页：列表和编辑都在里面，不再挤在弹层里 */
private const val ROUTE_CATEGORIES = "settings/categories"
private const val ROUTE_RULES = "settings/rules"
/** 导入、导出、清空都收进「数据管理」这一页 */
private const val ROUTE_DATA = "settings/data"
/** 退款配对：待配退款、可退支出、已配对三堆东西都在这一页 */
private const val ROUTE_REFUNDS = "settings/refunds"
/** 主题：五套配色各一张缩略图和预设色，深浅也在这一页 */
private const val ROUTE_THEME = "settings/theme"
/** AI 的接口、模型、MCP、技能都在这一页 */
private const val ROUTE_AI_SETTINGS = "settings/ai"
/** 物品：白边图粗细、抠图容差、成本口径 */
private const val ROUTE_ITEM_SETTINGS = "settings/items"
private const val TAB_AI = "ai"
private const val STOCK_ACC_PREFIX = "stock-acc/"
private const val STOCK_DETAIL_PREFIX = "stock/"
/** 添加 / 编辑持仓：stock-holding/<账户 id>[/<股票 id>]，不带股票 id 就是新建 */
private const val STOCK_HOLDING_PREFIX = "stock-holding/"

private fun tabIndex(id: String): Int = tabs.indexOfFirst { it.id == id }.let { if (it < 0) 0 else it }

/**
 * 谁在谁上面。tab 之间比序号，叠加页统一排在所有 tab 后面，
 * 项目详情再压在项目列表上面，这样返回时动画方向不会反。
 */
private fun routeOrder(route: String): Int = when {
    route.startsWith(PROJECT_PREFIX) -> 100
    route == ROUTE_WALLET_EDIT -> 98
    route == ROUTE_WALLET_KIND -> 97
    route.startsWith(STOCK_HOLDING_PREFIX) -> 99
    route.startsWith(STOCK_DETAIL_PREFIX) -> 96
    route.startsWith(STOCK_ACC_PREFIX) -> 95
    route == ROUTE_STOCKS -> 94
    route == ROUTE_CATEGORIES || route == ROUTE_RULES || route == ROUTE_DATA ||
        route == ROUTE_REFUNDS || route == ROUTE_THEME || route == ROUTE_AI_SETTINGS ||
        route == ROUTE_ITEM_SETTINGS -> 93
    route == ROUTE_ACCOUNT -> 92
    route == ROUTE_TITLE_SWAP -> 91
    route == ROUTE_PROJECTS || route == ROUTE_IMPORT -> 90
    else -> tabIndex(route)
}

private fun isOverlay(route: String): Boolean =
    route == ROUTE_IMPORT || route == ROUTE_PROJECTS || route.startsWith(PROJECT_PREFIX) ||
        route == ROUTE_WALLET_EDIT || route == ROUTE_WALLET_KIND ||
        route == ROUTE_STOCKS || route.startsWith(STOCK_ACC_PREFIX) ||
        route.startsWith(STOCK_DETAIL_PREFIX) || route.startsWith(STOCK_HOLDING_PREFIX) ||
        route == ROUTE_TITLE_SWAP ||
        route == ROUTE_ACCOUNT || route == ROUTE_CATEGORIES || route == ROUTE_RULES ||
        route == ROUTE_DATA || route == ROUTE_REFUNDS || route == ROUTE_THEME ||
        route == ROUTE_AI_SETTINGS || route == ROUTE_ITEM_SETTINGS

/** tab 访问轨迹，用来接管返回键：去哪儿的顺序都记着，返回就一步步退。 */
private const val TRAIL_SEP = "|"

/**
 * 埋点里的页面名：带 id 的叠加页归到同一类，其余直接用路由名
 * （管理台的 pageLabel 按这些名字映射中文）。
 */
private fun pageOfRoute(route: String): String = when {
    route.startsWith(PROJECT_PREFIX) -> PROJECT_PREFIX
    route.startsWith(STOCK_ACC_PREFIX) -> STOCK_ACC_PREFIX
    route.startsWith(STOCK_DETAIL_PREFIX) -> STOCK_DETAIL_PREFIX
    route.startsWith(STOCK_HOLDING_PREFIX) -> STOCK_HOLDING_PREFIX
    else -> route
}

private fun decodeTrail(encoded: String): List<String> =
    encoded.split(TRAIL_SEP).filter { it.isNotEmpty() }.ifEmpty { listOf("overview") }

private fun encodeTrail(trail: List<String>): String = trail.joinToString(TRAIL_SEP)

@Composable
fun PotRoot(
    vm: PotViewModel,
    incomingFile: Documents.Picked?,
    onIncomingConsumed: () -> Unit,
    /** 长按桌面图标点进来的那一下；执行完由外面清掉。 */
    launchAction: LaunchAction? = null,
    onLaunchConsumed: () -> Unit = {},
) {
    val colors = LocalPotColors.current
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    // 还在读库 / 正在等第一轮云端对账：这时候的「空」不作数
    val phase by vm.phase.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    // AI 那一格显不显示存在 AI 自己的设置里（它归 AI 管，不归外观管）
    val aiPrefs by vm.aiPrefs.collectAsStateWithLifecycle()
    val quotes by vm.quotes.collectAsStateWithLifecycle()
    val quoteBusy by vm.quoteBusy.collectAsStateWithLifecycle()
    val quoteNote by vm.quoteNote.collectAsStateWithLifecycle()
    val rates by vm.rates.collectAsStateWithLifecycle()
    val candles by vm.candles.collectAsStateWithLifecycle()
    val minutes by vm.minutes.collectAsStateWithLifecycle()

    var route by rememberSaveable { mutableStateOf("overview") }
    var lastTab by rememberSaveable { mutableStateOf("overview") }
    /** 依次点过哪些 tab，返回键按这个轨迹倒退。 */
    var tabTrail by rememberSaveable { mutableStateOf("overview") }
    /** 叠加页是从哪儿来的，返回时回到那一页（可能是另一个叠加页）。 */
    var parentRoute by rememberSaveable { mutableStateOf<String?>(null) }
    // 流水页的月份与日期筛选提到这里：从总览点柱状图进来时带一次参数，
    // 用户关掉之后就是关掉了，切 tab 回来不该再冒出来。
    var entriesMonth by rememberSaveable { mutableStateOf(Fmt.currentMonth()) }
    var entriesDate by rememberSaveable { mutableStateOf<String?>(null) }
    /** 资产页看资金还是看物品。切换胶囊在顶栏右上角和标题同一行，所以状态得在这儿 */
    var assetPane by rememberSaveable { mutableStateOf(PANE_FUNDS) }

    // 账户编辑的草稿：放在这里，去「选择类型」转一圈回来还能接着填
    var walletDraft by remember { mutableStateOf<Wallet?>(null) }
    var walletIsNew by remember { mutableStateOf(true) }
    // 每打开一次表单就换一个号。页面状态是按路由存的（SaveableStateProvider），
    // 同一个 "wallet-edit" 会把上一次的表单原样还回来——新账户 id 都是空串、
    // 键也一样，于是上一次输的账户名就跟着进了这一次的表单。
    // 号变了，存状态的桶也就换了，新开一张表一定是干净的。
    var walletDraftSeq by remember { mutableIntStateOf(0) }
    /** 账户流程是从哪一页打开的，存/删之后回到那儿 */
    var walletRoot by remember { mutableStateOf<String?>(null) }

    var editorOpen by remember { mutableStateOf(false) }
    var editorEntry by remember { mutableStateOf<Entry?>(null) }
    var editorDate by rememberSaveable { mutableStateOf(Fmt.today()) }
    // 从一条账目点进它关联的那条（退款 ⇄ 原消费），退回时按这个栈一层层回去
    var editorTrail by remember { mutableStateOf<List<Entry>>(emptyList()) }

    // 编辑页从哪儿长出来：行自己在布局时把位置登记进 rowAnchors，点开时按条目 id 取一次
    val rowAnchors = remember { RowAnchors() }
    var editorOrigin by remember { mutableStateOf<Rect?>(null) }
    // 「挑一笔」是整页，压在编辑页之上：从编辑页、退款页都能进，关掉回到来的地方。
    // 退出动画放完之前内容还得留着，所以额外记一份「最后打开过的那条」。
    var pickForId by rememberSaveable { mutableStateOf("") }
    var pickHold by remember { mutableStateOf<Entry?>(null) }

    /** 展开进度：0 = 还缩在那一行里，1 = 整页铺开。 */
    val editorProgress = remember { Animatable(0f) }
    /** 退出动画放完之前编辑页还得留着，所以「该不该显示」和「想不想显示」分开记。 */
    var editorShowing by remember { mutableStateOf(false) }
    // 弹层里显示的那条要跟着账本走：刚关联完 refundLinkId 就变了，
    // 还拿打开时的快照就会一直显示「未关联」。
    val liveEditorEntry = editorEntry?.let { current ->
        ledger.entries.firstOrNull { it.id == current.id } ?: current
    }

    // 删除的撤销用整份账本快照：删退款行会连带把原消费的已退金额改掉，
    // 只把那一行放回去账就歪了。
    var undoSnapshot by remember { mutableStateOf<Ledger?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    // AI 的历史对话抽屉：按钮在顶栏左上角，内容由 AiScreen 自己画
    var aiHistoryOpen by remember { mutableStateOf(false) }
    // AI 改完账的确认页：压在整页之上，连状态栏一起接管
    var aiReviewOpen by remember { mutableStateOf(false) }
    // 退场动画放完之前 aiReviewOpen 已经是 false，改动列表另留一份照着画
    var reviewHold by remember { mutableStateOf<List<AiEdit>>(emptyList()) }
    // AI 建议的二级页：整页盖住外壳，和「挑一笔」同一层
    var aiSuggestion by remember { mutableStateOf<AiSuggestion?>(null) }
    // 退出动画还在放的时候上面已经是 null 了，留一份最后打开的那条照着画
    var suggestionHold by remember { mutableStateOf<AiSuggestion?>(null) }
    SideEffect { if (aiSuggestion != null) suggestionHold = aiSuggestion }
    // 长按某一行流水之后等确认的那一条
    var pendingDelete by remember { mutableStateOf<Entry?>(null) }
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()

    val overlay = isOverlay(route)
    // 键盘在不在：底栏要不要退场就看它
    val keyboardOpen = with(LocalDensity.current) { WindowInsets.ime.getBottom(this) } > 0
    val activeTab = tabs.firstOrNull { it.id == route } ?: tabs.first { it.id == lastTab }
    val stockTotals = remember(ledger.stockAccounts, ledger.stocks, quotes, rates) {
        StockMath.totals(ledger.stockAccounts, ledger.stocks, quotes, rates)
    }
    // 首页那张股票卡要画最近一个月的市值曲线，日 K 拉一次缓存在 VM 里
    val stockTrend = remember(ledger.stockAccounts, ledger.stocks, candles, rates) {
        StockMath.trend(
            accounts = ledger.stockAccounts,
            stocks = ledger.stocks.associateBy { it.id },
            candles = candles,
            rates = rates,
            limit = 30,
        )
    }
    // 顶栏只讲当前这个 tab：进到叠加页时它一边收一边退场，
    // 叠加页自己的返回头上写着页面名，这里就不用再换一套字。
    val subtitle = activeTab.hint

    // 大标题的收起进度（0 = 大标题 + 副标题，1 = 只剩一行小标题），每个页面各记一份：
    // 从别的页面回来还能接着上次的位置，不会突然又撑开。
    val collapses = remember { mutableStateMapOf<String, Float>() }
    val routeNow by rememberUpdatedState(route)
    val collapsePx = with(LocalDensity.current) { HeaderCollapseDistance.toPx() }
    // 用「列表实际滚了多少」来推标题，而不是手指位移：
    // 往下滚就收，往上滚就放回来（两个方向都跟手），内容滚不动时也不会乱缩——
    // 之前只在"到顶后的剩余位移"里展开，可系统的高亮/拉伸效果先把那截吃掉了，
    // 结果收起之后再也长不回去。
    val headerScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y == 0f) return Offset.Zero
                // 只记 tab 页的进度。叠加页的顶栏反正已经藏起来了，
                // 记下来会在下次进来时被当成"当前状态"，又冒出一次先撑开再收。
                if (isOverlay(routeNow)) return Offset.Zero
                val key = routeNow
                val now = collapses[key] ?: 0f
                val next = (now - consumed.y / collapsePx).coerceIn(0f, 1f)
                if (next != now) collapses[key] = next
                return Offset.Zero
            }
        }
    }

    // 进到有股票的页面时顺手拉一次行情；失败就安静着，用最后的价格
    LaunchedEffect(ledger.stocks.size) {
        if (ledger.stocks.isNotEmpty()) vm.refreshQuotes(silent = true)
    }

    // 首页、股票相关的页面都需要日 K（画曲线、算走势），只拉一次，之后读缓存
    LaunchedEffect(route, ledger.stocks.size) {
        val stockRoute = route == "overview" || route == ROUTE_STOCKS ||
            route.startsWith(STOCK_ACC_PREFIX) || route.startsWith(STOCK_DETAIL_PREFIX)
        if (stockRoute && ledger.stocks.isNotEmpty()) vm.ensureDaily(ledger.stocks)
    }

    LaunchedEffect(undoSnapshot) {
        if (undoSnapshot != null) {
            delay(3_600)
            undoSnapshot = null
        }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2_200)
            toast = null
        }
    }

    // 开 / 关编辑页。开的时候用弹簧收尾干净（不该有回弹，整页弹出去会露边），
    // 关的时候用短一点的 tween：iOS 里也是收得比开得利落。
    LaunchedEffect(editorOpen) {
        if (editorOpen) {
            editorShowing = true
            // 420 太硬：两百毫秒就走完九成五，最后那点再慢慢蹭，
            // 观感是「先弹满、再磨蹭」。降到 320，整段摊开看得见。
            editorProgress.animateTo(1f, spring(dampingRatio = 1f, stiffness = 320f))
        } else if (editorShowing) {
            editorProgress.animateTo(0f, tween(260, easing = FastOutLinearInEasing))
            editorShowing = false
            // 等动画落定再清：清早了，退出途中这一页会跳成「记一笔」
            editorEntry = null
            editorTrail = emptyList()
        }
    }
    LaunchedEffect(incomingFile) {
        if (incomingFile != null && !route.startsWith(ROUTE_IMPORT)) {
            parentRoute = route
            route = ROUTE_IMPORT
        }
    }

    fun openOverlay(target: String) {
        parentRoute = route
        route = target
    }

    fun popOverlay() {
        route = parentRoute ?: lastTab
        parentRoute = null
    }

    fun openProject(id: String) = openOverlay(PROJECT_PREFIX + id)

    /** 传 null 是新增账户（先挑类型），传账户是编辑。 */
    fun openWallet(wallet: Wallet?) {
        walletIsNew = wallet == null
        walletDraftSeq++
        // 记住是从哪一页进来的：新增要走「选类型 → 填表」两层，
        // 存完该回到资产页，而不是退回那张选择类型的列表上。
        walletRoot = route
        if (wallet == null) {
            walletDraft = Wallet(id = "", name = "", kind = "debit")
            openOverlay(ROUTE_WALLET_KIND)
        } else {
            walletDraft = wallet
            openOverlay(ROUTE_WALLET_EDIT)
        }
    }

    /** 账户流程收尾：不管中间走了几层（选类型 / 改类型），都回到进来时那一页。 */
    fun closeWalletFlow() {
        val root = walletRoot
        if (root != null) {
            route = root
            parentRoute = null
        } else {
            popOverlay()
        }
        walletRoot = null
    }

    val trail = remember(tabTrail) { decodeTrail(tabTrail) }

    // 叠加页之间也有层级：项目详情返回项目列表，项目列表返回原 tab；
    // 退回 tab 之后继续按返回，就按访问轨迹一层层往回走。
    BackHandler(enabled = aiSuggestion != null || aiReviewOpen || aiHistoryOpen || overlay || trail.size > 1) {
        if (aiSuggestion != null) {
            aiSuggestion = null
        } else if (aiReviewOpen) {
            aiReviewOpen = false
        } else if (aiHistoryOpen) {
            aiHistoryOpen = false
        } else if (overlay) {
            popOverlay()
        } else {
            val next = trail.dropLast(1)
            val target = next.last()
            tabTrail = encodeTrail(next)
            lastTab = target
            route = target
        }
    }

    // 「记一笔」是从胶囊上的加号进来的，没有那一行可落，就从加号那颗圆长出来
    val screen = LocalConfiguration.current
    val rootDensity = LocalDensity.current
    fun addOrigin(): Rect {
        rowAnchors.rectOf(ADD_ANCHOR)?.let { return it }
        // 底栏这会儿不在（比如叠加页里）：退回屏幕右下角那一带，至少方向是对的
        val widthPx = with(rootDensity) { screen.screenWidthDp.dp.toPx() }
        val heightPx = with(rootDensity) { screen.screenHeightDp.dp.toPx() }
        val half = with(rootDensity) { 34.dp.toPx() }
        return Rect(widthPx / 2f - half, heightPx - half * 3f, widthPx / 2f + half, heightPx - half)
    }

    fun openEditor(entry: Entry?, date: String) {
        editorEntry = entry
        editorDate = date
        editorTrail = emptyList()
        // 行还没布局过（理论上不会）就退回加号那一带，总比从屏幕正中间凭空长出来好
        editorOrigin = entry?.let { rowAnchors.rectOf(it.id) } ?: addOrigin()
        editorOpen = true
    }

    /** 打开「挑一笔」整页：挑的是 [entry] 的对面。 */
    fun openRefundPick(entry: Entry) {
        pickForId = entry.id
    }

    /** 跳到对面那条，当前这条压进栈，返回箭头能原路退回来。 */
    fun openLinkedEntry(target: Entry) {
        val current = liveEditorEntry
        if (current != null && current.id != target.id) editorTrail = editorTrail + current
        editorEntry = target
        editorDate = target.date
        editorOpen = true
    }

    fun popLinkedEntry() {
        val previous = editorTrail.lastOrNull() ?: return
        editorTrail = editorTrail.dropLast(1)
        editorEntry = previous
        editorDate = previous.date
    }

    fun selectTab(id: String) {
        // 底部每个 tab 的点击都记，包括原地又点一次（很多界面会顺手滚回顶部）
        val visibleTab = if (overlay) lastTab else route
        Telemetry.tabClick(id, from = visibleTab, same = visibleTab == id)
        if (route == id) return
        parentRoute = null
        lastTab = id
        route = id
        // 回到轨迹里已经出现过的 tab，就把它后面的记录丢掉，跟浏览器的后退一致
        val current = decodeTrail(tabTrail)
        val existing = current.indexOf(id)
        tabTrail = encodeTrail(if (existing >= 0) current.take(existing + 1) else current + id)
    }

    // 长按图标点进来的：记一笔直接开编辑页，其余落到对应那一页。
    // 带 id 的 key 是为了「同一个快捷方式连点两次」也能再执行一遍。
    LaunchedEffect(launchAction) {
        val request = launchAction ?: return@LaunchedEffect
        when (request.name) {
            AppShortcuts.NEW_ENTRY -> openEditor(null, Fmt.today())
            AppShortcuts.ENTRIES -> selectTab("entries")
            AppShortcuts.REFUNDS -> {
                selectTab("settings")
                openOverlay(ROUTE_REFUNDS)
            }
            AppShortcuts.IMPORT -> {
                selectTab("settings")
                openOverlay(ROUTE_IMPORT)
            }
        }
        onLaunchConsumed()
    }

    // 在设置里把 AI 关了，而人正好站在 AI 那一页：底栏上已经没有它的格了，
    // 留在原地等于走进一间推不开门的房间。送回总览。
    LaunchedEffect(aiPrefs.showTab) {
        if (!aiPrefs.showTab && route == TAB_AI) selectTab("overview")
    }

    // 离开 AI 页就把抽屉收掉，免得下次点回来它自己还开着
    LaunchedEffect(route) {
        if (route != TAB_AI) aiHistoryOpen = false
    }

    // 埋点：当前 tab 上下文跟着底栏走（叠加页里沿用 lastTab）
    LaunchedEffect(lastTab) { Telemetry.setTab(lastTab) }

    // 埋点：退后台结掉当前页停留并催一次上报，回前台接着计时。
    // 回调里只在内存里改状态、往后台单线程队列丢一条，不碰磁盘和网络。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> Telemetry.resumePage()
                Lifecycle.Event.ON_STOP -> Telemetry.pausePage("background")
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val stateHolder = rememberSaveableStateHolder()

    // AI 建议页推上来时，下面那页往左让一格：有了这点位移，过场读起来才是「推进去」，
    // 而不是一块不透明的页面直接压上来
    val suggestionPush by animateFloatAsState(
        targetValue = if (aiSuggestion != null) 1f else 0f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "suggestionPush",
    )

    // 编辑页展开时后面这一页要缩一点：跟 iOS 推一张卡片上来时后面的页面后退一格是同一个意思，
    // 有这一下，前后两个场景才有层次，而不是两张全屏图硬叠在一起。圆角跟着一起收。
    val backCornerPx = with(LocalDensity.current) { 30.dp.toPx() }

    // 不用 Scaffold：顶栏高度会跟着滚动一小段一小段地变，Scaffold 的 innerPadding 一变
    // 就会把整页重新组合一遍；换成 Column 之后只有布局重排，滚动不会掉帧。
    // 分类路径 → 图标：列表行（CategoryAvatar）拿不到账本，从这里查
    val categoryIcons = remember(ledger.categories) {
        ledger.categories.associate { it.path to it.effectiveIcon() }
    }
    CompositionLocalProvider(
        LocalRowAnchors provides rowAnchors,
        LocalCategoryIcons provides categoryIcons,
    ) {
        Box(Modifier.fillMaxSize().background(colors.canvas)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = editorProgress.value
                        if (t > 0f) {
                            val shrink = 1f - 0.06f * t
                            scaleX = shrink
                            scaleY = shrink
                            clip = true
                            shape = RoundedCornerShape(CornerSize(backCornerPx * t))
                        }
                        translationX = -suggestionPush * 18.dp.toPx()
                    },
            ) {
                Column(Modifier.fillMaxSize()) {
                    PotHeader(
                        title = activeTab.label,
                        subtitle = subtitle,
                        // 顶栏用未选中的线条版：旁边就是 24sp 的半粗标题，图标得轻一点才不抢字
                        icon = activeTab.icon,
                        // 进度用 lambda 交进去，只让顶栏自己重组合，不牵动整页。
                        // 叠加页自己没有收起进度，要沿用进去之前那个 tab 的——
                        // 否则从已经滚上去的资产页点进股票时，顶栏会先"弹开"到展开态再收，那一下最扎眼。
                        collapse = { collapses[routeNow] ?: collapses[lastTab] ?: 0f },
                        hidden = overlay,
                        // 只有站在 AI 这一页才给历史入口：别的页面没有「之前聊了什么」。
                        // 放右上角：左手拿手机时拇指正好够得着，也和「回上一页」的左上角分开
                        trailingAction = when {
                            overlay -> null
                            route == TAB_AI -> {
                                { HeaderAction(Icons.Outlined.History, "对话记录") { aiHistoryOpen = true } }
                            }
                            // 资产页的「资金 / 物品」：放在标题同一行的右上角，
                            // 和左边 24sp 的标题齐平，不再单独占一行把内容往下压
                            route == "assets" -> {
                                { PaneSwitch(pane = assetPane, onSelect = { assetPane = it }) }
                            }
                            else -> null
                        },
                    )
                    // 底栏不占布局，浮在内容上面：列表可以滚到胶囊背后，
                    // 左右两侧露出页面内容（BiliPai 那种悬浮效果），而不是一条实心横栏把内容切掉。
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .nestedScroll(headerScroll),
                    ) {
                        AnimatedContent(
                            targetState = route,
                            modifier = Modifier.fillMaxSize(),
                            transitionSpec = {
                                val forward = routeOrder(targetState) >= routeOrder(initialState)
                                val enter = slideInHorizontally(
                                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                                ) { width -> if (forward) width / 8 else -width / 8 } + fadeIn(tween(240))
                                val exit = slideOutHorizontally(
                                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                                ) { width -> if (forward) -width / 10 else width / 10 } + fadeOut(tween(200))
                                enter togetherWith exit
                            },
                            label = "tab",
                        ) { current ->
                            // 首帧计时从内容开始组合算起：组合 + 布局 + 绘制都算这一页的渲染耗时
                            val page = pageOfRoute(current)
                            val enterAt = remember(current) { android.os.SystemClock.uptimeMillis() }
                            val drawProbe = remember(current) { BooleanArray(1) }
                            // 页面切换记一笔：闪退后能看出是从哪一页崩的；顺便结掉上一页停留、记新页浏览
                            LaunchedEffect(current) {
                                Diag.step("route", current)
                                Telemetry.enterPage(page, enterAt)
                            }
                            // 账户表单每次打开都用自己的桶，见 walletDraftSeq 的说明
                            val stateKey = if (current == ROUTE_WALLET_EDIT) {
                                "$current#${walletDraftSeq}"
                            } else {
                                current
                            }
                            stateHolder.SaveableStateProvider(stateKey) {
                                // 叠加页自己带返回头（EditorBar 那种），顶栏让位。
                                // 但顶栏只塌到状态栏那一条线为止，正好替叠加页占住状态栏的高度，
                                // 所以这里不用再补 statusBarsPadding——转场里内容也就不会先窜上去再落回来。
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            // 只报这一页的第一次绘制：动画里每帧重画不再重复计
                                            if (!drawProbe[0]) {
                                                drawProbe[0] = true
                                                // 令牌用这一页开始组合的时刻，和 enterPage 的 startedAt 是同一个值
                                                Telemetry.pageDrawn(enterAt)
                                            }
                                        },
                                ) {
                                    when {
                                    current == "overview" -> OverviewScreen(
                                        ledger = ledger,
                                        phase = phase,
                                        onOpenEntry = { openEditor(it, it.date) },
                                        onLongPressEntry = { pendingDelete = it },
                                        onOpenDay = { date ->
                                            entriesDate = date
                                            entriesMonth = Fmt.monthOf(date)
                                            selectTab("entries")
                                        },
                                        onOpenMonth = { month ->
                                            entriesDate = null
                                            entriesMonth = month
                                            selectTab("entries")
                                        },
                                        onOpenImport = { openOverlay(ROUTE_IMPORT) },
                                        onOpenProjects = { openOverlay(ROUTE_PROJECTS) },
                                        onOpenProject = { openProject(it) },
                                        onAddEntry = { openEditor(null, Fmt.today()) },
                                        onLoadDemo = {
                                            vm.loadDemo()
                                            toast = "示例账本已载入"
                                        },
                                        refreshing = refreshing,
                                        onRefresh = { vm.pullRefresh { toast = it } },
                                        stockValue = stockTotals.total,
                                        stockPnl = stockTotals.pnl,
                                        stockDayPnl = stockTotals.dayPnl,
                                        stockAccountCount = ledger.stockAccounts.size,
                                        stockTrend = stockTrend.map { it.value },
                                        onOpenStocks = { openOverlay(ROUTE_STOCKS) },
                                    )

                                    current == "entries" -> EntriesScreen(
                                        ledger = ledger,
                                        phase = phase,
                                        month = entriesMonth,
                                        dayFilter = entriesDate,
                                        onMonth = { entriesMonth = it },
                                        onDayFilter = { entriesDate = it },
                                        onOpenEntry = { openEditor(it, it.date) },
                                        onLongPressEntry = { pendingDelete = it },
                                        onOpenImport = { openOverlay(ROUTE_IMPORT) },
                                        refreshing = refreshing,
                                        onRefresh = { vm.pullRefresh { toast = it } },
                                    )

                                    current == "assets" -> AssetsScreen(
                                        vm = vm,
                                        ledger = ledger,
                                        phase = phase,
                                        stockValue = stockTotals.total,
                                        stockPnl = stockTotals.pnl,
                                        stockAccountCount = ledger.stockAccounts.size,
                                        itemValue = if (prefs.itemCountInAssets) {
                                            cn.neeto.stockpot.core.item.ItemMath.totalValue(ledger.items)
                                        } else {
                                            0L
                                        },
                                        itemCostMode = prefs.itemCostMode,
                                        pane = assetPane,
                                        onOpenStocks = { openOverlay(ROUTE_STOCKS) },
                                        onAdd = { openWallet(null) },
                                        onOpenWallet = { openWallet(it) },
                                        onOpenItemSettings = { openOverlay(ROUTE_ITEM_SETTINGS) },
                                    )

                                    current == "ai" -> AiScreen(
                                        vm = vm,
                                        onToast = { toast = it },
                                        onOpenReview = { aiReviewOpen = true },
                                        onOpenSuggestion = { aiSuggestion = it },
                                    )

                                    current == ROUTE_AI_SETTINGS -> AiSettingsScreen(
                                        vm = vm,
                                        onBack = { popOverlay() },
                                        onToast = { toast = it },
                                    )

                                    current == "settings" -> SettingsScreen(
                                        vm = vm,
                                        onToast = { toast = it },
                                        onOpenTitleSwap = { openOverlay(ROUTE_TITLE_SWAP) },
                                        onOpenAccount = { openOverlay(ROUTE_ACCOUNT) },
                                        onOpenCategories = { openOverlay(ROUTE_CATEGORIES) },
                                        onOpenRules = { openOverlay(ROUTE_RULES) },
                                        onOpenRefunds = { openOverlay(ROUTE_REFUNDS) },
                                        onOpenData = { openOverlay(ROUTE_DATA) },
                                        onOpenTheme = { openOverlay(ROUTE_THEME) },
                                        onOpenAi = { openOverlay(ROUTE_AI_SETTINGS) },
                                        onOpenItems = { openOverlay(ROUTE_ITEM_SETTINGS) },
                                    )

                                    current == ROUTE_ITEM_SETTINGS -> ItemSettingsScreen(
                                        vm = vm,
                                        onBack = { popOverlay() },
                                    )

                                    current == ROUTE_THEME -> ThemeScreen(
                                        vm = vm,
                                        onBack = { popOverlay() },
                                    )

                                    current == ROUTE_DATA -> DataScreen(
                                        vm = vm,
                                        onBack = { popOverlay() },
                                        onOpenImport = { openOverlay(ROUTE_IMPORT) },
                                        onToast = { toast = it },
                                    )

                                    current == ROUTE_REFUNDS -> RefundScreen(
                                        ledger = ledger,
                                        onBack = { popOverlay() },
                                        onOpenEntry = { openEditor(it, it.date) },
                                        onUnlink = { vm.unlinkRefund(it) },
                                        onClear = { vm.clearRefund(it) },
                                        onAutoPair = { vm.autoPairRefunds() },
                                        onPickFor = { openRefundPick(it) },
                                        onToast = { toast = it },
                                    )

                                    current == ROUTE_CATEGORIES -> CategoriesScreen(
                                        ledger = ledger,
                                        onBack = { popOverlay() },
                                        onAdd = { name, parent, kind, icon ->
                                            vm.addCategory(name, parent, kind, icon)
                                        },
                                        onUpdate = { def, name, parent, kind, icon ->
                                            vm.updateCategory(def, name, parent, kind, icon)
                                            toast = "分类已更新"
                                        },
                                        onDelete = { def -> vm.deleteCategory(def) },
                                    )

                                    current == ROUTE_RULES -> RulesScreen(
                                        ledger = ledger,
                                        onBack = { popOverlay() },
                                        onAdd = { pattern, category ->
                                            vm.addRule(pattern, category)
                                            toast = "规则已添加"
                                        },
                                        onUpdate = { rule ->
                                            vm.updateRule(rule)
                                            toast = "规则已更新"
                                        },
                                        onDelete = { id -> vm.deleteRule(id) },
                                    )

                                    current == ROUTE_ACCOUNT -> AccountScreen(
                                        vm = vm,
                                        onBack = { popOverlay() },
                                        onToast = { toast = it },
                                    )

                                    current == ROUTE_PROJECTS -> ProjectsScreen(
                                        ledger = ledger,
                                        onBack = { popOverlay() },
                                        onOpenProject = { openProject(it) },
                                        onCreate = { name, note, start, end, icon ->
                                            vm.createProject(name, note, start, end, icon)
                                            toast = "项目已创建"
                                        },
                                    )

                                    current == ROUTE_TITLE_SWAP -> TitleSwapScreen(
                                        ledger = ledger,
                                        words = prefs.swapWords,
                                        // 规则开关、加词、删词都走同一个口子，页面自己算好新集合
                                        onSetWords = vm::setSwapWords,
                                        onBack = { popOverlay() },
                                        onSwap = { ids ->
                                            vm.swapTitles(ids)
                                            toast = "已交换 ${ids.size} 条"
                                        },
                                    )

                                    current == ROUTE_IMPORT -> ImportScreen(
                                        vm = vm,
                                        incoming = incomingFile,
                                        onIncomingConsumed = onIncomingConsumed,
                                        onBack = { popOverlay() },
                                    )

                                    current == ROUTE_WALLET_KIND -> WalletKindScreen(
                                        ledger = ledger,
                                        selected = walletDraft?.kind ?: "debit",
                                        onPick = { kind, presetName ->
                                            val draft = walletDraft
                                            if (draft != null) {
                                                walletDraft = draft.copy(
                                                    kind = kind,
                                                    name = if (draft.name.isBlank() && presetName.isNotEmpty()) presetName else draft.name,
                                                )
                                            }
                                            if (parentRoute == ROUTE_WALLET_EDIT) {
                                                // 编辑途中回来改类型，退回原来那张表
                                                popOverlay()
                                            } else {
                                                // 新增的第一步：进表单，返回时还会先回到这一页
                                                openOverlay(ROUTE_WALLET_EDIT)
                                            }
                                        },
                                        onBack = { popOverlay() },
                                    )

                                    current == ROUTE_WALLET_EDIT -> WalletEditorScreen(
                                        wallet = walletDraft ?: Wallet(id = "", name = "", kind = "debit"),
                                        isNew = walletIsNew,
                                        onBack = { popOverlay() },
                                        onPickKind = { openOverlay(ROUTE_WALLET_KIND) },
                                        onSave = { updated ->
                                            if (walletIsNew) vm.addWallet(updated) else vm.updateWallet(updated)
                                            toast = if (walletIsNew) "账户已添加" else "账户已更新"
                                            closeWalletFlow()
                                        },
                                        onDelete = { wallet ->
                                            vm.deleteWallet(wallet.id)
                                            toast = "账户已删除"
                                            closeWalletFlow()
                                        },
                                    )

                                    current == ROUTE_STOCKS -> StocksScreen(
                                        ledger = ledger,
                                        quotes = quotes,
                                        rates = rates,
                                        candles = candles,
                                        busy = quoteBusy,
                                        note = quoteNote,
                                        onBack = { popOverlay() },
                                        onRefresh = {
                                            vm.refreshQuotes()
                                            vm.ensureDaily(ledger.stocks, force = true)
                                        },
                                        onOpenAccount = { openOverlay(STOCK_ACC_PREFIX + it) },
                                        onAddAccount = vm::addStockAccount,
                                    )

                                    current.startsWith(STOCK_ACC_PREFIX) -> StockAccountScreen(
                                        ledger = ledger,
                                        accountId = current.removePrefix(STOCK_ACC_PREFIX),
                                        quotes = quotes,
                                        rates = rates,
                                        candles = candles,
                                        busy = quoteBusy,
                                        onBack = { popOverlay() },
                                        onRefresh = {
                                            vm.refreshQuotes()
                                            vm.ensureDaily(ledger.stocks, force = true)
                                        },
                                        onOpenHolding = { stockId ->
                                            val accountId = current.removePrefix(STOCK_ACC_PREFIX)
                                            openOverlay(
                                                STOCK_HOLDING_PREFIX + accountId +
                                                    if (stockId == null) "" else "/$stockId",
                                            )
                                        },
                                        onRename = { name ->
                                            val target = ledger.stockAccounts.firstOrNull {
                                                it.id == current.removePrefix(STOCK_ACC_PREFIX)
                                            }
                                            if (target != null) vm.renameStockAccount(target.copy(name = name))
                                        },
                                        onSetCash = {
                                            vm.setAccountCash(current.removePrefix(STOCK_ACC_PREFIX), it)
                                        },
                                        onDelete = {
                                            vm.deleteStockAccount(current.removePrefix(STOCK_ACC_PREFIX))
                                            toast = "股票账户已删除"
                                            popOverlay()
                                        },
                                        onOpenStock = { stockId ->
                                            openOverlay(
                                                STOCK_DETAIL_PREFIX + current.removePrefix(STOCK_ACC_PREFIX) + "/" + stockId,
                                            )
                                        },
                                        onLoadDaily = {
                                            val account = ledger.stockAccounts.firstOrNull {
                                                it.id == current.removePrefix(STOCK_ACC_PREFIX)
                                            }
                                            val ids = account?.entries?.keys.orEmpty()
                                            vm.ensureDaily(ledger.stocks.filter { it.id in ids })
                                        },
                                    )

                                    current.startsWith(STOCK_DETAIL_PREFIX) -> {
                                        val parts = current.removePrefix(STOCK_DETAIL_PREFIX).split("/")
                                        val accountId = parts.firstOrNull().orEmpty()
                                        val stockId = parts.getOrNull(1).orEmpty()
                                        StockDetailScreen(
                                            ledger = ledger,
                                            accountId = accountId,
                                            stockId = stockId,
                                            quotes = quotes,
                                            rates = rates,
                                            candles = candles,
                                            minutes = minutes,
                                            busy = quoteBusy,
                                            onBack = { popOverlay() },
                                            onRefresh = {
                                                vm.refreshQuotes()
                                                vm.ensureDaily(ledger.stocks, force = true)
                                                ledger.stocks.firstOrNull { it.id == stockId }?.let {
                                                    vm.ensureMinute(it, force = true)
                                                }
                                            },
                                            onLoadMinute = {
                                                ledger.stocks.firstOrNull { it.id == stockId }?.let { vm.ensureMinute(it) }
                                            },
                                            onEditHolding = {
                                                openOverlay("$STOCK_HOLDING_PREFIX$accountId/$stockId")
                                            },
                                            onRemoveHolding = { id -> vm.removeHolding(accountId, id) },
                                        )
                                    }

                                    current.startsWith(STOCK_HOLDING_PREFIX) -> {
                                        val parts = current.removePrefix(STOCK_HOLDING_PREFIX).split("/")
                                        val accountId = parts.firstOrNull().orEmpty()
                                        val stockId = parts.getOrNull(1).orEmpty()
                                        val account = ledger.stockAccounts.firstOrNull { it.id == accountId }
                                        val stock = ledger.stocks.firstOrNull { it.id == stockId }
                                        val holding = account?.entries?.get(stockId)
                                        HoldingEditorScreen(
                                            accountName = account?.name.orEmpty(),
                                            existing = if (stock != null && holding != null) stock to holding else null,
                                            quotes = quotes,
                                            onBack = { popOverlay() },
                                            onSave = { saved, costE4, shares ->
                                                vm.saveHolding(accountId, saved, costE4, shares)
                                                vm.refreshQuotes(silent = true)
                                                // 新加的票还没有日 K，补一下才能画走势
                                                vm.ensureDaily(listOf(saved), force = true)
                                                toast = if (stock == null) "已加入持仓" else "持仓已更新"
                                                popOverlay()
                                            },
                                            onDelete = { id ->
                                                vm.removeHolding(accountId, id)
                                                vm.refreshQuotes(silent = true)
                                            },
                                        )
                                    }

                                    current.startsWith(PROJECT_PREFIX) -> ProjectDetailScreen(
                                        ledger = ledger,
                                        projectId = current.removePrefix(PROJECT_PREFIX),
                                        onBack = { popOverlay() },
                                        onOpenEntry = { openEditor(it, it.date) },
                                        onUpdate = vm::updateProject,
                                        onDelete = vm::deleteProject,
                                        onAttach = vm::attach,
                                        onDetach = vm::detach,
                                    )
                                    }
                                }
                            }
                        }

                    }
                }

                // 撤销条与轻提示都浮在底部胶囊上方，不挤占列表。
                // 进到二级页面时胶囊滑走，它们也跟着落下去，免得悬在半空。
                // AI 页的输入框常驻在底栏上方，提示条还得再让开它一格，
                // 否则「已应用 N 处」会正好压在输入框上，只看得见半行
                val onAiPage = (if (overlay) lastTab else route) == TAB_AI
                val noticeLift by animateDpAsState(
                    targetValue = when {
                        overlay -> 0.dp
                        onAiPage -> PotBarHeight + 76.dp
                        else -> PotBarHeight + 20.dp
                    },
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    label = "noticeLift",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .padding(bottom = noticeLift),
                ) {
                    val pending = undoSnapshot
                    AnimatedVisibility(
                        visible = pending != null,
                        enter = slideInVertically(tween(180)) { it } + fadeIn(tween(120)),
                        exit = slideOutVertically(tween(140)) { it } + fadeOut(tween(100)),
                    ) {
                        Surface(
                            color = colors.ink,
                            contentColor = colors.panel,
                            shape = RoundedCornerShape(50),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("账目已删除", fontSize = 14.sp, color = colors.onBrand)
                                Spacer(Modifier.width(8.dp))
                                PotPillButton(
                                    text = "撤销",
                                    icon = Icons.Outlined.Undo,
                                    tone = cn.neeto.stockpot.ui.components.PillTone.Ghost,
                                    onClick = {
                                        val snapshot = undoSnapshot
                                        if (snapshot != null) vm.restoreLedger(snapshot)
                                        undoSnapshot = null
                                    },
                                )
                            }
                        }
                    }

                    val notice = toast
                    AnimatedVisibility(
                        visible = notice != null && pending == null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150)),
                    ) {
                        Surface(
                            color = colors.ink,
                            contentColor = colors.onBrand,
                            shape = RoundedCornerShape(50),
                            onClick = { toast = null },
                        ) {
                            Text(
                                text = notice.orEmpty(),
                                fontSize = 14.sp,
                                color = colors.onBrand,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                            )
                        }
                    }
                }

                // tab 胶囊只在四个主页面出现：进到二级页面它整条滑下去，
                // 免得一页「账号 / 项目详情」底下还压着导航，看着像还没进去。
                // 选中态沿用 lastTab，退场那 200ms 里高亮不会先跳一下。
                AnimatedVisibility(
                    // 键盘弹起时不退场：它本来就被键盘盖住了，退场只会在键盘落下那一刻
                    // 先空一拍再滑回来——那半拍就是看着"卡"的来源。让它待着，
                    // 键盘一走就是自然露出来，输入框同时落回它上面
                    visible = !overlay,
                    enter = slideInVertically(
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                    ) { height -> height } + fadeIn(tween(150)),
                    exit = slideOutVertically(
                        animationSpec = tween(180, easing = FastOutSlowInEasing),
                    ) { height -> height } + fadeOut(tween(110)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                    label = "bottomBar",
                ) {
                    PotBottomBar(
                        items = shownTabs(aiPrefs.showTab),
                        selected = if (overlay) lastTab else route,
                        onSelect = ::selectTab,
                        // 设置页没有「加一笔」这回事；AI 页也不给——它整页都是对话，
                        // 右下角杵一颗加号既挡字又跟记账没关系。这两种情况下胶囊顺势撑满整行
                        showAdd = (if (overlay) lastTab else route) !in setOf("settings", TAB_AI),
                        addHint = if (route == "assets") "添加账户" else "记一笔",
                        onAdd = {
                            // 资产页的加号是建账户，账目页的加号是记一笔
                            if (route == "assets") openWallet(null) else openEditor(null, Fmt.today())
                        },
                    )
                }
            }

            // 压暗后面那一页。只读进度、只画一层，进度变化不会引起重组。
            // 深色主题下 ink 是浅色的，压暗得用黑，否则会越压越亮。
            val dim = if (colors.canvas.luminance() > 0.5f) colors.ink else Color.Black
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val t = editorProgress.value
                        if (t > 0f) drawRect(dim, alpha = 0.34f * t)
                    },
            )

            // 编辑页本身：从点中的那一行摊开 / 放大 / 推进来 / 从底下推上来，退出时原样收回去。
            // 四种过场在设置里选，默认是折叠。
            // 内容在退出动画放完之前一直留着，所以拿 editorShowing 判断而不是 editorOpen。
            if (editorShowing) {
                EditorReveal(
                    anim = EditorAnim.of(prefs.editorAnim),
                    progress = { editorProgress.value },
                    origin = editorOrigin,
                ) {
                    EntryEditorScreen(
                        ledger = ledger,
                        existing = liveEditorEntry,
                        initialDate = editorDate,
                        onDismiss = { editorOpen = false },
                        onSave = {
                            vm.addEntry(it)
                            toast = "已记下"
                        },
                        onUpdate = {
                            vm.saveEntry(it)
                            toast = "已更新"
                        },
                        onDelete = { entry ->
                            undoSnapshot = ledger
                            vm.deleteEntry(entry.id)
                        },
                        onAddCategory = { name -> vm.addCategory(name, "", "") },
                        onOpenEntry = { openLinkedEntry(it) },
                        onLinkRefund = { expenseId, refundId -> vm.linkRefund(expenseId, refundId) },
                        onUnlinkRefund = { vm.unlinkRefund(it) },
                        onClearRefund = { vm.clearRefund(it) },
                        onPickRefund = { openRefundPick(it) },
                        onBack = if (editorTrail.isEmpty()) null else ({ popLinkedEntry() }),
                    )
                }
            }

            // 「挑一笔」压在编辑页之上：两边都能进来，关掉就回到来的那一层。
            // 用一张整页而不是弹层——候选几十条、还要搜索和看细节，半屏根本不够用。
            val pickTarget = pickForId.let { id -> ledger.entries.firstOrNull { it.id == id } }
            SideEffect { if (pickTarget != null) pickHold = pickTarget }
            val picking = pickTarget ?: pickHold
            AnimatedVisibility(
                visible = pickTarget != null,
                enter = slideInHorizontally(
                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                ) { width -> width } + fadeIn(tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                ) { width -> width } + fadeOut(tween(160)),
            ) {
                if (picking != null) {
                    RefundPickScreen(
                        ledger = ledger,
                        entry = picking,
                        onBack = { pickForId = "" },
                        onPick = { other ->
                            val expenseId = if (picking.kind == Kind.EXPENSE) picking.id else other.id
                            val refundId = if (picking.kind == Kind.EXPENSE) other.id else picking.id
                            // 先当场问清楚能不能配：以前配不上也会显示"已关联"，
                            // 金额却在后台被截了一刀，越看越不对劲
                            val block = vm.refundLinkBlock(expenseId, refundId)
                            if (block != null) {
                                toast = block
                            } else {
                                vm.linkRefund(expenseId, refundId)
                                pickForId = ""
                                toast = "已关联 · 这笔账里退的钱只算一次"
                            }
                        },
                    )
                }
            }

            // AI 的建议二级页：和「挑一笔」同一层——整页从右边推进来，顶栏和 tab 一起盖住。
            // 之前放在 AI 页内容区里叠一块，顶栏还露着，看着像弹层而不是「进去了」
            val suggesting = aiSuggestion ?: suggestionHold
            AnimatedVisibility(
                visible = aiSuggestion != null,
                enter = slideInHorizontally(
                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                ) { width -> width } + fadeIn(tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                ) { width -> width } + fadeOut(tween(150)),
            ) {
                if (suggesting != null) {
                    AiSuggestionPage(
                        item = suggesting,
                        onBack = { aiSuggestion = null },
                        onStart = {
                            // 先关页再发：不然输入框会在退场动画底下闪一下
                            aiSuggestion = null
                            vm.ai.send(suggesting.prompt)
                        },
                    )
                }
            }

            // 对话记录侧边栏：压在整页之上（连顶栏一起盖），从左边推出来。
            // 只在 AI 页会被打开，但仍然放在根布局这一层——放在页面里的话，
            // 它只能盖到内容区，顶栏和底栏会露在外面，看着像个半成品
            val conversations by vm.ai.conversations.collectAsStateWithLifecycle()
            val aiLedger by vm.ledger.collectAsStateWithLifecycle()
            val aiPending = vm.ai.state.collectAsStateWithLifecycle().value.pending
            SideEffect { if (aiReviewOpen) reviewHold = aiPending }
            // 从底下拉上来：这一页是「把改动摆出来给你过目」的任务页，
            // 之前它是硬切换，点「查看」的那一下整屏就换了，看不出从哪儿来的
            AnimatedVisibility(
                visible = aiReviewOpen,
                enter = slideInVertically(
                    animationSpec = tween(320, easing = FastOutSlowInEasing),
                ) { height -> height } + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                ) { height -> height } + fadeOut(tween(150)),
            ) {
                AiReviewOverlay(
                    ledger = aiLedger,
                    edits = if (aiReviewOpen) aiPending else reviewHold,
                    onUpdate = { vm.ai.updatePending(it) },
                    onRemove = { vm.ai.removePending(it) },
                    onApply = {
                        val count = vm.ai.applyPending()
                        aiReviewOpen = false
                        toast = "已应用 $count 处改动"
                    },
                    onReject = {
                        vm.ai.rejectPending()
                        aiReviewOpen = false
                        toast = "已放弃，账本没动"
                    },
                    onDismiss = { aiReviewOpen = false },
                    // 确认页里新建分类，走的还是账本那条写入口
                    onAddCategory = { name -> vm.addCategory(name, "", "") },
                )
            }

            AiHistoryDrawer(
                open = aiHistoryOpen,
                conversations = conversations,
                currentId = vm.ai.state.collectAsStateWithLifecycle().value.currentId,
                onDismiss = { aiHistoryOpen = false },
                onOpen = { id ->
                    vm.ai.openConversation(id)
                    aiHistoryOpen = false
                },
                onDelete = { vm.ai.deleteConversation(it) },
                onNew = {
                    vm.ai.newChat()
                    aiHistoryOpen = false
                },
            )
        }
    }

    // 长按流水行：先问一句再删。确认那一刻存一份账本快照，底部那条「撤销」照旧能用
    val doomed = pendingDelete
    if (doomed != null) {
        PotConfirmSheet(
            title = "删除这笔？",
            body = deletePrompt(doomed),
            confirmText = "删除",
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                undoSnapshot = ledger
                vm.deleteEntry(doomed.id)
            },
        )
    }
}

/** 删除确认里那句话：标题 + 钱，别让人对着「确定删除吗」猜是哪一笔。 */
private fun deletePrompt(entry: Entry): String {
    val title = entry.counterparty.ifEmpty {
        entry.note.ifEmpty { entry.category.ifEmpty { "这笔账" } }
    }
    val amount = if (entry.effectiveAmount < 0) -entry.effectiveAmount else entry.effectiveAmount
    return "「$title」${Fmt.yuan(amount)} 会被删掉，本机账本和云端都会跟着少这一笔。" +
        "删错了底部还有一次撤销。"
}

/* ------------------------------ 顶栏：会缩的页面标题 ------------------------------ */

/** 大标题状态：标题 + 一行说明，给页面本身留的位置也就这么多。 */
private val HeaderExpandedHeight = 70.dp

/** 收起后只剩一行小标题，跟系统顶栏一个高度感；留足 34dp 内容高，右上角的「资金 / 物品」切换不会被裁字。 */
private val HeaderCollapsedHeight = 42.dp

/** 手指在列表上滑这么多，标题从大收到小。拉长一点，中间那些中间态才看得见。 */
private val HeaderCollapseDistance = 118.dp

/**
 * 顶栏 = 当前 tab 的图标 + 页面名字，不再是固定的品牌字。
 *
 * 往下滚的时候标题和图标一起缩小、说明淡掉，腾出来的高度直接还给列表；
 * 往上滚回去又一点点长回来。收起进度由外面的滚动回调给，这里只管画。
 * [collapse] 用 lambda 传：滚动时每秒要读几十次，只让这个组合自己重算。
 */
@Composable
private fun PotHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    collapse: () -> Float,
    hidden: Boolean,
    /** 标题右边那个圆钮（AI 页的对话记录）。没有就不占位置 */
    trailingAction: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPotColors.current
    // 进叠加页时顶栏让位到底，但 statusBarsPadding 还在，所以最后仍留状态栏那一截，
    // 叠加页的内容正好从这条线开始（它自己不用再补一条，否则就是双份留白）。
    val barTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 和页面转场同一个 240ms、同一条缓动曲线：顶栏往下收 vs 新页面横向滑进来，
    // 两者同频才不会互相打架（之前一个是 180 一个是 240，一快一慢看着就别扭）。
    val hide by animateFloatAsState(
        targetValue = if (hidden) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "headerHide",
    )
    // 滚动给的是逐帧的原始进度，弹簧太硬会像"啪"一下贴上去，看着突兀；
    // 这里两层磨：软一点的临界阻尼弹簧（不带过冲）+ 把 0..1 重映射成 smoothstep，
    // 起手和收尾都缓，尺寸只会一点点挪，不会在两端硬拐。
    val raw by animateFloatAsState(
        targetValue = collapse().coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 1f, stiffness = 240f),
        label = "headerCollapse",
    )
    val c = raw * raw * (3f - 2f * raw)
    val idle = HeaderExpandedHeight * (1f - c) + HeaderCollapsedHeight * c
    // 这里只管标题那一段；状态栏的那一截由外面的 statusBarsPadding 撑着，
    // 所以 hide 到 1 时总高正好等于 barTop，和下面那个 Spacer 分支接得上，不会跳。
    val height = idle * (1f - hide)
    // 文字比高度退得早（1.2 倍速度归零）：高度还没压到裁字的程度它就已经淡没了，
    // 不会出现"半截字被裁掉一半"的突兀感。
    val textFade = (1f - hide * 1.2f).coerceIn(0f, 1f)
    // 24sp 到 16sp：收起来之后跟其他页面的小标题一个量级，不喧宾夺主
    val titleSize = 24f + (16f - 24f) * c
    val markSize = (24f + (18f - 24f) * c).dp
    // 说明那行比标题退得稍快一点（1.6 倍进度归零），免得小字糊在中间半透明
    val noteAlpha = ((1f - c * 1.6f) * textFade).coerceIn(0f, 1f)
    // 提前返回要放在所有 remember / 动画状态之后：放在前面会跳过后面那几个状态槽，
    // 下次再恢复动画时槽位对不上，收起进度会突然归零。
    if (hide > 0.995f) {
        // 收完之后只留下状态栏那一截，替叠加页撑着，免得内容钻进状态栏
        Spacer(Modifier.fillMaxWidth().height(barTop))
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.canvas)
            .statusBarsPadding()
            .height(height)
            .clipToBounds()
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    // 让位时是往上淡走，不是原地被削掉半个字
                    alpha = textFade
                    translationY = -10.dp.toPx() * hide
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 换 tab 时图标和标题是淡着换的，不是"啪"地翻一下
            Crossfade(
                targetState = title to icon,
                animationSpec = tween(170),
                modifier = Modifier.weight(1f),
                label = "headerTitle",
            ) { (text, mark) ->
                    // 标题跟全站其他文字同一套无衬线，不再用衬线大字
                    Text(
                        text = text,
                        fontSize = titleSize.sp,
                        lineHeight = (titleSize * 1.28f).sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3f).sp,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
            }
            if (trailingAction != null) {
                Spacer(Modifier.width(8.dp))
                trailingAction()
            }
        }
        // 说明这一行跟着收起一起被压扁（同时已经淡到看不见），
        // 标题才会稳稳地往上走，而不是先跳一下再缩。
        val noteHeight = 16.dp * (1f - c)
        if (noteHeight > 0.5.dp && noteAlpha > 0.01f) {
            Box(Modifier.height(noteHeight).clipToBounds()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink2.copy(alpha = noteAlpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 顶栏右边那颗小圆钮：白底、发丝线、墨色图标（Porcelain Deck 的 44pt 圆形图标钮缩一档） */
@Composable
private fun HeaderAction(
    icon: ImageVector,
    hint: String,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    val shape = CircleShape
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(colors.panel)
            .border(PorcelainDeck.Size.hairline, colors.lineStrong, shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = hint,
            tint = colors.ink,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 底部导航：照 BiliPai 的悬浮胶囊做 —— 壳体 56dp 高、内缩 4dp，滑块跟壳体是同一个胶囊形状
 * （所以圆角是同心嵌套的），选中项的位置靠槽位插值滑过去，不是原地换色。
 * 右侧的加号跟胶囊同高、同一条水平线，设置页没有可加的东西时不出现。
 *
 * 分层只靠两样：底色比页面亮一点（panel vs canvas），外加一圈 1dp 的描边。
 * 不叠投影——浅色纸上多画几层反而会糊出一圈脏边。
 */
private val PotBarHeight = 64.dp
private val PotBarInset = 4.dp

/** 胶囊与加号之间的间距。 */
private val PotBarAddGap = 10.dp

/** 底栏加号在位置登记表里的键：「记一笔」没有来源行，就从这颗加号长出来。 */
private const val ADD_ANCHOR = "ui:add"
private val PotBarShape = RoundedCornerShape(percent = 50)

/**
 * 布局节点占满整行宽度，但内容只排到「让出 reserve 宽度」的位置，右边留给加号。
 * reserve 在测量阶段才读：动画值放进来只触发重新布局，不会让调用方跟着重组。
 */
private fun Modifier.reserveEnd(reserve: () -> Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val end = reserve().roundToPx().coerceIn(0, width)
    val placeable = measurable.measure(
        constraints.copy(minWidth = 0, maxWidth = width - end),
    )
    layout(width, placeable.height) {
        placeable.place(0, 0)
    }
}

@Composable
private fun PotBottomBar(
    items: List<PotTab>,
    selected: String,
    onSelect: (String) -> Unit,
    showAdd: Boolean,
    addHint: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPotColors.current
    // 滑块按「显示出来的这几格」算位置：关掉 AI 之后，设置从第 5 格变成第 4 格
    val index = items.indexOfFirst { it.id == selected }.coerceAtLeast(0)
    // 滑块位置：切 tab 时从旧槽位滑到新槽位。临界阻尼、不过冲——
    // 0.76 的弹性换到最后一格时会先冲出去再弹回来，叠上胶囊变宽就像卡了一下又回弹
    val slotPosition by animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = spring(dampingRatio = 1f, stiffness = 480f),
        label = "barSlot",
    )
    // 胶囊右侧让给加号的宽度（64dp 圆钮 + 10dp 间距）。用 tween 平滑收放：
    // 之前用 spring 会有过冲，而且加号挂在 Row 上、在动画末尾被移出布局，
    // 那 10dp 的 spacedBy 瞬间消失，胶囊就会先顿一下再弹开。
    val addSpace by animateDpAsState(
        targetValue = if (showAdd) PotBarHeight + PotBarAddGap else 0.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "addSpace",
    )
    val addScale by animateFloatAsState(
        targetValue = if (showAdd) 1f else 0.55f,
        animationSpec = spring(dampingRatio = 0.66f, stiffness = 460f),
        label = "addScale",
    )
    val addAlpha by animateFloatAsState(
        targetValue = if (showAdd) 1f else 0f,
        animationSpec = tween(durationMillis = if (showAdd) 170 else 100),
        label = "addAlpha",
    )
    // 悬浮胶囊：白底 + 发丝线 + 很淡的投影（black 6% / r24 / y8），两侧留 20。
    // 加号改成压在右端的独立图层，不再参与宽度分配：胶囊自己用 reserveEnd 收放，
    // 两者互不挤占，切换时不会出现挤扁、跳宽或整条底栏跟着重组。
    val haptics = rememberHaptics()
    val addAnchors = LocalRowAnchors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
            .height(PotBarHeight),
    ) {
        Box(
            modifier = Modifier
                .reserveEnd { addSpace }
                .fillMaxHeight()
                .fillMaxWidth()
                .shadow(
                    elevation = 10.dp,
                    shape = PotBarShape,
                    clip = false,
                    ambientColor = colors.barShadow,
                    spotColor = colors.barShadow,
                )
                .background(colors.panel, PotBarShape)
                .border(
                    width = PorcelainDeck.Size.hairline,
                    color = colors.lineStrong,
                    shape = PotBarShape,
                )
                .clip(PotBarShape)
                .padding(PotBarInset),
        ) {
            // 选中圆盘 = 56dp 正圆，正好是胶囊（64dp）同心内缩 4dp 的样子。
            // 每格都按圆盘宽（56dp）排：两端贴住内容区边缘（离壳体只有 4dp），
            // 中间均分剩余宽度。这样圆盘选中最左或最右时跟壳子只隔 4dp 的弧边，
            // 像参考稿那样贴边；未选中的小图标在自己的 56dp 格子里居中，两端留白
            // 一样宽，不会再出现一头紧一头松。位置在测量阶段按当前内宽算：
            // 宽度动画期间每帧跟着走，但不重组里面那排 tab。
            val dot = PotBarHeight - PotBarInset * 2
            Layout(
                content = {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(colors.panel2),
                    )
                    items.forEach { item ->
                        TabCell(item = item, active = item.id == selected) { onSelect(item.id) }
                    }
                },
            ) { measurables, constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val n = items.size.coerceAtLeast(1)
                // 窄屏放不下 5×56dp 时格子等比收窄，圆盘跟着缩成正圆，绝不溢出壳子
                val cellPx = minOf(dot.roundToPx(), width / n)
                val step = if (n > 1) (width - cellPx).toFloat() / (n - 1) else 0f
                val dotNode = measurables.first().measure(Constraints.fixed(cellPx, cellPx))
                val cells = measurables.drop(1).map { it.measure(Constraints.fixed(cellPx, height)) }
                layout(width, height) {
                    // 先放圆盘再放 tab：Compose 按放置顺序定 z 序，后放的画在上面，
                    // 图标和文字得压在圆盘之上
                    dotNode.place(
                        x = (slotPosition * step).roundToInt(),
                        y = (height - cellPx) / 2,
                    )
                    cells.forEachIndexed { i, cell -> cell.place((i * step).roundToInt(), 0) }
                }
            }
        }
        // 实黑圆钮：全屏唯一的主操作，白字白加号。固定在右端、始终 64dp 正圆，
        // 只做 alpha / scale 两个图层属性，收起时不会被挤成椭圆。
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(PotBarHeight)
                // 记一笔的展开动画从这颗圆开始，先报个位置
                .then(addAnchors?.let { Modifier.rowAnchor(ADD_ANCHOR, it) } ?: Modifier)
                .graphicsLayer {
                    alpha = addAlpha
                    scaleX = addScale
                    scaleY = addScale
                }
                .background(colors.ink, CircleShape)
                .then(
                    if (showAdd) {
                        Modifier.clickable {
                            haptics(Haptic.Tap)
                            onAdd()
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = if (showAdd) addHint else null,
                tint = colors.onBrand,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun TabCell(item: PotTab, active: Boolean, onClick: () -> Unit) {
    val colors = LocalPotColors.current
    // 选中：墨色图标 + 墨色标签；未选中：次级灰
    val tone by animateColorAsState(
        targetValue = if (active) colors.ink else colors.ink2,
        animationSpec = tween(200),
        label = "tabTone",
    )
    val haptics = rememberHaptics()
    // 选中态已经有一块跟着滑的胶囊，别再叠一层 ripple：
    // 两个阴影叠在一起，点一下就糊成一团
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .clip(PotBarShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) {
                // 点当前 tab 不震，只有真的换了页才给一下
                if (!active) haptics(Haptic.Tap)
                onClick()
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = if (active) item.iconActive else item.icon,
            contentDescription = item.label,
            tint = tone,
            modifier = Modifier.size(21.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = item.label,
            style = PorcelainDeck.Tab.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
            color = tone,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
