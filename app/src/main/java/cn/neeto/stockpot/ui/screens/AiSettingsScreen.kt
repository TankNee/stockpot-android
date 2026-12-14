package cn.neeto.stockpot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.neeto.stockpot.core.ai.AiProvider
import cn.neeto.stockpot.core.ai.AiSkill
import cn.neeto.stockpot.core.ai.AiSkills
import cn.neeto.stockpot.core.ai.WebTools
import cn.neeto.stockpot.core.ai.McpServer
import cn.neeto.stockpot.core.ai.aiProvider
import cn.neeto.stockpot.core.ai.aiProviders
import cn.neeto.stockpot.ui.PotViewModel
import cn.neeto.stockpot.ui.components.Hairline
import cn.neeto.stockpot.ui.components.PotCard
import cn.neeto.stockpot.ui.components.PotSheet
import cn.neeto.stockpot.ui.components.PotPillButton
import cn.neeto.stockpot.ui.components.SectionTitle
import cn.neeto.stockpot.ui.components.Segmented
import cn.neeto.stockpot.ui.components.SheetField
import cn.neeto.stockpot.ui.theme.LocalPotColors
import kotlinx.coroutines.launch

/**
 * AI 的设置页。
 *
 * 一屏里塞了四件事：接哪个模型、让它怎么干活、能不能上网、能连哪些 MCP。
 * 顺序按「大多数人只改第一段」排——接口放最前，MCP 和技能放最后，
 * 绝大多数人会跳过后面那两段，但它们在那儿，想用的人找得到。
 */
