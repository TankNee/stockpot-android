package cn.neeto.stockpot.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对话合并：两台设备各聊了一部分，合起来不能丢消息。
 *
 * 这一层的错法很隐蔽——合并结果看着正常，只是少了几条；
 * 用户下次翻历史才发现「我明明问过」。
 */
class AiChatMergeTest {

    private fun msg(id: String, role: String, at: Long, text: String = id) = ChatMessage(
        id = id,
        role = role,
        blocks = listOf(Block.Text(text)),
        at = at,
    )

    private fun conv(id: String, at: Long, messages: List<ChatMessage>, title: String = id) =
        Conversation(id = id, title = title, updatedAt = at, messages = messages)

    @Test
    fun `同一段对话两边的消息取并集，按时间排`() {
        // 本地这段最后一条是 300，会话的 updatedAt 也跟着是 300
        val local = listOf(conv("c1", 300, listOf(msg("m3", "user", 300), msg("m1", "user", 100))))
        val remote = listOf(conv("c1", 200, listOf(msg("m2", "assistant", 200), msg("m1", "user", 100))))

        val merged = AiChatMerge.merge(local, remote)
        assertEquals(1, merged.size)
        assertEquals(listOf("m1", "m2", "m3"), merged.first().messages.map { it.id })
        assertEquals(300L, merged.first().updatedAt)
    }

    @Test
    fun `墓碑里的对话不复活`() {
        val remote = listOf(conv("c1", 100, listOf(msg("m1", "user", 1))), conv("c2", 200, emptyList()))
        val merged = AiChatMerge.merge(emptyList(), remote, deleted = setOf("c2"))
        assertEquals(listOf("c1"), merged.map { it.id })
    }

    @Test
    fun `单边有的对话直接留下，按最近排`() {
        val local = listOf(conv("mine", 50, emptyList()))
        val remote = listOf(conv("theirs", 90, emptyList()))
        val merged = AiChatMerge.merge(local, remote)
        assertEquals(listOf("theirs", "mine"), merged.map { it.id })
    }

    @Test
    fun `标题跟较新的那份走`() {
        val local = listOf(conv("c1", 100, emptyList(), title = "旧的标题"))
        val remote = listOf(conv("c1", 200, emptyList(), title = "新的标题"))
        assertEquals("新的标题", AiChatMerge.merge(local, remote).first().title)
    }

    @Test
    fun `相同的消息不重复`() {
        val both = listOf(conv("c1", 100, listOf(msg("m1", "user", 1), msg("m2", "assistant", 2))))
        val merged = AiChatMerge.merge(both, both)
        assertEquals(2, merged.first().messages.size)
    }

    @Test
    fun `空名字的会话不收`() {
        val remote = listOf(conv("", 10, emptyList()), conv("c1", 20, emptyList()))
        assertEquals(listOf("c1"), AiChatMerge.merge(emptyList(), remote).map { it.id })
    }

    @Test
    fun `合并结果和本地一样时不算改动`() {
        val local = listOf(conv("c1", 100, listOf(msg("m1", "user", 1))))
        assertEquals(local, AiChatMerge.merge(local, emptyList()))
    }
}
