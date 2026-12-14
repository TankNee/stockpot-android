package cn.neeto.stockpot.core.ai

/**
 * 两端对话合到一起。
 *
 * 和账本合并不同的是：聊天记录**按消息合并**而不是整段覆盖。
 * 手机上聊了半段、平板上接着聊，两边的消息都不能丢——按 id 取并集、
 * 按时间排序，读起来就是一条连着的时间线。
 *
 * 纯函数，单测直接跑。
 */
object AiChatMerge {

    fun merge(
        local: List<Conversation>,
        remote: List<Conversation>,
        deleted: Set<String> = emptySet(),
    ): List<Conversation> {
        val byId = LinkedHashMap<String, Conversation>()
        fun offer(conversation: Conversation) {
            if (conversation.id.isBlank() || conversation.id in deleted) return
            val exists = byId[conversation.id]
            byId[conversation.id] = if (exists == null) conversation else combine(exists, conversation)
        }
        remote.forEach(::offer)
        local.forEach(::offer)
        return byId.values.sortedByDescending { it.updatedAt }
    }

    /** 同 id 的两份：消息取并集（按 id 去重，保留先来的那版），标题跟较新的那份走 */
    private fun combine(a: Conversation, b: Conversation): Conversation {
        val newer = if (a.updatedAt >= b.updatedAt) a else b
        val older = if (newer === a) b else a
        val seen = HashSet<String>()
        val messages = (newer.messages + older.messages)
            .filter { it.id.isNotBlank() && seen.add(it.id) }
            .sortedBy { it.at }
        return newer.copy(
            messages = messages,
            title = newer.title.ifBlank { older.title },
            updatedAt = maxOf(a.updatedAt, b.updatedAt),
        )
    }
}
