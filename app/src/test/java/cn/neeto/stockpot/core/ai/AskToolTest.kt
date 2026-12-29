package cn.neeto.stockpot.core.ai

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AskToolTest {

    @Test
    fun `parse questions cleans ids options and flags`() {
        val args = Json.parseToJsonElement(
            """
            {"questions":[
              {"id":"direction","header":"收支方向","question":"金额列正数代表什么？",
               "options":[{"label":"正数是支出","description":"花出去的钱"},{"label":"正数是收入"}],
               "allow_other":true},
              {"question":"没有选项的问题","options":[]},
              {"question":"哪些列要跳过？","multi":true,"allow_other":false,
               "options":[{"label":"余额"},{"label":"对方账号"},{"label":"余额"}]}
            ]}
            """.trimIndent(),
        ).jsonObject

        val questions = AskTool.parseQuestions(args)
        assertEquals(2, questions.size)

        val first = questions[0]
        assertEquals("direction", first.id)
        assertEquals("收支方向", first.header)
        assertEquals(2, first.options.size)
        assertEquals("花出去的钱", first.options[0].description)
        assertTrue(first.allowOther)
        assertFalse(first.multi)

        val second = questions[1]
        assertEquals("q3", second.id)
        assertTrue(second.multi)
        assertFalse(second.allowOther)
        // 重复选项只留一个
        assertEquals(listOf("余额", "对方账号"), second.options.map { it.label })
    }

    @Test
    fun `parse returns empty for malformed args`() {
        assertTrue(AskTool.parseQuestions(Json.parseToJsonElement("{}").jsonObject).isEmpty())
        val bad = Json.parseToJsonElement("""{"questions":"nope"}""").jsonObject
        assertTrue(AskTool.parseQuestions(bad).isEmpty())
    }

    @Test
    fun `format answers lists every question with picked answers`() {
        val questions = listOf(
            AskQuestion(
                id = "h",
                question = "表头在第几行？",
                options = listOf(AskOption("第 3 行"), AskOption("第 4 行")),
            ),
            AskQuestion(
                id = "d",
                question = "正数代表什么？",
                options = listOf(AskOption("支出"), AskOption("收入")),
                multi = false,
            ),
        )
        val text = AskTool.formatAnswers(questions, mapOf("h" to listOf("第 3 行"), "d" to listOf("收入")))
        assertTrue(text.contains("1. 表头在第几行？ => 第 3 行"))
        assertTrue(text.contains("2. 正数代表什么？ => 收入"))
        val partial = AskTool.formatAnswers(questions, mapOf("h" to listOf("第 3 行")))
        assertTrue(partial.contains("（未作答）"))
    }

    @Test
    fun `new block types survive chat json roundtrip`() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            classDiscriminator = "t"
        }
        val ask = Block.Ask(
            id = "call_1",
            questions = listOf(
                AskQuestion(
                    id = "direction",
                    header = "收支方向",
                    question = "金额列正数代表什么？",
                    options = listOf(AskOption("正数是支出", "花出去的钱"), AskOption("正数是收入")),
                ),
            ),
            answers = mapOf("direction" to listOf("正数是支出")),
        )
        val import = Block.Import(
            id = "imp_1",
            fileName = "招商流水.xlsx",
            source = "ai",
            tablePath = "/data/ai/att/tbl_1.xlsx",
            mode = "map",
            specJson = "{}",
            rows = 12,
            duplicates = 1,
            ignored = 2,
            expense = 123456,
            income = 800000,
            firstDate = "2026-11-01",
            lastDate = "2026-11-30",
            samples = listOf(ImportSample(date = "2026-11-01", kind = "expense", amount = 3250, counterparty = "瑞幸")),
            mapping = listOf("日期 ← 交易日期", "金额 ← 金额"),
            ignoredSamples = listOf(12),
        )
        val msg = ChatMessage(
            id = "a1",
            role = ChatMessage.ROLE_ASSISTANT,
            blocks = listOf(ask, Block.Text("整理好了"), import),
            status = MsgStatus.DONE,
        )
        val encoded = json.encodeToString(ListSerializer(ChatMessage.serializer()), listOf(msg))
        val back = json.decodeFromString(ListSerializer(ChatMessage.serializer()), encoded)

        assertEquals(1, back.size)
        val blocks = back[0].blocks
        assertEquals(3, blocks.size)
        val backAsk = blocks[0] as Block.Ask
        assertEquals("收支方向", backAsk.questions[0].header)
        assertEquals(listOf("正数是支出"), backAsk.answers["direction"])
        val backImport = blocks[2] as Block.Import
        assertEquals("招商流水.xlsx", backImport.fileName)
        assertEquals(123456L, backImport.expense)
        assertEquals(listOf("日期 ← 交易日期", "金额 ← 金额"), backImport.mapping)
        assertEquals(1, backImport.samples.size)
        // 旧的附件 JSON 没有 rows 字段也要能读出来
        val att = json.decodeFromString(
            AiAttachment.serializer(),
            """{"kind":"image","name":"a.jpg","path":"/x","chars":0}""",
        )
        assertEquals(0, att.rows)
    }
}
