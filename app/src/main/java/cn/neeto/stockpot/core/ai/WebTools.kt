package cn.neeto.stockpot.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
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

/**
 * 联网工具：搜索和读网页。
 *
 * 搜索默认按 Tavily 的报文发（它给的是「能直接喂给模型」的摘要，不用自己扒网页）。
 * 填别的服务地址也能用：报文里把常见的几个字段名都带上（query / q / max_results / limit），
 * 回来的 JSON 里不管叫 results 还是 organic 还是 web，只要能翻出 title/url/snippet 就认。
 */
object WebTools {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun all(): List<AiTool> = listOf(
        webSearch(),
        // read_url 不默认挂上去：开了它模型会到处爬网页，一轮跑几十秒。
        // 搜索回来的内容已经够用了，需要细读时再由用户点「读这一页」
        readUrl(),
    )

    private fun webSearch() = AiTool(
        name = "web_search",
        title = "上网搜",
        desc = "搜网上的公开信息：行情、政策、某家店的口碑、汇率、财经新闻。" +
            "账本里没有的事（比如今天金价多少）才用它，账本里有的先用翻账单。",
        params = buildJsonObject {
            putJsonObject("query") {
                put("type", "string")
                put("description", "搜索词，用关键词而不是整句话")
            }
            putJsonObject("max_results") {
                put("type", "integer")
                put("description", "返回几条，默认 5，上限 8")
            }
        },
        required = listOf("query"),
        kind = ToolKind.WEB,
        needsNet = true,
        run = { args, ctx ->
            val settings = ctx.settings()
            if (!settings.webSearch) {
                return@AiTool ToolResult.Fail("联网搜索没打开。")
            }
            if (settings.searchKey.isBlank()) {
                return@AiTool ToolResult.Fail("联网搜索没有填密钥，去设置里补一个。")
            }
            val query = args.str("query") ?: return@AiTool ToolResult.Fail("没给搜索词。")
            val limit = ((args["max_results"] ?: args["limit"])?.jsonPrimitive?.contentOrNull
                ?.toIntOrNull() ?: 5).coerceIn(1, 8)
            search(settings, query, limit)
        },
    )

