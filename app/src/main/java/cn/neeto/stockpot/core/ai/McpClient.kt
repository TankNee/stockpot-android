package cn.neeto.stockpot.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * MCP 客户端，走 HTTP 传输。
 *
 * 手机上起不了 stdio 子进程，所以只支持 streamable HTTP / SSE 这一类：
 * 一个 POST 发 JSON-RPC，回来的报文可能是 `application/json`，也可能是一条 `text/event-stream`，
 * 两种都得能读——服务端用哪种不由客户端说了算。
 *
 * 会话：服务端在响应头里给 `Mcp-Session-Id`，之后每个请求都得带回去，否则它不认这是同一次对话。
 */
class McpClient(private val server: McpServer) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .addInterceptor(cn.neeto.stockpot.core.telemetry.Telemetry.apiInterceptor)
        .build()

    private val ids = AtomicInteger(1)
    private var sessionId: String? = null
    private var protocolVersion: String? = null

    /** 连上之后问到的工具清单，界面和 agent 都用这份 */
    var tools: List<McpTool> = emptyList()
        private set

    data class McpTool(
        val name: String,
        val title: String,
        val desc: String,
        val schema: JsonObject,
    )

    /**
     * 握手 + 拿工具清单。失败就返回原因，别抛——一个 MCP 服务连不上不该拖垮整次对话。
     */
    suspend fun connect(): String? {
        val init = call(
            method = "initialize",
            params = buildJsonObject {
                put("protocolVersion", PROTOCOL)
                putJsonObject("capabilities") { }
                putJsonObject("clientInfo") {
                    put("name", "Stockpot")
                    put("version", "1.0")
                }
            },
        ) ?: return "连不上 ${server.url}"

        if (init.containsKey("error")) {
            return "握手被拒：" + (init["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        runCatching {
            (init["result"] as? JsonObject)?.get("protocolVersion")?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.let { protocolVersion = it }

        // 规范要求握手之后补一条通知，有的服务端不补就不给列工具
        notify("notifications/initialized")

        val list = call(method = "tools/list", params = buildJsonObject { }) ?: return "列工具失败"
        if (list.containsKey("error")) {
            return "列工具失败：" + (list["error"] as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
        }
        tools = runCatching {
            val array = (list["result"] as? JsonObject)?.get("tools")?.jsonArray ?: return@runCatching emptyList()
            array.mapNotNull { element ->
                val obj = element.jsonObject
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val schema = (obj["inputSchema"] as? JsonObject) ?: JsonObject(emptyMap())
                McpTool(
                    name = name,
                    title = obj["title"]?.jsonPrimitive?.contentOrNull
                        ?: obj["annotations"]?.let { ann ->
                            (ann as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull
                        }
                        ?: name,
                    desc = obj["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    schema = schema,
                )
            }
        }.getOrDefault(emptyList())
        return null
    }

    /** 调一个工具。参数原样透传，返回内容拼成一段文本——模型读文本最稳。 */
    suspend fun callTool(name: String, arguments: JsonObject): ToolResult {
        val response = call(
            method = "tools/call",
            params = buildJsonObject {
                put("name", name)
                put("arguments", arguments)
            },
        ) ?: return ToolResult.Fail("MCP 服务没有响应")

        (response["error"] as? JsonObject)?.let { error ->
            val message = error["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
            return ToolResult.Fail(message.ifBlank { "工具调用失败" })
        }

        val result = response["result"] as? JsonObject
            ?: return ToolResult.Fail("MCP 返回了看不懂的东西")
        val isError = runCatching { result["isError"]?.jsonPrimitive?.contentOrNull == "true" }.getOrDefault(false)
        val text = runCatching {
            result["content"]?.jsonArray?.mapNotNull { element ->
                val item = element.jsonObject
                item["text"]?.jsonPrimitive?.contentOrNull
            }?.joinToString("\n").orEmpty()
        }.getOrDefault("")

        return if (isError) {
            ToolResult.Fail(text.ifBlank { "工具报错" })
        } else {
            // 有的服务只返回 structuredContent，没有 text；这时把结构化结果原样给它
            val body = text.ifBlank {
                runCatching { result["structuredContent"]?.toString() }.getOrNull().orEmpty()
            }
            ToolResult.Ok(body.ifBlank { "（执行成功，没有返回内容）" }, body.take(60).replace("\n", " "))
        }
    }

    /* ------------------------------ 收发 ------------------------------ */

    private suspend fun call(method: String, params: JsonObject): JsonObject? = withContext(Dispatchers.IO) {
        val id = ids.getAndIncrement()
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }
        // 串行发请求：一次只等一个回话，id 对不上就直接放弃，不会拿错报文当结果
        send(payload) as? JsonObject
    }

    private suspend fun notify(method: String) = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
        }
        send(payload)
        Unit
    }

    private fun send(payload: JsonObject): JsonElement? {
        return try {
            val builder = Request.Builder()
                .url(server.url.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                // 两个都要：有的服务端只肯用 SSE 回，只声明 json 会被 406
                .header("Accept", "application/json, text/event-stream")
                .header("Content-Type", "application/json")
                .header("MCP-Protocol-Version", protocolVersion ?: PROTOCOL)
            sessionId?.let { builder.header("Mcp-Session-Id", it) }
            server.headers.forEach { (key, value) -> builder.header(key, value) }

            http.newCall(builder.build()).execute().use { response ->
                response.header("Mcp-Session-Id")?.takeIf { it.isNotBlank() }?.let { sessionId = it }
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    // 401/403 说明头里少了令牌，把正文带上，用户在设置里能看懂
                    return buildJsonObject {
                        putJsonObject("error") {
                            put("message", "HTTP ${response.code} ${body.take(160)}")
                        }
                    }
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("event-stream", ignoreCase = true)) {
                    // SSE：一行一行找 data，取第一个能解析成 JSON 的报文
                    for (line in body.lineSequence()) {
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val parsed = extractJson(trimmed) ?: continue
                        return parsed
                    }
                    null
                } else {
                    runCatching { Json.parseToJsonElement(body) }.getOrNull()
                }
            }
        } catch (e: IOException) {
            null
        } catch (e: Exception) {
            // 地址写成 "example.com/mcp" 这种没有 scheme 的串，okhttp 建请求时就抛异常。
            // 那是用户填错的输入，不该把 App 带崩
            null
        }
    }

    private fun extractJson(line: String): JsonElement? {
        val payload = line.trim().removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        return runCatching { Json.parseToJsonElement(payload) }.getOrNull()
    }

    /**
     * 这个服务端能被模型调用的一组工具。
     *
     * 名字要拼成 `mcp_<服务>_<工具>`：模型看到的名字是全局唯一的，
     * 两个服务恰好都有 `search` 时不至于打起来。名字里只留字母数字下划线——
     * 协议对函数名有字符限制，中文名字或点号会被服务端判成非法。
     */
    fun toAiTools(): List<AiTool> {
        val safeServer = server.id.filter { it.isLetterOrDigit() }.take(8)
        return tools.map { tool ->
            val required = runCatching {
                tool.schema["required"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
            }.getOrNull().orEmpty()
            AiTool(
                name = "mcp_${safeServer}_${tool.name.filter { it.isLetterOrDigit() || it == '_' }}".take(64),
                title = tool.title,
                desc = "[${server.name}] ${tool.desc}".take(1024),
                params = runCatching {
                    (tool.schema["properties"] as? JsonObject) ?: JsonObject(emptyMap())
                }.getOrNull() ?: JsonObject(emptyMap()),
                required = required,
                kind = ToolKind.MCP,
                needsNet = true,
                run = { args, _ -> callTool(tool.name, args) },
            )
        }
    }

    private companion object {
        const val PROTOCOL = "2025-06-18"
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * 管着所有配了的 MCP 服务。
 *
 * 连接是按需的：只有这次提问真要调远程工具时，才去握手。
 * 每次对话都先挨个连一遍，加了三个服务就要多等十几秒，而大多数时候根本用不上。
 */
class McpHub {

    private val clients = mutableMapOf<String, McpClient>()
    /** 上次连失败的服务，记一句原因；界面上显示「这个连不上」，别每次重试都重等一遍超时 */
    private val failures = mutableMapOf<String, String>()

    fun failure(serverId: String): String? = failures[serverId]

    /** 把配了的服务连上，返回能用的工具。连不上的记进 [failures]，不抛异常。 */
    suspend fun tools(servers: List<McpServer>): List<AiTool> {
        val result = mutableListOf<AiTool>()
        for (server in servers.filter { it.enabled && it.url.isNotBlank() }) {
            val client = clients.getOrPut(server.id) { McpClient(server) }
            if (client.tools.isEmpty()) {
                val error = client.connect()
                if (error != null) {
                    failures[server.id] = error
                    continue
                }
                failures.remove(server.id)
            }
            result += client.toAiTools()
        }
        return result
    }

    /** 设置页里点「测试」用：连一次，把工具数报出来 */
    suspend fun probe(server: McpServer): Pair<Int, String?> {
        val client = McpClient(server)
        val error = client.connect()
        return if (error == null) {
            clients[server.id] = client
            failures.remove(server.id)
            client.tools.size to null
        } else {
            failures[server.id] = error
            client.tools.size to error
        }
    }
}
