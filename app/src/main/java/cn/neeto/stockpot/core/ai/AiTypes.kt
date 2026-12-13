package cn.neeto.stockpot.core.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/* --------------------------- 跟模型之间的话 --------------------------- */

/**
 * 发给 `/chat/completions` 的一条消息。
 *
 * 字段名就用协议里的原样：多一层改名只会让抓包对照报文时多点麻烦。
 * `content` 允许为 null——带 tool_calls 的那条 assistant 消息本来就没有正文。
 */
@Serializable
data class WireMessage(
    val role: String,
    val content: String? = null,
    /** 图片的 data URL。有图时 content 要发成数组，不能只发一串字 */
    val images: List<String> = emptyList(),
    val tool_calls: List<WireToolCall>? = null,
    val tool_call_id: String? = null,
    val name: String? = null,
)

@Serializable
data class WireToolCall(
    val id: String = "",
    val type: String = "function",
    val function: WireFunction = WireFunction(),
)

@Serializable
data class WireFunction(
    val name: String = "",
    /** 模型给的是一串 JSON 文本，不是对象；解析失败要原样回给它看，别自己猜 */
    val arguments: String = "{}",
)

/* ------------------------------ 界面上的话 ------------------------------ */

/**
 * 一条消息由若干块按顺序拼起来。
 *
 * 为什么不是一个 `text` 加一个 `reasoning`：agent 干活时是「想一段 → 查一次 → 再想 → 再查 → 最后答」，
 * 这些步骤的先后本身就是信息。摊平成两个字段，界面上就只能把思考全堆在顶上、
 * 工具全堆在下面，看起来像报表不像过程。
 */
@Serializable
sealed interface Block {

    /** 模型的思考过程。`millis` 是想了多久，折叠条上要显示 */
    @Serializable
    @SerialName("reasoning")
    data class Reasoning(
        val text: String = "",
        val millis: Long = 0,
    ) : Block

    @Serializable
    @SerialName("text")
    data class Text(val text: String = "") : Block

    /** 一次工具调用。跑起来之后同一块原地改成 Done，不新插一块 */
    @Serializable
    @SerialName("tool")
    data class Tool(
        val id: String = "",
        val name: String = "",
        /** 中文标题，界面上的「查账单 · 餐饮」就是它 */
        val title: String = "",
        /** 入参的原始 JSON 串，展开时给人看 */
        val args: String = "",
        val result: String = "",
        val summary: String = "",
        val state: ToolState = ToolState.RUNNING,
        val millis: Long = 0,
    ) : Block

    @Serializable
    @SerialName("error")
    data class Error(val text: String = "") : Block
}

@Serializable
enum class ToolState {
    RUNNING, DONE, FAILED, CANCELLED,
}

@Serializable
enum class MsgStatus {
    /** 正在出字 */
    STREAMING,

    /** 说完了 */
    DONE,

    /** 用户按了停止 */
    CANCELLED,

    /** 接口报错，`Block.Error` 里带原因 */
    FAILED,
}

/**
 * 一条消息带上的附件。
 *
 * 只存本地路径和名字：真正的内容躺在 `filesDir/ai/att` 里，
 * 存进 JSON 的只有指针——不然一份聊天记录能到几十兆。
 */
@Serializable
data class AiAttachment(
    val kind: String,
    val name: String,
    val path: String,
    /** 文本文件读进来多少字（图片是 0） */
    val chars: Int = 0,
) {
    val isImage: Boolean get() = kind == KIND_IMAGE

    companion object {
        const val KIND_IMAGE = "image"
        const val KIND_FILE = "file"
    }
}

@Serializable
data class ChatMessage(
    val id: String,
    /** user | assistant */
    val role: String,
    val blocks: List<Block> = emptyList(),
    /** 用户这条消息带上的图/文件 */
    val attachments: List<AiAttachment> = emptyList(),
    /** 毫秒时间戳，列表右侧的时间靠它 */
    val at: Long = 0L,
    val model: String = "",
    val status: MsgStatus = MsgStatus.DONE,
    /** 这一轮一共花了多少 token（多轮工具调用是累加的） */
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    /** 其中命中缓存的输入 token */
    val cachedTokens: Int = 0,
    /** 从发出去到最后一个字，毫秒。算 tok/s 用 */
    val elapsedMs: Long = 0,
) {
    val isUser: Boolean get() = role == ROLE_USER

    /** 正文（不含思考），喂回模型时用它 */
    val answer: String
        get() = blocks.filterIsInstance<Block.Text>().joinToString("") { it.text }

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

/* ------------------------------- 工具 ------------------------------- */

/** 工具从哪儿来，界面上用不同的小图标区分：本地账本、联网、MCP、技能 */
enum class ToolKind { LOCAL, WEB, MCP, SKILL }

/**
 * 一个可供模型调用的工具。
 *
 * [params] 直接就是 JSON Schema 的 properties 部分，`type: object` 那层由调用方补——
 * 每个工具都手写一遍外层壳子没有意义。
 */
class AiTool(
    val name: String,
    /** 中文短名，界面上工具卡的标题就是它 */
    val title: String,
    val desc: String,
    val params: JsonObject,
    /** 必填的参数名。不写就是全可选，模型可以只带一部分 */
    val required: List<String> = emptyList(),
    val kind: ToolKind = ToolKind.LOCAL,
    /** 需要网络：没网时直接判失败，省得等超时 */
    val needsNet: Boolean = false,
    val run: suspend (args: JsonObject, ctx: ToolContext) -> ToolResult,
)

sealed interface ToolResult {
    data class Ok(
        val text: String,
        /** 一句话结果，工具卡收起时显示，比如「找到 12 笔，合计 ¥1,234」 */
        val summary: String = "",
    ) : ToolResult

    data class Fail(val text: String) : ToolResult
}

/** 工具执行时能拿到的东西。工具不该自己去摸全局单例，账本从这儿递进来。 */
/** 记忆的读写口子：工具只能通过它碰记忆，拿不到存储实现 */
class AiMemoryAccess(
    val list: () -> List<AiMemory>,
    val add: (String) -> AiMemory?,
    val remove: (String) -> Unit,
)

class ToolContext(
    val ledger: () -> cn.neeto.stockpot.core.model.Ledger,
    /** 记忆；没接就是空实现，工具会自己说「现在记不了」 */
    val memory: AiMemoryAccess? = null,
    /** 搜索模型试出来能用了：把名字记回设置，下次不用再试一遍 */
    val onSearchModelResolved: ((String) -> Unit)? = null,
    /** 把一处改动放进待确认箱。写工具只用它，永远不直接改账本 */
    val stage: ((AiEdit) -> Unit)? = null,
    val quotes: () -> Map<String, cn.neeto.stockpot.core.model.Quote>,
    val rates: () -> cn.neeto.stockpot.core.model.Rates,
    /** 搜索服务配置，联网工具用得上 */
    val settings: () -> AiSettings,
    /**
     * 这一轮用户带上来的图片（本地路径，最后一张）。
     * AI 加物品时用它当照片——用户拍了张新键盘说「加进来」，不用再问他要图。
     */
    val latestPhoto: () -> String? = { null },
    /**
     * 把一张本地图片做成物品图：落盘原图 + 生成白边展示图，返回（原图, 展示图）文件名。
     * 不接就说明这个版本没法从 AI 这边存图。
     */
    val itemPhoto: (suspend (itemId: String, path: String) -> Pair<String, String>?)? = null,
)
