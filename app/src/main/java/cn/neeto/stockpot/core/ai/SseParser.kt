package cn.neeto.stockpot.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 一行 SSE 拆出来的增量。
 *
 * 这里只做「字节 → 增量」的翻译，不碰网络也不碰界面：
 * 报文格式各家都在细节上抖（有的 `data:` 后面带空格有的不带，思考字段叫
 * `reasoning_content` 的、叫 `reasoning` 的都有），全收在这一个文件里，
 * 改起来只用看这一处，单测也能直接喂字符串。
 */
internal data class StreamDelta(
    val content: String = "",
    val reasoning: String = "",
    val calls: List<CallDelta> = emptyList(),
    val done: Boolean = false,
    /** 服务端把错误塞在流里（有些网关不返 4xx，而是 200 + error 对象） */
    val error: String = "",
    /** 用量。开了 include_usage 之后，最后那个空 choices 的包里带 */
    val usage: TokenUsage? = null,
)

/** 一次请求的用量。缓存命中各家字段名不同，这里统一成三个数 */
data class TokenUsage(
    val input: Int = 0,
    val output: Int = 0,
    val cached: Int = 0,
)

internal data class CallDelta(
    val index: Int = 0,
    val id: String = "",
    val name: String = "",
    val arguments: String = "",
)

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * 解析一行。不是 `data:` 开头的（`event:`、`:` 心跳、空行）一律返回 null。
 */
