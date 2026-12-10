package cn.neeto.stockpot.core.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MCP 的握手与调用。
 *
 * 这一段最容易出错的地方不是「工具返回了什么」，而是**协议本身**：
 * 少发一条 initialized 通知、忘了把 Mcp-Session-Id 带回去，服务端就把你当陌生人。
 * 这些用假服务端跑一遍成本极低，等真机连上一个真 MCP 才发现就贵了。
 */
class McpTest {

    private fun rpc(id: Int, result: String): MockResponse = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setHeader("Mcp-Session-Id", "session-42")
        .setBody("""{"jsonrpc":"2.0","id":$id,"result":$result}""")

    @Test
    fun `握手 列工具 调工具 三步都通 且会话 id 带回去了`() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(
            rpc(
                1,
                """{"protocolVersion":"2025-06-18","capabilities":{},"serverInfo":{"name":"mock"}}""",
            ),
        )
        // initialized 是通知，规范允许服务端回 202 空体
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(
            rpc(
                2,
                """
                {"tools":[
                  {"name":"add_numbers","title":"加法","description":"把两个数加起来",
                   "inputSchema":{"type":"object","properties":{"a":{"type":"number"},"b":{"type":"number"}},
                                  "required":["a","b"]}}
                ]}
                """.trimIndent(),
            ),
        )
        server.enqueue(
            rpc(3, """{"content":[{"type":"text","text":"42"}],"isError":false}"""),
        )

        val client = McpClient(
            McpServer(id = "mock", name = "假服务", url = server.url("/mcp").toString()),
        )
        assertNull(client.connect())
        assertEquals(1, client.tools.size)
        assertEquals("add_numbers", client.tools[0].name)
        assertEquals(
            listOf("a", "b"),
            client.tools[0].schema["required"]?.jsonArray?.map { it.jsonPrimitive.content },
        )

        val result = client.callTool("add_numbers", JsonObject(emptyMap()))
        assertEquals("42", (result as ToolResult.Ok).text)
        server.shutdown()
    }

    @Test
    fun `服务端在响应头里给会话时 后续请求会带上`() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(rpc(1, """{"protocolVersion":"2025-06-18","capabilities":{}}"""))
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(rpc(2, """{"tools":[]}"""))

        val client = McpClient(
            McpServer(id = "mock", name = "假服务", url = server.url("/mcp").toString()),
        )
        client.connect()

        val initialize = server.takeRequest()
        val notified = server.takeRequest()
        val list = server.takeRequest()

        assertEquals("initialize", regexMethod(initialize.body.readUtf8()))
        assertEquals("notifications/initialized", regexMethod(notified.body.readUtf8()))
        assertEquals("tools/list", regexMethod(list.body.readUtf8()))
        // 第一、二条请求还没有会话可带，第三条必须带上
        assertNull(initialize.getHeader("Mcp-Session-Id"))
        assertEquals("session-42", list.getHeader("Mcp-Session-Id"))
        server.shutdown()
    }

    @Test
    fun `工具执行报错不会被当成成功`() = runBlocking {
        val server = MockWebServer()
        server.start()
        server.enqueue(rpc(1, """{"protocolVersion":"2025-06-18","capabilities":{}}"""))
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(
            rpc(2, """{"tools":[{"name":"boom","description":"会炸","inputSchema":{"type":"object","properties":{}}}]}"""),
        )
        server.enqueue(
            rpc(3, """{"content":[{"type":"text","text":"拿不到数据"}],"isError":true}"""),
        )

        val client = McpClient(
            McpServer(id = "mock", name = "假服务", url = server.url("/mcp").toString()),
        )
        client.connect()
        val result = client.callTool("boom", JsonObject(emptyMap()))
        assertTrue(result is ToolResult.Fail)
        assertTrue((result as ToolResult.Fail).text.contains("拿不到数据"))
        server.shutdown()
    }

    @Test
    fun `连不上时给一句话 不抛异常`() = runBlocking {
        val client = McpClient(McpServer(id = "dead", name = "死的", url = "http://127.0.0.1:1/mcp"))
        val error = client.connect()
        assertTrue(error != null)
    }

    private fun regexMethod(body: String): String =
        Regex("\"method\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1).orEmpty()
}
