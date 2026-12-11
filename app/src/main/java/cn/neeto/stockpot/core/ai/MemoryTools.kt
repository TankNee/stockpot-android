package cn.neeto.stockpot.core.ai

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * 记忆工具：让它能自己决定「这条该记住」。
 *
 * 不让人手动往设置里填，是因为真正值得记的那句往往出现在聊天中间
 * （「以后别给我推辣的」）。但也不能什么都记——人设里写死了三条规矩：
 * 只记长期有效的、只记用户明确让你记的、一条一句话。
 */
object MemoryTools {

    fun all(memory: AiMemoryAccess): List<AiTool> = listOf(remember(memory), forget(memory))

    private fun remember(memory: AiMemoryAccess) = AiTool(
        name = "remember",
        title = "记住这件事",
        desc = "把用户明确希望长期记住的事存下来（口味、作息、固定开销、称呼习惯）。" +
            "只在用户说「记住」「以后都这样」或者反复强调时用；一次一条，一句话说完。",
        params = buildJsonObject {
            putJsonObject("fact") {
                put("type", "string")
                put("description", "一句话，比如「不吃辣」「房租每月 5800，1 号交」")
            }
        },
        required = listOf("fact"),
        kind = ToolKind.LOCAL,
        run = { args, _ ->
            val fact = args["fact"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (fact.isEmpty()) return@AiTool ToolResult.Fail("要记的内容是空的")
            val saved = memory.add(fact)
            if (saved == null) {
                ToolResult.Fail("这句存不下来")
            } else {
                ToolResult.Ok("记住了：${saved.text}", "记下了一条")
            }
        },
    )

    private fun forget(memory: AiMemoryAccess) = AiTool(
        name = "forget",
        title = "忘掉这件事",
        desc = "删掉一条已经记住的事。用户说「别记这个了」时用，id 从人设里的记忆清单取。",
        params = buildJsonObject {
            putJsonObject("id") { put("type", "string"); put("description", "记忆的 id，形如 m3f9a1c2") }
        },
        required = listOf("id"),
        kind = ToolKind.LOCAL,
        run = { args, _ ->
            val id = args["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val hit = memory.list().firstOrNull { it.id == id }
                ?: return@AiTool ToolResult.Fail("没有这条记忆，先用清单里的 id")
            memory.remove(hit.id)
            ToolResult.Ok("忘了：${hit.text}", "删掉一条")
        },
    )
}