internal fun parseSseLine(line: String): StreamDelta? {
    val trimmed = line.trim()
    if (trimmed.isEmpty() || trimmed.startsWith(":")) return null
    if (!trimmed.startsWith("data:")) return null
    val payload = trimmed.removePrefix("data:").trim()
    if (payload.isEmpty()) return null
    if (payload == "[DONE]") return StreamDelta(done = true)

    val root = runCatching { lenientJson.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null

    // 有些网关把错误包在流里，形状是 {"error":{"message":"..."}}
    root["error"]?.let { err ->
        val text = runCatching {
            err.jsonObject["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (!text.isNullOrBlank()) return StreamDelta(error = text)
    }

    val choice = runCatching { root["choices"]?.jsonArray?.firstOrNull()?.jsonObject }.getOrNull()
    val usage = parseUsage(root)
    if (choice == null) {
        // 只有 usage 的包（stream_options.include_usage 的最后一条）：把数字带回去
        return StreamDelta(done = root["choices"] == null && root.containsKey("usage"), usage = usage)
    }
    val delta = choice["delta"] as? JsonObject
        ?: choice["message"] as? JsonObject
        ?: JsonObject(emptyMap())

    val content = delta["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
    // DeepSeek / Kimi 用 reasoning_content，少数实现用 reasoning 或 thinking
    val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
        ?: delta["reasoning"]?.jsonPrimitive?.contentOrNull
        ?: delta["thinking"]?.jsonPrimitive?.contentOrNull
        ?: ""

    val calls = runCatching {
        delta["tool_calls"]?.jsonArray?.map { element ->
            val call = element.jsonObject
            val fn = call["function"] as? JsonObject
            CallDelta(
                index = call["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                id = call["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                name = fn?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                arguments = fn?.get("arguments")?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }.orEmpty()
    }.getOrDefault(emptyList())

    return StreamDelta(
        content = content,
        reasoning = reasoning,
        // 最后一包常常「finish_reason + usage」一起给：这里必须带上，
        // 否则 break 之前那一包被丢掉，用量永远是 0
        usage = usage,
        calls = calls,
        done = choice["finish_reason"]?.jsonPrimitive?.contentOrNull in setOf("stop", "length", "tool_calls") &&
            content.isEmpty() && calls.isEmpty(),
    )
}

/**
 * 把一串增量拼成一条完整的回复。
 *
 * 工具调用是**按分片**来的：第一条带 id 和函数名，后面几条只带 `arguments` 的一段字符串，
 * 靠 `index` 归堆。拼错了模型会收到半截 JSON，所以这里用手指头数得清的方式拼。
 */
internal class StreamAccumulator {
    private val content = StringBuilder()
    private val reasoning = StringBuilder()
    private val calls = sortedMapOf<Int, MutableCall>()

    var usage: TokenUsage? = null
        private set

    private class MutableCall {
        var id = ""
        var name = ""
        val args = StringBuilder()
    }

    fun apply(delta: StreamDelta) {
        delta.usage?.let { usage = it }
        content.append(delta.content)
        reasoning.append(delta.reasoning)
        delta.calls.forEach { part ->
            val slot = calls.getOrPut(part.index) { MutableCall() }
            if (part.id.isNotEmpty()) slot.id = part.id
            if (part.name.isNotEmpty()) slot.name = part.name
            slot.args.append(part.arguments)
        }
    }

    val contentText: String get() = content.toString()
    val reasoningText: String get() = reasoning.toString()

    fun toolCalls(): List<WireToolCall> = calls.entries.map { (index, call) ->
        WireToolCall(
            // 少数服务不给 id，没有 id 回灌工具结果时对不上号，自己补一个
            id = call.id.ifEmpty { "call_${call.name.hashCode()}_$index" },
            function = WireFunction(name = call.name, arguments = call.args.toString().ifBlank { "{}" }),
        )
    }
}

/**
 * 用量。OpenAI 走 `prompt_tokens / completion_tokens`，
 * DeepSeek 另外给 `prompt_cache_hit_tokens`，OpenAI 则塞在 `prompt_tokens_details.cached_tokens`。
 * 三种都认，认不出来的字段就按 0。
 */
private fun parseUsage(root: JsonObject): TokenUsage? {
    val usage = root["usage"] as? JsonObject ?: return null
    fun int(vararg keys: String): Int = runCatching {
        var node: JsonElement? = usage
        keys.forEach { key ->
            node = (node as? JsonObject)?.get(key)
        }
        node?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
    }.getOrDefault(0)

    val input = int("prompt_tokens")
    val output = int("completion_tokens")
    val cached = int("prompt_cache_hit_tokens").takeIf { it > 0 }
        ?: int("prompt_tokens_details", "cached_tokens").takeIf { it > 0 }
        ?: int("cached_tokens")
    return if (input == 0 && output == 0) null else TokenUsage(input = input, output = output, cached = cached)
}

/**
 * 报文出问题时给人看的话，别把一坨 JSON 直接糊到屏幕上。
 */
/**
 * 200 也可能是失败的：不少网关把错误包在正常响应里（`{"error":{...}}`、
 * 或者干脆 `{"message":"no available channel"}` 配一个 200）。
 * 只看状态码的话，界面上就会显示「通了」，而用户明明什么都拿不到。
 */
internal fun bodyError(body: String): String? {
    if (body.isBlank()) return null
    val root = runCatching { lenientJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    val error = root["error"]
    val message = runCatching {
        when (error) {
            is JsonObject -> error["message"]?.jsonPrimitive?.contentOrNull
            null -> null
            else -> error.jsonPrimitive.contentOrNull
        }
    }.getOrNull()
    if (!message.isNullOrBlank()) return message
    // 没有 error 字段、但也没有 choices：这不是一次正常的回答
    if (!root.containsKey("choices") && !root.containsKey("data")) {
        val loose = root["message"]?.jsonPrimitive?.contentOrNull
        if (!loose.isNullOrBlank()) return loose
    }
    return null
}

internal fun humanHttpError(code: Int, body: String): String {
    // 网关最常见的「发不出去」其实是模型名不对：它不返回 404，而是 503 加一句
    // "No available channel for model xxx"。这句话翻成人话，比「对方服务器出错了」有用得多
    val badModel = Regex("""No available channel for model\s+([^\s(]+)""")
        .find(body)?.groupValues?.get(1)
    if (badModel != null) {
        return "网关上没有「$badModel」这个模型名。\n" +
            "去设置里点「从接口取模型列表」挑一个，名字通常不带前缀，比如 deepseek-flash。"
    }

    val detail = runCatching {
        val root = lenientJson.parseToJsonElement(body).jsonObject
        (root["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
            ?: root["message"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()?.takeIf { it.isNotBlank() }

    // 400 里最常见的是模型名，其次就是历史里的工具上下文断了。
    // 后者会自动重试一次；重试还不行，这句话才是给人看的
    if (code == 400 && (body.contains("tool_calls") || body.contains("role 'tool'"))) {
        return "这段对话的工具调用上下文断了，已经清掉重试过一次。还不行就换一段新对话继续。"
    }

    val shortcut = when (code) {
        400 -> "请求被拒了，可能是模型名写错了"
        401, 403 -> "密钥不对，或者没有这个模型的权限"
        404 -> "地址不对，检查一下结尾是不是少了 /v1"
        408, 504 -> "接口等太久没回，网络断了？"
        413 -> "这次带的东西太多，历史太长了"
        429 -> "被限流了，等一会儿再试"
        in 500..599 -> "对方服务器出错了（$code）"
        else -> "接口返回 $code"
    }
    return if (detail != null) "$shortcut\n$detail" else shortcut
}