@Composable
fun AiSettingsScreen(
    vm: PotViewModel,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    val prefs by vm.aiPrefs.collectAsStateWithLifecycle()
    val appPrefs by vm.prefs.collectAsStateWithLifecycle()
    val memories by vm.aiMemories.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var testing by remember { mutableStateOf(false) }
    var editingMcp by remember { mutableStateOf<McpServer?>(null) }
    var mcpSheet by remember { mutableStateOf(false) }
    /** 展开着操作按钮的那个 MCP 服务 */
    var openMcp by remember { mutableStateOf("") }
    /** 从接口取回来的模型清单；空表示还没取 */
    var modelList by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelSheet by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        EditorBar(title = "AI", onBack = onBack, onConfirm = null)

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            /* ---------------------------- 显不显示 ---------------------------- */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    AiSwitchRow(
                        title = "在底栏显示 AI",
                        subtitle = if (prefs.showTab) "现在能在底栏点进来" else "已隐藏，从这一页随时能打开",
                        checked = prefs.showTab,
                        onChange = { on -> vm.updateAi { it.copy(showTab = on) } },
                    )
                }
            }

            /* ---------------------------- 聊天记录 ---------------------------- */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    AiSwitchRow(
                        title = "聊天记录同步",
                        subtitle = if (appPrefs.aiChatSync) {
                            "登录后同步到自己的服务器 · 换手机能接着聊，服务端只当中继"
                        } else {
                            "只存在这台手机上，不同步"
                        },
                        checked = appPrefs.aiChatSync,
                        onChange = { vm.setAiChatSync(it) },
                    )
                }
            }

            /* ------------------------------ 接口 ------------------------------ */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        SectionTitle("接口")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "任何 OpenAI 兼容的 /chat/completions 都能接。密钥只存在这台手机上。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        ProviderRow(
                            selected = prefs.provider,
                            onPick = { provider ->
                                // 换服务商时顺手把地址和模型换成它的默认值；
                                // 用户已经在「自定义」里填过的东西不动
                                vm.updateAi {
                                    it.copy(
                                        provider = provider.id,
                                        baseUrl = provider.baseUrl.ifBlank { it.baseUrl },
                                        model = provider.model.ifBlank { it.model },
                                    )
                                }
                            },
                        )
                        Spacer(Modifier.height(14.dp))
                        SheetField(
                            label = "接口地址",
                            value = prefs.baseUrl,
                            placeholder = "https://api.deepseek.com/v1",
                            onValueChange = { v -> vm.updateAi { it.copy(baseUrl = v.trim()) } },
                            keyboardType = KeyboardType.Uri,
                        )
                        // http 不是错，但它意味着密钥在网络上是明文。用本机的 Ollama 没问题，
                        // 走公网就该知道自己在赌什么，所以这句话只在 http 时出现
                        if (prefs.baseUrl.startsWith("http://", ignoreCase = true)) {
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "http 是明文传输，密钥在网线上能被看到。只在自己的电脑或局域网里这么用。",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.danger.copy(alpha = 0.85f),
                                lineHeight = 16.sp,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SheetField(
                            label = "密钥",
                            value = prefs.apiKey,
                            placeholder = "sk-…",
                            onValueChange = { v -> vm.updateAi { it.copy(apiKey = v.trim()) } },
                            password = true,
                        )
                        Spacer(Modifier.height(12.dp))
                        SheetField(
                            label = "模型",
                            value = prefs.model,
                            placeholder = aiProvider(prefs.provider).model.ifBlank { "模型名" },
                            onValueChange = { v -> vm.updateAi { it.copy(model = v.trim()) } },
                        )
                        Spacer(Modifier.height(8.dp))
                        // 各家的模型名不统一（同一个 Flash 有叫 deepseek-flash 的，也有叫
                        // deepseek/deepseek-v4.1-flash 的），手打基本靠猜，直接让它把自己的清单列出来
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SmallAction(
                                icon = Icons.Outlined.Download,
                                label = if (fetchingModels) "正在取…" else "从接口取模型列表",
                                onClick = {
                                    if (!fetchingModels) {
                                        fetchingModels = true
                                        scope.launch {
                                            val (ids, error) = try {
                                                vm.ai.listModels()
                                            } catch (e: Exception) {
                                                emptyList<String>() to (e.message ?: "取不到")
                                            }
                                            fetchingModels = false
                                            if (ids.isEmpty()) {
                                                onToast(error ?: "接口没给模型清单")
                                            } else {
                                                modelList = ids
                                                modelSheet = true
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PotPillButton(
                                text = if (testing) "正在连…" else "测试连接",
                                icon = Icons.Outlined.Cloud,
                                enabled = !testing,
                                onClick = {
                                    testing = true
                                    scope.launch {
                                        // 任何异常都在这里收住：测试连接失败该是一句提示，
                                        // 不该让整个页面退出（之前地址为空时 okhttp 抛的异常就是这么炸的）
                                        val error = try {
                                            vm.ai.testConnection()
                                        } catch (e: Exception) {
                                            e.message ?: "测试没跑起来"
                                        }
                                        testing = false
                                        onToast(error ?: "通了，模型能回话")
                                    }
                                },
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                aiProvider(prefs.provider).note,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.ink3,
                                lineHeight = 16.sp,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }

            /* ------------------------------ 怎么干活 ------------------------------ */
            item {
                PotCard {
                    SectionTitle("怎么干活")
                    Spacer(Modifier.height(12.dp))

                    LabeledRow("认真程度") {
                        Segmented(
                            options = listOf("0.0" to "死板", "0.3" to "正常", "0.7" to "发散"),
                            selected = when {
                                prefs.temperature <= 0.1 -> "0.0"
                                prefs.temperature < 0.5 -> "0.3"
                                else -> "0.7"
                            },
                            onSelect = { id -> vm.updateAi { it.copy(temperature = id.toDouble()) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LabeledRow("最多连着查几轮") {
                        Segmented(
                            options = listOf("3" to "3", "6" to "6", "10" to "10"),
                            selected = prefs.maxRounds.coerceIn(3, 10).let {
                                when {
                                    it <= 4 -> "3"
                                    it <= 7 -> "6"
                                    else -> "10"
                                }
                            },
                            onSelect = { id -> vm.updateAi { it.copy(maxRounds = id.toInt()) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LabeledRow("带多少轮历史") {
                        Segmented(
                            options = listOf("8" to "8", "16" to "16", "32" to "32"),
                            selected = when {
                                prefs.historyTurns <= 10 -> "8"
                                prefs.historyTurns <= 20 -> "16"
                                else -> "32"
                            },
                            onSelect = { id -> vm.updateAi { it.copy(historyTurns = id.toInt()) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Hairline()
                    AiSwitchRow(
                        title = "显示思考过程",
                        subtitle = "DeepSeek / Kimi 这类会吐思考内容的模型才有",
                        checked = prefs.showReasoning,
                        onChange = { on -> vm.updateAi { it.copy(showReasoning = on) } },
                    )
                    AiSwitchRow(
                        title = "思考默认折叠",
                        subtitle = "跑完之后只留一句「已思考 12 秒」",
                        checked = prefs.foldReasoning,
                        onChange = { on -> vm.updateAi { it.copy(foldReasoning = on) } },
                    )
                    AiSwitchRow(
                        title = "显示用量",
                        subtitle = "回答下面一行小字：token 数、缓存命中率、生成速度",
                        checked = prefs.showUsage,
                        onChange = { on -> vm.updateAi { it.copy(showUsage = on) } },
                    )
                    Spacer(Modifier.height(6.dp))
                    // 自己加的规矩：人设里有几条硬性要求，这儿补的会接在后面
                    SheetField(
                        label = "额外的要求（可选）",
                        value = prefs.extraPrompt,
                        placeholder = "比如：回答尽量短，不要用列表",
                        onValueChange = { v -> vm.updateAi { it.copy(extraPrompt = v) } },
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }

            /* ------------------------------ 联网 ------------------------------ */
            item {
                PotCard {
                    SectionTitle("联网")
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "账本里查不到的事（今天的金价、某家店的口碑）才会上网。要么填一个搜索服务，要么用一个带搜索能力的模型。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Hairline()
                    AiSwitchRow(
                        title = "允许上网搜",
                        subtitle = "搜索服务要另外填 key；选 DeepSeek 那一路就用上面接口的地址和密钥",
                        checked = prefs.webSearch,
                        onChange = { on -> vm.updateAi { it.copy(webSearch = on) } },
                    )
                    AnimatedVisibility(
                        visible = prefs.webSearch,
                        enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 340f)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            // 两条路：独立搜索服务（Tavily 那类），或者带搜索的模型
                            // （DeepSeek 的 -search，服务端自己搜完给摘要）
                            LabeledRow("搜哪儿") {
                                Segmented(
                                    options = listOf(
                                        WebTools.SEARCH_TAVILY to "搜索服务",
                                        WebTools.SEARCH_DEEPSEEK to "DeepSeek",
                                    ),
                                    selected = prefs.searchProvider,
                                    onSelect = { id -> vm.updateAi { it.copy(searchProvider = id) } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            if (prefs.searchProvider == WebTools.SEARCH_DEEPSEEK) {
                                SheetField(
                                    label = "搜索模型",
                                    value = prefs.searchModel,
                                    placeholder = "deepseek-v3-search",
                                    onValueChange = { v -> vm.updateAi { it.copy(searchModel = v.trim()) } },
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    "用上面那个接口地址和密钥。先按名字直接调模型，不行自动走 " +
                                        "responses + web_search；名字不存在还会自己换一个能用的记下来。" +
                                        "名字各网关不一样：DeepSeek 那边是 deepseek-v3-search，" +
                                        "阿里那几家是 qwen3.5-plus-search。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                    lineHeight = 16.sp,
                                )
                            } else {
                                SheetField(
                                    label = "搜索地址",
                                    value = prefs.searchUrl,
                                    placeholder = "https://api.tavily.com/search",
                                    onValueChange = { v -> vm.updateAi { it.copy(searchUrl = v.trim()) } },
                                    keyboardType = KeyboardType.Uri,
                                )
                                Spacer(Modifier.height(12.dp))
                                SheetField(
                                    label = "搜索密钥",
                                    value = prefs.searchKey,
                                    placeholder = "tvly-…",
                                    onValueChange = { v -> vm.updateAi { it.copy(searchKey = v.trim()) } },
                                    password = true,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            /* ------------------------------ MCP ------------------------------ */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                SectionTitle("MCP 服务")
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "接远程 MCP，它那儿的工具会变成 AI 能调的手。" +
                                        "手机连不了本地 stdio 那种，地址要 HTTP 的。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                    lineHeight = 17.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    prefs.mcpServers.forEach { server ->
                        Hairline()
                        McpRow(
                            server = server,
                            open = openMcp == server.id,
                            onToggleOpen = { openMcp = if (openMcp == server.id) "" else server.id },
                            onEnabled = { on ->
                                vm.updateAi { s ->
                                    s.copy(
                                        mcpServers = s.mcpServers.map {
                                            if (it.id == server.id) it.copy(enabled = on) else it
                                        },
                                    )
                                }
                            },
                            onTest = {
                                scope.launch {
                                    val (count, error) = try {
                                        vm.ai.probeMcp(server)
                                    } catch (e: Exception) {
                                        0 to (e.message ?: "连不上")
                                    }
                                    onToast(error ?: "连上了，${count} 个工具")
                                }
                            },
                            onDelete = {
                                vm.updateAi { s -> s.copy(mcpServers = s.mcpServers.filter { it.id != server.id }) }
                                onToast("已删除 ${server.name}")
                            },
                        )
                    }

                    Hairline()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingMcp = null
                                mcpSheet = true
                            }
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = null,
                            tint = colors.brandInk,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "添加 MCP 服务",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.brandInk,
                        )
                    }
                }
            }

            /* ------------------------------ 记忆 ------------------------------ */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        SectionTitle("记忆")
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "它自己记下来的事。换对话也还在，清对话不会一起清。想删哪条点右边那颗叉。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(8.dp))

                        if (memories.isEmpty()) {
                            Text(
                                "还没记过什么。跟它说「记住我不吃辣」试试。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink3.copy(alpha = 0.8f),
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        } else {
                            memories.forEach { memory ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = memory.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.ink2,
                                        lineHeight = 19.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable { vm.ai.forgetMemory(memory.id) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "删掉这条记忆",
                                            tint = colors.ink3,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }

            /* ------------------------------ 技能 ------------------------------ */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                        SectionTitle("技能")
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "技能是一段「怎么把这件事做好」的手册。打开的手册会让 AI 照着步骤干活，" +
                                "不打开就不占它的上下文。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            lineHeight = 17.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    AiSkills.all.forEach { skill ->
                        Hairline()
                        SkillRow(
                            skill = skill,
                            checked = skill.id in prefs.skills,
                            onChange = { on ->
                                vm.updateAi { s ->
                                    s.copy(skills = if (on) s.skills + skill.id else s.skills - skill.id)
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }

            /* ------------------------------ 对话 ------------------------------ */
            item {
                PotCard(padding = PaddingValues(0.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                vm.ai.clearAllConversations()
                                onToast("对话记录已清空")
                            }
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = null,
                            tint = colors.danger,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "清空所有对话记录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "所有对话一起删，账本一条不动",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.ink3,
                            )
                        }
                    }
                }
            }
        }
    }

    if (mcpSheet) {
        McpEditorSheet(
            existing = editingMcp,
            onDismiss = { mcpSheet = false },
            onSave = { server ->
                vm.updateAi { s ->
                    val others = s.mcpServers.filter { it.id != server.id }
                    s.copy(mcpServers = others + server)
                }
                mcpSheet = false
                onToast("已保存 ${server.name}")
            },
        )
    }

    if (modelSheet) {
        ModelPickerSheet(
            models = modelList,
            current = prefs.model,
            onDismiss = { modelSheet = false },
            onPick = { id ->
                vm.updateAi { it.copy(model = id) }
                modelSheet = false
                onToast("用 $id")
            },
        )
    }
}

/**
 * 从接口拿回来的模型清单。
 *
 * 一个网关能有上千个名字（图片、语音、重排全在里面），所以上面留一个筛选框，
 * 下面只画筛出来的前 200 条——再多也是打字筛，不是往下翻。
 */
@Composable
private fun ModelPickerSheet(
    models: List<String>,
    current: String,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, models) {
        val q = query.trim()
        if (q.isEmpty()) models else models.filter { it.contains(q, ignoreCase = true) }
    }

    PotSheet(onDismiss = onDismiss) {
        Text("选一个模型", style = MaterialTheme.typography.titleLarge, color = colors.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "这个接口自己列出来的，共 ${models.size} 个。当前用的是 ${current.ifBlank { "（空）" }}。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.ink3,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(12.dp))
        SheetField(
            label = "筛选",
            value = query,
            placeholder = "打几个字，比如 deepseek / flash / qwen",
            onValueChange = { query = it },
        )
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            Text(
                "没有匹配的名字。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        } else {
            val shown = filtered.take(200)
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(shown, key = { it }) { id ->
                    val active = id == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onPick(id) }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = id,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (active) colors.brandInk else colors.ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (active) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "当前",
                                tint = colors.brandInk,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (filtered.size > shown.size) {
                    item {
                        Text(
                            "还有 ${filtered.size - shown.size} 个，筛紧一点再看。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/* ------------------------------ 小行件 ------------------------------ */

@Composable
private fun AiSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.ink3, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onBrand,
                checkedTrackColor = colors.brand,
                uncheckedThumbColor = colors.ink3,
                uncheckedTrackColor = colors.panel2,
            ),
        )
    }
}

@Composable
private fun LabeledRow(label: String, content: @Composable () -> Unit) {
    val colors = LocalPotColors.current
    Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
    Spacer(Modifier.height(6.dp))
    content()
}

@Composable
private fun ProviderRow(selected: String, onPick: (AiProvider) -> Unit) {
    val colors = LocalPotColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        aiProviders.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { provider ->
                    val active = provider.id == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) colors.brandTint else colors.panel2)
                            .clickable { onPick(provider) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = provider.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) colors.brandInk else colors.ink3,
                            maxLines = 1,
                        )
                    }
                }
                // 最后一行不满三个，补几个空位，格子宽度才跟上面一行一样
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SkillRow(skill: AiSkill, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.brandTint),
            contentAlignment = Alignment.Center,
        ) {
            Text(skill.emoji, fontSize = 14.sp)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(skill.name, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
            Spacer(Modifier.height(1.dp))
            Text(skill.desc, style = MaterialTheme.typography.labelSmall, color = colors.ink3, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onBrand,
                checkedTrackColor = colors.brand,
                uncheckedThumbColor = colors.ink3,
                uncheckedTrackColor = colors.panel2,
            ),
        )
    }
}

/**
 * 一个 MCP 服务。
 *
 * 平时只显示名字和开关；点开才露出「测试」和「删除」——
 * 这两个动作一年用不了几次，摆在每行里只会让本来就窄的一行更挤。
 */
@Composable
private fun McpRow(
    server: McpServer,
    open: Boolean,
    onToggleOpen: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalPotColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { onToggleOpen() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.panel2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = colors.ink3,
                    modifier = Modifier.size(15.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(server.name, style = MaterialTheme.typography.bodyMedium, color = colors.ink)
                Spacer(Modifier.height(1.dp))
                Text(
                    server.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = server.enabled,
                onCheckedChange = onEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onBrand,
                    checkedTrackColor = colors.brand,
                    uncheckedThumbColor = colors.ink3,
                    uncheckedTrackColor = colors.panel2,
                ),
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Row(Modifier.padding(start = 57.dp, end = 16.dp, bottom = 12.dp)) {
                SmallAction(icon = Icons.Outlined.Refresh, label = "测试", onClick = onTest)
                Spacer(Modifier.width(16.dp))
                SmallAction(icon = Icons.Outlined.Delete, label = "删除", danger = true, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun SmallAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalPotColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (danger) colors.danger else colors.brandInk,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (danger) colors.danger else colors.brandInk,
        )
    }
}

/* ------------------------------ 加 MCP ------------------------------ */

@Composable
private fun McpEditorSheet(
    existing: McpServer?,
    onDismiss: () -> Unit,
    onSave: (McpServer) -> Unit,
) {
    val colors = LocalPotColors.current
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var url by remember { mutableStateOf(existing?.url.orEmpty()) }
    // 请求头一行一个 `Key: Value`：比让用户在手机上打 JSON 靠谱得多
    var headers by remember {
        mutableStateOf(
            existing?.headers?.entries?.joinToString("\n") { "${it.key}: ${it.value}" }.orEmpty(),
        )
    }

    cn.neeto.stockpot.ui.components.PotSheet(onDismiss = onDismiss) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("MCP 服务", style = MaterialTheme.typography.titleLarge, color = colors.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                "填服务端的 HTTP 地址。要认证的话在请求头里写一行 Authorization: Bearer …",
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(14.dp))
            SheetField(
                label = "名字",
                value = name,
                placeholder = "比如 文件助手",
                onValueChange = { name = it },
            )
            Spacer(Modifier.height(12.dp))
            SheetField(
                label = "地址",
                value = url,
                placeholder = "https://example.com/mcp",
                onValueChange = { url = it },
                keyboardType = KeyboardType.Uri,
            )
            Spacer(Modifier.height(12.dp))
            MultiLineField(
                label = "请求头（可选，一行一个）",
                value = headers,
                placeholder = "Authorization: Bearer xxx",
                onChange = { headers = it },
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                PotPillButton(
                    text = "保存",
                    icon = Icons.Filled.Check,
                    onClick = {
                        val cleanName = name.trim().ifBlank { "MCP" }
                        val cleanUrl = url.trim()
                        if (cleanUrl.isBlank()) {
                            onDismiss()
                            return@PotPillButton
                        }
                        onSave(
                            McpServer(
                                // 新建才生成 id；改已有的别把 id 换掉，否则工具前缀会变
                                id = existing?.id ?: "mcp" + System.currentTimeMillis().toString(36),
                                name = cleanName,
                                url = cleanUrl,
                                headers = headers.lineSequence()
                                    .mapNotNull { line ->
                                        val index = line.indexOf(':')
                                        if (index <= 0) null
                                        else line.substring(0, index).trim() to line.substring(index + 1).trim()
                                    }
                                    .filter { it.first.isNotEmpty() }
                                    .toMap(),
                                enabled = existing?.enabled ?: true,
                            ),
                        )
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** 多行输入：SheetField 只有单行，系统提示和请求头都得能换行 */
@Composable
private fun MultiLineField(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
) {
    val colors = LocalPotColors.current
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.ink3)
        Spacer(Modifier.height(5.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.panel2)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink, lineHeight = 19.sp),
            cursorBrush = SolidColor(colors.brand),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                    inner()
                }
            },
        )
    }
}
