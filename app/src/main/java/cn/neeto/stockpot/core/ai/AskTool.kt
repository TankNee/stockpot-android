package cn.neeto.stockpot.core.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

/**
 * `ask_user_question`：AI 拿不准的时候，停下来问人。
 *
 * 模型只负责给「问题 + 选项」，界面把它弹成底部选择面板；
 * 用户点完选项（或自己写一句），工具才返回，对话继续往下走。
 * 这和普通的文字追问不同：选项是能直接点的，不用用户在手机键盘上打一整句话。
 */
object AskTool {

    const val NAME = "ask_user_question"

    const val SKIPPED_TEXT =
        "用户跳过了这次提问，没有给出答案。不要替用户做假设：能保守处理就先告诉用户你的默认做法，" +
            "或者换一个更简单、更具体的问法再调用一次 question。"

    fun tool(): AiTool = AiTool(
        name = NAME,
        title = "问你一件事",
        desc = "向用户提问，界面会弹出底部选择面板：用户点选项（或自己填一句）后你才拿到答案，对话继续。" +
            "遇到拿不准、猜错代价大的地方就用它——字段含义、金额正负、收支方向、表头是哪行、" +
            "哪些行不算账、分类怎么对应、要不要沿用某个账户等。别猜，问清楚比返工便宜。" +
            "一次最多 4 个问题，每个问题给 2~5 个具体、能直接点选的选项；问题要短，选项要说清含义。",
        params = buildJsonObject {
            putJsonObject("questions") {
                put("type", "array")
                put("description", "要问用户的问题，1~4 个，按重要程度排")
                putJsonObject("items") {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("id") {
                            put("type", "string")
                            put("description", "问题标识，如 direction、header_row；不填自动编号")
                        }
                        putJsonObject("header") {
                            put("type", "string")
                            put("description", "短标签，如「收支方向」「表头行」，显示在问题上方")
                        }
                        putJsonObject("question") {
                            put("type", "string")
                            put("description", "要问的话，一句话，具体到列名或例子")
                        }
                        putJsonObject("options") {
                            put("type", "array")
                            put("description", "2~6 个选项，用户点一下就能答")
                            putJsonObject("items") {
                                put("type", "object")
                                putJsonObject("properties") {
                                    putJsonObject("label") {
                                        put("type", "string")
                                        put("description", "选项文案，简短")
                                    }
                                    putJsonObject("description") {
                                        put("type", "string")
                                        put("description", "可选：补充说明，帮用户判断")
                                    }
                                }
                                putJsonArray("required") { add("label") }
                            }
                        }
                        putJsonObject("multi") {
                            put("type", "boolean")
                            put("description", "是否可多选（默认 false）")
                        }
                        putJsonObject("allow_other") {
                            put("type", "boolean")
                            put("description", "是否允许用户自己填一个答案（默认 true）")
                        }
                    }
                    putJsonArray("required") {
                        add("question")
                        add("options")
                    }
                }
            }
        },
        required = listOf("questions"),
        kind = ToolKind.LOCAL,
        run = { _, _ -> ToolResult.Fail("当前界面不支持弹出提问面板") },
    )

    /** 解析并清洗模型给的问题：补 id、去重、限制数量。解析不出就返回空列表。 */
    fun parseQuestions(args: JsonObject): List<AskQuestion> {
        val raw = (args["questions"] as? JsonArray) ?: return emptyList()
        val out = ArrayList<AskQuestion>()
        val usedIds = HashSet<String>()
        for ((index, element) in raw.take(4).withIndex()) {
            val obj = element as? JsonObject ?: continue
            val question = obj["question"]?.stringOrEmpty()?.trim().orEmpty()
            if (question.isEmpty()) continue
            val options = ArrayList<AskOption>()
            (obj["options"] as? JsonArray)?.forEach { opt ->
                val item = opt as? JsonObject
                val label = item?.get("label")?.stringOrEmpty()?.trim().orEmpty()
                val desc = item?.get("description")?.stringOrEmpty()?.trim().orEmpty()
                if (label.isNotEmpty() && options.none { it.label.equals(label, ignoreCase = true) }) {
                    options += AskOption(label = label.take(60), description = desc.take(120))
                }
            }
            // 至少两个选项才值得弹面板；只有一个选项时模型多半应该自己说明
            if (options.size < 2) continue
            var id = obj["id"]?.stringOrEmpty()?.trim().orEmpty().take(40)
            if (id.isEmpty()) id = "q${index + 1}"
            while (!usedIds.add(id)) id = "${id}_${index + 1}"
            val multi = (obj["multi"] as? JsonPrimitive)?.contentOrNull?.equals("true", ignoreCase = true) == true
            val allowOther = (obj["allow_other"] as? JsonPrimitive)?.contentOrNull
                ?.let { !it.equals("false", ignoreCase = true) } ?: true
            out += AskQuestion(
                id = id,
                header = obj["header"]?.stringOrEmpty()?.trim().orEmpty().take(20),
                question = question.take(200),
                options = options.take(8),
                multi = multi,
                allowOther = allowOther,
            )
        }
        return out
    }

    /** 回给模型看的问题格式错误提示（不弹面板）。 */
    const val BAD_FORMAT_TEXT =
        "提问格式不对：questions 必须是数组，每个问题要有 question 文本和至少 2 个带 label 的选项。" +
            "请重新调用 ask_user_question。"

    /** 把用户的回答整理成模型好读的一段话。 */
    fun formatAnswers(questions: List<AskQuestion>, answers: Map<String, List<String>>): String = buildString {
        appendLine("用户已经回答了你刚才的问题（下面「=>」后面是用户在底部面板里选或填的答案）：")
        questions.forEachIndexed { index, q ->
            val picked = answers[q.id].orEmpty().filter { it.isNotBlank() }
            appendLine("${index + 1}. ${q.question} => ${if (picked.isEmpty()) "（未作答）" else picked.joinToString("；")}")
        }
        append("如果还有没问清、会影响导入正确性的地方，可以继续用 ask_user_question 问；已经清楚的不要再问。")
    }

    private fun kotlinx.serialization.json.JsonElement.stringOrEmpty(): String = runCatching {
        (this as? JsonPrimitive)?.contentOrNull ?: this.toString()
    }.getOrDefault("")
}
