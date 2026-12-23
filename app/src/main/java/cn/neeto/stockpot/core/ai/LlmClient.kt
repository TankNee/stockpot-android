package cn.neeto.stockpot.core.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 流式过程中冒出来的东西。收尾那一条 [Finished] 一定会有，除非被取消。 */
sealed interface LlmEvent {
    data class Reasoning(val delta: String) : LlmEvent
    data class Text(val delta: String) : LlmEvent
    data class Finished(
        val content: String,
        val reasoning: String,
        val calls: List<WireToolCall>,
        /** 这一轮的用量；服务端没给就是 null */
        val usage: TokenUsage? = null,
    ) : LlmEvent

    data class Failed(val message: String) : LlmEvent
}

/**
 * OpenAI 兼容接口的流式客户端。
 *
 * 只有一条路：`POST {base}/chat/completions`，`stream: true`，逐行读 SSE。
 * 不引第三方 SDK——各家 SDK 都在替你做重试、拼报文、塞默认参数，
 * 而这里需要的是「原样看得见发生了什么」，出错时能直接告诉用户是 key 错了还是模型名错了。
 */
class LlmClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        // 协议里 content / tool_calls 允许缺省。发成 null 有些服务会当成非法字段
        explicitNulls = false
    }

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // 流式的读超时不能设：模型想三十秒才吐第一个字是很正常的事
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // 接口埋点：按响应头到达计时（流式回复量的就是首字前这段），不改变流式读取本身
        .addInterceptor(cn.neeto.stockpot.core.telemetry.Telemetry.apiInterceptor)
        .build()

    fun stream(
        settings: AiSettings,
        messages: List<WireMessage>,
        tools: List<AiTool>,
    ): Flow<LlmEvent> = callbackFlow {
        // 地址没配好、密钥没填，都在碰到网络之前就返回一句话。
        // 以前这里直接 build 请求，okhttp 会对空地址抛 IllegalArgumentException，
        // 而那个异常既不是 IOException 也不在 try 里，会一路逃到协程把 App 带走
        val problem = settingsProblem(settings)
        if (problem != null) {
            trySend(LlmEvent.Failed(problem))
            close()
            return@callbackFlow
        }

        val body = buildBody(settings, messages, tools)
        val request = runCatching {
            Request.Builder()
                .url(endpoint(settings.baseUrl))
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .header("Authorization", "Bearer ${settings.apiKey.trim()}")
                .header("Accept", "text/event-stream")
                .build()
        }.getOrNull()
        if (request == null) {
            trySend(LlmEvent.Failed(ADDRESS_BROKEN))
            close()
            return@callbackFlow
        }

        val call = http.newCall(request)
        val worker = launch(Dispatchers.IO) {
            val acc = StreamAccumulator()
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val text = runCatching { response.body?.string() }.getOrNull().orEmpty()
                        trySend(LlmEvent.Failed(humanHttpError(response.code, text)))
                        return@use
                    }
                    val source = response.body?.source()
                    if (source == null) {
                        trySend(LlmEvent.Failed("接口没有返回内容"))
                        return@use
                    }
                    var sawAnything = false
                    while (currentCoroutineContext().isActive) {
                        val line = source.readUtf8Line() ?: break
                        val delta = parseSseLine(line) ?: continue
                        sawAnything = true
                        if (delta.error.isNotBlank()) {
                            trySend(LlmEvent.Failed(delta.error))
                            return@use
                        }
                        // 先无条件收下：有的包只带 usage（最后一包就是），
                        // 放在 if 里会被当成空包丢掉，用量就永远是 0
                        acc.apply(delta)
                        if (delta.reasoning.isNotEmpty()) trySend(LlmEvent.Reasoning(delta.reasoning))
                        if (delta.content.isNotEmpty()) trySend(LlmEvent.Text(delta.content))
                        if (delta.done) break
                    }
                    if (!sawAnything) {
                        // 200 但一个 data 行都没有：多半是把流式关掉的服务，或者地址指向了一个网页
                        trySend(LlmEvent.Failed("接口没按流式回话。检查地址是不是指向了 /chat/completions"))
                        return@use
                    }
                    trySend(LlmEvent.Finished(acc.contentText, acc.reasoningText, acc.toolCalls(), acc.usage))
                }
            } catch (e: CancellationException) {
                // 用户按了停止，不算错
                throw e
            } catch (e: IOException) {
                trySend(LlmEvent.Failed("连不上：${e.message ?: "网络不通"}"))
            } finally {
                close()
            }
        }

        // 收起这个 flow（切走页面、按停止）时，把还在读的请求一起掐掉，
        // 否则连接会挂在那儿一直等模型吐字，白白耗流量和电
        awaitClose {
            call.cancel()
            worker.cancel()
        }
    }

    /**
     * 「测试连接」用：发一条最短的、不要流式的请求，只看能不能拿到回话。
     * 返回 null 表示通了，否则是给人看的原因。
     */
    suspend fun ping(settings: AiSettings): String? {
        // 没填全就先说没填全。空地址直接 build 请求会抛异常，不能让它跑到界面上炸
        settingsProblem(settings)?.let { return it }

        val body = buildBody(
            settings = settings,
            messages = listOf(WireMessage(role = "user", content = "ping")),
            tools = emptyList(),
            streaming = false,
        )
        val request = runCatching {
            Request.Builder()
                .url(endpoint(settings.baseUrl))
                .post(body.toString().toRequestBody(JSON_MEDIA))
                .header("Authorization", "Bearer ${settings.apiKey.trim()}")
                .build()
        }.getOrNull() ?: return ADDRESS_BROKEN
        // execute() 是阻塞的，必须挪到 IO 线程。调用方是界面上的 rememberCoroutineScope，
        // 那个协程跑在主线程，直接在这儿阻塞会抛 NetworkOnMainThreadException
        return withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { response ->
                    val text = runCatching { response.body?.string() }.getOrNull().orEmpty()
                    if (!response.isSuccessful) {
                        humanHttpError(response.code, text)
                    } else {
                        // 200 不等于成功：错误也可能包在正常响应里
                        val inline = bodyError(text)
                        when {
                            inline != null -> "接口报错：$inline"
                            !text.contains("\"choices\"") -> "接口回了 200 但没有回答，地址可能指到了别的地方"
                            else -> null
                        }
                    }
                }
            } catch (e: IOException) {
                "连不上：${e.message ?: "网络不通"}"
            } catch (e: Exception) {
                // 兜底：地址格式怪、证书不对、系统 DNS 抛了没见过的异常，都不该让 App 退出去
                "请求没发出去：${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    /* ------------------------------ 报文 ------------------------------ */

    /**
     * 「从接口取模型列表」用：`GET {base}/models`。
     *
     * 各家网关的名字差得离谱（同一个 DeepSeek Flash，有的叫 `deepseek-flash`，
     * 有的叫 `deepseek/deepseek-v4.1-flash`），让用户手打基本靠猜。
     * 直接从它自己的清单里挑，比任何提示都准。
     */
    suspend fun models(settings: AiSettings): Pair<List<String>, String?> = withContext(Dispatchers.IO) {
        val base = settings.baseUrl.trim()
        if (base.isBlank()) return@withContext emptyList<String>() to "先填接口地址"

        val url = if (base.endsWith("/chat/completions", true)) {
            base.dropLast("/chat/completions".length).trimEnd('/') + "/models"
        } else {
            base.trimEnd('/') + "/models"
        }
        val request = runCatching {
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${settings.apiKey.trim()}")
                .header("Accept", "application/json")
                .build()
        }.getOrNull() ?: return@withContext emptyList<String>() to ADDRESS_BROKEN

        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext emptyList<String>() to humanHttpError(response.code, text)
                }
                val ids = runCatching {
                    Json.parseToJsonElement(text).jsonObject["data"]?.jsonArray.orEmpty().mapNotNull { element ->
                        element.jsonObject["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    }
                }.getOrNull().orEmpty()
                if (ids.isEmpty()) emptyList<String>() to "接口没给模型清单" else ids to null
            }
        } catch (e: IOException) {
            emptyList<String>() to "连不上：${e.message ?: "网络不通"}"
        } catch (e: Exception) {
            emptyList<String>() to "请求没发出去：${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun buildBody(
        settings: AiSettings,
        messages: List<WireMessage>,
        tools: List<AiTool>,
        /** 流式请求才带 stream 和 stream_options；测试连接走非流式，一收就完 */
        streaming: Boolean = true,
    ): JsonObject = buildJsonObject {
        put("model", settings.model.trim())
        put("temperature", settings.temperature)
        if (streaming) {
            put("stream", true)
            // 各家对用量的回法不一样，这里不要；少一个字段少一处对不上的地方
            // 要用量就得开这个：最后会补一条只有 usage 的空包
            putJsonObject("stream_options") { put("include_usage", true) }
        }
        putJsonArray("messages") {
            messages.forEach { msg ->
                add(buildJsonObject {
                    put("role", msg.role)
                    if (msg.images.isNotEmpty()) {
                        // 带图的消息，content 必须是数组：文本一块、图一块。
                        // 只发字符串的话，图就丢了，模型只会看到一句「看看这个」
                        putJsonArray("content") {
                            add(buildJsonObject {
                                put("type", "text")
                                put("text", msg.content.orEmpty())
                            })
                            msg.images.forEach { url ->
                                add(buildJsonObject {
                                    put("type", "image_url")
                                    putJsonObject("image_url") { put("url", url) }
                                })
                            }
                        }
                    } else if (msg.content != null) {
                    // 带工具调用的 assistant 消息没有正文，这时不能写空字符串：
                    // 有的服务会把它当成「说了句空话」，后面就不肯再调工具了
                        put("content", msg.content)
                    }
                    msg.tool_calls?.let { calls ->
                        putJsonArray("tool_calls") {
                            calls.forEach { call ->
                                add(buildJsonObject {
                                    put("id", call.id)
                                    put("type", call.type)
                                    putJsonObject("function") {
                                        put("name", call.function.name)
                                        put("arguments", call.function.arguments)
                                    }
                                })
                            }
                        }
                    }
                    msg.tool_call_id?.let { put("tool_call_id", it) }
                    msg.name?.let { put("name", it) }
                })
            }
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { tool ->
                    add(buildJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.desc)
                            putJsonObject("parameters") {
                                put("type", "object")
                                put("properties", tool.params)
                                if (tool.required.isNotEmpty()) {
                                    putJsonArray("required") { tool.required.forEach { add(it) } }
                                }
                            }
                        }
                    })
                }
            }
        }
    }

    /**
     * 配置里缺了什么，直接给一句能照着改的话；配置齐了返回 null。
     *
     * 这层检查除了「话说得清楚」，还有个硬理由：okhttp 的 `Request.Builder().url()`
     * 对空串和没有 scheme 的串会抛 IllegalArgumentException，那个异常不在流式的
     * try 里，会把整个协程带走——用户看到的就是「点一下闪退」。
     */
    private fun settingsProblem(settings: AiSettings): String? {
        val base = settings.baseUrl.trim()
        return when {
            base.isBlank() -> "还没填接口地址。设置 → AI → 接口地址，填到 /v1 为止"
            !base.startsWith("http://", true) && !base.startsWith("https://", true) ->
                ADDRESS_BROKEN
            settings.apiKey.isBlank() -> "还没填密钥。设置 → AI → 密钥"
            settings.model.isBlank() -> "还没填模型名。设置 → AI → 模型"
            else -> null
        }
    }

    private fun endpoint(base: String): String {
        val trimmed = base.trim().trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        const val ADDRESS_BROKEN = "接口地址得是 https:// 开头的完整地址，检查一下有没有漏了 http"
    }
}
