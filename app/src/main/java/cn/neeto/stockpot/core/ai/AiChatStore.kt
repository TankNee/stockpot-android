package cn.neeto.stockpot.core.ai

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 会话落在应用私有目录下的一个 JSON 里。
 *
 * 只存最近 60 条：对话是草稿纸，不是档案。真要看历史收支，账本本身就是那个档案。
 * 写失败（磁盘满了之类）不该影响聊天，所以全部吞掉——丢一次草稿比崩一次强。
 */
class AiChatStore(context: Context) {

    private val dir = File(context.filesDir, "ai")
    private val file = File(dir, "chat.json")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        // Block 是 sealed，多态类型靠 $type 那个字段；换名字会让旧存档读不出来，
        // 所以每个子类都显式写了 SerialName
        classDiscriminator = "t"
    }

    fun load(): List<ChatMessage> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val raw = file.readText()
            if (raw.isBlank()) return emptyList()
            json.decodeFromString(ListSerializer(ChatMessage.serializer()), raw)
                // 上次是写着写着被杀掉的：那条消息还挂着「正在出字」，读回来得收个尾，
                // 否则界面上光标会一直闪
                .map { msg ->
                    if (msg.status == MsgStatus.STREAMING) msg.copy(status = MsgStatus.CANCELLED) else msg
                }
        }.getOrDefault(emptyList())
    }

    fun save(messages: List<ChatMessage>) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            file.writeText(json.encodeToString(ListSerializer(ChatMessage.serializer()), messages))
        }
    }

    fun clear() {
        runCatching { file.delete() }
    }
}