    private fun readUrl() = AiTool(
        name = "read_url",
        title = "读网页",
        desc = "把某个网页的正文抓下来读。只在搜索结果不够、需要看原文时用，一次问答最多用两三次。",
        params = buildJsonObject {
            putJsonObject("url") {
                put("type", "string")
                put("description", "http 或 https 开头的完整地址")
            }
        },
        required = listOf("url"),
        kind = ToolKind.WEB,
        needsNet = true,
        run = { args, _ ->
            val url = args.str("url") ?: return@AiTool ToolResult.Fail("没给地址。")
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                return@AiTool ToolResult.Fail("地址要以 http 开头。")
            }
            fetchText(url)
        },
    )

    /* ------------------------------ 实现 ------------------------------ */

    private suspend fun search(settings: AiSettings, query: String, limit: Int): ToolResult =
        withContext(Dispatchers.IO) {
            val tavily = settings.searchUrl.contains("tavily", ignoreCase = true)
            val payload = buildJsonObject {
                // 几家的参数名不一样，都塞上；多出来的字段对方会忽略
                put("query", query)
                put("q", query)
                put("max_results", limit)
                put("limit", limit)
                put("search_depth", "basic")
                if (tavily) put("api_key", settings.searchKey.trim())
            }
            val request = Request.Builder()
                .url(settings.searchUrl.trim())
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .header("Authorization", "Bearer ${settings.searchKey.trim()}")
                .header("X-API-KEY", settings.searchKey.trim())
                .header("Content-Type", "application/json")
                .build()

            try {
                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext ToolResult.Fail(
                            "搜索服务返回 ${response.code}。" + body.take(160),
                        )
                    }
                    val items = parseSearchResults(body)
                    if (items.isEmpty()) {
                        return@withContext ToolResult.Ok("没搜到结果。换个说法再试。", "无结果")
                    }
                    val text = buildString {
                        items.take(limit).forEachIndexed { index, item ->
                            append("${index + 1}. ")
                            if (item.title.isNotBlank()) append(item.title).append('\n')
                            if (item.url.isNotBlank()) append(item.url).append('\n')
                            if (item.snippet.isNotBlank()) append(item.snippet.take(500)).append('\n')
                            appendLine()
                        }
                    }.trimEnd()
                    ToolResult.Ok(text, "搜到 ${items.size} 条")
                }
            } catch (e: IOException) {
                ToolResult.Fail("搜索失败：${e.message ?: "网络不通"}")
            }
        }

    private class Hit(val title: String, val url: String, val snippet: String)

    /**
     * 从任意形状的搜索响应里把结果挖出来。
     *
     * 不写死 `results[].content`：换个搜索服务就整段失效，而这类配置是最容易被用户换掉的东西。
     * 反过来，只要数组里每条有几个常见字段名之一，就能拼出一条可用的结果。
     */
    private fun parseSearchResults(body: String): List<Hit> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val arrays = listOf("results", "organic", "web", "items", "data", "pages")
        for (key in arrays) {
            val arr = root[key]?.let { runCatching { it.jsonArray }.getOrNull() } ?: continue
            val hits = arr.mapNotNull { element ->
                val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
                val url = obj.text("url", "link", "href")
                val title = obj.text("title", "name")
                val snippet = obj.text("content", "snippet", "description", "text", "summary")
                if (url.isBlank() && title.isBlank()) null else Hit(title, url, snippet)
            }
            if (hits.isNotEmpty()) return hits
        }
        return emptyList()
    }

    private fun JsonObject.text(vararg keys: String): String {
        for (key in keys) {
            val value = this[key] ?: continue
            runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    private suspend fun fetchText(url: String): ToolResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 13) Stockpot/1.0")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ToolResult.Fail("这个地址返回 ${response.code}。")
                }
                val type = response.header("Content-Type").orEmpty()
                val raw = response.body?.string().orEmpty()
                if (!type.contains("html", ignoreCase = true)) {
                    // 纯文本 / JSON 就直接给，别再当 HTML 洗一遍
                    return@withContext ToolResult.Ok(raw.take(8000).ifBlank { "页面是空的。" }, "${raw.length} 字")
                }
                val text = htmlToText(raw)
                if (text.length < 40) {
                    ToolResult.Fail("这个页面几乎抓不到正文（可能是要登录或者纯前端渲染）。")
                } else {
                    ToolResult.Ok(text.take(8000), "${text.length} 字")
                }
            }
        } catch (e: IOException) {
            ToolResult.Fail("抓不到：${e.message ?: "网络不通"}")
        }
    }

    /** 粗暴但有效的正文提取：掐掉脚本样式，块级标签换行，其余标签抹掉，实体还原。 */
    internal fun htmlToText(raw: String): String {
        var text = raw
        // 注释、脚本、样式、noscript 先整段删掉，它们的「文字」不是给人看的
        listOf(
            "(?is)<!--.*?-->",
            "(?is)<script[^>]*>.*?</script>",
            "(?is)<style[^>]*>.*?</style>",
            "(?is)<noscript[^>]*>.*?</noscript>",
            "(?is)<svg[^>]*>.*?</svg>",
            "(?is)<head[^>]*>.*?</head>",
        ).forEach { pattern -> text = text.replace(Regex(pattern), " ") }
        text = text
            .replace(Regex("(?i)<(br|/p|/div|/li|/h[1-6]|/tr)[^>]*>"), "\n")
            .replace(Regex("(?is)<[^>]+>"), " ")
            .replace(Regex("[ \t\u00A0]+"), " ")
            .replace(Regex("\n\\s*\n+"), "\n\n")
        // 常见实体。完整的实体表不值得，就这几个会真的出现在正文里
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .trim()
    }

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
}

private fun JsonObject.str(key: String): String? {
    val value = this[key] ?: return null
    return value.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
}
