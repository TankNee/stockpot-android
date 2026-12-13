package cn.neeto.stockpot.core.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * AI 的全部可调项。
 *
 * 接口只做 OpenAI 兼容的 `/chat/completions`：DeepSeek、Kimi、通义、智谱、OpenAI、
 * 本机 Ollama 都是这一套报文，用户填个地址就能换脑子，不用为每家写一遍适配。
 * 少数只认自家协议的（比如某些私有部署）用「自定义」那一档，手动填地址和模型名。
 */
@Serializable
data class AiSettings(
    /** 底栏显不显示 AI 这一格。关掉之后 AI 页和它的设置一起收起来 */
    val showTab: Boolean = true,
    /** provider id，只用来回显「你选的是哪家」，地址还是以 baseUrl 为准 */
    val provider: String = "deepseek",
    /** 到 /v1 为止，不带 /chat/completions */
    val baseUrl: String = "https://api.deepseek.com/v1",
    val apiKey: String = "",
    val model: String = "deepseek-chat",
    /** 0 最稳、1 最野。查账这种活要的是准，默认给 0.3 */
    val temperature: Double = 0.3,
    /** 一次提问里最多连着调几轮工具。给大了容易自己绕圈，六轮够查完一件事 */
    val maxRounds: Int = 6,
    /** 把模型的思考过程显示出来。关掉之后思考照样在跑，只是不占版面 */
    val showReasoning: Boolean = true,
    /** 思考默认折起来，想看再点开 */
    val foldReasoning: Boolean = true,
    /** 允许它上网搜。要在下面填搜索服务的 key，没有就自动跳过 */
    val webSearch: Boolean = false,
    /**
     * 走谁去搜：`tavily` 是独立的搜索服务；`deepseek` 是拿一个带搜索能力的模型，
     * 服务端自己搜完把摘要给回来——省一个 key，也省一次网页抓取。
     */
    val searchProvider: String = "tavily",
    val searchUrl: String = "https://api.tavily.com/search",
    val searchKey: String = "",
    /** DeepSeek 那种「搜索模型」的名字，各家网关的写法不太一样 */
    val searchModel: String = "deepseek-v3-search",
    /** 回答底下那行小字：token 数、缓存命中、tok/s。不想看可以关 */
    val showUsage: Boolean = true,
    /** 用户自己加的一段系统提示，跟在内置的人设后面 */
    val extraPrompt: String = "",
    /** 带进上下文的历史轮数：太多既费钱又容易把眼前的问题冲淡 */
    val historyTurns: Int = 16,
    val mcpServers: List<McpServer> = emptyList(),
    /** 这次打开着的技能，存 id */
    val skills: Set<String> = AiSkills.defaultEnabled,
)

/**
 * 一个 MCP 服务。只支持 HTTP 传输（streamable HTTP / SSE）：
 * 手机上没法起 stdio 子进程，桌面端那种本地 MCP 在这儿用不了。
 */
@Serializable
data class McpServer(
    val id: String,
    val name: String,
    val url: String,
    /** 自定义头，比如 `Authorization: Bearer xxx` */
    val headers: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
)

/** 一家接口的预设。模型名只是给个起手，用户在设置里能改成任意名字。 */
data class AiProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val model: String,
    val note: String,
)

val aiProviders: List<AiProvider> = listOf(
    AiProvider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", "便宜、能调工具，思考过程是 reasoning_content"),
    AiProvider("kimi", "Kimi", "https://api.moonshot.cn/v1", "kimi-k2-turbo-preview", "长上下文，工具调用稳"),
    AiProvider("qwen", "通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", "阿里云百炼的兼容口"),
    AiProvider("zhipu", "智谱", "https://open.bigmodel.cn/api/paas/v4", "glm-4-plus", "GLM 系列的兼容口"),
    AiProvider("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "需要能连出去的网"),
    AiProvider("ollama", "本机 Ollama", "http://127.0.0.1:11434/v1", "qwen2.5:7b", "手机跑不动，一般连电脑上的"),
    AiProvider("custom", "自定义", "", "", "任何 OpenAI 兼容接口，地址填到 /v1"),
)

fun aiProvider(id: String): AiProvider = aiProviders.firstOrNull { it.id == id } ?: aiProviders.last()

/**
 * 配置落在 SharedPreferences 的一个 JSON 串里。
 *
 * 字段只会变多不会变少，反序列化时缺的字段用默认值补，所以加新开关不用做迁移。
 * key 是明文存的——这台手机本来就是账本的家，拿得到它就能拿到账本本身；
 * 真要更保险，用户该做的是给接口 key 设额度上限。
 */
class AiSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("stockpot_ai", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<AiSettings> = _state.asStateFlow()

    fun update(block: (AiSettings) -> AiSettings) {
        val next = block(_state.value)
        _state.value = next
        prefs.edit().putString(KEY, json.encodeToString(AiSettings.serializer(), next)).apply()
    }

    /** 有没有配好能用的接口：地址和 key 都在才算，否则 AI 页只显示引导。 */
    fun ready(): Boolean = with(_state.value) { baseUrl.isNotBlank() && apiKey.isNotBlank() }

    private fun read(): AiSettings {
        val raw = prefs.getString(KEY, null) ?: return AiSettings()
        // 手改过配置、或者旧版本留下的报文坏了，不能因此打不开 App：认不出来就当默认
        return runCatching { json.decodeFromString(AiSettings.serializer(), raw) }.getOrElse { AiSettings() }
    }

    private companion object {
        const val KEY = "settings"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
