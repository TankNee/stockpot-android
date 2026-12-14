package cn.neeto.stockpot.core.net

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对话同步的报文：路径、鉴权头、字段名。
 *
 * 这些名字是客户端和服务端的约定，改一个就得两边一起改；
 * 放在测试里钉住，改错了在本地就红，不用等真机上「同步没反应」再查。
 */
class AiChatApiTest {

    @Test
    fun `拉取对话走 ai chat 接口并且带 token`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"rev":3,"updatedAt":"2026-12-14T00:00:00Z",
                   "chats":[{"id":"c1","title":"hi","updatedAt":1,"messages":[]}],
                   "deleted":{"c9":""}}""",
            ),
        )
        server.start()
        try {
            val doc = ApiClient().pullChats(server.url("/").toString(), "tok")
            assertEquals(3, doc.rev)
            assertEquals(1, doc.chats.size)
            assertEquals("c1", doc.chats.first()["id"]?.jsonPrimitive?.content)
            assertTrue("c9" in doc.deleted)

            val request = server.takeRequest()
            assertEquals("/api/v1/ai/chat", request.path)
            assertEquals("Bearer tok", request.getHeader("authorization"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `推送带上 baseRev 与墓碑`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"rev":8,"updatedAt":"x","chats":[],"deleted":{}}"""))
        server.start()
        try {
            val chats = listOf(Json.parseToJsonElement("""{"id":"c1","title":"t","updatedAt":2}""").jsonObject)
            val result = ApiClient().pushChats(
                server.url("/").toString(),
                "tok",
                ChatPush(baseRev = 7, chats = chats, deleted = mapOf("c9" to "")),
            )
            assertTrue(result is ChatPushResult.Ok)
            assertEquals(8, (result as ChatPushResult.Ok).doc.rev)

            val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
            assertEquals(7, body["baseRev"]?.jsonPrimitive?.content?.toInt())
            assertEquals(1, body["chats"]?.let { it as kotlinx.serialization.json.JsonArray }?.size)
            assertTrue(body["deleted"]?.jsonObject?.containsKey("c9") == true)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `409 把云端那份带回来，不当成失败`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setResponseCode(409)
                .setBody("""{"rev":9,"updatedAt":"y","chats":[{"id":"c2"}],"deleted":{}}"""),
        )
        server.start()
        try {
            val result = ApiClient().pushChats(
                server.url("/").toString(),
                "tok",
                ChatPush(baseRev = 3, chats = emptyList()),
            )
            assertTrue(result is ChatPushResult.Conflict)
            assertEquals(9, (result as ChatPushResult.Conflict).doc.rev)
            assertEquals("c2", result.doc.chats.first()["id"]?.jsonPrimitive?.content)
        } finally {
            server.shutdown()
        }
    }
}
