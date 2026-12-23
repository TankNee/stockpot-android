package cn.neeto.stockpot.core.settings

import android.content.Context
import cn.neeto.stockpot.BuildConfig
import cn.neeto.stockpot.core.data.SwapRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    /** system | light | dark */
    val theme: String = "system",
    /** 界面风格统一走 Porcelain Deck（见根目录 DESIGN.md）；字段留给旧版本迁移 */
    val palette: String = "porcelain",
    /** 打开条目编辑页的动画：fold 折叠 | zoom 缩放 | slide 推入 */
    val editorAnim: String = "fold",
    /**
     * 「条目标题整理」里打开着的关键词。空集表示一条都没开。
     * 存的是词而不是规则 id：以后加规则、改规则，用户勾过的东西不用跟着迁移。
     */
    val swapWords: Set<String> = SwapRule.defaultWords,
    /** 同步服务器的地址；不登录的话这个值用不上，但换服务器时得能改 */
    val serverUrl: String = DEFAULT_SERVER,
    /** 桌面图标样式，见 [AppIcon.styles] */
    val iconStyle: String = AppIcon.DEFAULT_STYLE,
    /** 给图形加圆形遮罩：图形缩进圆里，被系统主题强制圆形裁剪时不会切到边 */
    val iconMask: Boolean = AppIcon.DEFAULT_MASK,
    /** 物品展示图的白边粗细（处理后图片的像素），0 就是不加白边 */
    val itemEdge: Int = 12,
    /** 物品抠图的背景容差：越大抠得越狠，也越容易把浅色物品啃掉一块 */
    val itemTolerance: Int = 46,
    /** 展示图底色：transparent 透明 / white 白 */
    val itemBackdrop: String = "transparent",
    /** 卡片上那一行成本按什么摊：day 每天 / use 每次 */
    val itemCostMode: String = "day",
    /** 物品总值要不要算进资产页的净资产 */
    val itemCountInAssets: Boolean = false,
    /**
     * 抠图走哪儿：cloud 自己的服务器（分割模型，背景再乱也认得准）/
     * local 本机算法（离线、照片不出设备，背景干净时够用）。
     * 默认云端：本机那套对浅色桌面、渐变背景很容易把桌面当成主体的一部分。
     * 云端失败会自动退回本机，不会让用户卡在「生成不出来」。
     */
    val itemCutoutMode: String = "cloud",
    /**
     * AI 对话要不要跟着账号同步到自己的服务器。
     * 聊天记录比账本更私密，所以单独给一个开关（默认开，登录后才起作用）。
     */
    val aiChatSync: Boolean = true,
    /**
     * 应用更新走哪条道：stable 正式版（默认）/ beta 尝鲜版。
     * 尝鲜版会先收到新界面（比如 ui-refactor 分支），可能不够稳；切回正式版就不再收 beta 包。
     */
    val updateChannel: String = "stable",
) {
    companion object {
        val DEFAULT_SERVER: String = BuildConfig.DEFAULT_SERVER
    }
}

class SettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("stockpot_settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        AppSettings(
            theme = prefs.getString("theme", "system") ?: "system",
            palette = prefs.getString("palette", "porcelain") ?: "porcelain",
            editorAnim = prefs.getString("editorAnim", "fold") ?: "fold",
            swapWords = readWords(),
            serverUrl = readServer(),
            iconStyle = prefs.getString("iconStyle", AppIcon.DEFAULT_STYLE) ?: AppIcon.DEFAULT_STYLE,
            iconMask = prefs.getBoolean("iconMask", AppIcon.DEFAULT_MASK),
            itemEdge = prefs.getInt("itemEdge", 12).coerceIn(0, 40),
            itemTolerance = prefs.getInt("itemTolerance", 46).coerceIn(0, 120),
            itemBackdrop = prefs.getString("itemBackdrop", "transparent") ?: "transparent",
            itemCostMode = prefs.getString("itemCostMode", "day") ?: "day",
            itemCountInAssets = prefs.getBoolean("itemCountInAssets", false),
            itemCutoutMode = prefs.getString("itemCutoutMode", "cloud") ?: "cloud",
            aiChatSync = prefs.getBoolean("aiChatSync", true),
            updateChannel = if (prefs.getString("updateChannel", "stable") == "beta") "beta" else "stable",
        ),
    )
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    fun setTheme(theme: String) {
        prefs.edit().putString("theme", theme).apply()
        _state.value = _state.value.copy(theme = theme)
    }

    /** 换一套纸（配色）。深浅是另外一档，不在这儿动。 */
    fun setPalette(id: String) {
        prefs.edit().putString("palette", id).apply()
        _state.value = _state.value.copy(palette = id)
    }

    /** 换打开条目的动画。只影响观感，下次打开条目就生效。 */
    fun setEditorAnim(id: String) {
        prefs.edit().putString("editorAnim", id).apply()
        _state.value = _state.value.copy(editorAnim = id)
    }

    fun setSwapWords(words: Set<String>) {
        // 关键词里可能带逗号，所以用 \u0001（SOH）当分隔符，比逗号稳
        prefs.edit().putString("swapWords", words.joinToString(SEP)).apply()
        _state.value = _state.value.copy(swapWords = words)
    }

    fun setServerUrl(url: String) {
        val normalized = url.trim().trimEnd('/').ifBlank { AppSettings.DEFAULT_SERVER }
        prefs.edit().putString("serverUrl", normalized).apply()
        _state.value = _state.value.copy(serverUrl = normalized)
        // 埋点跟着同步服务器走：自建服务器的用户在自己的管理台也能看到监控
        cn.neeto.stockpot.core.telemetry.Telemetry.setServerBase(normalized)
    }

    /** 换图标样式。返回 false 表示系统拒绝（个别 ROM 会拦），调用方负责提示。 */
    fun setIconStyle(id: String): Boolean {
        val next = AppIcon.style(id).id
        prefs.edit().putString("iconStyle", next).apply()
        _state.value = _state.value.copy(iconStyle = next)
        return AppIcon.apply(appContext, next, _state.value.iconMask)
    }

    /** 圆形遮罩开关。 */
    fun setIconMask(on: Boolean): Boolean {
        prefs.edit().putBoolean("iconMask", on).apply()
        _state.value = _state.value.copy(iconMask = on)
        return AppIcon.apply(appContext, _state.value.iconStyle, on)
    }

    fun setItemEdge(px: Int) {
        val value = px.coerceIn(0, 40)
        prefs.edit().putInt("itemEdge", value).apply()
        _state.value = _state.value.copy(itemEdge = value)
    }

    fun setItemTolerance(value: Int) {
        val clean = value.coerceIn(0, 120)
        prefs.edit().putInt("itemTolerance", clean).apply()
        _state.value = _state.value.copy(itemTolerance = clean)
    }

    fun setItemBackdrop(id: String) {
        val clean = if (id == "white") "white" else "transparent"
        prefs.edit().putString("itemBackdrop", clean).apply()
        _state.value = _state.value.copy(itemBackdrop = clean)
    }

    fun setItemCostMode(id: String) {
        val clean = if (id == "use") "use" else "day"
        prefs.edit().putString("itemCostMode", clean).apply()
        _state.value = _state.value.copy(itemCostMode = clean)
    }

    fun setItemCountInAssets(on: Boolean) {
        prefs.edit().putBoolean("itemCountInAssets", on).apply()
        _state.value = _state.value.copy(itemCountInAssets = on)
    }

    fun setAiChatSync(on: Boolean) {
        prefs.edit().putBoolean("aiChatSync", on).apply()
        _state.value = _state.value.copy(aiChatSync = on)
    }

    /** stable 正式版 / beta 尝鲜版。只认这两个值，传错了一律当正式版 */
    fun setUpdateChannel(id: String) {
        val clean = if (id == "beta") "beta" else "stable"
        prefs.edit().putString("updateChannel", clean).apply()
        _state.value = _state.value.copy(updateChannel = clean)
    }

    /** local 本机算 / cloud 走自己的服务器勾主体 */
    fun setItemCutoutMode(id: String) {
        val clean = if (id == "cloud") "cloud" else "local"
        prefs.edit().putString("itemCutoutMode", clean).apply()
        _state.value = _state.value.copy(itemCutoutMode = clean)
    }

    private fun readWords(): Set<String> {// 没存过（首次安装）用默认全开；存过空串就是用户主动全关了，别又给他打开
        val raw = prefs.getString("swapWords", null) ?: return SwapRule.defaultWords
        return raw.split(SEP).filter { it.isNotBlank() }.toSet()
    }

    private fun readServer(): String =
        prefs.getString("serverUrl", null)?.trim()?.trimEnd('/')?.ifBlank { null }
            ?: AppSettings.DEFAULT_SERVER

    val serverUrl: String get() = _state.value.serverUrl

    private companion object {
        const val SEP = "\u0001"
    }
}
