package cn.neeto.stockpot.core.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** 一件「用户希望它记住的事」。短句，不是一篇笔记 */
@Serializable
data class AiMemory(
    val id: String,
    val text: String,
    val at: Long = 0L,
)

/**
 * 记忆：跨对话留下来的几句事实。
 *
 * 和「对话记录」是两回事——对话是过程，记忆是结论。用户在某个对话里说
 * 「我不吃辣」「房租每月 5800」，下次开新对话它也该知道，所以这一份单独存、
 * 单独喂进人设，不进任何一次聊天的历史。
 *
 * 只留 60 条：记忆多了会把人设撑爆，而且越长越容易记岔。
 */
class AiMemoryStore(context: Context) {

    private val dir = File(context.filesDir, "ai")
    private val file = File(dir, "memories.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<List<AiMemory>> = _state.asStateFlow()

    fun add(text: String): AiMemory? {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return null
        // 一样的话就不重复记：模型有时会把同一条又说一遍
        _state.value.firstOrNull { it.text.equals(clean, ignoreCase = true) }?.let { return it }
        val memory = AiMemory(
            id = "m" + UUID.randomUUID().toString().take(8),
            text = clean,
            at = System.currentTimeMillis(),
        )
        _state.value = (_state.value + memory).takeLast(60)
        save()
        return memory
    }

    fun remove(id: String) {
        val next = _state.value.filter { it.id != id }
        if (next.size == _state.value.size) return
        _state.value = next
        save()
    }

    fun clear() {
        _state.value = emptyList()
        save()
    }

    private fun save() {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            file.writeText(json.encodeToString(ListSerializer(AiMemory.serializer()), _state.value))
        }
    }

    private fun read(): List<AiMemory> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(AiMemory.serializer()), file.readText())
        }.getOrDefault(emptyList())
    }
}
