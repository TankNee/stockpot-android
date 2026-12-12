package cn.neeto.stockpot.core.ai

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一段对话。
 *
 * 标题取第一条用户消息，不另起名——「帮我看看这个月」比「新对话 3」有用，
 * 而且它自己就是用户脑子里那个话题。
 */
@Serializable
data class Conversation(
    val id: String,
    val title: String,
    val updatedAt: Long = 0L,
    val messages: List<ChatMessage> = emptyList(),
)

/**
 * 所有对话落在应用私有目录下的一个 JSON 里。
 *
 * 只留最近 40 段、每段最近 60 条：对话是草稿纸，不是档案。真要翻历史收支，账本本身就是档案。
 * 写失败（磁盘满了之类）不该影响聊天，所以全部吞掉——丢一次草稿比崩一次强。
 */
class AiChatStore(context: Context) {

    private val dir = File(context.filesDir, "ai")
    private val file = File(dir, "chats.json")

    /** 待确认的改动单独存一份：重启之后它还该在那儿等用户点确认 */
    private val pendingFile = File(dir, "pending.json")

    /** 上一版只有一个会话，存在 chat.json 里。第一次启动时把它收进列表，别让老对话凭空消失 */
    private val legacyFile = File(dir, "chat.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        // Block 是 sealed，多态类型靠 $type 那个字段；换名字会让旧存档读不出来
        classDiscriminator = "t"
    }

    fun load(): List<Conversation> {
        val saved = runCatching {
            if (!file.exists()) emptyList()
            else json.decodeFromString(ListSerializer(Conversation.serializer()), file.readText())
        }.getOrDefault(emptyList())
        if (saved.isNotEmpty()) return saved.sortedByDescending { it.updatedAt }

        return runCatching {
            if (!legacyFile.exists()) return@runCatching emptyList()
            val raw = legacyFile.readText()
            if (raw.isBlank()) return@runCatching emptyList()
            val messages = json.decodeFromString(ListSerializer(ChatMessage.serializer()), raw)
            if (messages.isEmpty()) emptyList()
            else listOf(
                Conversation(
                    id = "old_" + (messages.firstOrNull()?.at ?: 0L),
                    title = titleOf(messages),
                    updatedAt = messages.lastOrNull()?.at ?: 0L,
                    messages = messages.map(::settle),
                ),
            )
        }.getOrDefault(emptyList())
    }

    fun save(conversations: List<Conversation>) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val trimmed = conversations
                .filter { it.messages.isNotEmpty() }
                .sortedByDescending { it.updatedAt }
                .take(40)
                .map { it.copy(messages = it.messages.takeLast(60).map(::settle)) }
            file.writeText(json.encodeToString(ListSerializer(Conversation.serializer()), trimmed))
            // 迁移完就把老文件收掉，免得下次又被读一遍
            legacyFile.delete()
            // 一条对话都不剩了，附件也没人引用了：整目录删掉，别让它一年长成一个 G
            if (trimmed.isEmpty()) File(dir, "att").deleteRecursively()
        }
    }

    private fun settle(msg: ChatMessage): ChatMessage =
        // 上次是写着写着被杀掉的：那条消息还挂着「正在出字」，读回来得收个尾，
        // 否则界面上光标会一直闪
        if (msg.status == MsgStatus.STREAMING) msg.copy(status = MsgStatus.CANCELLED) else msg

    fun loadPending(): List<AiEdit> {
        if (!pendingFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(AiEdit.serializer()), pendingFile.readText())
        }.getOrDefault(emptyList())
    }

    fun savePending(edits: List<AiEdit>) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            if (edits.isEmpty()) pendingFile.delete()
            else pendingFile.writeText(json.encodeToString(ListSerializer(AiEdit.serializer()), edits))
        }
    }

    companion object {
        /** 用第一条用户消息当标题：太长就截断，换行压成空格 */
        fun titleOf(messages: List<ChatMessage>): String {
            val first = messages.firstOrNull { it.isUser }?.answer?.trim().orEmpty()
            if (first.isBlank()) return "新对话"
            return first.replace('\n', ' ').take(24)
        }
    }
}
